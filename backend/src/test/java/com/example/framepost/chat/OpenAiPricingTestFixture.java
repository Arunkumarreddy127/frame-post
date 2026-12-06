package com.example.framepost.chat;

import java.math.BigDecimal;
import java.util.Map;

import com.example.framepost.config.OpenAiProperties.CreditPricing;
import com.example.framepost.config.OpenAiProperties.ModelPricing;

public final class OpenAiPricingTestFixture {
    private OpenAiPricingTestFixture() {
    }

    public static CreditPricing pricing() {
        return new CreditPricing(
                new BigDecimal("100"),
                272_000,
                Map.of(
                        "gpt-6-luna", rates("0.10", "0.50", "0.01", "0.20", "0.75", "0.02"),
                        "gpt-6.2-sol", rates("2.00", "10.00", "0.10", "4.00", "15.00", "0.20"),
                        "gpt-6.1-terra", rates("1.00", "5.00", "0.05", "2.00", "7.50", "0.10")
                )
        );
    }

    private static ModelPricing rates(
            String input,
            String output,
            String cachedInput,
            String longInput,
            String longOutput,
            String longCachedInput
    ) {
        return new ModelPricing(
                new BigDecimal(input),
                new BigDecimal(output),
                new BigDecimal(cachedInput),
                new BigDecimal(longInput),
                new BigDecimal(longOutput),
                new BigDecimal(longCachedInput)
        );
    }
}
