package com.example.framepost.agent;

import static com.example.framepost.agent.AgentToolRegistry.object;
import static com.example.framepost.agent.AgentToolRegistry.property;
import static com.example.framepost.agent.AgentToolRegistry.shorten;
import static com.example.framepost.agent.AgentToolRegistry.text;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.chat.ChatFocus;
import com.example.framepost.chat.ChatService;
import com.example.framepost.generation.GenerationResponse;
import com.example.framepost.production.ProductionService;
import com.example.framepost.production.ProductionService.ProductionRequest;
import com.example.framepost.production.ProductionService.ProductionResponse;

public final class ProductionTools {

    private ProductionTools() {
    }

    private static Map<String, Object> summary(ProductionResponse production) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("production_id", production.id());
        summary.put("name", production.name());
        summary.put("description", production.description());
        summary.put("item_count", production.itemCount());
        return summary;
    }

    static Map<String, Object> summary(GenerationResponse generation) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("generation_id", generation.id());
        summary.put("workflow_key", generation.workflowKey());
        summary.put("media_type", generation.mediaType());
        summary.put("status", generation.status());
        summary.put("error", generation.error());
        summary.put("credits", generation.actualCredits());
        Map<String, String> inputs = new LinkedHashMap<>();
        if (generation.inputs() != null) {
            generation.inputs().forEach((name, value) -> inputs.put(name, shorten(value, 500)));
        }
        summary.put("inputs", inputs);
        summary.put("output_file_keys", generation.outputs().stream().map(file -> file.key()).toList());
        return summary;
    }

    static String productionId(AgentRun run, JsonNode arguments) {
        String requested = text(arguments, "production_id");
        return requested != null ? requested : run.productionId;
    }

    @Component
    public static class ListProductions implements AgentTool {

        private final ProductionService productions;

        public ListProductions(ProductionService productions) {
            this.productions = productions;
        }

        @Override
        public String name() {
            return "list_productions";
        }

        @Override
        public String description() {
            return "List the productions in this scope, newest first.";
        }

        @Override
        public ObjectNode parameters() {
            return object();
        }

        @Override
        public String label(JsonNode arguments) {
            return "Looking up productions";
        }

        @Override
        public ToolResult execute(ToolContext context, JsonNode arguments) {
            return ToolResult.done(Map.of("productions", productions.list(context.user(), context.run().pageId)
                    .stream().limit(50).map(ProductionTools::summary).toList()));
        }
    }

    @Component
    public static class GetProduction implements AgentTool {

        private final ProductionService productions;

        public GetProduction(ProductionService productions) {
            this.productions = productions;
        }

        @Override
        public String name() {
            return "get_production";
        }

        @Override
        public String description() {
            return "Read a production and its items. Defaults to the open production.";
        }

        @Override
        public ObjectNode parameters() {
            ObjectNode schema = object();
            property(schema, "production_id", "string", null);
            return schema;
        }

        @Override
        public String label(JsonNode arguments) {
            return "Reading the production";
        }

        @Override
        public ToolResult execute(ToolContext context, JsonNode arguments) {
            String id = productionId(context.run(), arguments);
            if (id == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No production is open");
            }
            Map<String, Object> result =
                    summary(productions.get(context.user(), context.run().pageId, id));
            result.put("items", productions.listItems(context.user(), context.run().pageId, id).stream()
                    .map(item -> summary(item.generation())).toList());
            return ToolResult.done(result);
        }
    }

    @Component
    public static class CreateProduction implements AgentTool {

        private final ProductionService productions;
        private final AgentStore store;
        private final AgentEventStream events;
        private final ChatService chats;

        public CreateProduction(ProductionService productions, AgentStore store, AgentEventStream events,
                ChatService chats) {
            this.productions = productions;
            this.store = store;
            this.events = events;
            this.chats = chats;
        }

        @Override
        public String name() {
            return "create_production";
        }

        @Override
        public String description() {
            return "Create a production to group generated items, and make it the open production.";
        }

        @Override
        public ObjectNode parameters() {
            ObjectNode schema = object("name");
            property(schema, "name", "string", "At most 120 characters");
            property(schema, "description", "string", "At most 2000 characters");
            return schema;
        }

        @Override
        public String label(JsonNode arguments) {
            return "Creating production " + shorten(text(arguments, "name"), 60);
        }

        @Override
        public ToolResult execute(ToolContext context, JsonNode arguments) {
            // The id comes from the tool call, so running the call again returns the same production.
            String id = UUID.nameUUIDFromBytes((context.run().id + ":" + context.callId())
                    .getBytes(StandardCharsets.UTF_8)).toString();
            ProductionResponse created = productions.create(context.user(), context.run().pageId,
                    new ProductionRequest(text(arguments, "name"), text(arguments, "description")), id);
            store.updateOwned(context.run().id, context.run().leaseOwner,
                    new Update().set("productionId", created.id()));
            chats.saveFocus(context.run().conversationId, ChatFocus.production(created.id()));
            events.publish(context.run().id, "production_updated", Map.of("productionId", created.id()));
            return ToolResult.done(summary(created));
        }
    }

    @Component
    public static class AddToProduction implements AgentTool {

        private final ProductionService productions;
        private final AgentEventStream events;

        public AddToProduction(ProductionService productions, AgentEventStream events) {
            this.productions = productions;
            this.events = events;
        }

        @Override
        public String name() {
            return "add_to_production";
        }

        @Override
        public String description() {
            return "Add an existing generation to a production. Defaults to the open production.";
        }

        @Override
        public ObjectNode parameters() {
            ObjectNode schema = object("generation_id");
            property(schema, "generation_id", "string", null);
            property(schema, "production_id", "string", null);
            return schema;
        }

        @Override
        public String label(JsonNode arguments) {
            return "Adding an item to the production";
        }

        @Override
        public ToolResult execute(ToolContext context, JsonNode arguments) {
            String id = productionId(context.run(), arguments);
            if (id == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No production is open");
            }
            addIfMissing(productions, context, id, text(arguments, "generation_id"));
            events.publish(context.run().id, "production_updated", Map.of("productionId", id));
            return ToolResult.done(Map.of("status", "added", "production_id", id));
        }
    }

    static void addIfMissing(ProductionService productions, AgentTool.ToolContext context, String productionId,
            String generationId) {
        try {
            productions.addItem(context.user(), context.run().pageId, productionId, generationId);
        } catch (ResponseStatusException exception) {
            if (exception.getStatusCode() != HttpStatus.CONFLICT) {
                throw exception;
            }
        }
    }
}
