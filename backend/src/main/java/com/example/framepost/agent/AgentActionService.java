package com.example.framepost.agent;

import static com.example.framepost.agent.AgentToolRegistry.JSON;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import jakarta.annotation.PreDestroy;

import com.fasterxml.jackson.databind.JsonNode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.auth.User;
import com.example.framepost.auth.UserRepository;
import com.example.framepost.generation.ContentGeneration;
import com.example.framepost.generation.GenerationResponse;
import com.example.framepost.generation.GenerationService;
import com.example.framepost.production.ProductionService;

/**
 * Lifecycle of paid tool calls. Every move between states is conditional on the previous one, so a call is
 * submitted at most once whatever is repeated, raced or restarted; paid calls are never retried.
 */
@Service
public class AgentActionService {

    static final Duration APPROVAL_TTL = Duration.ofHours(24);
    private static final Duration SUBMISSION_TIMEOUT = Duration.ofMinutes(120);
    private static final Logger log = LoggerFactory.getLogger(AgentActionService.class);

    private final AgentStore store;
    private final AgentEventStream events;
    private final ApprovalPolicy policy;
    private final List<PaidTool> tools;
    private final GenerationService generations;
    private final ProductionService productions;
    private final UserRepository users;
    private final AgentMetrics metrics;
    private final ExecutorService submissions = Executors.newVirtualThreadPerTaskExecutor();

    public AgentActionService(AgentStore store, AgentEventStream events, ApprovalPolicy policy, List<PaidTool> tools,
            GenerationService generations, ProductionService productions, UserRepository users, AgentMetrics metrics) {
        this.store = store;
        this.events = events;
        this.policy = policy;
        this.tools = tools;
        this.generations = generations;
        this.productions = productions;
        this.users = users;
        this.metrics = metrics;
    }

    @PreDestroy
    void shutdown() {
        submissions.shutdown();
    }

    // Engine

    /** Moves the call as far as it can go now: an output for the model, or what the run has to wait for. */
    public AgentTool.ToolResult dispatch(AgentTool.ToolContext context, PaidTool tool, JsonNode arguments) {
        AgentRun run = context.run();
        String actionId = run.id + ":" + context.callId();
        AgentAction action = store.action(actionId).orElseGet(() -> propose(actionId, context, tool, arguments));

        if (action.status == AgentAction.Status.PENDING && !action.approved) {
            if (!autoApprove(run, action)) {
                events.publish(run.id, "approval_required", Map.of("actionId", action.id));
                return AgentTool.ToolResult.waiting(AgentRunStatus.WAITING_APPROVAL);
            }
            action = reload(actionId);
        }
        if (action.status == AgentAction.Status.PENDING) {
            AgentTool.ToolResult blocked = execute(context, tool, action);
            if (blocked != null) {
                return blocked;
            }
        } else if (action.status == AgentAction.Status.EXECUTING) {
            reconcile(actionId);
        }
        action = reload(actionId);
        return action.status == AgentAction.Status.EXECUTING
                ? AgentTool.ToolResult.waiting(AgentRunStatus.WAITING_GENERATION)
                : AgentTool.ToolResult.done(output(action));
    }

    private AgentAction propose(String actionId, AgentTool.ToolContext context, PaidTool tool, JsonNode arguments) {
        PaidTool.PaidPlan plan = tool.plan(context, arguments);
        AgentRun run = context.run();
        AgentAction action = new AgentAction();
        action.id = actionId;
        action.runId = run.id;
        action.callId = context.callId();
        action.userId = run.userId;
        action.pageId = run.pageId;
        action.conversationId = run.conversationId;
        action.toolName = tool.name();
        action.status = AgentAction.Status.PENDING;
        apply(action, plan);
        action.generationId = java.util.UUID.randomUUID().toString();
        action.createdAt = Instant.now();
        action.updatedAt = action.createdAt;
        action.expiresAt = action.createdAt.plus(APPROVAL_TTL);
        store.insertAction(action);
        return action;
    }

