package com.example.framepost.agent;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.auth.User;
import com.example.framepost.auth.UserRepository;
import com.example.framepost.billing.CreditService;
import com.example.framepost.chat.ChatMessage;
import com.example.framepost.chat.ChatMessageStatus;
import com.example.framepost.chat.ChatRole;
import com.example.framepost.chat.ChatRunHooks;
import com.example.framepost.chat.ChatService;
import com.example.framepost.generation.GenerationResponse;
import com.example.framepost.generation.GenerationService;
import com.example.framepost.agent.context.AgentHistory;
import com.example.framepost.agent.context.ContextAssembler;
import com.example.framepost.agent.context.ContextSnapshot;
import com.example.framepost.chat.ChatFocus;
import com.example.framepost.production.ProductionService;

/** Starting, steering, deciding on and ending runs. Every method checks that the run belongs to the user. */
@Service
public class AgentRunService implements ChatRunHooks {

    private static final Duration WAITING_TTL = Duration.ofHours(24);
    private static final Duration EVENT_RETENTION = Duration.ofDays(30);
    private static final int MAX_FOLLOW_UPS = 10;
    private static final int MAX_FOLLOW_UP_LENGTH = 32_000;
    private static final Logger log = LoggerFactory.getLogger(AgentRunService.class);

    public enum SendMode { STEER, QUEUE, STOP_AND_SEND }

    public record StartRequest(String content, String model, AgentMode mode, ChatFocus focus,
            List<String> attachmentKeys, String editMessageId, String retryMessageId) {
    }

    public record ActionView(String id, String toolName, AgentAction.Status status, boolean approved,
            String workflowKey, Map<String, Object> params, Long estimatedCredits, Long actualCredits,
            String productionId, String generationId, String error, Instant expiresAt,
            GenerationResponse generation) {
    }

    public record RunView(String id, String conversationId, AgentRunStatus status, AgentMode mode, String model,
            String productionId, String userMessageId, String replyMessageId, String replyText,
            List<AgentRun.PlanItem> plan, List<String> activity, AgentRun.Question question,
            AgentRun.BudgetRequest budgetRequest, AgentRun.Budget budget, List<Map<String, String>> proposals,
            List<AgentRun.FollowUp> steering, List<AgentRun.FollowUp> queued, String limitReached, String error,
            long lastEventSequence, Instant createdAt, Instant finishedAt, List<ActionView> actions,
            long balanceCredits, ContextSnapshot context) {
    }

    private final AgentStore store;
    private final AgentEventStream events;
    private final AgentActionService actions;
    private final AgentLimitsService limits;
    private final AgentProperties properties;
    private final AgentMetrics metrics;
    private final ChatService chats;
    private final ProductionService productions;
    private final GenerationService generations;
    private final CreditService credits;
    private final UserRepository users;
    private final ContextAssembler contexts;
    private final AgentHistory history;

    public AgentRunService(AgentStore store, AgentEventStream events, AgentActionService actions,
            AgentLimitsService limits, AgentProperties properties, AgentMetrics metrics, ChatService chats,
            ProductionService productions, GenerationService generations, CreditService credits,
            UserRepository users, ContextAssembler contexts, AgentHistory history) {
        this.history = history;
        this.contexts = contexts;
        this.store = store;
        this.events = events;
        this.actions = actions;
        this.limits = limits;
        this.properties = properties;
        this.metrics = metrics;
        this.chats = chats;
        this.productions = productions;
        this.generations = generations;
        this.credits = credits;
        this.users = users;
        chats.setRunHooks(this);
    }

    public boolean enabled(User user) {
        return properties.enabledFor(user.id(), user.username());
    }

