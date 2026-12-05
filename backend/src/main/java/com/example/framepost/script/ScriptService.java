package com.example.framepost.script;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.example.framepost.auth.User;
import com.example.framepost.chat.ChatAttachment;
import com.example.framepost.chat.ChatMessage;
import com.example.framepost.chat.ChatMessageStatus;
import com.example.framepost.chat.ChatRole;
import com.example.framepost.chat.OpenAiClient;
import com.example.framepost.config.OpenAiProperties;
import com.example.framepost.creation.CreationService;
import com.example.framepost.creation.CreationService.CreationItemResponse;
import com.example.framepost.generation.MediaItemResponse;
import com.example.framepost.script.ScriptContextProvider.AssetEntry;
import com.example.framepost.script.ScriptContextProvider.Idea;

/** Script text, its versions, the brainstorm conversation, and asset notes for one creation. */
@Service
public class ScriptService {

    static final int MAX_CONTENT_LENGTH = 200_000;
    static final int MAX_MESSAGE_LENGTH = 8_000;
    static final int MAX_SELECTION_LENGTH = 20_000;
    static final int MAX_CONTEXT_MESSAGES = 30;
    static final int MAX_CONTEXT_CHARACTERS = 60_000;
    static final int MAX_PINNED_IMAGES = 4;
    static final long MAX_PINNED_IMAGE_BYTES = 8L * 1024 * 1024;
    private static final int MAX_LOGLINE_LENGTH = 1000;
    private static final int MAX_SHORT_FIELD_LENGTH = 200;
    private static final int MAX_LABEL_LENGTH = 120;
    private static final int MAX_ASSET_NAME_LENGTH = 80;
    private static final int MAX_ASSET_DESCRIPTION_LENGTH = 1000;
    private static final long STREAM_TIMEOUT_MILLIS = 130_000L;
    private static final Set<String> IMAGE_TYPES = Set.of("image/png", "image/jpeg", "image/webp");

    private final CreationService creations;
    private final ScriptRepository scripts;
    private final ScriptVersionRepository versions;
    private final ScriptMessageRepository messages;
    private final AssetMetaRepository assetMeta;
    private final OpenAiClient openAiClient;
    private final OpenAiProperties openAiProperties;
    private final ScriptContextProvider contextProvider;

    public ScriptService(
            CreationService creations,
            ScriptRepository scripts,
            ScriptVersionRepository versions,
            ScriptMessageRepository messages,
            AssetMetaRepository assetMeta,
            OpenAiClient openAiClient,
            OpenAiProperties openAiProperties,
            ScriptContextProvider contextProvider
    ) {
        this.creations = creations;
        this.scripts = scripts;
        this.versions = versions;
        this.messages = messages;
        this.assetMeta = assetMeta;
        this.openAiClient = openAiClient;
        this.openAiProperties = openAiProperties;
        this.contextProvider = contextProvider;
    }

    /** {@code baseRevision} is the revision the editor last loaded. {@code versionLabel} snapshots the stored text first. */
    public record ScriptRequest(
            String logline,
            String tone,
            String targetLength,
            String content,
            Integer baseRevision,
            String versionLabel
    ) {
    }

    public record ScriptResponse(
            String id,
            String creationId,
            String logline,
            String tone,
            String targetLength,
            String content,
            int revision,
            Instant updatedAt
    ) {
    }

    public record VersionRequest(String label) {
    }

    public record VersionSummary(int number, String label, int characters, Instant createdAt) {
    }

    public record VersionResponse(int number, String label, String content, Instant createdAt) {
    }

    public record MessageResponse(
            String id,
            ChatRole role,
            String content,
            ScriptMode mode,
            String model,
            ChatMessageStatus status,
            Instant createdAt
    ) {
        static MessageResponse from(ScriptMessage message) {
            return new MessageResponse(message.id(), message.role(), message.content(), message.mode(),
                    message.model(), message.status(), message.createdAt());
        }
    }

