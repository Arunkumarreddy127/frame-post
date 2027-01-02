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
import com.example.framepost.chat.ChatService;
import com.example.framepost.format.Inputs;
import com.example.framepost.format.StyleBible;
import com.example.framepost.generation.ContentGeneration;
import com.example.framepost.generation.GenerationService;
import com.example.framepost.generation.LibraryFileResolver;
import com.example.framepost.generation.MediaItemResponse;
import com.example.framepost.page.PageDeletedEvent;
import com.example.framepost.page.PageService;
import com.example.framepost.production.ProductionDeletedEvent;
import com.example.framepost.production.ProductionRepository;
import com.example.framepost.storage.StorageKeys;
import com.example.framepost.storage.StorageService;

@Service
public class AssetService {

    private static final Logger LOG = LoggerFactory.getLogger(AssetService.class);
    private static final int MAX_ASSETS = 30;
    private static final int MAX_REFERENCES = 6;
    private static final int MAX_CANDIDATES = 12;
    private static final int MAX_VARIANTS = 10;

    /** {@code source} says where the image comes from; see {@link ReferenceSource}. */
    public record ReferenceResponse(String id, String url, String generationId, boolean primary, String variantId) {
    }

    public record AssetResponse(String id, Asset.Type type, String name, String promptDescription,
            List<ReferenceResponse> references, List<String> candidateGenerationIds, Long version,
            Asset.Scope scope, String scopeId, java.util.Map<String, String> attributes,
            List<Asset.Variant> variants) {
    }

    /**
     * Null attributes or variants are left as they are. The production id makes a new asset belong to that
     * production only.
     */
    public record AssetRequest(Asset.Type type, String name, String promptDescription, Long version,
            java.util.Map<String, String> attributes, List<Asset.Variant> variants, String productionId) {

        public AssetRequest(Asset.Type type, String name, String promptDescription, Long version) {
            this(type, name, promptDescription, version, null, null, null);
        }
    }

    /** One of: a generation output, a Library file, or an image attached to a chat message. */
    public record ReferenceSource(String generationId, String outputKey, String libraryKey,
            String conversationId, String messageId, Integer attachmentIndex, String variantId) {
    }

    /** What will be sent and charged, shown to the user before they approve it. */
    public record ImagePlan(String model, String prompt, Long credits, List<String> models) {
    }

    private final AssetRepository assets;
    private final PageService pages;
    private final GenerationService generations;
    private final StorageService storage;
    private final StillImages images;
    private final ProductionRepository productions;
    private final LibraryFileResolver library;
    private final ChatService chat;

    public AssetService(AssetRepository assets, PageService pages, GenerationService generations,
            StorageService storage, StillImages images, ProductionRepository productions,
            LibraryFileResolver library, ChatService chat) {
        this.assets = assets;
        this.pages = pages;
        this.generations = generations;
        this.storage = storage;
        this.images = images;
        this.productions = productions;
        this.library = library;
        this.chat = chat;
    }

    /** Every asset of the page, including those made for one production. */
    public List<AssetResponse> list(User user, String pageId) {
        return all(user, pageId).stream().map(this::response).toList();
    }

    /** The assets usable anywhere on the page. */
    public List<Asset> entities(User user, String pageId) {
        return entities(user, pageId, null);
    }

    /** The page's assets, plus those of the production when one is given. */
    public List<Asset> entities(User user, String pageId, String productionId) {
        return all(user, pageId).stream().filter(asset -> asset.visibleIn(productionId)).toList();
    }

    private List<Asset> all(User user, String pageId) {
        pages.get(user, pageId);
        return assets.findByUserIdAndPageIdOrderByCreatedAtAsc(user.id(), pageId);
    }

    public Asset entity(User user, String pageId, String id) {
        pages.get(user, pageId);
        return assets.findByIdAndUserIdAndPageId(id, user.id(), pageId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Asset not found"));
    }

    public AssetResponse create(User user, String pageId, AssetRequest request) {
        String productionId = request.productionId() == null || request.productionId().isBlank()
                ? null : request.productionId();
        if (productionId != null && productions.findByIdAndUserId(productionId, user.id())
                .filter(production -> pageId.equals(production.pageId())).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Production not found");
        }
        long used = all(user, pageId).stream()
                .filter(asset -> java.util.Objects.equals(asset.scopeId(), productionId == null ? pageId : productionId))
                .count();
        if (used >= MAX_ASSETS) {
            throw Inputs.invalid("A page or production can have at most " + MAX_ASSETS + " assets");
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
        Asset renamed = existing.with(request.type(), Inputs.required(request.name(), "name", 80),
                Inputs.required(request.promptDescription(), "description", 1500), existing.references(),
                existing.candidateGenerationIds());
        // A new type drops the fields it does not have.
        java.util.Map<String, String> attributes = request.attributes() != null
                ? AssetAttributes.clean(request.type(), request.attributes())
                : existing.attributes().entrySet().stream()
                        .filter(entry -> AssetAttributes.keys(request.type()).contains(entry.getKey()))
                        .collect(java.util.stream.Collectors.toMap(java.util.Map.Entry::getKey,
                                java.util.Map.Entry::getValue));
        List<Asset.Variant> variants = request.variants() == null
                ? existing.variants() : variants(request.variants());
        List<Asset.Reference> references = existing.references().stream()
                .map(reference -> reference.variantId() == null
                        || variants.stream().anyMatch(variant -> variant.id().equals(reference.variantId()))
                        ? reference
                        : new Asset.Reference(reference.id(), reference.storageKey(), reference.generationId(),
                                reference.outputKey(), reference.primary()))
                .toList();
        return save(renamed.detailed(attributes, variants, references));
    }

    public void delete(User user, String pageId, String id) {
        remove(entity(user, pageId, id));
    }

    public AssetResponse addReference(User user, String pageId, String id, String generationId, String outputKey) {
        return addReference(user, pageId, id,
                new ReferenceSource(generationId, outputKey, null, null, null, null, null));
    }

    public AssetResponse addReference(User user, String pageId, String id, ReferenceSource source) {
        Asset existing = entity(user, pageId, id);
        if (existing.references().size() >= MAX_REFERENCES) {
            throw Inputs.invalid("An asset can have at most " + MAX_REFERENCES + " reference images");
        }
        String variantId = source.variantId() == null || source.variantId().isBlank() ? null : source.variantId();
        if (variantId != null && existing.variant(variantId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Variant not found");
        }
        SourceImage image = sourceImage(user, pageId, source);
        String referenceId = UUID.randomUUID().toString();
        String username = StorageKeys.slug(user.username());
        String target = StorageKeys.ASSETS + "/" + (username.isEmpty() ? "user" : username) + "-" + user.id() + "/"
                + pageId + "/" + id + "/" + referenceId + "." + image.extension();
        storage.copy(image.key(), target);
        List<Asset.Reference> references = new ArrayList<>(existing.references());
        references.add(new Asset.Reference(referenceId, target, source.generationId(), image.key(),
                references.isEmpty(), variantId));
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
                        reference.generationId(), reference.outputKey(), reference.id().equals(referenceId),
                        reference.variantId()))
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
                    first.outputKey(), true, first.variantId()));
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

