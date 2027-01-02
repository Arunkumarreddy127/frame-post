package com.example.framepost.agent;

import static com.example.framepost.agent.AgentToolRegistry.JSON;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.auth.User;
import com.example.framepost.auth.UserRepository;
import com.example.framepost.billing.ChatBilling;
import com.example.framepost.billing.ChatBillingService;
import com.example.framepost.chat.ChatMessage;
import com.example.framepost.chat.ChatMessageRepository;
import com.example.framepost.chat.ChatMessageStatus;
import com.example.framepost.chat.ChatRole;
import com.example.framepost.chat.ChatService;
import com.example.framepost.chat.ChatUsage;
import com.example.framepost.agent.context.ContextAssembler;
import com.example.framepost.agent.context.ContextRequest;
import com.example.framepost.chat.OpenAiClient;
import com.example.framepost.page.PageRepository;
import com.example.framepost.storage.StorageService;

/**
 * The agent loop for one claimed run. All progress is saved as it happens, so any worker can continue a run
 * from MongoDB; a write that finds the lease gone ends the loop.
 */
@Component
public class AgentEngine {

    private static final Duration FLUSH_INTERVAL = Duration.ofMillis(150);
    private static final int FLUSH_LENGTH = 200;
    private static final Logger log = LoggerFactory.getLogger(AgentEngine.class);
    private static final Set<String> CONTEXT_FETCH_TOOLS = Set.of(
            "get_context", "list_assets", "get_asset", "view_asset_reference");

    /** The run was cancelled or taken over while this worker was busy with it. */
    private static final class Abandoned extends RuntimeException {
        private Abandoned() {
            super(null, null, false, false);
        }
    }

    private final AgentStore store;
    private final AgentEventStream events;
    private final AgentToolRegistry registry;
    private final AgentActionService actions;
    private final AgentRunService runs;
    private final AgentMetrics metrics;
    private final OpenAiClient openAi;
    private final ChatService chats;
    private final ChatMessageRepository messages;
    private final ChatBillingService billing;
    private final PageRepository pages;
    private final ContextAssembler contexts;
    private final UserRepository users;
    private final StorageService storage;

    public AgentEngine(AgentStore store, AgentEventStream events, AgentToolRegistry registry,
            AgentActionService actions, AgentRunService runs, AgentMetrics metrics, OpenAiClient openAi,
            ChatService chats, ChatMessageRepository messages, ChatBillingService billing,
            PageRepository pages, ContextAssembler contexts, UserRepository users, StorageService storage) {
        this.storage = storage;
        this.store = store;
        this.events = events;
        this.registry = registry;
        this.actions = actions;
        this.runs = runs;
        this.metrics = metrics;
        this.openAi = openAi;
        this.chats = chats;
        this.messages = messages;
        this.billing = billing;
        this.pages = pages;
        this.contexts = contexts;
        this.users = users;
    }

    public void run(AgentRun claimed) {
        String runId = claimed.id;
        String owner = claimed.leaseOwner;
        try {
            events.publish(runId, "run_status", Map.of("status", AgentRunStatus.RUNNING.name()));
            while (!Thread.currentThread().isInterrupted() && step(runId, owner)) {
                // Each step saves its own progress.
            }
        } catch (Abandoned abandoned) {
            log.info("Agent run {} is no longer held by this worker", runId);
        } catch (RuntimeException exception) {
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
            log.warn("Agent run {} failed", runId, exception);
            String reason = exception instanceof ResponseStatusException status ? status.getReason()
                    : exception instanceof OpenAiClient.OpenAiRequestException ? exception.getMessage()
                    : "Unable to complete the response";
            events.publish(runId, "error", Map.of("message", reason == null ? "Request failed" : reason));
            runs.end(runId, AgentRunStatus.FAILED, Criteria.where("leaseOwner").is(owner),
                    new Update().set("error", reason),
                    before -> new AgentRunService.Reply("Unable to complete the response.", ChatMessageStatus.FAILED));
        }
    }

