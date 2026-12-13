package com.example.framepost.billing;

import java.math.BigDecimal;
import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

/**
 * A credit plan created by an admin. {@code priceUsd} is admin-only; users see credits. A null
 * {@code creditValidityDays} means the granted credits never expire.
 */
@Document("subscription_plans")
public record SubscriptionPlan(
        @Id String id,
        String name,
        String description,
        long credits,
        @Field(targetType = FieldType.DECIMAL128) BigDecimal priceUsd,
        Integer creditValidityDays,
        Recurrence recurrence,
        boolean active,
        int sortOrder,
        Instant createdAt,
        Instant updatedAt
) {
    public enum Recurrence { NONE, MONTHLY, YEARLY }
}
