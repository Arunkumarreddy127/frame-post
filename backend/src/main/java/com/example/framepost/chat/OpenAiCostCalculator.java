package com.example.framepost.chat;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.example.framepost.config.OpenAiProperties.OpenAiPricing;
import com.example.framepost.config.OpenAiProperties.ModelPricing;

public final class OpenAiCostCalculator {
    private static final BigDecimal MILLION = new BigDecimal("1000000");
    private static final int USD_SCALE = 8;

    private OpenAiCostCalculator() {
    }

    public static BigDecimal estimateUsd(String model, ChatUsage usage, OpenAiPricing pricing) {
        if (pricing == null) {
            throw new IllegalStateException("OpenAI pricing is not configured");
        }

        ModelPricing rates = pricing.models().get(model);
        if (rates == null) {
            throw new IllegalArgumentException("No OpenAI pricing is configured for model " + model);
        }

        if (rates.inputUsdPerMillion() == null
                || rates.outputUsdPerMillion() == null
                || rates.cachedInputUsdPerMillion() == null
                || rates.longInputUsdPerMillion() == null
                || rates.longOutputUsdPerMillion() == null
                || rates.longCachedInputUsdPerMillion() == null) {
            throw new IllegalStateException("OpenAI token pricing is incomplete for model " + model);
        }

        long cachedInputTokens = Math.min(usage.inputTokens(), usage.cachedInputTokens());
        long regularInputTokens = usage.inputTokens() - cachedInputTokens;
        boolean longContext = usage.inputTokens() > pricing.longContextTokenThreshold();
        BigDecimal inputRate = longContext ? rates.longInputUsdPerMillion() : rates.inputUsdPerMillion();
        BigDecimal cachedInputRate = longContext
                ? rates.longCachedInputUsdPerMillion()
                : rates.cachedInputUsdPerMillion();
        BigDecimal outputRate = longContext ? rates.longOutputUsdPerMillion() : rates.outputUsdPerMillion();
        BigDecimal costUsdPerMillion = inputRate.multiply(BigDecimal.valueOf(regularInputTokens))
                .add(cachedInputRate.multiply(BigDecimal.valueOf(cachedInputTokens)))
                .add(outputRate.multiply(BigDecimal.valueOf(usage.outputTokens())));
        return costUsdPerMillion.divide(MILLION, USD_SCALE, RoundingMode.HALF_UP);
    }

    public static ChatUsage priceUsage(String model, ChatUsage usage, OpenAiPricing pricing) {
        return usage.withCostUsd(estimateUsd(model, usage, pricing));
    }
}
