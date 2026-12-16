package com.example.framepost.billing;

import java.math.BigDecimal;
import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

/**
 * Stores per-key or default markup percentage. {@code _id} is "default" for the application-level
 * fallback, or a catalogue/workflow key for a per-key override.
 */
@Document("markup_settings")
public record MarkupSetting(
        @Id String id,
        @Field(targetType = FieldType.DECIMAL128) BigDecimal percent,
        String updatedBy,
        Instant updatedAt
) {
}
