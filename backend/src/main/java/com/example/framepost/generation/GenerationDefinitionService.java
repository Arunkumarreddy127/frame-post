package com.example.framepost.generation;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.runninghub.WorkflowDefinition;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class GenerationDefinitionService {

    private final GenerationDefinitionRepository repository;
    private final GenerationDefinitionValidator validator;
    private final Environment environment;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public GenerationDefinitionService(
            GenerationDefinitionRepository repository,
            GenerationDefinitionValidator validator,
            Environment environment
    ) {
        this.repository = repository;
        this.validator = validator;
        this.environment = environment;
    }

    public List<GenerationDefinitionDocument> all() {
        return repository.findAllByOrderByKeyAsc();
    }

    public List<GenerationDefinitionDocument> enabled() {
        return repository.findAllByOrderByKeyAsc().stream().filter(GenerationDefinitionDocument::enabled).toList();
    }

    public Optional<GenerationDefinitionDocument> find(String key) {
        return repository.findByKey(key);
    }

    public GenerationDefinitionDocument requireEnabled(String key) {
        return find(key)
                .filter(GenerationDefinitionDocument::enabled)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Generation definition not found"));
    }

    public GenerationDefinitionDocument save(
            GenerationDefinitionDocument definition,
            String adminUsername
    ) {
        validator.validate(definition);
        GenerationDefinitionDocument existing = definition.id() == null
                ? repository.findByKey(definition.key()).orElse(null)
                : repository.findById(definition.id()).orElse(null);
        if (existing != null && !existing.key().equals(definition.key())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Definition key cannot be changed");
        }
        Instant now = Instant.now();
        return repository.save(definition.withAudit(
                existing == null ? null : existing.id(),
                existing == null ? 1 : existing.version() + 1,
                existing == null ? now : existing.createdAt(),
                now,
                existing == null ? adminUsername : existing.createdBy(),
                adminUsername));
    }

    public GenerationDefinitionDocument saveNew(GenerationDefinitionDocument definition) {
        validator.validate(definition);
        Instant now = Instant.now();
        return repository.save(definition.withAudit(
                null, definition.version() <= 0 ? 1 : definition.version(), now, now,
                definition.createdBy(), definition.updatedBy()));
    }

    public void delete(GenerationDefinitionDocument definition) {
        repository.delete(definition);
    }

    public WorkflowDefinition runningHubDefinition(GenerationDefinitionDocument definition) {
        Map<String, Object> execution = definition.execution();
        String workflowIdEnv = stringValue(execution.get("workflowIdEnv"));
        List<WorkflowDefinition.NodeMapping> mappings = objectMapper.convertValue(
                execution.get("nodeMappings"), new TypeReference<List<WorkflowDefinition.NodeMapping>>() { });
        List<WorkflowDefinition.TransformDefinition> transforms = objectMapper.convertValue(
                execution.get("transforms"), new TypeReference<List<WorkflowDefinition.TransformDefinition>>() { });
        return new WorkflowDefinition(
                definition.key(), definition.label(), definition.description(), definition.group(), definition.tool(),
                workflowIdEnv, definition.inputs(), mappings, transforms, definition.output());
    }

    public String workflowId(GenerationDefinitionDocument definition) {
        String configured = stringValue(definition.execution().get("workflowId"));
        if (configured != null && !configured.isBlank()) {
            return configured;
        }
        String envName = stringValue(definition.execution().get("workflowIdEnv"));
        return envName == null ? null : environment.getProperty(envName);
    }

    private static String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
