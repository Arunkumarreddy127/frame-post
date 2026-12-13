package com.example.framepost.billing;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * One grant of credits. Spending draws from the lot that expires soonest. {@code expiresAt} is null for credits
 * that never expire. {@code creditsRemaining} is the live balance of this grant.
 */
@Document("credit_lots")
public record CreditLot(
        @Id String id,
        String userId,
        Source source,
        String subscriptionRequestId,
        long creditsGranted,
        long creditsRemaining,
        Instant grantedAt,
        Instant expiresAt,
        long expiredCredits
) {
    public enum Source { SUBSCRIPTION, ADJUSTMENT, REFERRAL }

    public boolean activeAt(Instant now) {
        return creditsRemaining > 0 && (expiresAt == null || expiresAt.isAfter(now));
    }
}
