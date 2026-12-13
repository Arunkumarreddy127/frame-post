package com.example.framepost.cost;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.cost.CostCatalogDefinition.Dimension;

/** Admin-maintained USD prices per dimension combination, used for estimates before generating. */
@Service
public class CostCatalogService {

    public static final int MAX_COUNT = 4;
    private static final int MAX_SCALE = 6;

    private final CostCatalogEntryRepository repository;

    public CostCatalogService(CostCatalogEntryRepository repository) {
        this.repository = repository;
    }

    public record CatalogView(
            String key,
            String label,
            String provider,
            String generationType,
            List<Dimension> dimensions,
            boolean countMultiplier,
            long combinationCount,
            long pricedCount
    ) {
    }

    public record EntryView(
            Map<String, String> dimensions,
            String dimensionsKey,
            String amountUsd,
            String updatedBy,
            Instant updatedAt,
            CostCatalogEntry.PriceAccuracy priceAccuracy
    ) {
        static EntryView from(CostCatalogEntry entry) {
            return new EntryView(entry.dimensions(), entry.dimensionsKey(),
                    entry.amountUsd().toPlainString(), entry.updatedBy(), entry.updatedAt(),
                    entry.priceAccuracy());
        }
    }

    /** A blank or null {@code amountUsd} clears the price, leaving the combination TBD. */
    public record EntryUpdate(Map<String, String> dimensions, String amountUsd, CostCatalogEntry.PriceAccuracy priceAccuracy) {
    }

    public record SaveRequest(List<EntryUpdate> entries) {
    }

    /** {@code unitUsd} is null when the combination is unpriced. */
    public record CatalogPrice(
            String catalogKey,
            Map<String, String> dimensions,
            BigDecimal unitUsd,
            int count,
            BigDecimal totalUsd,
            CostCatalogEntry.PriceAccuracy priceAccuracy
    ) {
    }

    public List<CatalogView> catalogs() {
        return CostCatalogRegistry.all().stream()
                .map(definition -> new CatalogView(
                        definition.key(), definition.label(), definition.provider(), definition.generationType(),
                        definition.dimensions(), definition.countMultiplier(), definition.combinationCount(),
                        repository.countByCatalogKey(definition.key())))
                .toList();
    }

    public List<EntryView> entries(String catalogKey) {
        definition(catalogKey);
        return repository.findByCatalogKey(catalogKey).stream()
                .sorted((a, b) -> a.dimensionsKey().compareTo(b.dimensionsKey()))
                .map(EntryView::from)
                .toList();
    }

    /**
     * Applies a batch of price changes. Every row is validated before anything is written, so a bad row
     * cannot leave a partially applied update.
     */
    public List<EntryView> save(String catalogKey, SaveRequest request, String adminUsername) {
        CostCatalogDefinition definition = definition(catalogKey);
        if (request == null || request.entries() == null) {
            throw badRequest("entries are required");
        }
        Map<String, CostCatalogEntry> existing = repository.findByCatalogKey(catalogKey).stream()
                .collect(Collectors.toMap(CostCatalogEntry::dimensionsKey, Function.identity()));
        Set<String> seen = new HashSet<>();
        List<CostCatalogEntry> toSave = new ArrayList<>();
        List<CostCatalogEntry> toDelete = new ArrayList<>();
        Instant now = Instant.now();
        for (EntryUpdate update : request.entries()) {
            Map<String, String> resolved = resolveOrBadRequest(definition, update.dimensions());
            String key = dimensionsKey(resolved);
            if (!seen.add(key)) {
                throw badRequest("Duplicate combination: " + key);
            }
            BigDecimal amount = parseAmount(update.amountUsd());
            CostCatalogEntry current = existing.get(key);
            CostCatalogEntry.PriceAccuracy accuracy = update.priceAccuracy() == null ? CostCatalogEntry.PriceAccuracy.ESTIMATE : update.priceAccuracy();
            if (amount == null) {
                if (current != null) {
                    toDelete.add(current);
                }
            } else if (current == null || current.amountUsd().compareTo(amount) != 0 || current.priceAccuracy() != accuracy) {
                toSave.add(new CostCatalogEntry(
                        current == null ? null : current.id(), catalogKey, key, resolved, amount, adminUsername, now, accuracy));
            }
        }
        repository.deleteAll(toDelete);
        repository.saveAll(toSave);
        return entries(catalogKey);
    }

