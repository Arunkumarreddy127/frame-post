package com.example.framepost.generation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.auth.User;
import com.example.framepost.cost.CostCatalogEntry;
import com.example.framepost.cost.CostCatalogEntryRepository;
import com.example.framepost.cost.CostCatalogService;
import com.example.framepost.generation.ContentGenerationStore.Hydrated;
import com.example.framepost.image.ImageGenerationService;
import com.example.framepost.page.PageService;
import com.example.framepost.runninghub.RunningHubGenerationService;
import com.example.framepost.runninghub.RunningHubUsage;
import com.example.framepost.storage.StorageService;

class GenerationServiceTest {
    private final ContentGenerationStore store = mock(ContentGenerationStore.class);
    private final PageService pages = mock(PageService.class);
    private final StorageService storage = mock(StorageService.class);
    private final User owner = new User("owner", "owner", "hash", Instant.now());
    private final GenerationService service = new GenerationService(
            store,
            pages,
            storage,
            mock(ImageGenerationService.class),
            mock(RunningHubGenerationService.class),
            mock(LibraryFileResolver.class));

    @BeforeEach
    void resetMocks() {
        org.mockito.Mockito.reset(store, pages, storage);
    }

    @Test
    void childrenAreScopedToTheParentPageAndPaginated() {
        ContentGeneration parent = generation("parent", "owner", "page-1", null);
        ContentGeneration child = generation("child", "owner", "page-1", "parent");
        when(store.find("parent")).thenReturn(Optional.of(new Hydrated(parent, List.of(), List.of())));
        when(store.queryChildren("owner", "page-1", "parent", null, 3)).thenReturn(List.of(child));
        when(store.hydrate(List.of(child))).thenReturn(List.of(new Hydrated(child, List.of(), List.of())));

        PagedResponse<GenerationResponse> response = service.children(owner, "page-1", "parent", null, 2);

        assertThat(response.items()).extracting(GenerationResponse::id).containsExactly("child");
        assertThat(response.nextCursor()).isNull();
        verify(store).queryChildren("owner", "page-1", "parent", null, 3);
    }

