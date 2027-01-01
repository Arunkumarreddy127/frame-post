package com.example.framepost.generation;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.unit.DataSize;
import org.springframework.web.server.ResponseStatusException;

import com.example.framepost.auth.User;
import com.example.framepost.page.PageService;
import com.example.framepost.runninghub.WorkflowDefinition.InputDefinition;
import com.example.framepost.storage.StorageKeys;
import com.example.framepost.storage.StorageService;

/** Stores media that was upscaled on the user's own GPU, so it appears in the Library. */
@Service
public class BrowserUpscaleService {

    static final String WORKFLOW_KEY = "browser-upscale";

    private static final List<String> MODELS = List.of("fast", "detailed");
    private static final List<String> SOURCE_TYPES = List.of(
            "image/png", "image/jpeg", "image/webp", "video/mp4", "video/quicktime", "video/webm");
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'};
    private static final int MAX_DIMENSION = 8192;

    /** {@code sourceKey} is set when the upscaled file was already in the Library. */
    public record Upload(
            String contentType, int scale, String model, String sourceName, int width, int height,
            Long durationSeconds, String sourceKey
    ) {
    }

    private record Source(String key, ContentGenerationStore.LibraryEntry entry, ContentOutput output) {
    }

    /** How the upscaler appears under the "upscale" type of the generation catalog. */
    public static GenerationService.GenerationProvider catalogProvider() {
        return new GenerationService.GenerationProvider(
                WORKFLOW_KEY,
                "Browser GPU Upscaler",
                "Free 2x or 4x upscaling of an image or video on your own GPU.",
                MODELS,
                List.of(
                        new InputDefinition("source", "media", "Source image or video", true, SOURCE_TYPES,
                                null, null, null, null, null, null),
                        new InputDefinition("model", "select", "Model", true, null, null, null,
                                MODELS, "fast", null, null),
                        new InputDefinition("scale", "select", "Scale", true, null, null, null,
                                List.of("2", "4"), "2", null, null)),
                true);
    }

    private final ContentGenerationStore store;
    private final PageService pageService;
    private final StorageService storage;
    private final long maxBytes;

    public BrowserUpscaleService(
            ContentGenerationStore store,
            PageService pageService,
            StorageService storage,
            @Value("${framepost.upscale.max-upload-size:500MB}") DataSize maxUploadSize
    ) {
        this.store = store;
        this.pageService = pageService;
        this.storage = storage;
        this.maxBytes = maxUploadSize.toBytes();
    }

    /** Returns the id of the completed generation. {@code pageId} is null outside a page. */
    public String save(User user, String pageId, Upload upload, InputStream body) {
        if (pageId != null) {
            pageService.get(user, pageId);
        }
        boolean video = "video/mp4".equals(upload.contentType());
        if (!video && !"image/png".equals(upload.contentType())) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Upload a PNG image or MP4 video");
        }
        validate(upload);
        Source source = findSource(user, pageId, upload.sourceKey(), video);

