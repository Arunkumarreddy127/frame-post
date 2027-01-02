package com.example.framepost.asset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class LinkRequestJsonTest {

    @Test
    void missingExcludedDefaultsToFalse() throws Exception {
        ObjectMapper mapper = new ObjectMapper()
                .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);

        AssetLinkService.LinkRequest request = mapper.readValue(
                """
                        {"assetId":"asset-1","role":"woman"}
                        """,
                AssetLinkService.LinkRequest.class);

        assertEquals("asset-1", request.assetId());
        assertEquals("woman", request.role());
        assertFalse(request.excluded());
    }
}
