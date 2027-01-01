package com.example.framepost.agent;

public enum AgentMode {
    /** Every paid call waits for the user. */
    ASK,
    /** The user approves a credit budget once; paid calls then run while they fit. */
    BUDGET
}
