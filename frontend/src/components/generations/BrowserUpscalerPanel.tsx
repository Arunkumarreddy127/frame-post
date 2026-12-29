import { useEffect, useRef, useState } from "react";
import { Link } from "react-router-dom";
import { downloadFile, saveUpscaled } from "../../generationApi";
import type { Generation, MediaItem } from "../../types";
import type { SourceInfo, UpscaleResult } from "../../upscaler/engine";
import {
  availableScales,
  isUpscalingSupported,
  MAX_OUTPUT_SIDE,
  type UpscaleScale,
} from "../../upscaler/limits";
import { UPSCALE_MODELS, type UpscaleModel } from "../../upscaler/models";
import { LibraryPicker } from "../library/LibraryPicker";

// Loaded on demand so the video and model libraries stay out of the main bundle.
const loadEngine = () => import("../../upscaler/engine");

const ACCEPTED_TYPES = [
  "image/png",
  "image/jpeg",
  "image/webp",
  "video/mp4",
  "video/quicktime",
  "video/webm",
];

type BrowserUpscalerPanelProps = {
  pageId?: string;
  onSaved: (generation: Generation) => void | Promise<void>;
};

type Source = {
  file: File;
  url: string;
  info: SourceInfo;
  /** Set when the file came from the Library. */
  key?: string;
};
type Result = UpscaleResult & {
  url: string;
  scale: UpscaleScale;
  model: UpscaleModel;
};

function message(caught: unknown) {
  return caught instanceof Error ? caught.message : "Upscaling failed";
}

function useObjectUrlCleanup(url: string | undefined) {
  useEffect(() => {
    if (!url) return;
    return () => URL.revokeObjectURL(url);
  }, [url]);
}

function Preview({
  url,
  mediaType,
  label,
}: {
  url: string;
  mediaType: SourceInfo["mediaType"];
  label: string;
}) {
  return mediaType === "video" ? (
    <video src={url} controls aria-label={label} />
  ) : (
    <img src={url} alt={label} />
  );
}

