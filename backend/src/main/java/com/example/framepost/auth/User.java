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
        String displayName
) {
    public User(String id, String username, String passwordHash, Instant createdAt) {
        this(id, username, passwordHash, createdAt, null, null, null);
    }
}
