package com.example.framepost.billing;

import java.math.BigDecimal;
import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

/** A user's request for a plan, approved manually by an admin until a payment gateway exists. */
@Document("subscription_requests")
public record SubscriptionRequest(
        @Id String id,
        String userId,
        String userName,
        String userEmail,
        String planId,
        String planName,
        long credits,
        @Field(targetType = FieldType.DECIMAL128) BigDecimal priceUsd,
        Integer creditValidityDays,
        SubscriptionPlan.Recurrence recurrence,
        Kind kind,
        Status status,
        Instant createdAt,
        Instant decidedAt,
        String decidedBy,
        String adminNote
) {
    public enum Kind { NEW, RENEWAL }

    public enum Status { PENDING, APPROVED, REJECTED, CANCELLED }
}
