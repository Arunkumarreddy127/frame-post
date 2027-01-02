package com.example.framepost.asset;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.auth.User;
import com.example.framepost.format.Inputs;
import com.example.framepost.format.StyleBible;
import com.example.framepost.generation.ContentGeneration;
import com.example.framepost.generation.GenerationService;
import com.example.framepost.generation.MediaItemResponse;
import com.example.framepost.page.PageDeletedEvent;
import com.example.framepost.page.PageService;
import com.example.framepost.storage.StorageKeys;
import com.example.framepost.storage.StorageService;

@Service
public class AssetService {

    private static final Logger LOG = LoggerFactory.getLogger(AssetService.class);
    private static final int MAX_ASSETS = 30;
    private static final int MAX_REFERENCES = 6;
    private static final int MAX_CANDIDATES = 12;

    public record ReferenceResponse(String id, String url, String generationId, boolean primary) {
    }

    public record AssetResponse(String id, Asset.Type type, String name, String promptDescription,
            List<ReferenceResponse> references, List<String> candidateGenerationIds, Long version) {
    }

    public record AssetRequest(Asset.Type type, String name, String promptDescription, Long version) {
    }

    /** What will be sent and charged, shown to the user before they approve it. */
    public record ImagePlan(String model, String prompt, Long credits, List<String> models) {
    }

    private final AssetRepository assets;
    private final PageService pages;
    private final GenerationService generations;
    private final StorageService storage;
    private final StillImages images;

    public AssetService(AssetRepository assets, PageService pages, GenerationService generations,
            StorageService storage, StillImages images) {
        this.assets = assets;
        this.pages = pages;
        this.generations = generations;
        this.storage = storage;
        this.images = images;
    }

    public List<AssetResponse> list(User user, String pageId) {
        return entities(user, pageId).stream().map(this::response).toList();
    }

    public List<Asset> entities(User user, String pageId) {
        pages.get(user, pageId);
        return assets.findByUserIdAndPageIdOrderByCreatedAtAsc(user.id(), pageId);
    }

