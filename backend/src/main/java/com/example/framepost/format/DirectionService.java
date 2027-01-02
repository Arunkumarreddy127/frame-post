package com.example.framepost.format;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.example.framepost.asset.Asset;
import com.example.framepost.asset.AssetService;
import com.example.framepost.auth.User;
import com.example.framepost.page.Page;
import com.example.framepost.page.PageService;

/** The direction card: editing, drafting from a description, and fixes from test feedback. */
@Service
public class DirectionService {

    public static final Set<String> FIELDS =
            Set.of("look", "motion", "tone", "never", "aspectRatio", "audience", "palette", "always");

    private static final int MAX_SCREENSHOTS = 8;
    private static final long MAX_SCREENSHOT_BYTES = 20L * 1024 * 1024;
    private static final long MAX_TOTAL_BYTES = 40L * 1024 * 1024;

    public record CardRequest(String look, String motion, String tone, List<String> never, String aspectRatio,
            StyleChoices choices, String idea, Long version, String audience, String palette, List<String> always,
            List<String> lockedFields) {

        /** A request that leaves the audience, palette, things to always do and locks as they are. */
        public CardRequest(String look, String motion, String tone, List<String> never, String aspectRatio,
                StyleChoices choices, String idea, Long version) {
            this(look, motion, tone, never, aspectRatio, choices, idea, version, null, null, null, null);
        }
    }

    public record FeedbackRequest(String feedback, List<FeedbackClip> clips) {
    }

    public record FeedbackClip(int order, String action, String camera, List<String> assetIds) {
    }

    /** One proposed change, applied by the user through the normal edit endpoints. */
    public record Proposal(String target, String assetId, String field, String before, String after, String reason,
            List<Integer> affectedClips) {
    }

    private final PageService pages;
    private final StyleOptions options;
    private final Drafter drafter;
    private final AssetService assets;
    private final FormatService formats;
    private final MongoTemplate mongo;

    public DirectionService(PageService pages, StyleOptions options, Drafter drafter, AssetService assets,
            FormatService formats, MongoTemplate mongo) {
        this.pages = pages;
        this.options = options;
        this.drafter = drafter;
        this.assets = assets;
        this.formats = formats;
        this.mongo = mongo;
    }

    public StyleBible get(User user, String pageId) {
        return card(pages.get(user, pageId));
    }

    /** Saves the user's edits. A newly picked dropdown option fills its card field with the option's text. */
    public StyleBible save(User user, String pageId, CardRequest request) {
        StyleBible existing = get(user, pageId);
        if (request.version() == null || request.version() != existing.version()) {
            throw Inputs.conflict("The direction changed elsewhere. Reload and try again.");
        }
        return store(user, pageId, existing, merge(existing, request, options));
    }

    static StyleBible merge(StyleBible existing, CardRequest request, StyleOptions options) {
        StyleChoices choices = request.choices() == null ? existing.choices() : request.choices();
        StyleChoices previous = existing.choices();
        Set<String> edited = new LinkedHashSet<>(existing.editedFields());

        String look = field("look", request.look(), existing.look(),
                !java.util.Objects.equals(choices.artStyle(), previous.artStyle()), options.look(choices), edited);
        String motion = field("motion", request.motion(), existing.motion(),
                !choices.movements().equals(previous.movements()), options.motion(choices), edited);
        String tone = field("tone", request.tone(), existing.tone(),
                !java.util.Objects.equals(choices.mood(), previous.mood()), options.tone(choices), edited);
        String aspectRatio = field("aspectRatio", request.aspectRatio(), existing.aspectRatio(),
                !java.util.Objects.equals(choices.frame(), previous.frame()), options.aspectRatio(choices), edited);
        List<String> never = existing.never();
        if (request.never() != null) {
            never = rules(request.never(), "never");
            if (!never.equals(existing.never())) {
                edited.add("never");
            }
        }
        List<String> always = existing.always();
        if (request.always() != null) {
            always = rules(request.always(), "always");
            if (!always.equals(existing.always())) {
                edited.add("always");
            }
        }
        String audience = field("audience", request.audience(), existing.audience(), false, null, edited);
        String palette = field("palette", request.palette(), existing.palette(), false, null, edited);
        List<String> locked = request.lockedFields() == null ? existing.lockedFields()
                : request.lockedFields().stream().distinct().toList();
        if (!FIELDS.containsAll(locked)) {
            throw Inputs.invalid("Unknown card field");
        }
        if (!aspectRatio.isEmpty() && !List.of("9:16", "16:9", "1:1").contains(aspectRatio)) {
            throw Inputs.invalid("Frame must be 9:16, 16:9 or 1:1");
        }
        return new StyleBible(look, motion, tone, never, aspectRatio, choices, List.copyOf(edited),
                existing.conflicts(),
                request.idea() == null ? existing.idea() : Inputs.text(request.idea(), "idea", 2000),
                existing.version() + 1, audience, palette, always, locked);
    }

