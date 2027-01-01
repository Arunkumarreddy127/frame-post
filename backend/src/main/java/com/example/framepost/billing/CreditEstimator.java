package com.example.framepost.billing;

import java.math.BigDecimal;

import org.springframework.stereotype.Service;

/** Converts provider cost estimates in USD to the credits a user would be charged. */
@Service
public class CreditEstimator {

    private final CreditConversion conversion;
    private final MarkupService markup;

    public CreditEstimator(CreditConversion conversion, MarkupService markup) {
        this.conversion = conversion;
        this.markup = markup;
    }

    /** Null when there is no price. */
    public Long credits(String workflowKey, BigDecimal usd) {
        return conversion.creditsForUsd(usd, markup.percentFor(workflowKey));
    }
}
