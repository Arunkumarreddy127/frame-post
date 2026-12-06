package com.example.framepost.chat.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.example.framepost.chat.ChatMessage;
import com.example.framepost.chat.ChatRole;
import com.example.framepost.chat.ChatUsage;
import com.example.framepost.chat.OpenAiPricingTestFixture;
import com.example.framepost.config.OpenAiProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

class AgentLoopClientTest {
    
    @Test
    void executesAgentLoopWithToolContinuation() throws Exception {
        // Setup mock HTTP server for OpenAI API
        List<String> apiRequests = new ArrayList<>();
        AtomicInteger callCount = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        
        server.createContext("/responses", exchange -> {
            apiRequests.add(new String(exchange.getRequestBody().readAllBytes()));
            String response = callCount.getAndIncrement() == 0
                    ? sseResponse("tool_call", "search_docs", "{\"query\": \"test\"}")
                    : sseResponse("content_delta", "Result of search", "");
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, 0);
            exchange.getResponseBody().write(response.getBytes());
            exchange.close();
        });
        server.start();
        
        try {
            // Setup agent components
            ToolRegistry registry = new ToolRegistry();
            registry.register(new MockToolDefinition("search_docs", "Search documents"));
            
            List<AgentLoopCallbacks.ToolCallEvent> toolCalls = new ArrayList<>();
            List<String> deltas = new ArrayList<>();
            List<String> errors = new ArrayList<>();
            
            AgentLoopCallbacks callbacks = new AgentLoopCallbacks() {
                @Override public void onThinking(String text) {}
                @Override public void onContentDelta(String text) { deltas.add(text); }
                @Override public void onToolCall(ToolCallEvent event) { toolCalls.add(event); }
                @Override public void onToolResult(ToolResultEvent event) {}
                @Override public void onError(String message) { errors.add(message); }
            };
            
            AgentLoopClient client = new AgentLoopClient(
                    new OpenAiProperties("test-key", List.of("gpt-6-luna"), 10, OpenAiPricingTestFixture.pricing()),
                    URI.create("http://localhost:" + server.getAddress().getPort() + "/responses"),
                    null
            );
            
            List<ChatMessage> context = List.of(
                    new ChatMessage("1", "conv1", ChatRole.USER, "Find something", null, null, null)
            );
            
            ChatUsage usage = client.runAgent(
                    "gpt-6-luna",
                    "You are helpful.",
                    context,
                    registry,
                    new AgentLoopLimits(10, 100_000, 5_000),
                    callbacks,
                    call -> "Search found: test results"
            );
            
            // Verify loop executed
            assertEquals(new ChatUsage(8, 3, 11, 0L, new BigDecimal("0.00023000")), usage);
            assertEquals(1, toolCalls.size(), "Should execute one tool call");
            assertEquals("search_docs", toolCalls.get(0).toolName());
            assertEquals(1, deltas.size(), "Should receive content delta");
            assertTrue(deltas.get(0).contains("Result"), "Delta should contain response");
            assertEquals(0, errors.size(), "Should have no errors");
        } finally {
            server.stop(0);
        }
    }
    
    @Test
    void respectsMaxStepsLimit() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        AtomicInteger stepCount = new AtomicInteger();
        
        server.createContext("/responses", exchange -> {
            stepCount.incrementAndGet();
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, 0);
            // Always return a tool call to trigger continuation
            String response = sseResponse("tool_call", "search_docs", "{}");
            exchange.getResponseBody().write(response.getBytes());
            exchange.close();
        });
        server.start();
        
        try {
            ToolRegistry registry = new ToolRegistry();
            registry.register(new MockToolDefinition("search_docs", "Search"));
            
            AgentLoopCallbacks callbacks = new AgentLoopCallbacks() {
                @Override public void onThinking(String text) {}
                @Override public void onContentDelta(String text) {}
                @Override public void onToolCall(ToolCallEvent event) {}
                @Override public void onToolResult(ToolResultEvent event) {}
                @Override public void onError(String message) {}
            };
            
            AgentLoopClient client = new AgentLoopClient(
                    new OpenAiProperties("test-key", List.of("gpt-6-luna"), 10, OpenAiPricingTestFixture.pricing()),
                    URI.create("http://localhost:" + server.getAddress().getPort() + "/responses"),
                    null
            );
            
            client.runAgent(
                    "gpt-6-luna",
                    "You are helpful.",
                    List.of(),
                    registry,
                    new AgentLoopLimits(3, 100_000, 10_000),
                    callbacks,
                    call -> "result"
            );
            
            // Should stop after max steps, allowing for initial call + 2 continuations
            assertTrue(stepCount.get() <= 3, "Should respect max steps: " + stepCount.get());
        } finally {
            server.stop(0);
        }
    }
    
    private static String sseResponse(String eventType, String name, String arguments) {
        return switch (eventType) {
            case "tool_call" -> """
                data: {"type":"response.output_item.done","response":{"id":"resp-1"},"item":{"type":"function_call","call_id":"call-1","name":"%s","arguments":%s}}

                data: {"type":"response.completed","response":{"id":"resp-1","usage":{"input_tokens":3,"output_tokens":1,"total_tokens":4}}}
                
                data: [DONE]
                
                """.formatted(name, arguments);
            case "content_delta" -> """
                data: {"type":"response.output_text.delta","response":{"id":"resp-1"},"delta":"%s"}

                data: {"type":"response.completed","response":{"id":"resp-1","usage":{"input_tokens":5,"output_tokens":2,"total_tokens":7}}}
                
                data: [DONE]
                
                """.formatted(name);
            default -> "data: [DONE]\n\n";
        };
    }
    
    static class MockToolDefinition implements ToolDefinition {
        private final String id;
        private final String name;
        
        MockToolDefinition(String id, String name) {
            this.id = id;
            this.name = name;
        }
        
        @Override public String id() { return id; }
        @Override public String name() { return name; }
        @Override public String description() { return "Mock tool"; }
        @Override public com.fasterxml.jackson.databind.JsonNode parametersSchema() {
            return new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode();
        }
        @Override public RiskLevel riskLevel() { return RiskLevel.READ; }
    }
}
