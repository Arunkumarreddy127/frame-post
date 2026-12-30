package com.example.framepost.cost;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.cost.CostCatalogService.EntryUpdate;
import com.example.framepost.cost.CostCatalogService.SaveRequest;

class CostCatalogServiceTest {

    private static final String GPT_KEY = "gpt-image";
    private static final String GPT_COMBINATION =
            "model=gpt-image-2.5-flare|size=auto|quality=low|hasAttachment=false";
    private static final Map<String, String> GPT_PARAMS = Map.of(
            "model", "gpt-image-2.5-flare", "size", "auto", "quality", "low", "hasAttachment", "false");

    private final CostCatalogEntryRepository repository = mock(CostCatalogEntryRepository.class);
    private final CostCatalogService service = new CostCatalogService(repository);

    @Test
    void estimateMultipliesUnitPriceByCount() {
        when(repository.findByCatalogKeyAndDimensionsKey(GPT_KEY, GPT_COMBINATION))
                .thenReturn(Optional.of(entry(GPT_KEY, GPT_COMBINATION, "0.0425")));

        CostCatalogService.CatalogPrice price = service.estimate(GPT_KEY,
                withParam(GPT_PARAMS, "count", "3"));

        assertThat(price.unitUsd()).isEqualByComparingTo("0.0425");
        assertThat(price.count()).isEqualTo(3);
        assertThat(price.totalUsd()).isEqualByComparingTo("0.1275");
    }

    @Test
    void unpricedCombinationReturnsNullInsteadOfZero() {
        when(repository.findByCatalogKeyAndDimensionsKey(GPT_KEY, GPT_COMBINATION)).thenReturn(Optional.empty());

        CostCatalogService.CatalogPrice price = service.estimate(GPT_KEY, GPT_PARAMS);

        assertThat(price.unitUsd()).isNull();
        assertThat(price.totalUsd()).isNull();
    }

