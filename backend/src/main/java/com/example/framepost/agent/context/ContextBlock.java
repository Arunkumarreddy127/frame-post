package com.example.framepost.agent.context;

import java.util.List;
import java.util.Map;

/**
 * One part of the developer message. {@code intro} and {@code outro} are application text; {@code fields}
 * hold stored or user text, which the assembler escapes and may trim.
 */
public record ContextBlock(
        String name,
        ContextLevel level,
        Tier tier,
        String intro,
        String tag,
        List<Field> fields,
        String outro,
        Map<String, Long> versions
) {

    /** Token budget shared by all blocks of a tier. Unlimited tiers are never trimmed. */
    public enum Tier {
        FIXED(Integer.MAX_VALUE),
        STABLE(3000),
        FOCUS(2000),
        MANIFEST(1500);

        final int tokens;

        Tier(int tokens) {
            this.tokens = tokens;
        }
    }

    /** A {@code locked} field is never trimmed. */
    public record Field(String label, String value, boolean locked) {

        public Field(String label, String value) {
            this(label, value, false);
        }
    }

    public static ContextBlock text(String name, ContextLevel level, String text) {
        return new ContextBlock(name, level, Tier.FIXED, text, null, List.of(), "", Map.of());
    }
}
