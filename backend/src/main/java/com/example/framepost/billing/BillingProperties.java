package com.example.framepost.billing;

import java.math.BigDecimal;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Credit conversion and billing job settings. 1 INR = {@code creditsPerInr} credits and
 * 1 USD = {@code inrPerUsd} INR, so 1 USD = {@code creditsPerInr * inrPerUsd} credits.
 */
@ConfigurationProperties(prefix = "framepost.billing")
public record BillingProperties(
        BigDecimal creditsPerInr,
        BigDecimal inrPerUsd,
        long reservationTimeoutMinutes,
        long renewalGraceDays,
        BigDecimal defaultMarkupPercent
) {
    public BillingProperties {
        creditsPerInr = creditsPerInr == null ? new BigDecimal("16") : creditsPerInr;
        inrPerUsd = inrPerUsd == null ? new BigDecimal("90") : inrPerUsd;
        reservationTimeoutMinutes = reservationTimeoutMinutes <= 0 ? 120 : reservationTimeoutMinutes;
        renewalGraceDays = renewalGraceDays <= 0 ? 7 : renewalGraceDays;
        defaultMarkupPercent = defaultMarkupPercent == null ? new BigDecimal("200") : defaultMarkupPercent;
        if (creditsPerInr.signum() <= 0 || inrPerUsd.signum() <= 0) {
            throw new IllegalArgumentException("CREDITS_PER_INR and INR_PER_USD must be positive");
        }
        if (defaultMarkupPercent.signum() < 0) {
            throw new IllegalArgumentException("DEFAULT_MARKUP_PERCENT must be non-negative");
        }
    }
}