    /** Estimate for one generation. Unpriced combinations return a null unit price, never zero. */
    public CatalogPrice estimate(String catalogKey, Map<String, String> params) {
        CostCatalogDefinition definition = definition(catalogKey);
        Map<String, String> resolved = resolveOrBadRequest(definition, params);
        int count = count(definition, params);
        Optional<CostCatalogEntry> entry = repository.findByCatalogKeyAndDimensionsKey(catalogKey, dimensionsKey(resolved));
        BigDecimal unit = entry.map(CostCatalogEntry::amountUsd).orElse(null);
        CostCatalogEntry.PriceAccuracy accuracy = entry.map(CostCatalogEntry::priceAccuracy).orElse(CostCatalogEntry.PriceAccuracy.ESTIMATE);
        return new CatalogPrice(catalogKey, resolved, unit,
                count, unit == null ? null : unit.multiply(BigDecimal.valueOf(count)), accuracy);
    }

    /** Unit price for a workflow, or empty when the catalogue has no price for these inputs. */
    public Optional<BigDecimal> unitPrice(String catalogKey, Map<String, String> params) {
        return CostCatalogRegistry.find(catalogKey).flatMap(definition -> {
            Map<String, String> resolved;
            try {
                resolved = resolve(definition, params);
            } catch (IllegalArgumentException invalid) {
                return Optional.empty();
            }
            return repository.findByCatalogKeyAndDimensionsKey(catalogKey, dimensionsKey(resolved))
                    .map(CostCatalogEntry::amountUsd);
        });
    }

