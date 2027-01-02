package com.example.framepost.chat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Iterator;
import java.util.stream.Stream;
import java.util.function.Consumer;

import com.example.framepost.config.OpenAiProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.example.framepost.storage.StorageService;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Component
public class OpenAiClient {

    private static final URI DEFAULT_RESPONSES_URI = URI.create("https://api.openai.com/v1/responses");
    private static final Logger log = LoggerFactory.getLogger(OpenAiClient.class);

    static final String INSTRUCTION_UPDATE_TOOL = "update_instruction_file";
    static final String INSTRUCTION_CREATE_TOOL = "create_instruction_file";
    static final String INSTRUCTION_READ_TOOL = "read_instruction_file";
    private static final int MAX_TOOL_CONTINUATIONS = 5;

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final OpenAiProperties properties;
    private final URI responsesUri;
    private final StorageService storage;

    public OpenAiClient(OpenAiProperties properties) {
        this(properties, DEFAULT_RESPONSES_URI, null);
    }

    @Autowired
    public OpenAiClient(OpenAiProperties properties, StorageService storage) {
        this(properties, DEFAULT_RESPONSES_URI, storage);
    }

    OpenAiClient(OpenAiProperties properties, URI responsesUri) {
        this(properties, responsesUri, null);
    }

    OpenAiClient(OpenAiProperties properties, URI responsesUri, StorageService storage) {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .build();
        this.objectMapper = new ObjectMapper();
        this.properties = properties;
        this.responsesUri = responsesUri;
        this.storage = storage;
    }

    public ChatUsage streamResponse(
            String model,
            String developerInstructions,
            List<ChatMessage> messages,
            boolean offerInstructionTool,
            Consumer<String> onDelta,
            ToolCallHandler onToolCall
    ) {
        java.util.concurrent.atomic.AtomicReference<ChatUsage> progress =
                new java.util.concurrent.atomic.AtomicReference<>(ChatUsage.zero());
        try {
            return streamResponse(model, developerInstructions, messages, offerInstructionTool, onDelta, onToolCall,
                    progress);
        } catch (RuntimeException failure) {
            ChatUsage.attachPartial(failure, progress.get());
            throw failure;
        }
    }

