package com.example.framepost.format;

import java.util.List;

/** Dropdown picks. Each value is an option id or custom text; null or empty means Auto. */
public record StyleChoices(String artStyle, List<String> movements, String mood, String frame) {

    public static final StyleChoices AUTO = new StyleChoices(null, List.of(), null, null);

    public StyleChoices {
        artStyle = blankToNull(artStyle);
        movements = movements == null ? List.of() : movements.stream()
                .filter(value -> value != null && !value.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
        mood = blankToNull(mood);
        frame = blankToNull(frame);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
