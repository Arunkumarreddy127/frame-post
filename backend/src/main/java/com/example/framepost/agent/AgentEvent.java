package com.example.framepost.agent;

import java.time.Instant;
import java.util.Map;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("agent_events")
public record AgentEvent(
        @Id String id,
        String runId,
        long sequence,
        String type,
        Map<String, Object> data,
        Instant createdAt,
        Instant expireAt
) {
}
