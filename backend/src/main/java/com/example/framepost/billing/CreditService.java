package com.example.framepost.billing;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.billing.GenerationBilling.Allocation;

/**
 * Credit balances held in {@link CreditLot}s. Standalone MongoDB has no transactions, so every balance change is a
 * conditional atomic update on one document, and every ledger entry carries an idempotency key.
 * Spending draws from the lot that expires soonest; credits that cannot be covered become account debt.
 */
@Service
public class CreditService {

    private static final Logger log = LoggerFactory.getLogger(CreditService.class);
    private static final int MAX_TAKE_ATTEMPTS = 5;

    private static final Comparator<CreditLot> SPEND_ORDER = Comparator
            .comparing((CreditLot lot) -> lot.expiresAt() == null ? Instant.MAX : lot.expiresAt())
            .thenComparing(CreditLot::grantedAt);

    private final MongoTemplate mongo;

    public CreditService(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    /** Spendable credits: unexpired lot credits minus any debt. Can be negative. */
    public long balance(String userId) {
        long lots = activeLots(userId).stream().mapToLong(CreditLot::creditsRemaining).sum();
        return lots - debt(userId);
    }

    public long debt(String userId) {
        CreditAccount account = mongo.findById(userId, CreditAccount.class);
        return account == null ? 0 : account.debtCredits();
    }

    /** Lots that can still be spent, soonest expiry first. */
    public List<CreditLot> activeLots(String userId) {
        Instant now = Instant.now();
        List<CreditLot> lots = new ArrayList<>(mongo.find(
                Query.query(Criteria.where("userId").is(userId).and("creditsRemaining").gt(0)
                        .orOperator(Criteria.where("expiresAt").is(null), Criteria.where("expiresAt").gt(now))),
                CreditLot.class));
        lots.sort(SPEND_ORDER);
        return lots;
    }

    /**
     * Takes {@code credits} out of the user's lots and returns where they came from. Throws 402 when the balance
     * cannot cover it. A zero amount (an unpriced generation) still requires a positive balance.
     */
    public List<Allocation> reserve(String userId, long credits) {
        if (credits <= 0) {
            if (balance(userId) <= 0) {
                throw insufficient();
            }
            return List.of();
        }
        if (debt(userId) > 0) {
            throw insufficient();
        }
        List<Allocation> taken = take(userId, credits);
        long got = taken.stream().mapToLong(Allocation::credits).sum();
        if (got < credits) {
            giveBack(taken, got);
            throw insufficient();
        }
        return taken;
    }

    /**
     * Reconciles a finished generation with its reservation: returns the unused part, or charges the extra
     * (turning anything the lots cannot cover into debt). Returns the credits actually charged.
     */
    public long settle(String userId, List<Allocation> allocations, long reserved, long actual) {
        if (actual < reserved) {
            giveBack(allocations, reserved - actual);
        } else if (actual > reserved) {
            long extra = actual - reserved;
            long got = take(userId, extra).stream().mapToLong(Allocation::credits).sum();
            if (got < extra) {
                addDebt(userId, extra - got);
            }
        }
        return actual;
    }

    /** Returns a whole reservation, for a generation that failed. */
    public void release(List<Allocation> allocations) {
        giveBack(allocations, allocations.stream().mapToLong(Allocation::credits).sum());
    }

    /**
     * Adds a lot of credits. Idempotent on {@code idempotencyKey}: repeating a grant returns the existing lot and
     * changes nothing. Debt is paid off from the new credits first.
     */
    public CreditLot grant(Grant grant) {
        Instant now = Instant.now();
        String lotId = "lot-" + grant.idempotencyKey();
        CreditLot lot = new CreditLot(lotId, grant.userId(), grant.source(), grant.subscriptionRequestId(),
                grant.credits(), grant.credits(), now, grant.expiresAt(), 0);
        boolean created = true;
        try {
            mongo.insert(lot);
        } catch (DuplicateKeyException duplicate) {
            created = false;
            lot = mongo.findById(lotId, CreditLot.class);
        }
        long debtPaid = 0;
        if (created) {
            debtPaid = payDebt(grant.userId(), grant.credits());
            if (debtPaid > 0) {
                mongo.updateFirst(Query.query(Criteria.where("_id").is(lotId)),
                        new Update().inc("creditsRemaining", -debtPaid), CreditLot.class);
                lot = mongo.findById(lotId, CreditLot.class);
            }
        }
        String note = grant.note();
        if (debtPaid > 0) {
            note = (note == null ? "" : note + ". ") + debtPaid + " credits paid off earlier debt";
        }
        appendLedger(new CreditLedgerEntry(null, grant.userId(), grant.type(), grant.credits(), null, null, lotId,
                grant.subscriptionRequestId(), grant.payment(), note, grant.actor(), grant.idempotencyKey(), now));
        return lot;
    }

    public record Grant(
            String userId,
            long credits,
            CreditLot.Source source,
            CreditLedgerEntry.Type type,
            Instant expiresAt,
            String subscriptionRequestId,
            CreditLedgerEntry.Payment payment,
            String note,
            String actor,
            String idempotencyKey
    ) {
    }

    /** Charges credits for work already done. Takes what the lots hold and records the rest as debt; returns the debt. */
    public long charge(String userId, long credits) {
        long got = take(userId, credits).stream().mapToLong(Allocation::credits).sum();
        if (got < credits) {
            addDebt(userId, credits - got);
        }
        return Math.max(0, credits - got);
    }

    /** Removes credits as an admin correction. Takes what the lots hold and records the rest as debt. */
    public long deduct(String userId, long credits, String note, String actor) {
        List<Allocation> taken = take(userId, credits);
        long got = taken.stream().mapToLong(Allocation::credits).sum();
        if (got < credits) {
            addDebt(userId, credits - got);
        }
        appendLedger(new CreditLedgerEntry(null, userId, CreditLedgerEntry.Type.ADJUSTMENT, -credits, null, null,
                null, null, null, note, actor, "adjust-" + UUID.randomUUID(), Instant.now()));
        return credits;
    }

    /** Zeroes lots past their expiry and records the lost credits. Returns the number of lots expired. */
    public int expireDueLots() {
        Instant now = Instant.now();
        List<CreditLot> due = mongo.find(Query.query(Criteria.where("expiresAt").lte(now)
                .and("creditsRemaining").gt(0)), CreditLot.class);
        int expired = 0;
        for (CreditLot lot : due) {
            long remaining = lot.creditsRemaining();
            var result = mongo.updateFirst(
                    Query.query(Criteria.where("_id").is(lot.id()).and("creditsRemaining").is(remaining)),
                    new Update().set("creditsRemaining", 0L).set("expiredCredits", remaining), CreditLot.class);
            if (result.getModifiedCount() == 1) {
                appendLedger(new CreditLedgerEntry(null, lot.userId(), CreditLedgerEntry.Type.EXPIRE, -remaining,
                        null, null, lot.id(), lot.subscriptionRequestId(), null, "Credits expired", "system",
                        "expire-" + lot.id(), now));
                expired++;
            }
        }
        return expired;
    }

    public List<CreditLedgerEntry> ledger(String userId, int page, int size) {
        return mongo.find(Query.query(Criteria.where("userId").is(userId))
                .with(Sort.by(Sort.Direction.DESC, "createdAt"))
                .skip((long) page * size).limit(size), CreditLedgerEntry.class);
    }

    public long ledgerCount(String userId) {
        return mongo.count(Query.query(Criteria.where("userId").is(userId)), CreditLedgerEntry.class);
    }

    /** Records a ledger entry; returns false when its idempotency key was already recorded. */
    public boolean appendLedger(CreditLedgerEntry entry) {
        CreditLedgerEntry withBalance = new CreditLedgerEntry(null, entry.userId(), entry.type(), entry.credits(),
                balance(entry.userId()), entry.generationId(), entry.lotId(), entry.subscriptionRequestId(),
                entry.payment(), entry.note(), entry.actor(), entry.idempotencyKey(), entry.createdAt());
        try {
            mongo.insert(withBalance);
            return true;
        } catch (DuplicateKeyException duplicate) {
            return false;
        }
    }

    private List<Allocation> take(String userId, long needed) {
        List<Allocation> taken = new ArrayList<>();
        long remaining = needed;
        for (int attempt = 0; attempt < MAX_TAKE_ATTEMPTS && remaining > 0; attempt++) {
            boolean contended = false;
            for (CreditLot lot : activeLots(userId)) {
                if (remaining == 0) {
                    break;
                }
                long amount = Math.min(lot.creditsRemaining(), remaining);
                var result = mongo.updateFirst(
                        Query.query(Criteria.where("_id").is(lot.id()).and("creditsRemaining").gte(amount)),
                        new Update().inc("creditsRemaining", -amount), CreditLot.class);
                if (result.getModifiedCount() == 1) {
                    taken.add(new Allocation(lot.id(), amount));
                    remaining -= amount;
                } else {
                    contended = true;
                }
            }
            if (!contended) {
                break;
            }
        }
        return taken;
    }

    /** Puts credits back, latest-expiring lot first (the order they were taken in, reversed). Expired lots stay empty. */
    private void giveBack(List<Allocation> allocations, long amount) {
        Instant now = Instant.now();
        long left = amount;
        for (int index = allocations.size() - 1; index >= 0 && left > 0; index--) {
            Allocation allocation = allocations.get(index);
            long give = Math.min(allocation.credits(), left);
            left -= give;
            var result = mongo.updateFirst(
                    Query.query(Criteria.where("_id").is(allocation.lotId())
                            .orOperator(Criteria.where("expiresAt").is(null), Criteria.where("expiresAt").gt(now))),
                    new Update().inc("creditsRemaining", give), CreditLot.class);
            if (result.getModifiedCount() != 1) {
                log.info("Credits for lot {} were not returned because the lot has expired", allocation.lotId());
            }
        }
    }

    private void addDebt(String userId, long credits) {
        mongo.findAndModify(Query.query(Criteria.where("_id").is(userId)),
                new Update().inc("debtCredits", credits).set("updatedAt", Instant.now()),
                FindAndModifyOptions.options().upsert(true).returnNew(true), CreditAccount.class);
    }

    private long payDebt(String userId, long available) {
        long debt = debt(userId);
        long pay = Math.min(debt, available);
        if (pay <= 0) {
            return 0;
        }
        var result = mongo.updateFirst(
                Query.query(Criteria.where("_id").is(userId).and("debtCredits").gte(pay)),
                new Update().inc("debtCredits", -pay).set("updatedAt", Instant.now()), CreditAccount.class);
        return result.getModifiedCount() == 1 ? pay : 0;
    }

    private static ResponseStatusException insufficient() {
        return new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED, "Insufficient credits");
    }
}
