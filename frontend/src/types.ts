export type User = {
  username: string;
  email?: string | null;
  authProvider?: "password" | "google";
  profileImageUrl?: string | null;
  loginName?: string | null;
};

export type Page = {
  id: string;
  name: string;
  description: string;
  bio: string;
  profileImageUrl: string | null;
  createdAt: string;
  updatedAt: string;
};

export type PageFormState = {
  name: string;
  description: string;
  bio: string;
};

export type ShellRouteProps = {
  user: User;
  onLogout: () => Promise<void>;
};

export type ChatRole = "user" | "assistant";
export type ChatMessageStatus = "completed" | "failed";

export type ChatMessageAttachment = {
  name: string;
  contentType: string;
  sizeBytes: number;
  index: number;
};

export type ChatMessage = {
  id: string;
  role: ChatRole;
  content: string;
  model: string | null;
  status: ChatMessageStatus;
  createdAt: string;
  attachments: ChatMessageAttachment[];
};

export type ChatUsage = {
  inputTokens: number;
  outputTokens: number;
  totalTokens: number;
  cachedInputTokens: number;
  creditsUsed: number;
};

export type ChatConversationSummary = {
  id: string;
  title: string;
  model: string;
  pageId: string | null;
  pageName: string | null;
  createdAt: string;
  updatedAt: string;
  instructionFileIds: string[];
  tokenUsage: ChatUsage;
  focus?: ChatFocus | null;
};

/** What the agent is working on in a conversation. NONE means the user cleared it. */
export type ChatFocus = {
  type: "PRODUCTION" | "NONE";
  id: string | null;
};

export type AgentContextSnapshot = {
  blocks: Array<{ name: string; tokens: number }>;
  dropped: string[];
};

export type ChatConversation = ChatConversationSummary & {
  messages: ChatMessage[];
};

export type AgentRunStatus =
  | "QUEUED"
  | "RUNNING"
  | "WAITING_APPROVAL"
  | "WAITING_INPUT"
  | "WAITING_GENERATION"
  | "COMPLETED"
  | "FAILED"
  | "CANCELLED";

export type AgentMode = "ASK" | "BUDGET";

export type AgentActionStatus =
  | "PENDING"
  | "EXECUTING"
  | "SUCCEEDED"
  | "FAILED"
  | "REJECTED"
  | "CANCELLED"
  | "EXPIRED";

export type AgentAction = {
  id: string;
  toolName: string;
  status: AgentActionStatus;
  approved: boolean;
  workflowKey: string | null;
  params: Record<string, unknown>;
  estimatedCredits: number | null;
  actualCredits: number | null;
  productionId: string | null;
  generationId: string;
  error: string | null;
  expiresAt: string;
  generation: {
    outputs: Array<{
      key: string;
      name: string;
      url: string;
      contentType: string;
      mediaType: string;
    }>;
  } | null;
};

export type AgentFollowUp = { id: string; content: string; createdAt: string };

export type AgentBudgetStep = {
  description: string;
  tool: string;
  workflowKey: string | null;
  estimatedCredits: number | null;
};

export type AgentRun = {
  id: string;
  conversationId: string;
  status: AgentRunStatus;
  mode: AgentMode;
  model: string;
  productionId: string | null;
  userMessageId: string | null;
  replyMessageId: string | null;
  replyText: string;
  plan: Array<{ text: string; status: string }>;
  activity: string[];
  question: { callId: string; text: string; choices: string[] | null } | null;
  budgetRequest: {
    callId: string;
    steps: AgentBudgetStep[];
    totalCredits: number | null;
  } | null;
  budget: { maxCredits: number; committed: number } | null;
  proposals: Array<Record<string, string>>;
  steering: AgentFollowUp[];
  queued: AgentFollowUp[];
  limitReached: string | null;
  error: string | null;
  lastEventSequence: number;
  createdAt: string;
  finishedAt: string | null;
  actions: AgentAction[];
  balanceCredits: number;
  context?: AgentContextSnapshot | null;
};

export type InstructionFile = {
  id: string;
  pageId: string | null;
  scope: "user" | "page";
  name: string;
  content: string;
  createdAt: string;
  updatedAt: string;
};

export type InstructionProposal = {
  fileId: string;
  fileName: string;
  currentContent: string;
  proposedContent: string;
};

export type InstructionCreationProposal = {
  name: string;
  content: string;
};

export type InstructionFileProposal =
  | InstructionProposal
  | InstructionCreationProposal;

export type GenerationProvider = "OPENAI" | "RUNNINGHUB" | "BROWSER";
export type GenerationStatus = "PROCESSING" | "COMPLETED" | "FAILED";

export type GenerationEstimate = {
  workflowKey: string;
  instanceType: string;
  estimatedCredits: number | null;
  minimumCredits: number | null;
  maximumCredits: number | null;
  sampleCount: number;
  basis: string;
  message: string;
  balanceCredits: number;
};

