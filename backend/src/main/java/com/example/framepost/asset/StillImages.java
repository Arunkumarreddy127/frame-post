package com.example.framepost.asset;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import com.example.framepost.auth.User;
import com.example.framepost.billing.CreditEstimator;
import com.example.framepost.generation.GenerationService;
import com.example.framepost.image.ImageGenerationService;
import com.example.framepost.runninghub.RunningHubGenerationService;

/** Starts and prices the still images used for asset references and first frames. */
@Component
public class StillImages {

    public static final String QWEN = "qwen-image-2-1";

    private static final String QWEN_LONGEST_SIDE = "1344";
    private static final String GPT_QUALITY = "auto";

    private final ImageGenerationService gpt;
    private final RunningHubGenerationService workflows;
    private final GenerationService generations;
    private final CreditEstimator estimator;

    public StillImages(ImageGenerationService gpt, RunningHubGenerationService workflows,
            GenerationService generations, CreditEstimator estimator) {
        this.gpt = gpt;
        this.workflows = workflows;
        this.generations = generations;
        this.estimator = estimator;
    }

    public List<String> models() {
        List<String> models = new java.util.ArrayList<>();
        models.add(QWEN);
        models.addAll(gpt.availableModels());
        return models;
    }

    /** GPT Image has no 9:16 size here, so vertical pages use Qwen Image. */
    public String defaultModel(String aspectRatio) {
        return "9:16".equals(aspectRatio) || gpt.availableModels().isEmpty() ? QWEN : gpt.availableModels().getFirst();
    }

    /** Estimated credits, or null when no price is known. */
    public Long credits(User user, String pageId, String model, String aspectRatio, String prompt,
            boolean hasAttachment) {
        var estimate = QWEN.equals(model)
                ? generations.estimateRunningHub(user, pageId, QWEN, "default", qwenValues(prompt, aspectRatio))
                : generations.estimateCatalog("gpt-image", Map.of("model", model, "size", size(aspectRatio),
                        "quality", GPT_QUALITY, "count", "1", "hasAttachment", String.valueOf(hasAttachment)));
        return estimator.credits(estimate.workflowKey(), estimate.estimatedUsd());
    }

    /** Whether the model can be given reference images alongside the prompt. */
    public boolean acceptsReferences(String model) {
        return !QWEN.equals(model);
    }

    public void start(String generationId, User user, String pageId, String model, String aspectRatio,
            String prompt, List<MultipartFile> references) {
        if (QWEN.equals(model)) {
            workflows.start(generationId, user, pageId, QWEN, qwenValues(prompt, aspectRatio), Map.of(), Map.of(),
                    "default");
        } else {
            gpt.generate(generationId, user, pageId, prompt, model, size(aspectRatio), GPT_QUALITY, 1, references,
                    List.of(), null, null);
        }
    }

    private static Map<String, String> qwenValues(String prompt, String aspectRatio) {
        String ratio = List.of("1:1", "16:9", "9:16").contains(aspectRatio) ? aspectRatio : "9:16";
        return Map.of("prompt", prompt, "aspectRatio", ratio, "longestSide", QWEN_LONGEST_SIDE);
    }

    private static String size(String aspectRatio) {
        if ("9:16".equals(aspectRatio)) {
            return "1024x1536";
        }
        return "16:9".equals(aspectRatio) ? "1536x1024" : "1024x1024";
    }
}
