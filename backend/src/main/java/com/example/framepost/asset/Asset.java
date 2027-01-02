package com.example.framepost.asset;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/** A recurring character, location or prop of one page, drawn the same way in every post. */
@Document("assets")
public record Asset(
        @Id String id,
        String userId,
        @Indexed String pageId,
        Type type,
        String name,
        String promptDescription,
        List<Reference> references,
        List<String> candidateGenerationIds,
        @Version Long version,
        Instant createdAt,
        Instant updatedAt
) {
    public enum Type { LOCATION, CHARACTER, PROP }

    /** A reference image copied from a generation output. */
    public record Reference(String id, String storageKey, String generationId, String outputKey, boolean primary) {
    }

    public Asset {
        references = references == null ? List.of() : List.copyOf(references);
        candidateGenerationIds = candidateGenerationIds == null ? List.of() : List.copyOf(candidateGenerationIds);
    }

    public Optional<Reference> primaryReference() {
        return references.stream().filter(Reference::primary).findFirst()
                .or(() -> references.stream().findFirst());
    }

    Asset with(Type type, String name, String promptDescription, List<Reference> references,
            List<String> candidateGenerationIds) {
        return new Asset(id, userId, pageId, type, name, promptDescription, references, candidateGenerationIds,
                version, createdAt, Instant.now());
    }
}
