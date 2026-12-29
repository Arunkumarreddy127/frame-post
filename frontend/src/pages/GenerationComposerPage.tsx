/**
 * GenerationComposerPage.tsx
 * 
 * Production content generation tool for multi-provider image, video, and upscaling services.
 * 
 * Page Descriptions & Features:
 * 
 * Image Generation (/create/image)
 * - Create stunning images from detailed text descriptions
 * - Powered by OpenAI GPT Image models
 * - Choose from multiple models optimized for different styles
 * - Control output size, quality, and quantity
 * - Use reference images to guide style and composition
 * - Generate up to 4 images in parallel
 * 
 * Video Generation (/create/video)
 * - Create professional videos from prompts and assets
 * - Execute complex multi-step creative workflows
 * - Upload custom video, image, or reference materials  
 * - Configure workflow parameters and advanced options
 * - Support for frame-based and sequence processing
 * - Real-time progress monitoring
 * 
 * Workflow-Specific Routes (/create/rh/:workflowKey)
 * - Execute specific workflows from Running Hub
 * - Custom configurations per workflow type
 * - Upload and process content through dedicated pipelines
 */

import {
  ArrowLeft,
  ArrowUp,
  ChevronDown,
  Sparkles,
  X,
} from "lucide-react";
import { PromptHelpers } from "../components/PromptHelpers";
import { FormEvent, useEffect, useMemo, useRef, useState } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";
import { AppShell } from "../components/AppShell";
import { BrowserUpscalerPanel } from "../components/generations/BrowserUpscalerPanel";
import { LibraryPicker } from "../components/library/LibraryPicker";
import { MediaSourcePicker } from "../components/library/MediaSourcePicker";
import {
  GenerationFeed,
  type PendingGeneration,
} from "../components/generations/GenerationFeed";
import {
  createImageGeneration,
  downloadFile,
  getCatalog,
  getCostEstimate,
  getGenerationEstimate,
  startWorkflowGeneration,
} from "../generationApi";
import { addProductionItem } from "../productionApi";
import { useGenerationPages } from "../hooks/useGenerationPages";
import type {
  CatalogGenerationProvider,
  CatalogGenerationType,
  MediaItem,
  GenerationEstimate,
  ShellRouteProps,
  Generation,
  WorkflowInput,
  InstanceType,
} from "../types";

type GenerationComposerPageProps = ShellRouteProps & {
  pageId?: string;
  typeId?: string;
  productionId?: string;
  embedded?: boolean;
  onBack?: () => void;
  onGenerationAdded?: () => void;
};

const FALLBACK_MODELS = ["gpt-image-2.5-sunburst", "gpt-image-2.5-flare"];

const INSTANCE_TYPES: { value: InstanceType; label: string; description: string }[] = [
  { value: "default", label: "Standard (24GB)", description: "Standard speed" },
  { value: "plus", label: "Plus (48GB)", description: "Faster, more memory" },
  { value: "ultra", label: "Ultra (84GB)", description: "Higher tier option" },
];

const ESTIMATE_BASIS_LABELS: Record<string, string> = {
  EXACT_HISTORICAL_AVERAGE: "exact settings",
  SAME_DURATION_RESOLUTION_HISTORICAL_MEDIAN: "same duration and resolution",
  SAME_RESOLUTION_HISTORICAL_MEDIAN: "same resolution",
  SAME_DURATION_HISTORICAL_MEDIAN: "same duration",
};

const MAX_ATTACHMENTS = 4;
const MAX_PROMPT_LENGTH = 32000;
const MINIMAX_H3_REFERENCE_INPUTS = [
  "environmentReference",
  "girlReference",
  "catReference",
  "referenceImage4",
  "referenceImage5",
  "referenceImage6",
] as const;
const MAX_MINIMAX_H3_REFERENCE_IMAGES = MINIMAX_H3_REFERENCE_INPUTS.length;

function withoutMinimaxH3ReferenceInputs<T>(values: Record<string, T>) {
  const next = { ...values };
  for (const name of MINIMAX_H3_REFERENCE_INPUTS) delete next[name];
  return next;
}

function isFileInput(input: WorkflowInput) {
  return input.type === "image" || input.type === "video";
}

type ProviderInputControlProps = {
  input: WorkflowInput;
  value: string;
  file: File | null;
  libraryFile: MediaItem | null;
  disabled: boolean;
  isVideoWorkflow: boolean;
  onValueChange: (value: string) => void;
  onFileChange: (file: File | null) => void;
  onChooseFromLibrary: () => void;
  onClearSelection: () => void;
};

