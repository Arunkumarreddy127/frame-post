package com.example.framepost.agent;

import static com.example.framepost.agent.AgentToolRegistry.object;
import static com.example.framepost.agent.AgentToolRegistry.property;
import static com.example.framepost.agent.AgentToolRegistry.text;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.asset.Asset;
import com.example.framepost.asset.AssetAttributes;
import com.example.framepost.asset.AssetLinkService;
import com.example.framepost.asset.AssetRequirement;
import com.example.framepost.asset.AssetService;
import com.example.framepost.page.Page;
import com.example.framepost.page.PageService;
import com.example.framepost.production.Production;
import com.example.framepost.production.ProductionService;

/** Looking up and linking assets. New or changed assets are only proposed, and the user saves them. */
public final class AssetTools {

    private AssetTools() {
    }

    /** An image the model is given back; only its storage key is kept in the transcript. */
    public record ImageOutput(String storageKey) {
    }

    private abstract static class PageTool implements AgentTool {

        @Override
        public boolean available(AgentRun run) {
            return run.pageId != null;
        }
    }

    @Component
    public static class GetContext extends PageTool {

        private final PageService pages;
        private final ProductionService productions;
        private final AssetLinkService links;

        public GetContext(PageService pages, ProductionService productions, AssetLinkService links) {
            this.pages = pages;
            this.productions = productions;
            this.links = links;
        }

        @Override
        public String name() {
            return "get_context";
        }

        @Override
        public String description() {
            return "Read the full stored creative direction of the page, the brief of the open production and "
                    + "the assets they use. Pass production_id to read another production of this page.";
        }

        @Override
        public ObjectNode parameters() {
            ObjectNode schema = object();
            property(schema, "production_id", "string", null);
            return schema;
        }

        @Override
        public String label(JsonNode arguments) {
            return "Reading context";
        }

        @Override
        public ToolResult execute(ToolContext context, JsonNode arguments) {
            String pageId = context.run().pageId;
            String productionId = text(arguments, "production_id") != null
                    ? text(arguments, "production_id") : context.run().productionId;
            Page page = pages.get(context.user(), pageId);
            Map<String, Object> result = new LinkedHashMap<>();
            if (page.styleBible() != null) {
                result.put("creativeDirection", page.styleBible());
            }
            if (productionId != null) {
                Production production = productions.load(context.user(), pageId, productionId);
                Map<String, Object> details = new LinkedHashMap<>();
                details.put("id", production.id());
                details.put("name", production.name());
                details.put("status", production.status().name());
                put(details, "goal", production.goal());
                put(details, "brief", production.brief());
                put(details, "description", production.description());
                details.put("styleOverride", production.styleOverride());
                result.put("production", details);
            }
            result.put("assets", links.effective(context.user(), pageId, productionId).stream()
                    .map(AssetTools::linked).toList());
            return ToolResult.done(result);
        }
    }

    @Component
    public static class ListAssets extends PageTool {

        private final AssetService assets;

        public ListAssets(AssetService assets) {
            this.assets = assets;
        }

        @Override
        public String name() {
            return "list_assets";
        }

        @Override
        public String description() {
            return "List the assets of this page and of the open production.";
        }

        @Override
        public ObjectNode parameters() {
            return object();
        }

        @Override
        public String label(JsonNode arguments) {
            return "Listing assets";
        }

        @Override
        public ToolResult execute(ToolContext context, JsonNode arguments) {
            AgentRun run = context.run();
            return ToolResult.done(Map.of("assets",
                    assets.entities(context.user(), run.pageId, run.productionId).stream()
                            .map(asset -> Map.of("id", asset.id(), "type", asset.type().name(),
                                    "name", asset.name(), "scope", asset.scope().name(),
                                    "images", asset.references().size()))
                            .toList()));
        }
    }

    @Component
    public static class GetAsset extends PageTool {

        private final AssetService assets;

        public GetAsset(AssetService assets) {
            this.assets = assets;
        }

        @Override
        public String name() {
            return "get_asset";
        }

        @Override
        public String description() {
            return "Read one asset: description, typed fields, variants and reference images.";
        }

        @Override
        public ObjectNode parameters() {
            ObjectNode schema = object("asset_id");
            property(schema, "asset_id", "string", null);
            return schema;
        }

