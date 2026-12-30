package com.example.framepost.cost;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.cost.CostCatalogEntry.PriceAccuracy;
import com.example.framepost.generation.ContentGeneration;
import com.example.framepost.image.ImageUsage;
import com.example.framepost.runninghub.RunningHubUsage;

class PriceSyncServiceTest {

    private static final String GPT_KEY = "gpt-image";
    private static final Map<String, String> GPT_INPUTS = Map.of(
            "model", "gpt-image-2.5-flare",
            "size", "1024x1024",
            "quality", "medium",
            "count", "2");
    private static final String GPT_KEY_WITH_ATTACHMENT =
            "model=gpt-image-2.5-flare|size=1024x1024|quality=medium|hasAttachment=true";

    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final CostCatalogEntryRepository entries = mock(CostCatalogEntryRepository.class);
    private final CostCatalogService costCatalog = new CostCatalogService(entries);
    private final PriceSyncService service = new PriceSyncService(mongo, costCatalog);

    @Test
    void previewUsesPerImageAverageAndDerivesReferenceDimensionFromInputIds() {
        when(mongo.find(any(Query.class), eq(ContentGeneration.class))).thenReturn(List.of(
                openAi("first", GPT_INPUTS, List.of("reference"), List.of("out-1", "out-2"), "0.12"),
                openAi("second", GPT_INPUTS, List.of("reference"), List.of("out-3"), "0.09"),
                openAi("third", GPT_INPUTS, List.of(), List.of("out-4"), "0.10")));

        PriceSyncService.Preview preview = service.preview(GPT_KEY, null);

        PriceSyncService.Row attached = row(preview, GPT_KEY_WITH_ATTACHMENT);
        assertThat(attached.observedUsd()).isEqualTo("0.070");
        assertThat(attached.generations()).isEqualTo(2);
        assertThat(attached.images()).isEqualTo(3);
        assertThat(attached.min()).isEqualTo("0.060");
        assertThat(attached.max()).isEqualTo("0.090");
        assertThat(row(preview,
                "model=gpt-image-2.5-flare|size=1024x1024|quality=medium|hasAttachment=false")
                .observedUsd()).isEqualTo("0.100");
    }

    @Test
    void previewFallsBackToRequestedImageCountWhenOutputsAreMissing() {
        when(mongo.find(any(Query.class), eq(ContentGeneration.class))).thenReturn(List.of(
                openAi("no-output-files", GPT_INPUTS, List.of(), List.of(), "0.10")));

        PriceSyncService.Preview preview = service.preview(GPT_KEY, null);

        assertThat(preview.rows()).singleElement().satisfies(row -> {
            assertThat(row.images()).isEqualTo(2);
            assertThat(row.observedUsd()).isEqualTo("0.050");
        });
    }

    @Test
    void previewReportsNoCostMissingDimensionsAndUnsupportedValuesSeparately() {
        Map<String, String> missingSize = new java.util.HashMap<>(GPT_INPUTS);
        missingSize.remove("size");
        when(mongo.find(any(Query.class), eq(ContentGeneration.class))).thenReturn(List.of(
                openAi("no-cost", GPT_INPUTS, List.of(), List.of("out-1"), null),
                openAi("missing", missingSize, List.of(), List.of("out-2"), "0.1"),
                openAi("unsupported", with(GPT_INPUTS, "size", "512x512"),
                        List.of(), List.of("out-3"), "0.1")));

        PriceSyncService.Preview preview = service.preview(GPT_KEY, null);

        assertThat(preview.scanned()).isEqualTo(3);
        assertThat(preview.used()).isZero();
        assertThat(preview.skippedNoCost()).isEqualTo(1);
        assertThat(preview.skippedMissingDimension()).isEqualTo(1);
        assertThat(preview.skippedUnsupportedValue()).isEqualTo(1);
        assertThat(preview.rows()).isEmpty();
    }

    @Test
    void accuratePricesAreProtectedUnlessOverwriteIsRequested() {
        CostCatalogEntry accurate = new CostCatalogEntry(null, GPT_KEY, GPT_KEY_WITH_ATTACHMENT,
                Map.of("model", "gpt-image-2.5-flare", "size", "1024x1024",
                        "quality", "medium", "hasAttachment", "true"),
                new BigDecimal("0.050000"), "admin", Instant.now(), PriceAccuracy.ACCURATE);
        when(entries.findByCatalogKey(GPT_KEY)).thenReturn(List.of(accurate));
        when(mongo.find(any(Query.class), eq(ContentGeneration.class))).thenReturn(List.of(
                openAi("observed", GPT_INPUTS, List.of("reference"), List.of("out-1", "out-2"), "0.12")));

        PriceSyncService.Preview preview = service.preview(GPT_KEY, null);

        assertThat(row(preview, GPT_KEY_WITH_ATTACHMENT).action()).isEqualTo(PriceSyncService.Action.PROTECTED);
        PriceSyncService.ApplyResult protectedResult = service.apply(GPT_KEY,
                new PriceSyncService.ApplyRequest(List.of(GPT_KEY_WITH_ATTACHMENT), null, false), "admin");
        assertThat(protectedResult.applied()).isZero();

        PriceSyncService.ApplyResult overwritten = service.apply(GPT_KEY,
                new PriceSyncService.ApplyRequest(List.of(GPT_KEY_WITH_ATTACHMENT), null, true), "admin");

        assertThat(overwritten.applied()).isEqualTo(1);
        org.mockito.ArgumentCaptor<Iterable<CostCatalogEntry>> saved =
                org.mockito.ArgumentCaptor.forClass(Iterable.class);
        verify(entries, times(2)).saveAll(saved.capture());
        List<Iterable<CostCatalogEntry>> saves = saved.getAllValues();
        assertThat(saves.getFirst()).isEmpty();
        assertThat(saves.getLast()).singleElement().satisfies(entry -> {
            assertThat(entry.amountUsd()).isEqualByComparingTo("0.060");
            assertThat(entry.priceAccuracy()).isEqualTo(PriceAccuracy.ESTIMATE);
        });
    }