function ProviderInputControl({
  input,
  value,
  file,
  libraryFile,
  disabled,
  isVideoWorkflow,
  onValueChange,
  onFileChange,
  onChooseFromLibrary,
  onClearSelection,
}: ProviderInputControlProps) {
  const label = input.required ? `${input.label} *` : input.label;
  const fileInput = useRef<HTMLInputElement>(null);
  const selectedFileName = file?.name ?? libraryFile?.name;

  if (isFileInput(input)) {
    return (
      <div className="generation-control">
        <span className="generation-control-label">{label}</span>
        <span
          className={`generation-file-control${isVideoWorkflow ? " generation-file-control-video" : ""}`}
        >
          <input
            ref={fileInput}
            className="generation-file-input"
            type="file"
            accept={input.accept?.join(",")}
            disabled={disabled}
            onChange={(event) => {
              const selected = event.currentTarget.files?.[0] ?? null;
              event.currentTarget.value = "";
              onFileChange(selected);
            }}
          />
          {selectedFileName && (
            <span className="generation-file-name">{selectedFileName}</span>
          )}
          <MediaSourcePicker
            disabled={disabled}
            onUpload={() => fileInput.current?.click()}
            onChooseFromLibrary={onChooseFromLibrary}
          />
        </span>
        {input.type === "image" && selectedFileName && (
          <ReferenceImagePreviews
            images={[
              {
                key: input.name,
                name: selectedFileName,
                file: file ?? undefined,
                url: libraryFile?.url,
              },
            ]}
            onRemove={onClearSelection}
          />
        )}
      </div>
    );
  }

  const fieldClass = `generation-control-field${input.type === "textarea" ? " generation-control-textarea" : ""}`;
  return (
    <label className={`generation-control${input.type === "textarea" ? " generation-control-wide" : ""}`}>
      <span className="generation-control-label">{label}</span>
      {input.type === "select" ? (
        <span className="generation-select-wrapper">
          <select
            className={fieldClass}
            value={value}
            disabled={disabled}
            onChange={(event) => onValueChange(event.target.value)}
          >
            {(input.default === null || input.default === undefined) && (
              <option value="">{input.label}</option>
            )}
            {(input.options ?? []).map((option) => (
              <option key={String(option)} value={String(option)}>
                {String(option)}
              </option>
            ))}
          </select>
          <ChevronDown className="image-gen-select-icon" size={14} aria-hidden="true" />
        </span>
      ) : input.type === "textarea" ? (
        <textarea
          className={fieldClass}
          value={value}
          disabled={disabled}
          maxLength={input.maxLength ?? undefined}
          onChange={(event) => onValueChange(event.target.value)}
        />
      ) : (
        <input
          className={fieldClass}
          type={input.type === "number" ? "number" : "text"}
          value={value}
          disabled={disabled}
          maxLength={input.maxLength ?? undefined}
          min={input.min ?? undefined}
          max={input.max ?? undefined}
          onChange={(event) => onValueChange(event.target.value)}
        />
      )}
    </label>
  );
}

type ReferenceImagePreviewItem = {
  key: string;
  name: string;
  file?: File;
  url?: string;
};

function ReferenceImagePreviews({
  images,
  onRemove,
}: {
  images: ReferenceImagePreviewItem[];
  onRemove: (index: number) => void;
}) {
  const [fileUrls, setFileUrls] = useState<Record<string, string>>({});

  useEffect(() => {
    const createdUrls = new Map<string, string>();
    for (const image of images) {
      if (image.file) createdUrls.set(image.key, URL.createObjectURL(image.file));
    }
    setFileUrls(Object.fromEntries(createdUrls));
    return () => {
      createdUrls.forEach((url) => URL.revokeObjectURL(url));
    };
  }, [images]);

  return (
    <ul className="image-gen-attachments reference-image-previews">
      {images.map((image, index) => {
        const src = image.url ?? fileUrls[image.key];
        return (
          <li key={image.key}>
            {src && <img src={src} alt={image.name} title={image.name} />}
            <button
              type="button"
              aria-label={`Remove ${image.name}`} title={`Remove ${image.name}`}
              onClick={() => onRemove(index)}
            >
              <X size={12} aria-hidden="true" />
            </button>
          </li>
        );
      })}
    </ul>
  );
}

