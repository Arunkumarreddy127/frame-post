package com.example.framepost.billing;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** A user's current recurring plan. One document per user and plan ({@code id} = userId:planId). */
@Document("user_subscriptions")
public record UserSubscription(
        @Id String id,
        String userId,
        String planId,
        String planName,
        Status status,
        Instant currentPeriodStart,
        Instant currentPeriodEnd,
        boolean cancelAtPeriodEnd,
        Instant updatedAt
) {
    /** PAST_DUE: the period ended and a renewal request awaits approval, within the grace window. */
    public enum Status { ACTIVE, PAST_DUE, EXPIRED, CANCELLED }
}
