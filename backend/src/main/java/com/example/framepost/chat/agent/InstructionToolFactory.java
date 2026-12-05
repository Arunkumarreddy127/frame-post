package com.example.framepost.chat.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

public class InstructionToolFactory {
    private static final ObjectMapper mapper = new ObjectMapper();
    
    public static final String READ_INSTRUCTION_TOOL_ID = "read_instruction";
    public static final String UPDATE_INSTRUCTION_TOOL_ID = "update_instruction";
    public static final String CREATE_INSTRUCTION_TOOL_ID = "create_instruction";
    
    public static ToolDefinition readInstructionTool() {
        return new InstructionToolImpl(
                READ_INSTRUCTION_TOOL_ID,
                "read_selected_instruction_file",
                "Read the complete content of a selected instruction file when it is relevant to answering the user. " +
                "You may only request files from the selected-file catalog.",
                buildReadSchema(),
                ToolDefinition.RiskLevel.READ
        );
    }
    
    public static ToolDefinition updateInstructionTool() {
        return new InstructionToolImpl(
                UPDATE_INSTRUCTION_TOOL_ID,
                "propose_instruction_update",
                "Propose changes to an existing instruction file. The changes will be presented to the user for review. " +
                "Only use this tool when you have concrete improvements to suggest.",
                buildUpdateSchema(),
                ToolDefinition.RiskLevel.WRITE
        );
    }
    
    public static ToolDefinition createInstructionTool() {
        return new InstructionToolImpl(
                CREATE_INSTRUCTION_TOOL_ID,
                "create_instruction_file",
                "Create a new instruction file. The file will be presented to the user for review before saving.",
                buildCreateSchema(),
                ToolDefinition.RiskLevel.WRITE
        );
    }
    
    private static JsonNode buildReadSchema() {
        ObjectNode params = mapper.createObjectNode();
        params.put("type", "object");
        
        ObjectNode props = params.putObject("properties");
        props.putObject("file_id")
                .put("type", "string")
                .put("description", "The selected instruction file id");
        
        params.putArray("required").add("file_id");
        params.put("additionalProperties", false);
        
        return params;
    }
    
    private static JsonNode buildUpdateSchema() {
        ObjectNode params = mapper.createObjectNode();
        params.put("type", "object");
        
        ObjectNode props = params.putObject("properties");
        props.putObject("file_id")
                .put("type", "string")
                .put("description", "The file id to update");
        props.putObject("proposed_content")
                .put("type", "string")
                .put("description", "The complete updated file content");
        
        params.putArray("required").add("file_id").add("proposed_content");
        params.put("additionalProperties", false);
        
        return params;
    }
    
    private static JsonNode buildCreateSchema() {
        ObjectNode params = mapper.createObjectNode();
        params.put("type", "object");
        
        ObjectNode props = params.putObject("properties");
        props.putObject("file_name")
                .put("type", "string")
                .put("description", "Name for the new instruction file (without extension)");
        props.putObject("content")
                .put("type", "string")
                .put("description", "The complete content of the new instruction file");
        
        params.putArray("required").add("file_name").add("content");
        params.put("additionalProperties", false);
        
        return params;
    }
    
    private record InstructionToolImpl(
            String id,
            String name,
            String description,
            JsonNode parametersSchema,
            RiskLevel riskLevel
    ) implements ToolDefinition {}
}
