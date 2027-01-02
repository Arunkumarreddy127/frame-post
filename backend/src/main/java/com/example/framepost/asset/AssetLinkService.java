package com.example.framepost.asset;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;

import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.auth.User;
import com.example.framepost.format.Inputs;
import com.example.framepost.generation.ContentGeneration;
import com.example.framepost.generation.GenerationService;
import com.example.framepost.page.Page;
import com.example.framepost.page.PageService;
import com.example.framepost.production.Production;
import com.example.framepost.production.ProductionService;

/** Which assets a page or production uses. A production inherits the page's list and may change it. */
@Service
public class AssetLinkService {

    private static final int MAX_REQUIREMENTS = 40;
    private static final String VERSION = "requirementsVersion";

    /** A null {@code assetId} plans an asset that does not exist yet. */
    public record LinkRequest(String requirementId, String assetId, Asset.Type type, String role,
            String variantId, String notes, Boolean excluded) {
        public LinkRequest {
            excluded = Boolean.TRUE.equals(excluded);
        }
    }

    /**
     * One requirement as it applies to the focus.
     *
     * @param inherited true when it comes from the page while looking at a production
     * @param asset     null while only planned
     */
    public record Linked(AssetRequirement requirement, AssetRequirement.Status status, boolean inherited,
            Asset asset) {
    }

    private final AssetService assets;
    private final PageService pages;
    private final ProductionService productions;
    private final GenerationService generations;
    private final MongoTemplate mongo;

    public AssetLinkService(AssetService assets, PageService pages, ProductionService productions,
            GenerationService generations, MongoTemplate mongo) {
        this.assets = assets;
        this.pages = pages;
        this.productions = productions;
        this.generations = generations;
        this.mongo = mongo;
    }

    /**
     * The page's requirements, changed by those of the production when one is given. Assets made for the
     * production are part of it without being linked.
     */
    public List<Linked> effective(User user, String pageId, String productionId) {
        Page page = pages.get(user, pageId);
        Production production = productionId == null ? null : productions.load(user, pageId, productionId);
        Map<String, Asset> visible = new LinkedHashMap<>();
        assets.entities(user, pageId, productionId).forEach(asset -> visible.put(asset.id(), asset));

        Map<String, AssetRequirement> merged = new LinkedHashMap<>();
        Map<String, Boolean> inherited = new LinkedHashMap<>();
        page.assetRequirements().forEach(requirement -> {
            merged.put(key(requirement), requirement);
            inherited.put(key(requirement), production != null);
        });
        if (production != null) {
            visible.values().stream().filter(asset -> asset.scope() == Asset.Scope.PRODUCTION).forEach(asset -> {
                merged.put(asset.id(), new AssetRequirement(asset.id(), asset.id(), asset.type(), null, null,
                        null, false));
                inherited.put(asset.id(), false);
            });
            production.assetRequirements().forEach(requirement -> {
                merged.put(key(requirement), requirement);
                inherited.put(key(requirement), false);
            });
        }

        List<Linked> linked = new ArrayList<>();
        merged.forEach((key, requirement) -> {
            Asset asset = requirement.assetId() == null ? null : visible.get(requirement.assetId());
            // A requirement whose asset was deleted no longer applies.
            if (requirement.assetId() == null || asset != null) {
                linked.add(new Linked(requirement, status(user, pageId, requirement, asset),
                        inherited.get(key), asset));
            }
        });
        return linked;
    }