    private static String field(String name, String requested, String current, boolean choiceChanged,
            String choiceText, Set<String> edited) {
        String value = requested == null ? current : Inputs.text(requested, name, 1500);
        if (!value.equals(current)) {
            edited.add(name);
            return value;
        }
        if (choiceChanged && choiceText != null) {
            edited.remove(name);
            return Inputs.text(choiceText, name, 1500);
        }
        return current;
    }

    /**
     * Drafts the card from the idea and screenshots. Edited and dropdown-chosen fields are kept; naming a
     * field redrafts only that one. The first draft also creates the assets, story pattern and ideas.
     */
    public StyleBible draft(User user, String pageId, String idea, List<MultipartFile> screenshots, String field) {
        Page page = pages.get(user, pageId);
        StyleBible existing = card(page);
        String cleanIdea = idea == null || idea.isBlank() ? existing.idea() : Inputs.text(idea, "idea", 2000);
        List<String> images = dataUrls(screenshots);
        if (cleanIdea.isBlank() && images.isEmpty()) {
            throw Inputs.invalid("Describe your idea or add a screenshot");
        }
        if (field != null && !field.isBlank() && !FIELDS.contains(field)) {
            throw Inputs.invalid("Unknown card field");
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("pageName", page.name());
        data.put("pageDescription", page.description());
        data.put("idea", cleanIdea);
        data.put("currentDirection", existing);
        JsonNode draft = drafter.draft(user, pageId, "direction-draft", data, images, draftSchema());

        StyleBible next = apply(existing, draft, cleanIdea, field);
        StyleBible saved = store(user, pageId, existing, next);
        if (field == null || field.isBlank()) {
            assets.createDrafted(user, pageId, draftedAssets(draft));
            List<String> questions = new ArrayList<>();
            List<Boolean> allowAuto = new ArrayList<>();
            draft.path("questions").forEach(question -> {
                questions.add(question.path("label").asText());
                allowAuto.add(question.path("allowAuto").asBoolean());
            });
            formats.applyDraft(user, pageId, draft.path("storyPattern").asText(), questions, allowAuto,
                    texts(draft.path("ideas")),
                    "FIRST_FRAME".equals(draft.path("videoMode").asText())
                            ? Format.VideoMode.FIRST_FRAME : Format.VideoMode.REFERENCES);
        }
        return saved;
    }

    static StyleBible apply(StyleBible existing, JsonNode draft, String idea, String only) {
        boolean single = only != null && !only.isBlank();
        JsonNode card = draft.path("card");
        Set<String> edited = new LinkedHashSet<>(existing.editedFields());
        StyleChoices choices = existing.choices();
        Set<String> chosen = new java.util.HashSet<>();
        if (choices.artStyle() != null) {
            chosen.add("look");
        }
        if (!choices.movements().isEmpty()) {
            chosen.add("motion");
        }
        if (choices.mood() != null) {
            chosen.add("tone");
        }
        if (choices.frame() != null) {
            chosen.add("aspectRatio");
        }
        java.util.function.Predicate<String> replace = name -> !existing.lockedFields().contains(name)
                && (single ? name.equals(only) : !edited.contains(name) && !chosen.contains(name));

        String look = replace.test("look") ? Inputs.clip(card.path("look").asText(), 1500) : existing.look();
        String motion = replace.test("motion")
                ? Inputs.clip(card.path("motion").asText(), 1500) : existing.motion();
        String tone = replace.test("tone") ? Inputs.clip(card.path("tone").asText(), 1500) : existing.tone();
        List<String> never = replace.test("never")
                ? texts(card.path("never")).stream().limit(20).map(item -> Inputs.clip(item, 200)).toList()
                : existing.never();
        String aspectRatio = replace.test("aspectRatio")
                ? card.path("aspectRatio").asText("9:16") : existing.aspectRatio();
        if (single) {
            edited.remove(only);
        }
        List<String> conflicts = single ? existing.conflicts()
                : texts(draft.path("conflicts")).stream().limit(5).map(item -> Inputs.clip(item, 300)).toList();
        String audience = replace.test("audience") && card.has("audience")
                ? Inputs.clip(card.path("audience").asText(), 1500) : existing.audience();
        String palette = replace.test("palette") && card.has("palette")
                ? Inputs.clip(card.path("palette").asText(), 1500) : existing.palette();
        List<String> always = replace.test("always") && card.has("always")
                ? texts(card.path("always")).stream().limit(20).map(item -> Inputs.clip(item, 200)).toList()
                : existing.always();
        return new StyleBible(look, motion, tone, never, aspectRatio, choices, List.copyOf(edited), conflicts,
                idea, existing.version() + 1, audience, palette, always, existing.lockedFields());
    }

    /** Proposes one change to the card, an asset or the pattern. Nothing is saved. */
    public Proposal feedback(User user, String pageId, FeedbackRequest request) {
        String feedback = Inputs.required(request.feedback(), "feedback", 2000);
        StyleBible card = get(user, pageId);
        Format format = formats.get(user, pageId);
        List<Asset> members = formats.members(user, format);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("feedback", feedback);
        data.put("card", card);
        data.put("storyPattern", format.storyPattern());
        data.put("assets", members.stream().map(asset -> Map.of("id", asset.id(), "type", asset.type().name(),
                "name", asset.name(), "description", asset.promptDescription())).toList());
        data.put("clips", request.clips() == null ? List.of() : request.clips());
        ObjectNode targets = Drafter.string();
        targets.putArray("enum").add("CARD").add("ASSET").add("PATTERN");
        ObjectNode schema = Drafter.object(
                "target", targets,
                "assetId", Drafter.string(),
                "field", Drafter.string(),
                "after", Drafter.string(),
                "reason", Drafter.string(),
                "clips", Drafter.array(Drafter.type("integer")));
        JsonNode reply = drafter.draft(user, pageId, "direction-feedback", data, List.of(), schema);

        String target = reply.path("target").asText();
        String field = reply.path("field").asText();
        String assetId = reply.path("assetId").asText();
        String before = switch (target) {
            case "PATTERN" -> format.storyPattern();
            case "ASSET" -> members.stream().filter(asset -> asset.id().equals(assetId)).findFirst()
                    .map(Asset::promptDescription)
                    .orElseThrow(DirectionService::unusable);
            case "CARD" -> switch (field) {
                case "look" -> card.look();
                case "motion" -> card.motion();
                case "tone" -> card.tone();
                case "never" -> String.join("\n", card.never());
                case "audience" -> card.audience();
                case "palette" -> card.palette();
                case "always" -> String.join("\n", card.always());
                default -> throw unusable();
            };
            default -> throw unusable();
        };
        List<Integer> clips = new ArrayList<>();
        reply.path("clips").forEach(clip -> clips.add(clip.asInt()));
        return new Proposal(target, "ASSET".equals(target) ? assetId : null, "CARD".equals(target) ? field : null,
                before, reply.path("after").asText(), reply.path("reason").asText(), clips);
    }

    private static RuntimeException unusable() {
        return new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_GATEWAY,
                "The suggested change could not be used. Try describing the problem differently.");
    }

