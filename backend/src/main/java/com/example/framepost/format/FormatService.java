package com.example.framepost.format;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.event.EventListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;

import com.example.framepost.asset.Asset;
import com.example.framepost.asset.AssetService;
import com.example.framepost.asset.StillImages;
import com.example.framepost.auth.User;
import com.example.framepost.page.Page;
import com.example.framepost.page.PageDeletedEvent;
import com.example.framepost.page.PageService;
import com.example.framepost.runninghub.WorkflowDefinition;
import com.example.framepost.runninghub.WorkflowRegistry;

@Service
public class FormatService {

    private static final int MAX_CLIPS = 12;

    public record FormatRequest(String name, String storyPattern, List<Format.Question> questions,
            List<String> ideas, Format.VideoMode videoMode, Format.VideoSettings videoSettings, String imageModel,
            List<String> assetIds, Long lockVersion) {
    }

    private final FormatRepository formats;
    private final PageService pages;
    private final AssetService assets;
    private final StillImages images;
    private final WorkflowRegistry workflows;

    public FormatService(FormatRepository formats, PageService pages, AssetService assets, StillImages images,
            WorkflowRegistry workflows) {
        this.formats = formats;
        this.pages = pages;
        this.assets = assets;
        this.images = images;
        this.workflows = workflows;
    }

    /** The page's format, or an unsaved draft with defaults. */
    public Format get(User user, String pageId) {
        Page page = pages.get(user, pageId);
        return find(user, pageId).orElseGet(() -> blank(page));
    }

    public Format save(User user, String pageId, FormatRequest request) {
        Format existing = get(user, pageId);
        checkVersion(existing, request.lockVersion());
        Format.VideoMode mode = request.videoMode() == null ? existing.videoMode() : request.videoMode();
        Format.VideoSettings settings = request.videoSettings() == null
                ? existing.videoSettings() : request.videoSettings();
        validate(mode, settings);
        String imageModel = request.imageModel() == null || request.imageModel().isBlank()
                ? existing.imageModel() : request.imageModel();
        if (!images.models().contains(imageModel)) {
            throw Inputs.invalid("Unknown image model");
        }
        List<String> assetIds = request.assetIds() == null ? existing.assetIds() : request.assetIds();
        List<String> known = assets.entities(user, pageId).stream().map(Asset::id).toList();
        assetIds = assetIds.stream().filter(known::contains).distinct().toList();

        return store(new Format(existing.id(), existing.userId(), existing.pageId(),
                Inputs.required(request.name(), "name", 80), Format.Status.DRAFT,
                Inputs.text(request.storyPattern(), "storyPattern", 3000), questions(request.questions()),
                ideas(request.ideas()), mode, settings, imageModel, assetIds, existing.version(),
                existing.lockVersion(), existing.createdAt(), Instant.now()));
    }

    /** Saves a new version that later productions use. */
    public Format lock(User user, String pageId, Long lockVersion) {
        Format existing = find(user, pageId)
                .orElseThrow(() -> Inputs.invalid("Save the format before locking it"));
        checkVersion(existing, lockVersion);
        Page page = pages.get(user, pageId);
        if (page.styleBible() == null || page.styleBible().look().isBlank()) {
            throw Inputs.invalid("Describe the look on the direction card before locking");
        }
        if (existing.storyPattern().isBlank()) {
            throw Inputs.invalid("Add a story pattern before locking");
        }
        validate(existing.videoMode(), existing.videoSettings());
        if (existing.videoMode() == Format.VideoMode.REFERENCES
                && members(user, existing).stream().noneMatch(asset -> asset.type() == Asset.Type.LOCATION
                        && asset.primaryReference().isPresent())) {
            throw Inputs.invalid("Reference videos need a location with a reference image");
        }
        return store(new Format(existing.id(), existing.userId(), existing.pageId(), existing.name(),
                Format.Status.LOCKED, existing.storyPattern(), existing.questions(), existing.ideas(),
                existing.videoMode(), existing.videoSettings(), existing.imageModel(), existing.assetIds(),
                existing.version() + 1, existing.lockVersion(), existing.createdAt(), Instant.now()));
    }

    /** The assets a format may use: the ones it names, or every asset of the page. */
    public List<Asset> members(User user, Format format) {
        return assets.entities(user, format.pageId()).stream()
                .filter(asset -> format.assetIds().isEmpty() || format.assetIds().contains(asset.id()))
                .toList();
    }