/** Upscales a device or Library file on this browser's GPU. */
export function BrowserUpscalerPanel({
  pageId,
  onSaved,
}: BrowserUpscalerPanelProps) {
  const [source, setSource] = useState<Source | null>(null);
  const [result, setResult] = useState<Result | null>(null);
  const [model, setModel] = useState<UpscaleModel>("fast");
  const [scale, setScale] = useState<UpscaleScale>(2);
  const [progress, setProgress] = useState<number | null>(null);
  const [saveState, setSaveState] = useState<"idle" | "saving" | "saved">(
    "idle",
  );
  const [loadingSource, setLoadingSource] = useState(false);
  const [pickerOpen, setPickerOpen] = useState(false);
  const [error, setError] = useState("");
  const fileInput = useRef<HTMLInputElement>(null);
  const abortRef = useRef<AbortController | null>(null);
  const selectionRef = useRef(0);
  const supported = isUpscalingSupported();
  const running = progress !== null;
  const scales = source
    ? availableScales(
        source.info.width,
        source.info.height,
        source.info.mediaType,
      )
    : [];

  useObjectUrlCleanup(source?.url);
  useObjectUrlCleanup(result?.url);
  useEffect(() => () => abortRef.current?.abort(), []);

  async function selectSource(
    load: (() => Promise<File>) | null,
    key?: string,
  ) {
    const selection = ++selectionRef.current;
    setSource(null);
    setResult(null);
    setError("");
    setSaveState("idle");
    setLoadingSource(load !== null);
    if (!load) return;
    try {
      const file = await load();
      const { readSourceInfo } = await loadEngine();
      const info = await readSourceInfo(file);
      if (selection !== selectionRef.current) return;
      const options = availableScales(info.width, info.height, info.mediaType);
      if (options.length === 0) {
        throw new Error(
          `This ${info.mediaType} is too large to upscale. The longest side of the output is limited to ${MAX_OUTPUT_SIDE[info.mediaType]} px.`,
        );
      }
      setScale((current) =>
        options.includes(current) ? current : options[0],
      );
      setSource({ file, info, key, url: URL.createObjectURL(file) });
    } catch (caught) {
      if (selection === selectionRef.current) setError(message(caught));
    } finally {
      if (selection === selectionRef.current) setLoadingSource(false);
    }
  }

  function selectLibraryItem(item: MediaItem) {
    setPickerOpen(false);
    if (fileInput.current) fileInput.current.value = "";
    void selectSource(async () => {
      const blob = await downloadFile(item.key);
      return new File([blob], item.name, { type: item.contentType });
    }, item.key);
  }

  async function run() {
    if (!source) return;
    const controller = new AbortController();
    abortRef.current = controller;
    setResult(null);
    setError("");
    setSaveState("idle");
    setProgress(0);
    const options = {
      model,
      scale,
      signal: controller.signal,
      onProgress: setProgress,
    };
    try {
      const { upscaleImage, upscaleVideo } = await loadEngine();
      const upscaled =
        source.info.mediaType === "video"
          ? await upscaleVideo(source.file, source.info, options)
          : await upscaleImage(source.file, options);
      setResult({
        ...upscaled,
        url: URL.createObjectURL(upscaled.blob),
        scale,
        model,
      });
    } catch (caught) {
      if (!controller.signal.aborted) setError(message(caught));
    } finally {
      setProgress(null);
    }
  }

  async function save() {
    if (!source || !result) return;
    setError("");
    setSaveState("saving");
    try {
      const generation = await saveUpscaled(
        {
          blob: result.blob,
          scale: result.scale,
          model: result.model,
          sourceName: source.file.name,
          sourceKey: source.key,
          width: result.width,
          height: result.height,
          durationSeconds: source.info.durationSeconds,
        },
        pageId,
      );
      setSaveState("saved");
      await onSaved(generation);
    } catch (caught) {
      setSaveState("idle");
      // A rejected large upload can drop the connection before a response arrives.
      setError(
        caught instanceof TypeError
          ? "The upload was interrupted. The file may be too large to save; you can still download it."
          : message(caught),
      );
    }
  }

  const downloadName = source
    ? `${source.file.name.replace(/\.[^.]+$/, "")}-${result?.scale}x.${source.info.mediaType === "video" ? "mp4" : "png"}`
    : undefined;

  if (!supported) {
    return (
      <p className="error" role="alert">
        This browser does not support WebGPU. Try the latest Chrome or Edge on a
        desktop computer.
      </p>
    );
  }

  return (
    <div className="upscaler-panel">
      <p className="status">
        Free. Runs on this device's GPU, so files from your device are only
        uploaded if you save the result.
      </p>
      <div className="upscaler-controls">
        <label>
          Image or video
          <input
            ref={fileInput}
            type="file"
            accept={ACCEPTED_TYPES.join(",")}
            disabled={running}
            onChange={(event) => {
              const file = event.target.files?.[0];
              void selectSource(file ? async () => file : null);
            }}
          />
        </label>
        <button
          type="button"
          className="secondary-button"
          disabled={running}
          onClick={() => setPickerOpen(true)}
        >
          Choose from Library
        </button>
      </div>
      <div className="upscaler-controls">
        <label>
          Model
          <select
            value={model}
            disabled={running}
            onChange={(event) => setModel(event.target.value as UpscaleModel)}
          >
            {Object.entries(UPSCALE_MODELS).map(([id, item]) => (
              <option key={id} value={id}>
                {item.label}
              </option>
            ))}
          </select>
        </label>
        <label>
          Scale
          <select
            value={scale}
            disabled={running || !source}
            onChange={(event) =>
              setScale(Number(event.target.value) as UpscaleScale)
            }
          >
            {(source ? scales : [2, 4]).map((value) => (
              <option key={value} value={value}>
                {value}x
              </option>
            ))}
          </select>
        </label>
        {running ? (
          <button
            type="button"
            className="secondary-button"
            onClick={() => abortRef.current?.abort()}
          >
            Cancel
          </button>
        ) : (
          <button
            type="button"
            className="primary-button"
            disabled={!source}
            onClick={() => void run()}
          >
            Upscale
          </button>
        )}
      </div>

      {loadingSource && (
        <p className="status" role="status">
          Loading file…
        </p>
      )}
      {running && (
        <p className="status" role="status">
          <progress value={progress} max={1} /> {Math.round(progress * 100)}%.
          Keep this tab open.
        </p>
      )}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}

      {source && (
        <div className="upscaler-previews">
          <figure className="panel">
            <Preview
              url={source.url}
              mediaType={source.info.mediaType}
              label="Original"
            />
            <figcaption>
              Original · {source.info.width}×{source.info.height}
            </figcaption>
          </figure>
          {result && (
            <figure className="panel">
              <Preview
                url={result.url}
                mediaType={source.info.mediaType}
                label="Upscaled"
              />
              <figcaption>
                Upscaled · {result.width}×{result.height}
              </figcaption>
              {result.warning && <p className="status">{result.warning}</p>}
              <div className="upscaler-actions">
                <button
                  type="button"
                  className="primary-button"
                  disabled={saveState !== "idle"}
                  onClick={() => void save()}
                >
                  {saveState === "saving"
                    ? "Saving…"
                    : saveState === "saved"
                      ? "Saved"
                      : "Save to Library"}
                </button>
                <a
                  className="secondary-button"
                  href={result.url}
                  download={downloadName}
                >
                  Download
                </a>
                {saveState === "saved" && (
                  <Link to={pageId ? `/pages/${pageId}/library` : "/library"}>
                    Open Library
                  </Link>
                )}
              </div>
            </figure>
          )}
        </div>
      )}

      {pickerOpen && (
        <LibraryPicker
          pageId={pageId}
          accept={ACCEPTED_TYPES}
          limit={1}
          onClose={() => setPickerOpen(false)}
          onSelect={([item]) => selectLibraryItem(item)}
        />
      )}
    </div>
  );
}
