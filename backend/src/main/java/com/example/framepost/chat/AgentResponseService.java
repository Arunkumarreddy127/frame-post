package com.example.framepost.chat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.example.framepost.chat.agent.AgentEventRepository;
import com.example.framepost.chat.agent.AgentLoopCallbacks;
import com.example.framepost.chat.agent.AgentLoopClient;
import com.example.framepost.chat.agent.AgentLoopLimits;
import com.example.framepost.chat.agent.ToolRegistry;
import com.example.framepost.chat.agent.AgentEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
public class AgentResponseService {
    private final ChatMessageRepository messages;
    private final ChatConversationRepository conversations;
    private final AgentEventRepository agentEvents;
    private final AgentLoopClient agentLoopClient;
    private final ObjectMapper mapper = new ObjectMapper();
    
    public AgentResponseService(
            ChatMessageRepository messages,
            ChatConversationRepository conversations,
            AgentEventRepository agentEvents,
            AgentLoopClient agentLoopClient
    ) {
        this.messages = messages;
        this.conversations = conversations;
        this.agentEvents = agentEvents;
        this.agentLoopClient = agentLoopClient;
    }
    
    public void streamAgentResponse(
            SseEmitter emitter,
            ChatConversation conversation,
            String developerInstructions,
            List<ChatMessage> context,
            String model,
            ToolRegistry toolRegistry,
            AgentLoopLimits limits,
            AgentLoopClient.AgentToolHandler toolHandler,
            String retryMessageId
    ) {
        Thread worker = Thread.ofVirtual()
                .name("agent-stream-" + conversation.id())
                .unstarted(() -> executeAgentLoop(
                        emitter,
                        conversation,
                        developerInstructions,
                        context,
                        model,
                        toolRegistry,
                        limits,
                        toolHandler,
                        retryMessageId
                ));
        
        Runnable cancel = () -> {
            if (worker.isAlive()) {
                worker.interrupt();
            }
        };
        
        emitter.onCompletion(cancel);
        emitter.onTimeout(cancel);
        emitter.onError(ignored -> cancel.run());
        worker.start();
    }
    
    private void executeAgentLoop(
            SseEmitter emitter,
            ChatConversation conversation,
            String developerInstructions,
            List<ChatMessage> context,
            String model,
            ToolRegistry toolRegistry,
            AgentLoopLimits limits,
            AgentLoopClient.AgentToolHandler toolHandler,
            String retryMessageId
    ) {
        StringBuilder reply = new StringBuilder();
        List<String> agentEventIds = new ArrayList<>();
        
        try {
            AgentLoopCallbacks callbacks = new AgentLoopCallbacks() {
                @Override
                public void onThinking(String text) {
                    AgentEvent event = agentEvents.save(AgentEvent.thinking(conversation.id(), text));
                    agentEventIds.add(event.id());
                    send(emitter, "thinking", text);
                }
                
                @Override
                public void onContentDelta(String text) {
                    reply.append(text);
                    AgentEvent event = agentEvents.save(AgentEvent.contentDelta(conversation.id(), text));
                    agentEventIds.add(event.id());
                    send(emitter, "delta", Map.of("text", text));
                }
                
                @Override
                public void onToolCall(ToolCallEvent event) {
                    AgentEvent dbEvent = agentEvents.save(
                            AgentEvent.toolCall(conversation.id(), event.callId(), event.toolName(), event.arguments())
                    );
                    agentEventIds.add(dbEvent.id());
                    send(emitter, "tool_call", Map.of(
                            "call_id", event.callId(),
                            "tool_name", event.toolName(),
                            "arguments", event.arguments()
                    ));
                }
                
                @Override
                public void onToolResult(ToolResultEvent event) {
                    AgentEvent dbEvent = agentEvents.save(
                            AgentEvent.toolResult(conversation.id(), event.callId(), event.result())
                    );
                    agentEventIds.add(dbEvent.id());
                    send(emitter, "tool_result", Map.of(
                            "call_id", event.callId(),
                            "result", event.result()
                    ));
                }
                
                @Override
                public void onError(String message) {
                    AgentEvent event = agentEvents.save(AgentEvent.error(conversation.id(), message));
                    agentEventIds.add(event.id());
                    send(emitter, "error", Map.of("message", message));
                }
            };
            
            ChatUsage usage = agentLoopClient.runAgent(
                    model, developerInstructions, context, toolRegistry, limits, callbacks, toolHandler);
            
            if (reply.isEmpty()) {
                throw new AgentLoopClient.AgentLoopException("Agent returned empty response");
            }

            ChatMessage assistantMessage = messages.save(new ChatMessage(
                    null,
                    conversation.id(),
                    ChatRole.ASSISTANT,
                    reply.toString(),
                    model,
                    ChatMessageStatus.COMPLETED,
                    Instant.now()
            ));
            
            if (retryMessageId != null) {
                messages.deleteById(retryMessageId);
            }
            
            ChatConversation updated = conversations.save(
                    conversation.addUsage(usage, model, Instant.now())
            );
            
            send(emitter, "usage", updated.tokenUsage().asSseData());
            send(emitter, "complete", Map.of(
                    "message_id", assistantMessage.id(),
                    "agent_event_ids", agentEventIds
            ));
            emitter.complete();
        } catch (Exception exception) {
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
            
            if (retryMessageId == null) {
                messages.save(new ChatMessage(
                        null,
                        conversation.id(),
                        ChatRole.ASSISTANT,
                        "Unable to complete the response.",
                        model,
                        ChatMessageStatus.FAILED,
                        Instant.now()
                ));
            } else {
                ChatMessage retryMessage = messages.findById(retryMessageId).orElseThrow();
                messages.save(new ChatMessage(
                        retryMessage.id(),
                        retryMessage.conversationId(),
                        ChatRole.ASSISTANT,
                        "Unable to complete the response.",
                        model,
                        ChatMessageStatus.FAILED,
                        retryMessage.createdAt(),
                        retryMessage.attachments()
                ));
            }
            
            send(emitter, "error", Map.of("message", exception.getMessage()));
            emitter.complete();
        }
    }
    
    private void send(SseEmitter emitter, String eventName, Object data) {
        try {
            String json = mapper.writeValueAsString(Map.of("type", eventName, "data", data));
            emitter.send(SseEmitter.event().name(eventName).data(json).build());
        } catch (Exception e) {
            try {
                emitter.send(SseEmitter.event().name("error").data("{\"message\":\"" + e.getMessage() + "\"}").build());
            } catch (Exception ignored) {}
        }
    }
}
