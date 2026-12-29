import WebSR from "@websr/websr";
import {
  ALL_FORMATS,
  BlobSource,
  BufferTarget,
  Conversion,
  getFirstEncodableVideoCodec,
  Input,
  Mp4OutputFormat,
  Output,
  QUALITY_HIGH,
} from "mediabunny";
import type { UpscaleMediaType, UpscaleScale } from "./limits";
import { loadWeights, UPSCALE_MODELS, type UpscaleModel } from "./models";

export type SourceInfo = {
  mediaType: UpscaleMediaType;
  width: number;
  height: number;
  durationSeconds: number | null;
};

export type UpscaleOptions = {
  model: UpscaleModel;
  scale: UpscaleScale;
  signal: AbortSignal;
  /** Fraction done, from 0 to 1. */
  onProgress: (progress: number) => void;
};

export type UpscaleResult = {
  blob: Blob;
  width: number;
  height: number;
  warning?: string;
};

function openVideo(file: File) {
  return new Input({ source: new BlobSource(file), formats: ALL_FORMATS });
}

export async function readSourceInfo(file: File): Promise<SourceInfo> {
  if (file.type.startsWith("video/")) {
    const input = openVideo(file);
    try {
      const track = await input.getPrimaryVideoTrack();
      if (!track) throw new Error("This file has no video track");
      return {
        mediaType: "video",
        width: await track.getDisplayWidth(),
        height: await track.getDisplayHeight(),
        durationSeconds: await input.computeDuration(),
      };
    } finally {
      input.dispose();
    }
  }
  const bitmap = await createImageBitmap(file).catch(() => {
    throw new Error("This image cannot be read");
  });
  const { width, height } = bitmap;
  bitmap.close();
  return { mediaType: "image", width, height, durationSeconds: null };
}

/** Each pass doubles the size, so 4x chains two passes on one GPU device. */
async function createUpscaler(model: UpscaleModel, scale: UpscaleScale) {
  const weights = await loadWeights(model);
  const gpu = await WebSR.initWebGPU();
  if (!gpu) throw new Error("WebGPU is not available in this browser");

  // GPU errors are reported out of band; without this a failed run yields blank frames.
  let failure = "";
  gpu.addEventListener("uncapturederror", (event) => {
    failure = (event as GPUUncapturedErrorEvent).error.message;
  });
  void gpu.lost.then((info) => {
    if (info.reason !== "destroyed") failure = info.message || "GPU was lost";
  });
  const assertHealthy = () => {
    if (failure) {
      throw new Error(
        `Your GPU could not finish this file. Try 2x or the Fast model. (${failure})`,
      );
    }
  };

  const stages = Array.from({ length: scale / 2 }, () => {
    const canvas = new OffscreenCanvas(1, 1);
    const websr = new WebSR({
      network_name: UPSCALE_MODELS[model].network,
      weights,
      gpu,
      canvas,
    });
    return { canvas, websr, calibrated: false };
  });

  async function upscale(
    source: ImageBitmap | VideoFrame,
    onProgress?: (progress: number) => void,
  ) {
    let current: ImageBitmap | VideoFrame = source;
    for (const [index, stage] of stages.entries()) {
      if (!stage.calibrated) {
        await stage.websr.calibrate([current]);
        stage.calibrated = true;
      }
      await stage.websr.render(current, {
        onTileProgress: (done, total) =>
          onProgress?.((index + done / total) / stages.length),
      });
      assertHealthy();
      if (current !== source) current.close();
      if (index < stages.length - 1) {
        current = await createImageBitmap(stage.canvas);
      }
    }
    return stages[stages.length - 1].canvas;
  }

  return {
    upscale,
    assertHealthy,
    destroy: () => gpu.destroy(),
  };
}

export async function upscaleImage(
  file: File,
  { model, scale, signal, onProgress }: UpscaleOptions,
): Promise<UpscaleResult> {
  const bitmap = await createImageBitmap(file);
  let upscaler: Awaited<ReturnType<typeof createUpscaler>> | undefined;
  try {
    upscaler = await createUpscaler(model, scale);
    signal.throwIfAborted();
    const canvas = await upscaler.upscale(bitmap, onProgress);
    signal.throwIfAborted();
    const blob = await canvas.convertToBlob({ type: "image/png" });
    upscaler.assertHealthy();
    return { blob, width: canvas.width, height: canvas.height };
  } finally {
    bitmap.close();
    upscaler?.destroy();
  }
}

export async function upscaleVideo(
  file: File,
  info: SourceInfo,
  { model, scale, signal, onProgress }: UpscaleOptions,
): Promise<UpscaleResult> {
  if (typeof VideoEncoder === "undefined") {
    throw new Error("This browser cannot encode video. Try Chrome or Edge.");
  }
  const width = info.width * scale;
  const height = info.height * scale;
  const codec = await getFirstEncodableVideoCodec(["avc", "vp9", "av1"], {
    width,
    height,
  });
  if (!codec) {
    throw new Error(`This browser cannot encode ${width}×${height} video`);
  }

  const input = openVideo(file);
  let upscaler: Awaited<ReturnType<typeof createUpscaler>> | undefined;
  try {
    upscaler = await createUpscaler(model, scale);
    const { upscale } = upscaler;
    const target = new BufferTarget();
    const output = new Output({
      format: new Mp4OutputFormat({ fastStart: "in-memory" }),
      target,
    });
    let frameError: unknown;
    const conversion = await Conversion.init({
      input,
      output,
      tracks: "primary",
      video: {
        codec,
        quality: QUALITY_HIGH,
        forceTranscode: true,
        allowTransformationMetadata: false,
        processedWidth: width,
        processedHeight: height,
        process: async (sample) => {
          const frame = sample.toVideoFrame();
          try {
            return await upscale(frame);
          } catch (error) {
            frameError = error;
            throw error;
          } finally {
            frame.close();
          }
        },
      },
    });
    const discarded = conversion.discardedTracks;
    if (
      !conversion.isValid ||
      discarded.some((item) => item.track.type === "video")
    ) {
      throw new Error("This video's codec is not supported by your browser");
    }

    signal.throwIfAborted();
    const cancel = () => void conversion.cancel();
    signal.addEventListener("abort", cancel);
    conversion.onProgress = onProgress;
    try {
      await conversion.execute();
    } catch (error) {
      signal.throwIfAborted();
      throw frameError ?? error;
    } finally {
      signal.removeEventListener("abort", cancel);
    }
    upscaler.assertHealthy();
    if (!target.buffer) throw new Error("Unable to create the video");

    return {
      blob: new Blob([target.buffer], { type: "video/mp4" }),
      width,
      height,
      warning: discarded.some((item) => item.track.type === "audio")
        ? "The audio track could not be kept in this browser."
        : undefined,
    };
  } finally {
    upscaler?.destroy();
    input.dispose();
  }
}
