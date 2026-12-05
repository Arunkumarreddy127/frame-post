package com.example.framepost.script;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * The working script of one creation. {@code revision} increases on every save so that a stale editor
 * cannot overwrite newer text.
 */
@Document("creation_scripts")
public record Script(
        @Id String id,
        String creationId,
        String userId,
        String logline,
        String tone,
        String targetLength,
        String content,
        int revision,
        Instant createdAt,
        Instant updatedAt
) {
}
