package com.example.framepost.cost;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.generation.ContentGeneration;
import com.example.framepost.cost.CostCatalogEntry.PriceAccuracy;
import com.example.framepost.cost.CostCatalogService.EntryUpdate;
import com.example.framepost.cost.CostCatalogService.EntryView;
import com.example.framepost.cost.CostCatalogService.SaveRequest;

/** Builds observed per-combination prices from completed generations for the admin cost catalogue. */
@Service
public class PriceSyncService {

    private static final int PRICE_SCALE = 3;

    private final MongoTemplate mongo;
    private final CostCatalogService costCatalog;

    public PriceSyncService(MongoTemplate mongo, CostCatalogService costCatalog) {
        this.mongo = mongo;
        this.costCatalog = costCatalog;
    }

    public record Preview(
            int scanned,
            int used,
            int skippedNoCost,
            int skippedMissingDimension,
            int skippedUnsupportedValue,
            List<Row> rows
    ) {
    }

    public record Row(
            Map<String, String> dimensions,
            String dimensionsKey,
            String currentUsd,
            PriceAccuracy currentAccuracy,
            String observedUsd,
            long generations,
            long images,
            String min,
            String max,
            Action action
    ) {
    }

    public enum Action {
        NEW, UPDATE, UNCHANGED, PROTECTED
    }

    public record ApplyResult(int applied, int ignoredUnknown, int ignoredUnobserved, List<EntryView> entries) {
    }

    public record ApplyRequest(List<String> dimensionsKeys, Integer days, boolean overwriteAccurate) {
    }

    public Preview preview(String catalogKey, Integer days) {
        CostCatalogDefinition definition = definition(catalogKey);
        validateDays(days);
        List<ContentGeneration> generations = mongo.find(generationQuery(definition, days), ContentGeneration.class);
        Map<String, EntryView> existing = existingEntries(catalogKey);
        Map<String, Observation> grouped = new TreeMap<>();
        int used = 0;
        int skippedNoCost = 0;
        int skippedMissingDimension = 0;
        int skippedUnsupportedValue = 0;

        for (ContentGeneration generation : generations) {
            BigDecimal cost = observedCost(definition, generation);
            if (cost == null || cost.signum() < 0) {
                skippedNoCost++;
                continue;
            }
            Map<String, String> params = dimensions(definition, generation);
            if (definition.dimensions().stream().anyMatch(dimension -> {
                String value = params.get(dimension.name());
                return value == null || value.isBlank();
            })) {
                skippedMissingDimension++;
                continue;
            }
            Map<String, String> resolved;
            try {
                resolved = CostCatalogService.resolve(definition, params);
            } catch (IllegalArgumentException unsupported) {
                skippedUnsupportedValue++;
                continue;
            }
            long images = imageCount(definition, generation);
            boolean perImage = definition.provider().equals("OPENAI");
            if (perImage && images < 1) {
                skippedMissingDimension++;
                continue;
            }
            String key = CostCatalogService.dimensionsKey(resolved);
            Observation observation = grouped.computeIfAbsent(key, ignored -> new Observation(resolved));
            observation.add(cost, images, perImage);
            used++;
        }

        List<Row> rows = grouped.entrySet().stream()
                .map(item -> toRow(item.getKey(), item.getValue(), existing.get(item.getKey())))
                .toList();
        return new Preview(generations.size(), used, skippedNoCost, skippedMissingDimension,
                skippedUnsupportedValue, rows);
    }

    public ApplyResult apply(
            String catalogKey, ApplyRequest request, String adminUsername
    ) {
        if (request == null) {
            throw badRequest("request body is required");
        }
        validateDays(request.days());
        CostCatalogDefinition definition = definition(catalogKey);
        Set<String> selected = new LinkedHashSet<>(
                request.dimensionsKeys() == null ? List.of() : request.dimensionsKeys());
        Preview preview = preview(catalogKey, request.days());
        Map<String, Row> observedRows = new LinkedHashMap<>();
        preview.rows().forEach(row -> observedRows.put(row.dimensionsKey(), row));
        Set<String> validKeys = allDimensionKeys(definition);
        List<EntryUpdate> updates = new ArrayList<>();
        int ignoredUnknown = 0;
        int ignoredUnobserved = 0;

        for (String key : selected) {
            if (!validKeys.contains(key)) {
                ignoredUnknown++;
                continue;
            }
            Row row = observedRows.get(key);
            if (row == null) {
                ignoredUnobserved++;
                continue;
            }
            if (row.action() == Action.UNCHANGED
                    || (row.currentAccuracy() == PriceAccuracy.ACCURATE && !request.overwriteAccurate())) {
                continue;
            }
            updates.add(new EntryUpdate(row.dimensions(), row.observedUsd(), PriceAccuracy.ESTIMATE));
        }

        List<EntryView> entries = costCatalog.save(catalogKey, new SaveRequest(updates), adminUsername);
        return new ApplyResult(updates.size(), ignoredUnknown, ignoredUnobserved, entries);
    }

    private CostCatalogDefinition definition(String catalogKey) {
        CostCatalogDefinition definition = CostCatalogRegistry.find(catalogKey)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cost catalogue not found"));
        if (!definition.provider().equals("RUNNINGHUB") && !definition.key().equals("gpt-image")) {
            throw badRequest("Observed price sync is not supported for this catalogue");
        }
        return definition;
    }

