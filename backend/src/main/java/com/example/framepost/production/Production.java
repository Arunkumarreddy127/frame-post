package com.example.framepost.production;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.PersistenceCreator;
import org.springframework.data.mongodb.core.mapping.Document;

import com.example.framepost.asset.AssetRequirement;

/** A grouping of generations for phase-1. */
@Document("productions")
public record Production(
        @Id String id,
        String userId,
        String pageId,
        String name,
        String description,
        List<String> generationIds,
        Instant createdAt,
        Instant updatedAt,
        CreativePlan creative,
        String brief,
        String goal,
        Status status,
        Map<String, String> styleOverride,
        Long version,
        List<AssetRequirement> assetRequirements
) {
    /** Set by the user; the agent only reads it. */
    public enum Status { DRAFT, IN_PROGRESS, DONE }

    @PersistenceCreator
    public Production {
        generationIds = generationIds == null ? List.of() : List.copyOf(generationIds);
        status = status == null ? Status.DRAFT : status;
        styleOverride = styleOverride == null ? Map.of() : Map.copyOf(styleOverride);
        version = version == null ? 0L : version;
        assetRequirements = assetRequirements == null ? List.of() : List.copyOf(assetRequirements);
    }

    public Production(String id, String userId, String pageId, String name, String description,
            List<String> generationIds, Instant createdAt, Instant updatedAt, CreativePlan creative) {
        this(id, userId, pageId, name, description, generationIds, createdAt, updatedAt, creative, null, null,
                null, null, 0L, null);
    }

    public Production(String id, String userId, String pageId, String name, String description,
            List<String> generationIds, Instant createdAt, Instant updatedAt) {
        this(id, userId, pageId, name, description, generationIds, createdAt, updatedAt, null);
    }
}
