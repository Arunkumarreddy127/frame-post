package com.example.framepost.script;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.auth.User;
import com.example.framepost.chat.ChatAttachment;
import com.example.framepost.chat.ChatMessage;
import com.example.framepost.chat.ChatMessageStatus;
import com.example.framepost.chat.ChatRole;
import com.example.framepost.chat.OpenAiClient;
import com.example.framepost.config.OpenAiProperties;
import com.example.framepost.creation.Creation;
import com.example.framepost.creation.CreationService;
import com.example.framepost.creation.CreationService.CreationItemResponse;
import com.example.framepost.generation.ContentGeneration;
import com.example.framepost.generation.GenerationResponse;
import com.example.framepost.generation.MediaItemResponse;
import com.example.framepost.script.ScriptService.AssetMetaRequest;
import com.example.framepost.script.ScriptService.ScriptRequest;
import com.example.framepost.script.ScriptService.StreamRequest;

class ScriptServiceTest {

    private final CreationService creations = Mockito.mock(CreationService.class);
    private final ScriptRepository scripts = Mockito.mock(ScriptRepository.class);
    private final ScriptVersionRepository versions = Mockito.mock(ScriptVersionRepository.class);
    private final ScriptMessageRepository messages = Mockito.mock(ScriptMessageRepository.class);
    private final AssetMetaRepository assetMeta = Mockito.mock(AssetMetaRepository.class);
    private final OpenAiClient openAiClient = Mockito.mock(OpenAiClient.class);
    private final ScriptService service = new ScriptService(
            creations,
            scripts,
            versions,
            messages,
            assetMeta,
            openAiClient,
            new OpenAiProperties("key", List.of("gpt-6-luna"), 120),
            new ScriptContextProvider());
    private final User user = new User("user", "framepost", "hash", Instant.now());

    private Script script(String content, int revision) {
        return new Script("s1", "c1", "user", null, null, null, content, revision, Instant.now(), Instant.now());
    }

    private void stubScriptSaveEcho() {
        when(scripts.save(any(Script.class))).thenAnswer(call -> call.getArgument(0));
        when(versions.save(any(ScriptVersion.class))).thenAnswer(call -> call.getArgument(0));
    }

    private static ScriptRequest request(String content, Integer base, String label) {
        return new ScriptRequest("A logline", "Noir", "3 min", content, base, label);
    }

    @Test
    void firstSaveCreatesRevisionOne() {
        when(scripts.findByCreationId("c1")).thenReturn(Optional.empty());
        stubScriptSaveEcho();

        var saved = service.save(user, null, "c1", request("INT. ROOM - DAY", 0, null));

        assertEquals(1, saved.revision());
        assertEquals("INT. ROOM - DAY", saved.content());
        assertEquals("Noir", saved.tone());
    }

    @Test
    void saveRejectsAStaleRevision() {
        when(scripts.findByCreationId("c1")).thenReturn(Optional.of(script("new", 4)));

        var error = assertThrows(ResponseStatusException.class,
                () -> service.save(user, null, "c1", request("old edit", 3, null)));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(scripts, never()).save(any(Script.class));
    }

    @Test
    void saveWithLabelKeepsThePreviousTextAsAVersion() {
        when(scripts.findByCreationId("c1")).thenReturn(Optional.of(script("before", 2)));
        when(versions.findFirstByCreationIdOrderByNumberDesc("c1")).thenReturn(Optional.empty());
        stubScriptSaveEcho();

        var saved = service.save(user, null, "c1", request("after", 2, "Before AI insert"));

        assertEquals(3, saved.revision());
        ArgumentCaptor<ScriptVersion> captor = ArgumentCaptor.forClass(ScriptVersion.class);
        verify(versions).save(captor.capture());
        assertEquals("before", captor.getValue().content());
        assertEquals("Before AI insert", captor.getValue().label());
        assertEquals(1, captor.getValue().number());
    }

    @Test
    void saveWithLabelDoesNotDuplicateAnUnchangedVersion() {
        when(scripts.findByCreationId("c1")).thenReturn(Optional.of(script("same", 1)));
        when(versions.findFirstByCreationIdOrderByNumberDesc("c1"))
                .thenReturn(Optional.of(new ScriptVersion("v1", "c1", 1, "Saved", "same", Instant.now())));
        stubScriptSaveEcho();

        service.save(user, null, "c1", request("changed", 1, "Before AI insert"));

        verify(versions, never()).save(any(ScriptVersion.class));
    }

