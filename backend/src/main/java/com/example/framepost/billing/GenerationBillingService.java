package com.example.framepost.billing;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.bson.Document;
import org.bson.types.Decimal128;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import com.example.framepost.billing.GenerationBilling.Actual;
import com.example.framepost.billing.GenerationBilling.Allocation;
import com.example.framepost.billing.GenerationBilling.CreditState;
import com.example.framepost.billing.GenerationBilling.Estimate;
import com.example.framepost.billing.GenerationPricing.PriceEstimate;
import com.example.framepost.generation.ContentGeneration;
import com.example.framepost.generation.ContentGeneration.MediaType;
import com.example.framepost.generation.ContentGeneration.Provider;
import com.example.framepost.generation.ContentGeneration.Status;
import com.example.framepost.image.ImageUsage;
import com.example.framepost.runninghub.RunningHubUsage;

/**
 * Records the estimate, reservation and final cost of every generation. Credits are reserved when the user
 * submits and settled (or released on failure) when the provider finishes.
 */
@Service
public class GenerationBillingService {

    private static final Logger log = LoggerFactory.getLogger(GenerationBillingService.class);
    private static final String GPT_IMAGE_CATALOG = "gpt-image";
    private static final int EXPORT_LIMIT = 10_000;

    private final MongoTemplate mongo;
    private final CreditService credits;
    private final CreditConversion conversion;
    private final GenerationPricing pricing;
    private final BillingProperties properties;
    private final MarkupService markup;

    public GenerationBillingService(
            MongoTemplate mongo,
            CreditService credits,
            CreditConversion conversion,
            GenerationPricing pricing,
            BillingProperties properties,
            MarkupService markup
    ) {
        this.mongo = mongo;
        this.credits = credits;
        this.conversion = conversion;
        this.pricing = pricing;
        this.properties = properties;
        this.markup = markup;
    }

    public record BeginRequest(
            String generationId,
            String userId,
            Provider provider,
            String workflowKey,
            MediaType generationType,
            String taskName,
            String instanceType,
            Map<String, String> pricingInputs
    ) {
    }

    /**
     * Stores the estimate shown at submit and reserves its credits. Throws 402 when the balance cannot cover it.
     * An unpriced generation reserves nothing, but still needs a positive balance.
     */
    public GenerationBilling begin(BeginRequest request) {
        PriceEstimate price = request.provider() == Provider.RUNNINGHUB
                ? pricing.runningHub(request.workflowKey(), request.instanceType(), request.pricingInputs())
                : pricing.catalogOrUnpriced(GPT_IMAGE_CATALOG, request.pricingInputs());
        BigDecimal markupPercent = markup.percentFor(request.workflowKey());
        Long estimatedCredits = conversion.creditsForUsd(price.estimatedUsd(), markupPercent);
        long reserved = estimatedCredits == null ? 0 : estimatedCredits;

        List<Allocation> allocations = credits.reserve(request.userId(), reserved);
        Instant now = Instant.now();
        GenerationBilling billing = new GenerationBilling(
                request.generationId(), request.userId(), request.provider(), request.workflowKey(),
                request.generationType(), request.taskName(), null, Status.PROCESSING, now, null, null, null, null,
                new Estimate(price.estimatedUsd(), estimatedCredits, price.priceAccuracy(), price.basis(),
                        request.pricingInputs(), markupPercent),
                null, conversion.fx(), null, GenerationBilling.Source.LIVE, CreditState.RESERVED, reserved,
                allocations);
        mongo.insert(billing);
        credits.appendLedger(new CreditLedgerEntry(null, request.userId(), CreditLedgerEntry.Type.RESERVE, -reserved,
                null, request.generationId(), null, null, null, request.taskName(), "system",
                "reserve-" + request.generationId(), now));
        return billing;
    }

    public void attachProviderTaskId(String generationId, String taskId) {
        mongo.updateFirst(Query.query(Criteria.where("_id").is(generationId)),
                new Update().set("providerTaskId", taskId), GenerationBilling.class);
    }

