package com.example.framepost.generation;

import java.util.ArrayList;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.auth.User;
import com.example.framepost.cost.CostCatalogService;
import com.example.framepost.cost.CostCatalogService.CatalogPrice;
import com.example.framepost.generation.ContentGenerationStore.Cursor;
import com.example.framepost.generation.ContentGenerationStore.Hydrated;
import com.example.framepost.image.ImageGenerationService;
import com.example.framepost.page.PageService;
import com.example.framepost.production.ProductionService;
import com.example.framepost.runninghub.RunningHubGenerationService;
import com.example.framepost.runninghub.RunningHubGenerationService.WorkflowView;
import com.example.framepost.runninghub.WorkflowDefinition.InputDefinition;
import com.example.framepost.storage.StorageService;

/**
 * One entry point for listing, reading, creating and deleting generations of every provider.
 * Provider-specific validation and execution stay in {@link ImageGenerationService} and
 * {@link RunningHubGenerationService}.
 */
@Service
public class GenerationService {

    static final int DEFAULT_LIMIT = 10;
    static final int MAX_LIMIT = 50;

    private final ContentGenerationStore store;
    private final PageService pageService;
    private final StorageService storage;
    private final ImageGenerationService imageService;
    private final RunningHubGenerationService runningHubService;
    private final LibraryFileResolver libraryFiles;
    private final GenerationDefinitionService definitionService;
    private final CostCatalogService costCatalog;
    private ProductionService productions;

    @org.springframework.beans.factory.annotation.Autowired
    public GenerationService(
            ContentGenerationStore store,
            PageService pageService,
            StorageService storage,
            ImageGenerationService imageService,
            RunningHubGenerationService runningHubService,
            LibraryFileResolver libraryFiles,
            GenerationDefinitionService definitionService,
            CostCatalogService costCatalog
    ) {
        this.libraryFiles = libraryFiles;
        this.store = store;
        this.pageService = pageService;
        this.storage = storage;
        this.imageService = imageService;
        this.runningHubService = runningHubService;
        this.definitionService = definitionService;
        this.costCatalog = costCatalog;
    }

    public GenerationService(
            ContentGenerationStore store,
            PageService pageService,
            StorageService storage,
            ImageGenerationService imageService,
            RunningHubGenerationService runningHubService,
            LibraryFileResolver libraryFiles
    ) {
        this(store, pageService, storage, imageService, runningHubService, libraryFiles, null, null);
    }

    public void setProductionService(ProductionService productions) {
        this.productions = productions;
    }

    public record GenerationProvider(
            String id,
            String label,
            String description,
            List<String> availableModels,
            List<InputDefinition> inputs,
            boolean configured
    ) {
    }

    public record GenerationType(
            String id,
            String label,
            String mediaType,
            List<GenerationProvider> providers
    ) {
    }

    public record Catalog(List<GenerationType> generationTypes) {
    }

    public record ImageRequest(
            String prompt, String model, String size, String quality, int count,
            List<MultipartFile> attachments, List<String> attachmentKeys,
            String parentGenerationId, String parentResultKey
    ) {
    }

    public record GenerationEstimate(
            String workflowKey,
            String instanceType,
            BigDecimal estimatedUsd,
            BigDecimal minimumUsd,
            BigDecimal maximumUsd,
            int sampleCount,
            String basis,
            String message
    ) {
    }

