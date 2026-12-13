package com.example.framepost.image;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigDecimal;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.example.framepost.config.ImageProperties.ImagePricing;
import com.fasterxml.jackson.databind.ObjectMapper;

class ImageCostCalculatorTest {

    private static final Map<String, ImagePricing> PRICING = Map.of("m", new ImagePricing(
            new BigDecimal("5"), new BigDecimal("8"), new BigDecimal("1"), new BigDecimal("30")));

    @Test
    void pricesTextImageCachedAndOutputTokens() throws Exception {
        var usage = new ObjectMapper().readTree("""
                {"input_tokens":2000,"output_tokens":1000,
                 "input_tokens_details":{"text_tokens":1000,"image_tokens":1000,"cached_tokens":500}}""");

        ImageUsage result = ImageCostCalculator.fromResponse("m", usage, PRICING);

        // 500*5 + 1000*8 + 500*1 + 1000*30 = 41000 per million
        assertEquals(0, new BigDecimal("0.041").compareTo(result.costUsd()));
        assertEquals(1000, result.outputTokens());
    }

    @Test
    void costIsNullWithoutConfiguredRates() throws Exception {
        var usage = new ObjectMapper().readTree("{\"input_tokens\":10,\"output_tokens\":5}");
        assertNull(ImageCostCalculator.fromResponse("unknown", usage, PRICING).costUsd());
    }
}
