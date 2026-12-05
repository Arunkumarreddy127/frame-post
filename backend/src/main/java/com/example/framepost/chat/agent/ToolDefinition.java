package com.example.framepost.chat.agent;

import com.fasterxml.jackson.databind.JsonNode;

public interface ToolDefinition {
    String id();
    
    String name();
    
    String description();
    
    JsonNode parametersSchema();
    
    RiskLevel riskLevel();
    
    enum RiskLevel {
        READ,
        WRITE,
        DESTRUCTIVE
    }
}
