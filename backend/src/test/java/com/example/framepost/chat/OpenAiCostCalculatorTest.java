package com.example.framepost.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;

import com.example.framepost.config.OpenAiProperties.OpenAiPricing;
import org.junit.jupiter.api.Test;

class OpenAiCostCalculatorTest {
    private final OpenAiPricing pricing = OpenAiPricingTestFixture.pricing();

    @Test
    void defaultsNewFieldsWhenReadingLegacyConversationUsage() {
        ChatUsage usage = new ChatUsage(28_622, 1_244, 29_866, null, null);

        assertEquals(0L, usage.cachedInputTokens());
        assertEquals(BigDecimal.ZERO, usage.costUsd());
    }

    @Test
    void estimatesUsdUsingCurrentStandardModelRates() {
        ChatUsage usage = new ChatUsage(200_000, 200_000, 400_000);

        assertEquals(0, OpenAiCostCalculator.estimateUsd("gpt-6-luna", usage, pricing)
                .compareTo(new BigDecimal("0.12")));
        assertEquals(0, OpenAiCostCalculator.estimateUsd("gpt-6.2-sol", usage, pricing)
                .compareTo(new BigDecimal("2.4")));
        assertEquals(0, OpenAiCostCalculator.estimateUsd("gpt-6.1-terra", usage, pricing)
                .compareTo(new BigDecimal("1.2")));
    }

    @Test
    void usesCachedAndLongContextRates() {
        ChatUsage cachedUsage = new ChatUsage(200_000, 0, 200_000, 200_000L, BigDecimal.ZERO);
        ChatUsage longContextUsage = new ChatUsage(272_001, 0, 272_001);

        assertEquals(0, OpenAiCostCalculator.estimateUsd("gpt-6-luna", cachedUsage, pricing)
                .compareTo(new BigDecimal("0.002")));
        assertEquals(0, OpenAiCostCalculator.estimateUsd("gpt-6.1-terra", longContextUsage, pricing)
                .compareTo(new BigDecimal("0.544002")));
    }
}
