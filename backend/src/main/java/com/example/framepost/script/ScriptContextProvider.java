package com.example.framepost.script;

import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Component;

/** Builds the system prompt for script brainstorming: role, mode guidance, idea, assets, and the script itself. */
@Component
public class ScriptContextProvider {

    static final int MAX_SCRIPT_CHARACTERS = 60_000;
    static final int MAX_MANIFEST_CHARACTERS = 8_000;
    private static final int MAX_FALLBACK_DESCRIPTION = 240;

    /** One asset as the assistant sees it. {@code description} may be a fallback taken from the generation prompt. */
    public record AssetEntry(
            String name,
            AssetKind kind,
            String description,
            boolean pinned,
            boolean imageAttached,
            boolean named
    ) {
    }

    public record Idea(String logline, String tone, String targetLength) {
    }

    public String developerInstructions(
            ScriptMode mode,
            Idea idea,
            String script,
            String selection,
            List<AssetEntry> assets
    ) {
        StringBuilder text = new StringBuilder();
        text.append("""
                You are a screenwriting collaborator helping the user write the script for an AI-generated film. \
                The script will later be broken into scenes and shots, and each shot will be generated with image \
                and video models, so favour concrete, visual, filmable writing over internal thoughts or narration \
                that cannot be shown on screen.

                Reply conversationally. Ask a short question when the user's intent is unclear instead of guessing. \
                Keep replies focused; do not repeat the whole script back.

                Whenever you write script text the user could paste into the script, put exactly that text inside a \
                fenced code block tagged screenplay, like:

                ```screenplay
                INT. KITCHEN - NIGHT

                MIRA stares at the cold tea.

                MIRA
                (quietly)
                It was never about the tea.
                ```

                Inside screenplay blocks use Fountain formatting: scene headings start with INT. or EXT. and end with \
                a time of day; character cues are uppercase on their own line directly above their dialogue; \
                parentheticals are wrapped in parentheses on their own line between the cue and the dialogue; \
                transitions are uppercase and end with TO:; action is plain prose in present tense. Put a blank line between elements. Do not use \
                markdown styling inside screenplay blocks. Keep commentary outside the blocks.

                """);
        text.append("Current mode: ").append(mode.name()).append(". ").append(modeGuidance(mode)).append("\n\n");

        if (idea != null && !(isBlank(idea.logline()) && isBlank(idea.tone()) && isBlank(idea.targetLength()))) {
            text.append("FILM BRIEF\n");
            appendField(text, "Logline", idea.logline());
            appendField(text, "Tone / genre", idea.tone());
            appendField(text, "Target length", idea.targetLength());
            text.append('\n');
        }

        String manifest = assetManifest(assets);
        if (!manifest.isEmpty()) {
            text.append(manifest).append('\n');
        }

        text.append("CURRENT SCRIPT\n");
        if (isBlank(script)) {
            text.append("(The script is empty.)\n");
        } else {
            String trimmed = script.strip();
            if (trimmed.length() > MAX_SCRIPT_CHARACTERS) {
                text.append("[The beginning of the script is omitted because it is too long.]\n");
                trimmed = trimmed.substring(trimmed.length() - MAX_SCRIPT_CHARACTERS);
            }
            text.append("<script>\n").append(trimmed).append("\n</script>\n");
        }

        if (!isBlank(selection)) {
            text.append("\nTHE USER HAS SELECTED THIS PASSAGE OF THE SCRIPT; their request most likely refers to it:\n")
                    .append("<selection>\n").append(selection.strip()).append("\n</selection>\n")
                    .append("When asked to rewrite or change the selection, return only the replacement text in a "
                            + "screenplay block.\n");
        }
        return text.toString();
    }

    /** Lists pinned assets first, then named ones, then the rest, within a fixed size budget. */
    String assetManifest(List<AssetEntry> assets) {
        if (assets == null || assets.isEmpty()) {
            return "";
        }
        List<AssetEntry> ordered = assets.stream()
                .sorted(Comparator.comparing((AssetEntry asset) -> !asset.pinned())
                        .thenComparing(asset -> !asset.named()))
                .toList();
        StringBuilder text = new StringBuilder("""
                ASSETS
                These characters, locations, and references already exist for this film. Reuse their names and \
                keep their described look consistent. Assets marked "image attached" are shown to you as images.
                """);
        int included = 0;
        for (AssetEntry asset : ordered) {
            String line = "- [" + (asset.kind() == null ? "ASSET" : asset.kind().name()) + "] \"" + asset.name() + "\""
                    + (isBlank(asset.description()) ? "" : " - " + asset.description().strip())
                    + (asset.imageAttached() ? " (image attached)" : "")
                    + "\n";
            if (text.length() + line.length() > MAX_MANIFEST_CHARACTERS) {
                break;
            }
            text.append(line);
            included++;
        }
        if (included < ordered.size()) {
            text.append("(").append(ordered.size() - included).append(" more assets are not listed.)\n");
        }
        return text.toString();
    }

    static String fallbackDescription(String prompt) {
        if (isBlank(prompt)) {
            return "";
        }
        String collapsed = prompt.strip().replaceAll("\\s+", " ");
        return collapsed.length() <= MAX_FALLBACK_DESCRIPTION
                ? collapsed
                : collapsed.substring(0, MAX_FALLBACK_DESCRIPTION) + "...";
    }

    private static String modeGuidance(ScriptMode mode) {
        return switch (mode) {
            case IDEATE -> "Explore the idea with the user: premise, characters, stakes, themes, and alternatives. "
                    + "Offer a few distinct options and ask what resonates. Do not write full scenes yet.";
            case OUTLINE -> "Help structure the story: acts, beats, and scene-by-scene outlines. Present outlines as "
                    + "short numbered lists. Only write screenplay blocks if the user asks for text to insert.";
            case DRAFT -> "Write screenplay text for the requested scenes in Fountain format inside screenplay blocks, "
                    + "continuing from and matching the current script. Make every shot idea visual and specific.";
            case POLISH -> "Improve what exists: tighten dialogue, sharpen action lines, fix pacing and continuity. "
                    + "Preserve the author's voice and story. Return revised text in screenplay blocks.";
        };
    }

    private static void appendField(StringBuilder text, String label, String value) {
        if (!isBlank(value)) {
            text.append("- ").append(label).append(": ").append(value.strip()).append('\n');
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
