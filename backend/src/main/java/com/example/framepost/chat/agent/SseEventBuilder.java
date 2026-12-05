package com.example.framepost.chat.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

public class SseEventBuilder {
    private static final ObjectMapper mapper = new ObjectMapper();
    
    public static String thinkingEvent(String text) {
        return buildEvent("thinking", text);
    }
    
    public static String contentDeltaEvent(String text) {
        return buildEvent("content_delta", text);
    }
    
    public static String toolCallEvent(String callId, String toolName, String arguments) {
        ObjectNode data = mapper.createObjectNode();
        data.put("call_id", callId);
        data.put("tool_name", toolName);
        data.put("arguments", arguments);
        return buildEvent("tool_call", data);
    }
    
    public static String toolResultEvent(String callId, String result) {
        ObjectNode data = mapper.createObjectNode();
        data.put("call_id", callId);
        data.put("result", result);
        return buildEvent("tool_result", data);
    }
    
    public static String errorEvent(String message) {
        return buildEvent("error", message);
    }
    
    private static String buildEvent(String type, Object data) {
        try {
            ObjectNode event = mapper.createObjectNode();
            event.put("type", type);
            if (data instanceof String) {
                event.put("data", (String) data);
            } else {
                event.set("data", (JsonNode) data);
            }
            return "data: " + mapper.writeValueAsString(event) + "\n\n";
        } catch (Exception e) {
            return "data: " + mapper.createObjectNode()
                    .put("type", "error")
                    .put("data", "Failed to serialize event: " + e.getMessage()).toString() + "\n\n";
        }
    }
}
