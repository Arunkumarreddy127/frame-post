package com.example.framepost.production;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.asset.Asset;
import com.example.framepost.asset.AssetLinkService;
import com.example.framepost.asset.AssetService;
import com.example.framepost.auth.User;
import com.example.framepost.format.Inputs;
import com.example.framepost.format.StyleBible;
import com.example.framepost.page.PageService;
import com.example.framepost.storage.StorageService;
import com.example.framepost.storage.StoredUpload;

/**
 * Builds what a generation workflow receives: image and video models never see the agent's context, so the
 * server adds the assets' descriptions, the merged style and the reference images to the request.
 */
@Service
public class GenerationPromptComposer {

    /** A reference to an asset's image: {@code asset:<assetId>[:<variantId>]}. */
    public static final String ASSET_PREFIX = "asset:";

    private static final int MAX_ASSETS = 8;

    /**
     * @param prompt    the request with the assets and style added; the request itself when there are none
     * @param imageRefs one {@code asset:} reference for each asset that has an image, in prompt order
     */
    public record Composition(String prompt, List<String> imageRefs, List<GenerationProvenance.AssetRef> assets) {
    }

    private final PageService pages;
    private final ProductionService productions;
    private final AssetService assets;
    private final AssetLinkService links;
    private final StorageService storage;

    public GenerationPromptComposer(PageService pages, ProductionService productions, AssetService assets,
            AssetLinkService links, StorageService storage) {
        this.pages = pages;
        this.productions = productions;
        this.assets = assets;
        this.links = links;
        this.storage = storage;
    }

    /**
     * @param requested   asset ids, each optionally {@code id:variantId}; without one the linked variant is used
     * @param attached    how many reference images come before the assets', or -1 to not number them
     */
    public Composition compose(User user, String pageId, String productionId, String request,
            List<String> requested, boolean video, int attached) {
        if (requested.size() > MAX_ASSETS) {
            throw Inputs.invalid("Use at most " + MAX_ASSETS + " assets in one generation");
        }
        Map<String, String> linkedVariants = new TreeMap<>();
        if (!requested.isEmpty()) {
            links.effective(user, pageId, productionId).stream()
                    .map(AssetLinkService.Linked::requirement)
                    .filter(requirement -> requirement.assetId() != null && requirement.variantId() != null)
                    .forEach(requirement -> linkedVariants.put(requirement.assetId(), requirement.variantId()));
        }

        StringBuilder prompt = new StringBuilder(request);
        List<String> imageRefs = new ArrayList<>();
        List<GenerationProvenance.AssetRef> used = new ArrayList<>();
        int image = attached;
        for (String entry : requested.stream().distinct().toList()) {
            String[] parts = entry.split(":", 2);
            Asset asset = visible(user, pageId, productionId, parts[0]);
            String variantId = parts.length > 1 ? parts[1] : linkedVariants.get(asset.id());
            Asset.Variant variant = variantId == null ? null : asset.variant(variantId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Variant not found"));

            StringBuilder line = new StringBuilder();
            line.append(asset.type().name().charAt(0))
                    .append(asset.type().name().substring(1).toLowerCase(Locale.ROOT))
                    .append(' ').append(asset.name()).append(": ").append(asset.promptDescription());
            if (variant != null) {
                line.append(" (").append(variant.name());
                if (variant.description() != null && !variant.description().isBlank()) {
                    line.append(": ").append(variant.description());
                }
                line.append(')');
            }
            if (asset.type() == Asset.Type.STYLE) {
                new TreeMap<>(asset.attributes()).forEach((field, value) ->
                        line.append("; ").append(field).append(": ").append(value));
            }
            if (asset.referenceFor(variantId).isPresent()) {
                imageRefs.add(ASSET_PREFIX + asset.id() + (variant == null ? "" : ":" + variant.id()));
                if (attached >= 0) {
                    line.append(" Shown in reference image ").append(++image).append('.');
                }
            }
            line(prompt, line.toString());
            used.add(new GenerationProvenance.AssetRef(asset.id(), asset.version(), variantId));
        }
        style(user, pageId, productionId, prompt, video);
        return new Composition(prompt.toString(), imageRefs, used);
    }

    /** The image behind an {@code asset:} reference. */
    public StoredUpload image(User user, String pageId, String productionId, String reference) {
        String[] parts = reference.substring(ASSET_PREFIX.length()).split(":", 2);
        Asset asset = visible(user, pageId, productionId, parts[0]);
        Asset.Reference found = asset.referenceFor(parts.length > 1 ? parts[1] : null)
                .orElseThrow(() -> Inputs.invalid(asset.name() + " has no reference image"));
        String key = found.storageKey();
        String extension = key.substring(key.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        String contentType = switch (extension) {
            case "png" -> "image/png";
            case "webp" -> "image/webp";
            default -> "image/jpeg";
        };
        return new StoredUpload("reference-" + found.id() + "." + extension, contentType, storage.read(key));
    }

    private Asset visible(User user, String pageId, String productionId, String assetId) {
        Asset asset = assets.entity(user, pageId, assetId);
        if (!asset.visibleIn(productionId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Asset not found");
        }
        return asset;
    }

    private void style(User user, String pageId, String productionId, StringBuilder prompt, boolean video) {
        StyleBible card = pages.get(user, pageId).styleBible();
        if (card == null) {
            return;
        }
        if (productionId != null) {
            card = card.overriddenBy(productions.load(user, pageId, productionId).styleOverride(),
                    card.lockedFields());
        }
        List<String> style = new ArrayList<>();
        add(style, "Look", card.look());
        add(style, "Palette", card.palette());
        if (video) {
            add(style, "Motion", card.motion());
        }
        add(style, "Mood", card.tone());
        if (!style.isEmpty()) {
            line(prompt, "Style, unless the request above says otherwise:");
            style.forEach(value -> line(prompt, value));
        }
        List<String> rules = new ArrayList<>();
        add(rules, "Always", String.join(", ", card.always()));
        add(rules, "Never", String.join(", ", card.never()));
        rules.forEach(value -> line(prompt, value));
    }

    private static void add(List<String> lines, String label, String value) {
        if (value != null && !value.isBlank()) {
            lines.add(label + ": " + value);
        }
    }

    private static void line(StringBuilder prompt, String value) {
        prompt.append('\n').append(value);
    }
}
