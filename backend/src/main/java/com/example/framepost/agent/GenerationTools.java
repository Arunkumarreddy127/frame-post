package com.example.framepost.agent;

import static com.example.framepost.agent.AgentToolRegistry.JSON;
import static com.example.framepost.agent.AgentToolRegistry.object;
import static com.example.framepost.agent.AgentToolRegistry.property;
import static com.example.framepost.agent.AgentToolRegistry.shorten;
import static com.example.framepost.agent.AgentToolRegistry.text;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.billing.CreditEstimator;
import com.example.framepost.generation.BrowserUpscaleService;
import com.example.framepost.generation.GenerationService;
import com.example.framepost.generation.LibraryFile;
import com.example.framepost.image.ImageGenerationService;
import com.example.framepost.production.GenerationPromptComposer;
import com.example.framepost.production.GenerationProvenance;
import com.example.framepost.production.GenerationProvenanceRepository;
import com.example.framepost.production.ProductionService;
import com.example.framepost.runninghub.RunningHubGenerationService;
import com.example.framepost.runninghub.WorkflowDefinition.InputDefinition;

public final class GenerationTools {

    private static final int MAX_IMAGE_INPUTS = 10;

    private GenerationTools() {
    }

    private static ResponseStatusException invalid(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }

    private static String checkedProduction(ProductionService productions, AgentTool.ToolContext context,
            JsonNode arguments) {
        String id = ProductionTools.productionId(context.run(), arguments);
        if (id != null) {
            productions.load(context.user(), context.run().pageId, id);
        }
        return id;
    }

    private static Map<String, String> strings(JsonNode node) {
        Map<String, String> values = new LinkedHashMap<>();
        if (node.isObject()) {
            node.fields().forEachRemaining(entry -> {
                if (entry.getValue().isValueNode() && !entry.getValue().isNull()) {
                    values.put(entry.getKey(), entry.getValue().asText());
                }
            });
        }
        return values;
    }

    private static Long credits(CreditEstimator estimator, String workflowKey, BigDecimal usd) {
        return usd == null ? null : estimator.credits(workflowKey, usd);
    }

    /** What the agent's generations add to a request, and the record of what each one was made from. */
    @Component
    public static class AssetUse {

        private final GenerationPromptComposer composer;
        private final GenerationProvenanceRepository provenance;

        public AssetUse(GenerationPromptComposer composer, GenerationProvenanceRepository provenance) {
            this.composer = composer;
            this.provenance = provenance;
        }

        GenerationPromptComposer.Composition compose(AgentTool.ToolContext context, String productionId,
                String prompt, List<String> assetIds, boolean video, int attached) {
            if (context.run().pageId == null) {
                if (!assetIds.isEmpty()) {
                    throw invalid("Assets are only available inside a page");
                }
                return new GenerationPromptComposer.Composition(prompt, List.of(), List.of());
            }
            return composer.compose(context.user(), context.run().pageId, productionId, prompt, assetIds, video,
                    attached);
        }

        AgentInputResolver.Input resolve(AgentInputResolver inputs, AgentTool.ToolContext context,
                String productionId, String reference) {
            if (reference != null && reference.startsWith(GenerationPromptComposer.ASSET_PREFIX)) {
                return new AgentInputResolver.Input(
                        composer.image(context.user(), context.run().pageId, productionId, reference), null);
            }
            return inputs.resolve(context.run(), context.user(), reference);
        }

        /** Adds what the approval card shows and what the record of the generation needs. */
        void describe(Map<String, Object> params, AgentTool.ToolContext context, String request,
                GenerationPromptComposer.Composition composition, List<String> assetIds) {
            if (!assetIds.isEmpty()) {
                params.put("asset_ids", assetIds);
                params.put("asset_versions", composition.assets().stream().map(asset -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("assetId", asset.assetId());
                    item.put("version", asset.version());
                    item.put("variantId", asset.variantId());
                    return item;
                }).toList());
            }
            if (request != null && !request.equals(composition.prompt())) {
                params.put("final_prompt", composition.prompt());
            }
            if (context.run().contextSnapshotId != null) {
                params.put("snapshot_id", context.run().contextSnapshotId);
            }
        }

