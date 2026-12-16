package com.example.framepost.generation;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.example.framepost.runninghub.WorkflowDefinition;
import com.example.framepost.runninghub.transform.InputTransform;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class GenerationDefinitionValidator {

    private static final Set<String> PROVIDERS = Set.of("OPENAI", "RUNNINGHUB");
    private static final Set<String> OPERATIONS = Set.of("IMAGE_GENERATION", "VIDEO_GENERATION", "UPSCALE");

    private final Map<String, InputTransform> transforms;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public GenerationDefinitionValidator(List<InputTransform> transforms) {
        this.transforms = new HashMap<>();
        transforms.forEach(transform -> this.transforms.put(transform.type(), transform));
    }

    public void validate(GenerationDefinitionDocument definition) {
        require(definition != null, "Definition is required");
        require(definition.key() != null && definition.key().matches("[a-z0-9]+(-[a-z0-9]+)*"),
                "key must contain lowercase letters, numbers, and hyphens");
        require(PROVIDERS.contains(definition.provider()), "Unsupported provider");
        require(OPERATIONS.contains(definition.operation()), "Unsupported operation");
        require(notBlank(definition.label()), "label is required");
        require(definition.inputs() != null && !definition.inputs().isEmpty(), "at least one input is required");
        require(definition.output() != null, "output is required");
        require(definition.execution() != null, "execution is required");

        Map<String, WorkflowDefinition.InputDefinition> inputs = new HashMap<>();
        for (WorkflowDefinition.InputDefinition input : definition.inputs()) {
            require(input != null && notBlank(input.name()), "input name is required");
            require(inputs.put(input.name(), input) == null, "duplicate input " + input.name());
            require(notBlank(input.type()), "input " + input.name() + " needs a type");
            require(notBlank(input.label()), "input " + input.name() + " needs a label");
            if ("select".equals(input.type())) {
                require(input.options() != null && !input.options().isEmpty(),
                        "select input " + input.name() + " needs options");
                require(input.defaultValue() == null || input.options().contains(input.defaultValue()),
                        "default of " + input.name() + " is not an option");
            }
        }

        if ("RUNNINGHUB".equals(definition.provider())) {
            require(notBlank(stringValue(definition.execution().get("workflowId")))
                    || notBlank(stringValue(definition.execution().get("workflowIdEnv"))),
                    "RunningHub execution needs workflowId or workflowIdEnv");
            validateRunningHubMappings(definition, inputs);
        }
        if ("OPENAI".equals(definition.provider())) {
            require("OPENAI_IMAGE".equals(stringValue(definition.execution().get("type"))),
                    "OpenAI execution type must be OPENAI_IMAGE");
        }
    }

    private void validateRunningHubMappings(
            GenerationDefinitionDocument definition,
            Map<String, WorkflowDefinition.InputDefinition> inputs
    ) {
        Object mappingsValue = definition.execution().get("nodeMappings");
        if (mappingsValue == null) {
            throw invalid("RunningHub execution needs nodeMappings");
        }
        List<WorkflowDefinition.NodeMapping> mappings = objectMapper.convertValue(
                mappingsValue, new TypeReference<List<WorkflowDefinition.NodeMapping>>() { });
        Set<String> used = new HashSet<>();
        for (WorkflowDefinition.NodeMapping mapping : mappings) {
            String input = mapping.input();
            boolean declaredInput = inputs.containsKey(input);
            boolean fixedNodeInput = input != null && WorkflowDefinition.FIXED_NODE_INPUTS.contains(input);
            require(declaredInput || fixedNodeInput, "node mapping refers to unknown input " + input);
            require(notBlank(mapping.nodeId()), "node mapping needs nodeId");
            require(notBlank(mapping.fieldName()), "node mapping needs fieldName");
            if (mapping.fallbackInput() != null) {
                WorkflowDefinition.InputDefinition source = inputs.get(input);
                WorkflowDefinition.InputDefinition fallback = inputs.get(mapping.fallbackInput());
                require(fallback != null, "fallback input does not exist: " + mapping.fallbackInput());
                require(source != null && "image".equals(source.type()) && source.type().equals(fallback.type()),
                        "fallback must use the same file type as " + input);
            }
            if (declaredInput) {
                used.add(input);
            }
        }
        Object transformsValue = definition.execution().get("transforms");
        if (transformsValue != null) {
            List<WorkflowDefinition.TransformDefinition> transformList = objectMapper.convertValue(
                    transformsValue, new TypeReference<List<WorkflowDefinition.TransformDefinition>>() { });
            for (WorkflowDefinition.TransformDefinition transform : transformList) {
                String type = transform.type();
                InputTransform implementation = transforms.get(type);
                require(implementation != null, "Unknown transform " + type);
                Map<String, String> roles = transform.inputs();
                if (roles == null) {
                    throw invalid("Transform " + type + " needs inputs");
                }
                for (String inputName : roles.values()) {
                    require(inputs.containsKey(inputName), "transform refers to unknown input " + inputName);
                    used.add(inputName);
                }
            }
        }
        for (String input : inputs.keySet()) {
            require(used.contains(input), "input " + input + " is not mapped to execution");
        }
    }

    private static String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw invalid(message);
        }
    }

    private static IllegalStateException invalid(String message) {
        return new IllegalStateException("Invalid generation definition: " + message);
    }
}
