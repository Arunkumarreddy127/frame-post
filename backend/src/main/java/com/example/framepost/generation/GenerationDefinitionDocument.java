package com.example.framepost.generation;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import com.example.framepost.runninghub.WorkflowDefinition;

@Document("generation_definitions")
public record GenerationDefinitionDocument(
        @Id String id,
        @Indexed(unique = true) String key,
        String provider,
        String operation,
        String tool,
        String label,
        String description,
        String group,
        boolean enabled,
        List<WorkflowDefinition.InputDefinition> inputs,
        Map<String, Object> execution,
        WorkflowDefinition.OutputDefinition output,
        Integer version,
        Instant createdAt,
        Instant updatedAt,
        String createdBy,
        String updatedBy
) {
    public GenerationDefinitionDocument {
        inputs = inputs == null ? List.of() : List.copyOf(inputs);
        execution = execution == null ? Map.of() : Map.copyOf(execution);
        version = version == null ? 0 : version;
    }

    public GenerationDefinitionDocument withAudit(
            String id,
            int version,
            Instant createdAt,
            Instant updatedAt,
            String createdBy,
            String updatedBy
    ) {
        return new GenerationDefinitionDocument(
                id, key, provider, operation, tool, label, description, group, enabled,
                inputs, execution, output, version, createdAt, updatedAt, createdBy, updatedBy);
    }

    public GenerationDefinitionDocument withKey(String key) {
        return new GenerationDefinitionDocument(
                id, key, provider, operation, tool, label, description, group, enabled,
                inputs, execution, output, version, createdAt, updatedAt, createdBy, updatedBy);
    }
}
