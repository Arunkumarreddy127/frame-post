import { API_BASE_URL } from "./api";
import type { Production, ProductionItem } from "./types";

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
  return response.json() as Promise<T>;
}

function scoped(pageId: string | undefined, path: string) {
  return pageId ? `/api/pages/${pageId}${path}` : `/api${path}`;
}

export async function listProductions(pageId?: string): Promise<Production[]> {
  return request(scoped(pageId, "/productions"));
}

export async function createProduction(
  pageId: string | undefined,
  name: string,
  description?: string,
): Promise<Production> {
  return request(scoped(pageId, "/productions"), {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ name, description: description || null }),
  });
}

export async function getProduction(
  pageId: string | undefined,
  id: string,
): Promise<Production> {
  return request(scoped(pageId, `/productions/${id}`));
}

export async function updateProduction(
  pageId: string | undefined,
  id: string,
  name: string,
  description?: string,
): Promise<Production> {
  return request(scoped(pageId, `/productions/${id}`), {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ name, description: description || null }),
  });
}

export async function saveProductionBrief(
  pageId: string | undefined,
  id: string,
  brief: Pick<Production, "brief" | "goal" | "status" | "styleOverride" | "version">,
): Promise<Production> {
  return request(scoped(pageId, `/productions/${id}/brief`), {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(brief),
  });
}

export async function deleteProduction(
  pageId: string | undefined,
  id: string,
  assets: "move" | "delete" = "move",
): Promise<void> {
  return request(scoped(pageId, `/productions/${id}?assets=${assets}`), {
    method: "DELETE",
  });
}

export async function listProductionItems(
  pageId: string | undefined,
  productionId: string,
): Promise<ProductionItem[]> {
  return request(scoped(pageId, `/productions/${productionId}/items`));
}

export async function addProductionItem(
  pageId: string | undefined,
  productionId: string,
  generationId: string,
): Promise<ProductionItem> {
  return request(scoped(pageId, `/productions/${productionId}/items`), {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ generationId }),
  });
}

export async function removeProductionItem(
  pageId: string | undefined,
  productionId: string,
  generationId: string,
): Promise<void> {
  return request(scoped(pageId, `/productions/${productionId}/items/${generationId}`), {
    method: "DELETE",
  });
}
