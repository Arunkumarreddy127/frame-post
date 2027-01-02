package com.example.framepost.page;

import java.time.Instant;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.annotation.PersistenceCreator;
import org.springframework.data.mongodb.core.mapping.Document;

import com.example.framepost.asset.AssetRequirement;
import com.example.framepost.format.StyleBible;

@Document("pages")
public record Page(
        @Id String id,
        @Indexed String userId,
        String name,
        String description,
        String bio,
        String profileImageKey,
        Instant createdAt,
        Instant updatedAt,
        StyleBible styleBible,
        List<AssetRequirement> assetRequirements
) {
    @PersistenceCreator
    public Page {
        assetRequirements = assetRequirements == null ? List.of() : List.copyOf(assetRequirements);
    }

    public Page(String id, String userId, String name, String description, String bio, String profileImageKey,
            Instant createdAt, Instant updatedAt, StyleBible styleBible) {
        this(id, userId, name, description, bio, profileImageKey, createdAt, updatedAt, styleBible, null);
    }

    public Page(String id, String userId, String name, String description, String bio, String profileImageKey,
            Instant createdAt, Instant updatedAt) {
        this(id, userId, name, description, bio, profileImageKey, createdAt, updatedAt, null);
    }
}