    public record StreamRequest(String content, ScriptMode mode, String model, String scriptContent, String selection) {
    }

    public record AssetMetaRequest(String name, AssetKind kind, String description, Boolean pinned) {
    }

    public record AssetMetaResponse(String itemId, String name, AssetKind kind, String description, boolean pinned) {
        static AssetMetaResponse from(AssetMeta meta) {
            return new AssetMetaResponse(meta.itemId(), meta.name(), meta.kind(), meta.description(), meta.pinned());
        }
    }

    public ScriptResponse get(User user, String pageId, String creationId) {
        creations.load(user, pageId, creationId);
        return scripts.findByCreationId(creationId)
                .map(ScriptService::toResponse)
                .orElseGet(() -> new ScriptResponse(null, creationId, null, null, null, "", 0, null));
    }

    public ScriptResponse save(User user, String pageId, String creationId, ScriptRequest request) {
        creations.load(user, pageId, creationId);
        String content = request.content() == null ? "" : request.content();
        if (content.length() > MAX_CONTENT_LENGTH) {
            throw badRequest("Script must be at most " + MAX_CONTENT_LENGTH + " characters");
        }
        Optional<Script> existing = scripts.findByCreationId(creationId);
        int current = existing.map(Script::revision).orElse(0);
        int base = request.baseRevision() == null ? 0 : request.baseRevision();
        if (base != current) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The script was changed elsewhere. Reload it before saving.");
        }
        String label = optional(request.versionLabel(), "Version label", MAX_LABEL_LENGTH);
        if (label != null && existing.isPresent()) {
            snapshot(creationId, existing.get().content(), label);
        }
        Instant now = Instant.now();
        try {
            Script saved = scripts.save(new Script(
                    existing.map(Script::id).orElse(null),
                    creationId,
                    user.id(),
                    optional(request.logline(), "Logline", MAX_LOGLINE_LENGTH),
                    optional(request.tone(), "Tone", MAX_SHORT_FIELD_LENGTH),
                    optional(request.targetLength(), "Target length", MAX_SHORT_FIELD_LENGTH),
                    content,
                    current + 1,
                    existing.map(Script::createdAt).orElse(now),
                    now));
            return toResponse(saved);
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The script was changed elsewhere. Reload it before saving.", exception);
        }
    }

    public List<VersionSummary> listVersions(User user, String pageId, String creationId) {
        creations.load(user, pageId, creationId);
        return versions.findByCreationIdOrderByNumberDesc(creationId).stream()
                .map(version -> new VersionSummary(
                        version.number(), version.label(), version.content().length(), version.createdAt()))
                .toList();
    }

    public VersionResponse getVersion(User user, String pageId, String creationId, int number) {
        creations.load(user, pageId, creationId);
        return toResponse(findVersion(creationId, number));
    }

    /** Saves the current text as a version. Asking twice without edits returns the existing version. */
    public VersionSummary saveVersion(User user, String pageId, String creationId, VersionRequest request) {
        creations.load(user, pageId, creationId);
        Script script = scripts.findByCreationId(creationId)
                .filter(found -> !found.content().isBlank())
                .orElseThrow(() -> badRequest("There is no script text to save"));
        String label = optional(request == null ? null : request.label(), "Version label", MAX_LABEL_LENGTH);
        ScriptVersion version = snapshot(creationId, script.content(), label == null ? "Saved version" : label);
        return new VersionSummary(version.number(), version.label(), version.content().length(), version.createdAt());
    }

    /** Replaces the script text with an older version. The text being replaced is kept as a version first. */
    public ScriptResponse restoreVersion(User user, String pageId, String creationId, int number) {
        creations.load(user, pageId, creationId);
        ScriptVersion target = findVersion(creationId, number);
        Script script = scripts.findByCreationId(creationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Script not found"));
        snapshot(creationId, script.content(), "Before restoring version " + number);
        Script restored = scripts.save(new Script(
                script.id(),
                script.creationId(),
                script.userId(),
                script.logline(),
                script.tone(),
                script.targetLength(),
                target.content(),
                script.revision() + 1,
                script.createdAt(),
                Instant.now()));
        return toResponse(restored);
    }

    public List<MessageResponse> listMessages(User user, String pageId, String creationId) {
        creations.load(user, pageId, creationId);
        return messages.findByCreationIdOrderByCreatedAtAsc(creationId).stream()
                .map(MessageResponse::from)
                .toList();
    }

    public void clearMessages(User user, String pageId, String creationId) {
        creations.load(user, pageId, creationId);
        messages.deleteByCreationId(creationId);
    }

    public List<AssetMetaResponse> listAssetMeta(User user, String pageId, String creationId) {
        creations.load(user, pageId, creationId);
        Set<String> itemIds = creations.listItems(user, pageId, creationId).stream()
                .map(CreationItemResponse::id)
                .collect(Collectors.toSet());
        return assetMeta.findByCreationId(creationId).stream()
                .filter(meta -> itemIds.contains(meta.itemId()))
                .map(AssetMetaResponse::from)
                .toList();
    }

    public AssetMetaResponse saveAssetMeta(
            User user, String pageId, String creationId, String itemId, AssetMetaRequest request) {
        creations.load(user, pageId, creationId);
        boolean isMember = creations.listItems(user, pageId, creationId).stream()
                .anyMatch(item -> item.id().equals(itemId));
        if (!isMember) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Item not found");
        }
        Optional<AssetMeta> existing = assetMeta.findByCreationIdAndItemId(creationId, itemId);
        String name = optional(request.name(), "Name", MAX_ASSET_NAME_LENGTH);
        String description = optional(request.description(), "Description", MAX_ASSET_DESCRIPTION_LENGTH);
        boolean pinned = Boolean.TRUE.equals(request.pinned());
        if (name == null && description == null && request.kind() == null && !pinned) {
            existing.ifPresent(assetMeta::delete);
            return new AssetMetaResponse(itemId, null, null, null, false);
        }
        try {
            return AssetMetaResponse.from(assetMeta.save(new AssetMeta(
                    existing.map(AssetMeta::id).orElse(null), creationId, itemId, name, request.kind(), description, pinned)));
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Asset notes were changed elsewhere", exception);
        }
    }

    public void deleteForCreation(String creationId) {
        scripts.deleteByCreationId(creationId);
        versions.deleteByCreationId(creationId);
        messages.deleteByCreationId(creationId);
        assetMeta.deleteByCreationId(creationId);
    }

    public SseEmitter streamMessage(User user, String pageId, String creationId, StreamRequest request) {
        creations.load(user, pageId, creationId);
        String content = request.content() == null ? "" : request.content().trim();
        if (content.isEmpty()) {
            throw badRequest("Message is required");
        }
        if (content.length() > MAX_MESSAGE_LENGTH) {
            throw badRequest("Message must be at most " + MAX_MESSAGE_LENGTH + " characters");
        }
        String model = request.model();
        if (model == null || !openAiProperties.allowedModels().contains(model)) {
            throw badRequest("The selected model is not available");
        }
        if (request.scriptContent() != null && request.scriptContent().length() > MAX_CONTENT_LENGTH) {
            throw badRequest("Script must be at most " + MAX_CONTENT_LENGTH + " characters");
        }
        if (request.selection() != null && request.selection().length() > MAX_SELECTION_LENGTH) {
            throw badRequest("The selected passage is too long");
        }
        ScriptMode mode = request.mode() == null ? ScriptMode.IDEATE : request.mode();

        Optional<Script> script = scripts.findByCreationId(creationId);
        String scriptText = request.scriptContent() != null
                ? request.scriptContent()
                : script.map(Script::content).orElse("");
        Idea idea = script.map(found -> new Idea(found.logline(), found.tone(), found.targetLength())).orElse(null);

        List<CreationItemResponse> items = creations.listItems(user, pageId, creationId);
        Map<String, AssetMeta> metaByItem = assetMeta.findByCreationId(creationId).stream()
                .collect(Collectors.toMap(AssetMeta::itemId, Function.identity(), (first, second) -> first));
        List<ChatAttachment> pinnedImages = new ArrayList<>();
        List<AssetEntry> assets = assetEntries(items, metaByItem, pinnedImages);

        ScriptMessage userMessage = messages.save(new ScriptMessage(
                null, creationId, ChatRole.USER, content, mode, null, ChatMessageStatus.COMPLETED, Instant.now()));
        List<ChatMessage> context = context(creationId);
        if (!pinnedImages.isEmpty() && !context.isEmpty()) {
            int last = context.size() - 1;
            context.set(last, context.get(last).withAttachments(pinnedImages));
        }
        String instructions = contextProvider.developerInstructions(
                mode, idea, scriptText, request.selection(), assets);

        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MILLIS);
        Thread worker = Thread.ofVirtual().name("script-stream-" + creationId).unstarted(
                () -> streamAssistantResponse(emitter, creationId, userMessage, mode, model, instructions, context));
        Runnable cancel = () -> {
            if (worker.isAlive()) {
                worker.interrupt();
            }
        };
        emitter.onCompletion(cancel);
        emitter.onTimeout(cancel);
        emitter.onError(ignored -> cancel.run());
        worker.start();
        return emitter;
    }

    List<AssetEntry> assetEntries(
            List<CreationItemResponse> items, Map<String, AssetMeta> metaByItem, List<ChatAttachment> pinnedImages) {
        List<AssetEntry> entries = new ArrayList<>();
        for (CreationItemResponse item : items) {
            AssetMeta meta = metaByItem.get(item.id());
            boolean named = meta != null && meta.name() != null;
            boolean pinned = meta != null && meta.pinned();
            boolean unassigned = item.sceneId() == null && item.shotId() == null;
            if (!unassigned && !named && !pinned) {
                continue;
            }
            String mediaKind = item.generation().mediaType() == null
                    ? "asset"
                    : item.generation().mediaType().name().toLowerCase();
            String name = named ? meta.name() : "Untitled " + mediaKind + " (step " + (item.position() + 1) + ")";
            String description = meta != null && meta.description() != null
                    ? meta.description()
                    : ScriptContextProvider.fallbackDescription(item.generation().inputs().get("prompt"));
            boolean imageAttached = false;
            if (pinned && pinnedImages.size() < MAX_PINNED_IMAGES) {
                Optional<ChatAttachment> image = firstUsableImage(item);
                if (image.isPresent()) {
                    pinnedImages.add(image.get());
                    imageAttached = true;
                }
            }
            entries.add(new AssetEntry(name, meta == null ? null : meta.kind(), description, pinned, imageAttached, named));
        }
        return entries;
    }

    private Optional<ChatAttachment> firstUsableImage(CreationItemResponse item) {
        return item.generation().outputs().stream()
                .filter(output -> output.contentType() != null && IMAGE_TYPES.contains(output.contentType()))
                .filter(output -> output.key() != null
                        && (output.sizeBytes() == null || output.sizeBytes() <= MAX_PINNED_IMAGE_BYTES))
                .findFirst()
                .map(ScriptService::toAttachment);
    }

    private static ChatAttachment toAttachment(MediaItemResponse output) {
        return new ChatAttachment(
                output.name() == null ? "asset" : output.name(),
                output.contentType(),
                output.sizeBytes() == null ? 0 : output.sizeBytes(),
                output.key());
    }

    private List<ChatMessage> context(String creationId) {
        List<ScriptMessage> history = messages.findByCreationIdOrderByCreatedAtAsc(creationId).stream()
                .filter(message -> message.status() == ChatMessageStatus.COMPLETED)
                .collect(Collectors.toList());
        List<ScriptMessage> recent = history.subList(Math.max(0, history.size() - MAX_CONTEXT_MESSAGES), history.size());
        List<ChatMessage> context = new ArrayList<>();
        int characters = 0;
        for (int index = recent.size() - 1; index >= 0; index--) {
            ScriptMessage message = recent.get(index);
            // Always keep the newest message so the request is never empty.
            if (!context.isEmpty() && characters + message.content().length() > MAX_CONTEXT_CHARACTERS) {
                break;
            }
            context.addFirst(new ChatMessage(message.id(), creationId, message.role(), message.content(),
                    message.model(), message.status(), message.createdAt()));
            characters += message.content().length();
        }
        return context;
    }

    private void streamAssistantResponse(
            SseEmitter emitter,
            String creationId,
            ScriptMessage userMessage,
            ScriptMode mode,
            String model,
            String instructions,
            List<ChatMessage> context
    ) {
        StringBuilder reply = new StringBuilder();
        try {
            send(emitter, "user", Map.of("message", MessageResponse.from(userMessage)));
            openAiClient.streamResponse(
                    model,
                    instructions,
                    context,
                    false,
                    delta -> {
                        reply.append(delta);
                        send(emitter, "delta", Map.of("text", delta));
                    },
                    call -> "");
            if (reply.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "OpenAI returned an empty response");
            }
            ScriptMessage assistant = messages.save(new ScriptMessage(
                    null, creationId, ChatRole.ASSISTANT, reply.toString(), mode, model,
                    ChatMessageStatus.COMPLETED, Instant.now()));
            send(emitter, "complete", Map.of("message", MessageResponse.from(assistant)));
            emitter.complete();
        } catch (Exception exception) {
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
            ScriptMessage failed = messages.save(new ScriptMessage(
                    null, creationId, ChatRole.ASSISTANT, "Unable to complete the response.", mode, model,
                    ChatMessageStatus.FAILED, Instant.now()));
            try {
                send(emitter, "error", Map.of("message", errorMessage(exception), "failed", MessageResponse.from(failed)));
            } catch (RuntimeException ignored) {
                // The client is gone; the failed message is already stored.
            }
            emitter.complete();
        }
    }

    private static String errorMessage(Exception exception) {
        if (exception instanceof OpenAiClient.OpenAiRequestException) {
            return exception.getMessage();
        }
        if (exception instanceof ResponseStatusException responseStatusException
                && responseStatusException.getReason() != null) {
            return responseStatusException.getReason();
        }
        return "Unable to complete the response";
    }

    private static void send(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data));
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to stream response to the client", exception);
        }
    }

    private ScriptVersion snapshot(String creationId, String content, String label) {
        Optional<ScriptVersion> latest = versions.findFirstByCreationIdOrderByNumberDesc(creationId);
        if (latest.isPresent() && Objects.equals(latest.get().content(), content)) {
            return latest.get();
        }
        if (content == null || content.isBlank()) {
            return latest.orElseGet(() -> new ScriptVersion(null, creationId, 0, label, "", Instant.now()));
        }
        int number = latest.map(ScriptVersion::number).orElse(0) + 1;
        try {
            return versions.save(new ScriptVersion(null, creationId, number, label, content, Instant.now()));
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A version was saved at the same time. Try again.", exception);
        }
    }

    private ScriptVersion findVersion(String creationId, int number) {
        return versions.findByCreationIdAndNumber(creationId, number)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Version not found"));
    }

    private static ScriptResponse toResponse(Script script) {
        return new ScriptResponse(script.id(), script.creationId(), script.logline(), script.tone(),
                script.targetLength(), script.content(), script.revision(), script.updatedAt());
    }

    private static VersionResponse toResponse(ScriptVersion version) {
        return new VersionResponse(version.number(), version.label(), version.content(), version.createdAt());
    }

    private static String optional(String value, String field, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw badRequest(field + " must be at most " + maxLength + " characters");
        }
        return trimmed;
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
