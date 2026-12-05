package com.example.framepost.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;

import com.example.framepost.auth.User;
import com.example.framepost.chat.agent.AgentLoopClient;
import com.example.framepost.instruction.InstructionFile;
import org.junit.jupiter.api.Test;

class InstructionToolHandlerTest {
    
    private final InstructionToolHandler handler = new InstructionToolHandler();
    private final User user = new User("user-id", "framepost", "hash", Instant.now());
    
    @Test
    void readsSelectedInstructionFile() {
        InstructionFile file = new InstructionFile(
                "file-id", user.id(), null, "tone-guide", "Be professional and concise.", 
                Instant.now(), Instant.now());
        
        AgentLoopClient.ToolCall call = new AgentLoopClient.ToolCall(
                "call-1", "read_selected_instruction_file", "{\"file_id\": \"file-id\"}"
        );
        
        InstructionToolHandler.ToolCallResult result = handler.handleInstructionTool(
                call, List.of(file));
        
        assertTrue(result.success());
        assertEquals("file-id", result.output().get("file_id"));
        assertEquals("tone-guide", result.output().get("name"));
        assertEquals("Be professional and concise.", result.output().get("content"));
        assertTrue(result.proposals().isEmpty());
    }
    
    @Test
    void proposesInstructionUpdate() {
        InstructionFile file = new InstructionFile(
                "file-id", user.id(), null, "tone-guide", "Be brief.", 
                Instant.now(), Instant.now());
        
        AgentLoopClient.ToolCall call = new AgentLoopClient.ToolCall(
                "call-1", "propose_instruction_update", 
                "{\"file_id\": \"file-id\", \"proposed_content\": \"Be very professional.\"}"
        );
        
        InstructionToolHandler.ToolCallResult result = handler.handleInstructionTool(
                call, List.of(file));
        
        assertTrue(result.success());
        assertEquals(1, result.proposals().size());
        ChatService.InstructionProposal proposal = 
                (ChatService.InstructionProposal) result.proposals().get(0);
        assertEquals("file-id", proposal.fileId());
        assertEquals("Be brief.", proposal.currentContent());
        assertEquals("Be very professional.", proposal.proposedContent());
    }
    
    @Test
    void proposesNewInstructionFile() {
        AgentLoopClient.ToolCall call = new AgentLoopClient.ToolCall(
                "call-1", "create_instruction_file",
                "{\"file_name\": \"output-format\", \"content\": \"Always return JSON.\"}"
        );
        
        InstructionToolHandler.ToolCallResult result = handler.handleInstructionTool(
                call, List.of());
        
        assertTrue(result.success());
        assertEquals(1, result.proposals().size());
        ChatService.InstructionCreationProposal proposal = 
                (ChatService.InstructionCreationProposal) result.proposals().get(0);
        assertEquals("output-format", proposal.name());
        assertEquals("Always return JSON.", proposal.content());
    }
    
    @Test
    void rejectsReadOfNonselectedFile() {
        AgentLoopClient.ToolCall call = new AgentLoopClient.ToolCall(
                "call-1", "read_selected_instruction_file", "{\"file_id\": \"missing-id\"}"
        );
        
        InstructionToolHandler.ToolCallResult result = handler.handleInstructionTool(
                call, List.of());
        
        assertFalse(result.success());
        assertTrue(result.output().containsKey("error"));
    }
    
    @Test
    void rejectsInvalidProposalContent() {
        AgentLoopClient.ToolCall call = new AgentLoopClient.ToolCall(
                "call-1", "create_instruction_file",
                "{\"file_name\": \"\", \"content\": \"test\"}"
        );
        
        InstructionToolHandler.ToolCallResult result = handler.handleInstructionTool(
                call, List.of());
        
        assertFalse(result.success());
        assertTrue(result.output().containsKey("error"));
    }
}
