import {
  Fragment,
  FormEvent,
  useEffect,
  useLayoutEffect,
  useRef,
  useState,
  type KeyboardEvent,
} from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import {
  ArrowLeft,
  ArrowUp,
  ChevronDown,
  FileText,
  FolderOpen,
  Paperclip,
  Pencil,
  RotateCcw,
  Square,
  X,
} from "lucide-react";
import {
  type ChatStreamEvent,
  type ChatModel,
  createConversation,
  deleteConversation,
  editMessageAndStream,
  getConversation,
  listChatModels,
  listAllConversations,
  listConversations,
  retryAssistantResponse,
  streamMessage,
  updateConversationInstructions,
  updateConversationTitle,
} from "../chatApi";
import {
  cancelRun,
  isActiveRun,
  needsAttention,
  sendRunMessage,
  startRun,
  type AgentSendMode,
  type StartRunRequest,
} from "../agentApi";
import { API_BASE_URL } from "../api";
import { AgentRunCard } from "./agent/AgentRunCard";
import { InstructionProposalCard } from "./agent/InstructionProposalCard";
import { useAgentAvailability, useAgentRuns } from "./agent/useAgentRuns";
import { useProductionFocus } from "./agent/useProductionFocus";
import { ChatInstructionPicker } from "./ChatInstructionPicker";
import { ChatMarkdown, ChatMessageCopyButton } from "./ChatMarkdown";
import { useConfirm } from "./ConfirmDialog";
import { LibraryPicker } from "./library/LibraryPicker";
import { SaveAsAssetDialog } from "./creative/SaveAsAssetDialog";
import type { ReferenceSource } from "../creativeApi";
import {
  notifyInstructionFilesChanged,
  updateInstructionFile,
} from "../instructionApi";
import type {
  AgentRun,
  ChatConversation,
  ChatConversationSummary,
  ChatMessage,
  ChatUsage,
  InstructionFile,
  InstructionFileProposal,
  InstructionProposal,
  InstructionCreationProposal,
  MediaItem,
} from "../types";

type ChatPanelProps = {
  pageId?: string;
  onNoHistory?: () => void;
  /** Reports whether an agent task is waiting for the user. */
  onAttentionChange?: (waiting: boolean) => void;
};

const AGENT_MODE_KEY = "framepost.chat.agentMode";

type ChatMode = "chat" | "ASK" | "BUDGET";

const SUGGESTED_PROMPTS = [
  "Help me write a detailed prompt for a product photo",
  "Suggest five visual styles for a fashion campaign",
  "Turn this idea into a short video script",
];

function modelHint(model: string) {
  const name = model.toLowerCase();
  if (/(mini|nano|flash|haiku)/.test(name)) return "Fast";
  if (/(pro|opus|o1|o3|max)/.test(name)) return "Most capable";
  return "Balanced";
}

function historyGroup(updatedAt: string) {
  const day = new Date(updatedAt);
  const start = new Date();
  start.setHours(0, 0, 0, 0);
  const days = Math.floor((start.getTime() - day.getTime()) / 86_400_000) + 1;
  if (days <= 1) return "Today";
  if (days <= 2) return "Yesterday";
  if (days <= 7) return "Previous 7 days";
  return "Older";
}

type ChatView = "list" | "conversation";

const CHAT_ATTACHMENT_TYPES = [
  "image/png",
  "image/jpeg",
  "image/webp",
  "application/pdf",
];
const MAX_CHAT_ATTACHMENTS = 4;
const MAX_CHAT_ATTACHMENT_BYTES = 20 * 1024 * 1024;

