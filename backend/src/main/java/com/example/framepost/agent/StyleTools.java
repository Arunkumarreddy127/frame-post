package com.example.framepost.agent;

import static com.example.framepost.agent.AgentToolRegistry.object;
import static com.example.framepost.agent.AgentToolRegistry.property;
import static com.example.framepost.agent.AgentToolRegistry.text;

import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.format.DirectionService;
import com.example.framepost.format.StyleBible;

/** Changes to the page's creative direction are only proposed, and the user applies them. */
public final class StyleTools {

    private static final int MAX_VALUE = 1500;

    private StyleTools() {
    }

    @Component
    public static class ProposeStyleChange implements AgentTool {

        private final DirectionService directions;
        private final AgentStore store;
        private final AgentEventStream events;

        public ProposeStyleChange(DirectionService directions, AgentStore store, AgentEventStream events) {
            this.directions = directions;
            this.store = store;
            this.events = events;
        }

        @Override
        public String name() {
            return "propose_style_change";
        }

        @Override
        public String description() {
            return "Propose a new value for one field of the page's creative direction. "
                    + "Nothing changes until the user applies it.";
        }

        @Override
        public ObjectNode parameters() {
            ObjectNode schema = object("field", "value", "reason");
            ObjectNode field = property(schema, "field", "string", null);
            DirectionService.FIELDS.stream().sorted().forEach(field.putArray("enum")::add);
            property(schema, "value", "string",
                    "The complete new value. For never and always, one item per line");
            property(schema, "reason", "string", "One sentence shown to the user");
            return schema;
        }

        @Override
        public boolean available(AgentRun run) {
            return run.pageId != null;
        }

        @Override
        public String label(JsonNode arguments) {
            return "Proposing a direction change";
        }

        @Override
        public ToolResult execute(ToolContext context, JsonNode arguments) {
            String field = text(arguments, "field");
            String value = text(arguments, "value");
            if (field == null || !DirectionService.FIELDS.contains(field)) {
                throw invalid("Unknown direction field");
            }
            if (value == null || value.length() > MAX_VALUE) {
                throw invalid("Value is required and must be at most " + MAX_VALUE + " characters");
            }
            StyleBible card = directions.get(context.user(), context.run().pageId);
            Map<String, String> proposal = new LinkedHashMap<>();
            proposal.put("kind", "style");
            proposal.put("field", field);
            proposal.put("before", current(card, field));
            proposal.put("after", value);
            proposal.put("reason", text(arguments, "reason"));
            proposal.put("locked", String.valueOf(card.lockedFields().contains(field)));
            proposal.values().removeIf(entry -> entry == null);
            InstructionTools.propose(store, events, context, proposal);
            return ToolResult.done(Map.of("status", "proposal_created"));
        }
    }

    private static String current(StyleBible card, String field) {
        return switch (field) {
            case "look" -> card.look();
            case "motion" -> card.motion();
            case "tone" -> card.tone();
            case "never" -> String.join("\n", card.never());
            case "aspectRatio" -> card.aspectRatio();
            case "audience" -> card.audience();
            case "palette" -> card.palette();
            default -> String.join("\n", card.always());
        };
    }

    private static ResponseStatusException invalid(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
