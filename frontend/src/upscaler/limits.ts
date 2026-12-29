export type UpscaleScale = 2 | 4;
export type UpscaleMediaType = "image" | "video";

export const MAX_OUTPUT_SIDE: Record<UpscaleMediaType, number> = {
  image: 8192,
  video: 4096,
};

export function isUpscalingSupported() {
  return "gpu" in navigator && typeof OffscreenCanvas !== "undefined";
}

export function availableScales(
  width: number,
  height: number,
  mediaType: UpscaleMediaType,
): UpscaleScale[] {
  return ([2, 4] as const).filter(
    (scale) => Math.max(width, height) * scale <= MAX_OUTPUT_SIDE[mediaType],
  );
}