    /** Fills a draft from model output without replacing a pattern the user already has. */
    void applyDraft(User user, String pageId, String pattern, List<String> questions, List<Boolean> allowAuto,
            List<String> ideas, Format.VideoMode mode) {
        Format existing = get(user, pageId);
        if (existing.status() == Format.Status.LOCKED) {
            return;
        }
        boolean fresh = existing.storyPattern().isBlank();
        List<Format.Question> drafted = new ArrayList<>();
        for (int index = 0; index < Math.min(3, questions.size()); index++) {
            drafted.add(new Format.Question(UUID.randomUUID().toString(), Inputs.clip(questions.get(index), 200),
                    allowAuto.get(index)));
        }
        store(new Format(existing.id(), existing.userId(), existing.pageId(), existing.name(), existing.status(),
                fresh ? Inputs.clip(pattern, 3000) : existing.storyPattern(),
                fresh ? drafted : existing.questions(),
                ideas.stream().limit(5).map(idea -> Inputs.clip(idea, 300)).toList(),
                fresh ? mode : existing.videoMode(), existing.videoSettings(), existing.imageModel(),
                existing.assetIds(), existing.version(), existing.lockVersion(), existing.createdAt(),
                Instant.now()));
    }

    @EventListener
    public void onPageDeleted(PageDeletedEvent event) {
        formats.findById(event.pageId())
                .filter(format -> format.userId().equals(event.userId()))
                .ifPresent(formats::delete);
    }

    private Optional<Format> find(User user, String pageId) {
        return formats.findById(pageId).filter(format -> format.userId().equals(user.id()));
    }

    private Format blank(Page page) {
        String aspectRatio = page.styleBible() == null || page.styleBible().aspectRatio().isBlank()
                ? "9:16" : page.styleBible().aspectRatio();
        Instant now = Instant.now();
        return new Format(page.id(), page.userId(), page.id(), "Main format", Format.Status.DRAFT, "", List.of(),
                List.of(), Format.VideoMode.REFERENCES,
                new Format.VideoSettings("5", 3, "1024", aspectRatio, "default"), images.defaultModel(aspectRatio),
                List.of(), 0, null, now, now);
    }

    private Format store(Format format) {
        try {
            return formats.save(format);
        } catch (OptimisticLockingFailureException | DuplicateKeyException exception) {
            throw Inputs.conflict("The format changed elsewhere. Reload and try again.");
        }
    }

    private static void checkVersion(Format existing, Long lockVersion) {
        if (existing.lockVersion() != null && !existing.lockVersion().equals(lockVersion)) {
            throw Inputs.conflict("The format changed elsewhere. Reload and try again.");
        }
    }

    private void validate(Format.VideoMode mode, Format.VideoSettings settings) {
        if (settings.clipCount() < 1 || settings.clipCount() > MAX_CLIPS) {
            throw Inputs.invalid("clipCount must be between 1 and " + MAX_CLIPS);
        }
        if (!List.of("default", "plus").contains(settings.instanceType())) {
            throw Inputs.invalid("instanceType must be default or plus");
        }
        WorkflowDefinition workflow = workflows.find(mode.workflowKey())
                .orElseThrow(() -> Inputs.invalid("The video workflow is not available"));
        requireOption(workflow, "duration", settings.duration());
        requireOption(workflow, "longestSide", settings.longestSide());
        requireOption(workflow, "aspectRatio", settings.aspectRatio());
    }

    private static void requireOption(WorkflowDefinition workflow, String name, String value) {
        List<String> options = workflow.inputs().stream()
                .filter(input -> input.name().equals(name))
                .map(WorkflowDefinition.InputDefinition::options)
                .findFirst().orElse(null);
        if (value == null || options != null && !options.contains(value)) {
            throw Inputs.invalid(name + " must be one of " + options);
        }
    }

    private static List<Format.Question> questions(List<Format.Question> questions) {
        if (questions == null) {
            return List.of();
        }
        if (questions.size() > 3) {
            throw Inputs.invalid("A format asks at most 3 questions");
        }
        return questions.stream()
                .map(question -> new Format.Question(
                        question.id() == null || question.id().isBlank()
                                ? UUID.randomUUID().toString() : question.id(),
                        Inputs.required(question.label(), "question", 200), question.allowAuto()))
                .toList();
    }

    private static List<String> ideas(List<String> ideas) {
        if (ideas == null) {
            return List.of();
        }
        return ideas.stream().filter(idea -> idea != null && !idea.isBlank()).limit(5)
                .map(idea -> Inputs.text(idea, "idea", 300)).toList();
    }
}
