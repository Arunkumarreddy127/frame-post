package com.example.framepost.format;

import java.util.List;
import java.util.Map;

import org.springframework.data.annotation.PersistenceCreator;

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
        long version,
        String audience,
        String palette,
        List<String> always,
        List<String> lockedFields
) {
    public static final StyleBible EMPTY =
            new StyleBible("", "", "", List.of(), "", StyleChoices.AUTO, List.of(), List.of(), "", 0);

    /** A card without an audience, palette, things to always do or locks. */
    public StyleBible(String look, String motion, String tone, List<String> never, String aspectRatio,
            StyleChoices choices, List<String> editedFields, List<String> conflicts, String idea, long version) {
        this(look, motion, tone, never, aspectRatio, choices, editedFields, conflicts, idea, version, "", "",
                List.of(), List.of());
    }

    /** This card with a production's overrides applied field by field. Locked fields keep the page's value. */
    public StyleBible overriddenBy(Map<String, String> overrides, List<String> locked) {
        if (overrides == null || overrides.isEmpty()) {
            return this;
        }
        Map<String, String> allowed = new java.util.HashMap<>(overrides);
        allowed.keySet().removeAll(locked);
        allowed.values().removeIf(String::isBlank);
        return new StyleBible(
                allowed.getOrDefault("look", look), allowed.getOrDefault("motion", motion),
                allowed.getOrDefault("tone", tone), overrideList(allowed, "never", never),
                allowed.getOrDefault("aspectRatio", aspectRatio), choices, editedFields, conflicts, idea, version,
                allowed.getOrDefault("audience", audience), allowed.getOrDefault("palette", palette),
                overrideList(allowed, "always", always), lockedFields);
    }

    private static List<String> overrideList(Map<String, String> overrides, String field, List<String> value) {
        String override = overrides.get(field);
        return override == null ? value : override.lines().filter(line -> !line.isBlank()).toList();
    }

    @PersistenceCreator
    public StyleBible {
        audience = audience == null ? "" : audience;
        palette = palette == null ? "" : palette;
        always = always == null ? List.of() : List.copyOf(always);
        lockedFields = lockedFields == null ? List.of() : List.copyOf(lockedFields);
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
