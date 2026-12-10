package com.example.framepost.cost;

import java.util.List;

/**
 * Pricing dimensions for one generation workflow. Dimension names match the request parameter names
 * used by the generation composer, so the same values drive estimates and the admin price grid.
 */
public record CostCatalogDefinition(
        String key,
        String label,
        String provider,
        String generationType,
        List<Dimension> dimensions,
        boolean countMultiplier
) {
    public CostCatalogDefinition {
        dimensions = List.copyOf(dimensions);
    }

    public long combinationCount() {
        return dimensions.stream().mapToLong(dimension -> dimension.values().size()).reduce(1L, (a, b) -> a * b);
    }

    public record Dimension(String name, String label, List<String> values) {
        public Dimension {
            values = List.copyOf(values);
        }
    }
}