    @Test
    void estimateRejectsValuesOutsideTheCatalogue() {
        assertThatThrownBy(() -> service.estimate(GPT_KEY, withParam(GPT_PARAMS, "quality", "ultra")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Unsupported quality");
    }

    @Test
    void gptImageCatalogueIncludesMediumAndMaxQuality() {
        CostCatalogDefinition definition = CostCatalogRegistry.find(GPT_KEY).orElseThrow();

        assertThat(definition.combinationCount()).isEqualTo(96);
        assertThat(definition.dimensions().stream()
                .filter(dimension -> dimension.name().equals("quality"))
                .findFirst().orElseThrow().values()).contains("medium", "max");
    }

    @Test
    void unitPriceIsEmptyForIncompleteInputs() {
        assertThat(service.unitPrice("minimax-h3-ff-image-to-video", Map.of("duration", "8"))).isEmpty();
    }

    @Test
    void seedVr2CatalogueUsesSupportedComputeTiersAndResolutions() {
        CostCatalogDefinition definition = CostCatalogRegistry.find("seedvr2-video-upscale").orElseThrow();

        assertThat(definition.provider()).isEqualTo("RUNNINGHUB");
        assertThat(definition.generationType()).isEqualTo("VIDEO");
        assertThat(definition.combinationCount()).isEqualTo(9);
        assertThat(CostCatalogService.resolve(definition,
                Map.of("instanceType", "default", "resolution", "2160")))
                .containsEntry("resolution", "2160");
    }

    @Test
    void invalidBatchWritesNothing() {
        when(repository.findByCatalogKey(GPT_KEY)).thenReturn(List.of());
        SaveRequest request = new SaveRequest(List.of(
                new EntryUpdate(GPT_PARAMS, "0.04", CostCatalogEntry.PriceAccuracy.ACCURATE),
                new EntryUpdate(withParam(GPT_PARAMS, "size", "1024x1024"), "-1", CostCatalogEntry.PriceAccuracy.ESTIMATE)));

        assertThatThrownBy(() -> service.save(GPT_KEY, request, "admin"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("negative");

        verify(repository, never()).saveAll(anyList());
        verify(repository, never()).deleteAll(anyList());
    }

    @Test
    void blankAmountClearsExistingPriceAndUnchangedAmountIsNotRewritten() {
        CostCatalogEntry priced = entry(GPT_KEY, GPT_COMBINATION, "0.04");
        CostCatalogEntry other = entry(GPT_KEY,
                "model=gpt-image-2.5-flare|size=1024x1024|quality=low|hasAttachment=false", "0.05");
        when(repository.findByCatalogKey(GPT_KEY)).thenReturn(List.of(priced, other));
        SaveRequest request = new SaveRequest(List.of(
                new EntryUpdate(GPT_PARAMS, "", CostCatalogEntry.PriceAccuracy.ESTIMATE),
                new EntryUpdate(withParam(GPT_PARAMS, "size", "1024x1024"), "0.0500", CostCatalogEntry.PriceAccuracy.ESTIMATE)));

        service.save(GPT_KEY, request, "admin");

        verify(repository).deleteAll(List.of(priced));
        verify(repository).saveAll(List.of());
    }

    @Test
    void progressiveMatchReturnsExactMatchFirst() {
        String videoKey = "video-gen";
        Map<String, String> exactParams = Map.of("duration", "60", "longestSide", "1920", "instanceType", "default");
        CostCatalogEntry exact = entryWithDimensions(videoKey, "duration=60|longestSide=1920|instanceType=default", 
                Map.of("duration", "60", "longestSide", "1920", "instanceType", "default"), "2.50");
        CostCatalogEntry resolution = entryWithDimensions(videoKey, "longestSide=1920|instanceType=default", 
                Map.of("longestSide", "1920", "instanceType", "default"), "2.00");
        
        when(repository.findByCatalogKey(videoKey)).thenReturn(List.of(exact, resolution));

        List<CostCatalogEntry> matched = service.estimateByProgressiveMatch(videoKey, exactParams);

        assertThat(matched).containsExactly(exact);
    }

    @Test
    void progressiveMatchFallsBackToDurationResolution() {
        String videoKey = "video-gen";
        Map<String, String> requestParams = Map.of("duration", "60", "longestSide", "1920", "instanceType", "default", "prompt", "test");
        CostCatalogEntry durationResolution = entryWithDimensions(videoKey, "duration=60|longestSide=1920|instanceType=default", 
                Map.of("duration", "60", "longestSide", "1920", "instanceType", "default"), "2.50");
        CostCatalogEntry resolution = entryWithDimensions(videoKey, "longestSide=1920|instanceType=default", 
                Map.of("longestSide", "1920", "instanceType", "default"), "2.00");
        
        when(repository.findByCatalogKey(videoKey)).thenReturn(List.of(durationResolution, resolution));

        List<CostCatalogEntry> matched = service.estimateByProgressiveMatch(videoKey, requestParams);

        assertThat(matched).containsExactly(durationResolution);
    }

    @Test
    void progressiveMatchFallsBackToResolutionOnly() {
        String videoKey = "video-gen";
        Map<String, String> requestParams = Map.of("duration", "30", "longestSide", "1920", "instanceType", "default");
        CostCatalogEntry resolution = entryWithDimensions(videoKey, "longestSide=1920|instanceType=default", 
                Map.of("longestSide", "1920", "instanceType", "default"), "2.00");
        CostCatalogEntry other = entryWithDimensions(videoKey, "duration=60|instanceType=default", 
                Map.of("duration", "60", "instanceType", "default"), "2.50");
        
        when(repository.findByCatalogKey(videoKey)).thenReturn(List.of(resolution, other));

        List<CostCatalogEntry> matched = service.estimateByProgressiveMatch(videoKey, requestParams);

        assertThat(matched).containsExactly(resolution);
    }

    @Test
    void progressiveMatchReturnsEmptyWhenNoPricesFound() {
        String videoKey = "video-gen";
        Map<String, String> requestParams = Map.of("duration", "90", "longestSide", "2560", "instanceType", "default");
        
        when(repository.findByCatalogKey(videoKey)).thenReturn(List.of());

        List<CostCatalogEntry> matched = service.estimateByProgressiveMatch(videoKey, requestParams);

        assertThat(matched).isEmpty();
    }

    private static Map<String, String> withParam(Map<String, String> params, String name, String value) {
        var copy = new java.util.HashMap<>(params);
        copy.put(name, value);
        return copy;
    }

    private static CostCatalogEntry entry(String catalogKey, String dimensionsKey, String amount) {
        return new CostCatalogEntry(null, catalogKey, dimensionsKey, Map.of(),
                new BigDecimal(amount), "admin", Instant.now(), CostCatalogEntry.PriceAccuracy.ESTIMATE);
    }

    private static CostCatalogEntry entryWithDimensions(String catalogKey, String dimensionsKey, 
            Map<String, String> dimensions, String amount) {
        return new CostCatalogEntry(null, catalogKey, dimensionsKey, dimensions,
                new BigDecimal(amount), "admin", Instant.now(), CostCatalogEntry.PriceAccuracy.ESTIMATE);
    }
}
