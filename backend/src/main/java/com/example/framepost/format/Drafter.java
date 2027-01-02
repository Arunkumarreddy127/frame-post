package com.example.framepost.format;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.auth.User;
import com.example.framepost.billing.ChatBillingService;
import com.example.framepost.chat.ChatUsage;
import com.example.framepost.chat.OpenAiClient;
import com.example.framepost.config.OpenAiProperties;

/** Server-side drafting calls with structured output, charged like chat usage. */
@Component
public class Drafter {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final OpenAiClient client;
    private final ChatBillingService billing;
    private final String model;

    public Drafter(OpenAiClient client, ChatBillingService billing, OpenAiProperties properties,
            @Value("${framepost.direction.model:}") String model) {
        this.client = client;
        this.billing = billing;
        this.model = model.isBlank() ? properties.allowedModels().getFirst() : model;
    }

    /**
     * @param prompt  name of a role prompt under {@code prompts/}
     * @param data    user-authored context, sent as data
     * @param images  data URLs of screenshots
     */
    public JsonNode draft(User user, String pageId, String prompt, Object data, List<String> images,
            ObjectNode schema) {
        billing.requireCredits(user.id());
        ArrayNode input = JSON.createArrayNode();
        input.addObject().put("role", "developer").put("content", read("prompts/" + prompt + ".md"));
        ArrayNode content = input.addObject().put("role", "user").putArray("content");
        content.addObject().put("type", "input_text").put("text", write(data));
        images.forEach(url -> content.addObject().put("type", "input_image").put("image_url", url));

        OpenAiClient.ModelTurn turn;
        try {
            turn = client.completeJson(model, input, prompt.replace('-', '_'), schema);
        } catch (OpenAiClient.OpenAiRequestException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, exception.getMessage(), exception);
        }
        ChatUsage usage = turn.usage();
        billing.charge(user.id(), "direction:" + pageId, model, usage, usage.costUsd());
        try {
            return JSON.readTree(turn.text());
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "OpenAI returned an unreadable draft");
        }
    }

    public static ObjectNode string() {
        return JSON.createObjectNode().put("type", "string");
    }

    public static ObjectNode type(String type) {
        return JSON.createObjectNode().put("type", type);
    }

    public static ObjectNode array(ObjectNode items) {
        ObjectNode node = JSON.createObjectNode().put("type", "array");
        node.set("items", items);
        return node;
    }

    /** A strict object: every property is required and no others are allowed. */
    public static ObjectNode object(Object... namesAndSchemas) {
        ObjectNode node = JSON.createObjectNode().put("type", "object").put("additionalProperties", false);
        ObjectNode properties = node.putObject("properties");
        ArrayNode required = node.putArray("required");
        for (int index = 0; index < namesAndSchemas.length; index += 2) {
            String name = (String) namesAndSchemas[index];
            properties.set(name, (ObjectNode) namesAndSchemas[index + 1]);
            required.add(name);
        }
        return node;
    }

    private static String write(Object data) {
        try {
            return JSON.writeValueAsString(data);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static String read(String path) {
        try (var input = new ClassPathResource(path).getInputStream()) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new UncheckedIOException("Unable to read " + path, exception);
        }
    }
}