    private StyleBible store(User user, String pageId, StyleBible existing, StyleBible next) {
        Criteria version = existing.version() == 0
                ? new Criteria().orOperator(Criteria.where("styleBible").is(null),
                        Criteria.where("styleBible.version").is(0))
                : Criteria.where("styleBible.version").is(existing.version());
        Query query = new Query(new Criteria().andOperator(
                Criteria.where("_id").is(pageId), Criteria.where("userId").is(user.id()), version));
        if (mongo.updateFirst(query, Update.update("styleBible", next), Page.class).getMatchedCount() == 0) {
            throw Inputs.conflict("The direction changed elsewhere. Reload and try again.");
        }
        return next;
    }

    private static StyleBible card(Page page) {
        return page.styleBible() == null ? StyleBible.EMPTY : page.styleBible();
    }

    private static List<String> rules(List<String> values, String name) {
        List<String> clean = values.stream().filter(value -> value != null && !value.isBlank())
                .map(value -> Inputs.text(value, name, 200)).distinct().toList();
        if (clean.size() > 20) {
            throw Inputs.invalid("never".equals(name)
                    ? "List at most 20 things to avoid" : "List at most 20 things to always do");
        }
        return clean;
    }

    private static List<AssetService.AssetRequest> draftedAssets(JsonNode draft) {
        List<AssetService.AssetRequest> requests = new ArrayList<>();
        Map.of("locations", Asset.Type.LOCATION, "cast", Asset.Type.CHARACTER, "props", Asset.Type.PROP)
                .forEach((key, type) -> draft.path(key).forEach(item -> {
                    String name = Inputs.clip(item.path("name").asText(), 80);
                    String description = Inputs.clip(item.path("description").asText(), 1500);
                    if (!name.isEmpty() && !description.isEmpty()) {
                        requests.add(new AssetService.AssetRequest(type, name, description, null));
                    }
                }));
        requests.sort(java.util.Comparator.comparing(AssetService.AssetRequest::type));
        return requests;
    }

