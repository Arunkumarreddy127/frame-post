import {
  ArrowLeft,
  ArrowUp,
  ChevronDown,
  FolderOpen,
  Paperclip,
  X,
} from "lucide-react";
import { FormEvent, useEffect, useRef, useState } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";
import { AppShell } from "../components/AppShell";
import { LibraryPicker } from "../components/library/LibraryPicker";
import { GenerationFeed } from "../components/generations/GenerationFeed";
import {
  createImageGeneration,
  downloadFile,
  getCatalog,
  getGeneration,
  startWorkflowGeneration,
} from "../generationApi";
import { addProductionItem } from "../productionApi";
import { useGenerationPages } from "../hooks/useGenerationPages";
import type {
  CatalogGenerationProvider,
  CatalogGenerationType,
  MediaItem,
  ShellRouteProps,
  WorkflowInput,
  InstanceType,
} from "../types";
import { initialValueFor } from "../components/DynamicInputField";

type GenerationComposerPageProps = ShellRouteProps & {
  pageId?: string;
};

const FALLBACK_MODELS = ["gpt-image-2.5-sunburst", "gpt-image-2.5-flare"];

const SIZES = [
  { value: "auto", label: "Auto" },
  { value: "1024x1024", label: "Square 1024x1024" },
  { value: "1024x1536", label: "Portrait 1024x1536" },
  { value: "1536x1024", label: "Landscape 1536x1024" },
];

const QUALITIES = [
  { value: "auto", label: "Auto" },
  { value: "low", label: "Low" },
  { value: "medium", label: "Medium" },
  { value: "high", label: "High" },
  { value: "xhigh", label: "Extra High" },
  { value: "max", label: "Max" },
];

const INSTANCE_TYPES: { value: InstanceType; label: string }[] = [
  { value: "default", label: "Standard (24GB)" },
  { value: "plus", label: "Plus (48GB)" },
  { value: "ultra", label: "Ultra (84GB)" },
];

const MAX_IMAGES = 4;
const MAX_ATTACHMENTS = 4;
const MAX_PROMPT_LENGTH = 32000;

function isFileInput(input: WorkflowInput) {
  return input.type === "image" || input.type === "video";
}

