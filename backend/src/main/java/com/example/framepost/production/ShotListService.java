package com.example.framepost.production;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.asset.Asset;
import com.example.framepost.asset.AssetService;
import com.example.framepost.asset.StillImages;
import com.example.framepost.auth.User;
import com.example.framepost.billing.CreditEstimator;
import com.example.framepost.format.Drafter;
import com.example.framepost.format.Format;
import com.example.framepost.format.FormatService;
import com.example.framepost.format.Inputs;
import com.example.framepost.format.StyleBible;
import com.example.framepost.generation.ContentGeneration;
import com.example.framepost.generation.GenerationResponse;
import com.example.framepost.generation.GenerationService;
import com.example.framepost.generation.MediaItemResponse;
import com.example.framepost.page.Page;
import com.example.framepost.page.PageService;
import com.example.framepost.runninghub.RunningHubGenerationService;
import com.example.framepost.storage.StorageService;
import com.example.framepost.storage.StoredUpload;

/** Posts made from a page's format: shot list, approval of costs and clip generation. */
@Service
public class ShotListService {

    private static final int MAX_PROMPT = 7000;

    public record FromFormatRequest(String name, Map<String, String> answers) {
    }

    public record ClipEdit(String id, String action, String camera, List<String> assetIds, Integer seconds,
            String prompt) {
    }

    public record ShotListRequest(Long version, List<ClipEdit> clips) {
    }

    public record GenerateRequest(Long version, String prompt, String model) {
    }

    public record FrameRequest(Long version, String generationId) {
    }

    public record Answer(String question, String answer) {
    }

    /** {@code creative} is null for productions not made from a format. */
    public record ShotList(String productionId, CreativePlan creative, List<Answer> answers) {
    }

    public record ClipPlan(int order, String prompt, Long credits, List<String> problems, String generationId,
            String status, String error, String videoUrl, String videoKey, String framePrompt, Long frameCredits,
            String frameGenerationId, String frameStatus, String frameUrl) {
    }

    public record Plan(long version, Format.VideoMode videoMode, String imageModel, List<ClipPlan> clips) {
    }

    private final ProductionService productions;
    private final ProductionRepository repository;
    private final PageService pages;
    private final FormatService formats;
    private final AssetService assets;
    private final Drafter drafter;
    private final GenerationService generations;
    private final RunningHubGenerationService workflows;
    private final StillImages images;
    private final CreditEstimator estimator;
    private final StorageService storage;
    private final GenerationProvenanceRepository provenance;
    private final MongoTemplate mongo;

    public ShotListService(ProductionService productions, ProductionRepository repository, PageService pages,
            FormatService formats, AssetService assets, Drafter drafter, GenerationService generations,
            RunningHubGenerationService workflows, StillImages images, CreditEstimator estimator,
            StorageService storage, GenerationProvenanceRepository provenance, MongoTemplate mongo) {
        this.productions = productions;
        this.repository = repository;
        this.pages = pages;
        this.formats = formats;
        this.assets = assets;
        this.drafter = drafter;
        this.generations = generations;
        this.workflows = workflows;
        this.images = images;
        this.estimator = estimator;
        this.storage = storage;
        this.provenance = provenance;
        this.mongo = mongo;
    }

