package com.example.framepost.billing;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.auth.User;
import com.example.framepost.billing.SubscriptionPlan.Recurrence;
import com.example.framepost.billing.SubscriptionRequest.Kind;
import com.example.framepost.billing.SubscriptionRequest.Status;

/**
 * Plans, plan requests and the manual approval that grants credits. Approval is idempotent: the credit grant is
 * keyed on the request id, so repeating it cannot grant twice.
 */
@Service
public class SubscriptionService {

    private final MongoTemplate mongo;
    private final CreditService credits;
    private final BillingProperties properties;

    public SubscriptionService(MongoTemplate mongo, CreditService credits, BillingProperties properties) {
        this.mongo = mongo;
        this.credits = credits;
        this.properties = properties;
    }

    public record PlanInput(
            String name,
            String description,
            Long credits,
            BigDecimal priceUsd,
            Integer creditValidityDays,
            Recurrence recurrence,
            Boolean active,
            Integer sortOrder
    ) {
    }

    // Plans

    public List<SubscriptionPlan> plans(boolean activeOnly) {
        Query query = activeOnly ? Query.query(Criteria.where("active").is(true)) : new Query();
        return mongo.find(query.with(Sort.by("sortOrder", "createdAt")), SubscriptionPlan.class);
    }

    public SubscriptionPlan createPlan(PlanInput input) {
        Instant now = Instant.now();
        SubscriptionPlan plan = validated(UUID.randomUUID().toString(), input, null, now);
        return mongo.insert(plan);
    }

    public SubscriptionPlan updatePlan(String id, PlanInput input) {
        SubscriptionPlan existing = plan(id);
        return mongo.save(validated(id, input, existing, existing.createdAt()));
    }

    private SubscriptionPlan plan(String id) {
        SubscriptionPlan plan = mongo.findById(id, SubscriptionPlan.class);
        if (plan == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Plan not found");
        }
        return plan;
    }

    private static SubscriptionPlan validated(String id, PlanInput input, SubscriptionPlan base, Instant createdAt) {
        String name = input.name() == null ? (base == null ? null : base.name()) : input.name().trim();
        Long creditAmount = input.credits() == null ? (base == null ? null : base.credits()) : input.credits();
        if (name == null || name.isEmpty() || name.length() > 80) {
            throw badRequest("Enter a plan name of up to 80 characters");
        }
        if (creditAmount == null || creditAmount <= 0) {
            throw badRequest("Credits must be greater than zero");
        }
        BigDecimal price = input.priceUsd() == null ? (base == null ? null : base.priceUsd()) : input.priceUsd();
        if (price == null || price.signum() < 0) {
            throw badRequest("Enter a price in USD");
        }
        Integer validity = input.creditValidityDays() != null || base == null
                ? input.creditValidityDays() : base.creditValidityDays();
        if (validity != null && validity <= 0) {
            throw badRequest("Credit validity must be at least one day, or empty for no expiry");
        }
        Recurrence recurrence = input.recurrence() != null ? input.recurrence()
                : base == null ? Recurrence.NONE : base.recurrence();
        return new SubscriptionPlan(id, name,
                input.description() == null ? (base == null ? null : base.description()) : input.description().trim(),
                creditAmount, price, validity, recurrence,
                input.active() != null ? input.active() : base == null || base.active(),
                input.sortOrder() != null ? input.sortOrder() : base == null ? 0 : base.sortOrder(),
                createdAt, Instant.now());
    }

    // Requests

