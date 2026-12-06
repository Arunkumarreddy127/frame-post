package com.example.framepost;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.Set;

import com.example.framepost.config.OpenAiProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "OPENAI_CREDITS_PER_USD=125",
        "OPENAI_GPT_6_2_SOL_OUTPUT_USD_PER_MILLION=12.50"
})
class FramepostApplicationTests {
    @Autowired
    private OpenAiProperties openAiProperties;

    @Test
    void contextLoads() {
        assertEquals(new BigDecimal("125"), openAiProperties.creditPricing().creditsPerUsd());
        assertTrue(openAiProperties.creditPricing().models().keySet().containsAll(Set.of(
                "gpt-6-luna", "gpt-6.2-sol", "gpt-6.1-terra")));
        assertEquals(
                new BigDecimal("12.50"),
                openAiProperties.creditPricing().models().get("gpt-6.2-sol").outputUsdPerMillion()
        );
    }
}
