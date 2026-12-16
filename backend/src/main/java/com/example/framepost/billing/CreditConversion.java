package com.example.framepost.billing;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.springframework.stereotype.Component;

/** Converts USD to whole credits. Costs always round up, so a generation never costs less than its price. */
@Component
public class CreditConversion {

    private final BillingProperties properties;

    public CreditConversion(BillingProperties properties) {
        this.properties = properties;
    }

    public BigDecimal creditsPerUsd() {
        return properties.creditsPerInr().multiply(properties.inrPerUsd());
    }

    /** Null in, null out: an unpriced generation has no credit amount. */
    public Long creditsForUsd(BigDecimal usd) {
        if (usd == null) {
            return null;
        }
        if (usd.signum() < 0) {
            throw new IllegalArgumentException("USD amount cannot be negative");
        }
        return usd.multiply(creditsPerUsd()).setScale(0, RoundingMode.CEILING).longValueExact();
    }

    /** Converts USD to credits with an optional markup percentage. Null in, null out. */
    public Long creditsForUsd(BigDecimal usd, BigDecimal markupPercent) {
        if (usd == null) {
            return null;
        }
        if (usd.signum() < 0) {
            throw new IllegalArgumentException("USD amount cannot be negative");
        }
        BigDecimal markedUpUsd = usd;
        if (markupPercent != null && markupPercent.signum() > 0) {
            markedUpUsd = usd.multiply(BigDecimal.ONE.add(markupPercent.divide(new BigDecimal("100"), 10, RoundingMode.HALF_UP)));
        }
        return markedUpUsd.multiply(creditsPerUsd()).setScale(0, RoundingMode.CEILING).longValueExact();
    }

    public GenerationBilling.Fx fx() {
        return new GenerationBilling.Fx(properties.creditsPerInr(), properties.inrPerUsd(), creditsPerUsd());
    }
}
