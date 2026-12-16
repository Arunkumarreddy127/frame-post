package com.example.framepost.generation;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;

import com.example.framepost.runninghub.WorkflowDefinition;
import com.example.framepost.runninghub.WorkflowDefinition.InputDefinition;
import com.example.framepost.runninghub.WorkflowDefinition.NodeMapping;
import org.junit.jupiter.api.Test;

class GenerationDefinitionValidatorTest {

    private final GenerationDefinitionValidator validator = new GenerationDefinitionValidator(List.of());

    @Test
    void acceptsOptionalFallbackAndProviderOwnedSamplingFields() {
        assertDoesNotThrow(() -> validator.validate(definition(List.of(
                new NodeMapping("prompt", "1", "prompt"),
                new NodeMapping("image", "2", "image"),
                new NodeMapping("reference", "3", "image", "image"),
                new NodeMapping("steps", "4", "steps"),
                new NodeMapping("cfg", "4", "cfg")))));
    }

    @Test
    void rejectsUnknownUnexposedInput() {
        assertThrows(IllegalStateException.class, () -> validator.validate(definition(List.of(
                new NodeMapping("prompt", "1", "prompt"),
                new NodeMapping("image", "2", "image"),
                new NodeMapping("reference", "3", "image", "image"),
                new NodeMapping("ghost", "4", "value")))));
    }

    private static GenerationDefinitionDocument definition(List<NodeMapping> mappings) {
        List<InputDefinition> inputs = List.of(
                new InputDefinition("prompt", "textarea", "Prompt", true, null, null,
                        7000, null, null, null, null),
                new InputDefinition("image", "image", "Reference image", false, List.of("image/png"),
                        20L * 1024 * 1024, null, null, null, null, null),
                new InputDefinition("reference", "image", "Optional reference", false, List.of("image/png"),
                        20L * 1024 * 1024, null, null, null, null, null));
        Map<String, Object> execution = Map.of(
                "workflowIdEnv", "RUNNINGHUB_WORKFLOW_ID_TEST",
                "nodeMappings", mappings,
                "transforms", List.of());
        return new GenerationDefinitionDocument(
                null,
                "test-workflow",
                "RUNNINGHUB",
                "IMAGE_GENERATION",
                "IMAGE",
                "Test workflow",
                null,
                "RH",
                true,
                inputs,
                execution,
                new WorkflowDefinition.OutputDefinition("image", "image/png", List.of("png")),
                1,
                null,
                null,
                null,
                null);
    }
}
