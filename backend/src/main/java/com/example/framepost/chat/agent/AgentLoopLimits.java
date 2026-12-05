package com.example.framepost.chat.agent;

public record AgentLoopLimits(
        int maxSteps,
        long maxTokens,
        long timeoutMillis
) {
    public static AgentLoopLimits defaults() {
        return new AgentLoopLimits(10, 100_000, 120_000);
    }
}
