package com.example.framepost.production;

import java.time.Instant;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.PersistenceCreator;
import org.springframework.data.mongodb.core.mapping.Document;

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
        CreativePlan creative
) {
    @PersistenceCreator
    public Production {
        generationIds = generationIds == null ? List.of() : List.copyOf(generationIds);
    }

    public Production(String id, String userId, String pageId, String name, String description,
            List<String> generationIds, Instant createdAt, Instant updatedAt) {
        this(id, userId, pageId, name, description, generationIds, createdAt, updatedAt, null);
    }
}
