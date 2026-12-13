package com.example.framepost.chat.agent;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.example.framepost.chat.ChatMessage;
import com.example.framepost.chat.ChatRole;
import com.example.framepost.chat.ChatUsage;
import com.example.framepost.chat.OpenAiCostCalculator;
import com.example.framepost.config.OpenAiProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.example.framepost.storage.StorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class AgentLoopClient {

    private static final Logger log = LoggerFactory.getLogger(AgentLoopClient.class);
    
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final OpenAiProperties properties;
    private final URI responsesUri;
    private final StorageService storage;
    
    public AgentLoopClient(OpenAiProperties properties, StorageService storage) {
        this(properties, URI.create("https://api.openai.com/v1/responses"), storage);
    }
    
    protected AgentLoopClient(OpenAiProperties properties, URI responsesUri, StorageService storage) {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .build();
        this.objectMapper = new ObjectMapper();
        this.properties = properties;
        this.responsesUri = responsesUri;
        this.storage = storage;
    }
    
    public ChatUsage runAgent(
            String model,
            String developerInstructions,
            List<ChatMessage> messages,
            ToolRegistry toolRegistry,
            AgentLoopLimits limits,
            AgentLoopCallbacks callbacks,
            AgentToolHandler toolHandler
    ) {
        java.util.concurrent.atomic.AtomicReference<ChatUsage> progress =
                new java.util.concurrent.atomic.AtomicReference<>(ChatUsage.zero());
        try {
            return runAgent(model, developerInstructions, messages, toolRegistry, limits, callbacks, toolHandler,
                    progress);
        } catch (RuntimeException failure) {
            ChatUsage.attachPartial(failure, progress.get());
            throw failure;
        }
    }

    private ChatUsage runAgent(
            String model,
            String developerInstructions,
            List<ChatMessage> messages,
            ToolRegistry toolRegistry,
            AgentLoopLimits limits,
            AgentLoopCallbacks callbacks,
            AgentToolHandler toolHandler,
            java.util.concurrent.atomic.AtomicReference<ChatUsage> progress
    ) {
        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "OpenAI is not configured");
        }
        
        ChatUsage usage = ChatUsage.zero();
        long startNanos = System.nanoTime();
        log.info("Agent request started: model={}, messages={}, maxSteps={}, timeoutMs={}",
                model, messages.size(), limits.maxSteps(), limits.timeoutMillis());
        try {
            Instant startTime = Instant.now();
            String previousResponseId = null;
            List<ToolOutput> toolOutputs = new ArrayList<>();
            int stepCount = 0;
            
            while (stepCount < limits.maxSteps()) {
                if (System.currentTimeMillis() - startTime.toEpochMilli() > limits.timeoutMillis()) {
                    callbacks.onError("Agent loop timeout exceeded");
                    return usage;
                }
                
                StreamResult result = streamWithCallbacks(
                        model,
                        developerInstructions,
                        messages,
                        toolRegistry,
                        previousResponseId,
                        toolOutputs,
                        callbacks
                );
                usage = usage.plus(OpenAiCostCalculator.priceUsage(
                        model, result.usage(), properties.pricing()));
                progress.set(usage);
                
                if (result.toolCalls().isEmpty()) {
                    log.info("Agent request completed: model={}, steps={}, durationMs={}",
                            model, stepCount + 1, elapsedMillis(startNanos));
                    return usage;
                }
                
                if (result.responseId() == null || result.responseId().isBlank()) {
                    throw new AgentLoopException("OpenAI did not identify the response that requested a tool");
                }
                
                previousResponseId = result.responseId();
                toolOutputs.clear();
                
                for (ToolCall call : result.toolCalls()) {
                    try {
                        String output = toolHandler.handle(call);
                        callbacks.onToolResult(new AgentLoopCallbacks.ToolResultEvent(call.callId(), output));
                        toolOutputs.add(new ToolOutput(call.callId(), output));
                    } catch (Exception e) {
                        String errorMsg = "Tool error: " + e.getMessage();
                        callbacks.onToolResult(new AgentLoopCallbacks.ToolResultEvent(call.callId(), errorMsg));
                        toolOutputs.add(new ToolOutput(call.callId(), errorMsg));
                    }
                }
                
                stepCount++;
            }
            
            if (stepCount >= limits.maxSteps()) {
                callbacks.onError("Agent loop exceeded maximum steps: " + limits.maxSteps());
            }
            log.warn("Agent request stopped at maximum steps: model={}, steps={}, durationMs={}",
                    model, stepCount, elapsedMillis(startNanos));
            return usage;
        } catch (IOException exception) {
            log.error("Agent request failed reaching OpenAI: model={}, durationMs={}",
                    model, elapsedMillis(startNanos), exception);
            callbacks.onError("Unable to reach OpenAI: " + exception.getMessage());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            log.error("Agent request interrupted: model={}, durationMs={}",
                    model, elapsedMillis(startNanos), exception);
            callbacks.onError("OpenAI request was interrupted");
        }
        return usage;
    }

    private static long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
    
    private StreamResult streamWithCallbacks(
            String model,
            String developerInstructions,
            List<ChatMessage> messages,
            ToolRegistry toolRegistry,
            String previousResponseId,
            List<ToolOutput> toolOutputs,
            AgentLoopCallbacks callbacks
    ) throws IOException, InterruptedException {
        HttpRequest request = buildRequest(
                model,
                developerInstructions,
                messages,
                toolRegistry,
                previousResponseId,
                toolOutputs
        );
        
        HttpResponse<Stream<String>> response = httpClient.send(request, HttpResponse.BodyHandlers.ofLines());
        
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            log.warn("Agent request returned an error: status={}", response.statusCode());
            try (Stream<String> lines = response.body()) {
                String body = lines.reduce("", (current, line) -> current + line);
                throw new AgentLoopException(parseError(body));
            }
        }
        
        try (Stream<String> lines = response.body()) {
            return consumeStream(lines, callbacks);
        }
    }
    
    private HttpRequest buildRequest(
            String model,
            String developerInstructions,
            List<ChatMessage> messages,
            ToolRegistry toolRegistry,
            String previousResponseId,
            List<ToolOutput> toolOutputs
    ) {
        String body = buildRequestBody(
                model,
                developerInstructions,
                messages,
                toolRegistry,
                previousResponseId,
                toolOutputs
        );
        
        return HttpRequest.newBuilder(responsesUri)
                .timeout(Duration.ofSeconds(properties.requestTimeoutSeconds()))
                .header("Authorization", "Bearer " + properties.apiKey())
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
    }
    
    private String buildRequestBody(
            String model,
            String developerInstructions,
            List<ChatMessage> messages,
            ToolRegistry toolRegistry,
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
            
            for (ChatMessage message : messages) {
                ObjectNode item = input.addObject();
                item.put("role", message.role() == ChatRole.USER ? "user" : "assistant");
                item.put("content", message.content());
            }
        } else {
            payload.put("previous_response_id", previousResponseId);
            for (ToolOutput output : toolOutputs) {
                input.addObject()
                        .put("type", "function_call_output")
                        .put("call_id", output.callId())
                        .put("output", output.output());
            }
        }
        
        // Add available tools
        ArrayNode tools = payload.putArray("tools");
        for (ToolDefinition tool : toolRegistry.all().values()) {
            ObjectNode toolObj = tools.addObject();
            toolObj.put("type", "function");
            toolObj.put("name", tool.name());
            toolObj.put("description", tool.description());
            toolObj.set("parameters", tool.parametersSchema());
        }
        
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (Exception e) {
            throw new AgentLoopException("Failed to serialize request: " + e.getMessage(), e);
        }
    }
    
    private StreamResult consumeStream(Stream<String> lines, AgentLoopCallbacks callbacks) {
        StreamResultBuilder result = new StreamResultBuilder();
        StringBuilder data = new StringBuilder();
        
        lines.forEach(line -> {
            if (line.isEmpty()) {
                consumeEvent(data.toString(), callbacks, result);
                data.setLength(0);
            } else if (line.startsWith("data:")) {
                if (!data.isEmpty()) {
                    data.append('\n');
                }
                data.append(line.substring(5).trim());
            }
        });
        
        consumeEvent(data.toString(), callbacks, result);
        return result.build();
    }
    
    private void consumeEvent(String data, AgentLoopCallbacks callbacks, StreamResultBuilder result) {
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
                callbacks.onContentDelta(event.path("delta").asText());
            } else if ("response.completed".equals(type)) {
                result.usage = ChatUsage.from(event.path("response").path("usage"));
            } else if ("response.output_item.done".equals(type)
                    && "function_call".equals(event.path("item").path("type").asText())) {
                JsonNode item = event.path("item");
                String callId = item.path("call_id").asText();
                if (callId.isBlank()) {
                    throw new AgentLoopException("OpenAI returned a tool call without a call id");
                }
                String toolName = item.path("name").asText();
                callbacks.onToolCall(new AgentLoopCallbacks.ToolCallEvent(callId, toolName, item.path("arguments").asText()));
                result.toolCalls.add(new ToolCall(callId, toolName, item.path("arguments").asText()));
            } else if ("error".equals(type) || "response.failed".equals(type)) {
                throw new AgentLoopException(parseError(event));
            }
        } catch (Exception exception) {
            if (exception instanceof AgentLoopException) {
                throw (AgentLoopException) exception;
            }
            throw new AgentLoopException("Failed to parse OpenAI response: " + exception.getMessage(), exception);
        }
    }
    
    private String parseError(String body) {
        try {
            return parseError(objectMapper.readTree(body));
        } catch (Exception ignored) {
            return "OpenAI could not complete the request";
        }
    }
    
    private String parseError(JsonNode response) {
        String message = response.path("error").path("message").asText();
        if (message.isBlank()) {
            message = response.path("message").asText();
        }
        return message.isBlank() ? "OpenAI could not complete the request" : message;
    }
    
    @FunctionalInterface
    public interface AgentToolHandler {
        String handle(ToolCall call) throws Exception;
    }
    
    public record ToolCall(String callId, String name, String arguments) {}
    
    private record ToolOutput(String callId, String output) {}
    
    private record StreamResult(String responseId, List<ToolCall> toolCalls, ChatUsage usage) {}
    
    private static class StreamResultBuilder {
        private String responseId;
        private final List<ToolCall> toolCalls = new ArrayList<>();
        private ChatUsage usage = ChatUsage.zero();
        
        private StreamResult build() {
            return new StreamResult(responseId, List.copyOf(toolCalls), usage);
        }
    }
    
    public static class AgentLoopException extends RuntimeException {
        public AgentLoopException(String message) {
            super(message);
        }
        
        public AgentLoopException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
