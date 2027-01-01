package com.example.framepost.agent;

import java.util.List;
import java.util.Optional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.springframework.stereotype.Component;

@Component
public class AgentToolRegistry {

    static final ObjectMapper JSON = new ObjectMapper();

    private final List<AgentTool> tools;

    public AgentToolRegistry(List<AgentTool> tools) {
        this.tools = tools.stream().sorted(java.util.Comparator.comparing(AgentTool::name)).toList();
    }

    public Optional<AgentTool> find(AgentRun run, String name) {
        return tools.stream().filter(tool -> tool.name().equals(name) && tool.available(run)).findFirst();
    }

    public ArrayNode definitions(AgentRun run) {
        ArrayNode definitions = JSON.createArrayNode();
        tools.stream().filter(tool -> tool.available(run)).forEach(tool -> definitions.addObject()
                .put("type", "function")
                .put("name", tool.name())
                .put("description", tool.description())
                .put("strict", false)
                .set("parameters", tool.parameters()));
        return definitions;
    }

    // Schema helpers

    static ObjectNode object(String... required) {
        ObjectNode schema = JSON.createObjectNode().put("type", "object").put("additionalProperties", false);
        schema.putObject("properties");
        ArrayNode names = schema.putArray("required");
        for (String name : required) {
            names.add(name);
        }
        return schema;
    }

    static ObjectNode property(ObjectNode schema, String name, String type, String description) {
        ObjectNode property = ((ObjectNode) schema.get("properties")).putObject(name).put("type", type);
        if (description != null) {
            property.put("description", description);
        }
        return property;
    }

    static String text(JsonNode arguments, String name) {
        JsonNode value = arguments.path(name);
        return value.isTextual() && !value.asText().isBlank() ? value.asText().trim() : null;
    }

    static String shorten(String value, int length) {
        return value == null || value.length() <= length ? value : value.substring(0, length) + "…";
    }
}
