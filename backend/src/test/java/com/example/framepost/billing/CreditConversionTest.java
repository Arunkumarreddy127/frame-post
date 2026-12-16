package com.example.framepost.billing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import com.example.framepost.generation.ContentGeneration;
import com.example.framepost.generation.ContentGeneration.MediaType;
import com.example.framepost.generation.ContentGeneration.Provider;
import com.example.framepost.generation.ContentGeneration.ProviderMetadata;
import com.example.framepost.generation.ContentGeneration.Status;
import com.example.framepost.runninghub.RunningHubUsage;

class CreditConversionTest {

    private final CreditConversion conversion =
            new CreditConversion(new BillingProperties(new BigDecimal("16"), new BigDecimal("90"), 0, 0, new BigDecimal("200")));

    @Test
    void oneUsdIs1440CreditsByDefault() {
        assertEquals(1440, conversion.creditsPerUsd().longValueExact());
        assertEquals(1440L, conversion.creditsForUsd(BigDecimal.ONE));
    }

    @Test
    void costsRoundUpToWholeCredits() {
        assertEquals(2L, conversion.creditsForUsd(new BigDecimal("0.0008")));
        assertEquals(0L, conversion.creditsForUsd(BigDecimal.ZERO));
    }

    @Test
    void unpricedHasNoCredits() {
        assertNull(conversion.creditsForUsd(null));
        assertThrows(IllegalArgumentException.class, () -> conversion.creditsForUsd(new BigDecimal("-1")));
    }

    @Test
    void markupMultipliesCost() {
        assertEquals(4320L, conversion.creditsForUsd(new BigDecimal("1"), new BigDecimal("200")));
        assertEquals(1440L, conversion.creditsForUsd(new BigDecimal("1"), new BigDecimal("0")));
        assertEquals(2160L, conversion.creditsForUsd(new BigDecimal("1"), new BigDecimal("50")));
    }

    @Test
    void markupAppliesWithRounding() {
        assertEquals(432L, conversion.creditsForUsd(new BigDecimal("0.1"), new BigDecimal("200")));
    }

    @Test
    void unpricedWithMarkupIsStillNull() {
        assertNull(conversion.creditsForUsd(null, new BigDecimal("200")));
    }

    @Test
    void backfillKeepsPricedRowsAndSkipsUnpriced() {
        var backfill = new GenerationBillingBackfill(null, conversion, null);
        GenerationBilling priced = backfill.toBilling(generation(new RunningHubUsage("0.5", "10", "30", null, null)));
        assertEquals(720L, priced.actual().credits());
        assertEquals(30_000L, priced.billableDurationMs());
        assertEquals(GenerationBilling.Source.BACKFILL, priced.source());
        assertNull(priced.estimate());
        assertNull(backfill.toBilling(generation(new RunningHubUsage(null, null, null, null, null))));
        assertNull(backfill.toBilling(generation(new RunningHubUsage("n/a", null, null, null, null))));
    }

    private static ContentGeneration generation(RunningHubUsage usage) {
        return new ContentGeneration("g1", "u1", "p1", 2, Provider.RUNNINGHUB, MediaType.VIDEO, "wf", null, null,
                null, new ProviderMetadata("task", "default", usage), Status.COMPLETED, null, Instant.now(), null,
                null);
    }
}
