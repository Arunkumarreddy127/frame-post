package com.example.framepost.script;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import com.example.framepost.chat.ChatMessageStatus;
import com.example.framepost.chat.ChatRole;

/** One turn of the brainstorm conversation attached to a creation's script. */
@Document("creation_script_messages")
public record ScriptMessage(
        @Id String id,
        String creationId,
        ChatRole role,
        String content,
        ScriptMode mode,
        String model,
        ChatMessageStatus status,
        Instant createdAt
) {
}