    /** Creates a production that keeps the format as it is now. */
    public ShotList create(User user, String pageId, FromFormatRequest request) {
        Page page = pages.get(user, pageId);
        Format format = formats.get(user, pageId);
        if (format.storyPattern().isBlank()) {
            throw Inputs.invalid("Set up the page's format first");
        }
        Map<String, String> answers = new LinkedHashMap<>();
        Map<String, String> given = request.answers() == null ? Map.of() : request.answers();
        for (Format.Question question : format.questions()) {
            String answer = Inputs.text(given.get(question.id()), question.label(), 500);
            if (answer.isEmpty() && !question.allowAuto()) {
                throw Inputs.invalid("Answer \"" + question.label() + "\"");
            }
            answers.put(question.id(), answer);
        }
        String idea = Inputs.text(given.get("idea"), "idea", 500);
        answers.put("idea", idea);

        String name = request.name() == null || request.name().isBlank()
                ? idea.isEmpty() ? format.name() : Inputs.clip(idea, 80)
                : request.name();
        var created = productions.create(user, pageId, new ProductionService.ProductionRequest(name, null));
        CreativePlan creative = new CreativePlan(format.id(), format.version(),
                new CreativePlan.Snapshot(page.styleBible() == null ? StyleBible.EMPTY : page.styleBible(),
                        format.storyPattern(), format.questions(), format.videoMode(), format.videoSettings(),
                        format.imageModel(), format.assetIds()),
                answers, List.of(), 1);
        Production production = productions.load(user, pageId, created.id());
        mongo.updateFirst(owned(user, production.id()), Update.update("creative", creative), Production.class);
        return shotList(production.id(), creative);
    }

    public ShotList get(User user, String pageId, String id) {
        return shotList(id, productions.load(user, pageId, id).creative());
    }

