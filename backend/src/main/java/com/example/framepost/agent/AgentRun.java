package com.example.framepost.agent;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import com.example.framepost.chat.ChatUsage;

/** One background agent run. Changed only through the conditional updates in {@link AgentStore}. */
@Document("agent_runs")
public class AgentRun {

    public record PendingCall(String callId, String name, String arguments) {
    }

    public record PlanItem(String text, String status) {
    }

    public record Question(String callId, String text, List<String> choices) {
    }

    public record BudgetStep(String description, String tool, String workflowKey, Long estimatedCredits) {
    }

    public record BudgetRequest(String callId, List<BudgetStep> steps, Long totalCredits) {
    }

    /** {@code committed} is reserved estimates, replaced by actual costs as generations finish. */
    public record Budget(long maxCredits, long committed, List<String> allowed, Instant expiresAt) {
    }

    public record FollowUp(String id, String content, Instant createdAt) {
    }

    @Id
    public String id;
    public String userId;
    public String pageId;
    public String conversationId;
    public String model;
    public AgentRunStatus status;
    public AgentMode mode = AgentMode.ASK;
    public String productionId;
    /** The latest {@code ContextSnapshot} given to the model. */
    public String contextSnapshotId;

    /** Set while the run is active; unique indexes on both enforce the concurrency limits. */
    public String activeKey;
    public String userSlot;

    public String userMessageId;
    public String replyMessageId;
    public List<String> instructionFileIds = new ArrayList<>();

    /** Model input items as JSON; {@code {"messageRef": id}} stands for a stored chat message. */
    public List<String> transcript = new ArrayList<>();
    public List<String> appliedProposals = new ArrayList<>();
    public int historyTokens;
    public List<String> historyDropped = new ArrayList<>();
    public List<PendingCall> pendingCalls = new ArrayList<>();
    public String replyText = "";

    public AgentLimits limits;
    public int steps;
    public int paidCalls;
    public long activeMillis;
    public ChatUsage usage;

    public List<PlanItem> plan = new ArrayList<>();
    public Question question;
    public BudgetRequest budgetRequest;
    public Budget budget;
    public Map<String, String> answers = new LinkedHashMap<>();
    public List<Map<String, String>> proposals = new ArrayList<>();
    public List<String> activity = new ArrayList<>();

    public List<FollowUp> steering = new ArrayList<>();
    public List<FollowUp> queued = new ArrayList<>();

    public boolean wakeRequested;
    public String limitReached;
    public String error;
    public long nextEventSequence;
    public String leaseOwner;
    public Instant leaseUntil;
    public Instant createdAt;
    public Instant updatedAt;
    public Instant finishedAt;
}
