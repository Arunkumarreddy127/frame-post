package com.example.framepost.chat;

import java.math.BigDecimal;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;

public record ChatUsage(
        long inputTokens,
        long outputTokens,
        long totalTokens,
        Long cachedInputTokens,
        BigDecimal creditsUsed
) {
    public ChatUsage {
        cachedInputTokens = cachedInputTokens == null ? 0L : cachedInputTokens;
        creditsUsed = creditsUsed == null ? BigDecimal.ZERO : creditsUsed;
    }

    public ChatUsage(long inputTokens, long outputTokens, long totalTokens) {
        this(inputTokens, outputTokens, totalTokens, 0L, BigDecimal.ZERO);
    }

    public static ChatUsage zero() {
        return new ChatUsage(0, 0, 0, 0L, BigDecimal.ZERO);
    }

    public static ChatUsage from(JsonNode usage) {
        return new ChatUsage(
                usage.path("input_tokens").asLong(),
                usage.path("output_tokens").asLong(),
                usage.path("total_tokens").asLong(),
                usage.path("input_tokens_details").path("cached_tokens").asLong(),
                BigDecimal.ZERO
        );
    }

    public ChatUsage plus(ChatUsage other) {
        return new ChatUsage(
                inputTokens + other.inputTokens,
                outputTokens + other.outputTokens,
                totalTokens + other.totalTokens,
                cachedInputTokens + other.cachedInputTokens,
                creditsUsed.add(other.creditsUsed)
        );
    }

    public ChatUsage withCreditsUsed(BigDecimal value) {
        return new ChatUsage(inputTokens, outputTokens, totalTokens, cachedInputTokens, value);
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
