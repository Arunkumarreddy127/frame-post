package com.example.framepost.asset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.auth.User;
import com.example.framepost.chat.ChatService;
import com.example.framepost.generation.ContentGeneration;
import com.example.framepost.generation.GenerationResponse;
import com.example.framepost.generation.GenerationService;
import com.example.framepost.generation.LibraryFileResolver;
import com.example.framepost.generation.MediaItemResponse;
import com.example.framepost.page.PageService;
import com.example.framepost.production.ProductionDeletedEvent;
import com.example.framepost.production.ProductionRepository;
import com.example.framepost.storage.StorageKeys;
import com.example.framepost.storage.StorageService;

class AssetServiceTest {

    private final AssetRepository repository = mock(AssetRepository.class);
    private final GenerationService generations = mock(GenerationService.class);
    private final StorageService storage = mock(StorageService.class);
    private final User user = new User("u1", "sam", "x", Instant.now());
    private final AssetService service = new AssetService(repository, mock(PageService.class), generations, storage,
            mock(StillImages.class), mock(ProductionRepository.class), mock(LibraryFileResolver.class),
            mock(ChatService.class));

    private static Asset asset(Asset.Scope scope, String scopeId) {
        Instant now = Instant.now();
        return new Asset("a1", "u1", "p1", Asset.Type.CHARACTER, "Mo", "A grey cat", List.of(), List.of(), 1L, now,
                now, scope, scopeId, Map.of(), List.of());
    }

    @Test
    void referenceIsCopiedIntoStorageTheAssetOwns() {
        when(repository.findByIdAndUserIdAndPageId("a1", "u1", "p1"))
                .thenReturn(Optional.of(asset(Asset.Scope.PAGE, "p1")));
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));
        GenerationResponse generation = mock(GenerationResponse.class);
        when(generation.status()).thenReturn(ContentGeneration.Status.COMPLETED);
        MediaItemResponse output = mock(MediaItemResponse.class);
        when(output.key()).thenReturn("outputs/sam-u1/g1/cat.png");
        when(output.contentType()).thenReturn("image/png");
        when(generation.outputs()).thenReturn(List.of(output));
        when(generations.get(user, "p1", "g1")).thenReturn(generation);

        service.addReference(user, "p1", "a1", "g1", null);

        ArgumentCaptor<Asset> saved = ArgumentCaptor.forClass(Asset.class);
        verify(repository).save(saved.capture());
        String key = saved.getValue().references().getFirst().storageKey();
        assertTrue(key.startsWith("assets/sam-u1/p1/a1/"));
        assertTrue(StorageKeys.ownedBy(user, key));
        verify(storage).copy("outputs/sam-u1/g1/cat.png", key);
    }

    @Test
    void fieldsOfAnotherKindOfAssetAreRejected() {
        assertThrows(ResponseStatusException.class, () -> service.create(user, "p1", new AssetService.AssetRequest(
                Asset.Type.PROP, "Cup", "A red cup", null, Map.of("wardrobe", "Scarf"), null, null)));
        verify(repository, never()).save(any());
    }

    @Test
    void deletingAProductionMovesOrDeletesItsAssets() {
        when(repository.findByUserIdAndPageIdOrderByCreatedAtAsc(anyString(), anyString()))
                .thenReturn(List.of(asset(Asset.Scope.PRODUCTION, "d1")));

        service.onProductionDeleted(new ProductionDeletedEvent("u1", "p1", "d1", false));

        ArgumentCaptor<Asset> moved = ArgumentCaptor.forClass(Asset.class);
        verify(repository).save(moved.capture());
        assertEquals(Asset.Scope.PAGE, moved.getValue().scope());
        assertEquals("p1", moved.getValue().scopeId());

        service.onProductionDeleted(new ProductionDeletedEvent("u1", "p1", "d1", true));
        verify(repository).delete(any(Asset.class));
    }
}