    public GenerationEstimate estimateRunningHub(
            User user, String pageId, String workflowKey, String instanceType, Map<String, String> inputs
    ) {
        if (pageId == null || pageId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "pageId is required for estimates");
        }
        pageService.get(user, pageId);
        if (workflowKey == null || workflowKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "workflowKey is required");
        }
        String tier = instanceType == null || instanceType.isBlank() ? "default" : instanceType;
        if (costCatalog != null) {
            Map<String, String> priced = new LinkedHashMap<>(inputs == null ? Map.of() : inputs);
            priced.put("instanceType", tier);
            Optional<BigDecimal> unit = costCatalog.unitPrice(workflowKey, priced);
            if (unit.isPresent()) {
                return new GenerationEstimate(workflowKey, tier, unit.get(), unit.get(), unit.get(), 0, "CATALOG",
                        "Cost catalogue price for this exact configuration.");
            }
        }
        List<ContentGeneration> candidates = store.queryGenerationsForEstimate(user.id(), pageId, workflowKey).stream()
                .filter(generation -> generation.providerMetadata() != null)
                .filter(generation -> tier.equals(defaultTier(generation.providerMetadata().instanceType())))
                .filter(generation -> amount(generation) != null)
                .toList();
        List<BigDecimal> exact = candidates.stream()
                .filter(generation -> comparableInputs(generation.inputs()).equals(comparableInputs(inputs)))
                .map(GenerationService::amount)
                .filter(Objects::nonNull)
                .toList();
        if (!exact.isEmpty()) {
            return estimate(workflowKey, tier, exact, "EXACT_HISTORICAL_AVERAGE",
                    "Based on exact comparable generations.");
        }
        // Relax the match one step at a time; aspect ratio affects cost least, so it is dropped first.
        for (RelaxedMatch match : RELAXED_MATCHES) {
            List<BigDecimal> matched = candidates.stream()
                    .filter(generation -> match.matches(generation.inputs(), inputs))
                    .map(GenerationService::amount)
                    .filter(Objects::nonNull)
                    .toList();
            if (!matched.isEmpty()) {
                return estimate(workflowKey, tier, matched, match.basis(), match.message());
            }
        }
        List<BigDecimal> tierAverage = candidates.stream()
                .map(GenerationService::amount)
                .filter(Objects::nonNull)
                .toList();
        if (!tierAverage.isEmpty()) {
            return estimate(workflowKey, tier, tierAverage, "WORKFLOW_TIER_HISTORICAL_AVERAGE",
                    "No exact match; based on this workflow and compute tier.");
        }
        return new GenerationEstimate(workflowKey, tier, null, null, null, 0, "UNAVAILABLE",
                "No completed comparable generations have a recorded USD cost.");
    }

    /** Estimate from the admin cost catalogue for workflows such as GPT image, which have no run history. */
    public GenerationEstimate estimateCatalog(String catalogKey, Map<String, String> params) {
        CatalogPrice price = costCatalog.estimate(catalogKey, params);
        if (price.unitUsd() == null) {
            return new GenerationEstimate(catalogKey, null, null, null, null, 0, "CATALOG_UNPRICED",
                    "No price is set in the cost catalogue for this configuration.");
        }
        String message = price.count() > 1
                ? "Cost catalogue price for " + price.count() + " images."
                : "Cost catalogue price for this exact configuration.";
        return new GenerationEstimate(catalogKey, null, price.totalUsd(), price.totalUsd(), price.totalUsd(),
                0, "CATALOG", message);
    }

    private static GenerationEstimate estimate(
            String workflowKey, String tier, List<BigDecimal> values, String basis, String message
    ) {
        BigDecimal average = median(values);
        return new GenerationEstimate(workflowKey, tier, average, values.stream().min(BigDecimal::compareTo).orElseThrow(),
                values.stream().max(BigDecimal::compareTo).orElseThrow(), values.size(), basis, message);
    }

    /** The median resists outliers and stale prices better than the mean. */
    private static BigDecimal median(List<BigDecimal> values) {
        List<BigDecimal> sorted = values.stream().sorted().toList();
        int middle = sorted.size() / 2;
        if (sorted.size() % 2 == 1) {
            return sorted.get(middle).setScale(6, RoundingMode.HALF_UP);
        }
        return sorted.get(middle - 1).add(sorted.get(middle))
                .divide(BigDecimal.valueOf(2), 6, RoundingMode.HALF_UP);
    }

    private record RelaxedMatch(List<String> fields, String basis, String message) {
        boolean matches(Map<String, String> generationInputs, Map<String, String> requested) {
            return fields.stream().allMatch(field -> Objects.equals(
                    value(generationInputs, field), value(requested, field)));
        }

        private static String value(Map<String, String> inputs, String field) {
            String value = inputs == null ? null : inputs.get(field);
            return value == null || value.isBlank() ? null : value;
        }
    }

    private static final List<RelaxedMatch> RELAXED_MATCHES = List.of(
            new RelaxedMatch(List.of("duration", "longestSide"), "SAME_DURATION_RESOLUTION_HISTORICAL_MEDIAN",
                    "No exact match; based on the same duration and resolution."),
            new RelaxedMatch(List.of("longestSide"), "SAME_RESOLUTION_HISTORICAL_MEDIAN",
                    "No exact match; based on the same resolution."),
            new RelaxedMatch(List.of("duration"), "SAME_DURATION_HISTORICAL_MEDIAN",
                    "No exact match; based on the same duration."));

    private static BigDecimal amount(ContentGeneration generation) {
        if (generation.providerMetadata() == null || generation.providerMetadata().usage() == null) {
            return null;
        }
        String raw = generation.providerMetadata().usage().consumeMoney();
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(raw);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static String defaultTier(String tier) {
        return tier == null || tier.isBlank() ? "default" : tier;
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

    public Catalog catalog() {
        List<WorkflowView> workflows = runningHubService.workflows();
        List<GenerationProvider> imageProviders = new ArrayList<>();
        Map<String, List<GenerationProvider>> workflowProviders = new LinkedHashMap<>();
        Map<String, String> workflowMediaTypes = new LinkedHashMap<>();
        if (definitionService == null) {
            imageProviders.add(new GenerationProvider(
                    "gpt-image", "GPT Image", "Generate images using OpenAI GPT models",
                    imageService.availableModels(),
                    List.of(
                            new InputDefinition("prompt", "textarea", "Prompt", true, null, null, 32000, null, null, null, null),
                            new InputDefinition("model", "select", "Model", true, null, null, null,
                                    imageService.availableModels(), null, null, null),
                            new InputDefinition("size", "select", "Size", true, null, null, null,
                                    List.of("auto", "1024x1024", "1024x1536", "1536x1024"), "auto", null, null),
                            new InputDefinition("quality", "select", "Quality", true, null, null, null,
                                    List.of("auto", "low", "medium", "high", "xhigh", "max"), "auto", null, null),
                            new InputDefinition("count", "select", "Count", true, null, null, null,
                                    List.of("1", "2", "3", "4"), "1", null, null)),
                    true));
        } else {
            definitionService.enabled().stream()
                    .filter(definition -> "OPENAI".equals(definition.provider()))
                    .map(this::providerFromDefinition)
                    .forEach(imageProviders::add);
        }

        // Keep every workflow's controls in the catalog and group by its declared tool type.
        for (WorkflowView workflow : workflows) {
            GenerationProvider provider = new GenerationProvider(
                    workflow.key(),
                    workflow.label(),
                    workflow.description(),
                    List.of(),
                    workflow.inputs(),
                    workflow.configured()
            );
            String typeId = workflow.tool().toLowerCase(Locale.ROOT);
            if ("image".equals(typeId)) {
                imageProviders.add(provider);
            } else {
                workflowProviders.computeIfAbsent(typeId, ignored -> new ArrayList<>()).add(provider);
                workflowMediaTypes.putIfAbsent(typeId, workflow.outputType().toUpperCase(Locale.ROOT));
            }
        }

        // Build generation types
        List<GenerationType> types = new ArrayList<>();
        types.add(new GenerationType("image", "Image", "IMAGE", imageProviders));
        List<GenerationProvider> videoProviders = workflowProviders.remove("video");
        if (videoProviders != null) {
            types.add(new GenerationType("video", "Video", "VIDEO", videoProviders));
        }
        workflowProviders.forEach((typeId, providers) -> types.add(new GenerationType(
                typeId, generationTypeLabel(typeId), workflowMediaTypes.get(typeId), providers)));

        return new Catalog(types);
    }

    private GenerationProvider providerFromDefinition(GenerationDefinitionDocument definition) {
        return new GenerationProvider(
                definition.key(),
                definition.label(),
                definition.description(),
                values(definition.execution().get("models")),
                definition.inputs(),
                definition.enabled());
    }

    private static List<String> values(Object source) {
        if (!(source instanceof List<?> list)) {
            return List.of();
        }
        return list.stream().map(String::valueOf).toList();
    }

    private static String generationTypeLabel(String typeId) {
        return typeId.isEmpty() ? typeId : typeId.substring(0, 1).toUpperCase(Locale.ROOT) + typeId.substring(1);
    }

    /**
     * Newest-first page of generations. A null {@code pageId} lists every scope the user owns, unless
     * {@code globalOnly} limits it to generations outside any page.
     */
    public PagedResponse<GenerationResponse> list(
            User user, String pageId, boolean globalOnly, String provider, String workflowKey, String before,
            Integer limit
    ) {
        validateScope(user, pageId);
        int size = pageSize(limit);
        List<ContentGeneration> rows = store.queryGenerations(
                user.id(), pageId, globalOnly, parseProvider(provider), workflowKey, parseCursor(before), size + 1);
        boolean more = rows.size() > size;
        List<ContentGeneration> pageRows = more ? rows.subList(0, size) : rows;
        List<GenerationResponse> items = store.hydrate(pageRows).stream().map(this::toResponse).toList();
        String next = more ? new Cursor(pageRows.getLast().createdAt(), pageRows.getLast().id()).encode() : null;
        return new PagedResponse<>(items, next);
    }

    public GenerationResponse get(User user, String pageId, String id) {
        return toResponse(load(user, pageId, id));
    }

    public List<GenerationResponse> getMany(User user, String pageId, List<String> ids) {
        validateScope(user, pageId);
        Map<String, GenerationResponse> byId = ids.stream()
                .distinct()
                .map(id -> {
                    try {
                        return load(user, pageId, id);
                    } catch (ResponseStatusException e) {
                        return null;
                    }
                })
                .filter(hydrated -> hydrated != null)
                .collect(Collectors.toMap(hydrated -> hydrated.generation().id(), this::toResponse));
        return ids.stream().distinct().filter(byId::containsKey).map(byId::get).toList();
    }

    public PagedResponse<GenerationResponse> children(
            User user, String pageId, String id, String before, Integer limit
    ) {
        ContentGeneration parent = load(user, pageId, id).generation();
        int size = pageSize(limit);
        List<ContentGeneration> rows = store.queryChildren(
                user.id(), parent.pageId(), id, parseCursor(before), size + 1);
        boolean more = rows.size() > size;
        List<ContentGeneration> pageRows = more ? rows.subList(0, size) : rows;
        List<GenerationResponse> items = store.hydrate(pageRows).stream().map(this::toResponse).toList();
        String next = more ? new Cursor(pageRows.getLast().createdAt(), pageRows.getLast().id()).encode() : null;
        return new PagedResponse<>(items, next);
    }

    public void delete(User user, String pageId, String id) {
        Hydrated hydrated = load(user, pageId, id);
        store.delete(id);
        // Library files can be shared with other generations, so an object goes only with its last user.
        hydrated.inputs().stream().map(ContentInput::key).filter(key -> !store.isKeyUsedElsewhere(key, id))
                .forEach(this::deleteQuietly);
        hydrated.outputs().stream().map(ContentOutput::key).filter(key -> !store.isKeyUsedElsewhere(key, id))
                .forEach(this::deleteQuietly);
        // Remove from all productions (if service is initialized)
        if (productions != null) {
            productions.removeGenerationFromAll(id);
        }
    }

    public GenerationResponse createImage(User user, String pageId, ImageRequest request) {
        List<LibraryFile> library = libraryFiles.resolve(user, pageId, request.attachmentKeys());
        String id = imageService.generate(user, pageId, request.prompt(), request.model(), request.size(),
                request.quality(), request.count(), request.attachments(), library, request.parentGenerationId(),
                request.parentResultKey()).id();
        return get(user, pageId, id);
    }

    public GenerationResponse startWorkflow(
            User user, String pageId, String workflowKey, Map<String, String> textValues,
            Map<String, MultipartFile> files, Map<String, String> libraryKeys, String instanceType
    ) {
        if (pageId == null) {
            throw badRequest("Workflows run inside a page");
        }
        Map<String, LibraryFile> library = new LinkedHashMap<>();
        libraryKeys.forEach((input, key) -> library.put(input, libraryFiles.resolve(user, pageId, key)));
        String id = runningHubService.start(user, pageId, workflowKey, textValues, files, library, instanceType).id();
        return get(user, pageId, id);
    }

    /** Newest-first page of stored input or output files. */
    public PagedResponse<MediaItemResponse> listMedia(
            User user, String pageId, boolean globalOnly, boolean inputs, String before, Integer limit
    ) {
        validateScope(user, pageId);
        int size = pageSize(limit);
        Cursor cursor = parseCursor(before);
        if (inputs) {
            List<ContentInput> rows = store.queryInputs(user.id(), pageId, globalOnly, cursor, size + 1);
            List<ContentInput> pageRows = rows.size() > size ? rows.subList(0, size) : rows;
            return new PagedResponse<>(pageRows.stream().map(this::toItem).toList(),
                    rows.size() > size ? new Cursor(pageRows.getLast().createdAt(), pageRows.getLast().id()).encode() : null);
        }
        List<ContentOutput> rows = store.queryOutputs(user.id(), pageId, globalOnly, cursor, size + 1);
        List<ContentOutput> pageRows = rows.size() > size ? rows.subList(0, size) : rows;
        Map<String, Hydrated> generations = hydratedGenerationsForMedia(
                user, pageId, globalOnly, pageRows.stream().map(ContentOutput::generationId).toList());
        return new PagedResponse<>(pageRows.stream()
                .map(row -> toItem(row, generations.get(row.generationId()))).toList(),
                rows.size() > size ? new Cursor(pageRows.getLast().createdAt(), pageRows.getLast().id()).encode() : null);
    }

    private Map<String, Hydrated> hydratedGenerationsForMedia(
            User user, String pageId, boolean globalOnly, List<String> generationIds
    ) {
        return store.hydrate(store.findGenerationsByIds(user.id(), pageId, globalOnly, generationIds)).stream()
                .collect(Collectors.toMap(item -> item.generation().id(), Function.identity()));
    }

    private Hydrated load(User user, String pageId, String id) {
        validateScope(user, pageId);
        return store.find(id)
                .filter(hydrated -> hydrated.generation().userId().equals(user.id()))
                .filter(hydrated -> pageId == null || pageId.equals(hydrated.generation().pageId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Generation not found"));
    }

    private GenerationResponse toResponse(Hydrated hydrated) {
        ContentGeneration generation = hydrated.generation();
        return new GenerationResponse(
                generation.id(), generation.pageId(), generation.provider(), generation.generationType(),
                generation.workflowKey(),
                generation.providerMetadata() == null ? null : generation.providerMetadata().instanceType(),
                generation.providerMetadata() == null ? null : generation.providerMetadata().usage(),
                generation.inputs(), generation.status(), generation.error(),
                generation.createdAt(), generation.parentGenerationId(), generation.parentResultKey(),
                hydrated.inputs().stream().map(this::toItem).toList(),
                hydrated.outputs().stream()
                        .map(file -> toItem(file, generation, hydrated.inputs().size())).toList());
    }

    private MediaItemResponse toItem(ContentInput file) {
        return new MediaItemResponse(file.id(), file.generationId(), file.pageId(), file.slot(), null,
                file.position(), file.key(), storage.publicUrl(file.key()), file.name(), file.contentType(),
                file.mediaType(), file.sizeBytes(), file.width(), file.height(), file.durationSeconds(),
                file.createdAt(), null, 0);
    }

    private MediaItemResponse toItem(ContentOutput file, Hydrated hydrated) {
        return toItem(
                file,
                hydrated == null ? null : hydrated.generation(),
                hydrated == null ? 0 : hydrated.inputs().size());
    }

    private MediaItemResponse toItem(ContentOutput file, ContentGeneration generation, int sourceCount) {
        return new MediaItemResponse(file.id(), file.generationId(), file.pageId(), null, file.type(),
                file.position(), file.key(), storage.publicUrl(file.key()), file.name(), file.contentType(),
                file.mediaType(), file.sizeBytes(), file.width(), file.height(), file.durationSeconds(),
                file.createdAt(),
                generation == null ? null : generation.parentGenerationId(),
                sourceCount);
    }

    private void validateScope(User user, String pageId) {
        if (pageId != null) {
            pageService.get(user, pageId);
        }
    }

    private void deleteQuietly(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException ignored) {
            // The record is already gone; a leftover object is harmless.
        }
    }

    private static int pageSize(Integer limit) {
        if (limit == null) {
            return DEFAULT_LIMIT;
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw badRequest("Limit must be between 1 and " + MAX_LIMIT);
        }
        return limit;
    }

    private static Cursor parseCursor(String before) {
        try {
            return Cursor.parse(before);
        } catch (IllegalArgumentException exception) {
            throw badRequest("Invalid cursor");
        }
    }

    private static ContentGeneration.Provider parseProvider(String provider) {
        if (provider == null || provider.isBlank()) {
            return null;
        }
        try {
            return ContentGeneration.Provider.valueOf(provider.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw badRequest("Unknown provider: " + provider);
        }
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
