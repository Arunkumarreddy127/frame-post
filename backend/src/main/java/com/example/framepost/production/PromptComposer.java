package com.example.framepost.production;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.example.framepost.asset.Asset;
import com.example.framepost.format.StyleBible;

/** Builds the prompts sent to the image and video workflows from the card, the clip and its assets. */
final class PromptComposer {

    /** The reference workflow takes the location and at most five more images. */
    static final int MAX_EXTRA_REFERENCES = 5;

    /** Reference image inputs of the reference-to-video workflow, in slot order. */
    static final List<String> REFERENCE_SLOTS = List.of(
            "environmentReference", "girlReference", "catReference", "referenceImage4", "referenceImage5",
            "referenceImage6");

    private PromptComposer() {
    }

    /** Location first, then characters, then props, keeping the clip's order within each group. */
    static List<Asset> referenceOrder(List<String> clipAssetIds, List<Asset> assets) {
        List<Asset> chosen = new ArrayList<>(clipAssetIds.stream()
                .flatMap(id -> assets.stream().filter(asset -> asset.id().equals(id)).limit(1))
                .distinct()
                .toList());
        chosen.sort(Comparator.comparing(Asset::type));
        Asset location = chosen.stream().filter(asset -> asset.type() == Asset.Type.LOCATION)
                .findFirst().orElse(null);
        List<Asset> ordered = new ArrayList<>();
        if (location != null) {
            ordered.add(location);
        }
        chosen.stream()
                .filter(asset -> asset.type() != Asset.Type.LOCATION)
                .limit(MAX_EXTRA_REFERENCES)
                .forEach(ordered::add);
        return ordered;
    }

    static String videoPrompt(StyleBible card, CreativePlan.Clip clip, List<Asset> ordered, boolean references) {
        StringBuilder prompt = new StringBuilder();
        if (references) {
            for (int index = 0; index < ordered.size(); index++) {
                Asset asset = ordered.get(index);
                line(prompt, "Image " + (index + 1) + " is "
                        + (asset.type() == Asset.Type.LOCATION ? "the location " : "") + asset.name() + ": "
                        + asset.promptDescription());
            }
            line(prompt, "Keep each one exactly as shown in its image.");
        } else {
            line(prompt, "Animate the first frame and keep its characters and setting unchanged.");
            ordered.forEach(asset -> line(prompt, asset.name() + ": " + asset.promptDescription()));
        }
        section(prompt, "Style", card.look());
        section(prompt, "Palette", card.palette());
        section(prompt, "Motion", card.motion());
        section(prompt, "Mood", card.tone());
        section(prompt, "Action", clip.action());
        section(prompt, "Camera", clip.camera());
        section(prompt, "Always", String.join(", ", card.always()));
        section(prompt, "Never", String.join(", ", card.never()));
        return prompt.toString();
    }

    static String framePrompt(StyleBible card, CreativePlan.Clip clip, List<Asset> ordered) {
        StringBuilder prompt = new StringBuilder("The opening frame of a shot.");
        ordered.forEach(asset -> line(prompt,
                (asset.type() == Asset.Type.LOCATION ? "Location " : "") + asset.name() + ": "
                        + asset.promptDescription()));
        section(prompt, "Style", card.look());
        section(prompt, "Palette", card.palette());
        section(prompt, "Scene", clip.action());
        section(prompt, "Framing", clip.camera());
        section(prompt, "Always", String.join(", ", card.always()));
        line(prompt, "No text, captions or watermarks.");
        section(prompt, "Never", String.join(", ", card.never()));
        return prompt.toString();
    }

    private static void section(StringBuilder prompt, String label, String value) {
        if (value != null && !value.isBlank()) {
            line(prompt, label + ": " + value);
        }
    }

    private static void line(StringBuilder prompt, String value) {
        if (!prompt.isEmpty()) {
            prompt.append('\n');
        }
        prompt.append(value);
    }
}
