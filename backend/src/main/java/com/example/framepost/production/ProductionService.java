package com.example.framepost.production;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.auth.User;
import com.example.framepost.generation.GenerationResponse;
import com.example.framepost.generation.GenerationService;
import com.example.framepost.generation.MediaItemResponse;
import com.example.framepost.page.PageService;

/** Groupings of generations for phase-1. */
@Service
public class ProductionService {

    private static final int MAX_NAME_LENGTH = 120;
    private static final int MAX_DESCRIPTION_LENGTH = 2000;
    private static final int MAX_ID_LENGTH = 128;

    private final ProductionRepository productions;
    private final GenerationService generations;
    private final PageService pageService;
    private ApplicationEventPublisher events;

    public ProductionService(
            ProductionRepository productions,
            GenerationService generations,
            PageService pageService
    ) {
        this.productions = productions;
        this.generations = generations;
        this.pageService = pageService;
    }

    @PostConstruct
    void init() {
        generations.setProductionService(this);
    }

    public record ProductionRequest(String name, String description) {
    }

    public record ProductionResponse(
            String id,
            String pageId,
            String name,
            String description,
            int itemCount,
            String coverGenerationId,
            String coverUrl,
            String coverMediaType,
            Instant createdAt,
            Instant updatedAt,
            String brief,
            String goal,
            Production.Status status,
            java.util.Map<String, String> styleOverride,
            long version
    ) {
    }

    public record ProductionItemResponse(
            String generationId,
            GenerationResponse generation
    ) {
    }

    /** Newest-updated first. A null {@code pageId} lists only global productions. */
    public List<ProductionResponse> list(User user, String pageId) {
        validateScope(user, pageId);
        List<Production> rows = pageId == null
                ? productions.findByUserIdAndPageIdIsNullOrderByUpdatedAtDesc(user.id())
                : productions.findByUserIdAndPageIdOrderByUpdatedAtDesc(user.id(), pageId);
        return toResponses(user, pageId, rows);
    }

    public ProductionResponse create(User user, String pageId, ProductionRequest request) {
        return create(user, pageId, request, null);
    }

    /** With a caller-supplied id, repeating the call returns the production already created. */
    public ProductionResponse create(User user, String pageId, ProductionRequest request, String id) {
        validateScope(user, pageId);
        if (id != null) {
            var existing = productions.findByIdAndUserId(id, user.id());
            if (existing.isPresent()) {
                return toResponse(existing.get(), null);
            }
        }
        Instant now = Instant.now();
        Production saved = productions.save(new Production(
                id,
                user.id(),
                pageId,
                requiredText(request.name(), "Name", MAX_NAME_LENGTH),
                optionalText(request.description(), "Description", MAX_DESCRIPTION_LENGTH),
                List.of(),
                now,
                now));
        return toResponse(saved, null);
    }

    public ProductionResponse get(User user, String pageId, String id) {
        return toResponses(user, pageId, List.of(load(user, pageId, id))).get(0);
    }

    public ProductionResponse update(User user, String pageId, String id, ProductionRequest request) {
        Production existing = load(user, pageId, id);
        Production updated = productions.save(new Production(
                existing.id(),
                existing.userId(),
                existing.pageId(),
                requiredText(request.name(), "Name", MAX_NAME_LENGTH),
                optionalText(request.description(), "Description", MAX_DESCRIPTION_LENGTH),
                existing.generationIds(),
                existing.createdAt(),
                Instant.now(),
                existing.creative(),
                existing.brief(),
                existing.goal(),
                existing.status(),
                existing.styleOverride(),
                existing.version(),
                existing.assetRequirements()));
        return toResponses(user, pageId, List.of(updated)).get(0);
    }

    public void delete(User user, String pageId, String id) {
        delete(user, pageId, id, false);
    }

    /** Assets made for the production move to its page unless {@code deleteAssets} is set. */
    public void delete(User user, String pageId, String id, boolean deleteAssets) {
        Production production = load(user, pageId, id);
        productions.delete(production);
        if (events != null && pageId != null) {
            events.publishEvent(new ProductionDeletedEvent(user.id(), pageId, id, deleteAssets));
        }
    }

