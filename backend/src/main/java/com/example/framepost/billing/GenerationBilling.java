package com.example.framepost.billing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import com.example.framepost.cost.CostCatalogEntry.PriceAccuracy;
import com.example.framepost.generation.ContentGeneration;

/**
 * Billing record for one generation ({@code _id} is the generation id). It outlives the generation's
 * content so cost history survives deletion. {@code estimate} is stored when the user submits and is never
 * recalculated; {@code actual} is written when the provider reports the final cost.
 * {@code allocations} records which credit lots paid for the reservation.
 */
@Document("generation_billing")
public record GenerationBilling(
        @Id String id,
        String userId,
        ContentGeneration.Provider provider,
        String workflowKey,
        ContentGeneration.MediaType generationType,
        String taskName,
        String providerTaskId,
        ContentGeneration.Status status,
        Instant startedAt,
        Instant completedAt,
        Long durationMs,
        Long billableDurationMs,
        String error,
        Estimate estimate,
        Actual actual,
        Fx fx,
        Long varianceCredits,
        Source source,
        CreditState creditState,
        long reservedCredits,
        List<Allocation> allocations
) {
    public enum Source { LIVE, BACKFILL }

    public enum CreditState { NONE, RESERVED, SETTLED, REFUNDED }

    public record Estimate(
            @Field(targetType = FieldType.DECIMAL128) BigDecimal costUsd,
            Long credits,
            PriceAccuracy priceAccuracy,
            String basis,
            Map<String, String> pricingInputs,
            @Field(targetType = FieldType.DECIMAL128) BigDecimal markupPercent
    ) {
    }

    public record Actual(
            @Field(targetType = FieldType.DECIMAL128) BigDecimal providerCostUsd,
            String providerCoins,
            Long credits,
            boolean priceKnown
    ) {
    }

    public record Fx(
            @Field(targetType = FieldType.DECIMAL128) BigDecimal creditsPerInr,
            @Field(targetType = FieldType.DECIMAL128) BigDecimal inrPerUsd,
            @Field(targetType = FieldType.DECIMAL128) BigDecimal creditsPerUsd
    ) {
    }

    public record Allocation(String lotId, long credits) {
    }

    public GenerationBilling {
        allocations = allocations == null ? List.of() : List.copyOf(allocations);
        estimate = estimate == null ? null : new Estimate(estimate.costUsd(), estimate.credits(),
                estimate.priceAccuracy(), estimate.basis(),
                estimate.pricingInputs() == null ? Map.of() : Map.copyOf(estimate.pricingInputs()),
                estimate.markupPercent());
    }
}