    public RunView start(User user, String pageId, String conversationId, StartRequest request,
            List<MultipartFile> uploads) {
        if (!enabled(user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "The agent is not enabled for your account");
        }
        ChatFocus requested = request.focus();
        String productionId = focusedProduction(user, pageId, conversationId, requested);
        AgentRun run = new AgentRun();
        run.id = UUID.randomUUID().toString();
        run.userId = user.id();
        run.pageId = pageId;
        run.conversationId = conversationId;
        run.activeKey = conversationId;
        run.mode = request.mode() == null ? AgentMode.ASK : request.mode();
        run.productionId = productionId;
        run.limits = limits.forNewRun();
        // Held here so no worker claims it before the message is saved.
        run.status = AgentRunStatus.WAITING_INPUT;
        run.createdAt = Instant.now();
        run.updatedAt = run.createdAt;

        boolean[] reserved = new boolean[1];
        ChatService.AgentPrompt prompt;
        try {
            prompt = chats.prepareAgentPrompt(user, pageId, conversationId,
                    new ChatService.SendMessageRequest(request.content(), request.model()), uploads,
                    request.attachmentKeys(), request.editMessageId(), request.retryMessageId(), () -> {
                        reserve(run);
                        reserved[0] = true;
                    });
        } catch (RuntimeException exception) {
            if (reserved[0]) {
                store.deleteRun(run.id);
            }
            throw exception;
        }
        if (requested != null) {
            chats.saveFocus(conversationId, requested);
        }

        AgentHistory.History past = history.build(conversationId, prompt.context());
        List<String> transcript = new ArrayList<>();
        if (past.summary() != null) {
            transcript.add(AgentToolRegistry.JSON.createObjectNode().put("role", "user")
                    .put("content", past.summary()).toString());
        }
        past.recent().forEach(message -> transcript.add(messageRef(message.id())));
        store.updateIf(run.id, List.of(AgentRunStatus.WAITING_INPUT), new Update()
                .set("status", AgentRunStatus.QUEUED).set("model", prompt.model())
                .set("userMessageId", prompt.userMessageId()).set("transcript", transcript)
                .set("historyTokens", past.tokens()).set("historyDropped", past.dropped())
                .set("instructionFileIds", prompt.instructionFileIds()));
        metrics.count("framepost.agent.runs", "mode", run.mode.name());
        log.info("Agent run {} queued for conversation {}", run.id, conversationId);
        return view(require(user, run.id));
    }

    /** Saves the focus chosen in the composer, including "none", without sending a message. */
    public void setFocus(User user, String pageId, String conversationId, ChatFocus focus) {
        if (focus == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Focus is required");
        }
        chats.focus(user, pageId, conversationId);
        focusedProduction(user, pageId, conversationId, focus);
        chats.saveFocus(conversationId, focus);
    }

    /**
     * The production a new run works on. A requested focus must belong to the user; a saved focus on a
     * production that has since been deleted is ignored.
     */
    private String focusedProduction(User user, String pageId, String conversationId, ChatFocus requested) {
        if (requested != null) {
            if (ChatFocus.NONE.equals(requested.type())) {
                return null;
            }
            if (!ChatFocus.PRODUCTION.equals(requested.type()) || requested.id() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown focus");
            }
            return productions.load(user, pageId, requested.id()).id();
        }
        ChatFocus saved = chats.focus(user, pageId, conversationId).orElse(null);
        if (saved == null || !ChatFocus.PRODUCTION.equals(saved.type())) {
            return null;
        }
        try {
            return productions.load(user, pageId, saved.id()).id();
        } catch (ResponseStatusException exception) {
            if (exception.getStatusCode() != HttpStatus.NOT_FOUND) {
                throw exception;
            }
            return null;
        }
    }

