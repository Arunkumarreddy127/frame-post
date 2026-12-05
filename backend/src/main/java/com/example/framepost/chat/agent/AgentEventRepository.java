package com.example.framepost.chat.agent;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface AgentEventRepository extends MongoRepository<AgentEvent, String> {
    java.util.List<AgentEvent> findByConversationIdOrderByTimestampAsc(String conversationId);
}
