package com.example.framepost.chat;

import com.example.framepost.chat.agent.AgentLoopClient;
import com.example.framepost.config.OpenAiProperties;
import com.example.framepost.storage.StorageService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ChatConfiguration {
    
    @Bean
    public AgentLoopClient agentLoopClient(OpenAiProperties properties, StorageService storage) {
        return new AgentLoopClient(properties, storage);
    }
}