    static String messageRef(String messageId) {
        try {
            return AgentToolRegistry.JSON.writeValueAsString(Map.of("messageRef", messageId));
        } catch (com.fasterxml.jackson.core.JsonProcessingException exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** One active run per conversation and a limited number per user, both held by unique indexes. */
    private void reserve(AgentRun run) {
        int perUser = limits.activeRunsPerUser();
        for (int slot = 0; slot < perUser; slot++) {
            run.userSlot = run.userId + ":" + slot;
            if (store.insert(run)) {
                return;
            }
            if (store.active(run.conversationId).isPresent()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The agent is already working in this chat");
            }
        }
        throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "You already have " + perUser + " agent tasks running. Wait for one to finish or stop it.");
    }

    public AgentRun require(User user, String runId) {
        return store.find(runId)
                .filter(run -> run.userId.equals(user.id()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Agent task not found"));
    }

    public RunView get(User user, String runId) {
        return view(require(user, runId));
    }

    public RunView active(User user, String conversationId) {
        return store.active(conversationId)
                .filter(run -> run.userId.equals(user.id()))
                .map(this::view)
                .orElse(null);
    }

    public record ActiveRun(String id, String conversationId, String pageId, AgentRunStatus status) {
    }

    /** The user's unfinished runs, so the client can flag conversations that need attention. */
    public List<ActiveRun> activeRuns(User user) {
        return store.activeByUser(user.id()).stream()
                .map(run -> new ActiveRun(run.id, run.conversationId, run.pageId, run.status))
                .toList();
    }

    public List<RunView> runs(User user, String conversationId) {
        return store.byConversation(conversationId).stream()
                .filter(run -> run.userId.equals(user.id()))
                .map(this::view)
                .toList();
    }

    public RunView cancel(User user, String runId) {
        cancel(require(user, runId));
        return get(user, runId);
    }

    private void cancel(AgentRun run) {
        end(run.id, AgentRunStatus.CANCELLED, null, new Update(), before -> before.replyText.isBlank() ? null
                : new Reply(before.replyText, ChatMessageStatus.COMPLETED));
    }

    record Reply(String text, ChatMessageStatus status) {
    }

    /**
     * Ends a run once: saves the reply, closes open proposals, announces it and starts any queued message.
     * False when the run had already ended or {@code extra} no longer matches.
     */
    /** The user saved a proposal. Counted once, for the acceptance rate. */
    public void proposalApplied(User user, String runId, String callId) {
        AgentRun run = require(user, runId);
        Map<String, String> proposal = run.proposals.stream()
                .filter(item -> callId.equals(item.get("callId"))).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Proposal not found"));
        if (store.updateWhere(new Query(Criteria.where("_id").is(run.id).and("appliedProposals").ne(callId)),
                new Update().push("appliedProposals", callId))) {
            metrics.count("framepost.agent.proposals_applied", "kind", kind(proposal));
        }
    }

    private static String kind(Map<String, String> proposal) {
        return proposal.getOrDefault("kind", "instruction");
    }

    boolean end(String runId, AgentRunStatus status, Criteria extra, Update update,
            java.util.function.Function<AgentRun, Reply> reply) {
        AgentRun before = store.finish(runId, status, extra, update).orElse(null);
        if (before == null) {
            return false;
        }
        Reply message = reply.apply(before);
        if (message != null) {
            ChatMessage saved = chats.appendMessage(before.conversationId, ChatRole.ASSISTANT, message.text(),
                    before.model, message.status());
            store.updateWhere(new Query(Criteria.where("_id").is(runId)),
                    new Update().set("replyMessageId", saved.id()));
        }
        actions.cancelPending(runId);
        metrics.count("framepost.agent.finished", "status", status.name());
        before.proposals.forEach(proposal -> metrics.count("framepost.agent.proposals_made", "kind",
                kind(proposal)));
        log.info("Agent run {} ended: {}", runId, status);
        events.publish(runId, "run_status", Map.of("status", status.name()));
        store.expireEvents(runId, Instant.now().plus(EVENT_RETENTION));
        if (status != AgentRunStatus.CANCELLED) {
            startQueued(before);
        }
        return true;
    }

    private void startQueued(AgentRun previous) {
        if (previous.queued.isEmpty()) {
            return;
        }
        User user = users.findById(previous.userId).orElse(null);
        if (user == null) {
            return;
        }
        try {
            RunView next = start(user, previous.pageId, previous.conversationId, new StartRequest(
                    previous.queued.getFirst().content(), previous.model, previous.mode, null,
                    List.of(), null, null), List.of());
            List<AgentRun.FollowUp> rest = previous.queued.subList(1, previous.queued.size());
            if (!rest.isEmpty()) {
                store.updateIf(next.id(), AgentRunStatus.ACTIVE, new Update().set("queued", rest));
            }
        } catch (RuntimeException exception) {
            log.warn("Could not start the queued message after run {}", previous.id, exception);
        }
    }

    /** Returns the run the message now belongs to. */
    public RunView send(User user, String runId, String content, SendMode mode) {
        AgentRun run = require(user, runId);
        String text = content == null ? "" : content.trim();
        if (text.isEmpty() || text.length() > MAX_FOLLOW_UP_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Message is required");
        }
        if (mode == SendMode.STOP_AND_SEND) {
            cancel(run);
            return start(user, run.pageId, run.conversationId,
                    new StartRequest(text, run.model, run.mode, null, List.of(), null, null), List.of());
        }
        String field = mode == SendMode.QUEUE ? "queued" : "steering";
        boolean added = store.updateWhere(new Query(Criteria.where("_id").is(runId)
                        .and("status").in(AgentRunStatus.ACTIVE)
                        .and(field + "." + (MAX_FOLLOW_UPS - 1)).exists(false)),
                new Update().push(field, new AgentRun.FollowUp(UUID.randomUUID().toString(), text, Instant.now())));
        if (!added) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The task has finished or too many messages are waiting");
        }
        if (mode != SendMode.QUEUE) {
            store.wake(runId);
        }
        events.publish(runId, "run_status", Map.of("status", require(user, runId).status.name()));
        return get(user, runId);
    }

    public RunView removeQueued(User user, String runId, String followUpId) {
        require(user, runId);
        store.updateWhere(new Query(Criteria.where("_id").is(runId)),
                new Update().pull("queued", new org.bson.Document("_id", followUpId)));
        return get(user, runId);
    }

    public RunView approve(User user, String runId, String actionId) {
        actions.approve(require(user, runId), actionId);
        return get(user, runId);
    }

    public RunView edit(User user, String runId, String actionId, Map<String, Object> params) {
        actions.edit(require(user, runId), user, actionId, params == null ? Map.of() : params);
        return get(user, runId);
    }

    public RunView reject(User user, String runId, String actionId, String instructions) {
        actions.reject(require(user, runId), actionId, instructions);
        return get(user, runId);
    }

    public RunView answer(User user, String runId, String answer) {
        AgentRun run = require(user, runId);
        String text = answer == null ? "" : answer.trim();
        if (text.isEmpty() || text.length() > MAX_FOLLOW_UP_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An answer is required");
        }
        if (run.question == null || !answerQuestion(run, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "There is no open question");
        }
        return get(user, runId);
    }

    boolean answerQuestion(AgentRun run, String text) {
        String callId = run.question.callId();
        boolean saved = store.updateWhere(new Query(Criteria.where("_id").is(run.id)
                        .and("status").in(AgentRunStatus.ACTIVE).and("question.callId").is(callId)),
                new Update().set("answers." + callId, text).unset("question"));
        if (saved) {
            store.wake(run.id);
        }
        return saved;
    }

    public RunView decideBudget(User user, String runId, boolean approve, Long maxCredits, String instructions) {
        AgentRun run = require(user, runId);
        if (run.budgetRequest == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "There is no open budget request");
        }
        if (approve && (maxCredits == null || maxCredits < 1)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A maximum number of credits is required");
        }
        if (!decideBudget(run, approve, maxCredits, instructions)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This request was already decided");
        }
        return get(user, runId);
    }

    boolean decideBudget(AgentRun run, boolean approve, Long maxCredits, String instructions) {
        String callId = run.budgetRequest.callId();
        Map<String, Object> answer = new java.util.LinkedHashMap<>();
        answer.put("approved", approve);
        Update update = new Update().unset("budgetRequest");
        if (approve) {
            answer.put("max_credits", maxCredits);
            update.set("budget", new AgentRun.Budget(maxCredits, 0,
                    InteractionTools.RequestBudget.allowedKeys(run.budgetRequest.steps()),
                    Instant.now().plus(WAITING_TTL)));
        } else {
            answer.put("user_instructions", instructions);
        }
        try {
            update.set("answers." + callId, AgentToolRegistry.JSON.writeValueAsString(answer));
        } catch (com.fasterxml.jackson.core.JsonProcessingException exception) {
            throw new IllegalStateException(exception);
        }
        boolean saved = store.updateWhere(new Query(Criteria.where("_id").is(run.id)
                .and("status").in(AgentRunStatus.ACTIVE).and("budgetRequest.callId").is(callId)), update);
        if (saved) {
            metrics.count("framepost.agent.budgets", "decision", approve ? "approved" : "rejected");
            store.wake(run.id);
        }
        return saved;
    }

    /** Stops runs the user left waiting. */
    public void expireStale() {
        store.waitingSince(Instant.now().minus(WAITING_TTL)).forEach(this::cancel);
    }

    @Override
    public void historyTruncated(String conversationId, List<String> messageIds) {
        store.byConversation(conversationId).stream()
                .filter(run -> messageIds.contains(run.userMessageId) || messageIds.contains(run.replyMessageId))
                .forEach(run -> {
                    // Nothing is left to attach the run's cards to.
                    end(run.id, AgentRunStatus.CANCELLED, null, new Update(), before -> null);
                    store.deleteRun(run.id);
                });
    }

    @Override
    public void conversationDeleted(String conversationId) {
        store.deleteConversation(conversationId);
    }

    private RunView view(AgentRun run) {
        User user = users.findById(run.userId).orElseThrow();
        List<AgentAction> rows = store.actions(run.id);
        List<String> generated = rows.stream()
                .filter(action -> action.status == AgentAction.Status.SUCCEEDED)
                .map(action -> action.generationId)
                .toList();
        Map<String, GenerationResponse> results = new java.util.HashMap<>();
        if (!generated.isEmpty()) {
            try {
                generations.getMany(user, run.pageId, generated)
                        .forEach(generation -> results.put(generation.id(), generation));
            } catch (ResponseStatusException exception) {
                // The page may be gone; the cards still show without previews.
            }
        }
        List<ActionView> actionViews = rows.stream().map(action -> new ActionView(action.id, action.toolName,
                action.status, action.approved, action.workflowKey, action.params, action.estimatedCredits,
                action.actualCredits, action.productionId, action.generationId, action.error, action.expiresAt,
                results.get(action.generationId))).toList();
        return new RunView(run.id, run.conversationId, run.status, run.mode, run.model, run.productionId,
                run.userMessageId, run.replyMessageId, run.replyText, run.plan, run.activity, run.question,
                run.budgetRequest, run.budget, run.proposals, run.steering, run.queued, run.limitReached, run.error,
                run.nextEventSequence, run.createdAt, run.finishedAt, actionViews, credits.balance(run.userId),
                contexts.find(run.contextSnapshotId, run.userId));
    }
}