    private static List<String> texts(JsonNode array) {
        List<String> values = new ArrayList<>();
        array.forEach(value -> {
            if (!value.asText().isBlank()) {
                values.add(value.asText().trim());
            }
        });
        return values;
    }

    private static List<String> dataUrls(List<MultipartFile> screenshots) {
        if (screenshots == null) {
            return List.of();
        }
        if (screenshots.size() > MAX_SCREENSHOTS) {
            throw Inputs.invalid("Attach at most " + MAX_SCREENSHOTS + " screenshots");
        }
        long total = 0;
        List<String> urls = new ArrayList<>();
        for (MultipartFile file : screenshots) {
            if (file.getSize() > MAX_SCREENSHOT_BYTES || (total += file.getSize()) > MAX_TOTAL_BYTES) {
                throw Inputs.invalid("Screenshots must be at most 20 MB each and 40 MB together");
            }
            try {
                byte[] bytes = file.getBytes();
                urls.add("data:" + imageType(bytes) + ";base64," + Base64.getEncoder().encodeToString(bytes));
            } catch (IOException exception) {
                throw Inputs.invalid("Unable to read a screenshot");
            }
        }
        return urls;
    }

    static String imageType(byte[] bytes) {
        if (bytes.length > 8 && bytes[0] == (byte) 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') {
            return "image/png";
        }
        if (bytes.length > 3 && bytes[0] == (byte) 0xFF && bytes[1] == (byte) 0xD8 && bytes[2] == (byte) 0xFF) {
            return "image/jpeg";
        }
        if (bytes.length > 12 && new String(bytes, 0, 4, java.nio.charset.StandardCharsets.US_ASCII).equals("RIFF")
                && new String(bytes, 8, 4, java.nio.charset.StandardCharsets.US_ASCII).equals("WEBP")) {
            return "image/webp";
        }
        throw Inputs.invalid("Screenshots must be PNG, JPEG or WebP images");
    }

    private static ObjectNode draftSchema() {
        ObjectNode asset = Drafter.object("name", Drafter.string(), "description", Drafter.string());
        ObjectNode ratio = Drafter.string();
        ratio.putArray("enum").add("9:16").add("16:9").add("1:1");
        ObjectNode mode = Drafter.string();
        mode.put("description", "FIRST_FRAME for one scene per post, REFERENCES for a recurring cast over clips");
        mode.putArray("enum").add("FIRST_FRAME").add("REFERENCES");
        return Drafter.object(
                "card", Drafter.object("look", Drafter.string(), "motion", Drafter.string(), "tone",
                        Drafter.string(), "never", Drafter.array(Drafter.string()), "aspectRatio", ratio,
                        "audience", Drafter.string(), "palette", Drafter.string(), "always",
                        Drafter.array(Drafter.string())),
                "storyPattern", Drafter.string(),
                "videoMode", mode,
                "questions", Drafter.array(Drafter.object("label", Drafter.string(), "allowAuto",
                        Drafter.type("boolean"))),
                "cast", Drafter.array(asset.deepCopy()),
                "locations", Drafter.array(asset.deepCopy()),
                "props", Drafter.array(asset.deepCopy()),
                "ideas", Drafter.array(Drafter.string()),
                "conflicts", Drafter.array(Drafter.string()));
    }
}
