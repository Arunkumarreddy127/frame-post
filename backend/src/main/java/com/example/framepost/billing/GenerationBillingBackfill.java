package com.example.framepost.billing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import com.example.framepost.billing.GenerationBilling.Actual;
import com.example.framepost.billing.GenerationBilling.CreditState;
import com.example.framepost.billing.GenerationBilling.Source;
import com.example.framepost.generation.ContentGeneration;
import com.example.framepost.generation.ContentGeneration.Provider;
import com.example.framepost.generation.ContentGeneration.Status;

/**
 * One-time backfill of {@code generation_billing} from {@code content_generations} rows that carry an actual
 * price. Rows without a price are skipped. Backfilled rows have no estimate, no reservation and no effect on
 * any balance. Safe to re-run: existing billing rows are left alone. Run with the
 * {@code migrate-generation-billing} profile; add {@code --dry-run} to only count.
 */
@Component
@Profile("migrate-generation-billing")
public class GenerationBillingBackfill implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(GenerationBillingBackfill.class);

    private final MongoTemplate mongo;
    private final CreditConversion conversion;
    private final ApplicationContext context;

    public GenerationBillingBackfill(MongoTemplate mongo, CreditConversion conversion, ApplicationContext context) {
        this.mongo = mongo;
        this.conversion = conversion;
        this.context = context;
    }

    public record Result(int read, int created, int existing, int skippedUnpriced) {
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean dryRun = args.containsOption("dry-run");
        Result result = backfill(dryRun);
        log.info("Generation billing backfill: read={}, created={}, existing={}, skippedUnpriced={}, dryRun={}",
                result.read(), result.created(), result.existing(), result.skippedUnpriced(), dryRun);
        SpringApplication.exit(context);
    }

    public Result backfill(boolean dryRun) {
        int read = 0;
        int created = 0;
        int existing = 0;
        int skipped = 0;
        Query query = new Query(new Criteria().orOperator(
                Criteria.where("providerMetadata.usage.consumeMoney").exists(true),
                Criteria.where("providerMetadata.openAiImageUsage.costUsd").exists(true)));
        try (var stream = mongo.stream(query, ContentGeneration.class)) {
            var iterator = stream.iterator();
            while (iterator.hasNext()) {
                ContentGeneration generation = iterator.next();
                read++;
                GenerationBilling billing = toBilling(generation);
                if (billing == null) {
                    skipped++;
                    continue;
                }
                if (dryRun) {
                    created++;
                    continue;
                }
                try {
                    mongo.insert(billing);
                    created++;
                } catch (DuplicateKeyException duplicate) {
                    existing++;
                }
            }
        }
        return new Result(read, created, existing, skipped);
    }

    GenerationBilling toBilling(ContentGeneration generation) {
        var metadata = generation.providerMetadata();
        if (metadata == null) {
            return null;
        }
        BigDecimal usd = null;
        String coins = null;
        Long billableMs = null;
        if (metadata.usage() != null) {
            usd = parse(metadata.usage().consumeMoney());
            coins = metadata.usage().consumeCoins();
            try {
                String seconds = metadata.usage().taskCostTime();
                billableMs = seconds == null ? null : Long.parseLong(seconds.trim()) * 1000;
            } catch (NumberFormatException invalid) {
                billableMs = null;
            }
        } else if (metadata.openAiImageUsage() != null) {
            usd = metadata.openAiImageUsage().costUsd();
        }
        if (usd == null) {
            return null;
        }
        Instant startedAt = generation.createdAt();
        boolean image = generation.provider() == Provider.OPENAI;
        return new GenerationBilling(
                generation.id(), generation.userId(), generation.provider(), generation.workflowKey(),
                generation.generationType(), image ? "GPT Image" : generation.workflowKey(),
                metadata.runningHubTaskId(), generation.status() == null ? Status.COMPLETED : generation.status(),
                startedAt, null, null, billableMs, generation.error(), null,
                new Actual(usd, coins, conversion.creditsForUsd(usd), true), conversion.fx(), null,
                Source.BACKFILL, CreditState.NONE, 0, List.of());
    }

    private static BigDecimal parse(String value) {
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
}
