package com.example.framepost.chat;

import java.math.BigDecimal;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;

public record ChatUsage(
        long inputTokens,
        long outputTokens,
        long totalTokens,
        Long cachedInputTokens,
        BigDecimal costUsd,
        BigDecimal creditsUsed
) {
    public ChatUsage {
        cachedInputTokens = cachedInputTokens == null ? 0L : cachedInputTokens;
        costUsd = costUsd == null ? BigDecimal.ZERO : costUsd;
        creditsUsed = creditsUsed == null ? BigDecimal.ZERO : creditsUsed;
    }

    public ChatUsage(long inputTokens, long outputTokens, long totalTokens) {
        this(inputTokens, outputTokens, totalTokens, 0L, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    public ChatUsage(
            long inputTokens, long outputTokens, long totalTokens, Long cachedInputTokens, BigDecimal costUsd
    ) {
        this(inputTokens, outputTokens, totalTokens, cachedInputTokens, costUsd, BigDecimal.ZERO);
    }

    public static ChatUsage zero() {
        return new ChatUsage(0, 0, 0, 0L, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    public static ChatUsage from(JsonNode usage) {
        return new ChatUsage(
                usage.path("input_tokens").asLong(),
                usage.path("output_tokens").asLong(),
                usage.path("total_tokens").asLong(),
                usage.path("input_tokens_details").path("cached_tokens").asLong(),
                BigDecimal.ZERO,
                BigDecimal.ZERO
        );
    }

    public ChatUsage plus(ChatUsage other) {
        return new ChatUsage(
                inputTokens + other.inputTokens,
                outputTokens + other.outputTokens,
                totalTokens + other.totalTokens,
                cachedInputTokens + other.cachedInputTokens,
                costUsd.add(other.costUsd),
                creditsUsed.add(other.creditsUsed)
        );
    }

    public ChatUsage withCostUsd(BigDecimal value) {
        return new ChatUsage(inputTokens, outputTokens, totalTokens, cachedInputTokens, value, creditsUsed);
    }

    /** Sets the app credits charged for this usage. */
    public ChatUsage withCreditsUsed(BigDecimal value) {
        return new ChatUsage(inputTokens, outputTokens, totalTokens, cachedInputTokens, costUsd, value);
    }

    /** Carries the usage of completed OpenAI calls out of a failed reply, as a suppressed exception. */
    public static final class Partial extends RuntimeException {
        private final transient ChatUsage usage;

        public Partial(ChatUsage usage) {
            super("Usage before failure", null, false, false);
            this.usage = usage;
        }
    }

    public static ChatUsage partialFrom(Throwable failure) {
        for (Throwable suppressed : failure.getSuppressed()) {
            if (suppressed instanceof Partial partial) {
                return partial.usage;
            }
        }
        return zero();
    }

    public static void attachPartial(Throwable failure, ChatUsage usage) {
        failure.addSuppressed(new Partial(usage));
    }

    public Map<String, Object> asSseData() {
        return Map.of(
                "input_tokens", inputTokens,
                "output_tokens", outputTokens,
                "total_tokens", totalTokens,
                "cached_input_tokens", cachedInputTokens,
                "credits_used", creditsUsed
        );
    }
}
