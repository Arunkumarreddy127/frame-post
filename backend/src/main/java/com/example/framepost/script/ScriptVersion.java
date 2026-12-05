package com.example.framepost.script;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** An immutable snapshot of a script's text. {@code number} counts up from 1 within a creation. */
@Document("creation_script_versions")
public record ScriptVersion(
        @Id String id,
        String creationId,
        int number,
        String label,
        String content,
        Instant createdAt
) {
}