    private static void apply(AgentAction action, PaidTool.PaidPlan plan) {
        action.workflowKey = plan.workflowKey();
        action.instanceType = plan.instanceType();
        action.params = plan.params();
        action.productionId = plan.productionId();
        action.estimatedCredits = plan.estimatedCredits();
    }

    private boolean autoApprove(AgentRun run, AgentAction action) {
        if (action.error != null || !policy.reserve(run, action.toolName, action.workflowKey,
                action.estimatedCredits)) {
            return false;
        }
        boolean approved = store.transition(action.id, AgentAction.Status.PENDING, false, new Update()
                .set("approved", true).set("approvedCredits", action.estimatedCredits)
                .set("reservedCredits", action.estimatedCredits));
        if (!approved) {
            policy.adjust(run.id, -action.estimatedCredits);
        }
        return approved;
    }

    /** Submits an approved call. Returns a result only when the run has to stop here. */
    private AgentTool.ToolResult execute(AgentTool.ToolContext context, PaidTool tool, AgentAction action) {
        AgentRun run = context.run();
        int paidCalls = store.find(run.id).map(current -> current.paidCalls).orElse(0);
        if (paidCalls >= run.limits.paidCalls()) {
            abandon(action, AgentAction.Status.FAILED, "The limit of paid calls for this task was reached");
            return null;
        }

        PaidTool.PaidPlan fresh;
        try {
            fresh = tool.plan(context, JSON.valueToTree(action.params));
        } catch (ResponseStatusException exception) {
            abandon(action, AgentAction.Status.FAILED, exception.getReason());
            return null;
        }
        if (action.approvedCredits != null && fresh.estimatedCredits() != null
                && fresh.estimatedCredits() > action.approvedCredits) {
            if (store.transition(action.id, AgentAction.Status.PENDING, true, new Update()
                    .set("approved", false).set("estimatedCredits", fresh.estimatedCredits())
                    .set("error", "The price went up since you approved it").unset("reservedCredits"))) {
                release(action);
                events.publish(run.id, "approval_required", Map.of("actionId", action.id));
            }
            return AgentTool.ToolResult.waiting(AgentRunStatus.WAITING_APPROVAL);
        }

        if (!store.transition(action.id, AgentAction.Status.PENDING, true,
                new Update().set("status", AgentAction.Status.EXECUTING).unset("error"))) {
            return null;
        }
        store.updateOwned(run.id, run.leaseOwner, new Update().inc("paidCalls", 1));
        metrics.count("framepost.agent.paid_calls", "tool", tool.name());
        events.publish(run.id, "tool_started", Map.of("callId", context.callId(), "name", tool.name(),
                "label", tool.label(JSON.valueToTree(action.params))));
        if (tool.blocking()) {
            submissions.submit(() -> submit(context, tool, action));
        } else {
            submit(context, tool, action);
        }
        return null;
    }

    private void submit(AgentTool.ToolContext context, PaidTool tool, AgentAction action) {
        try {
            tool.submit(context, action);
            if (!tool.blocking()) {
                // Items still processing already show in the production.
                addToProduction(context.user(), action);
            }
            reconcile(action.id);
        } catch (RuntimeException exception) {
            submissionFailed(context.user(), action, exception);
        }
    }

    private void submissionFailed(User user, AgentAction action, RuntimeException exception) {
        String reason = exception instanceof ResponseStatusException status ? status.getReason()
                : "The generation could not be started";
        log.warn("Agent action {} failed to submit: {}", action.id, reason, exception);
        if (exception instanceof ResponseStatusException status
                && status.getStatusCode() == HttpStatus.PAYMENT_REQUIRED) {
            // Nothing was submitted; the user can add credits and approve again.
            if (store.transition(action.id, AgentAction.Status.EXECUTING, null, new Update()
                    .set("status", AgentAction.Status.PENDING).set("approved", false).set("error", reason)
                    .unset("reservedCredits"))) {
                release(action);
                events.publish(action.runId, "approval_required", Map.of("actionId", action.id));
                store.wake(action.runId);
            }
            return;
        }
        if (exists(user, action)) {
            reconcile(action.id);
        } else {
            fail(action, reason);
        }
    }

