package com.example.framepost.script;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Script-facing notes about one creation item used as an asset. {@code pinned} assets are described in full
 * and, when they are images, shown to the assistant.
 */
@Document("creation_asset_meta")
public record AssetMeta(
        @Id String id,
        String creationId,
        String itemId,
        String name,
        AssetKind kind,
        String description,
        boolean pinned
) {
}
