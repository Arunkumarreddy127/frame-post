package com.example.framepost.auth;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("users")
public record User(
        @Id String id,
        @Indexed(unique = true) String username,
        String passwordHash,
        Instant createdAt,
        @Indexed(unique = true, sparse = true) String googleSubject,
        String email,
        String displayName,
        String profileImageKey
) {
    public User(String id, String username, String passwordHash, Instant createdAt) {
        this(id, username, passwordHash, createdAt, null, null, null, null);
    }

    public User(
            String id,
            String username,
            String passwordHash,
            Instant createdAt,
            String googleSubject,
            String email,
            String displayName
    ) {
        this(id, username, passwordHash, createdAt, googleSubject, email, displayName, null);
    }

    public User withProfile(String displayName, String email, String profileImageKey) {
        return new User(id, username, passwordHash, createdAt, googleSubject, email, displayName, profileImageKey);
    }
}
