package com.example.framepost.format;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.Test;

class DirectionServiceTest {

    private static final StyleBible CARD = new StyleBible("My look", "Old motion", "Old tone", List.of(),
            "9:16", StyleChoices.AUTO, List.of("look"), List.of(), "", 3);

    @Test
    void aNewDropdownPickFillsTheFieldUnlessTheUserAlsoRewroteIt() {
        StyleChoices choices = new StyleChoices("vivid-anime", List.of(), "my own mood", null);
        var request = new DirectionService.CardRequest("My look", "Old motion", "Typed tone", null, "9:16",
                choices, null, 3L);

        StyleBible merged = DirectionService.merge(CARD, request, new StyleOptions());

        assertTrue(merged.look().startsWith("Vivid anime style"));
        assertEquals("Typed tone", merged.tone());
        assertEquals(List.of("tone"), merged.editedFields());
        assertEquals(4, merged.version());
    }

    @Test
    void redraftingKeepsEditedAndChosenFields() throws Exception {
        StyleBible existing = new StyleBible("My look", "Old motion", "Chosen tone", List.of(), "9:16",
                new StyleChoices(null, List.of(), "cozy", null), List.of("look"), List.of(), "", 3);
        var draft = new ObjectMapper().readTree("""
                {"card":{"look":"New look","motion":"New motion","tone":"New tone",
                         "never":["logos"],"aspectRatio":"1:1"},"conflicts":[]}""");

        StyleBible full = DirectionService.apply(existing, draft, "idea", null);
        StyleBible single = DirectionService.apply(existing, draft, "idea", "look");

        assertEquals("My look", full.look());
        assertEquals("New motion", full.motion());
        assertEquals("Chosen tone", full.tone());
        assertEquals("New look", single.look());
        assertEquals("Old motion", single.motion());
        assertEquals(List.of(), single.editedFields());
    }
}
