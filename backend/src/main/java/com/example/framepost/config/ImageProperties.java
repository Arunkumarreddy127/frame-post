package com.example.framepost.config;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

@ConfigurationProperties(prefix = "framepost.image")
public record ImageProperties(
        List<String> allowedModels,
        long requestTimeoutSeconds,
        Map<String, ImagePricing> pricing
) {
    @ConstructorBinding
    public ImageProperties {
        pricing = pricing == null ? Map.of() : Map.copyOf(pricing);
    }

    public ImageProperties(List<String> allowedModels, long requestTimeoutSeconds) {
        this(allowedModels, requestTimeoutSeconds, null);
    }

    public record ImagePricing(
            BigDecimal textInputUsdPerMillion,
            BigDecimal imageInputUsdPerMillion,
            BigDecimal cachedInputUsdPerMillion,
            BigDecimal outputUsdPerMillion
    ) {
        public boolean complete() {
            return textInputUsdPerMillion != null && imageInputUsdPerMillion != null
                    && cachedInputUsdPerMillion != null && outputUsdPerMillion != null;
        }
    }
}
