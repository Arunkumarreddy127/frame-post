package com.example.framepost.cost;

import java.util.List;
import java.util.Optional;

import com.example.framepost.cost.CostCatalogDefinition.Dimension;

/** The workflows that have a cost catalogue and the dimension values their prices are keyed by. */
public final class CostCatalogRegistry {

    private static final List<String> MINIMAX_TIERS = List.of("default", "plus", "ultra");
    private static final List<String> MINIMAX_DURATIONS = List.of("3", "4", "5", "6", "7", "8", "10", "12", "15");
    private static final List<String> MINIMAX_LONGEST_SIDES = List.of("864", "1024", "1344", "1536", "1920", "2560");
    private static final List<String> MINIMAX_ASPECT_RATIOS = List.of("keep", "1:1", "16:9", "9:16", "2:3");
    private static final List<String> REF2V_LONGEST_SIDES =
            List.of("864", "1024", "1344", "1536", "1920", "2560");
    private static final List<String> REF2V_ASPECT_RATIOS =
            List.of("keep", "1:1", "16:9", "9:16", "2:3");
    private static final List<String> SEEDVR2_RESOLUTIONS = List.of("1080", "1440", "2160");

    private static final List<CostCatalogDefinition> DEFINITIONS = List.of(
            new CostCatalogDefinition(
                    "gpt-image", "GPT Image", "OPENAI", "IMAGE",
                    List.of(
                            new Dimension("model", "Model", List.of("gpt-image-2.5-sunburst", "gpt-image-2.5-flare")),
                            new Dimension("size", "Size", List.of("auto", "1024x1024", "1024x1536", "1536x1024")),
                            new Dimension("quality", "Quality", List.of("auto", "low", "medium", "high", "max", "xhigh")),
                            new Dimension("hasAttachment", "Reference image", List.of("false", "true"))),
                    true),
            videoCatalog("minimax-h3-ff-image-to-video", "Minimax H3 - FF Image to Video"),
        //     videoCatalog("minimax-h3-single-image-reference", "Minimax H3 - Single Image Reference"),
            videoCatalog("minimax-h3-best-action-turbo-ref2v", "Minimax H3 - Multi Image Reference Image to Video",
                    REF2V_LONGEST_SIDES, REF2V_ASPECT_RATIOS),
            new CostCatalogDefinition(
                    "qwen-image-2-1", "Qwen Image 2.1", "RUNNINGHUB", "IMAGE",
                    List.of(
                            new Dimension("instanceType", "GPU tier", MINIMAX_TIERS),
                            new Dimension("longestSide", "Longest side (px)", MINIMAX_LONGEST_SIDES),
                            new Dimension("aspectRatio", "Aspect ratio", List.of("1:1", "16:9", "9:16"))),
                    false),
            new CostCatalogDefinition(
                    "seedvr2-video-upscale", "SeedVR2 - Video Upscale", "RUNNINGHUB", "VIDEO",
                    List.of(
                            new Dimension("instanceType", "GPU tier", MINIMAX_TIERS),
                            new Dimension("resolution", "Target resolution (px)", SEEDVR2_RESOLUTIONS)),
                    false));

    private CostCatalogRegistry() {
    }

    public static List<CostCatalogDefinition> all() {
        return DEFINITIONS;
    }

    public static Optional<CostCatalogDefinition> find(String key) {
        return DEFINITIONS.stream().filter(definition -> definition.key().equals(key)).findFirst();
    }

    private static CostCatalogDefinition videoCatalog(String key, String label) {
        return videoCatalog(key, label, MINIMAX_LONGEST_SIDES, MINIMAX_ASPECT_RATIOS);
    }

    private static CostCatalogDefinition videoCatalog(
            String key, String label, List<String> longestSides, List<String> aspectRatios) {
        return new CostCatalogDefinition(
                key, label, "RUNNINGHUB", "VIDEO",
                List.of(
                        new Dimension("instanceType", "GPU tier", MINIMAX_TIERS),
                        new Dimension("duration", "Duration (s)", MINIMAX_DURATIONS),
                        new Dimension("longestSide", "Longest side (px)", longestSides),
                        new Dimension("aspectRatio", "Aspect ratio", aspectRatios)),
                false);
    }
}
