package com.example.framepost.generation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.util.unit.DataSize;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.auth.User;
import com.example.framepost.page.PageService;
import com.example.framepost.storage.StorageService;

class BrowserUpscaleServiceTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 1, 2};

    private final ContentGenerationStore store = mock(ContentGenerationStore.class);
    private final StorageService storage = mock(StorageService.class);
    private final BrowserUpscaleService service = new BrowserUpscaleService(
            store, mock(PageService.class), storage, DataSize.ofBytes(16));
    private final User user = new User("user-1", "name", "hash", Instant.now());

    @Test
    @SuppressWarnings("unchecked")
    void storesACompletedBrowserGenerationInTheUsersFolder() {
        String id = service.save(user, "p1", upload("image/png", 2), stream(PNG));

        String key = "outputs/name-user-1/" + id + "/my-photo-2x.png";
        verify(storage).store(eq(key), any(), eq((long) PNG.length), eq("image/png"));
        ArgumentCaptor<ContentGeneration> generation = ArgumentCaptor.forClass(ContentGeneration.class);
        ArgumentCaptor<List<ContentOutput>> outputs = ArgumentCaptor.forClass(List.class);
        verify(store).save(generation.capture(), eq(List.of()), outputs.capture());
        assertEquals(ContentGeneration.Provider.BROWSER, generation.getValue().provider());
        assertEquals(ContentGeneration.Status.COMPLETED, generation.getValue().status());
        assertEquals("p1", generation.getValue().pageId());
        assertEquals(key, outputs.getValue().getFirst().key());
    }

    @Test
    void rejectsContentThatDoesNotMatchItsType() {
        assertThrows(ResponseStatusException.class,
                () -> service.save(user, null, upload("video/mp4", 2), stream(PNG)));
        verifyNoInteractions(storage, store);
    }

    @Test
    void rejectsAnUploadOverTheLimit() {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.save(user, null, upload("image/png", 2), stream(new byte[17])));
        assertEquals(HttpStatus.CONTENT_TOO_LARGE, error.getStatusCode());
        verifyNoInteractions(storage, store);
    }

    @Test
    void rejectsAnUnsupportedScale() {
        assertThrows(ResponseStatusException.class,
                () -> service.save(user, null, upload("image/png", 3), stream(PNG)));
        verifyNoInteractions(storage, store);
    }

    @Test
    void removesTheStoredObjectWhenTheRecordCannotBeSaved() {
        org.mockito.Mockito.doThrow(new IllegalStateException("down")).when(store).save(any(), any(), any());

        assertThrows(IllegalStateException.class,
                () -> service.save(user, null, upload("image/png", 2), stream(PNG)));

        verify(storage).store(anyString(), any(), anyLong(), anyString());
        verify(storage).delete(anyString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void referencesALibraryOutputAsTheSourceAndParent() {
        String key = "outputs/name-user-1/gen-1/cat.png";
        when(store.findLibraryEntry("user-1", null, false, key)).thenReturn(Optional.of(
                new ContentGenerationStore.LibraryEntry("image/png", "cat.png",
                        new MediaMetadata(10L, 4, 4, null))));
        when(store.findOutput("user-1", null, key)).thenReturn(Optional.of(new ContentOutput(
                "gen-1:out:0", "gen-1", "user-1", "p1", "image", 0, key, null, "cat.png", "image/png",
                "image", 10L, 4, 4, null, Instant.now())));

        String id = service.save(user, null, upload("image/png", 2, key), stream(PNG));

        ArgumentCaptor<ContentGeneration> generation = ArgumentCaptor.forClass(ContentGeneration.class);
        ArgumentCaptor<List<ContentInput>> inputs = ArgumentCaptor.forClass(List.class);
        verify(store).save(generation.capture(), inputs.capture(), any());
        ContentInput source = inputs.getValue().getFirst();
        assertEquals(key, source.key());
        assertEquals(Boolean.TRUE, source.referenced());
        assertEquals(List.of(source.id()), generation.getValue().inputIds());
        assertEquals("gen-1", generation.getValue().parentGenerationId());
        assertEquals(key, generation.getValue().parentResultKey());
        assertEquals("p1", generation.getValue().pageId());
        // Only the upscaled file is written; the source is not copied.
        verify(storage).store(eq("outputs/name-user-1/" + id + "/cat-2x.png"), any(), anyLong(), anyString());
    }

    @Test
    void rejectsASourceTheUserCannotAccessOrOfAnotherMediaType() {
        String foreign = "outputs/other-user-2/gen-1/cat.png";
        String video = "outputs/name-user-1/gen-1/clip.mp4";
        when(store.findLibraryEntry("user-1", null, false, video)).thenReturn(Optional.of(
                new ContentGenerationStore.LibraryEntry("video/mp4", "clip.mp4",
                        new MediaMetadata(10L, 4, 4, 1L))));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.save(user, null, upload("image/png", 2, foreign), stream(PNG)));
        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        assertThrows(ResponseStatusException.class,
                () -> service.save(user, null, upload("image/png", 2, video), stream(PNG)));
        verifyNoInteractions(storage);
    }

    private static BrowserUpscaleService.Upload upload(String contentType, int scale) {
        return upload(contentType, scale, null);
    }

    private static BrowserUpscaleService.Upload upload(String contentType, int scale, String sourceKey) {
        return new BrowserUpscaleService.Upload(contentType, scale, "fast", "My Photo.jpg", 8, 8, null, sourceKey);
    }

    private static InputStream stream(byte[] bytes) {
        return new ByteArrayInputStream(bytes);
    }
}