    public SubscriptionRequest request(User user, String planId) {
        SubscriptionPlan plan = plan(planId);
        if (!plan.active()) {
            throw badRequest("This plan is not available");
        }
        boolean pending = mongo.exists(Query.query(Criteria.where("userId").is(user.id())
                .and("planId").is(planId).and("status").is(Status.PENDING)), SubscriptionRequest.class);
        if (pending) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You already have a pending request for this plan");
        }
        boolean renewal = mongo.exists(Query.query(Criteria.where("_id").is(subscriptionId(user.id(), planId))),
                UserSubscription.class);
        return mongo.insert(snapshot(user.id(), user.displayName() == null ? user.username() : user.displayName(),
                user.email(), plan, renewal ? Kind.RENEWAL : Kind.NEW));
    }

    private static SubscriptionRequest snapshot(String userId, String userName, String userEmail,
            SubscriptionPlan plan, Kind kind) {
        return new SubscriptionRequest(UUID.randomUUID().toString(), userId, userName, userEmail, plan.id(),
                plan.name(), plan.credits(), plan.priceUsd(), plan.creditValidityDays(), plan.recurrence(), kind,
                Status.PENDING, Instant.now(), null, null, null);
    }

    public List<SubscriptionRequest> userRequests(String userId) {
        return mongo.find(Query.query(Criteria.where("userId").is(userId))
                .with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(100), SubscriptionRequest.class);
    }

    public List<SubscriptionRequest> adminRequests(Status status) {
        Query query = status == null ? new Query() : Query.query(Criteria.where("status").is(status));
        return mongo.find(query.with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(500), SubscriptionRequest.class);
    }

    public SubscriptionRequest cancelRequest(User user, String id) {
        SubscriptionRequest cancelled = decide(
                Criteria.where("_id").is(id).and("userId").is(user.id()), Status.CANCELLED, "user", null);
        if (cancelled == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only pending requests can be cancelled");
        }
        return cancelled;
    }

    public SubscriptionRequest reject(String id, String admin, String note) {
        SubscriptionRequest rejected = decide(Criteria.where("_id").is(id), Status.REJECTED, admin, note);
        if (rejected == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Request is no longer pending");
        }
        return rejected;
    }

    /** Approves a pending request and grants its credits. Repeating an approval re-applies the grant safely. */
    public SubscriptionRequest approve(String id, String admin, String note) {
        SubscriptionRequest approved = decide(Criteria.where("_id").is(id), Status.APPROVED, admin, note);
        if (approved == null) {
            SubscriptionRequest existing = mongo.findById(id, SubscriptionRequest.class);
            if (existing == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found");
            }
            if (existing.status() != Status.APPROVED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Request is no longer pending");
            }
            approved = existing;
        }
        Instant now = approved.decidedAt() == null ? Instant.now() : approved.decidedAt();
        Instant expiresAt = approved.creditValidityDays() == null ? null
                : now.plus(Duration.ofDays(approved.creditValidityDays()));
        credits.grant(new CreditService.Grant(approved.userId(), approved.credits(), CreditLot.Source.SUBSCRIPTION,
                CreditLedgerEntry.Type.PURCHASE, expiresAt, approved.id(),
                new CreditLedgerEntry.Payment("MANUAL", approved.planId(), approved.planName(), "USD",
                        approved.priceUsd() == null ? null : approved.priceUsd().toPlainString()),
                note, admin, "subscription-request:" + approved.id()));
        if (approved.recurrence() != Recurrence.NONE) {
            startPeriod(approved, now);
        }
        return approved;
    }

    private SubscriptionRequest decide(Criteria match, Status status, String actor, String note) {
        return mongo.findAndModify(Query.query(match.and("status").is(Status.PENDING)),
                new Update().set("status", status).set("decidedAt", Instant.now()).set("decidedBy", actor)
                        .set("adminNote", note),
                FindAndModifyOptions.options().returnNew(true), SubscriptionRequest.class);
    }

    // Recurring subscriptions

    public List<UserSubscription> subscriptions(String userId) {
        return mongo.find(Query.query(Criteria.where("userId").is(userId)), UserSubscription.class);
    }

    public UserSubscription cancelAtPeriodEnd(String userId, String planId) {
        UserSubscription updated = mongo.findAndModify(
                Query.query(Criteria.where("_id").is(subscriptionId(userId, planId))
                        .and("status").in(UserSubscription.Status.ACTIVE, UserSubscription.Status.PAST_DUE)),
                new Update().set("cancelAtPeriodEnd", true).set("updatedAt", Instant.now()),
                FindAndModifyOptions.options().returnNew(true), UserSubscription.class);
        if (updated == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No active subscription for this plan");
        }
        return updated;
    }

    private void startPeriod(SubscriptionRequest request, Instant start) {
        Instant end = request.recurrence() == Recurrence.YEARLY
                ? start.atZone(ZoneOffset.UTC).plusYears(1).toInstant()
                : start.atZone(ZoneOffset.UTC).plusMonths(1).toInstant();
        UserSubscription subscription = new UserSubscription(subscriptionId(request.userId(), request.planId()),
                request.userId(), request.planId(), request.planName(), UserSubscription.Status.ACTIVE, start, end,
                false, Instant.now());
        mongo.save(subscription);
    }

    /**
     * Daily maintenance: ended periods either close (cancel requested) or open a renewal request for admin
     * approval; subscriptions left unapproved past the grace period expire. Returns records changed.
     */
    public int processRenewals() {
        Instant now = Instant.now();
        int changed = 0;
        List<UserSubscription> due = mongo.find(Query.query(Criteria.where("status")
                .is(UserSubscription.Status.ACTIVE).and("currentPeriodEnd").lte(now)), UserSubscription.class);
        for (UserSubscription subscription : due) {
            if (subscription.cancelAtPeriodEnd()) {
                setStatus(subscription, UserSubscription.Status.CANCELLED);
                changed++;
                continue;
            }
            SubscriptionPlan plan = mongo.findById(subscription.planId(), SubscriptionPlan.class);
            if (plan != null && plan.active()) {
                boolean pending = mongo.exists(Query.query(Criteria.where("userId").is(subscription.userId())
                        .and("planId").is(plan.id()).and("status").is(Status.PENDING)), SubscriptionRequest.class);
                if (!pending) {
                    User user = mongo.findById(subscription.userId(), User.class);
                    mongo.insert(snapshot(subscription.userId(),
                            user == null ? null : user.displayName() == null ? user.username() : user.displayName(),
                            user == null ? null : user.email(), plan, Kind.RENEWAL));
                }
            }
            setStatus(subscription, UserSubscription.Status.PAST_DUE);
            changed++;
        }
        Instant graceCutoff = now.minus(Duration.ofDays(properties.renewalGraceDays()));
        List<UserSubscription> lapsed = mongo.find(Query.query(Criteria.where("status")
                .is(UserSubscription.Status.PAST_DUE).and("currentPeriodEnd").lte(graceCutoff)),
                UserSubscription.class);
        for (UserSubscription subscription : lapsed) {
            setStatus(subscription, UserSubscription.Status.EXPIRED);
            mongo.updateMulti(Query.query(Criteria.where("userId").is(subscription.userId())
                            .and("planId").is(subscription.planId()).and("kind").is(Kind.RENEWAL)
                            .and("status").is(Status.PENDING)),
                    new Update().set("status", Status.CANCELLED).set("decidedAt", now).set("decidedBy", "system")
                            .set("adminNote", "Renewal not approved within the grace period"),
                    SubscriptionRequest.class);
            changed++;
        }
        return changed;
    }

    private void setStatus(UserSubscription subscription, UserSubscription.Status status) {
        mongo.updateFirst(Query.query(Criteria.where("_id").is(subscription.id())),
                new Update().set("status", status).set("updatedAt", Instant.now()), UserSubscription.class);
    }

    private static String subscriptionId(String userId, String planId) {
        return userId + ":" + planId;
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