    /** Settles a finished generation. Safe to call more than once; only the first call has an effect. */
    public void complete(String generationId, RunningHubUsage runningHubUsage, ImageUsage imageUsage) {
        GenerationBilling before = claim(generationId, CreditState.SETTLED, Status.COMPLETED);
        if (before == null) {
            return;
        }
        Instant now = Instant.now();
        BigDecimal usd = null;
        String coins = null;
        Long billableMs = null;
        if (runningHubUsage != null) {
            usd = parseDecimal(runningHubUsage.consumeMoney());
            coins = runningHubUsage.consumeCoins();
            Long seconds = parseLong(runningHubUsage.taskCostTime());
            billableMs = seconds == null ? null : seconds * 1000;
        } else if (imageUsage != null) {
            usd = imageUsage.costUsd();
        }
        long durationMs = Duration.between(before.startedAt(), now).toMillis();
        // Without a reported cost the reservation stands as the charge.
        BigDecimal markupPercent = before.estimate() != null ? before.estimate().markupPercent() : null;
        Long actualCredits = conversion.creditsForUsd(usd, markupPercent);
        long charged = actualCredits == null ? before.reservedCredits() : actualCredits;
        credits.settle(before.userId(), before.allocations(), before.reservedCredits(), charged);

        Long estimated = before.estimate() == null ? null : before.estimate().credits();
        Update update = new Update()
                .set("completedAt", now)
                .set("durationMs", durationMs)
                .set("billableDurationMs", billableMs == null ? durationMs : billableMs)
                .set("actual", new Actual(usd, coins, charged, usd != null));
        if (estimated != null) {
            update.set("varianceCredits", charged - estimated);
        }
        mongo.updateFirst(Query.query(Criteria.where("_id").is(generationId)), update, GenerationBilling.class);
        credits.appendLedger(new CreditLedgerEntry(null, before.userId(), CreditLedgerEntry.Type.SETTLE,
                before.reservedCredits() - charged, null, generationId, null, null, null, before.taskName(), "system",
                "settle-" + generationId, now));
    }

    /** Releases the reservation for a generation that failed. Safe to call more than once. */
    public void fail(String generationId, String error) {
        GenerationBilling before = claim(generationId, CreditState.REFUNDED, Status.FAILED);
        if (before == null) {
            return;
        }
        Instant now = Instant.now();
        credits.release(before.allocations());
        mongo.updateFirst(Query.query(Criteria.where("_id").is(generationId)),
                new Update().set("completedAt", now)
                        .set("durationMs", Duration.between(before.startedAt(), now).toMillis())
                        .set("billableDurationMs", 0L)
                        .set("error", error)
                        .set("actual", new Actual(null, null, 0L, true)),
                GenerationBilling.class);
        credits.appendLedger(new CreditLedgerEntry(null, before.userId(), CreditLedgerEntry.Type.REFUND,
                before.reservedCredits(), null, generationId, null, null, null, before.taskName(), "system",
                "refund-" + generationId, now));
    }

    /**
     * Resolves reservations whose generation never reported back (for example after a restart): finished
     * generations are settled from their stored usage, the rest are released once they pass the timeout.
     */
    public int reconcileStuck(com.example.framepost.generation.ContentGenerationRepository generations) {
        Instant cutoff = Instant.now().minus(Duration.ofMinutes(properties.reservationTimeoutMinutes()));
        List<GenerationBilling> stuck = mongo.find(Query.query(Criteria.where("creditState")
                .is(CreditState.RESERVED).and("startedAt").lt(cutoff)), GenerationBilling.class);
        int resolved = 0;
        for (GenerationBilling billing : stuck) {
            try {
                Optional<ContentGeneration> content = generations.findById(billing.id());
                if (content.isPresent() && content.get().status() == Status.COMPLETED) {
                    var metadata = content.get().providerMetadata();
                    complete(billing.id(), metadata == null ? null : metadata.usage(),
                            metadata == null ? null : metadata.openAiImageUsage());
                } else {
                    fail(billing.id(), content.map(ContentGeneration::error).orElse("Generation timed out"));
                }
                resolved++;
            } catch (RuntimeException exception) {
                log.warn("Could not reconcile reservation for generation {}", billing.id(), exception);
            }
        }
        return resolved;
    }

    public record GenerationCredits(Long estimated, Long actual) {
    }

    /** Estimated and actual credits for the given generations, keyed by generation id. */
    public Map<String, GenerationCredits> creditsFor(Collection<String> generationIds) {
        if (generationIds.isEmpty()) {
            return Map.of();
        }
        return mongo.find(Query.query(Criteria.where("_id").in(generationIds)), GenerationBilling.class).stream()
                .collect(Collectors.toMap(GenerationBilling::id, billing -> new GenerationCredits(
                        billing.estimate() == null ? null : billing.estimate().credits(),
                        billing.actual() == null ? null : billing.actual().credits())));
    }