    private ChatUsage streamResponse(
            String model,
            String developerInstructions,
            List<ChatMessage> messages,
            boolean offerInstructionTool,
            Consumer<String> onDelta,
            ToolCallHandler onToolCall,
            java.util.concurrent.atomic.AtomicReference<ChatUsage> progress
    ) {
        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "OpenAI is not configured");
        }

        long startNanos = System.nanoTime();
        log.info("OpenAI chat request started: model={}, messages={}, instructionTool={}",
                model, messages.size(), offerInstructionTool);
        try {
            String previousResponseId = null;
            List<ToolOutput> toolOutputs = List.of();
            ChatUsage usage = ChatUsage.zero();
            for (int continuation = 0; ; continuation++) {
                StreamResult result = stream(
                        model,
                        developerInstructions,
                        messages,
                        offerInstructionTool,
                        previousResponseId,
                        toolOutputs,
                        onDelta
                );
                usage = usage.plus(OpenAiCostCalculator.priceUsage(
                        model, result.usage(), properties.pricing()));
                progress.set(usage);
                if (result.toolCalls().isEmpty()) {
                    log.info("OpenAI chat request completed: model={}, continuations={}, durationMs={}",
                            model, continuation + 1, elapsedMillis(startNanos));
                    return usage;
                }
                if (continuation >= MAX_TOOL_CONTINUATIONS) {
                    throw new OpenAiRequestException("The assistant exceeded the instruction retrieval limit");
                }
                if (result.responseId() == null || result.responseId().isBlank()) {
                    throw new OpenAiRequestException("OpenAI did not identify the response that requested a tool");
                }
                previousResponseId = result.responseId();
                toolOutputs = result.toolCalls().stream()
                        .map(call -> new ToolOutput(call.callId(), onToolCall.handle(call)))
                        .toList();
            }
        } catch (IOException exception) {
            log.error("OpenAI chat request failed: model={}, durationMs={}",
                    model, elapsedMillis(startNanos), exception);
            throw new OpenAiRequestException("Unable to reach OpenAI", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            log.error("OpenAI chat request interrupted: model={}, durationMs={}",
                    model, elapsedMillis(startNanos), exception);
            throw new OpenAiRequestException("OpenAI request was interrupted", exception);
        }
    }

    /** One model response: its raw output items (for replay), tool calls, text and priced usage. */
    public record ModelTurn(List<String> outputItems, List<ToolCall> toolCalls, String text, ChatUsage usage) {
    }

    /**
     * Runs a single model step over a caller-owned transcript. Nothing is stored at OpenAI, so reasoning
     * items are returned encrypted and must be replayed with the rest of the output.
     */
    public ModelTurn completeTurn(String model, ArrayNode input, ArrayNode tools, Consumer<String> onDelta) {
        requireConfigured();
        ObjectNode payload = objectMapper.createObjectNode();
        payload.put("model", model);
        payload.put("stream", true);
        payload.put("store", false);
        payload.putArray("include").add("reasoning.encrypted_content");
        payload.set("input", input);
        if (tools != null && !tools.isEmpty()) {
            payload.set("tools", tools);
        }
        return turn(model, payload, onDelta);
    }

    /** Runs one request whose reply must be JSON matching the schema. Nothing is stored at OpenAI. */
    public ModelTurn completeJson(String model, ArrayNode input, String schemaName, ObjectNode schema) {
        requireConfigured();
        ObjectNode payload = objectMapper.createObjectNode();
        payload.put("model", model);
        payload.put("stream", true);
        payload.put("store", false);
        payload.set("input", input);
        ObjectNode format = payload.putObject("text").putObject("format");
        format.put("type", "json_schema");
        format.put("name", schemaName);
        format.put("strict", true);
        format.set("schema", schema);
        return turn(model, payload, delta -> { });
    }

    private ModelTurn turn(String model, ObjectNode payload, Consumer<String> onDelta) {
        StringBuilder text = new StringBuilder();
        try {
            StreamResult result = send(objectMapper.writeValueAsString(payload), delta -> {
                text.append(delta);
                onDelta.accept(delta);
            });
            return new ModelTurn(result.outputItems(), result.toolCalls(), text.toString(),
                    OpenAiCostCalculator.priceUsage(model, result.usage(), properties.pricing()));
        } catch (IOException exception) {
            throw new OpenAiRequestException("Unable to reach OpenAI", exception, true);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new OpenAiRequestException("OpenAI request was interrupted", exception);
        }
    }

    private void requireConfigured() {
        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "OpenAI is not configured");
        }
    }

    private static long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    private String requestBody(
            String model,
            String developerInstructions,
            List<ChatMessage> messages,
            boolean offerInstructionTool,
            String previousResponseId,
            List<ToolOutput> toolOutputs
    ) {
        ObjectNode payload = objectMapper.createObjectNode();
        payload.put("model", model);
        payload.put("stream", true);
        ArrayNode input = payload.putArray("input");
        if (previousResponseId == null) {
            input.addObject()
                    .put("role", "developer")
                    .put("content", developerInstructions);
            messages.forEach(message -> input.add(inputItem(message)));
        } else {
            payload.put("previous_response_id", previousResponseId);
            for (ToolOutput output : toolOutputs) {
                input.addObject()
                        .put("type", "function_call_output")
                        .put("call_id", output.callId())
                        .put("output", output.output());
            }
        }

        if (offerInstructionTool) {
            ArrayNode tools = payload.putArray("tools");

            ObjectNode readTool = tools.addObject();
            readTool.put("type", "function");
            readTool.put("name", INSTRUCTION_READ_TOOL);
            readTool.put("description", "Read the complete content of a selected instruction file when it is relevant "
                    + "to answering the user. You may only request files from the selected-file catalog.");
            ObjectNode readParams = readTool.putObject("parameters");
            readParams.put("type", "object");
            ObjectNode readProps = readParams.putObject("properties");
            readProps.putObject("file_id").put("type", "string").put("description", "The selected instruction file id");
            readParams.putArray("required").add("file_id");
            readParams.put("additionalProperties", false);

            ObjectNode updateTool = tools.addObject();
            updateTool.put("type", "function");
            updateTool.put("name", INSTRUCTION_UPDATE_TOOL);
            updateTool.put("description", "Propose a replacement for the full content of one selected instruction file. "
                    + "The user must approve it before it is saved.");
            ObjectNode updateParams = updateTool.putObject("parameters");
            updateParams.put("type", "object");
            ObjectNode updateProps = updateParams.putObject("properties");
            updateProps.putObject("file_id").put("type", "string").put("description", "The id of the instruction file");
            updateProps.putObject("content").put("type", "string").put("description", "The complete new file content");
            updateParams.putArray("required").add("file_id").add("content");
            updateParams.put("additionalProperties", false);

            ObjectNode createTool = tools.addObject();
            createTool.put("type", "function");
            createTool.put("name", INSTRUCTION_CREATE_TOOL);
            createTool.put("description", "Create a new instruction file. The user must approve it before it is saved.");
            ObjectNode createParams = createTool.putObject("parameters");
            createParams.put("type", "object");
            ObjectNode createProps = createParams.putObject("properties");
            createProps.putObject("name").put("type", "string").put("description", "The name of the instruction file (1-100 characters)");
            createProps.putObject("content").put("type", "string").put("description", "The complete file content (1-30000 characters)");
            createParams.putArray("required").add("name").add("content");
            createParams.put("additionalProperties", false);
        }

        try {
            return objectMapper.writeValueAsString(payload);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to create OpenAI request", exception);
        }
    }

    /** A stored chat message as a model input item, including its image and PDF attachments. */
    public ObjectNode inputItem(ChatMessage message) {
        ObjectNode item = objectMapper.createObjectNode();
        item.put("role", message.role() == ChatRole.USER ? "user" : "assistant");
        if (message.attachments().isEmpty()) {
            item.put("content", message.content());
            return item;
        }
        ArrayNode content = item.putArray("content");
        if (!message.content().isBlank()) {
            content.addObject().put("type", "input_text").put("text", message.content());
        }
        for (ChatAttachment attachment : message.attachments()) {
            if (storage == null) {
                throw new OpenAiRequestException("Chat attachments are not available");
            }
            if ("application/pdf".equals(attachment.contentType())) {
                content.addObject()
                        .put("type", "input_text")
                        .put("text", "PDF attachment \"" + attachment.name() + "\":\n\n"
                                + extractPdfText(attachment, storage.read(attachment.storageKey())));
            } else {
                String encoded = Base64.getEncoder().encodeToString(storage.read(attachment.storageKey()));
                content.addObject().put("type", "input_image").put("image_url",
                        "data:" + attachment.contentType() + ";base64," + encoded);
            }
        }
        return item;
    }

    private String extractPdfText(ChatAttachment attachment, byte[] bytes) {
        try (PDDocument document = Loader.loadPDF(bytes)) {
            String text = new PDFTextStripper().getText(document).strip();
            if (text.isBlank()) {
                throw new OpenAiRequestException(
                        "No selectable text found in PDF \"" + attachment.name() + "\". Scanned PDFs require OCR.");
            }
            return text;
        } catch (IOException exception) {
            throw new OpenAiRequestException("Unable to extract text from PDF \"" + attachment.name() + "\"", exception);
        }
    }

    private StreamResult stream(
            String model,
            String developerInstructions,
            List<ChatMessage> messages,
            boolean offerInstructionTool,
            String previousResponseId,
            List<ToolOutput> toolOutputs,
            Consumer<String> onDelta
    ) throws IOException, InterruptedException {
        return send(requestBody(model, developerInstructions, messages, offerInstructionTool, previousResponseId,
                toolOutputs), onDelta);
    }

    private StreamResult send(String body, Consumer<String> onDelta) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(responsesUri)
                .timeout(Duration.ofSeconds(properties.requestTimeoutSeconds()))
                .header("Authorization", "Bearer " + properties.apiKey())
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<Stream<String>> response = httpClient.send(request, HttpResponse.BodyHandlers.ofLines());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            log.warn("OpenAI chat request returned an error: status={}", response.statusCode());
            try (Stream<String> lines = response.body()) {
                String error = lines.reduce("", (current, line) -> current + line);
                throw new OpenAiRequestException(providerError(error), null,
                        response.statusCode() == 429 || response.statusCode() >= 500);
            }
        }
        try (Stream<String> lines = response.body()) {
            return consumeEvents(lines, onDelta);
        }
    }

    private StreamResult consumeEvents(Stream<String> lines, Consumer<String> onDelta) {
        StringBuilder data = new StringBuilder();
        StreamResultBuilder result = new StreamResultBuilder();
        Iterator<String> iterator = lines.iterator();
        while (iterator.hasNext()) {
            String line = iterator.next();
            if (line.isEmpty()) {
                consumeEvent(data.toString(), onDelta, result);
                data.setLength(0);
            } else if (line.startsWith("data:")) {
                if (!data.isEmpty()) {
                    data.append('\n');
                }
                data.append(line.substring(5).trim());
            }
        }
        consumeEvent(data.toString(), onDelta, result);
        return result.build();
    }

    private void consumeEvent(String data, Consumer<String> onDelta, StreamResultBuilder result) {
        if (data.isBlank() || "[DONE]".equals(data)) {
            return;
        }

        try {
            JsonNode event = objectMapper.readTree(data);
            String type = event.path("type").asText();
            String responseId = event.path("response").path("id").asText();
            if (!responseId.isBlank()) {
                result.responseId = responseId;
            }
            if ("response.output_text.delta".equals(type)) {
                onDelta.accept(event.path("delta").asText());
            } else if ("response.completed".equals(type)) {
                result.usage = ChatUsage.from(event.path("response").path("usage"));
            } else if ("response.output_item.done".equals(type)) {
                JsonNode item = event.path("item");
                result.outputItems.add(item.toString());
                if ("function_call".equals(item.path("type").asText())) {
                    String callId = item.path("call_id").asText();
                    if (callId.isBlank()) {
                        throw new OpenAiRequestException("OpenAI returned a tool call without a call id");
                    }
                    result.toolCalls.add(
                            new ToolCall(callId, item.path("name").asText(), item.path("arguments").asText()));
                }
            } else if ("error".equals(type) || "response.failed".equals(type)) {
                throw new OpenAiRequestException(providerError(event));
            }
        } catch (IOException exception) {
            throw new OpenAiRequestException("Received an invalid response from OpenAI", exception);
        }
    }

    private String providerError(String body) {
        try {
            return providerError(objectMapper.readTree(body));
        } catch (IOException ignored) {
            return "OpenAI could not complete the request";
        }
    }

    private String providerError(JsonNode response) {
        String message = response.path("error").path("message").asText();
        if (message.isBlank()) {
            message = response.path("message").asText();
        }
        return message.isBlank() ? "OpenAI could not complete the request" : message;
    }

    @FunctionalInterface
    public interface ToolCallHandler {
        String handle(ToolCall call);
    }

    public record ToolCall(String callId, String name, String arguments) {
    }

    private record ToolOutput(String callId, String output) {
    }

    private record StreamResult(String responseId, List<ToolCall> toolCalls, ChatUsage usage,
            List<String> outputItems) {
    }

    private static class StreamResultBuilder {
        private String responseId;
        private final List<ToolCall> toolCalls = new ArrayList<>();
        private final List<String> outputItems = new ArrayList<>();
        private ChatUsage usage = ChatUsage.zero();

        private StreamResult build() {
            return new StreamResult(responseId, List.copyOf(toolCalls), usage, List.copyOf(outputItems));
        }
    }

    public static class OpenAiRequestException extends RuntimeException {

        private final boolean temporary;

        OpenAiRequestException(String message) {
            this(message, null, false);
        }

        OpenAiRequestException(String message, Throwable cause) {
            this(message, cause, false);
        }

        public OpenAiRequestException(String message, Throwable cause, boolean temporary) {
            super(message, cause);
            this.temporary = temporary;
        }

        /** True when the same request may succeed if retried. */
        public boolean temporary() {
            return temporary;
        }
    }
}
