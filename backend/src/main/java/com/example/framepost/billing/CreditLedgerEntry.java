package com.example.framepost.billing;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Append-only record of a credit movement. {@code credits} is signed: positive adds, negative spends.
 * {@code idempotencyKey} is unique, so a retried operation cannot be recorded twice.
 */
@Document("credit_ledger")
public record CreditLedgerEntry(
        @Id String id,
        String userId,
        Type type,
        long credits,
        Long balanceAfter,
        String generationId,
        String lotId,
        String subscriptionRequestId,
        Payment payment,
        String note,
        String actor,
        String idempotencyKey,
        Instant createdAt
) {
    public enum Type { PURCHASE, RESERVE, SETTLE, REFUND, EXPIRE, ADJUSTMENT, REFERRAL }

    /** {@code method} is MANUAL until a payment gateway exists. */
    public record Payment(String method, String planId, String planName, String currency, String amount) {
    }
}