export function GenerationComposerPage({
  user,
  onLogout,
  pageId,
  typeId: initialTypeId,
  productionId: initialProductionId,
  embedded = false,
  onBack,
  onGenerationAdded,
}: GenerationComposerPageProps) {
  const { pageId: routePageId, typeId: routeTypeId = "" } = useParams<{
    pageId?: string;
    typeId?: string;
  }>();
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const activePageId = pageId ?? routePageId;
  const typeId = initialTypeId ?? routeTypeId;
  const productionId = initialProductionId ?? searchParams.get("productionId");
  const createPath = activePageId ? `/pages/${activePageId}/create` : "/create";
  const backPath = productionId
    ? `${activePageId ? `/pages/${activePageId}` : ""}/productions/${encodeURIComponent(productionId)}`
    : createPath;

  // State for catalog data
  const [generationType, setGenerationType] = useState<CatalogGenerationType | null>(null);
  const [selectedProvider, setSelectedProvider] = useState<CatalogGenerationProvider | null>(null);
  const isBrowserUpscale = selectedProvider?.id === "browser-upscale";
  const [catalog, setCatalog] = useState<{ generationTypes: CatalogGenerationType[] } | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);

  // State for GPT image generation
  const [models, setModels] = useState(FALLBACK_MODELS);
  const [prompt, setPrompt] = useState(() => searchParams.get("prompt") ?? "");
  const [model, setModel] = useState(FALLBACK_MODELS[0]);
  const [size, setSize] = useState("auto");
  const [quality, setQuality] = useState("auto");
  const [count, setCount] = useState(1);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const settingsSummary =
    selectedProvider?.id === "gpt-image"
      ? [model, size, quality, `×${count}`].filter(Boolean).join(" · ")
      : "";
  const [attachments, setAttachments] = useState<File[]>([]);
  const [libraryItems, setLibraryItems] = useState<MediaItem[]>([]);
  const [pickerOpen, setPickerOpen] = useState(false);

  // State for workflow generation
  const [workflowValues, setWorkflowValues] = useState<Record<string, string>>({});
  const [workflowFiles, setWorkflowFiles] = useState<Record<string, File | null>>({});
  const [workflowLibraryFiles, setWorkflowLibraryFiles] = useState<Record<string, MediaItem | null>>({});
  const [instanceType, setInstanceType] = useState<InstanceType>("default");
  const [pickerFor, setPickerFor] = useState<WorkflowInput | null>(null);
  const [referencePickerOpen, setReferencePickerOpen] = useState(false);
  const [estimate, setEstimate] = useState<GenerationEstimate | null>(null);
  const [estimateLoading, setEstimateLoading] = useState(false);
  const [estimateError, setEstimateError] = useState("");

  // Shared state
  const [parent, setParent] = useState<{
    generationId: string;
    resultKey: string;
    url: string;
  } | null>(null);
  const [generating, setGenerating] = useState(false);
  const [pendingImages, setPendingImages] = useState<PendingGeneration[]>([]);
  const [error, setError] = useState("");
  const fileInput = useRef<HTMLInputElement>(null);
  const workflowPromptFileInput = useRef<HTMLInputElement>(null);
  const promptInput = useRef<HTMLTextAreaElement>(null);
  const restoredFrom = useRef("");
  const [fullView, setFullView] = useState<{ url: string; alt: string } | null>(null);

  const attachmentCount = attachments.length + libraryItems.length;
  const minimaxReferenceImages = useMemo(
    () => {
      const images: ReferenceImagePreviewItem[] = [];
      for (const name of MINIMAX_H3_REFERENCE_INPUTS) {
        const file = workflowFiles[name];
        if (file) {
          images.push({ key: name, name: file.name, file });
          continue;
        }
        const item = workflowLibraryFiles[name];
        if (item) images.push({ key: name, name: item.name, url: item.url });
      }
      return images;
    },
    [workflowFiles, workflowLibraryFiles],
  );
  const minimaxReferenceCount = minimaxReferenceImages.length;
  const estimateInputs = useMemo(() => {
    const comparable = { ...workflowValues };
    delete comparable.prompt;
    delete comparable.negativePrompt;
    delete comparable.seed;
    return comparable;
  }, [workflowValues]);
  const estimateInputsKey = JSON.stringify(estimateInputs);

  const {
    items: history,
    hasMore,
    loading: historyLoading,
    error: historyError,
    loadMore,
    prepend,
    update,
    removeWhere,
  } = useGenerationPages(
    {
      pageId: activePageId,
      provider: selectedProvider?.id === "gpt-image" ? "OPENAI" : isBrowserUpscale ? "BROWSER" : "RUNNINGHUB",
      workflowKey:
        selectedProvider?.id !== "gpt-image" ? selectedProvider?.id : undefined,
    },
    Boolean(activePageId && selectedProvider)
  );

  // Load catalog and find the selected type
  useEffect(() => {
    getCatalog()
      .then((c) => {
        setCatalog(c);
        const type = c.generationTypes.find((t) => t.id === typeId);
        if (!type) {
          setLoadError(`Generation type "${typeId}" not found`);
          return;
        }
        setGenerationType(type);
        if (type.providers.length > 0) {
          setSelectedProvider(type.providers[0]);
        } else {
          setLoadError("No providers available for this type");
        }
      })
      .catch((caught: Error) => setLoadError(caught.message));
  }, [typeId]);

  // Update models when provider changes
  useEffect(() => {
    if (!selectedProvider) return;
    if (selectedProvider.id === "gpt-image") {
      setModels(selectedProvider.availableModels.length > 0 ? selectedProvider.availableModels : FALLBACK_MODELS);
      setModel(selectedProvider.availableModels[0] ?? FALLBACK_MODELS[0]);
    } else {
      // Initialize workflow values with defaults
      const initialValues: Record<string, string> = {};
      for (const input of selectedProvider.inputs) {
        if (input.default !== null && input.default !== undefined) {
          initialValues[input.name] = String(input.default);
        }
      }
      setWorkflowValues(initialValues);
      setWorkflowFiles({});
      setWorkflowLibraryFiles({});
    }
    setEstimate(null);
    setEstimateError("");
  }, [selectedProvider]);

  useEffect(() => {
    if (!selectedProvider || selectedProvider.id === "browser-upscale") {
      setEstimate(null);
      setEstimateLoading(false);
      return;
    }
    const isGpt = selectedProvider.id === "gpt-image";
    if (!isGpt && !activePageId) {
      setEstimate(null);
      setEstimateLoading(false);
      return;
    }
    let cancelled = false;
    setEstimateLoading(true);
    setEstimateError("");
    const hasAttachment = attachments.length > 0 || libraryItems.length > 0;
    const pending = isGpt
      ? getCostEstimate("gpt-image", {
          model,
          size,
          quality,
          count: String(count),
          hasAttachment: String(hasAttachment),
        })
      : getGenerationEstimate(
          activePageId as string,
          selectedProvider.id,
          instanceType,
          JSON.parse(estimateInputsKey) as Record<string, string>,
        );
    pending
      .then((result) => {
        if (!cancelled) setEstimate(result);
      })
      .catch((caught: unknown) => {
        if (!cancelled) {
          setEstimate(null);
          setEstimateError(caught instanceof Error ? caught.message : "Unable to estimate cost");
        }
      })
      .finally(() => {
        if (!cancelled) setEstimateLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [
    activePageId,
    selectedProvider,
    instanceType,
    estimateInputsKey,
    model,
    size,
    quality,
    count,
    attachments.length,
    libraryItems.length,
  ]);

  useEffect(() => {
    if (!fullView) return;
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") setFullView(null);
    }
    document.addEventListener("keydown", onKeyDown);
    return () => document.removeEventListener("keydown", onKeyDown);
  }, [fullView]);

  function addFiles(files: FileList | null) {
    if (!files) return;
    const selected = Array.from(files);
    if (fileInput.current) fileInput.current.value = "";
    setAttachments((current) =>
      [...current, ...selected].slice(
        0,
        Math.max(0, MAX_ATTACHMENTS - libraryItems.length)
      )
    );
  }

  function setMinimaxH3DeviceReferences(files: File[]) {
    const selected = files.slice(0, MAX_MINIMAX_H3_REFERENCE_IMAGES);
    setWorkflowFiles((current) => {
      const next = withoutMinimaxH3ReferenceInputs(current);
      selected.forEach((file, index) => {
        next[MINIMAX_H3_REFERENCE_INPUTS[index]] = file;
      });
      return next;
    });
    setWorkflowLibraryFiles(withoutMinimaxH3ReferenceInputs);
  }

  function setMinimaxH3LibraryReferences(items: MediaItem[]) {
    const selected = items.slice(0, MAX_MINIMAX_H3_REFERENCE_IMAGES);
    setWorkflowLibraryFiles((current) => {
      const next = withoutMinimaxH3ReferenceInputs(current);
      selected.forEach((item, index) => {
        next[MINIMAX_H3_REFERENCE_INPUTS[index]] = item;
      });
      return next;
    });
    setWorkflowFiles(withoutMinimaxH3ReferenceInputs);
  }

  function removeMinimaxH3Reference(index: number) {
    const remaining = minimaxReferenceImages.filter((_, itemIndex) => itemIndex !== index);
    if (minimaxReferenceImages.some((image) => image.file)) {
      setMinimaxH3DeviceReferences(
        remaining.flatMap((image) => image.file ? [image.file] : []),
      );
    } else {
      setMinimaxH3LibraryReferences(
        remaining.flatMap((image) => {
          const item = workflowLibraryFiles[image.key];
          return item ? [item] : [];
        }),
      );
    }
  }

  function handleMinimaxH3ReferenceUpload(files: FileList | null) {
    if (!files) return;
    const selected = Array.from(files);
    if (workflowPromptFileInput.current) workflowPromptFileInput.current.value = "";
    setError(
      selected.length > MAX_MINIMAX_H3_REFERENCE_IMAGES
        ? `Only the first ${MAX_MINIMAX_H3_REFERENCE_IMAGES} reference images were selected.`
        : "",
    );
    setMinimaxH3DeviceReferences(selected);
  }

  async function startEdit(item: any, result: MediaItem) {
    setError("");
    setPrompt(item.inputs.prompt ?? "");
    if (item.inputs.model) {
      if (!models.includes(item.inputs.model)) {
        setModels((current) => [...current, item.inputs.model]);
      }
      setModel(item.inputs.model);
    }
    setSize(item.inputs.size ?? "auto");
    setQuality(item.inputs.quality ?? "auto");
    setCount(Number(item.inputs.count) || 1);
    setParent({
      generationId: item.id,
      resultKey: result.key,
      url: result.url,
    });
    setAttachments([]);
    promptInput.current?.focus();
    promptInput.current?.scrollIntoView({
      behavior: "smooth",
      block: "center",
    });
    try {
      const files = await Promise.all(
        item.inputFiles.map(async (input: any, index: number) => {
          const blob = await downloadFile(input.key);
          const extension = blob.type.split("/")[1] ?? "png";
          return new File([blob], `input-${index + 1}.${extension}`, {
            type: blob.type,
          });
        })
      );
      setLibraryItems([]);
      setAttachments(files.slice(0, MAX_ATTACHMENTS));
    } catch {
      setError(
        "Original input images could not be loaded; add them again if needed."
      );
    }
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!activePageId || !selectedProvider) return;

    if (selectedProvider.id === "gpt-image") {
      // GPT Image generation
      if (!prompt.trim()) return;
      const input = {
        prompt,
        model,
        size,
        quality,
        count,
        attachments,
        attachmentKeys: libraryItems.map((item) => item.key),
        parentGenerationId: parent?.generationId,
        parentResultKey: parent?.resultKey,
      };
      const previousLibraryItems = libraryItems;
      const previousParent = parent;
      setPrompt("");
      setModel(models[0] ?? FALLBACK_MODELS[0]);
      setSize("auto");
      setQuality("auto");
      setCount(1);
      setAttachments([]);
      setLibraryItems([]);
      setParent(null);
      if (fileInput.current) fileInput.current.value = "";
      const pendingId = `pending-${Date.now()}-${Math.random().toString(36).slice(2)}`;
      setPendingImages((current) => [
        { id: pendingId, prompt: input.prompt, count: input.count },
        ...current,
      ]);
      setError("");
      try {
        const generation = await createImageGeneration(input, activePageId);
        if (productionId) {
          try {
            await addProductionItem(activePageId, productionId, generation.id);
            if (onGenerationAdded) onGenerationAdded();
            else navigate(backPath);
          } catch (requestError) {
            prepend(generation);
            setError(
              requestError instanceof Error
                ? `Image generated, but could not add it to the Production: ${requestError.message}`
                : "Image generated, but could not add it to the Production"
            );
          }
        } else {
          prepend(generation);
        }
      } catch (requestError) {
        if (!(promptInput.current?.value ?? "").trim()) {
          setPrompt(input.prompt);
          setModel(input.model);
          setSize(input.size);
          setQuality(input.quality);
          setCount(input.count);
          setAttachments(input.attachments);
          setLibraryItems(previousLibraryItems);
          setParent(previousParent);
        }
        setError(
          requestError instanceof Error
            ? requestError.message
            : "Unable to generate images"
        );
      } finally {
        setPendingImages((current) =>
          current.filter((item) => item.id !== pendingId)
        );
      }
    } else {
      // Workflow generation
      setGenerating(true);
      setError("");
      try {
        const cleanFiles: Record<string, File> = Object.fromEntries(
          Object.entries(workflowFiles).filter(([_, v]) => v !== null).map(([k, v]) => [k, v!])
        );
        const created = await startWorkflowGeneration(activePageId, selectedProvider.id, {
          values: workflowValues,
          files: cleanFiles,
          libraryKeys: Object.fromEntries(
            Object.entries(workflowLibraryFiles).filter(([_, v]) => v !== null).map(([k, v]) => [k, v!.key])
          ),
          instanceType,
        });
        if (productionId) {
          try {
            await addProductionItem(activePageId, productionId, created.id);
            if (onGenerationAdded) onGenerationAdded();
            else navigate(backPath);
          } catch (caught) {
            prepend(created);
            setError(
              caught instanceof Error
                ? `Generation started, but could not add it to the Production: ${caught.message}`
                : "Generation started, but could not add it to the Production"
            );
          }
        } else {
          prepend(created);
        }
      } catch (caught) {
        setError(
          caught instanceof Error
            ? caught.message
            : "Unable to start the generation"
        );
      } finally {
        setGenerating(false);
      }
    }
  }

  if (!generationType) {
    const loadingContent = (
      <>
        {embedded ? (
          <button type="button" onClick={onBack} className="back-link">
            <ArrowLeft size={16} strokeWidth={1.8} aria-hidden="true" />
            Back to Create
          </button>
        ) : (
          <Link to={backPath} className="back-link">
            <ArrowLeft size={16} strokeWidth={1.8} aria-hidden="true" />
            Back
          </Link>
        )}
        {loadError && (
          <p className="error" role="alert">
            {loadError}
          </p>
        )}
      </>
    );
    return embedded ? (
      loadingContent
    ) : (
      <AppShell
        user={user}
        onLogout={onLogout}
        pageTitle="Create"
        sidebar={activePageId ? "page" : "global"}
        pageId={activePageId}
        backTo={backPath}
      >
        {loadingContent}
      </AppShell>
    );
  }

  const promptDefinition = selectedProvider?.inputs.find((input) => input.name === "prompt");
  const isVideoWorkflow = generationType.mediaType.toUpperCase() === "VIDEO";
  const promptAttachmentInput =
    selectedProvider?.inputs.find((input) => input.type === "video") ??
    selectedProvider?.inputs.find(isFileInput) ??
    null;
  const canAttachToPrompt =
    selectedProvider?.id === "gpt-image" ||
    (isVideoWorkflow && promptAttachmentInput !== null);
  const mediaLabel = generationType.mediaType.toLowerCase();
  const generationDescription =
    selectedProvider?.id === "gpt-image"
      ? "Turn a detailed prompt into polished images. Choose a model and output settings, then generate."
      : selectedProvider?.description ??
        `Configure your ${mediaLabel} inputs and options, then start generation.`;
  const isMinimaxH3ReferenceWorkflow =
    selectedProvider?.id === "minimax-h3-best-action-turbo-ref2v";
  const promptAttachmentPreviews: ReferenceImagePreviewItem[] =
    isMinimaxH3ReferenceWorkflow
      ? minimaxReferenceImages
      : promptAttachmentInput && workflowFiles[promptAttachmentInput.name]
        ? [{
            key: promptAttachmentInput.name,
            name: workflowFiles[promptAttachmentInput.name]!.name,
            file: workflowFiles[promptAttachmentInput.name]!,
          }]
        : promptAttachmentInput && workflowLibraryFiles[promptAttachmentInput.name]
          ? [{
              key: promptAttachmentInput.name,
              name: workflowLibraryFiles[promptAttachmentInput.name]!.name,
              url: workflowLibraryFiles[promptAttachmentInput.name]!.url,
            }]
          : [];
  const settingsInputs = (selectedProvider?.inputs ?? []).filter(
    (input) =>
      input.name !== "prompt" &&
      !(isVideoWorkflow && input.name === promptAttachmentInput?.name) &&
      !(isMinimaxH3ReferenceWorkflow &&
        MINIMAX_H3_REFERENCE_INPUTS.some((name) => name === input.name)),
  );

  const isGptProvider = selectedProvider?.id === "gpt-image";
  const examplePrompts = isVideoWorkflow
    ? [
        "A slow cinematic push-in on a rainy neon street at night",
        "A product spinning on a marble pedestal, soft studio light",
      ]
    : [
        "A cozy reading nook by a window, warm morning light, photorealistic",
        "Minimalist product photo of a perfume bottle on pastel background",
      ];

  function insertPromptText(text: string) {
    const append = (current: string) =>
      current.trim() ? `${current.trimEnd()}\n\n${text}` : text;
    if (isGptProvider) setPrompt(append);
    else setWorkflowValues((current) => ({ ...current, prompt: append(current.prompt ?? "") }));
  }

  async function addUpscaled(generation: Generation) {
    if (productionId && activePageId) {
      try {
        await addProductionItem(activePageId, productionId, generation.id);
        if (onGenerationAdded) onGenerationAdded();
        else navigate(backPath);
        return;
      } catch (caught) {
        setError(
          caught instanceof Error
            ? `Saved, but could not add it to the Production: ${caught.message}`
            : "Saved, but could not add it to the Production",
        );
      }
    }
    prepend(generation);
  }

  const composerHeader = (
    <header className="generation-composer-header">
      <div className="generation-composer-heading">
        <span className="generation-composer-eyebrow">
          <Sparkles size={15} aria-hidden="true" />
          {generationType.label} studio
        </span>
        <h2 className="generation-composer-title">
          {isBrowserUpscale ? "Upscale image or video" : `Create ${mediaLabel}`}
        </h2>
        <p className="generation-composer-description">
          {generationDescription}
        </p>
      </div>
      <span className="generation-composer-provider">
        {selectedProvider?.label}
      </span>
    </header>
  );

  const providerSection = generationType.providers.length > 1 && (
    <section className="image-gen-section">
      <h3>Provider <small>(optional)</small></h3>
      <label className="generation-control">
        <span className="generation-control-label">Provider</span>
        <span className="generation-select-wrapper">
          <select
            className="generation-control-field"
            value={selectedProvider?.id ?? ""}
            onChange={(event) => {
              const provider = generationType.providers.find(
                (p) => p.id === event.target.value
              );
              if (provider) {
                setError("");
                setSelectedProvider(provider);
              }
            }}
            disabled={generating}
          >
            {generationType.providers.map((provider) => (
              <option key={provider.id} value={provider.id}>
                {provider.label}{provider.id === generationType.providers[0].id ? " (Recommended)" : ""}
              </option>
            ))}
          </select>
          <ChevronDown
            className="image-gen-select-icon"
            size={14}
            aria-hidden="true"
          />
        </span>
      </label>
    </section>
  );

  const form = isBrowserUpscale ? (
    <div className="panel image-gen-form generation-composer">
      {composerHeader}
      {providerSection}
      <BrowserUpscalerPanel pageId={activePageId} onSaved={addUpscaled} />
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
    </div>
  ) : (
    <form className="panel image-gen-form generation-composer" onSubmit={submit}>
          {composerHeader}

          <section className="image-gen-section">
            <div className="generation-composer-section-heading">
              <div>
                <span className="generation-composer-step">01</span>
                <h3>{promptDefinition ? "Describe your creation" : "Workflow inputs"}</h3>
              </div>
              <p>
                {isVideoWorkflow
                  ? "Describe the scene, movement, and visual style."
                  : "Describe the subject, style, lighting, and composition."}
              </p>
            </div>
            <div className="image-gen-prompt">
              {selectedProvider?.id === "gpt-image" && parent && (
                <div className="image-gen-parent">
                  <img src={parent.url} alt="Original image" />
                  <span>Editing from this image</span>
                  <button type="button" aria-label="Cancel edit" title="Cancel edit" onClick={() => setParent(null)}>
                    <X size={12} aria-hidden="true" />
                  </button>
                </div>
              )}
              {selectedProvider?.id === "gpt-image" && attachmentCount > 0 && (
                <div className="image-gen-attachments-section">
                  <label className="image-gen-attachments-label">Reference Images</label>
                  <ul className="image-gen-attachments">
                    {libraryItems.map((item) => (
                      <li key={item.key}>
                        <img src={item.url} alt={item.name} title="From Library" />
                        <button type="button" aria-label={`Remove ${item.name}`} title={`Remove ${item.name}`} onClick={() =>
                          setLibraryItems((current) => current.filter((entry) => entry.key !== item.key))
                        }>
                          <X size={12} aria-hidden="true" />
                        </button>
                      </li>
                    ))}
                    {attachments.map((file, index) => (
                      <li key={`${file.name}-${index}`}>
                        <img src={URL.createObjectURL(file)} alt={file.name} title="Double-click to view"
                          onDoubleClick={() => setFullView({ url: URL.createObjectURL(file), alt: file.name })} />
                        <button type="button" aria-label={`Remove ${file.name}`} title={`Remove ${file.name}`} onClick={() =>
                          setAttachments((current) => current.filter((_, i) => i !== index))
                        }>
                          <X size={12} aria-hidden="true" />
                        </button>
                      </li>
                    ))}
                  </ul>
                </div>
              )}
              {isVideoWorkflow && promptAttachmentPreviews.length > 0 && (
                <div className="image-gen-attachments-section">
                  {isMinimaxH3ReferenceWorkflow && (
                    <label className="image-gen-attachments-label">
                      Reference images
                    </label>
                  )}
                  <ReferenceImagePreviews
                    images={promptAttachmentPreviews}
                    onRemove={(index) => {
                      if (isMinimaxH3ReferenceWorkflow) {
                        removeMinimaxH3Reference(index);
                      } else if (promptAttachmentInput) {
                        setWorkflowFiles((current) => ({
                          ...current,
                          [promptAttachmentInput.name]: null,
                        }));
                        setWorkflowLibraryFiles((current) => ({
                          ...current,
                          [promptAttachmentInput.name]: null,
                        }));
                      }
                    }}
                  />
                </div>
              )}
              <label className="image-gen-prompt-label">
                {promptDefinition?.label || "Description"}
              </label>
              {promptDefinition && (promptDefinition.type === "textarea" ? (
                <textarea
                  ref={promptInput}
                  value={selectedProvider?.id === "gpt-image" ? prompt : workflowValues.prompt ?? ""}
                  onChange={(event) => selectedProvider?.id === "gpt-image"
                    ? setPrompt(event.target.value)
                    : setWorkflowValues((current) => ({ ...current, prompt: event.target.value }))}
                  onKeyDown={(event) => {
                    if (event.key === "Enter" && (event.metaKey || event.ctrlKey)) {
                      event.preventDefault();
                      event.currentTarget.form?.requestSubmit();
                    }
                  }}
                  placeholder={selectedProvider?.id === "gpt-image" ? "Describe what you want to see..." : promptDefinition.label}
                  rows={6}
                  maxLength={promptDefinition.maxLength ?? MAX_PROMPT_LENGTH}
                  aria-label={promptDefinition.label}
                  disabled={generating}
                />
              ) : (
                <input
                  type="text"
                  value={selectedProvider?.id === "gpt-image" ? prompt : workflowValues.prompt ?? ""}
                  onChange={(event) => selectedProvider?.id === "gpt-image"
                    ? setPrompt(event.target.value)
                    : setWorkflowValues((current) => ({ ...current, prompt: event.target.value }))}
                  maxLength={promptDefinition.maxLength ?? undefined}
                  placeholder={promptDefinition.label}
                  aria-label={promptDefinition.label}
                  disabled={generating}
                />
              ))}
              {promptDefinition && (
                <PromptHelpers
                  examples={examplePrompts}
                  disabled={generating}
                  onInsert={insertPromptText}
                />
              )}
              {(canAttachToPrompt || promptDefinition?.maxLength) && (
                <div className="generation-composer-prompt-footer">
                  {selectedProvider?.id === "gpt-image" && (
                    <>
                      <input
                        ref={fileInput}
                        type="file"
                        accept="image/png,image/jpeg,image/webp"
                        multiple
                        hidden
                        onChange={(event) => addFiles(event.target.files)}
                      />
                      <MediaSourcePicker
                        disabled={generating || attachmentCount >= MAX_ATTACHMENTS}
                        onUpload={() => fileInput.current?.click()}
                        onChooseFromLibrary={() => setPickerOpen(true)}
                      />
                    </>
                  )}
                  {selectedProvider?.id !== "gpt-image" &&
                    isVideoWorkflow &&
                    promptAttachmentInput && (
                      <>
                        <input
                          ref={workflowPromptFileInput}
                          type="file"
                          accept={promptAttachmentInput.accept?.join(",")}
                          multiple={isMinimaxH3ReferenceWorkflow}
                          hidden
                          onChange={(event) => {
                            if (isMinimaxH3ReferenceWorkflow) {
                              handleMinimaxH3ReferenceUpload(event.currentTarget.files);
                              return;
                            }
                            const file = event.currentTarget.files?.[0] ?? null;
                            event.currentTarget.value = "";
                            setWorkflowFiles((current) => ({
                              ...current,
                              [promptAttachmentInput.name]: file,
                            }));
                            if (file) {
                              setWorkflowLibraryFiles((current) => ({
                                ...current,
                                [promptAttachmentInput.name]: null,
                              }));
                            }
                          }}
                        />
                        <MediaSourcePicker
                          disabled={
                            generating ||
                            (isMinimaxH3ReferenceWorkflow &&
                              minimaxReferenceCount >= MAX_MINIMAX_H3_REFERENCE_IMAGES)
                          }
                          onUpload={() => workflowPromptFileInput.current?.click()}
                          onChooseFromLibrary={() => {
                            if (isMinimaxH3ReferenceWorkflow) {
                              setReferencePickerOpen(true);
                            } else {
                              setPickerFor(promptAttachmentInput);
                            }
                          }}
                        />
                      </>
                    )}
                  {promptDefinition?.maxLength && (
                    <div className="char-count">
                      <span>{selectedProvider?.id === "gpt-image"
                        ? prompt.length
                        : (workflowValues.prompt ?? "").length} / {promptDefinition.maxLength}</span>
                    </div>
                  )}
                </div>
              )}
            </div>
            {settingsInputs.length > 0 && (
              <div className={`image-gen-settings-section${settingsOpen ? "" : " is-collapsed"}`}>
              <div className="generation-composer-settings-heading">
                <label className="image-gen-settings-title">Output settings</label>
                <span className="image-gen-settings-summary">
                  {settingsSummary || "Adjust the result before generating"}
                </span>
                <button
                  type="button"
                  className="image-gen-settings-toggle"
                  aria-expanded={settingsOpen}
                  onClick={() => setSettingsOpen((open) => !open)}
                >
                  {settingsOpen ? "Done" : "Edit"}
                </button>
              </div>
                <div className="generation-controls">
                  {settingsInputs.map((input) => {
                      const isImageProvider = selectedProvider?.id === "gpt-image";
                      const options = input.name === "model" && isImageProvider
                        ? models
                        : input.options;
                      const controlInput = options === input.options ? input : { ...input, options };
                      const value = isImageProvider
                        ? input.name === "model" ? model
                          : input.name === "size" ? size
                            : input.name === "quality" ? quality
                              : input.name === "count" ? String(count)
                                : workflowValues[input.name] ?? ""
                        : workflowValues[input.name] ?? "";
                      return (
                        <ProviderInputControl
                          key={input.name}
                          input={controlInput}
                          value={value}
                          file={workflowFiles[input.name] ?? null}
                          libraryFile={workflowLibraryFiles[input.name] ?? null}
                          disabled={generating}
                          isVideoWorkflow={isVideoWorkflow}
                          onValueChange={(nextValue) => {
                            if (isImageProvider) {
                              if (input.name === "model") setModel(nextValue);
                              else if (input.name === "size") setSize(nextValue);
                              else if (input.name === "quality") setQuality(nextValue);
                              else if (input.name === "count") setCount(Number(nextValue) || 1);
                              else setWorkflowValues((current) => ({ ...current, [input.name]: nextValue }));
                            } else {
                              setWorkflowValues((current) => ({ ...current, [input.name]: nextValue }));
                            }
                          }}
                          onFileChange={(file) => {
                            setWorkflowFiles((current) => ({ ...current, [input.name]: file }));
                            if (file) {
                              setWorkflowLibraryFiles((current) => ({ ...current, [input.name]: null }));
                            }
                          }}
                          onChooseFromLibrary={() => setPickerFor(input)}
                          onClearSelection={() => {
                            setWorkflowFiles((current) => ({ ...current, [input.name]: null }));
                            setWorkflowLibraryFiles((current) => ({ ...current, [input.name]: null }));
                          }}
                        />
                      );
                    })}
                  {selectedProvider?.id !== "gpt-image" && (
                    <label className="generation-control">
                      <span className="generation-control-label">GPU tier</span>
                      <span className="generation-select-wrapper">
                        <select
                          className="generation-control-field"
                          value={instanceType}
                          onChange={(event) =>
                            setInstanceType(event.target.value as InstanceType)
                          }
                          disabled={generating}
                        >
                          {INSTANCE_TYPES.map((option) => (
                            <option key={option.value} value={option.value}>
                              {option.label} - {option.description}
                            </option>
                          ))}
                        </select>
                        <ChevronDown
                          className="image-gen-select-icon"
                          size={14}
                          aria-hidden="true"
                        />
                      </span>
                    </label>
                  )}
                </div>
              </div>
            )}
            {!selectedProvider?.inputs.length && (
              <p className="status">No inputs required for this workflow</p>
            )}
            <div className="image-gen-prompt-actions">
              <div className="generation-estimate" role="status" aria-live="polite">
                {estimateLoading && <span>Calculating estimated cost…</span>}
                {!estimateLoading && estimate && estimate.estimatedCredits !== null && (
                  <>
                    <strong>Estimated cost: {estimate.estimatedCredits} credits</strong>
                    {estimate.basis === "CATALOG" ? (
                      <span>{estimate.message}</span>
                    ) : (
                      <span>
                        {estimate.sampleCount} comparable generation{estimate.sampleCount === 1 ? "" : "s"}
                        {" · "}
                        {ESTIMATE_BASIS_LABELS[estimate.basis] ?? "workflow and tier"}
                      </span>
                    )}
                  </>
                )}
                {!estimateLoading && estimate && estimate.estimatedCredits === null && !estimateError && (
                  <span>{estimate.message || "No comparable pricing is available yet."}</span>
                )}
                {!estimateLoading && estimate && (
                  <span className="generation-estimate-balance">Balance: {estimate.balanceCredits} credits</span>
                )}
                {!estimateLoading && estimate && estimate.estimatedCredits !== null &&
                  estimate.estimatedCredits > estimate.balanceCredits && (
                  <span className="error">
                    Insufficient credits for this generation. <Link to="/pricing">View pricing</Link>
                  </span>
                )}
                {estimateError && <span>{estimateError}</span>}
              </div>
              <button type="submit" className="primary-button" aria-label="Generate"
                disabled={generating || !activePageId} title="Generate (Ctrl/⌘ + Enter)">
                <ArrowUp size={16} aria-hidden="true" />
                <span>Generate</span>
              </button>
            </div>
          </section>

          {providerSection}

          {error && (
            <p className="error" role="alert">
              {error}
              {/insufficient credits/i.test(error) && (
                <>
                  {" "}
                  <Link to="/pricing">View pricing</Link>
                </>
              )}
            </p>
          )}
          {generating && (
            <p className="status" role="status">
              Generating...
            </p>
          )}
    </form>
  );
  const layout = embedded ? (
    form
  ) : (
    <div className="image-gen-layout">
      {form}
      {activePageId && (
          <GenerationFeed
            items={history}
            pending={selectedProvider?.id === "gpt-image" ? pendingImages : []}
            hasMore={hasMore}
            loading={historyLoading}
            loadError={historyError}
            emptyMessage="Your generated results will appear here."
            onLoadMore={loadMore}
            onUpdate={update}
            onDeleted={(generation) =>
              removeWhere((item) => item.id === generation.id)
            }
          />
        )}
    </div>
  );

  const content = (
    <>
      {embedded ? (
        <button type="button" onClick={onBack} className="back-link">
          <ArrowLeft size={16} strokeWidth={1.8} aria-hidden="true" />
          Back to Create
        </button>
      ) : (
        <Link to={backPath} className="back-link">
          <ArrowLeft size={16} strokeWidth={1.8} aria-hidden="true" />
          Back to Create
        </Link>
      )}
      {layout}
      {pickerOpen && (
        <LibraryPicker
          pageId={activePageId}
          accept={["image/png", "image/jpeg", "image/webp"]}
          limit={1}
          onClose={() => setPickerOpen(false)}
          onSelect={([item]) => {
            setLibraryItems((current) => [...current, item]);
            setPickerOpen(false);
          }}
        />
      )}
      {referencePickerOpen && (
        <LibraryPicker
          pageId={activePageId}
          accept={["image/png", "image/jpeg", "image/webp"]}
          limit={MAX_MINIMAX_H3_REFERENCE_IMAGES}
          onClose={() => setReferencePickerOpen(false)}
          onSelect={(items) => {
            setMinimaxH3LibraryReferences(items);
            setError("");
            setReferencePickerOpen(false);
          }}
        />
      )}
      {pickerFor && (
        <LibraryPicker
          pageId={activePageId}
          accept={pickerFor.accept ?? ["image/png", "image/jpeg", "image/webp"]}
          limit={1}
          onClose={() => setPickerFor(null)}
          onSelect={([item]) => {
            setWorkflowLibraryFiles((current) => ({
              ...current,
              [pickerFor.name]: item,
            }));
            setWorkflowFiles((current) => ({
              ...current,
              [pickerFor.name]: null,
            }));
            setPickerFor(null);
          }}
        />
      )}
    </>
  );
  return embedded ? (
    content
  ) : (
    <AppShell
      user={user}
      onLogout={onLogout}
      pageTitle={generationType.label}
      sidebar={activePageId ? "page" : "global"}
      pageId={activePageId}
      backTo={backPath}
    >
      {content}
    </AppShell>
  );
}
