package com.example.framepost.episode;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.List;

import com.example.framepost.asset.Asset;
import com.example.framepost.format.StyleBible;
import com.example.framepost.format.StyleChoices;
import com.example.framepost.production.CreativePlan;

import org.junit.jupiter.api.Test;

class PromptComposerTest {

    private static Asset asset(String id, Asset.Type type, String name) {
        return new Asset(id, "user", "page", type, name, name + " description", List.of(), List.of(), 0L,
                Instant.EPOCH, Instant.EPOCH);
    }

    @Test
    void putsTheLocationFirstAndDropsReferencesThatHaveNoSlot() {
        List<Asset> assets = List.of(
                asset("prop", Asset.Type.PROP, "Cup"),
                asset("c1", Asset.Type.CHARACTER, "A"),
                asset("c2", Asset.Type.CHARACTER, "B"),
                asset("c3", Asset.Type.CHARACTER, "C"),
                asset("c4", Asset.Type.CHARACTER, "D"),
                asset("c5", Asset.Type.CHARACTER, "E"),
                asset("home", Asset.Type.LOCATION, "Home"));

        List<String> ordered = PromptComposer.referenceOrder(
                        List.of("prop", "c2", "c1", "missing", "c2", "c3", "c4", "c5", "home"), assets)
                .stream().map(Asset::id).toList();

        assertEquals(List.of("home", "c2", "c1", "c3", "c4", "c5"), ordered);
    }

    @Test
    void numbersReferencesInSlotOrderAndSkipsEmptyCardFields() {
        StyleBible card = new StyleBible("Inked", "", "", List.of("text", "logos"), "9:16", StyleChoices.AUTO,
                List.of(), List.of(), "", 1);
        CreativePlan.Clip clip = new CreativePlan.Clip("1", 1, "Pours tea", "", List.of(), 5, null, null, null);

        String prompt = PromptComposer.videoPrompt(card, clip,
                List.of(asset("home", Asset.Type.LOCATION, "Home"), asset("c1", Asset.Type.CHARACTER, "Mia")),
                true);

        assertEquals("""
                Image 1 is the location Home: Home description
                Image 2 is Mia: Mia description
                Keep each one exactly as shown in its image.
                Style: Inked
                Action: Pours tea
                Never: text, logos""", prompt);
    }
}
