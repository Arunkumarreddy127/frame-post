package com.example.framepost.page;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.annotation.PersistenceCreator;
import org.springframework.data.mongodb.core.mapping.Document;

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
        StyleBible styleBible
) {
    @PersistenceCreator
    public Page {
    }

    public Page(String id, String userId, String name, String description, String bio, String profileImageKey,
            Instant createdAt, Instant updatedAt) {
        this(id, userId, name, description, bio, profileImageKey, createdAt, updatedAt, null);
    }
}
