package com.example.framepost.agent.context;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.example.framepost.format.Format;
import com.example.framepost.format.FormatRepository;
import com.example.framepost.format.StyleBible;
import com.example.framepost.page.Page;

/** The page's creative direction and default generators. */
@Component
public class StyleContextProvider implements ContextProvider {

    private final FormatRepository formats;

    public StyleContextProvider(FormatRepository formats) {
        this.formats = formats;
    }

    @Override
    public int order() {
        return 150;
    }

    @Override
    public String layer() {
        return "page";
    }

    @Override
    public Optional<ContextBlock> provide(ContextRequest request) {
        Page page = request.page();
        if (page == null) {
            return Optional.empty();
        }
        StyleBible card = page.styleBible() == null ? StyleBible.EMPTY : page.styleBible();
        // Ordered by importance: over budget, unlocked fields are dropped from the end.
        List<ContextBlock.Field> fields = new ArrayList<>();
        add(fields, card, "look", "Look", card.look());
        add(fields, card, "never", "Never", String.join("; ", card.never()));
        add(fields, card, "aspectRatio", "Aspect ratio", card.aspectRatio());
        add(fields, card, "tone", "Tone", card.tone());
        add(fields, card, "motion", "Motion", card.motion());
        add(fields, card, "palette", "Palette", card.palette());
        add(fields, card, "always", "Always", String.join("; ", card.always()));
        add(fields, card, "audience", "Audience", card.audience());
        Format format = formats.findById(page.id())
                .filter(found -> request.run().userId.equals(found.userId()))
                .orElse(null);
        if (format != null) {
            if (format.imageModel() != null) {
                fields.add(new ContextBlock.Field("Default image model", format.imageModel()));
            }
            if (format.videoMode() != null) {
                fields.add(new ContextBlock.Field("Default video workflow", format.videoMode().workflowKey()));
            }
        }
        if (fields.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new ContextBlock("style", ContextLevel.PAGE, ContextBlock.Tier.STABLE,
                "The page's creative direction. Follow it without being asked:\n", "style", fields, "",
                Map.of(page.id(), card.version())));
    }

    private static void add(List<ContextBlock.Field> fields, StyleBible card, String name, String label,
            String value) {
        if (value != null && !value.isBlank()) {
            boolean locked = card.lockedFields().contains(name);
            fields.add(new ContextBlock.Field(locked ? label + " (locked)" : label, value, locked));
        }
    }
}
