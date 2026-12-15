package com.example.framepost.production;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

import jakarta.annotation.PostConstruct;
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
            Instant updatedAt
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
        validateScope(user, pageId);
        Instant now = Instant.now();
        Production saved = productions.save(new Production(
                null,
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
                Instant.now()));
        return toResponses(user, pageId, List.of(updated)).get(0);
    }

    public void delete(User user, String pageId, String id) {
        Production production = load(user, pageId, id);
        productions.delete(production);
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
        
        if (production.generationIds().contains(generationId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Generation is already in this production");
        }
        
        List<String> updated = new java.util.ArrayList<>(production.generationIds());
        updated.add(generationId);
        
        productions.save(new Production(
                production.id(),
                production.userId(),
                production.pageId(),
                production.name(),
                production.description(),
                updated,
                production.createdAt(),
                Instant.now()));
        
        return new ProductionItemResponse(generationId, generation);
    }

    public void removeItem(User user, String pageId, String id, String generationId) {
        Production production = load(user, pageId, id);
        generationId = requiredText(generationId, "Generation", MAX_ID_LENGTH);
        
        List<String> updated = new java.util.ArrayList<>(production.generationIds());
        if (!updated.remove(generationId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Generation not in this production");
        }
        
        productions.save(new Production(
                production.id(),
                production.userId(),
                production.pageId(),
                production.name(),
                production.description(),
                updated,
                production.createdAt(),
                Instant.now()));
    }

    /** Removes generationId from all productions. Called when a generation is deleted. */
    public void removeGenerationFromAll(String generationId) {
        List<Production> affected = productions.findByGenerationIdsContains(generationId);
        affected.forEach(production -> {
            List<String> updated = new java.util.ArrayList<>(production.generationIds());
            updated.remove(generationId);
            productions.save(new Production(
                    production.id(),
                    production.userId(),
                    production.pageId(),
                    production.name(),
                    production.description(),
                    updated,
                    production.createdAt(),
                    Instant.now()));
        });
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
                production.updatedAt());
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
