package com.example.framepost.billing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.bson.Document;
import org.bson.types.Decimal128;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import com.example.framepost.billing.MarkupService;
import com.example.framepost.chat.ChatUsage;

/** Charges users for chat replies and records each one in {@code chat_billing}. */
@Service
public class ChatBillingService {

    private final MongoTemplate mongo;
    private final CreditService credits;
    private final CreditConversion conversion;
    private final MarkupService markup;

    public ChatBillingService(MongoTemplate mongo, CreditService credits, CreditConversion conversion, MarkupService markup) {
        this.mongo = mongo;
        this.credits = credits;
        this.conversion = conversion;
        this.markup = markup;
    }

    /** Fails with 402 unless the user has credits to spend on a chat reply. */
    public void requireCredits(String userId) {
        credits.reserve(userId, 0);
    }

    /** Charges a finished reply at its OpenAI cost, rounded up to whole credits. */
    public ChatBilling charge(String userId, String conversationId, String model, ChatUsage usage, BigDecimal usd) {
        return record(userId, conversationId, model, usage, usd, ChatBilling.Status.COMPLETED, null);
    }

    /** Records a reply that failed or was cancelled, charging only the OpenAI usage already incurred. */
    public ChatBilling recordFailure(
            String userId, String conversationId, String model, ChatUsage usage, BigDecimal usd, String error) {
        return record(userId, conversationId, model, usage, usd, ChatBilling.Status.FAILED, error);
    }

    private ChatBilling record(String userId, String conversationId, String model, ChatUsage usage, BigDecimal usd,
            ChatBilling.Status status, String error) {
        var markupPercent = markup.percentFor("chat");
        Long amount = conversion.creditsForUsd(usd, markupPercent);
        long charged = amount == null ? 0 : amount;
        Instant now = Instant.now();
        String id = "chat-" + UUID.randomUUID();
        long debt = charged > 0 ? credits.charge(userId, charged) : 0;
        ChatBilling billing = new ChatBilling(id, userId, conversationId, model, status, now,
                usage.inputTokens(), usage.cachedInputTokens(), usage.outputTokens(), usd, charged, debt,
                conversion.fx(), error, markupPercent);
        mongo.insert(billing);
        if (charged > 0) {
            credits.appendLedger(new CreditLedgerEntry(null, userId, CreditLedgerEntry.Type.SETTLE, -charged, null,
                    null, null, null, null, "Chat (" + model + ") " + id, "system", "chat-" + id, now));
        }
        return billing;
    }

    public record ChatQuery(String userId, String model, ChatBilling.Status status, Instant from, Instant to) {
    }

    public record ChatTotals(long records, long inputTokens, long outputTokens, long credits, BigDecimal costUsd) {
    }

    public List<ChatBilling> find(ChatQuery query, int page, int size) {
        return mongo.find(new Query(criteria(query)).with(Sort.by(Sort.Direction.DESC, "createdAt"))
                .skip((long) page * size).limit(size), ChatBilling.class);
    }

    private static final int EXPORT_LIMIT = 10_000;

    public List<ChatBilling> findForExport(ChatQuery query) {
        return mongo.find(new Query(criteria(query)).with(Sort.by(Sort.Direction.DESC, "createdAt"))
                .limit(EXPORT_LIMIT), ChatBilling.class);
    }

    public long count(ChatQuery query) {
        return mongo.count(new Query(criteria(query)), ChatBilling.class);
    }

    public ChatTotals totals(ChatQuery query) {
        Aggregation aggregation = Aggregation.newAggregation(
                Aggregation.match(criteria(query)),
                Aggregation.group().count().as("records")
                        .sum("inputTokens").as("inputTokens")
                        .sum("outputTokens").as("outputTokens")
                        .sum("credits").as("credits")
                        .sum("costUsd").as("costUsd"));
        Document row = mongo.aggregate(aggregation, ChatBilling.class, Document.class).getUniqueMappedResult();
        if (row == null) {
            return new ChatTotals(0, 0, 0, 0, BigDecimal.ZERO);
        }
        Object cost = row.get("costUsd");
        BigDecimal usd = cost instanceof Decimal128 decimal ? decimal.bigDecimalValue()
                : cost instanceof Number number ? new BigDecimal(number.toString()) : BigDecimal.ZERO;
        return new ChatTotals(number(row, "records"), number(row, "inputTokens"), number(row, "outputTokens"),
                number(row, "credits"), usd);
    }

    private static long number(Document row, String field) {
        return row.get(field) instanceof Number number ? number.longValue() : 0;
    }

    private static Criteria criteria(ChatQuery query) {
        List<Criteria> all = new ArrayList<>();
        if (query.userId() != null && !query.userId().isBlank()) {
            all.add(Criteria.where("userId").is(query.userId()));
        }
        if (query.model() != null && !query.model().isBlank()) {
            all.add(Criteria.where("model").is(query.model()));
        }
        if (query.status() != null) {
            all.add(Criteria.where("status").is(query.status()));
        }
        if (query.from() != null) {
            all.add(Criteria.where("createdAt").gte(query.from()));
        }
        if (query.to() != null) {
            all.add(Criteria.where("createdAt").lt(query.to()));
        }
        return all.isEmpty() ? new Criteria() : new Criteria().andOperator(all);
    }
}