    public Asset entity(User user, String pageId, String id) {
        pages.get(user, pageId);
        return assets.findByIdAndUserIdAndPageId(id, user.id(), pageId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Asset not found"));
    }

    public AssetResponse create(User user, String pageId, AssetRequest request) {
        if (entities(user, pageId).size() >= MAX_ASSETS) {
            throw Inputs.invalid("A page can have at most " + MAX_ASSETS + " assets");
        }
        return response(assets.save(asset(user, pageId, request)));
    }

    /** Adds drafted assets, only when the page has none yet. */
    public void createDrafted(User user, String pageId, List<AssetRequest> requests) {
        if (entities(user, pageId).isEmpty()) {
            requests.stream().limit(MAX_ASSETS)
                    .forEach(request -> assets.save(asset(user, pageId, request)));
        }
    }

    public AssetResponse update(User user, String pageId, String id, AssetRequest request) {
        Asset existing = entity(user, pageId, id);
        if (request.version() != null && !request.version().equals(existing.version())) {
            throw Inputs.conflict("This asset changed elsewhere. Reload and try again.");
        }
        if (request.type() == null) {
            throw Inputs.invalid("type is required");
        }
        return save(existing.with(request.type(), Inputs.required(request.name(), "name", 80),
                Inputs.required(request.promptDescription(), "description", 1500), existing.references(),
                existing.candidateGenerationIds()));
    }

    public void delete(User user, String pageId, String id) {
        Asset existing = entity(user, pageId, id);
        assets.delete(existing);
        existing.references().forEach(reference -> deleteFile(reference.storageKey()));
    }

    public AssetResponse addReference(User user, String pageId, String id, String generationId, String outputKey) {
        Asset existing = entity(user, pageId, id);
        if (existing.references().size() >= MAX_REFERENCES) {
            throw Inputs.invalid("An asset can have at most " + MAX_REFERENCES + " reference images");
        }
        MediaItemResponse output = imageOutput(user, pageId, generationId, outputKey);
        String referenceId = UUID.randomUUID().toString();
        String extension = output.key().substring(output.key().lastIndexOf('.') + 1);
        String username = StorageKeys.slug(user.username());
        String target = "assets/" + (username.isEmpty() ? "user" : username) + "-" + user.id() + "/" + pageId + "/"
                + id + "/" + referenceId + "." + extension;
        storage.copy(output.key(), target);
        List<Asset.Reference> references = new ArrayList<>(existing.references());
        references.add(new Asset.Reference(referenceId, target, generationId, output.key(), references.isEmpty()));
        try {
            return save(existing.with(existing.type(), existing.name(), existing.promptDescription(), references,
                    existing.candidateGenerationIds()));
        } catch (RuntimeException exception) {
            deleteFile(target);
            throw exception;
        }
    }

    public AssetResponse setPrimary(User user, String pageId, String id, String referenceId) {
        Asset existing = entity(user, pageId, id);
        requireReference(existing, referenceId);
        List<Asset.Reference> references = existing.references().stream()
                .map(reference -> new Asset.Reference(reference.id(), reference.storageKey(),
                        reference.generationId(), reference.outputKey(), reference.id().equals(referenceId)))
                .toList();
        return save(existing.with(existing.type(), existing.name(), existing.promptDescription(), references,
                existing.candidateGenerationIds()));
    }

    public AssetResponse removeReference(User user, String pageId, String id, String referenceId) {
        Asset existing = entity(user, pageId, id);
        Asset.Reference removed = requireReference(existing, referenceId);
        List<Asset.Reference> references = new ArrayList<>(existing.references());
        references.remove(removed);
        if (removed.primary() && !references.isEmpty()) {
            Asset.Reference first = references.getFirst();
            references.set(0, new Asset.Reference(first.id(), first.storageKey(), first.generationId(),
                    first.outputKey(), true));
        }
        AssetResponse saved = save(existing.with(existing.type(), existing.name(), existing.promptDescription(),
                references, existing.candidateGenerationIds()));
        deleteFile(removed.storageKey());
        return saved;
    }

    public ImagePlan imagePlan(User user, String pageId, String id, String model) {
        Asset asset = entity(user, pageId, id);
        StyleBible card = card(user, pageId);
        String chosen = model == null || model.isBlank() ? images.defaultModel(card.aspectRatio()) : model;
        if (!images.models().contains(chosen)) {
            throw Inputs.invalid("Unknown image model");
        }
        String prompt = referencePrompt(card, asset);
        return new ImagePlan(chosen, prompt,
                images.credits(user, pageId, chosen, card.aspectRatio(), prompt, false), images.models());
    }

    /** Starts one candidate image for the asset and remembers it before it runs. */
    public AssetResponse generateImage(User user, String pageId, String id, String model, String prompt) {
        Asset existing = entity(user, pageId, id);
        String cleanPrompt = Inputs.required(prompt, "prompt", 7000);
        if (!images.models().contains(model)) {
            throw Inputs.invalid("Unknown image model");
        }
        String generationId = UUID.randomUUID().toString();
        List<String> candidates = new ArrayList<>(existing.candidateGenerationIds());
        candidates.addFirst(generationId);
        save(existing.with(existing.type(), existing.name(), existing.promptDescription(), existing.references(),
                candidates.stream().limit(MAX_CANDIDATES).toList()));
        images.start(generationId, user, pageId, model, card(user, pageId).aspectRatio(), cleanPrompt, List.of());
        return response(entity(user, pageId, id));
    }

    @EventListener
    public void onPageDeleted(PageDeletedEvent event) {
        List<Asset> owned = assets.findByUserIdAndPageIdOrderByCreatedAtAsc(event.userId(), event.pageId());
        assets.deleteAll(owned);
        owned.forEach(asset -> asset.references().forEach(reference -> deleteFile(reference.storageKey())));
    }

    static String referencePrompt(StyleBible card, Asset asset) {
        String subject = switch (asset.type()) {
            case CHARACTER -> "Full-body character reference of %s: %s. One character, neutral standing pose, "
                    + "three-quarter view, plain light background.";
            case LOCATION -> "Establishing view of the location %s: %s. No people.";
            case PROP -> "A single object, %s: %s. Plain light background.";
        };
        StringBuilder prompt = new StringBuilder(subject.formatted(asset.name(), asset.promptDescription()));
        if (!card.look().isBlank()) {
            prompt.append("\nStyle: ").append(card.look());
        }
        prompt.append("\nNo text, captions or watermarks.");
        if (!card.never().isEmpty()) {
            prompt.append("\nNever: ").append(String.join(", ", card.never()));
        }
        return prompt.toString();
    }

    private Asset asset(User user, String pageId, AssetRequest request) {
        if (request.type() == null) {
            throw Inputs.invalid("type is required");
        }
        Instant now = Instant.now();
        return new Asset(UUID.randomUUID().toString(), user.id(), pageId, request.type(),
                Inputs.required(request.name(), "name", 80),
                Inputs.required(request.promptDescription(), "description", 1500), List.of(), List.of(), null, now,
                now);
    }

    private MediaItemResponse imageOutput(User user, String pageId, String generationId, String outputKey) {
        var generation = generations.get(user, pageId, Inputs.required(generationId, "generationId", 100));
        if (generation.status() != ContentGeneration.Status.COMPLETED) {
            throw Inputs.invalid("The image is not ready yet");
        }
        return generation.outputs().stream()
                .filter(output -> outputKey == null || outputKey.isBlank() || outputKey.equals(output.key()))
                .filter(output -> output.contentType() != null && output.contentType().startsWith("image/"))
                .findFirst()
                .orElseThrow(() -> Inputs.invalid("Choose an image output of this generation"));
    }

    private static Asset.Reference requireReference(Asset asset, String referenceId) {
        return asset.references().stream().filter(reference -> reference.id().equals(referenceId)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reference not found"));
    }

    private StyleBible card(User user, String pageId) {
        StyleBible card = pages.get(user, pageId).styleBible();
        return card == null ? StyleBible.EMPTY : card;
    }

    private AssetResponse save(Asset asset) {
        try {
            return response(assets.save(asset));
        } catch (OptimisticLockingFailureException exception) {
            throw Inputs.conflict("This asset changed elsewhere. Reload and try again.");
        }
    }

    private AssetResponse response(Asset asset) {
        return new AssetResponse(asset.id(), asset.type(), asset.name(), asset.promptDescription(),
                asset.references().stream()
                        .map(reference -> new ReferenceResponse(reference.id(),
                                storage.publicUrl(reference.storageKey()), reference.generationId(),
                                reference.primary()))
                        .toList(),
                asset.candidateGenerationIds(), asset.version());
    }

    private void deleteFile(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException exception) {
            LOG.warn("Unable to delete asset file {}", key, exception);
        }
    }
}