        @Override
        public String label(JsonNode arguments) {
            return "Reading an asset";
        }

        @Override
        public ToolResult execute(ToolContext context, JsonNode arguments) {
            return ToolResult.done(details(visible(assets, context, text(arguments, "asset_id"))));
        }
    }

    @Component
    public static class ViewAssetReference extends PageTool {

        private final AssetService assets;

        public ViewAssetReference(AssetService assets) {
            this.assets = assets;
        }

        @Override
        public String name() {
            return "view_asset_reference";
        }

        @Override
        public String description() {
            return "Look at a reference image of an asset. Without reference_id, its main image.";
        }

        @Override
        public ObjectNode parameters() {
            ObjectNode schema = object("asset_id");
            property(schema, "asset_id", "string", null);
            property(schema, "reference_id", "string", null);
            return schema;
        }

        @Override
        public String label(JsonNode arguments) {
            return "Looking at a reference image";
        }

        @Override
        public ToolResult execute(ToolContext context, JsonNode arguments) {
            Asset asset = visible(assets, context, text(arguments, "asset_id"));
            String referenceId = text(arguments, "reference_id");
            Asset.Reference reference = (referenceId == null ? asset.primaryReference()
                    : asset.references().stream().filter(item -> item.id().equals(referenceId)).findFirst())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "The asset has no such reference image"));
            return ToolResult.done(new ImageOutput(reference.storageKey()));
        }
    }

    @Component
    public static class LinkAsset extends PageTool {

        private final AssetLinkService links;

        public LinkAsset(AssetLinkService links) {
            this.links = links;
        }

        @Override
        public String name() {
            return "link_asset";
        }

        @Override
        public String description() {
            return "Record that the open production, or the whole page, uses an asset. This applies at once. "
                    + "Leave asset_id out to record an asset that is still needed, and give its type. Set "
                    + "excluded to leave a page asset out of the open production.";
        }

        @Override
        public ObjectNode parameters() {
            ObjectNode schema = object();
            property(schema, "asset_id", "string", null);
            property(schema, "requirement_id", "string", "To fill or change an existing requirement");
            ObjectNode type = property(schema, "type", "string", null);
            var types = type.putArray("enum");
            for (Asset.Type value : Asset.Type.values()) {
                types.add(value.name());
            }
            property(schema, "role", "string", null);
            property(schema, "variant_id", "string", null);
            property(schema, "notes", "string", null);
            ObjectNode level = property(schema, "level", "string", "Default: the open production, if any");
            level.putArray("enum").add("production").add("page");
            property(schema, "excluded", "boolean", null);
            return schema;
        }

        @Override
        public String label(JsonNode arguments) {
            return "Linking an asset";
        }

        @Override
        public ToolResult execute(ToolContext context, JsonNode arguments) {
            AgentRun run = context.run();
            String productionId = "page".equals(text(arguments, "level")) ? null : run.productionId;
            String type = text(arguments, "type");
            Asset.Type assetType;
            try {
                assetType = type == null ? null : Asset.Type.valueOf(type);
            } catch (IllegalArgumentException exception) {
                throw invalid("Unknown asset type");
            }
            AssetRequirement saved = links.link(context.user(), run.pageId, productionId,
                    new AssetLinkService.LinkRequest(text(arguments, "requirement_id"),
                            text(arguments, "asset_id"), assetType, text(arguments, "role"),
                            text(arguments, "variant_id"), text(arguments, "notes"),
                            arguments.path("excluded").asBoolean(false)));
            return ToolResult.done(Map.of("status", "linked", "requirement_id", saved.id(),
                    "level", productionId == null ? "page" : "production"));
        }
    }

    @Component
    public static class ProposeAsset extends PageTool {

        private final AssetService assets;
        private final AgentStore store;
        private final AgentEventStream events;

        public ProposeAsset(AssetService assets, AgentStore store, AgentEventStream events) {
            this.assets = assets;
            this.store = store;
            this.events = events;
        }

        @Override
        public String name() {
            return "propose_asset";
        }

        @Override
        public String description() {
            return "Propose a new asset, or a change to one when asset_id is given. Nothing is saved until "
                    + "the user saves it.";
        }

        @Override
        public ObjectNode parameters() {
            ObjectNode schema = object("type", "name", "description", "reason");
            ObjectNode type = property(schema, "type", "string", null);
            var types = type.putArray("enum");
            for (Asset.Type value : Asset.Type.values()) {
                types.add(value.name());
            }
            property(schema, "name", "string", "At most 80 characters");
            property(schema, "description", "string",
                    "The text used in generation prompts: only what stays the same every time");
            property(schema, "reason", "string", "One sentence shown to the user");
            property(schema, "asset_id", "string", null);
            List<String> keys = new ArrayList<>();
            for (Asset.Type value : Asset.Type.values()) {
                keys.add(value.name() + ": " + String.join(", ", AssetAttributes.keys(value)));
            }
            property(schema, "attributes", "string",
                    "One \"field: value\" per line. Fields by type: " + String.join("; ", keys));
            return schema;
        }

        @Override
        public String label(JsonNode arguments) {
            return "Proposing an asset";
        }

        @Override
        public ToolResult execute(ToolContext context, JsonNode arguments) {
            Asset.Type type;
            try {
                type = Asset.Type.valueOf(String.valueOf(text(arguments, "type")));
            } catch (IllegalArgumentException exception) {
                throw invalid("Unknown asset type");
            }
            String name = text(arguments, "name");
            String description = text(arguments, "description");
            if (name == null || name.length() > 80 || description == null || description.length() > 1500) {
                throw invalid("A name of at most 80 and a description of at most 1500 characters are required");
            }
            Map<String, String> proposal = new LinkedHashMap<>();
            proposal.put("kind", "asset");
            String assetId = text(arguments, "asset_id");
            if (assetId != null) {
                Asset existing = visible(assets, context, assetId);
                proposal.put("assetId", existing.id());
                proposal.put("before", existing.promptDescription());
            }
            proposal.put("assetType", type.name());
            proposal.put("name", name);
            proposal.put("after", description);
            proposal.put("attributes", attributes(type, arguments.path("attributes").asText("")));
            proposal.put("reason", text(arguments, "reason"));
            proposal.values().removeIf(entry -> entry == null);
            InstructionTools.propose(store, events, context, proposal);
            return ToolResult.done(Map.of("status", "proposal_created"));
        }

        /** Keeps only the lines naming a field this type has. */
        private static String attributes(Asset.Type type, String text) {
            List<String> lines = new ArrayList<>();
            for (String line : text.split("\\R")) {
                int colon = line.indexOf(':');
                if (colon > 0 && AssetAttributes.keys(type).contains(line.substring(0, colon).trim())
                        && !line.substring(colon + 1).isBlank()) {
                    String value = line.substring(colon + 1).trim();
                    lines.add(line.substring(0, colon).trim() + ": " + value.substring(0,
                            Math.min(value.length(), 500)));
                }
            }
            return lines.isEmpty() ? null : String.join("\n", lines);
        }
    }

    private static Asset visible(AssetService assets, AgentTool.ToolContext context, String assetId) {
        Asset asset = assets.entity(context.user(), context.run().pageId, String.valueOf(assetId));
        if (!asset.visibleIn(context.run().productionId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Asset not found");
        }
        return asset;
    }

    private static Map<String, Object> details(Asset asset) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("id", asset.id());
        details.put("type", asset.type().name());
        details.put("name", asset.name());
        details.put("description", asset.promptDescription());
        details.put("attributes", asset.attributes());
        details.put("variants", asset.variants());
        details.put("references", asset.references().stream().map(reference -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", reference.id());
            item.put("primary", reference.primary());
            put(item, "variantId", reference.variantId());
            return item;
        }).toList());
        return details;
    }

    private static Map<String, Object> linked(AssetLinkService.Linked linked) {
        AssetRequirement requirement = linked.requirement();
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("requirement_id", requirement.id());
        item.put("type", requirement.type().name());
        item.put("status", linked.status().name());
        item.put("excluded", requirement.excluded());
        put(item, "role", requirement.role());
        put(item, "notes", requirement.notes());
        put(item, "variant_id", requirement.variantId());
        if (linked.asset() != null) {
            item.put("asset_id", linked.asset().id());
            item.put("name", linked.asset().name());
        }
        return item;
    }

    private static void put(Map<String, Object> target, String key, Object value) {
        if (value != null) {
            target.put(key, value);
        }
    }

    private static ResponseStatusException invalid(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
