package com.example.framepost.chat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.example.framepost.chat.agent.AgentLoopClient.ToolCall;
import com.example.framepost.instruction.InstructionFile;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

@Component
public class InstructionToolHandler {
    private static final ObjectMapper mapper = new ObjectMapper();
    
    public record ToolCallResult(
            boolean success,
            Map<String, String> output,
            List<ChatService.InstructionFileProposal> proposals
    ) {}
    
    public ToolCallResult handleInstructionTool(
            ToolCall call,
            List<InstructionFile> instructionFiles
    ) {
        List<ChatService.InstructionFileProposal> proposals = new ArrayList<>();
        
        ToolCallResult result;
        if ("read_selected_instruction_file".equals(call.name())) {
            result = handleReadInstructionFile(call, instructionFiles);
        } else if ("propose_instruction_update".equals(call.name())) {
            result = handleUpdateProposal(call, instructionFiles, proposals);
        } else if ("create_instruction_file".equals(call.name())) {
            result = handleCreateProposal(call, proposals);
        } else {
            result = error("Unknown instruction tool: " + call.name());
        }
        
        return result.proposals().isEmpty() && !proposals.isEmpty() 
            ? new ToolCallResult(result.success(), result.output(), proposals)
            : result;
    }
    
    private ToolCallResult handleReadInstructionFile(ToolCall call, List<InstructionFile> instructionFiles) {
        try {
            JsonNode arguments = mapper.readTree(call.arguments());
            String fileId = arguments.path("file_id").asText();
            
            Optional<InstructionFile> file = instructionFiles.stream()
                    .filter(f -> f.id().equals(fileId))
                    .findFirst();
            
            if (file.isEmpty()) {
                return error("The requested instruction file is not selected for this conversation");
            }
            
            InstructionFile f = file.get();
            return success(Map.of(
                    "file_id", f.id(),
                    "name", f.name(),
                    "content", f.content()
            ));
        } catch (IOException exception) {
            return error("The instruction-file request must contain valid JSON");
        }
    }
    
    private ToolCallResult handleUpdateProposal(ToolCall call, List<InstructionFile> instructionFiles, 
                                                 List<ChatService.InstructionFileProposal> proposals) {
        try {
            JsonNode arguments = mapper.readTree(call.arguments());
            String fileId = arguments.path("file_id").asText();
            String proposedContent = arguments.path("proposed_content").asText();
            
            if (proposedContent.isBlank() || proposedContent.length() > 20_000) {
                return error("Proposed content must be between 1 and 20,000 characters");
            }
            
            Optional<InstructionFile> file = instructionFiles.stream()
                    .filter(f -> f.id().equals(fileId))
                    .findFirst();
            
            if (file.isEmpty()) {
                return error("The requested instruction file is not selected for this conversation");
            }
            
            InstructionFile f = file.get();
            ChatService.InstructionProposal proposal = new ChatService.InstructionProposal(
                    f.id(),
                    f.name(),
                    f.content(),
                    proposedContent
            );
            proposals.add(proposal);
            
            return success(Map.of(
                    "status", "proposal_created",
                    "file_id", f.id(),
                    "file_name", f.name()
            ));
        } catch (IOException exception) {
            return error("Failed to parse update proposal: " + exception.getMessage());
        }
    }
    
    private ToolCallResult handleCreateProposal(ToolCall call, List<ChatService.InstructionFileProposal> proposals) {
        try {
            JsonNode arguments = mapper.readTree(call.arguments());
            String name = arguments.path("file_name").asText();
            String content = arguments.path("content").asText();
            
            if (name.isBlank() || name.length() > 100) {
                return error("File name must be between 1 and 100 characters");
            }
            if (content.isBlank() || content.length() > 20_000) {
                return error("Content must be between 1 and 20,000 characters");
            }
            
            ChatService.InstructionCreationProposal proposal = new ChatService.InstructionCreationProposal(name, content);
            proposals.add(proposal);
            
            return success(Map.of(
                    "status", "creation_proposal_created",
                    "file_name", name
            ));
        } catch (IOException exception) {
            return error("Failed to parse creation proposal: " + exception.getMessage());
        }
    }
    
    private ToolCallResult success(Map<String, String> output) {
        return new ToolCallResult(true, output, List.of());
    }
    
    private ToolCallResult error(String message) {
        return new ToolCallResult(false, Map.of("error", message), List.of());
    }
}