    /** Adds a requirement, or replaces the one for the same asset or requirement id. */
    public AssetRequirement link(User user, String pageId, String productionId, LinkRequest request) {
        String assetId = blankToNull(request.assetId());
        Asset asset = assetId == null ? null : assets.entity(user, pageId, assetId);
        if (asset != null && !asset.visibleIn(productionId)) {
            throw Inputs.invalid("That asset belongs to another production");
        }
        Asset.Type type = asset != null ? asset.type() : request.type();
        if (type == null) {
            throw Inputs.invalid("type is required for a planned asset");
        }
        String variantId = blankToNull(request.variantId());
        if (variantId != null && (asset == null || asset.variant(variantId).isEmpty())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Variant not found");
        }
        String role = limited(request.role(), "role", 200);
        String notes = limited(request.notes(), "notes", 500);
        String requirementId = blankToNull(request.requirementId());
        AssetRequirement[] saved = new AssetRequirement[1];
        change(user, pageId, productionId, current -> {
            List<AssetRequirement> next = new ArrayList<>(current);
            int index = -1;
            for (int i = 0; i < next.size() && index < 0; i++) {
                AssetRequirement existing = next.get(i);
                if (existing.id().equals(requirementId)
                        || assetId != null && assetId.equals(existing.assetId())) {
                    index = i;
                }
            }
            saved[0] = new AssetRequirement(index >= 0 ? next.get(index).id()
                    // A production keeps the id of the page requirement it changes.
                    : requirementId != null ? requirementId : UUID.randomUUID().toString(),
                    assetId, type, role, variantId, notes, request.excluded());
            if (index >= 0) {
                next.set(index, saved[0]);
            } else if (next.size() >= MAX_REQUIREMENTS) {
                throw Inputs.invalid("At most " + MAX_REQUIREMENTS + " assets can be linked");
            } else {
                next.add(saved[0]);
            }
            return next;
        });
        return saved[0];
    }

    public void unlink(User user, String pageId, String productionId, String requirementId) {
        change(user, pageId, productionId, current -> {
            List<AssetRequirement> next = new ArrayList<>(current);
            if (!next.removeIf(requirement -> requirement.id().equals(requirementId))) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Requirement not found");
            }
            return next;
        });
    }

    /** Applies a change only if nobody else changed the list since it was read. */
    private void change(User user, String pageId, String productionId,
            UnaryOperator<List<AssetRequirement>> change) {
        Class<?> owner = productionId == null ? Page.class : Production.class;
        String id = productionId == null ? pageId : productionId;
        for (int attempt = 0; attempt < 3; attempt++) {
            pages.get(user, pageId);
            Document stored = mongo.findOne(new Query(Criteria.where("_id").is(id)), Document.class,
                    mongo.getCollectionName(owner));
            Number version = stored == null ? null : (Number) stored.get(VERSION);
            List<AssetRequirement> current = productionId == null
                    ? pages.get(user, pageId).assetRequirements()
                    : productions.load(user, pageId, productionId).assetRequirements();
            Query query = new Query(Criteria.where("_id").is(id).and("userId").is(user.id())
                    .and(VERSION).is(version == null ? null : version.longValue()));
            Update update = new Update().set("assetRequirements", change.apply(current))
                    .set(VERSION, version == null ? 1L : version.longValue() + 1);
            if (mongo.updateFirst(query, update, owner).getMatchedCount() > 0) {
                return;
            }
        }
        throw Inputs.conflict("The linked assets changed elsewhere. Try again.");
    }

    private AssetRequirement.Status status(User user, String pageId, AssetRequirement requirement, Asset asset) {
        if (asset == null) {
            return AssetRequirement.Status.NEEDED;
        }
        if (asset.references().stream().anyMatch(reference -> requirement.variantId() == null
                || requirement.variantId().equals(reference.variantId()))) {
            return AssetRequirement.Status.READY;
        }
        return asset.candidateGenerationIds().stream().findFirst()
                .filter(generationId -> processing(user, pageId, generationId))
                .map(generationId -> AssetRequirement.Status.GENERATING)
                .orElse(AssetRequirement.Status.NEEDED);
    }

    private boolean processing(User user, String pageId, String generationId) {
        try {
            return generations.get(user, pageId, generationId).status() == ContentGeneration.Status.PROCESSING;
        } catch (ResponseStatusException exception) {
            return false;
        }
    }

    private static String key(AssetRequirement requirement) {
        return requirement.assetId() != null ? requirement.assetId() : requirement.id();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String limited(String value, String field, int max) {
        String trimmed = blankToNull(value);
        if (trimmed != null && trimmed.length() > max) {
            throw Inputs.invalid(field + " must be at most " + max + " characters");
        }
        return trimmed;
    }
}
