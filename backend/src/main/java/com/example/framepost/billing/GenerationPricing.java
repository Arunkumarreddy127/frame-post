package com.example.framepost.billing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.cost.CostCatalogEntry;
import com.example.framepost.cost.CostCatalogEntry.PriceAccuracy;
import com.example.framepost.cost.CostCatalogService;
import com.example.framepost.cost.CostCatalogService.CatalogPrice;

/** Prices a generation from the admin cost catalogue. The estimate the user sees and the one stored at submit come from here. */
@Component
public class GenerationPricing {

    /** USD amounts are null when the catalogue has no price. */
    public record PriceEstimate(
            String workflowKey,
            String instanceType,
            BigDecimal estimatedUsd,
            BigDecimal minimumUsd,
            BigDecimal maximumUsd,
            int sampleCount,
            String basis,
            String message,
            PriceAccuracy priceAccuracy
    ) {
        public boolean priced() {
            return estimatedUsd != null;
        }
    }

    private final CostCatalogService costCatalog;

    public GenerationPricing(CostCatalogService costCatalog) {
        this.costCatalog = costCatalog;
    }

    /** Estimate for a RunningHub workflow, matching progressively: exact, duration + resolution, resolution, duration, any. */
    public PriceEstimate runningHub(String workflowKey, String instanceType, Map<String, String> inputs) {
        String tier = instanceType == null || instanceType.isBlank() ? "default" : instanceType;
        Map<String, String> inputsWithTier = new LinkedHashMap<>(inputs == null ? Map.of() : inputs);
        inputsWithTier.put("instanceType", tier);

        List<CostCatalogEntry> matched = costCatalog.estimateByProgressiveMatch(workflowKey, inputsWithTier);
        List<BigDecimal> amounts = matched.stream().map(CostCatalogEntry::amountUsd).filter(Objects::nonNull).toList();
        if (amounts.isEmpty()) {
            return new PriceEstimate(workflowKey, tier, null, null, null, 0, "UNAVAILABLE",
                    "No pricing configured in the cost catalogue for this workflow.", null);
        }

        CostCatalogEntry first = matched.getFirst();
        String basis = matched.size() == 1 && comparableInputs(first.dimensions()).equals(comparableInputs(inputs))
                ? "CATALOG" : determineCatalogBasis(first.dimensions(), inputs);
        return new PriceEstimate(workflowKey, tier, median(amounts),
                amounts.stream().min(BigDecimal::compareTo).orElseThrow(),
                amounts.stream().max(BigDecimal::compareTo).orElseThrow(),
                matched.size(), basis, determineCatalogMessage(basis), first.priceAccuracy());
    }

    /** Estimate from the catalogue for workflows such as GPT image, which have no run history. */
    public PriceEstimate catalog(String catalogKey, Map<String, String> params) {
        CatalogPrice price = costCatalog.estimate(catalogKey, params);
        if (price.unitUsd() == null) {
            return new PriceEstimate(catalogKey, null, null, null, null, 0, "CATALOG_UNPRICED",
                    "No price is set in the cost catalogue for this configuration.", null);
        }
        String message = price.count() > 1
                ? "Cost catalogue price for " + price.count() + " images."
                : "Cost catalogue price for this exact configuration.";
        return new PriceEstimate(catalogKey, null, price.totalUsd(), price.totalUsd(), price.totalUsd(), 0,
                "CATALOG", message, price.priceAccuracy());
    }

    /** Like {@link #catalog} but never throws: an unsupported combination is simply unpriced. */
    public PriceEstimate catalogOrUnpriced(String catalogKey, Map<String, String> params) {
        try {
            return catalog(catalogKey, params);
        } catch (ResponseStatusException invalid) {
            return new PriceEstimate(catalogKey, null, null, null, null, 0, "CATALOG_UNPRICED",
                    "No price is set in the cost catalogue for this configuration.", null);
        }
    }

    private static String determineCatalogBasis(Map<String, String> entryDimensions, Map<String, String> inputs) {
        if (comparableInputs(entryDimensions).equals(comparableInputs(inputs))) {
            return "CATALOG";
        } else if (hasDimension(entryDimensions, "duration") && hasDimension(entryDimensions, "longestSide")) {
            return "CATALOG_SAME_DURATION_RESOLUTION";
        } else if (hasDimension(entryDimensions, "longestSide")) {
            return "CATALOG_SAME_RESOLUTION";
        } else if (hasDimension(entryDimensions, "duration")) {
            return "CATALOG_SAME_DURATION";
        }
        return "CATALOG";
    }

    private static String determineCatalogMessage(String basis) {
        return switch (basis) {
            case "CATALOG" -> "Cost catalogue price for this exact configuration.";
            case "CATALOG_SAME_DURATION_RESOLUTION" -> "No exact match; based on the same duration and resolution (from catalogue).";
            case "CATALOG_SAME_RESOLUTION" -> "No exact match; based on the same resolution (from catalogue).";
            case "CATALOG_SAME_DURATION" -> "No exact match; based on the same duration (from catalogue).";
            default -> "Cost catalogue price.";
        };
    }

    private static boolean hasDimension(Map<String, String> dimensions, String key) {
        String value = dimensions == null ? null : dimensions.get(key);
        return value != null && !value.isBlank();
    }

    private static BigDecimal median(List<BigDecimal> values) {
        List<BigDecimal> sorted = values.stream().sorted().toList();
        int middle = sorted.size() / 2;
        if (sorted.size() % 2 == 1) {
            return sorted.get(middle).setScale(6, RoundingMode.HALF_UP);
        }
        return sorted.get(middle - 1).add(sorted.get(middle))
                .divide(BigDecimal.valueOf(2), 6, RoundingMode.HALF_UP);
    }

    private static Map<String, String> comparableInputs(Map<String, String> inputs) {
        Map<String, String> comparable = new LinkedHashMap<>();
        if (inputs != null) {
            inputs.forEach((key, value) -> {
                if (!Set.of("prompt", "negativePrompt", "seed", "workflowKey", "instanceType")
                        .contains(key) && value != null && !value.isBlank()) {
                    comparable.put(key, value);
                }
            });
        }
        return comparable;
    }
}
