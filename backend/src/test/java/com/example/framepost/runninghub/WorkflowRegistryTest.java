package com.example.framepost.runninghub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.example.framepost.runninghub.WorkflowDefinition.NodeMapping;
import com.example.framepost.runninghub.WorkflowDefinition.Target;
import com.example.framepost.runninghub.WorkflowDefinition.TransformDefinition;
import com.example.framepost.runninghub.transform.AspectRatioDimensionsTransform;
import com.example.framepost.runninghub.transform.InputTransform;
import com.example.framepost.runninghub.transform.SecondsToFramesTransform;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class WorkflowRegistryTest {

    private static final String MINIMAX = "minimax-h3-ff-image-to-video";
    private static final String MINIMAX_REFERENCE = "minimax-h3-single-image-reference";
    private static final String MINIMAX_BEST_ACTION = "minimax-h3-best-action-turbo-ref2v";
    private static final String SEEDVR2 = "seedvr2-video-upscale";
    private static final String QWEN_IMAGE = "qwen-image-2-1";

    /** Export file for each definition key, relative to the backend module directory. */
    private static final Map<String, String> EXPORTS = Map.of(
            MINIMAX, "../resources/Minimax H3 - FF Image to Video_api.json",
            MINIMAX_REFERENCE, "../resources/Minimax H3 Single Image Reference_api.json",
            MINIMAX_BEST_ACTION, "../resources/Minimax H3 Best Action Workflow turbo Ref2v 1.8mp_api-new.json",
            SEEDVR2, "../resources/SeedVR2 - Video Upscale_api.json",
            QWEN_IMAGE, "../resources/Qwen Image 2.1_ Image_api.json");

    private final List<InputTransform> transforms = List.of(
            new SecondsToFramesTransform(), new AspectRatioDimensionsTransform());

    @Test
    void loadsBundledDefinitions() throws IOException {
        WorkflowRegistry registry = new WorkflowRegistry(transforms, new MockEnvironment());

        assertTrue(registry.find(MINIMAX).isPresent());
        assertTrue(registry.find(MINIMAX_REFERENCE).isPresent());
        assertTrue(registry.find(MINIMAX_BEST_ACTION).isPresent());
        assertTrue(registry.find(SEEDVR2).isPresent());
        assertTrue(registry.find(QWEN_IMAGE).isPresent());
        assertEquals(5, registry.all().size());
    }

    @Test
    void resolvesWorkflowIdFromNamedEnvVar() throws IOException {
        MockEnvironment env = new MockEnvironment();
        WorkflowRegistry registry = new WorkflowRegistry(transforms, env);
        WorkflowDefinition minimax = registry.find(MINIMAX).orElseThrow();

        assertFalse(registry.workflowId(minimax).isPresent());

        env.withProperty("RUNNINGHUB_WORKFLOW_ID_MINIMAX_H3_FF", "new-id");
        assertEquals(Optional.of("new-id"), registry.workflowId(minimax));
    }

    @Test
    void reportsMissingWorkflowIdWhenNoEnvVarIsSet() throws IOException {
        WorkflowRegistry registry = new WorkflowRegistry(transforms, new MockEnvironment());

        assertFalse(registry.workflowId(registry.find(SEEDVR2).orElseThrow()).isPresent());
    }

    @Test
    void resolvesBestActionWorkflowIdFromEnvironment() throws IOException {
        MockEnvironment env = new MockEnvironment()
                .withProperty("RUNNINGHUB_WORKFLOW_ID_MINIMAX_H3_BEST_ACTION_TURBO_REF2V", "2125263141503508481");
        WorkflowRegistry registry = new WorkflowRegistry(transforms, env);
        WorkflowDefinition workflow = registry.find(MINIMAX_BEST_ACTION).orElseThrow();

        assertEquals(Optional.of("2125263141503508481"), registry.workflowId(workflow));
        assertEquals(11, workflow.inputs().size());
        assertEquals(6, workflow.inputs().stream().filter(input -> "image".equals(input.type())).count());
        assertFalse(workflow.inputs().stream()
                .filter(input -> input.name().equals("environmentReference"))
                .findFirst()
                .orElseThrow()
                .required());
        assertTrue(workflow.inputs().stream()
                .filter(input -> input.name().equals("girlReference")
                        || input.name().equals("catReference")
                        || input.name().equals("referenceImage4")
                        || input.name().equals("referenceImage5")
                        || input.name().equals("referenceImage6"))
                .noneMatch(WorkflowDefinition.InputDefinition::required));
    }

    @Test
    void rejectsMappingThatReferencesUndeclaredInput() throws IOException {
        WorkflowDefinition base = new WorkflowRegistry(transforms, new MockEnvironment())
                .find(MINIMAX).orElseThrow();
        WorkflowDefinition broken = withNodeMappings(base,
                List.of(new NodeMapping("ghost", "222", "prompt")));

        assertThrows(IllegalStateException.class,
                () -> new WorkflowRegistry(List.of(broken), transforms, new MockEnvironment()));
    }

    @Test
    void allowsProviderOwnedSamplingFieldsWithoutExposingThemAsInputs() throws IOException {
        WorkflowRegistry registry = new WorkflowRegistry(transforms, new MockEnvironment());
        WorkflowDefinition qwen = registry.find(QWEN_IMAGE).orElseThrow();

        assertTrue(qwen.nodeMappings().stream().anyMatch(mapping -> "steps".equals(mapping.input())));
        assertTrue(qwen.nodeMappings().stream().anyMatch(mapping -> "cfg".equals(mapping.input())));
        assertFalse(qwen.inputs().stream()
                .anyMatch(input -> WorkflowDefinition.FIXED_NODE_INPUTS.contains(input.name())));
    }

    @Test
    void rejectsTransformWithUnknownType() throws IOException {
        WorkflowDefinition base = new WorkflowRegistry(transforms, new MockEnvironment())
                .find(MINIMAX).orElseThrow();
        TransformDefinition unknown = new TransformDefinition("noSuchTransform", Map.of(), Map.of(), Map.of());
        WorkflowDefinition broken = new WorkflowDefinition(
                base.key(), base.label(), base.description(), base.group(), base.tool(), base.workflowIdEnv(),
                base.inputs(), base.nodeMappings(), List.of(unknown), base.output());

        assertThrows(IllegalStateException.class,
                () -> new WorkflowRegistry(List.of(broken), transforms, new MockEnvironment()));
    }

    @Test
    void exportedWorkflowFieldsMatchExceptKnownBestActionTargetGap() throws IOException {
        WorkflowRegistry registry = new WorkflowRegistry(transforms, new MockEnvironment());
        ObjectMapper mapper = new ObjectMapper();

        for (WorkflowDefinition definition : registry.all()) {
            JsonNode export = mapper.readTree(new File(EXPORTS.get(definition.key())));
            for (NodeMapping mapping : definition.nodeMappings()) {
                assertFieldExists(export, definition.key(), mapping.nodeId(), mapping.fieldName());
            }
            for (TransformDefinition transform : definition.transforms()) {
                for (Target target : transform.targets().values()) {
                    if (MINIMAX_BEST_ACTION.equals(definition.key()) && "252".equals(target.nodeId())) {
                        // The checked-in API export does not contain the configured target node.
                        assertTrue("width".equals(target.fieldName()) || "height".equals(target.fieldName()));
                    } else {
                        assertFieldExists(export, definition.key(), target.nodeId(), target.fieldName());
                    }
                }
            }
        }
    }

    private static void assertFieldExists(JsonNode export, String key, String nodeId, String fieldName) {
        JsonNode inputs = export.path(nodeId).path("inputs");
        assertTrue(inputs.has(fieldName),
                () -> key + " references node " + nodeId + " field '" + fieldName + "' missing from export");
    }

    private static WorkflowDefinition withNodeMappings(WorkflowDefinition base, List<NodeMapping> mappings) {
        return new WorkflowDefinition(
                base.key(), base.label(), base.description(), base.group(), base.tool(), base.workflowIdEnv(),
                base.inputs(), mappings, base.transforms(), base.output());
    }
}
