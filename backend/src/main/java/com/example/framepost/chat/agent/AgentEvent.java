package com.example.framepost.chat.agent;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("agent_events")
@CompoundIndex(name = "conversation_timestamp", def = "{'conversationId': 1, 'timestamp': 1}")
public record AgentEvent(
        @Id String id,
        String conversationId,
        EventType type,
        String content,
        String toolCallId,
        String toolName,
        String toolArguments,
        String toolResult,
        Instant timestamp
) {
    public enum EventType {
        THINKING,
        TOOL_CALL,
        TOOL_RESULT,
        CONTENT_DELTA,
        ERROR
    }
    
    public static AgentEvent thinking(String conversationId, String content) {
        return new AgentEvent(null, conversationId, EventType.THINKING, content, null, null, null, null, Instant.now());
    }
    
    public static AgentEvent toolCall(String conversationId, String toolCallId, String toolName, String toolArguments) {
        return new AgentEvent(null, conversationId, EventType.TOOL_CALL, null, toolCallId, toolName, toolArguments, null, Instant.now());
    }
    
    public static AgentEvent toolResult(String conversationId, String toolCallId, String result) {
        return new AgentEvent(null, conversationId, EventType.TOOL_RESULT, null, toolCallId, null, null, result, Instant.now());
    }
    
    public static AgentEvent contentDelta(String conversationId, String content) {
        return new AgentEvent(null, conversationId, EventType.CONTENT_DELTA, content, null, null, null, null, Instant.now());
    }
    
    public static AgentEvent error(String conversationId, String errorMessage) {
        return new AgentEvent(null, conversationId, EventType.ERROR, errorMessage, null, null, null, null, Instant.now());
    }
}