export function ChatPanel({
  pageId,
  onNoHistory,
  onAttentionChange,
}: ChatPanelProps) {
  const activePageId = pageId;
  const [view, setView] = useState<ChatView>("list");
  const [showAllOlder, setShowAllOlder] = useState(false);
  const [chatModels, setChatModels] = useState<ChatModel[]>([]);
  const [conversations, setConversations] = useState<ChatConversationSummary[]>(
    [],
  );
  const [conversation, setConversation] = useState<ChatConversation | null>(
    null,
  );
  const [model, setModel] = useState<ChatModel>("");
  const [editingTitle, setEditingTitle] = useState(false);
  const [titleDraft, setTitleDraft] = useState("");
  const [savingTitle, setSavingTitle] = useState(false);
  const [draft, setDraft] = useState("");
  const [attachmentFiles, setAttachmentFiles] = useState<File[]>([]);
  const [libraryImages, setLibraryImages] = useState<MediaItem[]>([]);
  const [libraryPickerOpen, setLibraryPickerOpen] = useState(false);
  const [assetSource, setAssetSource] = useState<ReferenceSource | null>(null);
  const [streamingText, setStreamingText] = useState("");
  const [tokenUsage, setTokenUsage] = useState<ChatUsage | null>(null);
  const [thinkingText, setThinkingText] = useState("");
  const [showThinking, setShowThinking] = useState(false);
  const [toolCalls, setToolCalls] = useState<Map<string, { tool: string; args: string; result?: string }>>(new Map());
  const [loading, setLoading] = useState(true);
  const [sending, setSending] = useState(false);
  const [editingMessageId, setEditingMessageId] = useState<string | null>(null);
  const [error, setError] = useState("");
  const [showAllChats, setShowAllChats] = useState(false);
  const [selectedFileIds, setSelectedFileIds] = useState<string[]>([]);
  const [instructionFiles, setInstructionFiles] = useState<InstructionFile[]>([]);
  const [proposals, setProposals] = useState<InstructionFileProposal[]>([]);
  const { confirm, dialog: confirmDialog } = useConfirm();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const fileInput = useRef<HTMLInputElement>(null);
  const messageInput = useRef<HTMLTextAreaElement>(null);
  const transcript = useRef<HTMLDivElement>(null);
  const streamController = useRef<AbortController | null>(null);
  const requestedConversationId = searchParams.get("conversation");
  const openConversationId = useRef<string | undefined>(undefined);
  openConversationId.current = conversation?.id;

  const [chatMode, setChatMode] = useState<ChatMode>(() => {
    const stored = window.localStorage.getItem(AGENT_MODE_KEY);
    return stored === "ASK" || stored === "BUDGET" ? stored : "chat";
  });
  const agent = useAgentAvailability();
  const {
    runs,
    activeRun,
    currentStep,
    loadError: runsError,
    upsert: upsertRun,
    reload: reloadRuns,
  } = useAgentRuns(conversation?.id, activePageId, (conversationId) => {
    void refreshOpenConversation(conversationId);
  });
  const useAgent = agent.enabled && chatMode !== "chat";
  // While a task runs, the composer stays open so the user can steer it.
  const steering = Boolean(activeRun);
  const focus = useProductionFocus(
    conversation,
    activePageId,
    activeRun?.productionId,
  );
  const waitingConversationIds = new Set(
    agent.activeRuns
      .filter(needsAttention)
      .map((run) => run.conversationId)
      .filter((id) => id !== conversation?.id),
  );
  if (activeRun && needsAttention(activeRun)) {
    waitingConversationIds.add(activeRun.conversationId);
  }
  const attention = waitingConversationIds.size > 0;

  useEffect(() => {
    onAttentionChange?.(attention);
  }, [attention]);

  const isPageChat = Boolean(activePageId);
  const attachmentCount = attachmentFiles.length + libraryImages.length;
  const selectedInstructionFiles = instructionFiles.filter((file) =>
    selectedFileIds.includes(file.id),
  );
  const messageBeingEdited = conversation?.messages.find(
    (message) => message.id === editingMessageId,
  );

  useEffect(
    () => () => streamController.current?.abort(),
    [],
  );

  useLayoutEffect(() => {
    const textarea = messageInput.current;
    if (!textarea) return;

    const styles = window.getComputedStyle(textarea);
    const lineHeight = Number.parseFloat(styles.lineHeight);
    const verticalPadding =
      Number.parseFloat(styles.paddingTop) +
      Number.parseFloat(styles.paddingBottom);
    const minHeight = lineHeight * 2 + verticalPadding;
    const maxHeight = lineHeight * 10 + verticalPadding;

    textarea.style.height = "auto";
    textarea.style.height = `${Math.max(
      minHeight,
      Math.min(textarea.scrollHeight, maxHeight),
    )}px`;
    textarea.style.overflowY =
      textarea.scrollHeight > textarea.clientHeight ? "auto" : "hidden";
  }, [draft]);

  useLayoutEffect(() => {
    if (view !== "conversation" || !conversation) return;
    const element = transcript.current;
    if (element) element.scrollTop = element.scrollHeight;
  }, [view, conversation?.id]);

  useEffect(() => {
    let active = true;

    async function loadInitialConversations() {
      setLoading(true);
      setConversation(null);
      setTokenUsage(null);
      setEditingTitle(false);
      setTitleDraft("");
      setConversations([]);
      setView("list");
      setError("");
      setShowAllChats(false);
      try {
        const [availableModels, loaded] = await Promise.all([
          listChatModels(),
          listConversations(activePageId),
        ]);
        if (!active) return;
        setChatModels(availableModels);
        setModel(availableModels[0] ?? "");
        setConversations(loaded);
        if (loaded.length === 0) onNoHistory?.();
        const requestedConversation = loaded.find(
          (item) => item.id === requestedConversationId,
        );
        if (requestedConversation) {
          await loadConversation(
            requestedConversation.id,
            active,
            availableModels,
          );
          if (active) setView("conversation");
        }
      } catch (requestError) {
        if (active)
          setError(messageFrom(requestError, "Unable to load conversations"));
      } finally {
        if (active) setLoading(false);
      }
    }

    void loadInitialConversations();
    return () => {
      active = false;
    };
  }, [activePageId, requestedConversationId]);

  useEffect(() => {
    setSelectedFileIds(conversation?.instructionFileIds ?? []);
    setProposals([]);
  }, [conversation?.id]);

  async function changeSelection(ids: string[]) {
    setSelectedFileIds(ids);
    if (!conversation) return;
    try {
      const updated = await updateConversationInstructions(
        conversation.id,
        ids,
        activePageId,
      );
      setConversation((current) =>
        current && current.id === updated.id
          ? { ...current, instructionFileIds: updated.instructionFileIds }
          : current,
      );
    } catch (requestError) {
      setError(messageFrom(requestError, "Unable to update instruction files"));
    }
  }

  async function withSelection(created: ChatConversation) {
    if (selectedFileIds.length === 0) return created;
    try {
      return await updateConversationInstructions(
        created.id,
        selectedFileIds,
        activePageId,
      );
    } catch (requestError) {
      setError(messageFrom(requestError, "Unable to update instruction files"));
      return created;
    }
  }

  async function applyProposal(proposal: InstructionFileProposal) {
    try {
      if ("fileId" in proposal) {
        // Update existing file
        await updateInstructionFile(proposal.fileId, {
          name: proposal.fileName,
          content: proposal.proposedContent,
        });
      } else {
        // Create new file
        const path = activePageId
          ? `/api/pages/${activePageId}/chats/instruction-proposals`
          : `/api/chats/instruction-proposals`;
        const response = await fetch(`${API_BASE_URL}${path}`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          credentials: "include",
          body: JSON.stringify({
            name: proposal.name,
            content: proposal.content,
          }),
        });
        if (!response.ok) {
          const body = await response.json().catch(() => null);
          throw new Error(
            body?.detail ??
              body?.message ??
              "Unable to create instruction file",
          );
        }
      }
      setProposals((current) => current.filter((item) => item !== proposal));
      notifyInstructionFilesChanged();
      return true;
    } catch (requestError) {
      setError(
        messageFrom(requestError, "Unable to apply the instruction proposal"),
      );
      return false;
    }
  }

  /** Picks up messages saved by a background task without disturbing the composer. */
  async function refreshOpenConversation(conversationId: string) {
    try {
      const [loaded] = await Promise.all([
        getConversation(conversationId, activePageId),
        refreshConversations(),
      ]);
      if (openConversationId.current !== conversationId) return;
      setConversation(loaded);
      setTokenUsage(loaded.tokenUsage);
    } catch (requestError) {
      setError(messageFrom(requestError, "Unable to refresh conversation"));
    }
  }

  function changeChatMode(mode: ChatMode) {
    setChatMode(mode);
    window.localStorage.setItem(AGENT_MODE_KEY, mode);
  }

  async function clearFocus() {
    try {
      await focus.clear();
    } catch (requestError) {
      setError(messageFrom(requestError, "Unable to clear the production"));
    }
  }

  /** Starts a background task and reports whether the server accepted it. */
  async function startAgentTask(
    target: ChatConversation,
    request: Omit<StartRunRequest, "model" | "focus" | "mode"> & {
      mode?: StartRunRequest["mode"];
    },
  ) {
    try {
      const run = await startRun(
        target.id,
        {
          ...request,
          model,
          mode: request.mode ?? (chatMode === "BUDGET" ? "BUDGET" : "ASK"),
          focus: focus.requestFocus,
        },
        activePageId,
      );
      openConversationId.current = target.id;
      upsertRun(run);
      await Promise.all([
        refreshOpenConversation(target.id),
        reloadRuns(target.id),
      ]);
      return true;
    } catch (requestError) {
      setError(messageFrom(requestError, "Unable to start the agent task"));
      return false;
    }
  }

  async function sendFollowUp(mode: AgentSendMode) {
    const content = draft.trim();
    if (!activeRun || !content || sending) return;
    setSending(true);
    setError("");
    try {
      upsertRun(await sendRunMessage(activeRun.id, content, mode));
      setDraft("");
      if (mode === "STOP_AND_SEND") {
        await refreshOpenConversation(activeRun.conversationId);
        await reloadRuns(activeRun.conversationId);
      }
    } catch (requestError) {
      setError(messageFrom(requestError, "Unable to send message"));
    } finally {
      setSending(false);
    }
  }

  async function stopTask() {
    if (!activeRun) return;
    try {
      upsertRun(await cancelRun(activeRun.id));
    } catch (requestError) {
      setError(messageFrom(requestError, "Unable to stop the agent task"));
    }
  }

  async function continueTask(mode: StartRunRequest["mode"]) {
    if (!conversation || sending) return;
    setSending(true);
    setError("");
    await startAgentTask(conversation, { content: "Continue", mode });
    setSending(false);
  }

  async function loadConversation(
    conversationId: string,
    active = true,
    availableModels = chatModels,
  ) {
    setError("");
    try {
      const loaded = await getConversation(conversationId, activePageId);
      if (!active) return false;
      setConversation(loaded);
      setTokenUsage(loaded.tokenUsage);
      setEditingMessageId(null);
      focus.reset();
      setEditingTitle(false);
      setModel(
        availableModels.includes(loaded.model)
          ? loaded.model
          : (availableModels[0] ?? ""),
      );
      return true;
    } catch (requestError) {
      if (active)
        setError(messageFrom(requestError, "Unable to load conversation"));
      return false;
    }
  }

  async function refreshConversations() {
    const loaded = showAllChats
      ? await listAllConversations()
      : await listConversations(activePageId);
    setConversations(loaded);
  }

  async function toggleAllChats() {
    const nextShowAllChats = !showAllChats;
    setShowAllChats(nextShowAllChats);
    setError("");
    try {
      const loaded = nextShowAllChats
        ? await listAllConversations()
        : await listConversations();
      setConversations(loaded);
    } catch (requestError) {
      setError(messageFrom(requestError, "Unable to load conversations"));
    }
  }

  async function selectConversation(item: ChatConversationSummary) {
    if (showAllChats && item.pageId) {
      navigate(`/pages/${item.pageId}?conversation=${item.id}`);
      return;
    }
    if (await loadConversation(item.id)) setView("conversation");
  }

  function backToList() {
    if (sending) return;
    setError("");
    setEditingMessageId(null);
    setConversation(null);
    focus.reset();
    setTokenUsage(null);
    setEditingTitle(false);
    setTitleDraft("");
    setStreamingText("");
    setView("list");
  }

  async function removeConversation() {
    if (!conversation || sending) return;
    const accepted = await confirm({
      title: `Delete “${conversation.title}”?`,
      message: "This conversation will be permanently deleted. This cannot be undone.",
      confirmLabel: "Delete conversation",
      danger: true,
    });
    if (!accepted) return;
    try {
      await deleteConversation(conversation.id, activePageId);
      const remaining = conversations.filter(
        (item) => item.id !== conversation.id,
      );
      setConversations(remaining);
      setConversation(null);
      setTokenUsage(null);
      setEditingMessageId(null);
      setEditingTitle(false);
      setTitleDraft("");
      setStreamingText("");
      setView("list");
    } catch (requestError) {
      setError(messageFrom(requestError, "Unable to delete conversation"));
    }
  }

  function beginTitleEdit() {
    if (!conversation || sending || savingTitle) return;
    setTitleDraft(conversation.title);
    setEditingTitle(true);
  }

  function cancelTitleEdit() {
    if (savingTitle) return;
    setEditingTitle(false);
    setTitleDraft("");
  }

  async function saveTitle() {
    if (!conversation || savingTitle) return;
    const title = titleDraft.trim();
    if (!title) {
      setError("Conversation title is required");
      return;
    }
    if (title === conversation.title) {
      cancelTitleEdit();
      return;
    }

    setSavingTitle(true);
    setError("");
    try {
      const updated = await updateConversationTitle(
        conversation.id,
        title,
        activePageId,
      );
      setConversation(updated);
      setConversations((current) =>
        current.map((item) =>
          item.id === updated.id
            ? { ...item, title: updated.title, updatedAt: updated.updatedAt }
            : item,
        ),
      );
      setEditingTitle(false);
      setTitleDraft("");
    } catch (requestError) {
      setError(
        messageFrom(requestError, "Unable to update conversation title"),
      );
    } finally {
      setSavingTitle(false);
    }
  }

  function handleTitleKeyDown(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key === "Enter") {
      event.preventDefault();
      void saveTitle();
    } else if (event.key === "Escape") {
      event.preventDefault();
      cancelTitleEdit();
    }
  }

  function handleComposerKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (
      event.key === "Enter" &&
      !event.shiftKey &&
      !event.nativeEvent.isComposing
    ) {
      event.preventDefault();
      event.currentTarget.form?.requestSubmit();
    }
  }

  function addAttachments(files: FileList | null) {
    if (!files) return;
    const selected = Array.from(files);
    if (fileInput.current) fileInput.current.value = "";
    const valid = selected.filter(
      (file) => {
        const type = file.type.toLowerCase();
        const isPdf =
          type === "application/pdf" ||
          ((type === "" || type === "application/octet-stream") &&
            file.name.toLowerCase().endsWith(".pdf"));
        return (
          (CHAT_ATTACHMENT_TYPES.includes(type) || isPdf) &&
          file.size <= MAX_CHAT_ATTACHMENT_BYTES
        );
      },
    );
    setAttachmentFiles((current) =>
      [...current, ...valid].slice(
        0,
        Math.max(0, MAX_CHAT_ATTACHMENTS - libraryImages.length),
      ),
    );
    if (valid.length !== selected.length) {
      setError(
        "Choose PNG, JPEG, or WebP images, or PDF files up to 20 MB each.",
      );
    }
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (steering) {
      await sendFollowUp("STEER");
      return;
    }
    const content = draft.trim();
    const messageToEdit = editingMessageId
      ? conversation?.messages.find((message) => message.id === editingMessageId)
      : undefined;
    if (
      (!content &&
        attachmentCount === 0 &&
        !messageToEdit?.attachments.length) ||
      sending ||
      !model
    ) {
      return;
    }
    if (editingMessageId && !messageToEdit) {
      setError("The message being edited is no longer available");
      return;
    }

    setSending(true);
    setError("");
    setDraft("");
    setEditingMessageId(null);
    setStreamingText("");
    setThinkingText("");
    setShowThinking(false);
    setToolCalls(new Map());
    const controller = new AbortController();
    streamController.current = controller;
    let selectedConversation = conversation;

    try {
      if (!selectedConversation) {
        const createdConversation = await withSelection(
          await createConversation(model, activePageId),
        );
        selectedConversation = createdConversation;
        setConversations((current) => [createdConversation, ...current]);
        setConversation(createdConversation);
        setTokenUsage(createdConversation.tokenUsage);
        setView("conversation");
      }

      if (controller.signal.aborted) return;

      if (useAgent) {
        const started = await startAgentTask(selectedConversation, {
          content,
          editMessageId: messageToEdit?.id,
          attachments: messageToEdit ? [] : attachmentFiles,
          attachmentKeys: messageToEdit
            ? []
            : libraryImages.map((item) => item.key),
        });
        if (!started) {
          setDraft(content);
          setEditingMessageId(messageToEdit?.id ?? null);
        } else if (!messageToEdit) {
          setAttachmentFiles([]);
          setLibraryImages([]);
        }
        return;
      }

      if (messageToEdit) {
        const messageIndex =
          selectedConversation.messages.findIndex(
            (message) => message.id === messageToEdit.id,
          );
        setConversation((current) =>
          current
            ? {
                ...current,
                messages: [
                  ...current.messages.slice(0, messageIndex),
                  { ...messageToEdit, content },
                ],
              }
            : current,
        );
        await editMessageAndStream(
          selectedConversation.id,
          messageToEdit.id,
          content,
          model,
          handleStreamEvent,
          activePageId,
          controller.signal,
        );
      } else {
        const temporaryMessage: ChatMessage = {
          id: `pending-${Date.now()}`,
          role: "user",
          content,
          model: null,
          status: "completed",
          createdAt: new Date().toISOString(),
          attachments: [],
        };
        setConversation((current) =>
          current
            ? { ...current, messages: [...current.messages, temporaryMessage] }
            : current,
        );
        await streamMessage(
          selectedConversation.id,
          content,
          model,
          handleStreamEvent,
          activePageId,
          attachmentFiles,
          libraryImages.map((item) => item.key),
          controller.signal,
        );
        setAttachmentFiles([]);
        setLibraryImages([]);
      }

      if (!controller.signal.aborted) {
        await Promise.all([
          loadConversation(selectedConversation.id),
          refreshConversations(),
        ]);
      }
    } catch (requestError) {
      const requestErrorMessage = controller.signal.aborted
        ? ""
        : messageFrom(requestError, "Unable to send message");
      if (selectedConversation) {
        await Promise.all([
          loadConversation(selectedConversation.id),
          refreshConversations(),
        ]).catch((refreshError) => {
          if (!requestErrorMessage) {
            setError(messageFrom(refreshError, "Unable to refresh conversation"));
          }
        });
      }
      if (requestErrorMessage) {
        setError(requestErrorMessage);
      }
    } finally {
      if (streamController.current === controller) {
        streamController.current = null;
      }
      setStreamingText("");
      setSending(false);
    }
  }

  function handleStreamEvent(streamEvent: ChatStreamEvent) {
    if (streamEvent.type === "delta") {
      setStreamingText((current) => current + streamEvent.text);
    } else if (streamEvent.type === "thinking") {
      setThinkingText((current) => current + streamEvent.text);
      setShowThinking(true);
    } else if (streamEvent.type === "tool_call") {
      setToolCalls((current) => {
        const updated = new Map(current);
        updated.set(streamEvent.call_id, {
          tool: streamEvent.tool_name,
          args: streamEvent.arguments,
        });
        return updated;
      });
    } else if (streamEvent.type === "tool_result") {
      setToolCalls((current) => {
        const updated = new Map(current);
        const existing = updated.get(streamEvent.call_id);
        if (existing) {
          updated.set(streamEvent.call_id, {
            ...existing,
            result: streamEvent.result,
          });
        }
        return updated;
      });
    } else if (streamEvent.type === "instruction_proposal") {
      setProposals((current) => [...current, streamEvent.proposal]);
    } else if (streamEvent.type === "usage") {
      setTokenUsage({
        inputTokens: streamEvent.input_tokens,
        outputTokens: streamEvent.output_tokens,
        totalTokens: streamEvent.total_tokens,
        cachedInputTokens: streamEvent.cached_input_tokens,
        creditsUsed: streamEvent.credits_used,
      });
    } else if (streamEvent.type === "error") {
      setError(streamEvent.message);
    }
  }

  function beginMessageEdit(message: ChatMessage) {
    if (sending || attachmentCount > 0) return;
    setEditingMessageId(message.id);
    setDraft(message.content);
    setError("");
    messageInput.current?.focus();
  }

  function cancelMessageEdit() {
    setEditingMessageId(null);
    setDraft("");
  }

  function stopGeneration() {
    streamController.current?.abort();
  }

  async function retryFailedReply(message: ChatMessage) {
    if (!conversation || sending || activeRun) return;
    const failedIndex = conversation.messages.findIndex(
      (entry) => entry.id === message.id,
    );
    if (failedIndex < 0) return;

    if (useAgent) {
      setSending(true);
      setError("");
      await startAgentTask(conversation, {
        content: "",
        retryMessageId: message.id,
      });
      setSending(false);
      return;
    }

    setSending(true);
    setError("");
    setStreamingText("");
    setThinkingText("");
    setShowThinking(false);
    setToolCalls(new Map());
    setConversation((current) =>
      current
        ? { ...current, messages: current.messages.slice(0, failedIndex) }
        : current,
    );
    const controller = new AbortController();
    streamController.current = controller;

    try {
      await retryAssistantResponse(
        conversation.id,
        message.id,
        handleStreamEvent,
        activePageId,
        controller.signal,
      );
      if (!controller.signal.aborted) {
        await Promise.all([
          loadConversation(conversation.id),
          refreshConversations(),
        ]);
      }
    } catch (requestError) {
      const requestErrorMessage = controller.signal.aborted
        ? ""
        : messageFrom(requestError, "Unable to retry the response");
      await Promise.all([
        loadConversation(conversation.id),
        refreshConversations(),
      ]).catch((refreshError) => {
        if (!requestErrorMessage) {
          setError(messageFrom(refreshError, "Unable to refresh conversation"));
        }
      });
      if (requestErrorMessage) setError(requestErrorMessage);
    } finally {
      if (streamController.current === controller) {
        streamController.current = null;
      }
      setStreamingText("");
      setSending(false);
    }
  }

  const composer = (
    <form
      className={`chat-composer${attachmentCount > 0 || selectedInstructionFiles.length > 0 ? " has-attachments" : ""}${editingMessageId || activeRun ? " is-editing" : ""}`}
      onSubmit={submit}
      aria-busy={sending}
    >
      {editingMessageId && (
        <div className="chat-editing-banner">
          <span>Editing message</span>
          <button type="button" onClick={cancelMessageEdit} disabled={sending}>
            Cancel
          </button>
        </div>
      )}
      {useAgent && focus.chip && (
        <div className="chat-focus-chip">
          <span title={focus.chip.name}>Production: {focus.chip.name}</span>
          <button
            type="button"
            aria-label="Stop working on this production"
            disabled={sending || Boolean(activeRun)}
            onClick={() => void clearFocus()}
          >
            <X size={13} aria-hidden="true" />
          </button>
        </div>
      )}
      {(attachmentCount > 0 || selectedInstructionFiles.length > 0) && (
        <div className="chat-attachment-tray">
          {selectedInstructionFiles.length > 0 && (
            <div
              className="chat-instruction-attachments"
              aria-label="Instruction files"
            >
              {selectedInstructionFiles.map((file) => (
                <div
                  className="chat-instruction-attachment"
                  key={file.id}
                  title={file.name}
                >
                  <FileText size={15} aria-hidden="true" />
                  <span>{file.name}</span>
                  <button
                    type="button"
                    className="chat-instruction-attachment-remove"
                    aria-label={`Remove ${file.name}`}
                    disabled={sending}
                    onClick={() =>
                      void changeSelection(
                        selectedFileIds.filter((id) => id !== file.id),
                      )
                    }
                  >
                    <X size={13} aria-hidden="true" />
                  </button>
                </div>
              ))}
            </div>
          )}
          {attachmentCount > 0 && (
            <div className="chat-media-attachments" aria-label="Message attachments">
              {attachmentFiles.map((file, index) => (
                <LocalAttachmentPreview
                  key={`${file.name}-${file.size}-${index}`}
                  file={file}
                  onRemove={() =>
                    setAttachmentFiles((current) =>
                      current.filter((_, itemIndex) => itemIndex !== index),
                    )
                  }
                />
              ))}
              {libraryImages.map((item) => (
                <div className="chat-attachment-preview" key={item.key}>
                  <img src={item.url} alt={item.name} />
                  <button
                    type="button"
                    className="chat-attachment-remove"
                    aria-label={`Remove ${item.name}`}
                    onClick={() =>
                      setLibraryImages((current) =>
                        current.filter((entry) => entry.key !== item.key),
                      )
                    }
                  >
                    <X size={13} aria-hidden="true" />
                  </button>
                </div>
              ))}
            </div>
          )}
        </div>
      )}
      {activeRun && (
        <div className="chat-agent-banner">
          <span>Task running. Send adds to the next step.</span>
          <button
            type="button"
            className="secondary-button small-button"
            disabled={sending || !draft.trim()}
            onClick={() => void sendFollowUp("QUEUE")}
          >
            Queue
          </button>
          <button
            type="button"
            className="secondary-button small-button"
            disabled={sending || !draft.trim()}
            onClick={() => void sendFollowUp("STOP_AND_SEND")}
          >
            Stop and send
          </button>
          <button
            type="button"
            className="secondary-button small-button danger-button"
            onClick={() => void stopTask()}
          >
            Stop task
          </button>
        </div>
      )}
      <label className="sr-only" htmlFor="chat-message">
        Message
      </label>
      <textarea
        ref={messageInput}
        id="chat-message"
        value={draft}
        onChange={(event) => setDraft(event.target.value)}
        onKeyDown={handleComposerKeyDown}
        placeholder="Pitch your idea"
        rows={2}
        maxLength={8000}
        disabled={sending}
      />
      <div
        className={`chat-composer-toolbar${agent.enabled ? " has-mode" : ""}`}
      >
        <div className="chat-attachment-actions">
          <input
            ref={fileInput}
            className="sr-only"
            type="file"
            accept={`${CHAT_ATTACHMENT_TYPES.join(",")},.pdf`}
            multiple
            onChange={(event) => addAttachments(event.target.files)}
            aria-label="Attach images or PDFs"
          />
          <button
            type="button"
            className="chat-attachment-button"
            aria-label="Attach images or PDFs"
            title="Attach images or PDFs"
            disabled={
              sending ||
              steering ||
              Boolean(editingMessageId) ||
              attachmentCount >= MAX_CHAT_ATTACHMENTS
            }
            onClick={() => fileInput.current?.click()}
          >
            <Paperclip size={17} aria-hidden="true" />
          </button>
          <button
            type="button"
            className="chat-attachment-button"
            aria-label="Browse Library"
            title="Browse Library"
            disabled={
              sending ||
              steering ||
              Boolean(editingMessageId) ||
              attachmentCount >= MAX_CHAT_ATTACHMENTS
            }
            onClick={() => setLibraryPickerOpen(true)}
          >
            <FolderOpen size={17} aria-hidden="true" />
          </button>
          {attachmentCount > 0 && (
            <span className="chat-attachment-count">
              {attachmentCount}/{MAX_CHAT_ATTACHMENTS}
            </span>
          )}
          <ChatInstructionPicker
            pageId={activePageId}
            selectedIds={selectedFileIds}
            disabled={sending}
            onSelectionChange={(ids) => void changeSelection(ids)}
            onFilesChange={setInstructionFiles}
            onError={setError}
          />
        </div>
        <label className="chat-model-control">
          <span className="sr-only">Model</span>
          <span className="chat-model-select">
            <select
              value={model}
              title="Fast models reply quickly; most capable models handle harder tasks"
              disabled={sending || steering || chatModels.length === 0}
              onChange={(event) => setModel(event.target.value)}
            >
              {chatModels.map((chatModel) => (
                <option key={chatModel} value={chatModel}>
                  {chatModel} · {modelHint(chatModel)}
                </option>
              ))}
            </select>
            <ChevronDown
              className="chat-model-chevron"
              size={14}
              strokeWidth={2}
              aria-hidden="true"
            />
          </span>
        </label>
        {agent.enabled && (
          <label className="chat-model-control">
            <span className="sr-only">Mode</span>
            <span className="chat-model-select">
              <select
                value={chatMode}
                title="Agent modes run in the background and can create media"
                disabled={sending || steering}
                onChange={(event) =>
                  changeChatMode(event.target.value as ChatMode)
                }
              >
                <option value="chat">Chat</option>
                <option value="ASK">Agent: ask each time</option>
                <option value="BUDGET">Agent: plan with budget</option>
              </select>
              <ChevronDown
                className="chat-model-chevron"
                size={14}
                strokeWidth={2}
                aria-hidden="true"
              />
            </span>
          </label>
        )}
        {sending && !useAgent && !steering ? (
          <button
            className="chat-stop-button"
            type="button"
            onClick={stopGeneration}
            aria-label="Stop generating"
            title="Stop generating"
          >
            <Square size={14} fill="currentColor" aria-hidden="true" />
            <span>Stop</span>
          </button>
        ) : (
          <button
            className="chat-composer-submit"
            type="submit"
            aria-label="Send message"
            disabled={
              sending ||
              (steering && !draft.trim()) ||
              !draft.trim() &&
              attachmentCount === 0 &&
              !messageBeingEdited?.attachments.length
            }
          >
            <ArrowUp size={19} strokeWidth={2} aria-hidden="true" />
          </button>
        )}
      </div>
    </form>
  );

  function renderRun(run: AgentRun) {
    const canContinue =
      agent.enabled && !activeRun && run.id === runs[runs.length - 1]?.id;
    return (
      <AgentRunCard
        key={run.id}
        run={run}
        pageId={activePageId}
        currentStep={run.id === activeRun?.id ? currentStep : null}
        onRun={upsertRun}
        onContinue={
          canContinue ? () => void continueTask(run.mode) : undefined
        }
        onApplyProposal={applyProposal}
      />
    );
  }

  const OLDER_LIMIT = 8;
  const olderConversations = conversations.filter(
    (item) => historyGroup(item.updatedAt) === "Older",
  );
  const hiddenOlderCount = showAllOlder
    ? 0
    : Math.max(0, olderConversations.length - OLDER_LIMIT);
  const visibleConversations = hiddenOlderCount
    ? conversations.filter(
        (item) =>
          historyGroup(item.updatedAt) !== "Older" ||
          olderConversations.indexOf(item) < OLDER_LIMIT,
      )
    : conversations;

  return (
    <section className="chat-panel" aria-label="Chat">
      {view === "list" ? (
        <aside className="chat-sidebar" aria-label="Chat history">
          <div className="chat-history">
            {!isPageChat && (
              <label className="secondary-button small-button chat-all-chats-toggle">
                <input
                  type="checkbox"
                  checked={showAllChats}
                  disabled={sending}
                  onChange={() => void toggleAllChats()}
                />
                <span>Include chats from all pages</span>
              </label>
            )}
            {loading ? (
              <p className="chat-history-status">Loading chats...</p>
            ) : conversations.length === 0 ? (
              <p className="chat-history-status">No chats yet.</p>
            ) : (
              <div className="chat-history-list">
                {visibleConversations.map((item, index) => (
                  <Fragment key={item.id}>
                    {(index === 0 ||
                      historyGroup(visibleConversations[index - 1].updatedAt) !==
                        historyGroup(item.updatedAt)) && (
                      <span className="sidebar-section-label">
                        {historyGroup(item.updatedAt)}
                      </span>
                    )}
                  <button
                    className={
                      item.id === conversation?.id
                        ? "chat-history-item active"
                        : "chat-history-item"
                    }
                    type="button"
                    disabled={sending}
                    title={item.title}
                    onClick={() => void selectConversation(item)}
                  >
                    <span>{item.title}</span>
                    {waitingConversationIds.has(item.id) && (
                      <span className="attention-badge">Needs you</span>
                    )}
                    {showAllChats && (
                      <span
                        className={`chat-history-scope ${scopeColorClass(item.pageId)}`}
                      >
                        {item.pageName ?? "Global chat"}
                      </span>
                    )}
                  </button>
                  </Fragment>
                ))}
                {hiddenOlderCount > 0 && (
                  <button
                    type="button"
                    className="secondary-button small-button chat-history-more"
                    onClick={() => setShowAllOlder(true)}
                  >
                    Show {hiddenOlderCount} more
                  </button>
                )}
              </div>
            )}
          </div>
        </aside>
      ) : (
        <div className="chat-workspace">
          <div className="chat-toolbar">
            <button
              className="chat-back-button"
              type="button"
              onClick={backToList}
              disabled={sending}
              aria-label="Back to chats"
              title="Back to chats"
            >
              <ArrowLeft size={18} strokeWidth={2} aria-hidden="true" />
            </button>
            <div className="chat-title">
              {editingTitle ? (
                <input
                  className="chat-title-input"
                  value={titleDraft}
                  maxLength={120}
                  autoFocus
                  disabled={savingTitle}
                  onChange={(event) => setTitleDraft(event.target.value)}
                  onBlur={() => void saveTitle()}
                  onKeyDown={handleTitleKeyDown}
                  aria-label="Conversation title"
                />
              ) : (
                <>
                  <h2>{conversation?.title ?? "New chat"}</h2>
                  {conversation && (
                    <button
                      className="chat-title-edit"
                      type="button"
                      onClick={beginTitleEdit}
                      disabled={sending || savingTitle}
                      aria-label="Edit conversation title"
                      title="Edit conversation title"
                    >
                      <Pencil size={15} strokeWidth={2} aria-hidden="true" />
                    </button>
                  )}
                </>
              )}
            </div>
            <div className="chat-toolbar-actions">
              {conversation && (
                <button
                  className="secondary-button small-button danger-button"
                  type="button"
                  disabled={sending || steering}
                  onClick={() => void removeConversation()}
                >
                  Delete
                </button>
              )}
            </div>
          </div>
          <div
            className="chat-transcript"
            aria-live="polite"
            ref={transcript}
          >
            {!conversation && !loading ? (
              <div className="chat-empty-state">
                <p>Ask anything to start a new conversation, or try one of these:</p>
                <ul className="chat-suggestions">
                  {SUGGESTED_PROMPTS.map((suggestion) => (
                    <li key={suggestion}>
                      <button
                        type="button"
                        className="prompt-example-chip"
                        onClick={() => setDraft(suggestion)}
                      >
                        {suggestion}
                      </button>
                    </li>
                  ))}
                </ul>
              </div>
            ) : (
              <>
                {conversation?.messages.map((message) => (
                  <Fragment key={message.id}>
                  <article
                    className={`chat-message ${message.role} ${
                      message.status === "failed" ? "failed" : ""
                    }`}
                  >
                    <div className="chat-message-header">
                      <span className="chat-message-role">{message.role}</span>
                      <div className="chat-message-actions">
                        {message.content.trim() && (
                          <ChatMessageCopyButton content={message.content} />
                        )}
                        {message.role === "user" && (
                          <button
                            className="chat-message-action"
                            type="button"
                            aria-label="Edit and resend message"
                            title={
                              attachmentCount > 0
                                ? "Remove pending attachments before editing"
                                : "Edit and resend"
                            }
                            disabled={sending || steering || attachmentCount > 0}
                            onClick={() => beginMessageEdit(message)}
                          >
                            <Pencil size={14} aria-hidden="true" />
                          </button>
                        )}
                      </div>
                    </div>
                    {message.content && (
                      <ChatMarkdown content={message.content} />
                    )}
                    {message.attachments?.length > 0 && (
                      <div className="chat-message-attachments">
                        {message.attachments.map((attachment) => {
                          const url = `${API_BASE_URL}${activePageId ? `/api/pages/${activePageId}` : "/api"}/chats/${conversation?.id}/attachments/${message.id}/${attachment.index}`;
                          return attachment.contentType === "application/pdf" ? (
                            <a
                              className="chat-pdf-attachment"
                              key={attachment.index}
                              href={url}
                              target="_blank"
                              rel="noreferrer"
                            >
                              <FileText size={18} aria-hidden="true" />
                              {attachment.name}
                            </a>
                          ) : (
                            <div className="chat-attachment-preview" key={attachment.index}>
                              <img src={url} alt={attachment.name} loading="lazy" />
                              {activePageId && conversation && (
                                <button
                                  type="button"
                                  className="secondary-button small-button"
                                  aria-label={`Save ${attachment.name} as asset`}
                                  onClick={() =>
                                    setAssetSource({
                                      conversationId: conversation.id,
                                      messageId: message.id,
                                      attachmentIndex: attachment.index,
                                    })
                                  }
                                >
                                  Save as asset
                                </button>
                              )}
                            </div>
                          );
                        })}
                      </div>
                    )}
                    {message.status === "failed" && (
                      <div className="chat-message-failure">
                        <span className="chat-message-status">
                          Response failed
                        </span>
                        {message.role === "assistant" && (
                          <button
                            className="chat-retry-button"
                            type="button"
                            disabled={sending || steering}
                            onClick={() => void retryFailedReply(message)}
                          >
                            <RotateCcw size={13} aria-hidden="true" />
                            Retry
                          </button>
                        )}
                      </div>
                    )}
                  </article>
                  {runs
                    .filter(
                      (run) =>
                        run.userMessageId === message.id && !isActiveRun(run),
                    )
                    .map(renderRun)}
                  </Fragment>
                ))}
                {activeRun && renderRun(activeRun)}
                {runsError && (
                  <p className="error" role="alert">
                    {runsError}
                  </p>
                )}
                {proposals.map((proposal) => (
                  <InstructionProposalCard
                    key={
                      "fileId" in proposal
                        ? `${proposal.fileId}-${proposal.proposedContent}`
                        : `create-${proposal.name}`
                    }
                    proposal={proposal}
                    onApply={applyProposal}
                    onDismiss={() =>
                      setProposals((current) =>
                        current.filter((item) => item !== proposal),
                      )
                    }
                  />
                ))}
                {showThinking && thinkingText && (
                  <article className="chat-message assistant thinking">
                    <span className="chat-message-role">thinking</span>
                    <details className="thinking-block">
                      <summary>Show thinking...</summary>
                      <div className="thinking-content">
                        <ChatMarkdown content={thinkingText} copyable={false} />
                      </div>
                    </details>
                  </article>
                )}
                {toolCalls.size > 0 && (
                  <article className="chat-message assistant tools">
                    <span className="chat-message-role">tools</span>
                    <div className="tools-block">
                      {Array.from(toolCalls.entries()).map(([callId, { tool, args, result }]) => (
                        <div key={callId} className="tool-call">
                          <div className="tool-header">
                            <code className="tool-name">{tool}</code>
                            {result && <span className="tool-status">✓ completed</span>}
                          </div>
                          <details className="tool-details">
                            <summary>Arguments</summary>
                            <pre className="tool-args"><code>{args}</code></pre>
                          </details>
                          {result && (
                            <details className="tool-details">
                              <summary>Result</summary>
                              <pre className="tool-result"><code>{result}</code></pre>
                            </details>
                          )}
                        </div>
                      ))}
                    </div>
                  </article>
                )}
                {streamingText && (
                  <article className="chat-message assistant streaming">
                    <span className="chat-message-role">assistant</span>
                    <ChatMarkdown content={streamingText} copyable={false} />
                  </article>
                )}
                {!sending &&
                  tokenUsage &&
                  tokenUsage.totalTokens > 0 &&
                  conversation?.messages.some(
                    (message) =>
                      message.role === "assistant" &&
                      message.status === "completed",
                  ) && (
                    <p className="chat-token-usage" aria-live="polite">
                      Conversation tokens:{" "}
                      {tokenUsage.inputTokens.toLocaleString()} input ·{" "}
                      {tokenUsage.outputTokens.toLocaleString()} output ·{" "}
                      {tokenUsage.totalTokens.toLocaleString()} total ·{" "}
                      Credits used: {Math.round(tokenUsage.creditsUsed).toLocaleString()}
                    </p>
                  )}
              </>
            )}
          </div>
        </div>
      )}
      <div className="chat-composer-dock">
        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}
        {composer}
      </div>
      {assetSource && activePageId && (
        <SaveAsAssetDialog
          pageId={activePageId}
          source={assetSource}
          onClose={() => setAssetSource(null)}
        />
      )}
      {libraryPickerOpen && (
        <LibraryPicker
          pageId={activePageId}
          accept={CHAT_ATTACHMENT_TYPES.filter((type) =>
            type.startsWith("image/"),
          )}
          limit={MAX_CHAT_ATTACHMENTS - attachmentFiles.length}
          onSelect={(items) => {
            setLibraryImages(
              items.slice(
                0,
                Math.max(0, MAX_CHAT_ATTACHMENTS - attachmentFiles.length),
              ),
            );
            setLibraryPickerOpen(false);
          }}
          onClose={() => setLibraryPickerOpen(false)}
        />
      )}
      {confirmDialog}
    </section>
  );
}

