import { useEffect, useState } from "react";
import { useLocation } from "react-router-dom";
import { setConversationFocus } from "../../agentApi";
import { getProduction } from "../../productionApi";
import type { ChatConversation, ChatFocus } from "../../types";

/** The production the agent is working on: the open route wins, then the conversation's saved focus. */
export function useProductionFocus(
  conversation: ChatConversation | null,
  pageId: string | undefined,
  runningProductionId: string | null | undefined,
) {
  const { pathname } = useLocation();
  const match = pageId
    ? pathname.match(/^\/pages\/[^/]+\/productions\/([^/]+)/)
    : null;
  const routeId = match && match[1] !== "new" ? match[1] : null;
  const savedId =
    conversation?.focus?.type === "PRODUCTION" ? conversation.focus.id : null;
  const [dismissedRouteId, setDismissedRouteId] = useState<string | null>(null);
  const [clearedId, setClearedId] = useState<string | null>(null);
  const [name, setName] = useState("");

  const openRouteId = routeId !== dismissedRouteId ? routeId : null;
  const candidate = openRouteId ?? runningProductionId ?? savedId;
  const productionId = candidate === clearedId ? null : candidate;

  useEffect(() => {
    setName("");
    if (!productionId) return;
    let active = true;
    getProduction(pageId, productionId)
      .then((production) => active && setName(production?.name ?? ""))
      .catch(() => undefined);
    return () => {
      active = false;
    };
  }, [pageId, productionId]);

  return {
    chip: productionId && name ? { id: productionId, name } : null,
    /** Sent with a run; without it the server uses the saved focus. */
    requestFocus: openRouteId
      ? ({ type: "PRODUCTION", id: openRouteId } satisfies ChatFocus)
      : undefined,
    async clear() {
      if (conversation) {
        await setConversationFocus(
          conversation.id,
          { type: "NONE", id: null },
          pageId,
        );
      }
      setDismissedRouteId(routeId);
      setClearedId(productionId);
    },
    /** Called when another conversation is opened, so its own focus applies again. */
    reset() {
      setDismissedRouteId(null);
      setClearedId(null);
    },
  };
}
