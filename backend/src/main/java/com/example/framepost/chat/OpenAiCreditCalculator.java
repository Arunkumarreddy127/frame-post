package com.example.framepost.chat;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.example.framepost.config.OpenAiProperties.CreditPricing;
import com.example.framepost.config.OpenAiProperties.ModelPricing;

public final class OpenAiCreditCalculator {
    private static final BigDecimal MILLION = new BigDecimal("1000000");
    private static final int CREDIT_SCALE = 8;

    private OpenAiCreditCalculator() {
    }

    public static BigDecimal estimateCredits(String model, ChatUsage usage, CreditPricing pricing) {
        if (pricing == null || pricing.creditsPerUsd() == null) {
            throw new IllegalStateException("OpenAI credit pricing is not configured");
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
        return costUsdPerMillion.multiply(pricing.creditsPerUsd())
                .divide(MILLION, CREDIT_SCALE, RoundingMode.HALF_UP);
    }

    public static ChatUsage priceUsage(String model, ChatUsage usage, CreditPricing pricing) {
        return usage.withCreditsUsed(estimateCredits(model, usage, pricing));
    }
}
