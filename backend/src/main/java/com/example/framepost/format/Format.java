package com.example.framepost.format;

import java.time.Instant;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * The repeatable shape of a page's posts. There is one per page, so its id is the page id.
 * {@code version} counts locks; {@code lockVersion} guards concurrent edits.
 */
@Document("formats")
public record Format(
        @Id String id,
        String userId,
        String pageId,
        String name,
        Status status,
        String storyPattern,
        List<Question> questions,
        List<String> ideas,
        VideoMode videoMode,
        VideoSettings videoSettings,
        String imageModel,
        List<String> assetIds,
        int version,
        @Version Long lockVersion,
        Instant createdAt,
        Instant updatedAt
) {
    public enum Status { DRAFT, LOCKED }

    public enum VideoMode {
        /** One generated still starts each clip. */
        FIRST_FRAME("minimax-h3-ff-image-to-video"),
        /** Asset reference images keep cast and location consistent. */
        REFERENCES("minimax-h3-best-action-turbo-ref2v");

        private final String workflowKey;

        VideoMode(String workflowKey) {
            this.workflowKey = workflowKey;
        }

        public String workflowKey() {
            return workflowKey;
        }
    }

    public record Question(String id, String label, boolean allowAuto) {
    }

    public record VideoSettings(String duration, int clipCount, String longestSide, String aspectRatio,
            String instanceType) {
    }

    public Format {
        questions = questions == null ? List.of() : List.copyOf(questions);
        ideas = ideas == null ? List.of() : List.copyOf(ideas);
        assetIds = assetIds == null ? List.of() : List.copyOf(assetIds);
    }
}
