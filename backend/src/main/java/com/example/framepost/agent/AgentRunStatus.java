package com.example.framepost.agent;

import java.util.List;

public enum AgentRunStatus {
    QUEUED,
    RUNNING,
    WAITING_APPROVAL,
    WAITING_INPUT,
    WAITING_GENERATION,
    COMPLETED,
    FAILED,
    CANCELLED;

    public static final List<AgentRunStatus> ACTIVE =
            List.of(QUEUED, RUNNING, WAITING_APPROVAL, WAITING_INPUT, WAITING_GENERATION);
    public static final List<AgentRunStatus> WAITING = List.of(WAITING_APPROVAL, WAITING_INPUT, WAITING_GENERATION);

    public boolean terminal() {
        return !ACTIVE.contains(this);
    }
}
