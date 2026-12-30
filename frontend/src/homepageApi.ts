import { API_BASE_URL } from "./api";

export type HomepageSectionKey =
  | "greeting"
  | "checklist"
  | "quickPrompt"
  | "createTypes"
  | "continue"
  | "recentCreations"
  | "shortcuts";

export type HomepageSection = {
  key: HomepageSectionKey;
  enabled: boolean;
  title: string;
};

export type HomepageSettings = {
  sections: HomepageSection[];
  updatedBy: string | null;
  updatedAt: string | null;
};

export const DEFAULT_HOMEPAGE_SECTIONS: HomepageSection[] = [
  { key: "greeting", enabled: true, title: "Hello, {username}" },
  { key: "checklist", enabled: true, title: "Getting started" },
  { key: "quickPrompt", enabled: true, title: "" },
  { key: "createTypes", enabled: true, title: "Create" },
  { key: "continue", enabled: true, title: "Continue" },
  { key: "recentCreations", enabled: true, title: "Recent creations" },
  { key: "shortcuts", enabled: true, title: "Shortcuts" },
];

export async function getHomepageSettings(): Promise<HomepageSettings> {
  const response = await fetch(`${API_BASE_URL}/api/homepage`, {
    credentials: "include",
  });
  if (!response.ok) {
    throw new Error("Unable to load homepage settings");
  }
  return response.json() as Promise<HomepageSettings>;
}
