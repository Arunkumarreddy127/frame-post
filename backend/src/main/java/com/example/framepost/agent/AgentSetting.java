package com.example.framepost.agent;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** An admin override of one run limit, keyed by limit name. */
@Document("agent_settings")
public record AgentSetting(@Id String key, long value, String updatedBy, Instant updatedAt) {
}
