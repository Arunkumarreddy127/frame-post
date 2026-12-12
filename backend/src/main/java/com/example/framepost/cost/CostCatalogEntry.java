package com.example.framepost.cost;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

/**
 * A price for one dimension combination. Combinations without a document are unpriced (TBD).
 * {@code dimensionsKey} is {@code name=value} pairs joined with {@code |} in definition order.
 * The unique {@code catalogKey + dimensionsKey} index is created by {@link CostCatalogIndexes}.
 * {@code priceAccuracy} indicates whether the price is accurate or an estimate.
 */
@Document("cost_catalog_entries")
public record CostCatalogEntry(
        @Id String id,
        String catalogKey,
        String dimensionsKey,
        Map<String, String> dimensions,
        @Field(targetType = FieldType.DECIMAL128) BigDecimal amountUsd,
        String updatedBy,
        Instant updatedAt,
        PriceAccuracy priceAccuracy
) {
    public CostCatalogEntry {
        dimensions = dimensions == null ? Map.of() : Map.copyOf(dimensions);
        priceAccuracy = priceAccuracy == null ? PriceAccuracy.ESTIMATE : priceAccuracy;
    }

    public enum PriceAccuracy {
        ACCURATE, ESTIMATE
    }
}
