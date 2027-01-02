package com.example.framepost.episode;

import java.time.Instant;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Which format and asset versions a generation was made from. Kept apart from the generation record
 * because providers rewrite that document while the job runs.
 */
@Document("generation_provenance")
public record GenerationProvenance(
        @Id String generationId,
        String userId,
        String pageId,
        @Indexed String productionId,
        int clipOrder,
        String formatId,
        int formatVersion,
        List<AssetRef> assets,
        Instant createdAt
) {
    public record AssetRef(String assetId, Long version) {
    }
}
