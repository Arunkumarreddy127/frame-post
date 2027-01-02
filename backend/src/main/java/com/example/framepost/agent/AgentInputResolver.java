package com.example.framepost.agent;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.auth.User;
import com.example.framepost.chat.ChatAttachment;
import com.example.framepost.chat.ChatMessage;
import com.example.framepost.chat.ChatMessageRepository;
import com.example.framepost.generation.LibraryFile;
import com.example.framepost.generation.LibraryFileResolver;
import com.example.framepost.storage.StorageService;
import com.example.framepost.storage.StoredUpload;

/**
 * Turns an input reference from the model into a file the run's user may use: either an attachment of the
 * run's conversation ({@code attachment:<messageId>:<index>}) or a Library file key.
 */
@Component
public class AgentInputResolver {

    static final String ATTACHMENT_PREFIX = "attachment:";

    /** Exactly one of the two is set. An attachment is copied; a Library file is used by reference. */
    public record Input(MultipartFile upload, LibraryFile library) {
    }

    private final ChatMessageRepository messages;
    private final StorageService storage;
    private final LibraryFileResolver libraryFiles;

    public AgentInputResolver(ChatMessageRepository messages, StorageService storage, LibraryFileResolver libraryFiles) {
        this.messages = messages;
        this.storage = storage;
        this.libraryFiles = libraryFiles;
    }

    public Input resolve(AgentRun run, User user, String reference) {
        if (reference == null || !reference.startsWith(ATTACHMENT_PREFIX)) {
            return new Input(null, libraryFiles.resolve(user, run.pageId, reference));
        }
        String[] parts = reference.substring(ATTACHMENT_PREFIX.length()).split(":");
        if (parts.length != 2 || !parts[1].matches("\\d{1,3}")) {
            throw notFound();
        }
        ChatMessage message = messages.findById(parts[0])
                .filter(found -> run.conversationId.equals(found.conversationId()))
                .orElseThrow(AgentInputResolver::notFound);
        int index = Integer.parseInt(parts[1]);
        if (index >= message.attachments().size()) {
            throw notFound();
        }
        ChatAttachment attachment = message.attachments().get(index);
        return new Input(new StoredUpload(attachment.name(), attachment.contentType(),
                storage.read(attachment.storageKey())), null);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Input file not found");
    }
}
