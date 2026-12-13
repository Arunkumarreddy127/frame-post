package com.example.framepost.config;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

@ConfigurationProperties(prefix = "framepost.openai")
public record OpenAiProperties(
        String apiKey,
        List<String> allowedModels,
        long requestTimeoutSeconds,
        OpenAiPricing pricing
) {
    @ConstructorBinding
    public OpenAiProperties {
    }

    public OpenAiProperties(String apiKey, List<String> allowedModels, long requestTimeoutSeconds) {
        this(apiKey, allowedModels, requestTimeoutSeconds, null);
    }

    public record OpenAiPricing(
            long longContextTokenThreshold,
            Map<String, ModelPricing> models
    ) {
        public OpenAiPricing {
            models = models == null ? Map.of() : Map.copyOf(models);
        }
    }

    public record ModelPricing(
            BigDecimal inputUsdPerMillion,
            BigDecimal outputUsdPerMillion,
            BigDecimal cachedInputUsdPerMillion,
            BigDecimal longInputUsdPerMillion,
            BigDecimal longOutputUsdPerMillion,
            BigDecimal longCachedInputUsdPerMillion
    ) {
    }
}