function LocalAttachmentPreview({
  file,
  onRemove,
}: {
  file: File;
  onRemove: () => void;
}) {
  const [url, setUrl] = useState("");
  useEffect(() => {
    if (file.type === "application/pdf") return;
    const objectUrl = URL.createObjectURL(file);
    setUrl(objectUrl);
    return () => URL.revokeObjectURL(objectUrl);
  }, [file]);
  return (
    <div className="chat-attachment-preview">
      {file.type === "application/pdf" ? (
        <div className="chat-pdf-preview">
          <FileText size={22} aria-hidden="true" />
          <span>{file.name}</span>
        </div>
      ) : (
        url && <img src={url} alt={file.name} />
      )}
      <button
        type="button"
        className="chat-attachment-remove"
        aria-label={`Remove ${file.name}`}
        onClick={onRemove}
      >
        <X size={13} aria-hidden="true" />
      </button>
    </div>
  );
}

function messageFrom(error: unknown, fallback: string) {
  return error instanceof Error ? error.message : fallback;
}

function scopeColorClass(pageId: string | null) {
  if (!pageId) return "scope-color-global";

  let hash = 0;
  for (const character of pageId) {
    hash = (hash * 31 + character.charCodeAt(0)) % 6;
  }
  return `scope-color-${hash}`;
}