        void record(AgentAction action) {
            JsonNode params = JSON.valueToTree(action.params);
            List<GenerationProvenance.AssetRef> assets = new ArrayList<>();
            params.path("asset_versions").forEach(item -> assets.add(new GenerationProvenance.AssetRef(
                    item.path("assetId").asText(),
                    item.path("version").isNumber() ? item.path("version").asLong() : null,
                    text(item, "variantId"))));
            provenance.save(new GenerationProvenance(action.generationId, action.userId, action.pageId,
                    action.productionId, 0, null, 0, assets, Instant.now(), text(params, "snapshot_id")));
        }
    }

    private static List<String> list(JsonNode node) {
        List<String> values = new ArrayList<>();
        node.forEach(item -> values.add(item.asText()));
        return values;
    }

    @Component
    public static class ListGenerationOptions implements AgentTool {

        private final GenerationService generations;

        public ListGenerationOptions(GenerationService generations) {
            this.generations = generations;
        }

        @Override
        public String name() {
            return "list_generation_options";
        }

        @Override
        public String description() {
            return "List the available image and video generators. Pass workflow_key to get that generator's "
                    + "inputs before generating with it.";
        }

        @Override
        public ObjectNode parameters() {
            ObjectNode schema = object();
            property(schema, "workflow_key", "string", null);
            return schema;
        }

        @Override
        public String label(JsonNode arguments) {
            return "Checking generation options";
        }

        @Override
        public ToolResult execute(ToolContext context, JsonNode arguments) {
            String wanted = text(arguments, "workflow_key");
            List<Map<String, Object>> options = new ArrayList<>();
            for (var type : generations.catalog().generationTypes()) {
                for (var provider : type.providers()) {
                    if (!provider.configured()
                            || provider.id().equals(BrowserUpscaleService.catalogProvider().id())
                            || wanted != null && !wanted.equals(provider.id())) {
                        continue;
                    }
                    Map<String, Object> option = new LinkedHashMap<>();
                    option.put("workflow_key", provider.id());
                    option.put("output", type.mediaType());
                    option.put("label", provider.label());
                    option.put("description", provider.description());
                    option.put("tool", "gpt-image".equals(provider.id()) ? "generate_image"
                            : "VIDEO".equals(type.mediaType()) ? "generate_video" : "not available to the agent");
                    if (wanted != null) {
                        option.put("models", provider.availableModels());
                        option.put("inputs", provider.inputs().stream().map(ListGenerationOptions::input).toList());
                    }
                    options.add(option);
                }
            }
            return ToolResult.done(Map.of("options", options));
        }

        private static Map<String, Object> input(InputDefinition input) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("name", input.name());
            view.put("type", input.type());
            view.put("label", input.label());
            view.put("required", input.required() && input.defaultValue() == null);
            if (input.options() != null) {
                view.put("options", input.options());
            }
            if (input.defaultValue() != null) {
                view.put("default", input.defaultValue());
            }
            if (input.min() != null) {
                view.put("min", input.min());
            }
            if (input.max() != null) {
                view.put("max", input.max());
            }
            return view;
        }
    }

    @Component
    public static class GetGeneration implements AgentTool {

        private final GenerationService generations;

        public GetGeneration(GenerationService generations) {
            this.generations = generations;
        }

        @Override
        public String name() {
            return "get_generation";
        }

        @Override
        public String description() {
            return "Read the status, inputs and output file keys of a generation.";
        }

        @Override
        public ObjectNode parameters() {
            ObjectNode schema = object("generation_id");
            property(schema, "generation_id", "string", null);
            return schema;
        }

        @Override
        public String label(JsonNode arguments) {
            return "Checking a generation";
        }

        @Override
        public ToolResult execute(ToolContext context, JsonNode arguments) {
            return ToolResult.done(ProductionTools.summary(
                    generations.get(context.user(), context.run().pageId, text(arguments, "generation_id"))));
        }
    }

    @Component
    public static class GenerateImage implements PaidTool {

        private final ImageGenerationService images;
        private final GenerationService generations;
        private final ProductionService productions;
        private final AgentInputResolver inputs;
        private final CreditEstimator estimator;
        private final AssetUse assets;

        public GenerateImage(ImageGenerationService images, GenerationService generations,
                ProductionService productions, AgentInputResolver inputs, CreditEstimator estimator,
                AssetUse assets) {
            this.assets = assets;
            this.images = images;
            this.generations = generations;
            this.productions = productions;
            this.inputs = inputs;
            this.estimator = estimator;
        }

        @Override
        public String name() {
            return "generate_image";
        }

        @Override
        public String description() {
            return "Generate images with GPT Image. Spends the user's credits and needs approval.";
        }

        @Override
        public ObjectNode parameters() {
            ObjectNode schema = object("prompt");
            property(schema, "prompt", "string", null);
            property(schema, "model", "string", "One of: " + String.join(", ", images.availableModels()));
            property(schema, "size", "string", "auto, 1024x1024, 1024x1536 or 1536x1024");
            property(schema, "quality", "string", "auto, low, medium, high, xhigh or max");
            property(schema, "count", "integer", "1 to 4");
            property(schema, "input_refs", "array", "Reference images: attachment refs or Library file keys")
                    .putObject("items").put("type", "string");
            property(schema, "asset_ids", "array", "Ids of the page's assets in the picture, as id or "
                    + "id:variantId. Their descriptions, images and the page style are added for you")
                    .putObject("items").put("type", "string");
            property(schema, "production_id", "string", "Defaults to the open production");
            return schema;
        }

        @Override
        public String label(JsonNode arguments) {
            return "Generating image: " + shorten(text(arguments, "prompt"), 80);
        }

        @Override
        public boolean blocking() {
            return true;
        }

        @Override
        public PaidPlan plan(ToolContext context, JsonNode arguments) {
            String prompt = text(arguments, "prompt");
            String model = orElse(text(arguments, "model"), images.availableModels().getFirst());
            String size = orElse(text(arguments, "size"), "auto");
            String quality = orElse(text(arguments, "quality"), "auto");
            int count = arguments.path("count").asInt(1);
            List<String> refs = new ArrayList<>();
            List<String> assetIds = new ArrayList<>(list(arguments.path("asset_ids")));
            for (String ref : list(arguments.path("input_refs"))) {
                if (ref.startsWith(GenerationPromptComposer.ASSET_PREFIX)) {
                    assetIds.add(ref.substring(GenerationPromptComposer.ASSET_PREFIX.length()));
                } else {
                    refs.add(ref);
                }
            }
            String productionId = checkedProduction(productions, context, arguments);
            var composition = assets.compose(context, productionId, prompt, assetIds, false, refs.size());
            int imageCount = refs.size() + composition.imageRefs().size();
            if (imageCount > MAX_IMAGE_INPUTS) {
                throw invalid("Too many reference images");
            }
            refs.forEach(ref -> inputs.resolve(context.run(), context.user(), ref));
            images.validate(context.user(), context.run().pageId, composition.prompt(), model, size, quality, count,
                    imageCount);

            var estimate = generations.estimateCatalog("gpt-image", Map.of("model", model, "size", size,
                    "quality", quality, "count", String.valueOf(count),
                    "hasAttachment", String.valueOf(imageCount > 0)));
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("prompt", prompt);
            params.put("model", model);
            params.put("size", size);
            params.put("quality", quality);
            params.put("count", count);
            params.put("input_refs", refs);
            if (!composition.imageRefs().isEmpty()) {
                params.put("asset_images", composition.imageRefs());
            }
            assets.describe(params, context, prompt, composition, assetIds);
            if (productionId != null) {
                params.put("production_id", productionId);
            }
            return new PaidPlan("gpt-image", null, params, productionId,
                    credits(estimator, estimate.workflowKey(), estimate.estimatedUsd()));
        }

        @Override
        public void submit(ToolContext context, AgentAction action) {
            JsonNode params = JSON.valueToTree(action.params);
            List<MultipartFile> uploads = new ArrayList<>();
            List<LibraryFile> library = new ArrayList<>();
            List<String> refs = new ArrayList<>(list(params.path("input_refs")));
            refs.addAll(list(params.path("asset_images")));
            refs.forEach(ref -> {
                var input = assets.resolve(inputs, context, action.productionId, ref);
                if (input.upload() != null) {
                    uploads.add(input.upload());
                } else {
                    library.add(input.library());
                }
            });
            assets.record(action);
            String prompt = params.path("final_prompt").asText(params.path("prompt").asText());
            images.generate(action.generationId, context.user(), action.pageId, prompt,
                    params.path("model").asText(), params.path("size").asText(), params.path("quality").asText(),
                    params.path("count").asInt(1), uploads, library, null, null);
        }

        private static String orElse(String value, String fallback) {
            return value == null ? fallback : value;
        }
    }

    @Component
    public static class GenerateVideo implements PaidTool {

        private final RunningHubGenerationService workflows;
        private final GenerationService generations;
        private final ProductionService productions;
        private final AgentInputResolver inputs;
        private final CreditEstimator estimator;
        private final AssetUse assets;

        public GenerateVideo(RunningHubGenerationService workflows, GenerationService generations,
                ProductionService productions, AgentInputResolver inputs, CreditEstimator estimator,
                AssetUse assets) {
            this.assets = assets;
            this.workflows = workflows;
            this.generations = generations;
            this.productions = productions;
            this.inputs = inputs;
            this.estimator = estimator;
        }

        @Override
        public String name() {
            return "generate_video";
        }

        @Override
        public String description() {
            return "Start a video workflow. Read its inputs with list_generation_options first. Spends the "
                    + "user's credits and needs approval.";
        }

        @Override
        public ObjectNode parameters() {
            ObjectNode schema = object("workflow_key");
            property(schema, "workflow_key", "string", null);
            property(schema, "inputs", "object", "Text and option inputs by input name");
            property(schema, "file_inputs", "object", "File inputs by input name: attachment refs, Library "
                    + "file keys, or asset:<assetId>[:<variantId>] for an asset's image");
            property(schema, "asset_ids", "array", "Ids of the page's assets in the video, as id or id:variantId. "
                    + "Their descriptions and the page style are added to the prompt for you")
                    .putObject("items").put("type", "string");
            property(schema, "instance_type", "string", "default, plus or ultra");
            property(schema, "production_id", "string", "Defaults to the open production");
            return schema;
        }

        @Override
        public boolean available(AgentRun run) {
            return run.pageId != null;
        }

        @Override
        public String label(JsonNode arguments) {
            return "Generating video with " + shorten(text(arguments, "workflow_key"), 60);
        }

        @Override
        public PaidPlan plan(ToolContext context, JsonNode arguments) {
            String key = text(arguments, "workflow_key");
            boolean video = workflows.workflows().stream()
                    .anyMatch(view -> view.key().equals(key) && "video".equalsIgnoreCase(view.outputType()));
            if (!video) {
                throw invalid("Unknown video workflow");
            }
            String instanceType = text(arguments, "instance_type") == null ? "default"
                    : text(arguments, "instance_type");
            Map<String, String> values = strings(arguments.path("inputs"));
            Map<String, String> fileRefs = strings(arguments.path("file_inputs"));
            String productionId = checkedProduction(productions, context, arguments);
            List<String> assetIds = new ArrayList<>(list(arguments.path("asset_ids")));
            fileRefs.values().stream()
                    .filter(ref -> ref.startsWith(GenerationPromptComposer.ASSET_PREFIX))
                    .map(ref -> ref.substring(GenerationPromptComposer.ASSET_PREFIX.length()))
                    .filter(ref -> assetIds.stream()
                            .noneMatch(id -> id.split(":")[0].equals(ref.split(":")[0])))
                    .forEach(assetIds::add);
            String prompt = values.get("prompt");
            var composition = assets.compose(context, productionId, prompt == null ? "" : prompt, assetIds, true,
                    -1);
            Map<String, String> composed = new LinkedHashMap<>(values);
            if (prompt != null) {
                composed.put("prompt", composition.prompt());
            }
            Files files = files(context, productionId, fileRefs);
            workflows.validate(context.user(), context.run().pageId, key, composed, files.uploads(), files.library(),
                    instanceType);

            var estimate = generations.estimateRunningHub(context.user(), context.run().pageId, key, instanceType,
                    composed);
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("workflow_key", key);
            params.put("inputs", values);
            params.put("file_inputs", fileRefs);
            params.put("instance_type", instanceType);
            assets.describe(params, context, prompt, composition, assetIds);
            if (productionId != null) {
                params.put("production_id", productionId);
            }
            return new PaidPlan(key, instanceType, params, productionId,
                    credits(estimator, key, estimate.estimatedUsd()));
        }

        @Override
        public void submit(ToolContext context, AgentAction action) {
            JsonNode params = JSON.valueToTree(action.params);
            Map<String, String> values = JSON.convertValue(params.path("inputs"), new TypeReference<>() {
            });
            if (params.has("final_prompt")) {
                values.put("prompt", params.path("final_prompt").asText());
            }
            Files files = files(context, action.productionId, strings(params.path("file_inputs")));
            assets.record(action);
            workflows.start(action.generationId, context.user(), action.pageId, action.workflowKey, values,
                    files.uploads(), files.library(), action.instanceType);
        }

        private record Files(Map<String, MultipartFile> uploads, Map<String, LibraryFile> library) {
        }

        private Files files(ToolContext context, String productionId, Map<String, String> references) {
            Map<String, MultipartFile> uploads = new LinkedHashMap<>();
            Map<String, LibraryFile> library = new LinkedHashMap<>();
            references.forEach((name, reference) -> {
                var input = assets.resolve(inputs, context, productionId, reference);
                if (input.upload() != null) {
                    uploads.put(name, input.upload());
                } else {
                    library.put(name, input.library());
                }
            });
            return new Files(uploads, library);
        }
    }
}
