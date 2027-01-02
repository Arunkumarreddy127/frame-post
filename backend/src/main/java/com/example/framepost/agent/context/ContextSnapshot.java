package com.example.framepost.agent.context;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/** What one model call was given: block names, versions and sizes, never their content. */
@Document("agent_context_snapshots")
public record ContextSnapshot(
        @Id String id,
        String userId,
        @Indexed String pageId,
        String runId,
        String rolePromptVersion,
        List<Block> blocks,
        List<String> dropped,
        Instant createdAt
) {

    public record Block(String name, ContextLevel level, int tokens, Map<String, Long> versions) {
    }
}
