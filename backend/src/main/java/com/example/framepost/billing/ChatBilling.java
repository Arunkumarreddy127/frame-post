package com.example.framepost.billing;

import java.math.BigDecimal;
import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

/**
 * Billing record for one chat reply. Chat cost is only known once OpenAI reports token usage, so the credits
 * are charged when the reply finishes. {@code debtCredits} is the part the user's lots could not cover.
 */
@Document("chat_billing")
public record ChatBilling(
        @Id String id,
        String userId,
        String conversationId,
        String model,
        Status status,
        Instant createdAt,
        long inputTokens,
        long cachedInputTokens,
        long outputTokens,
        @Field(targetType = FieldType.DECIMAL128) BigDecimal costUsd,
        long credits,
        long debtCredits,
        GenerationBilling.Fx fx,
        String error,
        @Field(targetType = FieldType.DECIMAL128) BigDecimal markupPercent
) {
    public enum Status { COMPLETED, FAILED }
}