    @Test
    void childrenAreNotReturnedForAnotherUsersParent() {
        ContentGeneration parent = generation("parent", "someone-else", null, null);
        when(store.find("parent")).thenReturn(Optional.of(new Hydrated(parent, List.of(), List.of())));

        assertThatThrownBy(() -> service.children(owner, null, "parent", null, 10))
                .isInstanceOf(ResponseStatusException.class);

        verify(store, never()).queryChildren(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void libraryMediaIncludesItsGenerationLineage() {
        ContentOutput output = new ContentOutput(
                "generation:out:0", "generation", "owner", null, "image", 0, "output.png", null,
                "output.png", "image/png", "image", 120L, 10, 10, null, Instant.now());
        ContentGeneration generation = new ContentGeneration(
                "generation",
                "owner",
                null,
                2,
                ContentGeneration.Provider.OPENAI,
                ContentGeneration.MediaType.IMAGE,
                null,
                Map.of("prompt", "test"),
                List.of("input-id"),
                List.of(),
                null,
                ContentGeneration.Status.COMPLETED,
                null,
                Instant.now(),
                "parent",
                "parent-result");
        when(store.queryOutputs("owner", null, false, null, 11)).thenReturn(List.of(output));
        when(store.findGenerationsByIds("owner", null, false, List.of("generation")))
                .thenReturn(List.of(generation));
        ContentInput input = new ContentInput(
                "input-id", "generation", "owner", null, "image", 0, "input.png", null,
                "input.png", "image/png", "image", 100L, 10, 10, null, Instant.now(), null);
        when(store.hydrate(List.of(generation)))
                .thenReturn(List.of(new Hydrated(generation, List.of(input), List.of(output))));
        when(storage.publicUrl("output.png")).thenReturn("https://media.test/output.png");

        PagedResponse<MediaItemResponse> response = service.listMedia(owner, null, false, false, null, 10);

        assertThat(response.items()).singleElement().satisfies(item -> {
            assertThat(item.parentGenerationId()).isEqualTo("parent");
            assertThat(item.sourceCount()).isEqualTo(1);
        });
    }

    @Test
    void catalogIncludesWorkflowInputs() {
        RunningHubGenerationService runningHubService = mock(RunningHubGenerationService.class);
        ImageGenerationService imageService = mock(ImageGenerationService.class);
        GenerationService service = new GenerationService(
                store,
                pages,
                storage,
                imageService,
                runningHubService,
                mock(LibraryFileResolver.class));
        
        // Mock a workflow with inputs
        List<com.example.framepost.runninghub.WorkflowDefinition.InputDefinition> qwenInputs = List.of(
                new com.example.framepost.runninghub.WorkflowDefinition.InputDefinition(
                        "prompt", "textarea", "Prompt", true, null, null, 7000, null, null, null, null),
                new com.example.framepost.runninghub.WorkflowDefinition.InputDefinition(
                        "aspectRatio", "select", "Aspect ratio", true, null, null, null,
                        List.of("1:1 (Square)", "16:9 (Widescreen)"), "16:9 (Widescreen)", null, null)
        );
        
        com.example.framepost.runninghub.RunningHubGenerationService.WorkflowView qwenWorkflow =
                new com.example.framepost.runninghub.RunningHubGenerationService.WorkflowView(
                        "qwen-image-2-1", "Qwen Image 2.1", "Generate images with Qwen", "RH", "IMAGE",
                        true, qwenInputs, "image", "image/png");
        com.example.framepost.runninghub.RunningHubGenerationService.WorkflowView upscaleWorkflow =
                new com.example.framepost.runninghub.RunningHubGenerationService.WorkflowView(
                        "seedvr2-video-upscale", "SeedVR2 - Video Upscale", "Upscale a video", "RH", "UPSCALE",
                        true, List.of(), "video", "video/mp4");
        
        when(runningHubService.workflows()).thenReturn(List.of(qwenWorkflow, upscaleWorkflow));
        when(imageService.availableModels()).thenReturn(List.of("gpt-image-2.5-sunburst", "gpt-image-2.5-flare"));

        GenerationService.Catalog catalog = service.catalog();

        assertThat(catalog.generationTypes()).extracting(GenerationService.GenerationType::id)
                .containsExactly("image", "upscale");
        assertThat(catalog.generationTypes().get(1).mediaType()).isEqualTo("VIDEO");
        assertThat(catalog.generationTypes())
                .flatMap(GenerationService.GenerationType::providers)
                .filteredOn(p -> p.id().equals("qwen-image-2-1"))
                .singleElement()
                .satisfies(provider -> {
                    assertThat(provider.inputs()).hasSize(2);
                    assertThat(provider.inputs().get(0).name()).isEqualTo("prompt");
                    assertThat(provider.inputs().get(1).name()).isEqualTo("aspectRatio");
                    assertThat(provider.inputs().get(1).options()).contains("1:1 (Square)", "16:9 (Widescreen)");
                });
        assertThat(catalog.generationTypes())
                .filteredOn(type -> type.id().equals("image"))
                .singleElement()
                .satisfies(type -> {
                    var gptImage = type.providers().getFirst();
                    assertThat(gptImage.id()).isEqualTo("gpt-image");
                    assertThat(gptImage.inputs()).extracting(
                            com.example.framepost.runninghub.WorkflowDefinition.InputDefinition::name)
                            .containsExactly("prompt", "model", "size", "quality", "count");
                    assertThat(gptImage.inputs().get(1).options())
                            .containsExactly("gpt-image-2.5-sunburst", "gpt-image-2.5-flare");
                    assertThat(gptImage.inputs().get(2).defaultValue()).isEqualTo("auto");
                    assertThat(gptImage.inputs().get(4).options()).containsExactly("1", "2", "3", "4");
                });
    }

    @Test
    void estimatesExactRunningHubHistoryInUsd() {
        ContentGeneration first = runningHubGeneration("first", "0.160");
        ContentGeneration second = runningHubGeneration("second", "0.157");
        when(store.queryGenerationsForEstimate("owner", "page-1", "minimax-h3-ff-image-to-video"))
                .thenReturn(List.of(first, second));

        GenerationService.GenerationEstimate estimate = service.estimateRunningHub(
                owner, "page-1", "minimax-h3-ff-image-to-video", "default",
                Map.of("workflowKey", "minimax-h3-ff-image-to-video", "instanceType", "default",
                        "duration", "10", "longestSide", "1920", "aspectRatio", "9:16"));

        assertThat(estimate.estimatedUsd()).isEqualByComparingTo("0.1585");
        assertThat(estimate.sampleCount()).isEqualTo(2);
        assertThat(estimate.basis()).isEqualTo("EXACT_HISTORICAL_AVERAGE");
    }

    @Test
    void relaxesMatchAndUsesMedianWhenNoExactHistory() {
        ContentGeneration low = runningHubGeneration("low", "0.100", "9:16");
        ContentGeneration mid = runningHubGeneration("mid", "0.110", "1:1");
        ContentGeneration outlier = runningHubGeneration("outlier", "0.900", "16:9");
        ContentGeneration otherDuration = runningHubGeneration("other", "0.010", "2:3", "3");
        when(store.queryGenerationsForEstimate("owner", "page-1", "minimax-h3-ff-image-to-video"))
                .thenReturn(List.of(low, mid, outlier, otherDuration));

        GenerationService.GenerationEstimate estimate = service.estimateRunningHub(
                owner, "page-1", "minimax-h3-ff-image-to-video", "default",
                Map.of("duration", "10", "longestSide", "1920", "aspectRatio", "keep"));

        assertThat(estimate.basis()).isEqualTo("SAME_DURATION_RESOLUTION_HISTORICAL_MEDIAN");
        assertThat(estimate.estimatedUsd()).isEqualByComparingTo("0.110");
        assertThat(estimate.sampleCount()).isEqualTo(3);
    }

    @Test
    void prefersCatalogueOverRunningHubHistory() {
        CostCatalogEntryRepository catalogRepository = mock(CostCatalogEntryRepository.class);
        CostCatalogService catalog = new CostCatalogService(catalogRepository);
        GenerationService priced = new GenerationService(store, pages, storage,
                mock(ImageGenerationService.class), mock(RunningHubGenerationService.class),
                mock(LibraryFileResolver.class), null, catalog);
        String key = "minimax-h3-ff-image-to-video";
        String combination = "instanceType=default|duration=10|longestSide=1920|aspectRatio=9:16";
        when(catalogRepository.findByCatalogKeyAndDimensionsKey(key, combination)).thenReturn(Optional.of(
                new CostCatalogEntry(null, key, combination, Map.of(), new BigDecimal("0.2000"), "admin", Instant.now(), CostCatalogEntry.PriceAccuracy.ACCURATE)));
        when(store.queryGenerationsForEstimate("owner", "page-1", key)).thenReturn(List.of(
                runningHubGeneration("first", "0.160")));

        GenerationService.GenerationEstimate estimate = priced.estimateRunningHub(
                owner, "page-1", key, "default",
                Map.of("duration", "10", "longestSide", "1920", "aspectRatio", "9:16"));

        assertThat(estimate.estimatedUsd()).isEqualByComparingTo("0.2000");
        assertThat(estimate.basis()).isEqualTo("CATALOG");
    }

    private static ContentGeneration runningHubGeneration(String id, String amount) {
        return runningHubGeneration(id, amount, "9:16");
    }

    private static ContentGeneration runningHubGeneration(String id, String amount, String aspectRatio) {
        return runningHubGeneration(id, amount, aspectRatio, "10");
    }

    private static ContentGeneration runningHubGeneration(
            String id, String amount, String aspectRatio, String duration
    ) {
        return new ContentGeneration(
                id, "owner", "page-1", 2, ContentGeneration.Provider.RUNNINGHUB,
                ContentGeneration.MediaType.VIDEO, "minimax-h3-ff-image-to-video",
                Map.of("duration", duration, "longestSide", "1920", "aspectRatio", aspectRatio),
                List.of(), List.of(),
                new ContentGeneration.ProviderMetadata("task-" + id, "default",
                        new RunningHubUsage(amount, null, "641", null, Instant.now())),
                ContentGeneration.Status.COMPLETED, null, Instant.now(), null, null);
    }

    private static ContentGeneration generation(
            String id, String userId, String pageId, String parentGenerationId
    ) {
        return new ContentGeneration(
                id,
                userId,
                pageId,
                2,
                ContentGeneration.Provider.OPENAI,
                ContentGeneration.MediaType.IMAGE,
                null,
                Map.of("prompt", "test"),
                List.of(),
                List.of(),
                null,
                ContentGeneration.Status.COMPLETED,
                null,
                Instant.now(),
                parentGenerationId,
                parentGenerationId == null ? null : "parent-result");
    }
}
