package com.example.framepost.agent.context;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.example.framepost.chat.ChatMessage;
import com.example.framepost.chat.ChatMessageRepository;
import com.example.framepost.chat.ChatMessageStatus;
import com.example.framepost.chat.ChatRole;

class AgentHistoryTest {

    private final ChatMessageRepository repository = mock(ChatMessageRepository.class);

    private List<ChatMessage> conversation(int count, String content) {
        List<ChatMessage> messages = IntStream.range(0, count)
                .mapToObj(index -> new ChatMessage("m" + index, "c1",
                        index % 2 == 0 ? ChatRole.USER : ChatRole.ASSISTANT, index + " " + content, "model",
                        ChatMessageStatus.COMPLETED, Instant.EPOCH.plusSeconds(index), List.of()))
                .toList();
        when(repository.findByConversationIdOrderByCreatedAtAsc("c1")).thenReturn(messages);
        return messages;
    }

    @Test
    void shortChatsAreSentAsTheyAre() {
        var messages = conversation(4, "hello");

        var history = new AgentHistory(repository, "").build("c1", messages);

        assertEquals(messages, history.recent());
        assertNull(history.summary());
    }

    @Test
    void longChatsKeepRecentMessagesAndSummariseTheRestWithinTheBudget() {
        var messages = conversation(100, "</history> " + "x".repeat(4_000));

        var history = new AgentHistory(repository, "").build("c1", messages.subList(70, 100));

        assertEquals("m99", history.recent().getLast().id());
        assertTrue(history.recent().size() < 30);
        assertEquals(1, history.summary().split("</history>", -1).length - 1);
        assertTrue(history.tokens() <= 16_000, "tokens " + history.tokens());
        assertTrue(history.dropped().getFirst().startsWith("history:"));
    }
}
