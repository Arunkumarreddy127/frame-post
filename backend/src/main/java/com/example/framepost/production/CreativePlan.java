package com.example.framepost.production;

import java.util.List;
import java.util.Map;

import com.example.framepost.format.Format;
import com.example.framepost.format.StyleBible;

/**
 * What a production made from a format carries: the format as it was when the production started,
 * the user's answers and the shot list. {@code version} changes with every edit of the plan.
 */
public record CreativePlan(
        String formatId,
        int formatVersion,
        Snapshot format,
        Map<String, String> answers,
        List<Clip> clips,
        long version
) {
    public record Snapshot(StyleBible card, String storyPattern, List<Format.Question> questions,
            Format.VideoMode videoMode, Format.VideoSettings videoSettings, String imageModel,
            List<String> assetIds) {
    }

    /** One video generation. A null {@code prompt} means it is assembled from the parts. */
    public record Clip(String id, int order, String action, String camera, List<String> assetIds, int seconds,
            String prompt, String generationId, String frameGenerationId) {

        public Clip {
            assetIds = assetIds == null ? List.of() : List.copyOf(assetIds);
        }
    }

    public CreativePlan {
        answers = answers == null ? Map.of() : Map.copyOf(answers);
        clips = clips == null ? List.of() : List.copyOf(clips);
    }

    public CreativePlan withClips(List<Clip> clips) {
        return new CreativePlan(formatId, formatVersion, format, answers, clips, version + 1);
    }
}
