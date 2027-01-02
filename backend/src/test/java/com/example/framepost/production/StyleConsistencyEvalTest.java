package com.example.framepost.production;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.example.framepost.asset.Asset;
import com.example.framepost.asset.AssetLinkService;
import com.example.framepost.asset.AssetService;
import com.example.framepost.auth.User;
import com.example.framepost.format.StyleBible;
import com.example.framepost.page.Page;
import com.example.framepost.page.PageService;
import com.example.framepost.storage.StorageService;

/**
 * A fixed set of requests that must all reach the generator with the same character and style. It checks what is
 * sent, not what a model draws, so it makes no paid calls.
 */
class StyleConsistencyEvalTest {

    private record Case(String request, boolean video, String productionId, String look) {
    }

    private static final List<Case> CASES = List.of(
            new Case("Mo jumps off the quay", false, null, "Inked watercolour"),
            new Case("Close-up of Mo asleep", false, null, "Inked watercolour"),
            new Case("Mo walks home in the rain", true, null, "Inked watercolour"),
            new Case("Mo at the market", false, "d1", "Cold neon"),
            new Case("Mo waves goodbye", true, "d1", "Cold neon"));

    @Test
    void everyGenerationCarriesTheSameCharacterAndStyle() {
        User user = new User("u1", "user", "x", Instant.EPOCH);
        PageService pages = mock(PageService.class);
        ProductionService productions = mock(ProductionService.class);
        AssetService assets = mock(AssetService.class);
        StyleBible card = new StyleBible("Inked watercolour", "Slow drift", "Gentle", List.of("text on screen"),
                "9:16", null, List.of(), List.of(), "", 1, "", "Teal and rust", List.of("soft edges"),
                List.of("palette"));
        Page page = mock(Page.class);
        when(page.styleBible()).thenReturn(card);
        when(pages.get(user, "p1")).thenReturn(page);
        when(productions.load(user, "p1", "d1")).thenReturn(new Production("d1", "u1", "p1", "Night", null,
                List.of(), Instant.EPOCH, Instant.EPOCH, null, "", "", Production.Status.DRAFT,
                Map.of("look", "Cold neon", "palette", "Pink"), 0L, List.of()));
        when(assets.entity(user, "p1", "mo")).thenReturn(new Asset("mo", "u1", "p1", Asset.Type.CHARACTER, "Mo",
                "A grey cat with one white ear", List.of(new Asset.Reference("r1", "assets/mo.png", null, null,
                        true)), List.of(), 0L, Instant.EPOCH, Instant.EPOCH));
        var composer = new GenerationPromptComposer(pages, productions, assets, mock(AssetLinkService.class),
                mock(StorageService.class));

        for (Case sample : CASES) {
            var result = composer.compose(user, "p1", sample.productionId(), sample.request(), List.of("mo"),
                    sample.video(), 0);
            String prompt = result.prompt();

            assertTrue(prompt.startsWith(sample.request()), prompt);
            assertTrue(prompt.contains("Character Mo: A grey cat with one white ear"), prompt);
            assertTrue(prompt.contains("Look: " + sample.look()), prompt);
            assertTrue(prompt.contains("Palette: Teal and rust"), prompt);
            assertTrue(prompt.contains("Never: text on screen"), prompt);
            assertTrue(prompt.contains("Always: soft edges"), prompt);
            assertEquals(sample.video(), prompt.contains("Motion: Slow drift"), prompt);
            assertFalse(prompt.contains("Pink"), prompt);
            assertEquals(List.of("asset:mo"), result.imageRefs());
        }
    }
}