    // Completion

    public void onGeneration(String generationId) {
        store.executingAction(generationId).ifPresent(action -> reconcile(action.id));
    }

    /** Brings an executing action up to date with its generation. Safe to call repeatedly. */
    public void reconcile(String actionId) {
        AgentAction action = store.action(actionId).orElse(null);
        if (action == null || action.status != AgentAction.Status.EXECUTING) {
            return;
        }
        User user = users.findById(action.userId).orElse(null);
        if (user == null) {
            fail(action, "The account is no longer available");
            return;
        }
        GenerationResponse generation;
        try {
            generation = generations.get(user, action.pageId, action.generationId);
        } catch (ResponseStatusException exception) {
            if (action.updatedAt.plus(SUBMISSION_TIMEOUT).isBefore(Instant.now())) {
                fail(action, "The generation was interrupted and was not retried");
            }
            return;
        }
        if (generation.status() == ContentGeneration.Status.COMPLETED) {
            succeed(user, action, generation);
        } else if (generation.status() == ContentGeneration.Status.FAILED) {
            fail(action, generation.error() == null ? "The generation failed" : generation.error());
        }
    }

    private void succeed(User user, AgentAction action, GenerationResponse generation) {
        Long actual = generation.actualCredits() != null ? generation.actualCredits() : action.estimatedCredits;
        Update update = new Update().set("status", AgentAction.Status.SUCCEEDED);
        if (actual != null) {
            update.set("actualCredits", actual);
        }
        if (!store.transition(action.id, AgentAction.Status.EXECUTING, null, update)) {
            return;
        }
        if (action.reservedCredits != null && actual != null) {
            policy.adjust(action.runId, actual - action.reservedCredits);
        }
        addToProduction(user, action);
        finished(action, true);
    }

    private void fail(AgentAction action, String reason) {
        if (store.transition(action.id, AgentAction.Status.EXECUTING, null,
                new Update().set("status", AgentAction.Status.FAILED).set("error", reason))) {
            release(action);
            finished(action, false);
        }
    }

    private void finished(AgentAction action, boolean succeeded) {
        metrics.count("framepost.agent.actions", "outcome", succeeded ? "succeeded" : "failed");
        events.publish(action.runId, "tool_finished",
                Map.of("callId", action.callId, "ok", succeeded, "actionId", action.id));
        store.wake(action.runId);
    }

    private boolean exists(User user, AgentAction action) {
        try {
            generations.get(user, action.pageId, action.generationId);
            return true;
        } catch (ResponseStatusException exception) {
            return false;
        }
    }

    private void addToProduction(User user, AgentAction action) {
        if (action.productionId == null) {
            return;
        }
        try {
            productions.addItem(user, action.pageId, action.productionId, action.generationId);
        } catch (ResponseStatusException exception) {
            if (exception.getStatusCode() != HttpStatus.CONFLICT) {
                log.warn("Could not add generation {} to production {}", action.generationId, action.productionId,
                        exception);
                return;
            }
        }
        events.publish(action.runId, "production_updated", Map.of("productionId", action.productionId));
    }

    // User decisions

    public void approve(AgentRun run, String actionId) {
        AgentAction action = pending(run, actionId);
        Long reserve = run.budget == null ? null : action.estimatedCredits;
        Update update = new Update().set("approved", true).unset("error");
        if (action.estimatedCredits != null) {
            update.set("approvedCredits", action.estimatedCredits);
        }
        if (reserve != null) {
            update.set("reservedCredits", reserve);
        }
        if (!store.transition(actionId, AgentAction.Status.PENDING, false, update)) {
            throw conflict();
        }
        if (reserve != null) {
            policy.adjust(run.id, reserve);
        }
        metrics.count("framepost.agent.approvals", "decision", "approved");
        store.wake(run.id);
    }

