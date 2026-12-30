package com.example.framepost.homepage;

import java.time.Instant;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("homepage_settings")
public record HomepageSettingsDocument(
        @Id String id,
        List<HomepageSection> sections,
        String updatedBy,
        Instant updatedAt
) {
}
