package com.example.framepost.format;

import java.util.List;

/** A page's direction card: what its content always looks and feels like. */
public record StyleBible(
        String look,
        String motion,
        String tone,
        List<String> never,
        String aspectRatio,
        StyleChoices choices,
        List<String> editedFields,
        List<String> conflicts,
        String idea,
        long version
) {
    public static final StyleBible EMPTY =
            new StyleBible("", "", "", List.of(), "", StyleChoices.AUTO, List.of(), List.of(), "", 0);

    public StyleBible {
        look = look == null ? "" : look;
        motion = motion == null ? "" : motion;
        tone = tone == null ? "" : tone;
        never = never == null ? List.of() : List.copyOf(never);
        aspectRatio = aspectRatio == null ? "" : aspectRatio;
        choices = choices == null ? StyleChoices.AUTO : choices;
        editedFields = editedFields == null ? List.of() : List.copyOf(editedFields);
        conflicts = conflicts == null ? List.of() : List.copyOf(conflicts);
        idea = idea == null ? "" : idea;
    }
}
