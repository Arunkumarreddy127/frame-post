package com.example.framepost.agent.context;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.example.framepost.chat.ChatService;
import com.example.framepost.instruction.InstructionFile;
import com.example.framepost.instruction.InstructionFileService;

/** The instruction files offered to the run; their contents are read on demand. */
@Component
public class InstructionContextProvider implements ContextProvider {

    private final InstructionFileService instructions;
    private final ChatService chats;

    public InstructionContextProvider(InstructionFileService instructions, ChatService chats) {
        this.instructions = instructions;
        this.chats = chats;
    }

    @Override
    public int order() {
        return 200;
    }

    @Override
    public Optional<ContextBlock> provide(ContextRequest request) {
        List<InstructionFile> files = instructions.resolveSelected(
                request.run().userId, request.run().pageId, request.run().instructionFileIds);
        return files.isEmpty() ? Optional.empty() : Optional.of(ContextBlock.text(
                "instruction_files", ContextLevel.PAGE, chats.instructionFilesNotice(files)));
    }
}
