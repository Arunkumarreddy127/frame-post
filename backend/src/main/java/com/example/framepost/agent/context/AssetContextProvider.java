package com.example.framepost.agent.context;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.asset.Asset;
import com.example.framepost.asset.AssetLinkService;

/** The assets the page and the production in focus use, with the text that describes them. */
@Component
public class AssetContextProvider implements ContextProvider {

    private final AssetLinkService links;

    public AssetContextProvider(AssetLinkService links) {
        this.links = links;
    }

    @Override
    public int order() {
        return 400;
    }

    @Override
    public String layer() {
        return "assets";
    }

    @Override
    public Optional<ContextBlock> provide(ContextRequest request) {
        if (request.page() == null) {
            return Optional.empty();
        }
        List<AssetLinkService.Linked> linked = linked(links, request).stream()
                .filter(item -> !item.requirement().excluded())
                .toList();
        if (linked.isEmpty()) {
            return Optional.empty();
        }
        List<ContextBlock.Field> fields = new ArrayList<>();
        Map<String, Long> versions = new LinkedHashMap<>();
        for (AssetLinkService.Linked item : linked) {
            fields.add(new ContextBlock.Field("Asset", describe(item)));
            if (item.asset() != null) {
                versions.put(item.asset().id(), item.asset().version());
            }
        }
        return Optional.of(new ContextBlock("assets", ContextLevel.PRODUCTION, ContextBlock.Tier.FOCUS,
                "Assets this work uses. Keep them consistent, use their descriptions in prompts, and pass a "
                        + "reference image to a generation when one is needed:\n",
                "assets", fields, "", versions));
    }

    /** Empty when the production in focus no longer exists. */
    static List<AssetLinkService.Linked> linked(AssetLinkService links, ContextRequest request) {
        try {
            return links.effective(request.user(), request.run().pageId, request.run().productionId);
        } catch (ResponseStatusException exception) {
            return links.effective(request.user(), request.run().pageId, null);
        }
    }

    private static String describe(AssetLinkService.Linked item) {
        List<String> parts = new ArrayList<>();
        Asset asset = item.asset();
        var requirement = item.requirement();
        parts.add(asset == null ? "planned " + requirement.type() : asset.type() + " " + asset.name());
        if (asset != null) {
            parts.add("id=" + asset.id());
        }
        parts.add("status=" + item.status());
        add(parts, "role", requirement.role());
        add(parts, "notes", requirement.notes());
        if (asset != null) {
            asset.variant(requirement.variantId()).ifPresent(
                    variant -> parts.add("variant=" + variant.name() + " (" + variant.description() + ")"));
            add(parts, "description", asset.promptDescription());
            if (!asset.attributes().isEmpty()) {
                parts.add(asset.attributes().entrySet().stream().sorted(Map.Entry.comparingByKey())
                        .map(entry -> entry.getKey() + ": " + entry.getValue())
                        .collect(Collectors.joining(", ")));
            }
        }
        return String.join("; ", parts);
    }

    private static void add(List<String> parts, String label, String value) {
        if (value != null && !value.isBlank()) {
            parts.add(label + "=" + value);
        }
    }
}