    @Test
    void saveVersionRequiresText() {
        when(scripts.findByCreationId("c1")).thenReturn(Optional.of(script("  ", 1)));

        var error = assertThrows(ResponseStatusException.class, () -> service.saveVersion(user, null, "c1", null));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    void restoreKeepsTheCurrentTextAsAVersionFirst() {
        when(scripts.findByCreationId("c1")).thenReturn(Optional.of(script("current", 5)));
        when(versions.findByCreationIdAndNumber("c1", 2))
                .thenReturn(Optional.of(new ScriptVersion("v2", "c1", 2, "Old", "older", Instant.now())));
        when(versions.findFirstByCreationIdOrderByNumberDesc("c1"))
                .thenReturn(Optional.of(new ScriptVersion("v3", "c1", 3, "Newest", "something else", Instant.now())));
        stubScriptSaveEcho();

        var restored = service.restoreVersion(user, null, "c1", 2);

        assertEquals("older", restored.content());
        assertEquals(6, restored.revision());
        ArgumentCaptor<ScriptVersion> captor = ArgumentCaptor.forClass(ScriptVersion.class);
        verify(versions).save(captor.capture());
        assertEquals("current", captor.getValue().content());
        assertEquals(4, captor.getValue().number());
    }

    @Test
    void streamRejectsUnknownModelsAndEmptyMessages() {
        var noModel = assertThrows(ResponseStatusException.class,
                () -> service.streamMessage(user, null, "c1", new StreamRequest("hi", ScriptMode.IDEATE, "nope", null, null)));
        var empty = assertThrows(ResponseStatusException.class,
                () -> service.streamMessage(user, null, "c1", new StreamRequest("  ", ScriptMode.IDEATE, "gpt-6-luna", null, null)));

        assertEquals(HttpStatus.BAD_REQUEST, noModel.getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, empty.getStatusCode());
        verify(messages, never()).save(any(ScriptMessage.class));
    }

    @Test
    void streamStoresBothTurnsAndSendsTheScriptAndPinnedAssetsToTheModel() {
        when(scripts.findByCreationId("c1")).thenReturn(Optional.of(script("stored text", 1)));
        when(creations.listItems(user, null, "c1")).thenReturn(List.of(item("i1", 0, null, null, "image/png", 10L)));
        when(assetMeta.findByCreationId("c1")).thenReturn(List.of(
                new AssetMeta("m1", "c1", "i1", "Mira", AssetKind.CHARACTER, "Silver hair", true)));
        var stored = new ArrayList<ScriptMessage>();
        when(messages.save(any(ScriptMessage.class))).thenAnswer(call -> {
            ScriptMessage message = call.getArgument(0);
            ScriptMessage saved = new ScriptMessage("m" + stored.size(), message.creationId(), message.role(),
                    message.content(), message.mode(), message.model(), message.status(), message.createdAt());
            stored.add(saved);
            return saved;
        });
        when(messages.findByCreationIdOrderByCreatedAtAsc("c1")).thenAnswer(call -> List.copyOf(stored));
        doAnswer(call -> {
            Consumer<String> onDelta = call.getArgument(4);
            onDelta.accept("Hello ");
            onDelta.accept("there");
            return null;
        }).when(openAiClient).streamResponse(any(), any(), any(), Mockito.anyBoolean(), any(), any());

        service.streamMessage(user, null, "c1",
                new StreamRequest("Write the opening", ScriptMode.DRAFT, "gpt-6-luna", "editor text", "picked"));

        verify(messages, timeout(2000).times(2)).save(any(ScriptMessage.class));
        assertEquals(ChatRole.USER, stored.get(0).role());
        assertEquals(ChatRole.ASSISTANT, stored.get(1).role());
        assertEquals("Hello there", stored.get(1).content());
        assertEquals(ChatMessageStatus.COMPLETED, stored.get(1).status());

        ArgumentCaptor<String> instructions = ArgumentCaptor.forClass(String.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ChatMessage>> context = ArgumentCaptor.forClass(List.class);
        verify(openAiClient).streamResponse(
                org.mockito.ArgumentMatchers.eq("gpt-6-luna"), instructions.capture(), context.capture(),
                org.mockito.ArgumentMatchers.eq(false), any(), any());
        assertTrue(instructions.getValue().contains("editor text"));
        assertFalse(instructions.getValue().contains("stored text"));
        assertTrue(instructions.getValue().contains("<selection>\npicked\n</selection>"));
        assertTrue(instructions.getValue().contains("\"Mira\" - Silver hair (image attached)"));
        ChatMessage last = context.getValue().getLast();
        assertEquals("Write the opening", last.content());
        assertEquals(1, last.attachments().size());
        assertEquals("key-i1", last.attachments().get(0).storageKey());
    }

    @Test
    void streamStoresAFailedTurnWhenTheModelFails() {
        when(scripts.findByCreationId("c1")).thenReturn(Optional.empty());
        when(creations.listItems(user, null, "c1")).thenReturn(List.of());
        when(assetMeta.findByCreationId("c1")).thenReturn(List.of());
        when(messages.save(any(ScriptMessage.class))).thenAnswer(call -> call.getArgument(0));
        when(messages.findByCreationIdOrderByCreatedAtAsc("c1")).thenReturn(List.of());
        doAnswer(call -> {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "OpenAI is not configured");
        }).when(openAiClient).streamResponse(any(), any(), any(), Mockito.anyBoolean(), any(), any());

        service.streamMessage(user, null, "c1",
                new StreamRequest("hi", null, "gpt-6-luna", null, null));

        ArgumentCaptor<ScriptMessage> saved = ArgumentCaptor.forClass(ScriptMessage.class);
        verify(messages, timeout(2000).times(2)).save(saved.capture());
        assertEquals(ChatMessageStatus.FAILED, saved.getAllValues().get(1).status());
        assertEquals(ScriptMode.IDEATE, saved.getAllValues().get(1).mode());
    }

    @Test
    void assetMetaIsRejectedForItemsOutsideTheCreation() {
        when(creations.listItems(user, null, "c1")).thenReturn(List.of());

        var error = assertThrows(ResponseStatusException.class,
                () -> service.saveAssetMeta(user, null, "c1", "ghost",
                        new AssetMetaRequest("Mira", AssetKind.CHARACTER, null, true)));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
    }

    @Test
    void emptyAssetNotesRemoveTheRecord() {
        when(creations.listItems(user, null, "c1")).thenReturn(List.of(item("i1", 0, null, null, "image/png", 10L)));
        AssetMeta existing = new AssetMeta("m1", "c1", "i1", "Mira", AssetKind.CHARACTER, null, false);
        when(assetMeta.findByCreationIdAndItemId("c1", "i1")).thenReturn(Optional.of(existing));

        service.saveAssetMeta(user, null, "c1", "i1", new AssetMetaRequest(" ", null, "", false));

        verify(assetMeta).delete(existing);
        verify(assetMeta, never()).save(any(AssetMeta.class));
    }

    @Test
    void manifestIncludesUnassignedAssetsAndAssignedOnesOnlyWhenNamedOrPinned() {
        var unassigned = item("i1", 0, null, null, "image/png", 10L);
        var assignedPlain = item("i2", 1, "scene", "shot", "image/png", 10L);
        var assignedPinned = item("i3", 2, "scene", "shot", "image/png", 10L);
        Map<String, AssetMeta> meta = Map.of(
                "i3", new AssetMeta("m3", "c1", "i3", "Hero", AssetKind.CHARACTER, "Tall", true));
        List<ChatAttachment> images = new ArrayList<>();

        var entries = service.assetEntries(List.of(unassigned, assignedPlain, assignedPinned), meta, images);

        assertEquals(2, entries.size());
        assertEquals("Untitled image (step 1)", entries.get(0).name());
        assertEquals("a prompt", entries.get(0).description());
        assertFalse(entries.get(0).named());
        assertEquals("Hero", entries.get(1).name());
        assertTrue(entries.get(1).imageAttached());
        assertEquals(1, images.size());
        assertEquals("key-i3", images.get(0).storageKey());
    }

    @Test
    void pinnedImagesAreCappedAndMustBeSmallSupportedImages() {
        List<CreationItemResponse> items = new ArrayList<>();
        Map<String, AssetMeta> meta = new java.util.HashMap<>();
        for (int index = 0; index < 6; index++) {
            items.add(item("i" + index, index, null, null, "image/png", 10L));
            meta.put("i" + index, new AssetMeta("m" + index, "c1", "i" + index, "A" + index, null, null, true));
        }
        items.add(item("big", 6, null, null, "image/png", ScriptService.MAX_PINNED_IMAGE_BYTES + 1));
        meta.put("big", new AssetMeta("mb", "c1", "big", "Big", null, null, true));
        items.add(item("gif", 7, null, null, "image/gif", 10L));
        meta.put("gif", new AssetMeta("mg", "c1", "gif", "Gif", null, null, true));
        List<ChatAttachment> images = new ArrayList<>();

        var entries = service.assetEntries(items, meta, images);

        assertEquals(8, entries.size());
        assertEquals(ScriptService.MAX_PINNED_IMAGES, images.size());
        assertEquals(ScriptService.MAX_PINNED_IMAGES, entries.stream().filter(entry -> entry.imageAttached()).count());
    }

    private CreationItemResponse item(
            String id, int position, String sceneId, String shotId, String contentType, long size) {
        MediaItemResponse output = new MediaItemResponse(
                "o-" + id, "g-" + id, null, null, "image", 0, "key-" + id, "https://x", "name-" + id,
                contentType, "image", size, null, null, null, Instant.now(), null, 0);
        GenerationResponse generation = new GenerationResponse(
                "g-" + id, null, ContentGeneration.Provider.OPENAI, ContentGeneration.MediaType.IMAGE, null, null,
                Map.of("prompt", "a prompt"), ContentGeneration.Status.COMPLETED, null, Instant.now(), null, null,
                List.of(), List.of(output));
        return new CreationItemResponse(id, "c1", position, null, sceneId, shotId, null, Instant.now(), generation);
    }
}
