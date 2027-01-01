package com.example.framepost.agent;

import java.time.Instant;

import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/** Decides whether an approved budget covers a paid call, and keeps the committed total. */
@Component
public class ApprovalPolicy {

    private final AgentStore store;

    public ApprovalPolicy(AgentStore store) {
        this.store = store;
    }

    static String budgetKey(String toolName, String workflowKey) {
        return "generate_video".equals(toolName) ? toolName + ":" + workflowKey : toolName;
    }

    static boolean covers(AgentRun run, String toolName, String workflowKey) {
        return run.mode == AgentMode.BUDGET && run.budget != null
                && run.budget.expiresAt().isAfter(Instant.now())
                && run.budget.allowed().contains(budgetKey(toolName, workflowKey));
    }

    /**
     * Commits the estimate against the budget if it still fits. A call with no estimate is never covered.
     * The limit is checked in the same update, so concurrent calls cannot overspend it.
     */
    public boolean reserve(AgentRun run, String toolName, String workflowKey, Long estimate) {
        if (estimate == null || !covers(run, toolName, workflowKey)) {
            return false;
        }
        long max = run.budget.maxCredits();
        return store.updateWhere(new Query(Criteria.where("_id").is(run.id)
                        .and("budget.maxCredits").is(max)
                        .and("budget.committed").lte(max - estimate)),
                new Update().inc("budget.committed", estimate));
    }

    /** Changes the committed total: a release, an actual cost, or a user approval beyond the budget. */
    public void adjust(String runId, long delta) {
        if (delta != 0) {
            store.updateWhere(new Query(Criteria.where("_id").is(runId).and("budget").exists(true)),
                    new Update().inc("budget.committed", delta));
        }
    }
}
