package com.example.framepost.asset;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.example.framepost.format.Inputs;

/** The typed details each kind of asset has. */
public final class AssetAttributes {

    private static final int MAX_VALUE = 500;

    private static final Map<Asset.Type, List<String>> KEYS = Map.of(
            Asset.Type.CHARACTER, List.of("role", "ageRange", "appearance", "wardrobe", "personality"),
            Asset.Type.LOCATION, List.of("setting", "layout", "lighting", "timeOfDay"),
            Asset.Type.PROP, List.of("material", "size", "colour"),
            Asset.Type.STYLE, List.of("palette", "medium", "avoid"));

    private AssetAttributes() {
    }

    public static List<String> keys(Asset.Type type) {
        return KEYS.get(type);
    }

    static Map<String, String> clean(Asset.Type type, Map<String, String> requested) {
        Map<String, String> attributes = new LinkedHashMap<>();
        (requested == null ? Map.<String, String>of() : requested).forEach((key, value) -> {
            if (!keys(type).contains(key)) {
                throw Inputs.invalid("Unknown field \"" + key + "\" for this kind of asset");
            }
            String text = Inputs.text(value, key, MAX_VALUE);
            if (!text.isEmpty()) {
                attributes.put(key, text);
            }
        });
        return attributes;
    }
}
