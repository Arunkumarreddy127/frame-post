package com.example.framepost.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import com.example.framepost.auth.User;

/** A function the model can call. Tools take user and page from the run, never from model arguments. */
public interface AgentTool {

    /** {@code run} is the state as claimed by the current worker. */
    record ToolContext(AgentRun run, User user, String callId) {
    }

    /** Either the output for the model, or the state the run must wait in before the call can finish. */
    record ToolResult(Object output, AgentRunStatus waitFor) {

        static ToolResult done(Object output) {
            return new ToolResult(output, null);
        }

        static ToolResult waiting(AgentRunStatus status) {
            return new ToolResult(null, status);
        }
    }

    String name();

    String description();

    /** JSON schema of the arguments. */
    ObjectNode parameters();

    default boolean available(AgentRun run) {
        return true;
    }

    /** Short text shown to the user while the call runs. */
    String label(JsonNode arguments);

    ToolResult execute(ToolContext context, JsonNode arguments);
}
