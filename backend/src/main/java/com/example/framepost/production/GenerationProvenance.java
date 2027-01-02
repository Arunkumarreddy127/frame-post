package com.example.framepost.production;

import java.time.Instant;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * What a generation was made from: the format version or the agent's context snapshot, and the asset versions.
 * Kept apart from the generation record because providers rewrite that document while the job runs.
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
        Instant createdAt,
        String snapshotId
) {
    public record AssetRef(String assetId, Long version, String variantId) {
    }
}