/** A stored input (`slot` set) or output (`type` set) file. */
export type MediaItem = {
  id: string;
  generationId: string;
  pageId: string | null;
  slot: string | null;
  type: string | null;
  position: number;
  key: string;
  url: string;
  name: string;
  contentType: string;
  mediaType: "image" | "video";
  sizeBytes: number | null;
  width: number | null;
  height: number | null;
  durationSeconds: number | null;
  createdAt: string;
  parentGenerationId: string | null;
  sourceCount: number;
};

export type Generation = {
  id: string;
  pageId: string | null;
  provider: GenerationProvider;
  mediaType: "IMAGE" | "VIDEO";
  workflowKey: string | null;
  instanceType: string | null;
  estimatedCredits: number | null;
  actualCredits: number | null;
  inputs: Record<string, string>;
  status: GenerationStatus;
  error: string | null;
  createdAt: string;
  parentGenerationId: string | null;
  parentResultKey: string | null;
  inputFiles: MediaItem[];
  outputs: MediaItem[];
};

export type Paged<T> = {
  items: T[];
  nextCursor: string | null;
};

export type WorkflowInputType =
  | "image"
  | "video"
  | "text"
  | "textarea"
  | "select"
  | "number";

export type InstanceType = "default" | "plus" | "ultra";

export type WorkflowInput = {
  name: string;
  type: WorkflowInputType;
  label: string;
  required: boolean;
  accept: string[] | null;
  maxBytes: number | null;
  maxLength: number | null;
  options: (string | number)[] | null;
  default: string | number | null;
  min: number | null;
  max: number | null;
};

export type Workflow = {
  key: string;
  label: string;
  description: string;
  group: string;
  configured: boolean;
  inputs: WorkflowInput[];
  outputType: string;
  outputContentType: string;
};

export type CatalogGenerationProvider = {
  id: string;
  label: string;
  description: string;
  availableModels: string[];
  inputs: WorkflowInput[];
  configured: boolean;
};

export type CatalogGenerationType = {
  id: string;
  label: string;
  mediaType: string;
  providers: CatalogGenerationProvider[];
};

export type Catalog = {
  generationTypes: CatalogGenerationType[];
};

export type Production = {
  id: string;
  pageId: string | null;
  name: string;
  description: string | null;
  itemCount: number;
  coverGenerationId: string | null;
  coverUrl: string | null;
  coverMediaType: string | null;
  createdAt: string;
  updatedAt: string;
  brief: string | null;
  goal: string | null;
  status: ProductionStatus;
  styleOverride: Record<string, string>;
  version: number;
};

export type ProductionStatus = "DRAFT" | "IN_PROGRESS" | "DONE";

export type ProductionItem = {
  generationId: string;
  generation: Generation;
};


export type BillingTask = {
  id: string;
  startedAt: string;
  taskName: string;
  generationType: string;
  status: GenerationStatus;
  durationMs: number | null;
  billableDurationMs: number | null;
  estimatedCredits: number | null;
  actualCredits: number | null;
  error: string | null;
};

export type BillingTasksPage = {
  items: BillingTask[];
  total: number;
  page: number;
  size: number;
  totals: {
    records: number;
    billableDurationMs: number;
    estimatedCredits: number;
    actualCredits: number;
  };
};

export type ChatBillingRow = {
  id: string;
  createdAt: string;
  conversationId: string;
  model: string;
  status: "COMPLETED" | "FAILED";
  inputTokens: number;
  outputTokens: number;
  credits: number;
  error: string | null;
};

export type ChatBillingPage = {
  items: ChatBillingRow[];
  total: number;
  page: number;
  size: number;
  totals: {
    records: number;
    inputTokens: number;
    outputTokens: number;
    credits: number;
  };
};

export type CreditBalance = {
  credits: number;
  debt: number;
  lots: { creditsRemaining: number; expiresAt: string | null }[];
};

export type CreditLedgerEntry = {
  createdAt: string;
  type: string;
  credits: number;
  balanceAfter: number;
  note: string | null;
  generationId: string | null;
  planName: string | null;
};

export type CreditLedgerPage = {
  items: CreditLedgerEntry[];
  total: number;
  page: number;
  size: number;
};

export type SubscriptionPlan = {
  id: string;
  name: string;
  description: string | null;
  credits: number;
  creditValidityDays: number | null;
  recurrence: "NONE" | "MONTHLY" | "YEARLY";
};

export type SubscriptionRequest = {
  id: string;
  planId: string;
  planName: string;
  credits: number;
  kind: "NEW" | "RENEWAL";
  status: "PENDING" | "APPROVED" | "REJECTED" | "CANCELLED";
  createdAt: string;
  decidedAt: string | null;
  adminNote: string | null;
};

export type Subscription = {
  planId: string;
  planName: string;
  status: "ACTIVE" | "PAST_DUE" | "EXPIRED" | "CANCELLED";
  currentPeriodEnd: string | null;
  cancelAtPeriodEnd: boolean;
};
