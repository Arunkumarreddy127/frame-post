package com.example.framepost.script;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.example.framepost.script.ScriptContextProvider.AssetEntry;
import com.example.framepost.script.ScriptContextProvider.Idea;

class ScriptContextProviderTest {

    private final ScriptContextProvider provider = new ScriptContextProvider();

    @Test
    void includesModeBriefAssetsScriptAndSelection() {
        String text = provider.developerInstructions(
                ScriptMode.DRAFT,
                new Idea("A thief returns a stolen painting", "Noir", "2 minutes"),
                "INT. GALLERY - NIGHT",
                "MIRA hesitates.",
                List.of(new AssetEntry("Mira", AssetKind.CHARACTER, "Silver hair", true, true, true)));

        assertTrue(text.contains("Current mode: DRAFT"));
        assertTrue(text.contains("Logline: A thief returns a stolen painting"));
        assertTrue(text.contains("[CHARACTER] \"Mira\" - Silver hair (image attached)"));
        assertTrue(text.contains("<script>\nINT. GALLERY - NIGHT\n</script>"));
        assertTrue(text.contains("<selection>\nMIRA hesitates.\n</selection>"));
    }

    @Test
    void omitsEmptySections() {
        String text = provider.developerInstructions(ScriptMode.IDEATE, new Idea(" ", null, ""), "", null, List.of());

        assertFalse(text.contains("FILM BRIEF"));
        assertFalse(text.contains("ASSETS"));
        assertFalse(text.contains("<selection>"));
        assertTrue(text.contains("(The script is empty.)"));
    }

    @Test
    void keepsTheEndOfAVeryLongScript() {
        String script = "START" + "x".repeat(ScriptContextProvider.MAX_SCRIPT_CHARACTERS) + "END";

        String text = provider.developerInstructions(ScriptMode.POLISH, null, script, null, List.of());

        assertTrue(text.contains("beginning of the script is omitted"));
        assertTrue(text.contains("END\n</script>"));
        assertFalse(text.contains("START"));
    }

    @Test
    void manifestListsPinnedThenNamedThenRestWithinABudget() {
        List<AssetEntry> assets = new ArrayList<>();
        assets.add(new AssetEntry("Plain", null, "", false, false, false));
        assets.add(new AssetEntry("Named", AssetKind.PROP, "A key", false, false, true));
        assets.add(new AssetEntry("Pinned", AssetKind.LOCATION, "A roof", true, false, true));

        String manifest = provider.assetManifest(assets);

        assertTrue(manifest.indexOf("Pinned") < manifest.indexOf("Named"));
        assertTrue(manifest.indexOf("Named") < manifest.indexOf("Plain"));
        assertTrue(manifest.contains("[ASSET] \"Plain\""));
    }

    @Test
    void manifestReportsAssetsThatDoNotFit() {
        List<AssetEntry> assets = new ArrayList<>();
        for (int index = 0; index < 200; index++) {
            assets.add(new AssetEntry("Asset " + index, null, "d".repeat(100), false, false, true));
        }

        String manifest = provider.assetManifest(assets);

        assertTrue(manifest.length() <= ScriptContextProvider.MAX_MANIFEST_CHARACTERS + 100);
        assertTrue(manifest.contains("more assets are not listed"));
    }

    @Test
    void fallbackDescriptionCollapsesWhitespaceAndTruncates() {
        assertEquals("a b c", ScriptContextProvider.fallbackDescription(" a\n b   c "));
        assertEquals("", ScriptContextProvider.fallbackDescription(null));
        assertTrue(ScriptContextProvider.fallbackDescription("w ".repeat(500)).endsWith("..."));
    }
}
