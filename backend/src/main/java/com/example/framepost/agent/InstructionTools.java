package com.example.framepost.agent;

import static com.example.framepost.agent.AgentToolRegistry.object;
import static com.example.framepost.agent.AgentToolRegistry.property;
import static com.example.framepost.agent.AgentToolRegistry.shorten;
import static com.example.framepost.agent.AgentToolRegistry.text;

import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.instruction.InstructionFile;
import com.example.framepost.instruction.InstructionFileService;

/** Instruction files can be read; changes are only proposed, and the user applies them. */
public final class InstructionTools {

    private static final int MAX_NAME = 100;
    private static final int MAX_CONTENT = 20_000;

    private InstructionTools() {
    }

    private static ResponseStatusException invalid(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }

    private static InstructionFile file(InstructionFileService files, AgentRun run, String id) {
        return files.resolveSelected(run.userId, run.pageId, run.instructionFileIds).stream()
                .filter(candidate -> candidate.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "The instruction file is not available in this conversation"));
    }

    private static String content(JsonNode arguments) {
        String content = arguments.path("content").asText();
        if (content.isBlank() || content.length() > MAX_CONTENT) {
            throw invalid("Content is required and must be at most " + MAX_CONTENT + " characters");
        }
        return content;
    }

    private static void propose(AgentStore store, AgentEventStream events, AgentTool.ToolContext context,
            Map<String, String> proposal) {
        proposal.put("callId", context.callId());
        AgentRun run = context.run();
        // Only the first attempt of a call adds its proposal.
        boolean added = store.updateWhere(new Query(Criteria.where("_id").is(run.id)
                        .and("proposals.callId").ne(context.callId())),
                new Update().push("proposals", proposal));
        if (added) {
            events.publish(run.id, "instruction_proposal", Map.copyOf(proposal));
        }
    }

    @Component
    public static class ReadInstructionFile implements AgentTool {

        private final InstructionFileService files;

        public ReadInstructionFile(InstructionFileService files) {
            this.files = files;
        }

        @Override
        public String name() {
            return "read_instruction_file";
        }

        @Override
        public String description() {
            return "Read the complete content of an instruction file.";
        }

        @Override
        public ObjectNode parameters() {
            ObjectNode schema = object("file_id");
            property(schema, "file_id", "string", null);
            return schema;
        }

        @Override
        public boolean available(AgentRun run) {
            return !run.instructionFileIds.isEmpty();
        }

        @Override
        public String label(JsonNode arguments) {
            return "Reading instructions";
        }

        @Override
        public ToolResult execute(ToolContext context, JsonNode arguments) {
            InstructionFile file = file(files, context.run(), text(arguments, "file_id"));
            return ToolResult.done(Map.of("file_id", file.id(), "name", file.name(), "content", file.content()));
        }
    }

    @Component
    public static class UpdateInstructionFile implements AgentTool {

        private final InstructionFileService files;
        private final AgentStore store;
        private final AgentEventStream events;

        public UpdateInstructionFile(InstructionFileService files, AgentStore store, AgentEventStream events) {
            this.files = files;
            this.store = store;
            this.events = events;
        }

        @Override
        public String name() {
            return "update_instruction_file";
        }

        @Override
        public String description() {
            return "Propose new content for an instruction file. Nothing changes until the user applies it.";
        }

        @Override
        public ObjectNode parameters() {
            ObjectNode schema = object("file_id", "content");
            property(schema, "file_id", "string", null);
            property(schema, "content", "string", "The complete new content");
            return schema;
        }

        @Override
        public boolean available(AgentRun run) {
            return !run.instructionFileIds.isEmpty();
        }

        @Override
        public String label(JsonNode arguments) {
            return "Proposing an instruction change";
        }

        @Override
        public ToolResult execute(ToolContext context, JsonNode arguments) {
            InstructionFile file = file(files, context.run(), text(arguments, "file_id"));
            Map<String, String> proposal = new LinkedHashMap<>();
            proposal.put("fileId", file.id());
            proposal.put("fileName", file.name());
            proposal.put("currentContent", file.content());
            proposal.put("proposedContent", content(arguments));
            propose(store, events, context, proposal);
            return ToolResult.done(Map.of("status", "proposal_created"));
        }
    }

    @Component
    public static class CreateInstructionFile implements AgentTool {

        private final AgentStore store;
        private final AgentEventStream events;

        public CreateInstructionFile(AgentStore store, AgentEventStream events) {
            this.store = store;
            this.events = events;
        }

        @Override
        public String name() {
            return "create_instruction_file";
        }

        @Override
        public String description() {
            return "Propose a new instruction file. Nothing is created until the user applies it.";
        }

        @Override
        public ObjectNode parameters() {
            ObjectNode schema = object("name", "content");
            property(schema, "name", "string", "At most " + MAX_NAME + " characters");
            property(schema, "content", "string", null);
            return schema;
        }

        @Override
        public String label(JsonNode arguments) {
            return "Proposing instruction file " + shorten(text(arguments, "name"), 60);
        }

        @Override
        public ToolResult execute(ToolContext context, JsonNode arguments) {
            String name = text(arguments, "name");
            if (name == null || name.length() > MAX_NAME) {
                throw invalid("Name is required and must be at most " + MAX_NAME + " characters");
            }
            Map<String, String> proposal = new LinkedHashMap<>();
            proposal.put("name", name);
            proposal.put("content", content(arguments));
            propose(store, events, context, proposal);
            return ToolResult.done(Map.of("status", "proposal_created"));
        }
    }
}