    private Query generationQuery(CostCatalogDefinition definition, Integer days) {
        List<Criteria> criteria = new ArrayList<>(List.of(
                Criteria.where("provider").is(definition.provider()),
                Criteria.where("status").is(ContentGeneration.Status.COMPLETED)));
        if (definition.provider().equals("RUNNINGHUB")) {
            criteria.add(Criteria.where("workflowKey").is(definition.key()));
        } else {
            criteria.add(Criteria.where("generationType").is(ContentGeneration.MediaType.IMAGE));
            criteria.add(Criteria.where("workflowKey").is(null));
        }
        if (days != null) {
            criteria.add(Criteria.where("createdAt").gte(Instant.now().minusSeconds(days.longValue() * 86_400L)));
        }
        return new Query(new Criteria().andOperator(criteria.toArray(Criteria[]::new)));
    }

    private Map<String, EntryView> existingEntries(String catalogKey) {
        Map<String, EntryView> entries = new LinkedHashMap<>();
        for (EntryView entry : costCatalog.entries(catalogKey)) {
            entries.put(entry.dimensionsKey(), entry);
        }
        return entries;
    }

    private static BigDecimal observedCost(CostCatalogDefinition definition, ContentGeneration generation) {
        if (definition.provider().equals("RUNNINGHUB")) {
            if (generation.providerMetadata() == null || generation.providerMetadata().usage() == null) {
                return null;
            }
            return decimalOrNull(generation.providerMetadata().usage().consumeMoney());
        }
        if (generation.providerMetadata() == null || generation.providerMetadata().openAiImageUsage() == null) {
            return null;
        }
        return generation.providerMetadata().openAiImageUsage().costUsd();
    }

    private static BigDecimal decimalOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    private static Map<String, String> dimensions(
            CostCatalogDefinition definition, ContentGeneration generation
    ) {
        Map<String, String> params = new LinkedHashMap<>();
        for (CostCatalogDefinition.Dimension dimension : definition.dimensions()) {
            String name = dimension.name();
            String value;
            if (name.equals("instanceType")) {
                value = generation.providerMetadata() == null ? null : generation.providerMetadata().instanceType();
                if (value == null || value.isBlank()) {
                    value = "default";
                }
            } else if (name.equals("hasAttachment")) {
                value = Boolean.toString(!generation.inputIds().isEmpty());
            } else {
                value = generation.inputs().get(name);
            }
            params.put(name, value);
        }
        return params;
    }

    private static long imageCount(CostCatalogDefinition definition, ContentGeneration generation) {
        if (!definition.provider().equals("OPENAI")) {
            return generation.outputIds().size();
        }
        if (!generation.outputIds().isEmpty()) {
            return generation.outputIds().size();
        }
        String count = generation.inputs().get("count");
        if (count == null || count.isBlank()) {
            return 0;
        }
        try {
            return Long.parseLong(count.trim());
        } catch (NumberFormatException invalid) {
            return 0;
        }
    }

    private static Row toRow(String key, Observation observation, EntryView current) {
        BigDecimal observed = observation.totalCost.divide(
                BigDecimal.valueOf(observation.priceUnits), PRICE_SCALE, RoundingMode.HALF_UP);
        Action action;
        BigDecimal currentUsd = current == null ? null : new BigDecimal(current.amountUsd());
        if (current != null && current.priceAccuracy() == PriceAccuracy.ACCURATE) {
            action = Action.PROTECTED;
        } else if (current == null) {
            action = Action.NEW;
        } else if (currentUsd.compareTo(observed) == 0) {
            action = Action.UNCHANGED;
        } else {
            action = Action.UPDATE;
        }
        return new Row(observation.dimensions, key, current == null ? null : current.amountUsd(),
                current == null ? null : current.priceAccuracy(), observed.toPlainString(), observation.generations,
                observation.images, observation.min.setScale(PRICE_SCALE, RoundingMode.HALF_UP).toPlainString(),
                observation.max.setScale(PRICE_SCALE, RoundingMode.HALF_UP).toPlainString(), action);
    }

    private static Set<String> allDimensionKeys(CostCatalogDefinition definition) {
        List<Map<String, String>> combinations = new ArrayList<>(List.of(new LinkedHashMap<>()));
        for (CostCatalogDefinition.Dimension dimension : definition.dimensions()) {
            List<Map<String, String>> next = new ArrayList<>();
            for (Map<String, String> combination : combinations) {
                for (String value : dimension.values()) {
                    Map<String, String> expanded = new LinkedHashMap<>(combination);
                    expanded.put(dimension.name(), value);
                    next.add(expanded);
                }
            }
            combinations = next;
        }
        Set<String> keys = new LinkedHashSet<>();
        for (Map<String, String> combination : combinations) {
            keys.add(CostCatalogService.dimensionsKey(combination));
        }
        return keys;
    }

    private static void validateDays(Integer days) {
        if (days != null && days <= 0) {
            throw badRequest("days must be positive");
        }
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static final class Observation {
        private final Map<String, String> dimensions;
        private BigDecimal totalCost = BigDecimal.ZERO;
        private long generations;
        private long images;
        private long priceUnits;
        private BigDecimal min;
        private BigDecimal max;

        private Observation(Map<String, String> dimensions) {
            this.dimensions = dimensions;
        }

        private void add(BigDecimal cost, long imageCount, boolean divideByImages) {
            BigDecimal unit = divideByImages
                    ? cost.divide(BigDecimal.valueOf(imageCount), 12, RoundingMode.HALF_UP)
                    : cost;
            totalCost = totalCost.add(cost);
            generations++;
            images += imageCount;
            priceUnits += divideByImages ? imageCount : 1;
            min = min == null || unit.compareTo(min) < 0 ? unit : min;
            max = max == null || unit.compareTo(max) > 0 ? unit : max;
        }
    }
}