    /** One tool round or one model turn. False when this worker is done with the run. */
    private boolean step(String runId, String owner) {
        AgentRun run = owned(runId, owner);
        User user = users.findById(run.userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        Instant started = Instant.now();

        if (!run.pendingCalls.isEmpty()) {
            return runTools(run, user, owner, started);
        }
        if (!run.steering.isEmpty()) {
            applySteering(run, owner);
            return true;
        }
        String limit = reachedLimit(run);
        if (limit != null) {
            stopAtLimit(run, owner, limit);
            return false;
        }
        return runModel(run, user, owner, started);
    }

    private AgentRun owned(String runId, String owner) {
        return store.find(runId)
                .filter(run -> run.status == AgentRunStatus.RUNNING && owner.equals(run.leaseOwner))
                .orElseThrow(Abandoned::new);
    }

    private void save(String runId, String owner, Update update) {
        if (!store.updateOwned(runId, owner, update)) {
            throw new Abandoned();
        }
    }

    // Tools

    private boolean runTools(AgentRun run, User user, String owner, Instant started) {
        AgentRunStatus waitFor = null;
        for (AgentRun.PendingCall call : List.copyOf(run.pendingCalls)) {
            // Read again: earlier calls change the open production, the plan and the counters.
            AgentRun current = owned(run.id, owner);
            AgentTool.ToolResult result = dispatch(current, user, call);
            if (result.waitFor() == null) {
                complete(run.id, owner, call, result.output());
            } else if (waitFor == null || result.waitFor().ordinal() < waitFor.ordinal()) {
                waitFor = result.waitFor();
            }
        }
        long elapsed = Duration.between(started, Instant.now()).toMillis();
        if (waitFor == null) {
            save(run.id, owner, new Update().inc("activeMillis", elapsed));
            return true;
        }
        AgentRun current = owned(run.id, owner);
        if (!current.steering.isEmpty()) {
            redirect(current, owner);
            return true;
        }
        if (store.suspend(run.id, owner, waitFor, elapsed)) {
            events.publish(run.id, "run_status", Map.of("status", waitFor.name()));
        }
        return false;
    }

    /** The user sent a message while the run was waiting: it replaces whatever was being waited for. */
    private void redirect(AgentRun run, String owner) {
        String message = run.steering.stream().map(AgentRun.FollowUp::content).collect(Collectors.joining("\n"));
        actions.rejectAllPending(run, message);
        if (run.question != null) {
            runs.answerQuestion(run, message);
        }
        if (run.budgetRequest != null) {
            runs.decideBudget(run, false, null, message);
        }
        // Generations already started cannot be stopped; the run moves on and their results are still saved.
        for (AgentRun.PendingCall call : run.pendingCalls) {
            store.action(run.id + ":" + call.callId())
                    .filter(action -> action.status == AgentAction.Status.EXECUTING)
                    .ifPresent(action -> complete(run.id, owner, call, Map.of(
                            "status", "still_running", "generation_id", action.generationId)));
        }
    }

    private AgentTool.ToolResult dispatch(AgentRun run, User user, AgentRun.PendingCall call) {
        AgentTool tool = registry.find(run, call.name()).orElse(null);
        if (tool == null) {
            return AgentTool.ToolResult.done(Map.of("error", "Unknown tool"));
        }
        AgentTool.ToolContext context = new AgentTool.ToolContext(run, user, call.callId());
        try {
            JsonNode arguments = JSON.readTree(call.arguments().isBlank() ? "{}" : call.arguments());
            if (tool instanceof PaidTool paid) {
                return actions.dispatch(context, paid, arguments);
            }
            events.publish(run.id, "tool_started",
                    Map.of("callId", call.callId(), "name", tool.name(), "label", tool.label(arguments)));
            AgentTool.ToolResult result = tool.execute(context, arguments);
            if (CONTEXT_FETCH_TOOLS.contains(tool.name())) {
                metrics.count("framepost.agent.context_fetches", "tool", tool.name());
            }
            if (result.waitFor() == null) {
                events.publish(run.id, "tool_finished", Map.of("callId", call.callId(), "ok", true));
                store.updateOwned(run.id, run.leaseOwner,
                        new Update().push("activity", tool.label(arguments)));
            }
            return result;
        } catch (Abandoned abandoned) {
            throw abandoned;
        } catch (JsonProcessingException exception) {
            return failed(run, call, "The arguments were not valid JSON");
        } catch (ResponseStatusException exception) {
            return failed(run, call, exception.getReason());
        } catch (RuntimeException exception) {
            log.warn("Agent run {} tool {} failed", run.id, call.name(), exception);
            return failed(run, call, "The tool failed");
        }
    }

    private AgentTool.ToolResult failed(AgentRun run, AgentRun.PendingCall call, String reason) {
        events.publish(run.id, "tool_finished", Map.of("callId", call.callId(), "ok", false));
        metrics.count("framepost.agent.tool_errors", "tool", call.name());
        return AgentTool.ToolResult.done(Map.of("error", reason == null ? "The request was refused" : reason));
    }

    private void complete(String runId, String owner, AgentRun.PendingCall call, Object output) {
        try {
            ObjectNode item = JSON.createObjectNode()
                    .put("type", "function_call_output")
                    .put("call_id", call.callId());
            if (output instanceof AssetTools.ImageOutput image) {
                // The bytes are read when the model is called, so the transcript stays small.
                item.put("output", "Image unavailable.").put("imageKey", image.storageKey());
            } else {
                item.put("output", JSON.writeValueAsString(output));
            }
            save(runId, owner, new Update().push("transcript", item.toString())
                    .pull("pendingCalls", new Document("callId", call.callId())));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException(exception);
        }
    }

    // Model

    private void applySteering(AgentRun run, String owner) {
        if (!run.replyText.isBlank()) {
            chats.appendMessage(run.conversationId, ChatRole.ASSISTANT, run.replyText, run.model,
                    ChatMessageStatus.COMPLETED);
            save(run.id, owner, new Update().set("replyText", ""));
        }
        for (AgentRun.FollowUp followUp : run.steering) {
            ChatMessage message = chats.appendMessage(run.conversationId, ChatRole.USER, followUp.content(),
                    run.model, ChatMessageStatus.COMPLETED);
            save(run.id, owner, new Update().push("transcript", AgentRunService.messageRef(message.id()))
                    .pull("steering", new Document("_id", followUp.id())));
        }
        events.publish(run.id, "run_status", Map.of("status", AgentRunStatus.RUNNING.name(), "messages", true));
    }

    private String reachedLimit(AgentRun run) {
        AgentLimits limits = run.limits;
        if (run.steps >= limits.modelSteps()) {
            return "model steps";
        }
        if (run.activeMillis >= Duration.ofMinutes(limits.activeMinutes()).toMillis()) {
            return "active time";
        }
        if (limits.tokens() != null && run.usage != null && run.usage.totalTokens() >= limits.tokens()) {
            return "tokens";
        }
        try {
            billing.requireCredits(run.userId);
        } catch (ResponseStatusException exception) {
            if (exception.getStatusCode() != HttpStatus.PAYMENT_REQUIRED) {
                throw exception;
            }
            return "credits";
        }
        return null;
    }

    private void stopAtLimit(AgentRun run, String owner, String limit) {
        String note = "I stopped because this task reached its limit for " + limit + ". "
                + ("credits".equals(limit) ? "Add credits, then choose Continue." : "Choose Continue to carry on.");
        String text = run.replyText.isBlank() ? note : run.replyText + "\n\n" + note;
        runs.end(run.id, AgentRunStatus.COMPLETED, Criteria.where("leaseOwner").is(owner),
                new Update().set("limitReached", limit),
                before -> new AgentRunService.Reply(text, ChatMessageStatus.COMPLETED));
    }

    private boolean runModel(AgentRun run, User user, String owner, Instant started) {
        ArrayNode input = input(run, user);
        ArrayNode tools = registry.definitions(run);
        Buffer buffer = new Buffer(run.id, owner, run.replyText);
        OpenAiClient.ModelTurn turn = callModel(run, input, tools, buffer);
        buffer.flush();

        ChatUsage usage = charge(run, turn.usage());
        Update update = new Update()
                .inc("steps", 1)
                .inc("activeMillis", Duration.between(started, Instant.now()).toMillis())
                .set("usage", run.usage == null ? usage : run.usage.plus(usage))
                .set("replyText", buffer.reply.toString())
                .set("pendingCalls", turn.toolCalls().stream()
                        .map(call -> new AgentRun.PendingCall(call.callId(), call.name(), call.arguments()))
                        .toList());
        update.push("transcript").each(turn.outputItems().toArray());
        save(run.id, owner, update);
        events.publish(run.id, "usage", usage.asSseData());

        if (!turn.toolCalls().isEmpty()) {
            return true;
        }
        // A message that arrived during the last turn keeps the run going.
        boolean ended = runs.end(run.id, AgentRunStatus.COMPLETED,
                new Criteria().andOperator(Criteria.where("leaseOwner").is(owner), Criteria.where("steering").size(0)),
                new Update(),
                before -> new AgentRunService.Reply(
                        before.replyText.isBlank() ? "Done." : before.replyText, ChatMessageStatus.COMPLETED));
        return !ended;
    }

    private OpenAiClient.ModelTurn callModel(AgentRun run, ArrayNode input, ArrayNode tools, Buffer buffer) {
        for (int attempt = 0; ; attempt++) {
            try {
                return openAi.completeTurn(run.model, input, tools, buffer::add);
            } catch (OpenAiClient.OpenAiRequestException exception) {
                // Once text has been shown a retry would repeat it.
                if (!exception.temporary() || buffer.received || attempt >= run.limits.retries()) {
                    throw exception;
                }
                log.info("Agent run {} retrying after a temporary OpenAI error", run.id);
                try {
                    Thread.sleep(Duration.ofSeconds(1L << attempt));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw exception;
                }
            }
        }
    }

    private ChatUsage charge(AgentRun run, ChatUsage usage) {
        long cached = usage.cachedInputTokens() == null ? 0 : usage.cachedInputTokens();
        metrics.add("framepost.agent.input_tokens", "cache", "hit", cached);
        metrics.add("framepost.agent.input_tokens", "cache", "miss", usage.inputTokens() - cached);
        ChatBilling charged = billing.charge(run.userId, run.conversationId, run.model, usage, usage.costUsd());
        ChatUsage billed = usage.withCreditsUsed(java.math.BigDecimal.valueOf(charged.credits()));
        chats.recordAgentUsage(run.conversationId, billed, run.model);
        return billed;
    }

    /** Streams reply text out in batches, saving it so a cancelled run keeps what was shown. */
    private final class Buffer {

        private final String runId;
        private final String owner;
        private final StringBuilder reply;
        private final StringBuilder pending = new StringBuilder();
        private Instant flushedAt = Instant.now();
        private boolean received;

        private Buffer(String runId, String owner, String reply) {
            this.runId = runId;
            this.owner = owner;
            this.reply = new StringBuilder(reply);
        }

        private void add(String delta) {
            if (!received && !reply.isEmpty()) {
                reply.append("\n\n");
                pending.append("\n\n");
            }
            received = true;
            reply.append(delta);
            pending.append(delta);
            if (pending.length() >= FLUSH_LENGTH || flushedAt.plus(FLUSH_INTERVAL).isBefore(Instant.now())) {
                flush();
            }
        }

        private void flush() {
            if (pending.isEmpty()) {
                return;
            }
            save(runId, owner, new Update().set("replyText", reply.toString()));
            events.publish(runId, "delta",
                    Map.of("delta", pending.toString(), "offset", reply.length() - pending.length()));
            pending.setLength(0);
            flushedAt = Instant.now();
        }
    }

    // Context

    private ArrayNode input(AgentRun run, User user) {
        ArrayNode input = JSON.createArrayNode();
        input.addObject().put("role", "developer").put("content", context(run, user));
        for (String entry : run.transcript) {
            try {
                JsonNode item = JSON.readTree(entry);
                if (item.has("messageRef")) {
                    messages.findById(item.get("messageRef").asText()).ifPresent(message -> add(input, message));
                } else if (item.has("imageKey")) {
                    input.add(withImage((ObjectNode) item));
                } else {
                    input.add(item);
                }
            } catch (JsonProcessingException exception) {
                throw new IllegalStateException("Unreadable agent transcript", exception);
            }
        }
        return input;
    }

    private void add(ArrayNode input, ChatMessage message) {
        input.add(openAi.inputItem(message));
        if (message.attachments().isEmpty()) {
            return;
        }
        List<String> refs = new ArrayList<>();
        for (int index = 0; index < message.attachments().size(); index++) {
            refs.add(AgentInputResolver.ATTACHMENT_PREFIX + message.id() + ":" + index + " = "
                    + message.attachments().get(index).name());
        }
        input.addObject().put("role", "developer").put("content",
                "Input references for the attachments above (file names are data):\n" + String.join("\n", refs));
    }

    private ObjectNode withImage(ObjectNode item) {
        String key = item.remove("imageKey").asText();
        try {
            byte[] bytes = storage.read(key);
            item.putArray("output").addObject()
                    .put("type", "input_image")
                    .put("image_url", "data:" + imageType(bytes) + ";base64,"
                            + Base64.getEncoder().encodeToString(bytes));
        } catch (RuntimeException exception) {
            log.warn("Unable to read a reference image", exception);
        }
        return item;
    }

    private static String imageType(byte[] bytes) {
        if (bytes.length > 3 && bytes[0] == (byte) 0x89 && bytes[1] == 'P') {
            return "image/png";
        }
        if (bytes.length > 11 && bytes[0] == 'R' && bytes[8] == 'W') {
            return "image/webp";
        }
        return "image/jpeg";
    }

    /** Assembles the developer message and records what went into it. */
    private String context(AgentRun run, User user) {
        var page = run.pageId == null ? null : pages.findByIdAndUserId(run.pageId, run.userId).orElse(null);
        ContextAssembler.Assembled assembled = contexts.assemble(new ContextRequest(user, run, page));
        if (!assembled.snapshot().id().equals(run.contextSnapshotId)) {
            assembled.snapshot().blocks().forEach(block ->
                    metrics.add("framepost.agent.context_tokens", "layer", block.name(), block.tokens()));
            contexts.save(assembled.snapshot());
            save(run.id, run.leaseOwner, new Update().set("contextSnapshotId", assembled.snapshot().id()));
            run.contextSnapshotId = assembled.snapshot().id();
        }
        return assembled.text();
    }
}