        Path file = null;
        try {
            file = Files.createTempFile("framepost-upscale-", ".tmp");
            long size = copy(body, file);
            requireSignature(file, video);
            return persist(user, pageId, upload, source, file, size, video);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unable to read the upload", exception);
        } finally {
            delete(file);
        }
    }

    private Source findSource(User user, String pageId, String key, boolean video) {
        if (key == null || key.isBlank()) {
            return null;
        }
        // Only metadata is needed: the browser already has the bytes, and the file is referenced, not copied.
        ContentGenerationStore.LibraryEntry entry = StorageKeys.ownedBy(user, key)
                ? store.findLibraryEntry(user.id(), pageId, false, key).orElse(null)
                : null;
        if (entry == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Library file not found");
        }
        if (entry.contentType() == null || !entry.contentType().startsWith(video ? "video/" : "image/")) {
            throw badRequest("The source and the upscaled file must both be images or both be videos");
        }
        return new Source(key, entry, store.findOutput(user.id(), pageId, key).orElse(null));
    }

    private String persist(User user, String pageId, Upload upload, Source source, Path file, long size,
            boolean video) throws IOException {
        String id = UUID.randomUUID().toString();
        // A result made outside a page stays with its source's page, so both show each other there.
        String targetPageId = pageId == null && source != null && source.output() != null
                ? source.output().pageId()
                : pageId;
        String sourceName = source != null ? source.entry().name()
                : upload.sourceName() == null ? "" : upload.sourceName();
        int dot = sourceName.lastIndexOf('.');
        String stem = StorageKeys.slug(dot > 0 ? sourceName.substring(0, dot) : sourceName);
        String name = (stem.isEmpty() ? "upscaled" : stem.substring(0, Math.min(stem.length(), 80)))
                + "-" + upload.scale() + "x." + (video ? "mp4" : "png");
        String key = StorageKeys.outputPrefix(user, id) + name;

        try (InputStream content = Files.newInputStream(file)) {
            storage.store(key, content, size, upload.contentType());
        }

        Instant now = Instant.now();
        String mediaType = video ? "video" : "image";
        List<ContentInput> sources = source == null ? List.of() : List.of(reference(user, targetPageId, id, source, now));
        ContentOutput output = new ContentOutput(
                ContentGenerationStore.outputId(id, 0), id, user.id(), targetPageId, mediaType, 0, key, null, name,
                upload.contentType(), mediaType, size, upload.width(), upload.height(),
                video ? upload.durationSeconds() : null, now);
        Map<String, String> inputs = new LinkedHashMap<>();
        inputs.put("model", upload.model());
        inputs.put("scale", String.valueOf(upload.scale()));
        inputs.put("sourceName", sourceName);
        ContentOutput parent = source == null ? null : source.output();
        ContentGeneration generation = new ContentGeneration(
                id, user.id(), targetPageId, 2, ContentGeneration.Provider.BROWSER,
                video ? ContentGeneration.MediaType.VIDEO : ContentGeneration.MediaType.IMAGE, WORKFLOW_KEY,
                inputs, sources.stream().map(ContentInput::id).toList(), List.of(output.id()), null,
                ContentGeneration.Status.COMPLETED, null, now,
                parent == null ? null : parent.generationId(), parent == null ? null : parent.key());
        try {
            store.save(generation, sources, List.of(output));
        } catch (RuntimeException exception) {
            storage.delete(key);
            throw exception;
        }
        return id;
    }

    private static ContentInput reference(User user, String pageId, String id, Source source, Instant now) {
        String contentType = source.entry().contentType();
        MediaMetadata metadata = source.entry().metadata();
        return new ContentInput(
                ContentGenerationStore.inputId(id, "source"), id, user.id(), pageId, "source", 0, source.key(),
                null, source.entry().name(), contentType, MediaMetadata.mediaTypeFor(contentType),
                metadata.sizeBytes(), metadata.width(), metadata.height(), metadata.durationSeconds(), now, true);
    }

    private static void validate(Upload upload) {
        if (upload.scale() != 2 && upload.scale() != 4) {
            throw badRequest("Scale must be 2 or 4");
        }
        if (!MODELS.contains(upload.model())) {
            throw badRequest("Unknown model");
        }
        if (upload.width() < 1 || upload.width() > MAX_DIMENSION
                || upload.height() < 1 || upload.height() > MAX_DIMENSION) {
            throw badRequest("Invalid dimensions");
        }
        if (upload.durationSeconds() != null && upload.durationSeconds() < 0) {
            throw badRequest("Invalid duration");
        }
    }

    private long copy(InputStream body, Path file) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long total = 0;
        try (OutputStream target = Files.newOutputStream(file)) {
            for (int read = body.read(buffer); read != -1; read = body.read(buffer)) {
                total += read;
                if (total > maxBytes) {
                    throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE,
                            "The upscaled file is larger than the " + maxBytes / (1024 * 1024) + " MB upload limit");
                }
                target.write(buffer, 0, read);
            }
        }
        return total;
    }

    private static void requireSignature(Path file, boolean video) throws IOException {
        byte[] header;
        try (InputStream stream = Files.newInputStream(file)) {
            header = stream.readNBytes(8);
        }
        boolean valid = header.length == 8 && (video
                ? "ftyp".equals(new String(header, 4, 4, StandardCharsets.US_ASCII))
                : Arrays.equals(header, PNG_SIGNATURE));
        if (!valid) {
            throw badRequest("The file does not match its content type");
        }
    }

    private static void delete(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // A leftover temp file is harmless.
        }
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