    /** Drafts a new shot list that follows the story pattern. */
    public ShotList draftShotList(User user, String pageId, String id, Long version) {
        Production production = require(user, pageId, id, version);
        CreativePlan creative = production.creative();
        CreativePlan.Snapshot format = styled(user, pageId, production);
        List<Asset> members = members(user, pageId, id, format);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("direction", format.card());
        if (production.brief() != null && !production.brief().isBlank()) {
            data.put("brief", production.brief());
        }
        if (production.goal() != null && !production.goal().isBlank()) {
            data.put("goal", production.goal());
        }
        data.put("storyPattern", format.storyPattern());
        data.put("answers", shotList(id, creative).answers());
        data.put("clipCount", format.videoSettings().clipCount());
        data.put("secondsPerClip", format.videoSettings().duration());
        data.put("assets", members.stream().map(asset -> Map.of("id", asset.id(), "type", asset.type().name(),
                "name", asset.name(), "description", asset.promptDescription())).toList());
        JsonNode reply = drafter.draft(user, pageId, "shot-list", data, List.of(),
                Drafter.object("clips", Drafter.array(Drafter.object(
                        "action", Drafter.string(),
                        "camera", Drafter.string(),
                        "assetIds", Drafter.array(Drafter.string())))));

        List<String> known = members.stream().map(Asset::id).toList();
        String location = members.stream().filter(asset -> asset.type() == Asset.Type.LOCATION)
                .map(Asset::id).findFirst().orElse(null);
        List<CreativePlan.Clip> clips = new ArrayList<>();
        int seconds = Integer.parseInt(format.videoSettings().duration());
        for (JsonNode clip : reply.path("clips")) {
            if (clips.size() == format.videoSettings().clipCount()) {
                break;
            }
            List<String> assetIds = new ArrayList<>();
            clip.path("assetIds").forEach(assetId -> {
                if (known.contains(assetId.asText())) {
                    assetIds.add(assetId.asText());
                }
            });
            boolean hasLocation = members.stream().anyMatch(asset -> asset.type() == Asset.Type.LOCATION
                    && assetIds.contains(asset.id()));
            if (!hasLocation && location != null) {
                assetIds.addFirst(location);
            }
            clips.add(new CreativePlan.Clip(UUID.randomUUID().toString(), clips.size() + 1,
                    Inputs.clip(clip.path("action").asText(), 2000),
                    Inputs.clip(clip.path("camera").asText(), 500), assetIds, seconds, null, null, null));
        }
        if (clips.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "OpenAI returned no clips. Try again.");
        }
        return save(user, production, creative.withClips(clips));
    }

    /** Replaces the shot list. A clip whose content is unchanged keeps its generation. */
    public ShotList saveShotList(User user, String pageId, String id, ShotListRequest request) {
        Production production = require(user, pageId, id, request.version());
        CreativePlan creative = production.creative();
        if (request.clips() == null || request.clips().size() > 12) {
            throw Inputs.invalid("A shot list has at most 12 clips");
        }
        List<String> known = assets.entities(user, pageId, id).stream().map(Asset::id).toList();
        List<CreativePlan.Clip> clips = new ArrayList<>();
        for (ClipEdit edit : request.clips()) {
            CreativePlan.Clip previous = creative.clips().stream()
                    .filter(clip -> clip.id().equals(edit.id())).findFirst().orElse(null);
            List<String> assetIds = edit.assetIds() == null ? List.of()
                    : edit.assetIds().stream().filter(known::contains).distinct().toList();
            String action = Inputs.required(edit.action(), "action", 2000);
            String camera = Inputs.text(edit.camera(), "camera", 500);
            int seconds = edit.seconds() == null
                    ? Integer.parseInt(creative.format().videoSettings().duration()) : edit.seconds();
            if (!List.of(3, 4, 5, 6, 7, 8, 10, 12, 15).contains(seconds)) {
                throw Inputs.invalid("seconds must be one of 3, 4, 5, 6, 7, 8, 10, 12 or 15");
            }
            String prompt = edit.prompt() == null || edit.prompt().isBlank()
                    ? null : Inputs.text(edit.prompt(), "prompt", MAX_PROMPT);
            boolean unchanged = previous != null && previous.action().equals(action)
                    && previous.camera().equals(camera) && previous.assetIds().equals(assetIds)
                    && previous.seconds() == seconds && Objects.equals(previous.prompt(), prompt);
            clips.add(new CreativePlan.Clip(previous == null ? UUID.randomUUID().toString() : previous.id(),
                    clips.size() + 1, action, camera, assetIds, seconds, prompt,
                    unchanged ? previous.generationId() : null,
                    previous == null ? null : previous.frameGenerationId()));
        }
        return save(user, production, creative.withClips(clips));
    }

    /** The prompts, costs and blockers for every clip, shown before the user approves generation. */
    public Plan plan(User user, String pageId, String id) {
        Production production = require(user, pageId, id, null);
        CreativePlan creative = production.creative();
        CreativePlan.Snapshot format = styled(user, pageId, production);
        List<Asset> members = members(user, pageId, id, format);

        List<String> ids = new ArrayList<>();
        creative.clips().forEach(clip -> {
            if (clip.generationId() != null) {
                ids.add(clip.generationId());
            }
            if (clip.frameGenerationId() != null) {
                ids.add(clip.frameGenerationId());
            }
        });
        Map<String, GenerationResponse> made = new LinkedHashMap<>();
        if (!ids.isEmpty()) {
            generations.getMany(user, pageId, ids).forEach(generation -> made.put(generation.id(), generation));
        }

        boolean firstFrame = format.videoMode() == Format.VideoMode.FIRST_FRAME;
        List<ClipPlan> clips = new ArrayList<>();
        for (CreativePlan.Clip clip : creative.clips()) {
            List<Asset> ordered = PromptComposer.referenceOrder(clip.assetIds(), members);
            String prompt = prompt(format, clip, ordered);
            GenerationResponse video = clip.generationId() == null ? null : made.get(clip.generationId());
            GenerationResponse frame = clip.frameGenerationId() == null ? null : made.get(clip.frameGenerationId());
            String framePrompt = firstFrame ? PromptComposer.framePrompt(format.card(), clip, ordered) : null;
            Long frameCredits = firstFrame ? images.credits(user, pageId, format.imageModel(),
                    format.videoSettings().aspectRatio(), framePrompt,
                    images.acceptsReferences(format.imageModel())) : null;

            clips.add(new ClipPlan(clip.order(), prompt, videoCredits(user, pageId, format, clip, prompt),
                    problems(format, ordered, prompt, frame), clip.generationId(), status(clip.generationId(), video),
                    video == null ? null : video.error(), outputUrl(video), outputKey(video), framePrompt, frameCredits,
                    clip.frameGenerationId(), status(clip.frameGenerationId(), frame), outputUrl(frame)));
        }
        return new Plan(creative.version(), format.videoMode(), format.imageModel(), clips);
    }

    /** Generates one clip with exactly the prompt the user approved. */
    public ShotList generateClip(User user, String pageId, String id, int order, GenerateRequest request) {
        Production production = require(user, pageId, id, required(request.version()));
        CreativePlan creative = production.creative();
        CreativePlan.Snapshot format = styled(user, pageId, production);
        CreativePlan.Clip clip = clip(creative, order);
        List<Asset> ordered = PromptComposer.referenceOrder(clip.assetIds(), members(user, pageId, id, format));
        String prompt = prompt(format, clip, ordered);
        if (!prompt.equals(request.prompt())) {
            throw Inputs.conflict("The prompt changed since you approved it. Review the plan again.");
        }
        GenerationResponse frame = clip.frameGenerationId() == null
                ? null : generations.get(user, pageId, clip.frameGenerationId());
        List<String> problems = problems(format, ordered, prompt, frame);
        if (!problems.isEmpty()) {
            throw Inputs.invalid(problems.getFirst());
        }

        Map<String, MultipartFile> files = new LinkedHashMap<>();
        if (format.videoMode() == Format.VideoMode.FIRST_FRAME) {
            MediaItemResponse image = image(frame);
            files.put("image", new StoredUpload(image.name(), image.contentType(), storage.read(image.key())));
        } else {
            for (int index = 0; index < ordered.size(); index++) {
                Asset.Reference reference = ordered.get(index).primaryReference().orElseThrow();
                files.put(PromptComposer.REFERENCE_SLOTS.get(index), upload(reference));
            }
        }

        String generationId = UUID.randomUUID().toString();
        ShotList saved = save(user, production, creative.withClips(replace(creative, new CreativePlan.Clip(clip.id(),
                clip.order(), clip.action(), clip.camera(), clip.assetIds(), clip.seconds(), clip.prompt(),
                generationId, clip.frameGenerationId()))));
        try {
            workflows.start(generationId, user, pageId, format.videoMode().workflowKey(),
                    videoValues(format, clip, prompt), files, Map.of(), format.videoSettings().instanceType());
        } catch (RuntimeException exception) {
            revert(user, production.id(), saved.creative(), clip);
            throw exception;
        }
        record(user, production, clip.order(), generationId, ordered);
        return saved;
    }

    /** Generates the first frame of a clip. */
    public ShotList generateFrame(User user, String pageId, String id, int order, GenerateRequest request) {
        Production production = require(user, pageId, id, required(request.version()));
        CreativePlan creative = production.creative();
        CreativePlan.Snapshot format = styled(user, pageId, production);
        CreativePlan.Clip clip = clip(creative, order);
        List<Asset> ordered = PromptComposer.referenceOrder(clip.assetIds(), members(user, pageId, id, format));
        String prompt = Inputs.required(request.prompt(), "prompt", MAX_PROMPT);
        String model = request.model() == null || request.model().isBlank() ? format.imageModel() : request.model();
        if (!images.models().contains(model)) {
            throw Inputs.invalid("Unknown image model");
        }
        List<MultipartFile> references = new ArrayList<>();
        if (images.acceptsReferences(model)) {
            ordered.stream().map(Asset::primaryReference).flatMap(java.util.Optional::stream).limit(4)
                    .forEach(reference -> references.add(upload(reference)));
        }

        String generationId = UUID.randomUUID().toString();
        ShotList saved = save(user, production, creative.withClips(replace(creative, withFrame(clip, generationId))));
        try {
            images.start(generationId, user, pageId, model, format.videoSettings().aspectRatio(), prompt, references);
        } catch (RuntimeException exception) {
            revert(user, production.id(), saved.creative(), clip);
            throw exception;
        }
        record(user, production, clip.order(), generationId, ordered);
        return saved;
    }

    /** Uses an existing image as a clip's first frame, or clears it. */
    public ShotList setFrame(User user, String pageId, String id, int order, FrameRequest request) {
        Production production = require(user, pageId, id, required(request.version()));
        CreativePlan creative = production.creative();
        CreativePlan.Clip clip = clip(creative, order);
        String generationId = request.generationId() == null || request.generationId().isBlank()
                ? null : request.generationId().trim();
        if (generationId != null) {
            GenerationResponse frame = generations.get(user, pageId, generationId);
            if (frame.mediaType() != ContentGeneration.MediaType.IMAGE) {
                throw Inputs.invalid("Choose an image generation");
            }
        }
        return save(user, production, creative.withClips(replace(creative, withFrame(clip, generationId))));
    }

    private static CreativePlan.Clip withFrame(CreativePlan.Clip clip, String frameGenerationId) {
        return new CreativePlan.Clip(clip.id(), clip.order(), clip.action(), clip.camera(), clip.assetIds(),
                clip.seconds(), clip.prompt(), null, frameGenerationId);
    }

    private static List<CreativePlan.Clip> replace(CreativePlan creative, CreativePlan.Clip changed) {
        return creative.clips().stream().map(clip -> clip.id().equals(changed.id()) ? changed : clip).toList();
    }

    /** The assets the format names, plus those made for this production. Styles are not drawn as a subject. */
    private List<Asset> members(User user, String pageId, String productionId, CreativePlan.Snapshot format) {
        return assets.entities(user, pageId, productionId).stream()
                .filter(asset -> asset.type() != Asset.Type.STYLE)
                .filter(asset -> format.assetIds().isEmpty() || format.assetIds().contains(asset.id())
                        || asset.scope() == Asset.Scope.PRODUCTION
                        || format.videoMode() == Format.VideoMode.FIRST_FRAME)
                .toList();
    }

    /** The production's format snapshot with its style overrides applied, except where the page locks a field. */
    private CreativePlan.Snapshot styled(User user, String pageId, Production production) {
        CreativePlan.Snapshot format = production.creative().format();
        if (production.styleOverride().isEmpty()) {
            return format;
        }
        StyleBible page = pages.get(user, pageId).styleBible();
        return new CreativePlan.Snapshot(
                format.card().overriddenBy(production.styleOverride(), page == null ? List.of() : page.lockedFields()),
                format.storyPattern(), format.questions(), format.videoMode(), format.videoSettings(),
                format.imageModel(), format.assetIds());
    }

    private static String prompt(CreativePlan.Snapshot format, CreativePlan.Clip clip, List<Asset> ordered) {
        return clip.prompt() != null ? clip.prompt() : PromptComposer.videoPrompt(format.card(), clip, ordered,
                format.videoMode() == Format.VideoMode.REFERENCES);
    }

    private static List<String> problems(CreativePlan.Snapshot format, List<Asset> ordered, String prompt,
            GenerationResponse frame) {
        List<String> problems = new ArrayList<>();
        if (prompt.length() > MAX_PROMPT) {
            problems.add("The prompt is longer than " + MAX_PROMPT + " characters");
        }
        if (format.videoMode() == Format.VideoMode.FIRST_FRAME) {
            if (frame == null || frame.status() != ContentGeneration.Status.COMPLETED || image(frame) == null) {
                problems.add("Needs a finished first frame");
            }
        } else {
            if (ordered.stream().noneMatch(asset -> asset.type() == Asset.Type.LOCATION)) {
                problems.add("Pick a location");
            }
            ordered.stream().filter(asset -> asset.primaryReference().isEmpty())
                    .forEach(asset -> problems.add(asset.name() + " has no reference image"));
        }
        return problems;
    }

    private static Map<String, String> videoValues(CreativePlan.Snapshot format, CreativePlan.Clip clip,
            String prompt) {
        return Map.of(
                "prompt", prompt,
                "duration", String.valueOf(clip.seconds()),
                "longestSide", format.videoSettings().longestSide(),
                "aspectRatio", format.videoSettings().aspectRatio());
    }

    private Long videoCredits(User user, String pageId, CreativePlan.Snapshot format, CreativePlan.Clip clip,
            String prompt) {
        var estimate = generations.estimateRunningHub(user, pageId, format.videoMode().workflowKey(),
                format.videoSettings().instanceType(), videoValues(format, clip, prompt));
        return estimator.credits(estimate.workflowKey(), estimate.estimatedUsd());
    }

    private static String status(String generationId, GenerationResponse generation) {
        if (generationId == null) {
            return null;
        }
        return generation == null ? "MISSING" : generation.status().name();
    }

    private static MediaItemResponse image(GenerationResponse generation) {
        return generation == null ? null : generation.outputs().stream()
                .filter(output -> output.contentType() != null && output.contentType().startsWith("image/"))
                .findFirst().orElse(null);
    }

    private static String outputUrl(GenerationResponse generation) {
        return generation == null || generation.outputs().isEmpty() ? null : generation.outputs().getFirst().url();
    }

    private static String outputKey(GenerationResponse generation) {
        return generation == null || generation.outputs().isEmpty() ? null : generation.outputs().getFirst().key();
    }

    private StoredUpload upload(Asset.Reference reference) {
        String key = reference.storageKey();
        String extension = key.substring(key.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT);
        String contentType = switch (extension) {
            case "png" -> "image/png";
            case "webp" -> "image/webp";
            default -> "image/jpeg";
        };
        return new StoredUpload("reference-" + reference.id() + "." + extension, contentType, storage.read(key));
    }

    private void record(User user, Production production, int order, String generationId, List<Asset> used) {
        CreativePlan creative = production.creative();
        provenance.save(new GenerationProvenance(generationId, user.id(), production.pageId(), production.id(), order,
                creative.formatId(), creative.formatVersion(),
                used.stream().map(asset -> new GenerationProvenance.AssetRef(asset.id(), asset.version(), null))
                        .toList(),
                Instant.now(), null));
        repository.appendGeneration(production.id(), generationId, Instant.now());
    }

    /** Best effort: gives the clip back its earlier output when a start fails. */
    private void revert(User user, String productionId, CreativePlan current, CreativePlan.Clip original) {
        write(user, productionId, current.withClips(replace(current, original)), current.version());
    }

    private Production require(User user, String pageId, String id, Long version) {
        Production production = productions.load(user, pageId, id);
        if (production.creative() == null) {
            throw Inputs.invalid("This production was not made from a format");
        }
        if (version != null && version != production.creative().version()) {
            throw Inputs.conflict("The shot list changed since you opened it. Reload and try again.");
        }
        return production;
    }

    private static Long required(Long version) {
        if (version == null) {
            throw Inputs.invalid("version is required");
        }
        return version;
    }

    private static CreativePlan.Clip clip(CreativePlan creative, int order) {
        return creative.clips().stream().filter(clip -> clip.order() == order).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Clip not found"));
    }

    private ShotList save(User user, Production production, CreativePlan next) {
        if (!write(user, production.id(), next, production.creative().version())) {
            throw Inputs.conflict("The shot list changed since you opened it. Reload and try again.");
        }
        return shotList(production.id(), next);
    }

    /** Replaces only the plan, so generations appended meanwhile are kept. */
    private boolean write(User user, String productionId, CreativePlan next, long expectedVersion) {
        Query query = owned(user, productionId).addCriteria(Criteria.where("creative.version").is(expectedVersion));
        Update update = Update.update("creative", next).set("updatedAt", Instant.now());
        return mongo.updateFirst(query, update, Production.class).getMatchedCount() > 0;
    }

    private static Query owned(User user, String productionId) {
        return new Query(Criteria.where("_id").is(productionId).and("userId").is(user.id()));
    }

    private static ShotList shotList(String productionId, CreativePlan creative) {
        if (creative == null) {
            return new ShotList(productionId, null, List.of());
        }
        List<Answer> answers = new ArrayList<>();
        creative.format().questions().forEach(question -> answers.add(new Answer(question.label(),
                orAuto(creative.answers().get(question.id())))));
        String idea = creative.answers().get("idea");
        if (idea != null && !idea.isBlank()) {
            answers.add(new Answer("Idea", idea));
        }
        return new ShotList(productionId, creative, answers);
    }

    private static String orAuto(String answer) {
        return answer == null || answer.isBlank() ? "Auto" : answer;
    }
}