    @Autowired
    public void setEvents(ApplicationEventPublisher events) {
        this.events = events;
    }

    /** Members of a production in order. Members whose generation is gone are omitted. */
    public List<ProductionItemResponse> listItems(User user, String pageId, String id) {
        Production production = load(user, pageId, id);
        return toItemResponses(user, pageId, production.generationIds());
    }

    /** Adds a generation to the end of the production. */
    public ProductionItemResponse addItem(User user, String pageId, String id, String generationId) {
        Production production = load(user, pageId, id);
        generationId = requiredText(generationId, "Generation", MAX_ID_LENGTH);
        
        GenerationResponse generation = generations.getMany(user, pageId, List.of(generationId)).stream()
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Generation not found"));
        
        if (production.generationIds().contains(generationId)
                || productions.appendGeneration(production.id(), generationId, Instant.now()) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Generation is already in this production");
        }

        return new ProductionItemResponse(generationId, generation);
    }

    public void removeItem(User user, String pageId, String id, String generationId) {
        Production production = load(user, pageId, id);
        generationId = requiredText(generationId, "Generation", MAX_ID_LENGTH);

        if (productions.dropGeneration(production.id(), generationId, Instant.now()) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Generation not in this production");
        }
    }

    /** Removes generationId from all productions. Called when a generation is deleted. */
    public void removeGenerationFromAll(String generationId) {
        productions.findByGenerationIdsContains(generationId)
                .forEach(production -> productions.dropGeneration(production.id(), generationId, Instant.now()));
    }

    public Production load(User user, String pageId, String id) {
        validateScope(user, pageId);
        return productions.findByIdAndUserId(id, user.id())
                .filter(production -> Objects.equals(production.pageId(), pageId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Production not found"));
    }

    private void validateScope(User user, String pageId) {
        if (pageId != null) {
            pageService.get(user, pageId);
        }
    }

    private List<ProductionItemResponse> toItemResponses(User user, String pageId, List<String> generationIds) {
        if (generationIds.isEmpty()) {
            return List.of();
        }
        var byId = generations.getMany(user, pageId, generationIds).stream()
                .collect(java.util.stream.Collectors.toMap(GenerationResponse::id, java.util.function.Function.identity()));
        return generationIds.stream()
                .filter(byId::containsKey)
                .map(id -> new ProductionItemResponse(id, byId.get(id)))
                .toList();
    }

    /** Resolves every production's cover (its first generation's first output) in one lookup. */
    private List<ProductionResponse> toResponses(User user, String pageId, List<Production> rows) {
        List<String> coverIds = rows.stream()
                .filter(production -> !production.generationIds().isEmpty())
                .map(production -> production.generationIds().get(0))
                .distinct()
                .toList();
        var covers = new java.util.HashMap<String, MediaItemResponse>();
        if (!coverIds.isEmpty()) {
            for (GenerationResponse generation : generations.getMany(user, pageId, coverIds)) {
                if (generation.outputs() != null && !generation.outputs().isEmpty()) {
                    covers.put(generation.id(), generation.outputs().get(0));
                }
            }
        }
        return rows.stream()
                .map(production -> toResponse(production, covers.get(coverIdOf(production))))
                .toList();
    }

    private static String coverIdOf(Production production) {
        return production.generationIds().isEmpty() ? null : production.generationIds().get(0);
    }

    private ProductionResponse toResponse(Production production, MediaItemResponse cover) {
        return new ProductionResponse(
                production.id(),
                production.pageId(),
                production.name(),
                production.description(),
                production.generationIds().size(),
                coverIdOf(production),
                cover == null ? null : cover.url(),
                cover == null ? null : cover.mediaType(),
                production.createdAt(),
                production.updatedAt(),
                production.brief(),
                production.goal(),
                production.status(),
                production.styleOverride(),
                production.version());
    }

    static String requiredText(String value, String field, int maxLength) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " is required");
        }
        if (trimmed.length() > maxLength) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    field + " must be at most " + maxLength + " characters");
        }
        return trimmed;
    }

    static String optionalText(String value, String field, int maxLength) {
        return value == null || value.isBlank() ? null : requiredText(value, field, maxLength);
    }
}
