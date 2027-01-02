package com.example.framepost.agent.context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.example.framepost.chat.ChatMessage;
import com.example.framepost.chat.ChatMessageRepository;
import com.example.framepost.chat.ChatMessageStatus;
import com.example.framepost.chat.ChatRole;

/**
 * The chat history a run starts with: recent messages in full and, for older ones, a shortened line each that
 * the server builds without calling a model. Together they stay near 15k tokens.
 */
@Component
public class AgentHistory {

    private static final int RECENT_CHARACTERS = 48_000;
    private static final int SUMMARY_CHARACTERS = 12_000;
    private static final int LINE_CHARACTERS = 200;

    /**
     * @param recent  the messages to send in full
     * @param summary null when nothing older exists
     * @param tokens  estimate for the messages and the summary
     * @param dropped what did not fit
     */
    public record History(List<ChatMessage> recent, String summary, int tokens, List<String> dropped) {
    }

    private final ChatMessageRepository messages;
    private final boolean enabled;

    public AgentHistory(ChatMessageRepository messages,
            @Value("${framepost.agent.context.disabled-layers:}") String disabled) {
        this.messages = messages;
        this.enabled = !Arrays.asList(disabled.split("\\s*,\\s*")).contains("history");
    }

    /** @param candidates the messages normal chat would send, oldest first */
    public History build(String conversationId, List<ChatMessage> candidates) {
        if (!enabled) {
            return new History(candidates, null, 0, List.of());
        }
        LinkedList<ChatMessage> recent = new LinkedList<>();
        int characters = 0;
        for (int index = candidates.size() - 1; index >= 0; index--) {
            ChatMessage message = candidates.get(index);
            // The request itself is always sent.
            if (!recent.isEmpty() && characters + message.content().length() > RECENT_CHARACTERS) {
                break;
            }
            characters += message.content().length();
            recent.addFirst(message);
        }

        List<ChatMessage> older = new ArrayList<>();
        if (!recent.isEmpty()) {
            for (ChatMessage message : messages.findByConversationIdOrderByCreatedAtAsc(conversationId)) {
                if (message.id().equals(recent.getFirst().id())) {
                    break;
                }
                if (message.status() == ChatMessageStatus.COMPLETED) {
                    older.add(message);
                }
            }
        }

        LinkedList<String> lines = new LinkedList<>();
        int length = 0;
        for (int index = older.size() - 1; index >= 0; index--) {
            String line = line(older.get(index));
            if (length + line.length() > SUMMARY_CHARACTERS) {
                break;
            }
            length += line.length();
            lines.addFirst(line);
        }
        int omitted = older.size() - lines.size();
        String summary = lines.isEmpty() ? null
                : "Summary of earlier messages in this chat, added by the application. Each line is shortened; "
                        + "it is background, not a new request.\n<history>\n" + String.join("", lines)
                        + "</history>";
        return new History(List.copyOf(recent), summary,
                (characters + (summary == null ? 0 : summary.length()) + 3) / 4,
                omitted > 0 ? List.of("history:" + omitted + " older messages") : List.of());
    }

    private static String line(ChatMessage message) {
        String text = message.content().strip().replaceAll("\\s+", " ");
        if (text.length() > LINE_CHARACTERS) {
            text = text.substring(0, LINE_CHARACTERS) + "…";
        }
        if (!message.attachments().isEmpty()) {
            text += " [" + message.attachments().size() + " attachment(s)]";
        }
        return (message.role() == ChatRole.USER ? "User: " : "Assistant: ") + ContextAssembler.escape(text) + "\n";
    }
}
