package com.example.framepost.agent.context;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.format.StyleBible;
import com.example.framepost.production.Production;
import com.example.framepost.production.ProductionService;

/** The production in focus. */
@Component
public class ProductionContextProvider implements ContextProvider {

    private final ProductionService productions;

    public ProductionContextProvider(ProductionService productions) {
        this.productions = productions;
    }

    @Override
    public int order() {
        return 300;
    }

    @Override
    public String layer() {
        return "production";
    }

    @Override
    public Optional<ContextBlock> provide(ContextRequest request) {
        String id = request.run().productionId;
        if (id == null) {
            return Optional.empty();
        }
        Production production;
        try {
            production = productions.load(request.user(), request.run().pageId, id);
        } catch (ResponseStatusException exception) {
            return Optional.of(ContextBlock.text("production", ContextLevel.PRODUCTION,
                    "The production that was open no longer exists.\n"));
        }
        List<ContextBlock.Field> fields = new ArrayList<>();
        fields.add(new ContextBlock.Field("Id", production.id(), true));
        fields.add(new ContextBlock.Field("Name", production.name(), true));
        fields.add(new ContextBlock.Field("Status", production.status().name(), true));
        add(fields, "Goal", production.goal());
        add(fields, "Brief", production.brief());
        add(fields, "Description", production.description());
        StyleBible card = request.page() == null || request.page().styleBible() == null
                ? StyleBible.EMPTY : request.page().styleBible();
        production.styleOverride().entrySet().stream()
                .filter(override -> !card.lockedFields().contains(override.getKey()))
                .sorted(Map.Entry.comparingByKey())
                .forEach(override -> add(fields, "Style override, " + override.getKey(), override.getValue()));
        boolean overridden = production.styleOverride().keySet().stream()
                .anyMatch(field -> !card.lockedFields().contains(field));
        return Optional.of(new ContextBlock("production", ContextLevel.PRODUCTION, ContextBlock.Tier.FOCUS,
                overridden ? "Open production. Its style overrides replace the page's values for the same field:\n"
                        : "Open production:\n",
                "production", fields, "",
                production.updatedAt() == null ? Map.of()
                        : Map.of(production.id(), production.updatedAt().toEpochMilli())));
    }

    private static void add(List<ContextBlock.Field> fields, String label, String value) {
        if (value != null && !value.isBlank()) {
            fields.add(new ContextBlock.Field(label, value));
        }
    }
}
