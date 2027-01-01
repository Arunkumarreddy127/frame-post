import { useCallback, useEffect, useRef, useState } from "react";
import {
  activeAgentRuns,
  agentStatus,
  applyDelta,
  getRun,
  isActiveRun,
  listRuns,
  streamRunEvents,
  type ActiveAgentRun,
  type AgentEvent,
} from "../../agentApi";
import type { AgentRun } from "../../types";

export const PRODUCTION_UPDATED_EVENT = "framepost:production-updated";

const RECONNECT_DELAY_MS = 2000;
const ATTENTION_POLL_MS = 10_000;

/** Whether the agent is on for this user, and which of their runs are unfinished. */
export function useAgentAvailability() {
  const [enabled, setEnabled] = useState(false);
  const [activeRuns, setActiveRuns] = useState<ActiveAgentRun[]>([]);

  useEffect(() => {
    let mounted = true;
    agentStatus()
      .then((status) => mounted && setEnabled(Boolean(status?.enabled)))
      .catch(() => undefined);
    return () => {
      mounted = false;
    };
  }, []);

  useEffect(() => {
    if (!enabled) return;
    let mounted = true;
    const poll = () => {
      if (document.hidden) return;
      activeAgentRuns()
        .then((runs) => mounted && setActiveRuns(runs))
        .catch(() => undefined);
    };
    poll();
    const timer = window.setInterval(poll, ATTENTION_POLL_MS);
    return () => {
      mounted = false;
      window.clearInterval(timer);
    };
  }, [enabled]);

  return { enabled, activeRuns };
}

/**
 * The runs of the open conversation. Runs execute on the server; this only follows them, so it rebuilds
 * the view from the server on open and after every lost connection.
 */
export function useAgentRuns(
  conversationId: string | undefined,
  pageId: string | undefined,
  onMessagesChanged: (conversationId: string) => void,
) {
  const [runs, setRuns] = useState<AgentRun[]>([]);
  const [watchedId, setWatchedId] = useState<string | null>(null);
  const [currentStep, setCurrentStep] = useState<string | null>(null);
  const [loadError, setLoadError] = useState("");
  const openConversation = useRef(conversationId);
  openConversation.current = conversationId;
  const messagesChanged = useRef(onMessagesChanged);
  messagesChanged.current = onMessagesChanged;

  const upsert = useCallback((run: AgentRun) => {
    if (run.conversationId !== openConversation.current) return;
    setRuns((current) =>
      current.some((item) => item.id === run.id)
        ? current.map((item) => (item.id === run.id ? run : item))
        : [...current, run],
    );
    if (isActiveRun(run)) setWatchedId(run.id);
  }, []);

  const reload = useCallback(
    async (id: string) => {
      const loaded = await listRuns(id, pageId);
      if (id !== openConversation.current) return;
      setRuns(loaded);
      setLoadError("");
      const active = loaded.find(isActiveRun);
      if (active) setWatchedId(active.id);
    },
    [pageId],
  );

  useEffect(() => {
    setRuns([]);
    setWatchedId(null);
    setCurrentStep(null);
    setLoadError("");
    if (!conversationId) return;
    reload(conversationId).catch(() =>
      setLoadError("Unable to load agent activity"),
    );
  }, [conversationId, reload]);

  useEffect(() => {
    if (!watchedId || !conversationId) return;
    const controller = new AbortController();
    let after: number | null = null;
    let refreshing = false;
    let stale = false;

    async function refresh() {
      if (refreshing) {
        stale = true;
        return null;
      }
      refreshing = true;
      try {
        let run: AgentRun;
        do {
          stale = false;
          run = await getRun(watchedId!);
          if (controller.signal.aborted) return null;
          upsert(run);
        } while (stale);
        return run;
      } catch {
        return null;
      } finally {
        refreshing = false;
      }
    }

    function handle(event: AgentEvent) {
      after = event.sequence;
      if (event.type === "delta") {
        setRuns((current) =>
          current.map((run) => {
            if (run.id !== watchedId) return run;
            const replyText = applyDelta(run.replyText, event.data);
            if (replyText === null) {
              void refresh();
              return run;
            }
            return { ...run, replyText };
          }),
        );
        return;
      }
      if (event.type === "tool_started") {
        setCurrentStep(String(event.data.label ?? ""));
      } else if (event.type === "tool_finished") {
        setCurrentStep(null);
      } else if (event.type === "production_updated") {
        window.dispatchEvent(
          new CustomEvent(PRODUCTION_UPDATED_EVENT, { detail: event.data }),
        );
      }
      void refresh();
      const status = event.data.status as AgentRun["status"] | undefined;
      if (
        event.type === "run_status" &&
        (event.data.messages || (status && !isActiveRun({ status })))
      ) {
        messagesChanged.current(conversationId!);
      }
    }

    async function follow() {
      while (!controller.signal.aborted) {
        const run = await refresh();
        if (run) {
          after ??= run.lastEventSequence;
          try {
            await streamRunEvents(
              run.id,
              after,
              handle,
              controller.signal,
            );
          } catch {
            // Reconnects below.
          }
          if (controller.signal.aborted) return;
          const latest = await refresh();
          if (latest && !isActiveRun(latest)) break;
        }
        await new Promise((resolve) =>
          window.setTimeout(resolve, RECONNECT_DELAY_MS),
        );
      }
      if (controller.signal.aborted) return;
      setCurrentStep(null);
      setWatchedId(null);
      messagesChanged.current(conversationId!);
      // A queued message may have started the next run.
      await reload(conversationId!).catch(() => undefined);
    }

    void follow();
    return () => controller.abort();
  }, [watchedId, conversationId, upsert, reload]);

  return {
    runs,
    activeRun: runs.find(isActiveRun),
    currentStep,
    loadError,
    upsert,
    reload,
  };
}
