import { API_BASE_URL } from "./api";
import type { MediaItem } from "./types";

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(`${API_BASE_URL}${path}`, {
    credentials: "include",
    ...init,
  });
  if (!response.ok) {
    const body = await response.json().catch(() => null);
    throw new Error(
      body?.detail ?? body?.message ?? "Unable to complete the request",
    );
  }
  return (response.status === 204 ? undefined : await response.json()) as T;
}

function send<T>(path: string, method: string, body?: unknown) {
  return request<T>(path, {
    method,
    headers: body === undefined ? undefined : { "Content-Type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
}

const page = (pageId: string) => `/api/pages/${pageId}`;

export type StyleOption = { id: string; name: string; prompt: string };
export type StyleCatalog = {
  artStyle: StyleOption[];
  movement: StyleOption[];
  mood: StyleOption[];
  frame: StyleOption[];
};

/** Each value is an option id or custom text; null means Auto. */
export type StyleChoices = {
  artStyle: string | null;
  movements: string[];
  mood: string | null;
  frame: string | null;
};

export const AUTO_CHOICES: StyleChoices = {
  artStyle: null,
  movements: [],
  mood: null,
  frame: null,
};

export type DirectionCard = {
  look: string;
  motion: string;
  tone: string;
  never: string[];
  aspectRatio: string;
  choices: StyleChoices;
  editedFields: string[];
  conflicts: string[];
  idea: string;
  version: number;
  audience: string;
  palette: string;
  always: string[];
  lockedFields: CardField[];
};

export type CardField =
  | "look"
  | "motion"
  | "tone"
  | "never"
  | "aspectRatio"
  | "audience"
  | "palette"
  | "always";

export type AssetType = "LOCATION" | "CHARACTER" | "PROP" | "STYLE";

/** The extra fields each kind of asset can have; must match AssetAttributes on the server. */
export const ASSET_ATTRIBUTES: Record<AssetType, { key: string; label: string }[]> = {
  CHARACTER: [
    { key: "role", label: "Role" },
    { key: "ageRange", label: "Age range" },
    { key: "appearance", label: "Appearance" },
    { key: "wardrobe", label: "Wardrobe" },
    { key: "personality", label: "Personality" },
  ],
  LOCATION: [
    { key: "setting", label: "Setting" },
    { key: "layout", label: "Layout" },
    { key: "lighting", label: "Lighting" },
    { key: "timeOfDay", label: "Time of day" },
  ],
  PROP: [
    { key: "material", label: "Material" },
    { key: "size", label: "Size" },
    { key: "colour", label: "Colour" },
  ],
  STYLE: [
    { key: "palette", label: "Palette" },
    { key: "medium", label: "Medium" },
    { key: "avoid", label: "Avoid" },
  ],
};

export type AssetVariant = { id: string; name: string; description: string };

export type Asset = {
  id: string;
  type: AssetType;
  name: string;
  promptDescription: string;
  references: {
    id: string;
    url: string;
    generationId: string | null;
    primary: boolean;
    variantId: string | null;
  }[];
  candidateGenerationIds: string[];
  version: number;
  scope: "PAGE" | "PRODUCTION";
  scopeId: string;
  attributes: Record<string, string>;
  variants: AssetVariant[];
};

/** Where a reference image comes from: a generated output, a Library file or a chat attachment. */
export type ReferenceSource = {
  generationId?: string;
  outputKey?: string;
  libraryKey?: string;
  conversationId?: string;
  messageId?: string;
  attachmentIndex?: number;
  variantId?: string;
};

export type ImagePlan = {
  model: string;
  prompt: string;
  credits: number | null;
  models: string[];
};

export type VideoMode = "FIRST_FRAME" | "REFERENCES";

export type Format = {
  name: string;
  status: "DRAFT" | "LOCKED";
  storyPattern: string;
  questions: { id: string; label: string; allowAuto: boolean }[];
  ideas: string[];
  videoMode: VideoMode;
  videoSettings: {
    duration: string;
    clipCount: number;
    longestSide: string;
    aspectRatio: string;
    instanceType: string;
  };
  imageModel: string;
  version: number;
  lockVersion: number | null;
};

export type Clip = {
  id: string;
  order: number;
  action: string;
  camera: string;
  assetIds: string[];
  seconds: number;
  prompt: string | null;
  generationId: string | null;
  frameGenerationId: string | null;
};

export type ShotList = {
  productionId: string;
  creative: {
    formatVersion: number;
    format: {
      videoMode: VideoMode;
      videoSettings: Format["videoSettings"];
      storyPattern: string;
    };
    clips: Clip[];
    version: number;
  } | null;
  answers: { question: string; answer: string }[];
};

export type ClipPlan = {
  order: number;
  prompt: string;
  credits: number | null;
  problems: string[];
  generationId: string | null;
  status: "PROCESSING" | "COMPLETED" | "FAILED" | "MISSING" | null;
  error: string | null;
  videoUrl: string | null;
  videoKey: string | null;
  framePrompt: string | null;
  frameCredits: number | null;
  frameGenerationId: string | null;
  frameStatus: ClipPlan["status"];
  frameUrl: string | null;
};

export type Plan = {
  version: number;
  videoMode: VideoMode;
  imageModel: string;
  clips: ClipPlan[];
};

export type Proposal = {
  target: "CARD" | "ASSET" | "PATTERN";
  assetId: string | null;
  field: "look" | "motion" | "tone" | "never" | null;
  before: string;
  after: string;
  reason: string;
  affectedClips: number[];
};

export const getStyleOptions = () => request<StyleCatalog>("/api/style-options");

export const getDirection = (pageId: string) =>
  request<DirectionCard>(`${page(pageId)}/direction`);

export const saveDirection = (
  pageId: string,
  card: Partial<DirectionCard> & { version: number },
) => send<DirectionCard>(`${page(pageId)}/direction`, "PUT", card);

export function draftDirection(
  pageId: string,
  input: { description?: string; screenshots?: File[]; field?: CardField },
) {
  const body = new FormData();
  if (input.description) body.set("description", input.description);
  if (input.field) body.set("field", input.field);
  input.screenshots?.forEach((file) => body.append("screenshots", file));
  return request<DirectionCard>(`${page(pageId)}/direction/draft`, {
    method: "POST",
    body,
  });
}

export const requestFeedback = (
  pageId: string,
  feedback: string,
  clips: Pick<Clip, "order" | "action" | "camera" | "assetIds">[],
) =>
  send<Proposal>(`${page(pageId)}/direction/feedback`, "POST", {
    feedback,
    clips,
  });

export const getFormat = (pageId: string) =>
  request<Format>(`${page(pageId)}/format`);

export const saveFormat = (pageId: string, format: Format) =>
  send<Format>(`${page(pageId)}/format`, "PUT", format);

export const lockFormat = (pageId: string, lockVersion: number | null) =>
  send<Format>(`${page(pageId)}/format/lock`, "POST", { lockVersion });

export const listAssets = (pageId: string) =>
  request<Asset[]>(`${page(pageId)}/assets`);

type AssetInput = {
  type: AssetType;
  name: string;
  promptDescription: string;
  version?: number;
  attributes?: Record<string, string>;
  /** A variant without an id is new. */
  variants?: { id?: string; name: string; description: string }[];
  /** Set to keep a new asset inside one production instead of the whole page. */
  productionId?: string;
};

export const createAsset = (pageId: string, asset: AssetInput) =>
  send<Asset>(`${page(pageId)}/assets`, "POST", asset);

export const updateAsset = (pageId: string, id: string, asset: AssetInput) =>
  send<Asset>(`${page(pageId)}/assets/${id}`, "PUT", asset);

export const deleteAsset = (pageId: string, id: string) =>
  send<void>(`${page(pageId)}/assets/${id}`, "DELETE");

/** An output keeps its generation; other Library files are referenced by key. */
export const librarySource = (item: MediaItem): ReferenceSource =>
  item.slot === null
    ? { generationId: item.generationId, outputKey: item.key }
    : { libraryKey: item.key };

export const addReference = (pageId: string, id: string, source: ReferenceSource) =>
  send<Asset>(`${page(pageId)}/assets/${id}/references`, "POST", source);

export const setPrimaryReference = (pageId: string, id: string, referenceId: string) =>
  send<Asset>(`${page(pageId)}/assets/${id}/references/${referenceId}/primary`, "PUT");

export const removeReference = (pageId: string, id: string, referenceId: string) =>
  send<Asset>(`${page(pageId)}/assets/${id}/references/${referenceId}`, "DELETE");

export const getImagePlan = (pageId: string, id: string, model?: string) =>
  request<ImagePlan>(
    `${page(pageId)}/assets/${id}/image-plan${model ? `?model=${encodeURIComponent(model)}` : ""}`,
  );

export const generateAssetImage = (
  pageId: string,
  id: string,
  model: string,
  prompt: string,
) => send<Asset>(`${page(pageId)}/assets/${id}/images`, "POST", { model, prompt });

const production = (pageId: string, id: string) => `${page(pageId)}/productions/${id}`;

export const createFromFormat = (pageId: string, answers: Record<string, string>) =>
  send<ShotList>(`${page(pageId)}/productions/from-format`, "POST", { answers });

export const getShotList = (pageId: string, id: string) =>
  request<ShotList>(`${production(pageId, id)}/shot-list`);

export const draftShotList = (pageId: string, id: string, version: number) =>
  send<ShotList>(`${production(pageId, id)}/shot-list`, "POST", { version });

export const saveShotList = (
  pageId: string,
  id: string,
  version: number,
  clips: Clip[],
) => send<ShotList>(`${production(pageId, id)}/shot-list`, "PUT", { version, clips });

export const getClipPlan = (pageId: string, id: string) =>
  request<Plan>(`${production(pageId, id)}/clip-plan`);

export const generateClip = (
  pageId: string,
  id: string,
  order: number,
  version: number,
  prompt: string,
) =>
  send<ShotList>(`${production(pageId, id)}/clips/${order}/generate`, "POST", {
    version,
    prompt,
  });

export const generateFrame = (
  pageId: string,
  id: string,
  order: number,
  version: number,
  prompt: string,
) =>
  send<ShotList>(`${production(pageId, id)}/clips/${order}/frame`, "POST", {
    version,
    prompt,
  });

export const setFrame = (
  pageId: string,
  id: string,
  order: number,
  version: number,
  generationId: string | null,
) =>
  send<ShotList>(`${production(pageId, id)}/clips/${order}/frame`, "PUT", {
    version,
    generationId,
  });

export type AssetRequirement = {
  id: string;
  assetId: string | null;
  type: AssetType;
  role: string | null;
  variantId: string | null;
  notes: string | null;
  excluded: boolean;
  status: "NEEDED" | "GENERATING" | "READY";
  /** Comes from the page while a production is open. */
  inherited: boolean;
};

export type RequirementInput = {
  requirementId?: string;
  assetId?: string | null;
  type?: AssetType;
  role?: string | null;
  variantId?: string | null;
  notes?: string | null;
  excluded?: boolean;
};

const requirements = (pageId: string, productionId?: string, id?: string) =>
  `${page(pageId)}/asset-requirements${id ? `/${id}` : ""}${
    productionId ? `?productionId=${encodeURIComponent(productionId)}` : ""
  }`;

export const listRequirements = (pageId: string, productionId?: string) =>
  request<AssetRequirement[]>(requirements(pageId, productionId));

export const linkAsset = (pageId: string, productionId: string | undefined, input: RequirementInput) =>
  send<AssetRequirement[]>(requirements(pageId, productionId), "PUT", input);

export const unlinkAsset = (pageId: string, productionId: string | undefined, id: string) =>
  send<void>(requirements(pageId, productionId, id), "DELETE");

export function errorMessage(caught: unknown) {
  return caught instanceof Error ? caught.message : "Unable to complete the request";
}