    @Test
    void blankRunningHubInstanceTypeResolvesToDefault() {
        when(mongo.find(any(Query.class), eq(ContentGeneration.class))).thenReturn(List.of(runningHub(
                "workflow", "qwen-image-2-1",
                Map.of("longestSide", "1024", "aspectRatio", "1:1"), "  ", "0.25")));

        PriceSyncService.Preview preview = service.preview("qwen-image-2-1", null);

        assertThat(preview.used()).isEqualTo(1);
        assertThat(preview.rows()).singleElement().satisfies(row -> {
            assertThat(row.dimensions()).containsEntry("instanceType", "default");
            assertThat(row.observedUsd()).isEqualTo("0.250");
        });
    }

    @Test
    void observedPricesRoundHalfUpToThreeDecimalPlaces() {
        when(mongo.find(any(Query.class), eq(ContentGeneration.class))).thenReturn(List.of(runningHub(
                "rounded", "qwen-image-2-1",
                Map.of("longestSide", "1024", "aspectRatio", "1:1"), "default", "0.16623000")));

        PriceSyncService.Preview preview = service.preview("qwen-image-2-1", null);

        assertThat(preview.rows()).singleElement().satisfies(row -> {
            assertThat(row.observedUsd()).isEqualTo("0.166");
            assertThat(row.min()).isEqualTo("0.166");
            assertThat(row.max()).isEqualTo("0.166");
        });
    }

    @Test
    void previewQueryIncludesCreatedAtFilterForPositiveDays() {
        when(mongo.find(any(Query.class), eq(ContentGeneration.class))).thenReturn(List.of());

        service.preview("qwen-image-2-1", 30);

        org.mockito.ArgumentCaptor<Query> query = org.mockito.ArgumentCaptor.forClass(Query.class);
        verify(mongo).find(query.capture(), eq(ContentGeneration.class));
        Document createdAt = (Document) ((List<?>) query.getValue().getQueryObject().get("$and")).stream()
                .map(Document.class::cast)
                .filter(clause -> clause.containsKey("createdAt"))
                .findFirst().orElseThrow().get("createdAt");
        assertThat(createdAt).containsKey("$gte");
        assertThat(createdAt.get("$gte")).isInstanceOf(Instant.class);
        assertThat(query.getValue().getQueryObject().toString()).contains("COMPLETED", "qwen-image-2-1");
    }

    @Test
    void nonPositiveDaysAreRejected() {
        assertThatThrownBy(() -> service.preview(GPT_KEY, 0))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(error -> ((ResponseStatusException) error).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void applyCountsUnknownAndUnobservedSelections() {
        when(mongo.find(any(Query.class), eq(ContentGeneration.class))).thenReturn(List.of());

        PriceSyncService.ApplyResult result = service.apply(GPT_KEY,
                new PriceSyncService.ApplyRequest(List.of(
                        "not-a-catalogue-key",
                        "model=gpt-image-2.5-flare|size=auto|quality=medium|hasAttachment=false"),
                        null, false), "admin");

        assertThat(result.applied()).isZero();
        assertThat(result.ignoredUnknown()).isEqualTo(1);
        assertThat(result.ignoredUnobserved()).isEqualTo(1);
    }

    private static PriceSyncService.Row row(PriceSyncService.Preview preview, String dimensionsKey) {
        return preview.rows().stream()
                .filter(item -> item.dimensionsKey().equals(dimensionsKey))
                .findFirst().orElseThrow();
    }

    private static ContentGeneration openAi(
            String id, Map<String, String> inputs, List<String> inputIds, List<String> outputIds, String cost
    ) {
        BigDecimal costUsd = cost == null ? null : new BigDecimal(cost);
        return new ContentGeneration(id, "user", null, 2, ContentGeneration.Provider.OPENAI,
                ContentGeneration.MediaType.IMAGE, null, inputs, inputIds, outputIds,
                new ContentGeneration.ProviderMetadata(null, null, null,
                        new ImageUsage(0, 0, 0, 0, costUsd)),
                ContentGeneration.Status.COMPLETED, null, Instant.now(), null, null);
    }

    private static ContentGeneration runningHub(
            String id, String workflowKey, Map<String, String> inputs, String instanceType, String cost
    ) {
        return new ContentGeneration(id, "user", null, 2, ContentGeneration.Provider.RUNNINGHUB,
                ContentGeneration.MediaType.IMAGE, workflowKey, inputs, List.of(), List.of(),
                new ContentGeneration.ProviderMetadata(null, instanceType,
                        new RunningHubUsage(cost, null, null, null, Instant.now())),
                ContentGeneration.Status.COMPLETED, null, Instant.now(), null, null);
    }

    private static Map<String, String> with(Map<String, String> source, String key, String value) {
        Map<String, String> copy = new java.util.HashMap<>(source);
        copy.put(key, value);
        return copy;
    }
}
