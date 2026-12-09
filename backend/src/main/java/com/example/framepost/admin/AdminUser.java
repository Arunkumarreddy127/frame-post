package com.example.framepost.admin;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("admin-users")
public record AdminUser(
        @Id String id,
        @Indexed(unique = true) String username,
        String passwordHash,
        Instant createdAt
) {
}
