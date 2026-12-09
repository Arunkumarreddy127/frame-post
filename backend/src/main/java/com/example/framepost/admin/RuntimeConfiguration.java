package com.example.framepost.admin;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("runtime-configurations")
public record RuntimeConfiguration(
        @Id String id,
        @Indexed(unique = true) String key,
        String value,
        Instant updatedAt,
        String updatedBy
) {
}