    public record TaskQuery(
            String userId,
            String search,
            String workflowKey,
            Status status,
            Instant from,
            Instant to
    ) {
    }

    public record Totals(
            long records,
            long billableDurationMs,
            long estimatedCredits,
            long actualCredits,
            BigDecimal estimatedUsd,
            BigDecimal actualUsd
    ) {
    }

    public List<GenerationBilling> find(TaskQuery query, int page, int size) {
        return mongo.find(filter(query).with(Sort.by(Sort.Direction.DESC, "startedAt"))
                .skip((long) page * size).limit(size), GenerationBilling.class);
    }

    public List<GenerationBilling> findForExport(TaskQuery query) {
        return mongo.find(filter(query).with(Sort.by(Sort.Direction.DESC, "startedAt")).limit(EXPORT_LIMIT),
                GenerationBilling.class);
    }

    public Totals totals(TaskQuery query) {
        Aggregation aggregation = Aggregation.newAggregation(
                Aggregation.match(criteria(query)),
                Aggregation.group()
                        .count().as("records")
                        .sum("billableDurationMs").as("billableDurationMs")
                        .sum("estimate.credits").as("estimatedCredits")
                        .sum("actual.credits").as("actualCredits")
                        .sum("estimate.costUsd").as("estimatedUsd")
                        .sum("actual.providerCostUsd").as("actualUsd"));
        Document row = mongo.aggregate(aggregation, GenerationBilling.class, Document.class).getUniqueMappedResult();
        if (row == null) {
            return new Totals(0, 0, 0, 0, BigDecimal.ZERO, BigDecimal.ZERO);
        }
        return new Totals(number(row, "records"), number(row, "billableDurationMs"),
                number(row, "estimatedCredits"), number(row, "actualCredits"),
                decimal(row, "estimatedUsd"), decimal(row, "actualUsd"));
    }

    public long count(TaskQuery query) {
        return mongo.count(filter(query), GenerationBilling.class);
    }

    private Query filter(TaskQuery query) {
        return new Query(criteria(query));
    }

    private static Criteria criteria(TaskQuery query) {
        Criteria criteria = new Criteria();
        List<Criteria> all = new java.util.ArrayList<>();
        if (query.userId() != null && !query.userId().isBlank()) {
            all.add(Criteria.where("userId").is(query.userId()));
        }
        if (query.workflowKey() != null && !query.workflowKey().isBlank()) {
            all.add(Criteria.where("workflowKey").is(query.workflowKey()));
        }
        if (query.status() != null) {
            all.add(Criteria.where("status").is(query.status()));
        }
        if (query.from() != null) {
            all.add(Criteria.where("startedAt").gte(query.from()));
        }
        if (query.to() != null) {
            all.add(Criteria.where("startedAt").lt(query.to()));
        }
        if (query.search() != null && !query.search().isBlank()) {
            Pattern pattern = Pattern.compile(Pattern.quote(query.search().trim()), Pattern.CASE_INSENSITIVE);
            all.add(new Criteria().orOperator(Criteria.where("_id").regex(pattern),
                    Criteria.where("taskName").regex(pattern)));
        }
        return all.isEmpty() ? criteria : criteria.andOperator(all);
    }

    /** Moves a generation out of RESERVED exactly once and returns its state before the move, or null if already moved. */
    private GenerationBilling claim(String generationId, CreditState next, Status status) {
        return mongo.findAndModify(
                Query.query(Criteria.where("_id").is(generationId).and("creditState").is(CreditState.RESERVED)),
                new Update().set("creditState", next).set("status", status),
                FindAndModifyOptions.options().returnNew(false), GenerationBilling.class);
    }

    private static BigDecimal parseDecimal(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            BigDecimal parsed = new BigDecimal(value.trim());
            return parsed.signum() < 0 ? null : parsed;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    private static Long parseLong(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    private static long number(Document row, String field) {
        Object value = row.get(field);
        return value instanceof Number number ? number.longValue() : 0;
    }

    private static BigDecimal decimal(Document row, String field) {
        Object value = row.get(field);
        if (value instanceof Decimal128 decimal) {
            return decimal.bigDecimalValue();
        }
        return value instanceof Number number ? new BigDecimal(number.toString()) : BigDecimal.ZERO;
    }
}
