package com.example.framepost.agent;

import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;

/** A tool that spends credits. It is proposed, approved and only then submitted, at most once. */
public interface PaidTool extends AgentTool {

    /**
     * @param params the normalized arguments; {@code plan} accepts them again, so a user edit can be merged
     *               into them and planned anew
     * @param estimatedCredits null when no price is known
     */
    record PaidPlan(String workflowKey, String instanceType, Map<String, Object> params, String productionId,
            Long estimatedCredits) {
    }

    /** Validates and prices the call without charging or submitting anything. */
    PaidPlan plan(ToolContext context, JsonNode arguments);

    /** Submits the action under its generation id. */
    void submit(ToolContext context, AgentAction action);

    /** True when {@code submit} blocks until the generation is finished. */
    default boolean blocking() {
        return false;
    }

    @Override
    default ToolResult execute(ToolContext context, JsonNode arguments) {
        throw new IllegalStateException("Paid tools run through approval");
    }
}
