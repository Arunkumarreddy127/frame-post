import { Archive, Check, FileText, FolderOpen, Layers, Sparkles, X, type LucideIcon } from "lucide-react";
import { useEffect, useState, type FormEvent } from "react";
import { Link, useNavigate } from "react-router-dom";
import { API_BASE_URL } from "../api";
import { listGenerations } from "../generationApi";
import { listInstructionFiles } from "../instructionApi";
import { listProductions } from "../productionApi";
import type { Generation, Page, Production } from "../types";

type HomepageProps = {
  user: { username: string };
};

const shortcuts: {
  to: string;
  label: string;
  description: string;
  icon: LucideIcon;
}[] = [
  {
    to: "/create",
    label: "Create",
    description: "Generate images and videos.",
    icon: Sparkles,
  },
  {
    to: "/pages",
    label: "Pages",
    description: "Open or start a page workspace.",
    icon: Layers,
  },
  {
    to: "/library",
    label: "Library",
    description: "Browse your inputs and outputs.",
    icon: FolderOpen,
  },
  {
    to: "/productions",
    label: "Productions",
    description: "Group results into collections.",
    icon: Archive,
  },
  {
    to: "/files",
    label: "Instruction files",
    description: "Reusable rules for the chat.",
    icon: FileText,
  },
];

export const ONBOARDING_DISMISS_KEY = "framepost.onboarding.dismissed";
export const ONBOARDING_RESET_EVENT = "framepost:onboarding-reset";
const DISMISS_KEY = ONBOARDING_DISMISS_KEY;

type HomeData = {
  pages: Page[];
  files: number;
  generations: Generation[];
  productions: Production[];
};

function useHomeData() {
  const [data, setData] = useState<HomeData | null>(null);
  useEffect(() => {
    let active = true;
    const pagesRequest = fetch(`${API_BASE_URL}/api/pages`, {
      credentials: "include",
    }).then((response) => (response.ok ? (response.json() as Promise<Page[]>) : []));
    Promise.all([
      pagesRequest.catch(() => [] as Page[]),
      listInstructionFiles().catch(() => []),
      listGenerations({}, { limit: 1 }).catch(() => ({ items: [] as Generation[] })),
      listProductions().catch(() => [] as Production[]),
    ]).then(([pages, files, generations, productions]) => {
      if (active) {
        setData({ pages, files: files.length, generations: generations.items, productions });
      }
    });
    return () => {
      active = false;
    };
  }, []);
  return data;
}

export function Homepage({ user }: HomepageProps) {
  const data = useHomeData();
  const navigate = useNavigate();
  const [dismissed, setDismissed] = useState(
    () => localStorage.getItem(DISMISS_KEY) === "true",
  );
  const [prompt, setPrompt] = useState("");

  useEffect(() => {
    const reset = () => setDismissed(false);
    window.addEventListener(ONBOARDING_RESET_EVENT, reset);
    return () => window.removeEventListener(ONBOARDING_RESET_EVENT, reset);
  }, []);

  const steps = data && [
    { label: "Create a page", to: "/pages/new", done: data.pages.length > 0 },
    { label: "Add an instruction file", to: "/files", done: data.files > 0 },
    { label: "Generate your first image", to: "/create", done: data.generations.length > 0 },
    {
      label: "Save a result to a production",
      to: "/productions",
      done: data.productions.some((production) => production.itemCount > 0),
    },
  ];
  const showChecklist = steps && !dismissed && steps.some((step) => !step.done);
  const recentPage = data?.pages
    .slice()
    .sort((a, b) => b.updatedAt.localeCompare(a.updatedAt))[0];
  const recentGeneration = data?.generations[0];
  const recentOutput = recentGeneration?.outputs[0];

  function submitPrompt(event: FormEvent) {
    event.preventDefault();
    const text = prompt.trim();
    navigate(
      text
        ? `/create/image?prompt=${encodeURIComponent(text)}`
        : "/create/image",
    );
  }

  return (
    <section className="home-page">
      <div className="home-page-intro">
        <p className="eyebrow">Framepost home</p>
        <h1 className="app-page-title">Hello, {user.username}</h1>
        <p className="app-page-description">Where would you like to start?</p>
      </div>
      {showChecklist && (
        <section className="home-checklist" aria-label="Getting started">
          <div className="home-checklist-header">
            <h2>Getting started</h2>
            <button
              type="button"
              className="icon-button"
              aria-label="Dismiss getting started checklist"
              title="Dismiss"
              onClick={() => {
                localStorage.setItem(DISMISS_KEY, "true");
                setDismissed(true);
              }}
            >
              <X size={16} aria-hidden="true" />
            </button>
          </div>
          <ol>
            {steps.map((step) => (
              <li key={step.label} className={step.done ? "done" : undefined}>
                <span className="home-checklist-mark" aria-hidden="true">
                  {step.done && <Check size={12} strokeWidth={3} />}
                </span>
                <Link to={step.to}>{step.label}</Link>
                {step.done && <span className="sr-only"> (done)</span>}
              </li>
            ))}
          </ol>
        </section>
      )}
      <section className="home-continue" aria-label="Continue">
        <form className="home-quick-prompt" onSubmit={submitPrompt}>
          <input
            value={prompt}
            onChange={(event) => setPrompt(event.target.value)}
            placeholder="Describe an image to create..."
            aria-label="Image prompt"
          />
          <button className="primary-button" type="submit">
            Create
          </button>
        </form>
        {(recentPage || recentGeneration) && (
          <div className="home-continue-cards">
            {recentPage && (
              <Link className="home-continue-card" to={`/pages/${recentPage.id}`}>
                {recentPage.profileImageUrl ? (
                  <img src={recentPage.profileImageUrl} alt="" />
                ) : (
                  <span className="home-continue-thumb" aria-hidden="true">
                    {recentPage.name.trim().charAt(0).toUpperCase() || "P"}
                  </span>
                )}
                <span className="home-continue-text">
                  <small>Continue in page</small>
                  <strong>{recentPage.name}</strong>
                </span>
              </Link>
            )}
            {recentGeneration && (
              <Link className="home-continue-card" to="/library">
                {recentOutput?.mediaType === "image" ? (
                  <img src={recentOutput.url} alt="" />
                ) : recentOutput?.mediaType === "video" ? (
                  <video src={recentOutput.url} muted playsInline preload="metadata" />
                ) : (
                  <span className="home-continue-thumb" aria-hidden="true">
                    <FolderOpen size={20} />
                  </span>
                )}
                <span className="home-continue-text">
                  <small>Latest generation</small>
                  <strong>View in Library</strong>
                </span>
              </Link>
            )}
          </div>
        )}
      </section>
      <ul className="home-shortcuts">
        {shortcuts.map(({ to, label, description, icon: Icon }) => (
          <li key={to}>
            <Link className="home-shortcut" to={to}>
              <span className="home-shortcut-icon">
                <Icon size={20} strokeWidth={1.8} aria-hidden="true" />
              </span>
              <strong>{label}</strong>
              <span>{description}</span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  );
}
