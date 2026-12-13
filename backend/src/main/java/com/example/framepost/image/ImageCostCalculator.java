package com.example.framepost.image;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

import com.example.framepost.config.ImageProperties.ImagePricing;
import com.fasterxml.jackson.databind.JsonNode;

public final class ImageCostCalculator {
    private static final BigDecimal MILLION = new BigDecimal("1000000");

    private ImageCostCalculator() {
    }

    /** Builds usage from the Images API `usage` node; cost is null when no rates are configured for the model. */
    public static ImageUsage fromResponse(String model, JsonNode usage, Map<String, ImagePricing> pricing) {
        if (usage == null || usage.isMissingNode() || usage.isNull()) {
            return null;
        }
        JsonNode details = usage.path("input_tokens_details");
        long cached = details.path("cached_tokens").asLong();
        long text = details.path("text_tokens").asLong();
        long image = details.path("image_tokens").asLong();
        if (text == 0 && image == 0) {
            text = usage.path("input_tokens").asLong();
        }
        // Cached tokens are a subset of the input tokens; bill them at the cached rate only.
        long cachedFromText = Math.min(cached, text);
        long cachedFromImage = Math.min(cached - cachedFromText, image);
        long output = usage.path("output_tokens").asLong();
        ImagePricing rates = pricing == null ? null : pricing.get(model);
        BigDecimal cost = null;
        if (rates != null && rates.complete()) {
            cost = rates.textInputUsdPerMillion().multiply(BigDecimal.valueOf(text - cachedFromText))
                    .add(rates.imageInputUsdPerMillion().multiply(BigDecimal.valueOf(image - cachedFromImage)))
                    .add(rates.cachedInputUsdPerMillion().multiply(BigDecimal.valueOf(cachedFromText + cachedFromImage)))
                    .add(rates.outputUsdPerMillion().multiply(BigDecimal.valueOf(output)))
                    .divide(MILLION, 8, RoundingMode.HALF_UP);
        }
        return new ImageUsage(text, image, cached, output, cost);
    }
}
