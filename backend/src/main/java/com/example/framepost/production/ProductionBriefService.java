package com.example.framepost.production;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import com.example.framepost.auth.User;
import com.example.framepost.format.DirectionService;
import com.example.framepost.format.Inputs;
import com.example.framepost.format.StyleBible;
import com.example.framepost.page.PageService;

/** What a production is for: its brief, goal, status and how its style differs from the page's. */
@Service
public class ProductionBriefService {

    private static final int MAX_BRIEF = 5000;
    private static final int MAX_GOAL = 500;
    private static final int MAX_OVERRIDE = 1500;

    /** A null field is left as it is; an empty one is cleared. */
    public record BriefRequest(String brief, String goal, Production.Status status,
            Map<String, String> styleOverride, Long version) {
    }

    private final ProductionService productions;
    private final PageService pages;
    private final MongoTemplate mongo;

    public ProductionBriefService(ProductionService productions, PageService pages, MongoTemplate mongo) {
        this.productions = productions;
        this.pages = pages;
        this.mongo = mongo;
    }

    public ProductionService.ProductionResponse update(User user, String pageId, String id, BriefRequest request) {
        Production production = productions.load(user, pageId, id);
        if (request.version() == null || !request.version().equals(production.version())) {
            throw conflict();
        }
        // Only these fields are written, so generations appended meanwhile are kept.
        Update update = new Update().set("updatedAt", Instant.now()).set("version", production.version() + 1);
        if (request.brief() != null) {
            update.set("brief", Inputs.text(request.brief(), "brief", MAX_BRIEF));
        }
        if (request.goal() != null) {
            update.set("goal", Inputs.text(request.goal(), "goal", MAX_GOAL));
        }
        if (request.status() != null) {
            update.set("status", request.status());
        }
        if (request.styleOverride() != null) {
            update.set("styleOverride", overrides(user, pageId, request.styleOverride()));
        }
        Criteria version = production.version() == 0
                ? new Criteria().orOperator(Criteria.where("version").is(null), Criteria.where("version").is(0))
                : Criteria.where("version").is(production.version());
        Query query = new Query(new Criteria().andOperator(
                Criteria.where("_id").is(production.id()), Criteria.where("userId").is(user.id()), version));
        if (mongo.updateFirst(query, update, Production.class).getMatchedCount() == 0) {
            throw conflict();
        }
        return productions.get(user, pageId, id);
    }

    private Map<String, String> overrides(User user, String pageId, Map<String, String> requested) {
        if (pageId == null) {
            if (requested.isEmpty()) {
                return requested;
            }
            throw Inputs.invalid("Only a page's production can override its style");
        }
        StyleBible card = pages.get(user, pageId).styleBible();
        List<String> locked = card == null ? List.of() : card.lockedFields();
        Map<String, String> overrides = new LinkedHashMap<>();
        requested.forEach((field, value) -> {
            if (!DirectionService.FIELDS.contains(field)) {
                throw Inputs.invalid("Unknown style field");
            }
            String clean = Inputs.text(value, field, MAX_OVERRIDE);
            if (clean.isEmpty()) {
                return;
            }
            if (locked.contains(field)) {
                throw Inputs.invalid("\"" + field + "\" is locked on the page. Unlock it on the Direction tab first.");
            }
            if ("aspectRatio".equals(field) && !List.of("9:16", "16:9", "1:1").contains(clean)) {
                throw Inputs.invalid("Frame must be 9:16, 16:9 or 1:1");
            }
            overrides.put(field, clean);
        });
        return overrides;
    }

    private static RuntimeException conflict() {
        return Inputs.conflict("The production changed elsewhere. Reload and try again.");
    }
}
