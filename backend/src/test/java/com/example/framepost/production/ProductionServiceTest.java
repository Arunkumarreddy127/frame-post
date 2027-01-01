package com.example.framepost.production;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.auth.User;
import com.example.framepost.generation.GenerationService;
import com.example.framepost.generation.GenerationResponse;
import com.example.framepost.generation.MediaItemResponse;
import com.example.framepost.page.PageService;
import com.example.framepost.production.ProductionService.ProductionRequest;
import com.example.framepost.production.ProductionService.ProductionResponse;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ProductionServiceTest {

    @Mock
    private ProductionRepository productionRepository;

    @Mock
    private GenerationService generationService;

    @Mock
    private PageService pageService;

    private ProductionService service;
    private User testUser;

    @BeforeEach
    void setup() {
        MockitoAnnotations.openMocks(this);
        service = new ProductionService(productionRepository, generationService, pageService);
        testUser = new User("user1", "user@test.com", "hash", Instant.now());
    }

    @Test
    void create_globalProduction() {
        Production expected = new Production("id1", "user1", null, "My Production", "Description",
                List.of(), Instant.now(), Instant.now());
        when(productionRepository.save(any())).thenReturn(expected);

        ProductionResponse response = service.create(testUser, null, new ProductionRequest("My Production", "Description"));

        assertNotNull(response.id());
        assertEquals("My Production", response.name());
        assertEquals("Description", response.description());
        assertEquals(0, response.itemCount());
        assertNull(response.pageId());
    }

    @Test
    void create_pageProduction() {
        Production expected = new Production("id1", "user1", "page1", "Page Production", null,
                List.of(), Instant.now(), Instant.now());
        when(productionRepository.save(any())).thenReturn(expected);

        ProductionResponse response = service.create(testUser, "page1", new ProductionRequest("Page Production", null));

        assertNotNull(response.id());
        assertEquals("Page Production", response.name());
        assertNull(response.description());
        assertEquals("page1", response.pageId());
    }

    @Test
    void create_requiresName() {
        assertThrows(ResponseStatusException.class, () ->
                service.create(testUser, null, new ProductionRequest("", "desc")));

        assertThrows(ResponseStatusException.class, () ->
                service.create(testUser, null, new ProductionRequest(null, "desc")));
    }

    @Test
    void list_globalOnly() {
        Production p1 = new Production("id1", "user1", null, "Prod1", null, List.of(), Instant.now(), Instant.now());
        Production p2 = new Production("id2", "user1", null, "Prod2", null, List.of(), Instant.now(), Instant.now().plusSeconds(1));
        
        when(productionRepository.findByUserIdAndPageIdIsNullOrderByUpdatedAtDesc("user1"))
                .thenReturn(List.of(p2, p1));

        List<ProductionResponse> results = service.list(testUser, null);

        assertEquals(2, results.size());
        assertEquals("Prod2", results.get(0).name());
        assertEquals("Prod1", results.get(1).name());
    }

    @Test
    void list_includesCoverFromFirstGenerationOutput() {
        Production withItems = new Production("id1", "user1", null, "A", null,
                List.of("gen1", "gen2"), Instant.now(), Instant.now());
        Production empty = new Production("id2", "user1", null, "B", null,
                List.of(), Instant.now(), Instant.now());
        MediaItemResponse output = new MediaItemResponse("m1", "gen1", null, null, "output", 0,
                "key", "https://cdn/x.png", "x.png", "image/png", "image", 1L, null, null, null,
                Instant.now(), null, 0);
        GenerationResponse generation = new GenerationResponse(
                "gen1", null, null, null, null, null, null, null, null, null, null, null, null, null,
                List.of(), List.of(output));
        when(productionRepository.findByUserIdAndPageIdIsNullOrderByUpdatedAtDesc("user1"))
                .thenReturn(List.of(withItems, empty));
        when(generationService.getMany(testUser, null, List.of("gen1")))
                .thenReturn(List.of(generation));

        List<ProductionResponse> results = service.list(testUser, null);

        assertEquals("https://cdn/x.png", results.get(0).coverUrl());
        assertEquals("image", results.get(0).coverMediaType());
        assertNull(results.get(1).coverUrl());
    }

    @Test
    void get_ownershipValidation() {
        when(productionRepository.findByIdAndUserId("id1", "user1"))
                .thenReturn(Optional.of(new Production("id1", "user1", null, "Test", null, List.of(), Instant.now(), Instant.now())));

        User otherUser = new User("user2", "other@test.com", "hash", Instant.now());
        when(productionRepository.findByIdAndUserId("id1", "user2")).thenReturn(Optional.empty());

        assertThrows(ResponseStatusException.class, () -> service.get(otherUser, null, "id1"));
    }

    @Test
    void update_name() {
        Production existing = new Production("id1", "user1", null, "Old", "Desc", List.of(), Instant.now(), Instant.now());
        Production updated = new Production("id1", "user1", null, "New", "Desc2", List.of(), Instant.now(), Instant.now().plusSeconds(1));
        
        when(productionRepository.findByIdAndUserId("id1", "user1")).thenReturn(Optional.of(existing));
        when(productionRepository.save(any())).thenReturn(updated);

        ProductionResponse response = service.update(testUser, null, "id1", new ProductionRequest("New", "Desc2"));

        assertEquals("New", response.name());
        assertEquals("Desc2", response.description());
    }

    @Test
    void delete() {
        Production existing = new Production("id1", "user1", null, "Test", null, List.of(), Instant.now(), Instant.now());
        
        when(productionRepository.findByIdAndUserId("id1", "user1")).thenReturn(Optional.of(existing));

        service.delete(testUser, null, "id1");

        verify(productionRepository).delete(existing);
    }

    @Test
    void addItem_appendsAtomically() {
        Production existing = new Production(
                "id1", "user1", null, "Test", null, List.of("gen1"), Instant.now(), Instant.now());
        GenerationResponse generation = new GenerationResponse(
                "gen2", null, null, null, null, null, null, null, null, null, null, null, null, null);
        when(productionRepository.findByIdAndUserId("id1", "user1"))
                .thenReturn(Optional.of(existing));
        when(generationService.getMany(testUser, null, List.of("gen2")))
                .thenReturn(List.of(generation));
        when(productionRepository.appendGeneration(eq("id1"), eq("gen2"), any())).thenReturn(1L, 0L);

        assertEquals("gen2", service.addItem(testUser, null, "id1", "gen2").generationId());
        // A concurrent duplicate loses the conditional update instead of overwriting the list.
        assertThrows(ResponseStatusException.class, () -> service.addItem(testUser, null, "id1", "gen2"));
        verify(productionRepository, never()).save(any());
    }

    @Test
    void removeItem_dropsAtomically() {
        Production existing = new Production(
                "id1", "user1", null, "Test", null, List.of("gen1", "gen2"), Instant.now(), Instant.now());
        when(productionRepository.findByIdAndUserId("id1", "user1"))
                .thenReturn(Optional.of(existing));
        when(productionRepository.dropGeneration(eq("id1"), eq("gen2"), any())).thenReturn(1L);

        service.removeItem(testUser, null, "id1", "gen2");

        verify(productionRepository).dropGeneration(eq("id1"), eq("gen2"), any());
    }

    @Test
    void removeGenerationFromAll_removesIdFromAllProductions() {
        Production p1 = new Production("id1", "user1", null, "Prod1", null,
                List.of("gen1", "gen2"), Instant.now(), Instant.now());
        Production p2 = new Production("id2", "user1", null, "Prod2", null,
                List.of("gen1", "gen3"), Instant.now(), Instant.now());

        when(productionRepository.findByGenerationIdsContains("gen1")).thenReturn(List.of(p1, p2));

        service.removeGenerationFromAll("gen1");

        verify(productionRepository).dropGeneration(eq("id1"), eq("gen1"), any());
        verify(productionRepository).dropGeneration(eq("id2"), eq("gen1"), any());
    }

    @Test
    void create_withSuppliedIdDoesNotOverwriteAnExistingProduction() {
        Production existing = new Production(
                "fixed", "user1", null, "Kept", null, List.of("gen1"), Instant.now(), Instant.now());
        when(productionRepository.findByIdAndUserId("fixed", "user1")).thenReturn(Optional.of(existing));

        ProductionResponse response = service.create(testUser, null, new ProductionRequest("New", null), "fixed");

        assertEquals("Kept", response.name());
        verify(productionRepository, never()).save(any());
    }
}
