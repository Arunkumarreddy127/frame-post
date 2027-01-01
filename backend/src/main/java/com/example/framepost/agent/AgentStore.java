package com.example.framepost.agent;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/**
 * Agent persistence. MongoDB is standalone with no transactions, so every state change is a single
 * conditional update.
 */
@Component
public class AgentStore implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AgentStore.class);

    private final MongoTemplate mongo;

    public AgentStore(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public void run(ApplicationArguments args) {
        // Events written by the removed agent loop have another schema and would break the unique index.
        try {
            mongo.remove(new Query(Criteria.where("sequence").exists(false)), AgentEvent.class);
            ensureIndexes();
        } catch (RuntimeException exception) {
            log.error("Could not prepare agent indexes", exception);
        }
    }

    void ensureIndexes() {
        var runs = mongo.indexOps(AgentRun.class);
        runs.createIndex(new Index().on("activeKey", Sort.Direction.ASC).unique().sparse().named("agent_active_conversation"));
        runs.createIndex(new Index().on("userSlot", Sort.Direction.ASC).unique().sparse().named("agent_active_user_slot"));
        runs.createIndex(new Index().on("conversationId", Sort.Direction.ASC).on("createdAt", Sort.Direction.ASC)
                .named("agent_conversation"));
        runs.createIndex(new Index().on("status", Sort.Direction.ASC).on("createdAt", Sort.Direction.ASC)
                .named("agent_status"));
        var events = mongo.indexOps(AgentEvent.class);
        events.createIndex(new Index().on("runId", Sort.Direction.ASC).on("sequence", Sort.Direction.ASC).unique()
                .named("agent_event_sequence"));
        events.createIndex(new Index().on("expireAt", Sort.Direction.ASC).expire(Duration.ZERO).named("agent_event_ttl"));
        var actions = mongo.indexOps(AgentAction.class);
        actions.createIndex(new Index().on("runId", Sort.Direction.ASC).named("agent_action_run"));
        actions.createIndex(new Index().on("conversationId", Sort.Direction.ASC).named("agent_action_conversation"));
        actions.createIndex(new Index().on("status", Sort.Direction.ASC).named("agent_action_status"));
        actions.createIndex(new Index().on("generationId", Sort.Direction.ASC).named("agent_action_generation"));
    }

    public void deleteRun(String runId) {
        mongo.remove(new Query(Criteria.where("_id").is(runId)), AgentRun.class);
        mongo.remove(new Query(Criteria.where("runId").is(runId)), AgentEvent.class);
        mongo.remove(new Query(Criteria.where("runId").is(runId)), AgentAction.class);
    }

    // Runs

    /** False when a unique index shows the conversation or the user slot is already taken. */
    public boolean insert(AgentRun run) {
        try {
            mongo.insert(run);
            return true;
        } catch (DuplicateKeyException exception) {
            return false;
        }
    }

    public Optional<AgentRun> find(String runId) {
        return Optional.ofNullable(mongo.findById(runId, AgentRun.class));
    }

    public List<AgentRun> byConversation(String conversationId) {
        return mongo.find(new Query(Criteria.where("conversationId").is(conversationId))
                .with(Sort.by("createdAt")), AgentRun.class);
    }

    public List<AgentRun> activeByUser(String userId) {
        return mongo.find(new Query(Criteria.where("userId").is(userId).and("activeKey").exists(true)),
                AgentRun.class);
    }

    public Optional<AgentRun> active(String conversationId) {
        return Optional.ofNullable(mongo.findOne(
                new Query(Criteria.where("activeKey").is(conversationId)), AgentRun.class));
    }

    /** Takes the oldest queued run under a lease. */
    public Optional<AgentRun> claim(String owner, Duration lease) {
        Instant now = Instant.now();
        return Optional.ofNullable(mongo.findAndModify(
                new Query(Criteria.where("status").is(AgentRunStatus.QUEUED)).with(Sort.by("createdAt")),
                new Update().set("status", AgentRunStatus.RUNNING).set("leaseOwner", owner)
                        .set("leaseUntil", now.plus(lease)).set("wakeRequested", false).set("updatedAt", now),
                FindAndModifyOptions.options().returnNew(true),
                AgentRun.class));
    }

    /** Applies the update only while this worker still holds the run. */
    public boolean updateOwned(String runId, String owner, Update update) {
        return mongo.updateFirst(owned(runId, owner), touch(update), AgentRun.class).getMatchedCount() == 1;
    }

    public boolean updateIf(String runId, Collection<AgentRunStatus> statuses, Update update) {
        return mongo.updateFirst(new Query(Criteria.where("_id").is(runId).and("status").in(statuses)),
                touch(update), AgentRun.class).getMatchedCount() == 1;
    }

    public boolean updateWhere(Query query, Update update) {
        return mongo.updateFirst(query, touch(update), AgentRun.class).getModifiedCount() == 1;
    }

    /**
     * Parks a run that is waiting for the user or a generation. A wake-up that arrived while it was still
     * running queues it again instead, so no approval or completion is lost.
     */
    public boolean suspend(String runId, String owner, AgentRunStatus status, long activeMillis) {
        Update parked = new Update().set("status", status).inc("activeMillis", activeMillis)
                .unset("leaseOwner").unset("leaseUntil");
        Query query = owned(runId, owner);
        query.addCriteria(Criteria.where("wakeRequested").ne(true));
        if (mongo.updateFirst(query, touch(parked), AgentRun.class).getMatchedCount() == 1) {
            return true;
        }
        Update requeue = new Update().set("status", AgentRunStatus.QUEUED).inc("activeMillis", activeMillis)
                .unset("leaseOwner").unset("leaseUntil");
        updateOwned(runId, owner, requeue);
        return false;
    }

    /** Queues a waiting run; a running one is told to look again before it parks. */
    public void wake(String runId) {
        updateIf(runId, AgentRunStatus.ACTIVE, new Update().set("wakeRequested", true));
        updateIf(runId, AgentRunStatus.WAITING, new Update().set("status", AgentRunStatus.QUEUED));
    }

    /**
     * Ends an active run and frees its slots. Returns the run as it was just before, or empty when it had
     * already ended or {@code extra} no longer matches.
     */
    public Optional<AgentRun> finish(String runId, AgentRunStatus status, Criteria extra, Update update) {
        Criteria criteria = Criteria.where("_id").is(runId).and("status").in(AgentRunStatus.ACTIVE);
        Query query = new Query(extra == null ? criteria : new Criteria().andOperator(criteria, extra));
        Instant now = Instant.now();
        update.set("status", status).set("finishedAt", now).set("updatedAt", now)
                .unset("activeKey").unset("userSlot").unset("leaseOwner").unset("leaseUntil");
        return Optional.ofNullable(mongo.findAndModify(query, update, AgentRun.class));
    }

    public List<AgentRun> waitingSince(Instant updatedBefore) {
        return mongo.find(new Query(Criteria.where("status").in(AgentRunStatus.WAITING)
                .and("updatedAt").lt(updatedBefore)), AgentRun.class);
    }

    /** Returns runs whose worker stopped renewing its lease to the queue. */
    public long releaseExpired() {
        return mongo.updateMulti(
                new Query(Criteria.where("status").is(AgentRunStatus.RUNNING).and("leaseUntil").lt(Instant.now())),
                touch(requeued()), AgentRun.class).getModifiedCount();
    }

    public void releaseOwnedBy(String owner) {
        mongo.updateMulti(new Query(Criteria.where("status").is(AgentRunStatus.RUNNING).and("leaseOwner").is(owner)),
                touch(requeued()), AgentRun.class);
    }

    public void heartbeat(String owner, Collection<String> runIds, Duration lease) {
        mongo.updateMulti(new Query(Criteria.where("_id").in(runIds).and("leaseOwner").is(owner)),
                new Update().set("leaseUntil", Instant.now().plus(lease)), AgentRun.class);
    }

    private static Update requeued() {
        return new Update().set("status", AgentRunStatus.QUEUED).unset("leaseOwner").unset("leaseUntil");
    }

    private static Query owned(String runId, String owner) {
        return new Query(Criteria.where("_id").is(runId).and("status").is(AgentRunStatus.RUNNING)
                .and("leaseOwner").is(owner));
    }

    private static Update touch(Update update) {
        return update.set("updatedAt", Instant.now());
    }

    // Events

    public AgentEvent appendEvent(String runId, String type, Map<String, Object> data) {
        AgentRun run = mongo.findAndModify(new Query(Criteria.where("_id").is(runId)),
                new Update().inc("nextEventSequence", 1), FindAndModifyOptions.options().returnNew(true),
                AgentRun.class);
        if (run == null) {
            return null;
        }
        return mongo.insert(new AgentEvent(UUID.randomUUID().toString(), runId, run.nextEventSequence, type, data,
                Instant.now(), null));
    }

    public List<AgentEvent> eventsAfter(String runId, long sequence) {
        return mongo.find(new Query(Criteria.where("runId").is(runId).and("sequence").gt(sequence))
                .with(Sort.by("sequence")).limit(500), AgentEvent.class);
    }

    public void expireEvents(String runId, Instant expireAt) {
        mongo.updateMulti(new Query(Criteria.where("runId").is(runId)), new Update().set("expireAt", expireAt),
                AgentEvent.class);
    }

    // Actions

    public Optional<AgentAction> action(String actionId) {
        return Optional.ofNullable(mongo.findById(actionId, AgentAction.class));
    }

    public void insertAction(AgentAction action) {
        mongo.insert(action);
    }

    public List<AgentAction> actions(String runId) {
        return mongo.find(new Query(Criteria.where("runId").is(runId)).with(Sort.by("createdAt")), AgentAction.class);
    }

    public List<AgentAction> recentActions(String conversationId, int limit) {
        return mongo.find(new Query(Criteria.where("conversationId").is(conversationId))
                .with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(limit), AgentAction.class);
    }

    public Optional<AgentAction> executingAction(String generationId) {
        return Optional.ofNullable(mongo.findOne(new Query(Criteria.where("generationId").is(generationId)
                .and("status").is(AgentAction.Status.EXECUTING)), AgentAction.class));
    }

    public List<AgentAction> actionsIn(AgentAction.Status status) {
        return mongo.find(new Query(Criteria.where("status").is(status)), AgentAction.class);
    }

    /** Moves an action out of {@code from}. Only one caller can win the move. */
    public boolean transition(String actionId, AgentAction.Status from, Boolean approved, Update update) {
        Criteria criteria = Criteria.where("_id").is(actionId).and("status").is(from);
        if (approved != null) {
            criteria = criteria.and("approved").is(approved);
        }
        return mongo.updateFirst(new Query(criteria), update.set("updatedAt", Instant.now()), AgentAction.class)
                .getModifiedCount() == 1;
    }

    public void deleteConversation(String conversationId) {
        List<String> runIds = byConversation(conversationId).stream().map(run -> run.id).toList();
        mongo.remove(new Query(Criteria.where("conversationId").is(conversationId)), AgentRun.class);
        mongo.remove(new Query(Criteria.where("runId").in(runIds)), AgentEvent.class);
        mongo.remove(new Query(Criteria.where("conversationId").is(conversationId)), AgentAction.class);
    }
}