    @EventListener
    public void onProductionDeleted(ProductionDeletedEvent event) {
        assets.findByUserIdAndPageIdOrderByCreatedAtAsc(event.userId(), event.pageId()).stream()
                .filter(asset -> asset.scope() == Asset.Scope.PRODUCTION
                        && asset.scopeId().equals(event.productionId()))
                .forEach(asset -> {
                    if (event.deleteAssets()) {
                        remove(asset);
                    } else {
                        assets.save(asset.movedToPage());
                    }
                });
    }

    private void remove(Asset asset) {
        assets.delete(asset);
        asset.references().forEach(reference -> deleteFile(reference.storageKey()));
    }

    private record SourceImage(String key, String extension) {
    }

    private SourceImage sourceImage(User user, String pageId, ReferenceSource source) {
        if (source.libraryKey() != null && !source.libraryKey().isBlank()) {
            var file = library.resolve(user, pageId, source.libraryKey());
            return image(file.key(), file.contentType());
        }
        if (source.messageId() != null && !source.messageId().isBlank()) {
            var file = chat.ownedAttachment(user, pageId, source.conversationId(), source.messageId(),
                    source.attachmentIndex() == null ? 0 : source.attachmentIndex());
            return image(file.storageKey(), file.contentType());
        }
        MediaItemResponse output = imageOutput(user, pageId, source.generationId(), source.outputKey());
        return image(output.key(), output.contentType());
    }

    private static SourceImage image(String key, String contentType) {
        if (contentType == null || !contentType.startsWith("image/")) {
            throw Inputs.invalid("A reference must be an image");
        }
        int dot = key.lastIndexOf('.');
        String extension = dot > key.lastIndexOf('/') ? key.substring(dot + 1)
                : contentType.substring("image/".length());
        return new SourceImage(key, extension);
    }

    private static List<Asset.Variant> variants(List<Asset.Variant> requested) {
        if (requested.size() > MAX_VARIANTS) {
            throw Inputs.invalid("An asset can have at most " + MAX_VARIANTS + " variants");
        }
        return requested.stream()
                .map(variant -> new Asset.Variant(
                        variant.id() == null || variant.id().isBlank() ? UUID.randomUUID().toString() : variant.id(),
                        Inputs.required(variant.name(), "variant name", 80),
                        Inputs.text(variant.description(), "variant description", 500)))
                .toList();
    }

    static String referencePrompt(StyleBible card, Asset asset) {
        String subject = switch (asset.type()) {
            case CHARACTER -> "Full-body character reference of %s: %s. One character, neutral standing pose, "
                    + "three-quarter view, plain light background.";
            case LOCATION -> "Establishing view of the location %s: %s. No people.";
            case PROP -> "A single object, %s: %s. Plain light background.";
            case STYLE -> "A sample image in the style %s: %s.";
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
        boolean production = request.productionId() != null && !request.productionId().isBlank();
        return new Asset(UUID.randomUUID().toString(), user.id(), pageId, request.type(),
                Inputs.required(request.name(), "name", 80),
                Inputs.required(request.promptDescription(), "description", 1500), List.of(), List.of(), null, now,
                now, production ? Asset.Scope.PRODUCTION : Asset.Scope.PAGE,
                production ? request.productionId() : pageId,
                AssetAttributes.clean(request.type(), request.attributes()),
                request.variants() == null ? List.of() : variants(request.variants()));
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
                                reference.primary(), reference.variantId()))
                        .toList(),
                asset.candidateGenerationIds(), asset.version(), asset.scope(), asset.scopeId(), asset.attributes(),
                asset.variants());
    }

    private void deleteFile(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException exception) {
            LOG.warn("Unable to delete asset file {}", key, exception);
        }
    }
}
