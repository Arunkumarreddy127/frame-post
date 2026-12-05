package com.example.framepost.chat.agent;

import java.util.function.Consumer;

public interface AgentLoopCallbacks {
    void onThinking(String text);
    
    void onContentDelta(String text);
    
    void onToolCall(ToolCallEvent event);
    
    void onToolResult(ToolResultEvent event);
    
    void onError(String message);
    
    record ToolCallEvent(String callId, String toolName, String arguments) {}
    
    record ToolResultEvent(String callId, String result) {}
}
