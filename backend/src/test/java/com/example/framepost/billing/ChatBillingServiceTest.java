package com.example.framepost.billing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.chat.ChatUsage;

class ChatBillingServiceTest {
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final CreditService credits = mock(CreditService.class);
    private final MarkupService markup = mock(MarkupService.class);
    private final ChatBillingService service = new ChatBillingService(mongo, credits,
            new CreditConversion(new BillingProperties(null, null, 0, 0, new BigDecimal("200"))), markup);

    @Test
    void chargesWholeCreditsRoundedUpAndRecordsIt() {
        when(markup.percentFor("chat")).thenReturn(new BigDecimal("0"));
        when(credits.charge("user", 8)).thenReturn(0L);

        // $0.0053 at 1,440 credits per USD is 7.63 credits
        ChatBilling billing = service.charge("user", "conv", "gpt-6-luna",
                new ChatUsage(100, 50, 150), new BigDecimal("0.0053"));

        assertEquals(8, billing.credits());
        verify(mongo).insert(billing);
        verify(credits).appendLedger(any());
    }

    @Test
    void recordsDebtWhenLotsCannotCoverTheCharge() {
        when(markup.percentFor("chat")).thenReturn(new BigDecimal("0"));
        when(credits.charge("user", 8)).thenReturn(3L);

        ChatBilling billing = service.charge("user", "conv", "gpt-6-luna",
                new ChatUsage(100, 50, 150), new BigDecimal("0.0053"));

        assertEquals(3, billing.debtCredits());
    }

    @Test
    void failureWithoutUsageChargesNothing() {
        when(markup.percentFor("chat")).thenReturn(new BigDecimal("0"));
        service.recordFailure("user", "conv", "gpt-6-luna", ChatUsage.zero(), BigDecimal.ZERO, "boom");

        verify(credits, never()).charge(any(), org.mockito.ArgumentMatchers.anyLong());
        verify(mongo).insert(any(ChatBilling.class));
    }

    @Test
    void failureStillChargesUsageAlreadyIncurred() {
        when(credits.charge("user", 8)).thenReturn(0L);

        ChatBilling billing = service.recordFailure("user", "conv", "gpt-6-luna",
                new ChatUsage(100, 50, 150), new BigDecimal("0.0053"), "cancelled");

        assertEquals(8, billing.credits());
        assertEquals(ChatBilling.Status.FAILED, billing.status());
    }

    @Test
    void requiresCredits() {
        when(credits.reserve("user", 0)).thenThrow(new ResponseStatusException(
                org.springframework.http.HttpStatus.PAYMENT_REQUIRED));

        assertThrows(ResponseStatusException.class, () -> service.requireCredits("user"));
    }
}
