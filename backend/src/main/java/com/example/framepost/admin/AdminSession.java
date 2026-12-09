package com.example.framepost.admin;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("admin-sessions")
public record AdminSession(
        @Id String id,
        @Indexed(unique = true) String tokenHash,
        String adminUserId,
        @Indexed(expireAfter = "0") Instant expiresAt
) {
}
