package com.example.framepost.agent;

import static com.example.framepost.agent.AgentToolRegistry.JSON;
import static com.example.framepost.agent.AgentToolRegistry.object;
import static com.example.framepost.agent.AgentToolRegistry.property;
import static com.example.framepost.agent.AgentToolRegistry.shorten;
import static com.example.framepost.agent.AgentToolRegistry.text;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Tools that talk to the user: questions, the task list and the budget request. */
public final class InteractionTools {

    private static final int MAX_STEPS = 20;
    private static final List<String> PLAN_STATES = List.of("pending", "in_progress", "done", "blocked");

    private InteractionTools() {
    }

    private static ResponseStatusException invalid(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }

    @Component
    public static class AskUser implements AgentTool {

        private final AgentStore store;
        private final AgentEventStream events;

        public AskUser(AgentStore store, AgentEventStream events) {
            this.store = store;
            this.events = events;
        }

        @Override
        public String name() {
            return "ask_user";
        }

        @Override
        public String description() {
            return "Ask the user one question and wait for the answer. Use only when you cannot continue "
                    + "without it.";
        }

        @Override
        public ObjectNode parameters() {
            ObjectNode schema = object("question");
            property(schema, "question", "string", null);
            property(schema, "choices", "array", "Up to 6 suggested answers").putObject("items").put("type", "string");
            return schema;
        }

        @Override
        public String label(JsonNode arguments) {
            return "Asking a question";
        }

        @Override
        public ToolResult execute(ToolContext context, JsonNode arguments) {
            AgentRun run = context.run();
            String answer = run.answers.get(context.callId());
            if (answer != null) {
                return ToolResult.done(Map.of("answer", answer));
            }
            if (run.question == null || !run.question.callId().equals(context.callId())) {
                String question = text(arguments, "question");
                if (question == null) {
                    throw invalid("A question is required");
                }
                List<String> choices = new ArrayList<>();
                arguments.path("choices").forEach(choice -> choices.add(shorten(choice.asText(), 200)));
                store.updateOwned(run.id, run.leaseOwner, new Update().set("question", new AgentRun.Question(
                        context.callId(), shorten(question, 2000), choices.stream().limit(6).toList())));
                events.publish(run.id, "question", Map.of("callId", context.callId()));
            }
            return ToolResult.waiting(AgentRunStatus.WAITING_INPUT);
        }
    }

    @Component
    public static class UpdatePlan implements AgentTool {

        private final AgentStore store;
        private final AgentEventStream events;

        public UpdatePlan(AgentStore store, AgentEventStream events) {
            this.store = store;
            this.events = events;
        }

        @Override
        public String name() {
            return "update_plan";
        }

        @Override
        public String description() {
            return "Show the user a task checklist for multi-step work. Send the whole list each time.";
        }

        @Override
        public ObjectNode parameters() {
            ObjectNode schema = object("steps");
            ObjectNode item = property(schema, "steps", "array", null).putObject("items");
            item.put("type", "object");
            ObjectNode properties = item.putObject("properties");
            properties.putObject("text").put("type", "string");
            ObjectNode status = properties.putObject("status").put("type", "string");
            PLAN_STATES.forEach(status.putArray("enum")::add);
            item.putArray("required").add("text").add("status");
            return schema;
        }

        @Override
        public String label(JsonNode arguments) {
            return "Updating the task list";
        }

        @Override
        public ToolResult execute(ToolContext context, JsonNode arguments) {
            List<AgentRun.PlanItem> plan = new ArrayList<>();
            for (JsonNode step : arguments.path("steps")) {
                String status = step.path("status").asText();
                plan.add(new AgentRun.PlanItem(shorten(step.path("text").asText(), 200),
                        PLAN_STATES.contains(status) ? status : "pending"));
            }
            if (plan.size() > MAX_STEPS) {
                throw invalid("At most " + MAX_STEPS + " steps");
            }
            store.updateOwned(context.run().id, context.run().leaseOwner, new Update().set("plan", plan));
            events.publish(context.run().id, "plan_updated", Map.of());
            return ToolResult.done(Map.of("status", "updated"));
        }
    }