    public void edit(AgentRun run, User user, String actionId, Map<String, Object> changes) {
        AgentAction action = pending(run, actionId);
        PaidTool tool = tools.stream().filter(candidate -> candidate.name().equals(action.toolName)).findFirst()
                .orElseThrow(AgentActionService::conflict);
        Map<String, Object> params = new LinkedHashMap<>(action.params);
        params.putAll(changes);
        PaidTool.PaidPlan plan = tool.plan(new AgentTool.ToolContext(run, user, action.callId),
                JSON.valueToTree(params));
        Update update = new Update().set("params", plan.params()).set("workflowKey", plan.workflowKey())
                .set("instanceType", plan.instanceType()).set("productionId", plan.productionId())
                .set("estimatedCredits", plan.estimatedCredits()).unset("error");
        if (!store.transition(actionId, AgentAction.Status.PENDING, false, update)) {
            throw conflict();
        }
        events.publish(run.id, "approval_required", Map.of("actionId", actionId));
    }

    public void reject(AgentRun run, String actionId, String instructions) {
        pending(run, actionId);
        String reason = instructions == null || instructions.isBlank() ? null : instructions.trim();
        if (!store.transition(actionId, AgentAction.Status.PENDING, false,
                new Update().set("status", AgentAction.Status.REJECTED).set("error", reason))) {
            throw conflict();
        }
        metrics.count("framepost.agent.approvals", "decision", "rejected");
        store.wake(run.id);
    }

    public void rejectAllPending(AgentRun run, String instructions) {
        store.actions(run.id).stream()
                .filter(action -> action.status == AgentAction.Status.PENDING && !action.approved)
                .forEach(action -> abandon(action, AgentAction.Status.REJECTED, instructions));
    }

    /** Called when a run ends: proposals nobody can act on any more are closed. */
    public void cancelPending(String runId) {
        store.actions(runId).stream()
                .filter(action -> action.status == AgentAction.Status.PENDING)
                .forEach(action -> abandon(action, AgentAction.Status.CANCELLED, null));
    }

    /** Reconciles anything a missed notification or a restart left behind, and expires old proposals. */
    public void sweep() {
        store.actionsIn(AgentAction.Status.EXECUTING).forEach(action -> reconcile(action.id));
        store.actionsIn(AgentAction.Status.PENDING).stream()
                .filter(action -> action.expiresAt.isBefore(Instant.now()))
                .forEach(action -> {
                    abandon(action, AgentAction.Status.EXPIRED, "The approval request expired");
                    store.wake(action.runId);
                });
    }

    private void abandon(AgentAction action, AgentAction.Status status, String reason) {
        if (store.transition(action.id, AgentAction.Status.PENDING, null,
                new Update().set("status", status).set("error", reason))) {
            release(action);
        }
    }

    private void release(AgentAction action) {
        Long reserved = store.action(action.id).map(current -> current.reservedCredits).orElse(null);
        if (reserved == null) {
            reserved = action.reservedCredits;
        }
        if (reserved != null) {
            policy.adjust(action.runId, -reserved);
        }
    }

    private AgentAction pending(AgentRun run, String actionId) {
        AgentAction action = store.action(actionId)
                .filter(found -> found.runId.equals(run.id))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Action not found"));
        if (action.status != AgentAction.Status.PENDING || action.approved || run.status.terminal()) {
            throw conflict();
        }
        return action;
    }

    private static ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "This request was already decided");
    }

    private AgentAction reload(String actionId) {
        return store.action(actionId).orElseThrow();
    }

    private static Map<String, Object> output(AgentAction action) {
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("status", action.status.name().toLowerCase(java.util.Locale.ROOT));
        if (action.status == AgentAction.Status.SUCCEEDED) {
            output.put("generation_id", action.generationId);
            output.put("production_id", action.productionId);
            output.put("credits", action.actualCredits);
        } else if (action.status == AgentAction.Status.REJECTED) {
            output.put("user_instructions", action.error);
        } else {
            output.put("error", action.error);
        }
        return output;
    }
}
