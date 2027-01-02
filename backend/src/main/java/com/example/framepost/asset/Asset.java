package com.example.framepost.asset;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.PersistenceCreator;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/** A recurring character, location, prop or style of one page, drawn the same way in every post. */
@Document("assets")
public record Asset(
        @Id String id,
        String userId,
        @Indexed String pageId,
        Type type,
        String name,
        String promptDescription,
        List<Reference> references,
        List<String> candidateGenerationIds,
        @Version Long version,
        Instant createdAt,
        Instant updatedAt,
        Scope scope,
        String scopeId,
        Map<String, String> attributes,
        List<Variant> variants
) {
    public enum Type { LOCATION, CHARACTER, PROP, STYLE }

    /** Where the asset can be used: anywhere on the page, or in one production. */
    public enum Scope { PAGE, PRODUCTION }

    /** A reference image copied into the asset's own storage. The generation fields name its source. */
    public record Reference(String id, String storageKey, String generationId, String outputKey, boolean primary,
            String variantId) {

        @PersistenceCreator
        public Reference {
        }

        public Reference(String id, String storageKey, String generationId, String outputKey, boolean primary) {
            this(id, storageKey, generationId, outputKey, primary, null);
        }
    }

    /** Another look of the same asset, such as a second outfit. */
    public record Variant(String id, String name, String description) {
    }

    @PersistenceCreator
    public Asset {
        references = references == null ? List.of() : List.copyOf(references);
        candidateGenerationIds = candidateGenerationIds == null ? List.of() : List.copyOf(candidateGenerationIds);
        scope = scope == null ? Scope.PAGE : scope;
        scopeId = scope == Scope.PAGE ? pageId : scopeId;
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
        variants = variants == null ? List.of() : List.copyOf(variants);
    }

    public Asset(String id, String userId, String pageId, Type type, String name, String promptDescription,
            List<Reference> references, List<String> candidateGenerationIds, Long version, Instant createdAt,
            Instant updatedAt) {
        this(id, userId, pageId, type, name, promptDescription, references, candidateGenerationIds, version,
                createdAt, updatedAt, Scope.PAGE, pageId, Map.of(), List.of());
    }

    public Optional<Reference> primaryReference() {
        return references.stream().filter(Reference::primary).findFirst()
                .or(() -> references.stream().filter(reference -> reference.variantId() == null).findFirst())
                .or(() -> references.stream().findFirst());
    }

    /** The image that shows the variant, or the asset's usual one when the variant has none. */
    public Optional<Reference> referenceFor(String variantId) {
        if (variantId == null) {
            return primaryReference();
        }
        return references.stream().filter(reference -> variantId.equals(reference.variantId())).findFirst()
                .or(this::primaryReference);
    }

    public Optional<Variant> variant(String variantId) {
        return variants.stream().filter(variant -> variant.id().equals(variantId)).findFirst();
    }

    /** True when the asset may be used in the production, or anywhere on the page when there is none. */
    public boolean visibleIn(String productionId) {
        return scope == Scope.PAGE || scopeId.equals(productionId);
    }

    Asset with(Type type, String name, String promptDescription, List<Reference> references,
            List<String> candidateGenerationIds) {
        return new Asset(id, userId, pageId, type, name, promptDescription, references, candidateGenerationIds,
                version, createdAt, Instant.now(), scope, scopeId, attributes, variants);
    }

    Asset detailed(Map<String, String> attributes, List<Variant> variants, List<Reference> references) {
        return new Asset(id, userId, pageId, type, name, promptDescription, references, candidateGenerationIds,
                version, createdAt, Instant.now(), scope, scopeId, attributes, variants);
    }

    Asset movedToPage() {
        return new Asset(id, userId, pageId, type, name, promptDescription, references, candidateGenerationIds,
                version, createdAt, Instant.now(), Scope.PAGE, pageId, attributes, variants);
    }
}