    @Component
    public static class RequestBudget implements AgentTool {

        private final AgentStore store;
        private final AgentEventStream events;
        private final List<PaidTool> paidTools;

        public RequestBudget(AgentStore store, AgentEventStream events, List<PaidTool> paidTools) {
            this.store = store;
            this.events = events;
            this.paidTools = paidTools;
        }

        @Override
        public String name() {
            return "request_budget";
        }

        @Override
        public String description() {
            return "Ask the user to approve a credit budget covering every generation you plan to run. Call it "
                    + "once, before the first generation. Generations outside the approved list still need "
                    + "approval one by one.";
        }

        @Override
        public ObjectNode parameters() {
            ObjectNode schema = object("steps");
            ObjectNode item = property(schema, "steps", "array", "One entry per planned generation").putObject("items");
            item.put("type", "object");
            ObjectNode properties = item.putObject("properties");
            properties.putObject("description").put("type", "string");
            ObjectNode tool = properties.putObject("tool").put("type", "string");
            tool.putArray("enum").add("generate_image").add("generate_video");
            properties.putObject("arguments").put("type", "object")
                    .put("description", "The arguments you will pass to the tool");
            item.putArray("required").add("description").add("tool").add("arguments");
            return schema;
        }

        @Override
        public boolean available(AgentRun run) {
            return run.mode == AgentMode.BUDGET;
        }

        @Override
        public String label(JsonNode arguments) {
            return "Preparing a budget request";
        }

        @Override
        public ToolResult execute(ToolContext context, JsonNode arguments) {
            AgentRun run = context.run();
            String answer = run.answers.get(context.callId());
            if (answer != null) {
                try {
                    return ToolResult.done(JSON.readTree(answer));
                } catch (com.fasterxml.jackson.core.JsonProcessingException exception) {
                    throw new IllegalStateException(exception);
                }
            }
            if (run.budgetRequest == null || !run.budgetRequest.callId().equals(context.callId())) {
                if (run.budget != null) {
                    throw invalid("A budget was already approved for this task");
                }
                List<AgentRun.BudgetStep> steps = new ArrayList<>();
                for (JsonNode step : arguments.path("steps")) {
                    String name = step.path("tool").asText();
                    PaidTool tool = paidTools.stream()
                            .filter(candidate -> candidate.name().equals(name) && candidate.available(run))
                            .findFirst().orElseThrow(() -> invalid("Unknown generation tool: " + name));
                    PaidTool.PaidPlan plan = tool.plan(context, step.path("arguments"));
                    steps.add(new AgentRun.BudgetStep(shorten(step.path("description").asText(), 200), name,
                            plan.workflowKey(), plan.estimatedCredits()));
                }
                if (steps.isEmpty() || steps.size() > MAX_STEPS) {
                    throw invalid("A budget needs between 1 and " + MAX_STEPS + " steps");
                }
                Long total = steps.stream().map(AgentRun.BudgetStep::estimatedCredits).anyMatch(Objects::isNull)
                        ? null
                        : steps.stream().mapToLong(AgentRun.BudgetStep::estimatedCredits).sum();
                store.updateOwned(run.id, run.leaseOwner, new Update().set("budgetRequest",
                        new AgentRun.BudgetRequest(context.callId(), steps, total)));
                events.publish(run.id, "budget_requested", Map.of("callId", context.callId()));
            }
            return ToolResult.waiting(AgentRunStatus.WAITING_APPROVAL);
        }

        /** The generators a budget covers: the image tool, or one video workflow. */
        static List<String> allowedKeys(List<AgentRun.BudgetStep> steps) {
            Set<String> keys = new LinkedHashSet<>();
            steps.forEach(step -> keys.add(ApprovalPolicy.budgetKey(step.tool(), step.workflowKey())));
            return List.copyOf(keys);
        }
    }
}
