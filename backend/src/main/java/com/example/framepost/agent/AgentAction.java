package com.example.framepost.agent;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** A paid tool call, from proposal to finished generation. */
@Document("agent_actions")
public class AgentAction {

    public enum Status { PENDING, EXECUTING, SUCCEEDED, FAILED, REJECTED, CANCELLED, EXPIRED }

    @Id
    public String id;
    public String runId;
    public String callId;
    public String userId;
    public String pageId;
    public String conversationId;
    public String toolName;
    public Status status;
    /** Only a user endpoint or an approved budget sets this. */
    public boolean approved;
    public Long approvedCredits;
    /** The amount taken from the run budget, if any. */
    public Long reservedCredits;
    public String workflowKey;
    public String instanceType;
    public Map<String, Object> params = new LinkedHashMap<>();
    public String productionId;
    public Long estimatedCredits;
    public Long actualCredits;
    /** Assigned with the tool call, so a repeated or recovered call can never start a second generation. */
    public String generationId;
    public String error;
    public Instant createdAt;
    public Instant updatedAt;
    public Instant expiresAt;
}
