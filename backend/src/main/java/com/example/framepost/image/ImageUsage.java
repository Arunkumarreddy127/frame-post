package com.example.framepost.image;

import java.math.BigDecimal;

/** Token usage reported by the OpenAI Images API, with the USD cost calculated from configured rates. */
public record ImageUsage(
        long textInputTokens,
        long imageInputTokens,
        long cachedInputTokens,
        long outputTokens,
        BigDecimal costUsd
) {
}
