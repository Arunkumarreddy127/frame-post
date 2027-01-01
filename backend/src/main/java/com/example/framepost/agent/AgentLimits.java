package com.example.framepost.agent;

/** Limits copied onto a run when it starts. A null {@code tokens} means no token limit. */
public record AgentLimits(int modelSteps, int activeMinutes, Long tokens, int paidCalls, int retries) {
}
