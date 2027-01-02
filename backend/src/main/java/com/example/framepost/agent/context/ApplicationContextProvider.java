package com.example.framepost.agent.context;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import com.example.framepost.chat.ChatService;

/** Global rules, the agent's role and safety rules. Always first and never trimmed. */
@Component
public class ApplicationContextProvider implements ContextProvider {

    private final ChatService chats;
    private final String role;
    private final String version;

    public ApplicationContextProvider(ChatService chats) {
        this.chats = chats;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            StringBuilder text = new StringBuilder();
            for (String module : List.of("agent-role", "agent-shot-direction")) {
                try (var in = new ClassPathResource("prompts/" + module + ".md").getInputStream()) {
                    byte[] bytes = in.readAllBytes();
                    digest.update(bytes);
                    text.append(new String(bytes, StandardCharsets.UTF_8));
                }
            }
            this.role = text.toString();
            this.version = HexFormat.of().formatHex(digest.digest(), 0, 6);
        } catch (IOException exception) {
            throw new UncheckedIOException("Unable to read the agent role prompt", exception);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    String version() {
        return version;
    }

    @Override
    public int order() {
        return 0;
    }

    @Override
    public Optional<ContextBlock> provide(ContextRequest request) {
        String scope = request.run().pageId == null
                ? "Scope: outside any page. Video generation is not available here.\n"
                : "Scope: the current page.\n";
        return Optional.of(ContextBlock.text("application", ContextLevel.APPLICATION,
                chats.globalRulesNotice() + role + scope));
    }
}