    static String dimensionsKey(Map<String, String> resolved) {
        return resolved.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.joining("|"));
    }

    /** Returns the dimension values in definition order; throws when one is missing or unsupported. */
    static Map<String, String> resolve(CostCatalogDefinition definition, Map<String, String> params) {
        Map<String, String> resolved = new LinkedHashMap<>();
        for (Dimension dimension : definition.dimensions()) {
            String value = params == null ? null : params.get(dimension.name());
            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException(dimension.name() + " is required");
            }
            String trimmed = value.trim();
            if (!dimension.values().contains(trimmed)) {
                throw new IllegalArgumentException("Unsupported " + dimension.name() + ": " + value);
            }
            resolved.put(dimension.name(), trimmed);
        }
        return resolved;
    }

    private static Map<String, String> resolveOrBadRequest(CostCatalogDefinition definition, Map<String, String> params) {
        try {
            return resolve(definition, params);
        } catch (IllegalArgumentException invalid) {
            throw badRequest(invalid.getMessage());
        }
    }

    private static int count(CostCatalogDefinition definition, Map<String, String> params) {
        if (!definition.countMultiplier()) {
            return 1;
        }
        String raw = params.get("count");
        if (raw == null || raw.isBlank()) {
            return 1;
        }
        try {
            int count = Integer.parseInt(raw.trim());
            if (count >= 1 && count <= MAX_COUNT) {
                return count;
            }
        } catch (NumberFormatException ignored) {
            // Reported below with the range message.
        }
        throw badRequest("count must be between 1 and " + MAX_COUNT);
    }

    private static BigDecimal parseAmount(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        BigDecimal amount;
        try {
            amount = new BigDecimal(raw.trim());
        } catch (NumberFormatException invalid) {
            throw badRequest("Invalid amount: " + raw);
        }
        if (amount.signum() < 0) {
            throw badRequest("Amount cannot be negative: " + raw);
        }
        if (amount.scale() > MAX_SCALE) {
            throw badRequest("Amount can have at most " + MAX_SCALE + " decimal places: " + raw);
        }
        return amount;
    }

    private static CostCatalogDefinition definition(String catalogKey) {
        return CostCatalogRegistry.find(catalogKey)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cost catalogue not found"));
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    /**
     * Progressive matching for Running Hub workflows. Returns priced catalogue entries matching the given
     * inputs, falling back through increasingly relaxed criteria. Returns empty if no matches found.
     * Uses same relaxation strategy as historical generation matching (duration + resolution → resolution → duration).
     */
    public List<CostCatalogEntry> estimateByProgressiveMatch(String catalogKey, Map<String, String> inputs) {
        List<CostCatalogEntry> allEntries = repository.findByCatalogKey(catalogKey);
        if (allEntries.isEmpty()) {
            return List.of();
        }

        // Level 1: Exact match - all dimensions in entry must match request
        List<CostCatalogEntry> exact = allEntries.stream()
                .filter(entry -> entry.dimensions() != null && entry.dimensions().size() > 0 &&
                        allDimensionsMatch(entry.dimensions(), inputs))
                .toList();
        if (!exact.isEmpty()) {
            return List.of(exact.getFirst());
        }

        // Level 2: Duration + Resolution match
        List<CostCatalogEntry> durationResolution = allEntries.stream()
                .filter(entry -> hasDimensions(entry.dimensions(), List.of("duration", "longestSide")) &&
                        dimensionMatches(entry.dimensions(), inputs, "duration") &&
                        dimensionMatches(entry.dimensions(), inputs, "longestSide"))
                .toList();
        if (!durationResolution.isEmpty()) {
            return List.of(durationResolution.getFirst());
        }

        // Level 3: Resolution only
        List<CostCatalogEntry> resolutionOnly = allEntries.stream()
                .filter(entry -> hasDimensions(entry.dimensions(), List.of("longestSide")) &&
                        dimensionMatches(entry.dimensions(), inputs, "longestSide"))
                .toList();
        if (!resolutionOnly.isEmpty()) {
            return List.of(resolutionOnly.getFirst());
        }

        // Level 4: Duration only
        List<CostCatalogEntry> durationOnly = allEntries.stream()
                .filter(entry -> hasDimensions(entry.dimensions(), List.of("duration")) &&
                        dimensionMatches(entry.dimensions(), inputs, "duration"))
                .toList();
        if (!durationOnly.isEmpty()) {
            return List.of(durationOnly.getFirst());
        }

        // Level 5: Any priced entry on this workflow
        List<CostCatalogEntry> anyPriced = allEntries.stream()
                .filter(entry -> entry.amountUsd() != null)
                .toList();
        if (!anyPriced.isEmpty()) {
            return List.of(anyPriced.getFirst());
        }

        return List.of();
    }

    private static boolean allDimensionsMatch(Map<String, String> entryDimensions,
            Map<String, String> requestInputs) {
        for (String key : entryDimensions.keySet()) {
            if (!dimensionMatches(entryDimensions, requestInputs, key)) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasDimensions(Map<String, String> dimensions, List<String> requiredFields) {
        for (String field : requiredFields) {
            String value = dimensions == null ? null : dimensions.get(field);
            if (value == null || value.isBlank()) {
                return false;
            }
        }
        return true;
    }

    private static boolean dimensionMatches(Map<String, String> entryDimensions,
            Map<String, String> requestInputs, String dimension) {
        String entryValue = entryDimensions == null ? null : entryDimensions.get(dimension);
        String requestValue = requestInputs == null ? null : requestInputs.get(dimension);
        String entryNormalized = entryValue == null || entryValue.isBlank() ? null : entryValue;
        String requestNormalized = requestValue == null || requestValue.isBlank() ? null : requestValue;
        return Objects.equals(entryNormalized, requestNormalized);
    }
}
