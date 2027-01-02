package com.example.framepost.agent.context;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.example.framepost.asset.AssetLinkService;
import com.example.framepost.asset.AssetService;
import com.example.framepost.production.ProductionRepository;

/** One line for each thing the agent can look up but was not given in full. */
@Component
public class ManifestContextProvider implements ContextProvider {

    private static final int MAX_LINES = 30;

    private final AssetService assets;
    private final AssetLinkService links;
    private final ProductionRepository productions;

    public ManifestContextProvider(AssetService assets, AssetLinkService links, ProductionRepository productions) {
        this.assets = assets;
        this.links = links;
        this.productions = productions;
    }

    @Override
    public int order() {
        return 500;
    }

    @Override
    public String layer() {
        return "manifest";
    }

    @Override
    public Optional<ContextBlock> provide(ContextRequest request) {
        if (request.page() == null) {
            return Optional.empty();
        }
        String pageId = request.run().pageId;
        Set<String> shown = AssetContextProvider.linked(links, request).stream()
                .filter(item -> !item.requirement().excluded())
                .map(item -> item.requirement().assetId())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        List<ContextBlock.Field> fields = new ArrayList<>();
        assets.entities(request.user(), pageId).stream()
                .filter(asset -> !shown.contains(asset.id()))
                .limit(MAX_LINES)
                .forEach(asset -> fields.add(new ContextBlock.Field("Asset",
                        asset.type() + " " + asset.name() + "; id=" + asset.id())));
        productions.findByUserIdAndPageIdOrderByUpdatedAtDesc(request.user().id(), pageId).stream()
                .filter(production -> !production.id().equals(request.run().productionId))
                .limit(MAX_LINES)
                .forEach(production -> fields.add(new ContextBlock.Field("Production",
                        production.name() + "; id=" + production.id() + "; " + production.status())));
        if (fields.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new ContextBlock("manifest", ContextLevel.PAGE, ContextBlock.Tier.MANIFEST,
                "Also on this page, not linked to the current work. Look one up before relying on it:\n",
                "manifest", fields, "", Map.of()));
    }
}