export function GenerationComposerPage({
  user,
  onLogout,
  pageId,
}: GenerationComposerPageProps) {
  const { pageId: routePageId, typeId = "" } = useParams<{
    pageId?: string;
    typeId?: string;
  }>();
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const activePageId = pageId ?? routePageId;
  const productionId = searchParams.get("productionId");
  const createPath = activePageId ? `/pages/${activePageId}/create` : "/create";
  const backPath = productionId
    ? `${activePageId ? `/pages/${activePageId}` : ""}/productions/${encodeURIComponent(productionId)}`
    : createPath;

  // State for catalog data
  const [generationType, setGenerationType] = useState<CatalogGenerationType | null>(null);
  const [selectedProvider, setSelectedProvider] = useState<CatalogGenerationProvider | null>(null);
  const [catalog, setCatalog] = useState<{ generationTypes: CatalogGenerationType[] } | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);

  // State for GPT image generation
  const [models, setModels] = useState(FALLBACK_MODELS);
  const [prompt, setPrompt] = useState("");
  const [model, setModel] = useState(FALLBACK_MODELS[0]);
  const [size, setSize] = useState("auto");
  const [quality, setQuality] = useState("auto");
  const [count, setCount] = useState(1);
  const [attachments, setAttachments] = useState<File[]>([]);
  const [libraryItems, setLibraryItems] = useState<MediaItem[]>([]);
  const [pickerOpen, setPickerOpen] = useState(false);

  // State for workflow generation
  const [workflowInputs, setWorkflowInputs] = useState<WorkflowInput[]>([]);
  const [workflowValues, setWorkflowValues] = useState<Record<string, string>>({});
  const [workflowFiles, setWorkflowFiles] = useState<Record<string, File | null>>({});
  const [workflowLibraryFiles, setWorkflowLibraryFiles] = useState<Record<string, MediaItem | null>>({});
  const [instanceType, setInstanceType] = useState<InstanceType>("default");
  const [pickerFor, setPickerFor] = useState<WorkflowInput | null>(null);
  const fileRefs = useRef<Record<string, HTMLInputElement | null>>({});

  // Shared state
  const [parent, setParent] = useState<{
    generationId: string;
    resultKey: string;
    url: string;
  } | null>(null);
  const [generating, setGenerating] = useState(false);
  const [error, setError] = useState("");
  const fileInput = useRef<HTMLInputElement>(null);
  const promptInput = useRef<HTMLTextAreaElement>(null);
  const restoredFrom = useRef("");
  const [fullView, setFullView] = useState<{ url: string; alt: string } | null>(null);

  const attachmentCount = attachments.length + libraryItems.length;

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
      provider: selectedProvider?.id === "gpt-image" ? "OPENAI" : "RUNNINGHUB",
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
      // Workflow-based provider, load workflow inputs
      setWorkflowInputs(selectedProvider.inputs);
      
      // Initialize workflow values with defaults
      const initialValues: Record<string, string> = {};
      for (const input of selectedProvider.inputs) {
        if (input.default) {
          initialValues[input.name] = String(input.default);
        }
      }
      setWorkflowValues(initialValues);
      setWorkflowFiles({});
      setWorkflowLibraryFiles({});
      fileRefs.current = {};
    }
  }, [selectedProvider]);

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
      if (!prompt.trim() || generating) return;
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
      setGenerating(true);
      setError("");
      try {
        const generation = await createImageGeneration(input, activePageId);
        if (productionId) {
          try {
            await addProductionItem(activePageId, productionId, generation.id);
            navigate(backPath);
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
        setGenerating(false);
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
            navigate(backPath);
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
    return (
      <AppShell
        user={user}
        onLogout={onLogout}
        pageTitle="Create"
        sidebar={activePageId ? "page" : "global"}
        pageId={activePageId}
        backTo={backPath}
      >
        <Link to={backPath} className="secondary-button">
          <ArrowLeft size={16} strokeWidth={1.8} aria-hidden="true" />
          Back
        </Link>
        {loadError && (
          <p className="error" role="alert">
            {loadError}
          </p>
        )}
      </AppShell>
    );
  }

  return (
    <AppShell
      user={user}
      onLogout={onLogout}
      pageTitle={generationType.label}
      sidebar={activePageId ? "page" : "global"}
      pageId={activePageId}
      backTo={backPath}
    >
      <Link to={backPath} className="secondary-button">
        <ArrowLeft size={16} strokeWidth={1.8} aria-hidden="true" />
        Back to Create
      </Link>
      <div className="image-gen-layout">
        <form className="panel image-gen-form" onSubmit={submit}>
          <h2 className="app-page-title">{generationType.label}</h2>
          <p className="app-page-description">
            Generate {generationType.label.toLowerCase()} using the selected provider.
          </p>

          {generationType.providers.length > 1 && (
            <section className="image-gen-section">
              <h3>Provider</h3>
              <label className="image-gen-control">
                <span className="image-gen-control-label">Provider</span>
                <div className="image-gen-select-wrapper">
                  <select
                    value={selectedProvider?.id ?? ""}
                    onChange={(event) => {
                      const provider = generationType.providers.find(
                        (p) => p.id === event.target.value
                      );
                      if (provider) setSelectedProvider(provider);
                    }}
                    disabled={generating}
                  >
                    {generationType.providers.map((provider) => (
                      <option key={provider.id} value={provider.id}>
                        {provider.label}
                      </option>
                    ))}
                  </select>
                  <ChevronDown
                    className="image-gen-select-icon"
                    size={14}
                    aria-hidden="true"
                  />
                </div>
              </label>
            </section>
          )}

          <section className="image-gen-section">
            <h3>Prompt</h3>
            <div className="image-gen-prompt">
              {selectedProvider?.id === "gpt-image" && (
                <>
                  {parent && (
                    <div className="image-gen-parent">
                      <img src={parent.url} alt="Original image" />
                      <span>Editing from this image</span>
                      <button
                        type="button"
                        aria-label="Cancel edit"
                        onClick={() => setParent(null)}
                      >
                        <X size={12} aria-hidden="true" />
                      </button>
                    </div>
                  )}
                  {attachmentCount > 0 && (
                    <ul className="image-gen-attachments">
                      {libraryItems.map((item) => (
                        <li key={item.key}>
                          <img
                            src={item.url}
                            alt={item.name}
                            title="From Library"
                          />
                          <button
                            type="button"
                            aria-label={`Remove ${item.name}`}
                            onClick={() =>
                              setLibraryItems((current) =>
                                current.filter((entry) => entry.key !== item.key)
                              )
                            }
                          >
                            <X size={12} aria-hidden="true" />
                          </button>
                        </li>
                      ))}
                      {attachments.map((file, index) => (
                        <li key={`${file.name}-${index}`}>
                          <img
                            src={URL.createObjectURL(file)}
                            alt={file.name}
                            title="Double-click to view"
                            onDoubleClick={() =>
                              setFullView({
                                url: URL.createObjectURL(file),
                                alt: file.name,
                              })
                            }
                          />
                          <button
                            type="button"
                            aria-label={`Remove ${file.name}`}
                            onClick={() =>
                              setAttachments((current) =>
                                current.filter((_, i) => i !== index)
                              )
                            }
                          >
                            <X size={12} aria-hidden="true" />
                          </button>
                        </li>
                      ))}
                    </ul>
                  )}
                  <textarea
                    ref={promptInput}
                    value={prompt}
                    onChange={(event) => setPrompt(event.target.value)}
                    onKeyDown={(event) => {
                      if (event.key === "Enter" && (event.metaKey || event.ctrlKey)) {
                        event.preventDefault();
                        event.currentTarget.form?.requestSubmit();
                      }
                    }}
                    placeholder="Describe what you want to see..."
                    rows={6}
                    maxLength={MAX_PROMPT_LENGTH}
                    aria-label="Prompt"
                  />
                  <div className="image-gen-prompt-actions">
                    <input
                      ref={fileInput}
                      type="file"
                      accept="image/png,image/jpeg,image/webp"
                      multiple
                      hidden
                      onChange={(event) => addFiles(event.target.files)}
                    />
                    <button
                      type="button"
                      className="secondary-button"
                      aria-label="Attach images"
                      disabled={attachmentCount >= MAX_ATTACHMENTS}
                      onClick={() => fileInput.current?.click()}
                    >
                      <Paperclip size={16} aria-hidden="true" />
                    </button>
                    <button
                      type="button"
                      className="secondary-button"
                      aria-label="Choose images from Library"
                      title="Choose from Library"
                      disabled={attachmentCount >= MAX_ATTACHMENTS}
                      onClick={() => setPickerOpen(true)}
                    >
                      <FolderOpen size={16} aria-hidden="true" />
                    </button>
                    <div style={{ flex: 1 }} />
                    <label className="image-gen-control">
                      <span className="image-gen-control-label">Model</span>
                      <div className="image-gen-select-wrapper">
                        <select
                          value={model}
                          onChange={(event) => setModel(event.target.value)}
                          disabled={generating}
                        >
                          {models.map((item) => (
                            <option key={item} value={item}>
                              {item}
                            </option>
                          ))}
                        </select>
                        <ChevronDown
                          className="image-gen-select-icon"
                          size={14}
                          aria-hidden="true"
                        />
                      </div>
                    </label>
                    <label className="image-gen-control">
                      <span className="image-gen-control-label">Size</span>
                      <div className="image-gen-select-wrapper">
                        <select
                          value={size}
                          onChange={(event) => setSize(event.target.value)}
                          disabled={generating}
                        >
                          {SIZES.map((item) => (
                            <option key={item.value} value={item.value}>
                              {item.label}
                            </option>
                          ))}
                        </select>
                        <ChevronDown
                          className="image-gen-select-icon"
                          size={14}
                          aria-hidden="true"
                        />
                      </div>
                    </label>
                    <label className="image-gen-control">
                      <span className="image-gen-control-label">Quality</span>
                      <div className="image-gen-select-wrapper">
                        <select
                          value={quality}
                          onChange={(event) => setQuality(event.target.value)}
                          disabled={generating}
                        >
                          {QUALITIES.map((item) => (
                            <option key={item.value} value={item.value}>
                              {item.label}
                            </option>
                          ))}
                        </select>
                        <ChevronDown
                          className="image-gen-select-icon"
                          size={14}
                          aria-hidden="true"
                        />
                      </div>
                    </label>
                    <label className="image-gen-control">
                      <span className="image-gen-control-label">Count</span>
                      <div className="image-gen-select-wrapper">
                        <select
                          value={count}
                          onChange={(event) =>
                            setCount(Number(event.target.value))
                          }
                          disabled={generating}
                        >
                          {Array.from({ length: MAX_IMAGES }, (_, index) => index + 1).map(
                            (item) => (
                              <option key={item} value={item}>
                                {item}
                              </option>
                            )
                          )}
                        </select>
                        <ChevronDown
                          className="image-gen-select-icon"
                          size={14}
                          aria-hidden="true"
                        />
                      </div>
                    </label>
                    <button
                      type="submit"
                      className="primary-button"
                      aria-label="Generate"
                      disabled={generating || !activePageId}
                      title="Generate (Ctrl/⌘ + Enter)"
                    >
                      <ArrowUp size={16} aria-hidden="true" />
                    </button>
                  </div>
                </>
              )}
              {selectedProvider && selectedProvider.id !== "gpt-image" && (
                <>
                  {workflowInputs.length === 0 ? (
                    <p className="status">No inputs required for this workflow</p>
                  ) : (
                    <div className="workflow-inputs">
                      {workflowInputs.map((input) => (
                        <div key={input.name} className="workflow-input">
                          <label>
                            <span className="label-text">
                              {input.label}{" "}
                              {input.required && (
                                <span className="required">*</span>
                              )}
                            </span>
                            {input.type === "textarea" && (
                              <textarea
                                name={input.name}
                                placeholder={input.label}
                                value={workflowValues[input.name] ?? ""}
                                onChange={(e) =>
                                  setWorkflowValues((current) => ({
                                    ...current,
                                    [input.name]: e.target.value,
                                  }))
                                }
                                {...(input.maxLength !== null &&
                                  input.maxLength !== undefined && {
                                    maxLength: input.maxLength,
                                  })}
                              />
                            )}
                            {input.type === "text" && (
                              <input
                                type="text"
                                name={input.name}
                                placeholder={input.label}
                                value={workflowValues[input.name] ?? ""}
                                onChange={(e) =>
                                  setWorkflowValues((current) => ({
                                    ...current,
                                    [input.name]: e.target.value,
                                  }))
                                }
                                {...(input.maxLength !== null &&
                                  input.maxLength !== undefined && {
                                    maxLength: input.maxLength,
                                  })}
                              />
                            )}
                            {input.type === "number" && (
                              <input
                                type="number"
                                name={input.name}
                                placeholder={input.label}
                                value={workflowValues[input.name] ?? ""}
                                onChange={(e) =>
                                  setWorkflowValues((current) => ({
                                    ...current,
                                    [input.name]: e.target.value,
                                  }))
                                }
                                {...(input.min !== null &&
                                  input.min !== undefined && {
                                    min: input.min,
                                  })}
                                {...(input.max !== null &&
                                  input.max !== undefined && {
                                    max: input.max,
                                  })}
                              />
                            )}
                            {input.type === "select" && (
                              <select
                                name={input.name}
                                value={workflowValues[input.name] ?? ""}
                                onChange={(e) =>
                                  setWorkflowValues((current) => ({
                                    ...current,
                                    [input.name]: e.target.value,
                                  }))
                                }
                              >
                                <option value="">
                                  {input.label}
                                </option>
                                {input.options?.map((opt) => (
                                  <option key={opt} value={opt}>
                                    {opt}
                                  </option>
                                ))}
                              </select>
                            )}
                            {input.type === "image" && (
                              <>
                                <div className="file-input-row">
                                  <input
                                    ref={(el) => {
                                      if (el)
                                        fileRefs.current[input.name] = el;
                                    }}
                                    type="file"
                                    accept={input.accept?.join(",")}
                                    onChange={(e) => {
                                      const file = e.target.files?.[0];
                                      if (file) {
                                        setWorkflowFiles((current) => ({
                                          ...current,
                                          [input.name]: file,
                                        }));
                                      }
                                    }}
                                    style={{ display: "none" }}
                                  />
                                  <button
                                    type="button"
                                    className="file-button"
                                    onClick={() =>
                                      fileRefs.current[input.name]?.click()
                                    }
                                  >
                                    <Paperclip
                                      size={16}
                                      aria-hidden="true"
                                    />
                                    Upload {input.label}
                                  </button>
                                  {workflowFiles[input.name] && (
                                    <span className="file-name">
                                      {workflowFiles[input.name]?.name}
                                    </span>
                                  )}
                                </div>
                              </>
                            )}
                            {input.type === "video" && (
                              <>
                                <div className="file-input-row">
                                  <input
                                    ref={(el) => {
                                      if (el)
                                        fileRefs.current[input.name] = el;
                                    }}
                                    type="file"
                                    accept={input.accept?.join(",")}
                                    onChange={(e) => {
                                      const file = e.target.files?.[0];
                                      if (file) {
                                        setWorkflowFiles((current) => ({
                                          ...current,
                                          [input.name]: file,
                                        }));
                                      }
                                    }}
                                    style={{ display: "none" }}
                                  />
                                  <button
                                    type="button"
                                    className="file-button"
                                    onClick={() =>
                                      fileRefs.current[input.name]?.click()
                                    }
                                  >
                                    <Paperclip
                                      size={16}
                                      aria-hidden="true"
                                    />
                                    Upload {input.label}
                                  </button>
                                  {workflowFiles[input.name] && (
                                    <span className="file-name">
                                      {workflowFiles[input.name]?.name}
                                    </span>
                                  )}
                                </div>
                              </>
                            )}
                          </label>
                        </div>
                      ))}
                    </div>
                  )}
                </>
              )}
            </div>
          </section>

          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}
          {generating && (
            <p className="status" role="status">
              Generating...
            </p>
          )}
        </form>

        {activePageId && (
          <GenerationFeed
            items={history}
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
    </AppShell>
  );
}
