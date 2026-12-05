package com.example.framepost.chat.agent;

import java.util.HashMap;
import java.util.Map;

public class ToolRegistry {
    private final Map<String, ToolDefinition> tools = new HashMap<>();
    
    public void register(ToolDefinition tool) {
        tools.put(tool.id(), tool);
    }
    
    public ToolDefinition lookup(String toolId) {
        ToolDefinition tool = tools.get(toolId);
        if (tool == null) {
            throw new IllegalArgumentException("Unknown tool: " + toolId);
        }
        return tool;
    }
    
    public Map<String, ToolDefinition> all() {
        return Map.copyOf(tools);
    }
}
