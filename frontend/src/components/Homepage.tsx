import {
  Archive,
  Check,
  Clapperboard,
  FileText,
  FolderOpen,
  Image,
  Layers,
  Maximize2,
  Sparkles,
  X,
  type LucideIcon,
} from "lucide-react";
import { useEffect, useState, type FormEvent } from "react";
import { Link, useNavigate } from "react-router-dom";
import { API_BASE_URL } from "../api";
import { getCatalog, listGenerations } from "../generationApi";
import { listInstructionFiles } from "../instructionApi";
import { listProductions } from "../productionApi";
import {
  DEFAULT_HOMEPAGE_SECTIONS,
  getHomepageSettings,
  type HomepageSection,
} from "../homepageApi";
import type {
  CatalogGenerationType,
  Generation,
  Page,
  Production,
} from "../types";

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

export function Homepage({ user }: HomepageProps) {
  const [sections, setSections] = useState<HomepageSection[] | null>(null);
  const data = useHomeData(sections ?? []);
  useEffect(() => {
    let active = true;
    getHomepageSettings()
      .then((settings) => {
        if (active) setSections(settings.sections);
      })
      .catch(() => {
        if (active) setSections(DEFAULT_HOMEPAGE_SECTIONS);
      });
    return () => {
      active = false;
    };
  }, []);

  if (!sections) {
    return <section className="home-page" aria-busy="true" />;
  }
  return (
    <section className="home-page">
      {sections.filter((section) => section.enabled).map((section) => (
        <HomepageSectionRenderer
          key={section.key}
          section={section}
          user={user}
          sections={sections}
          data={data}
        />
      ))}
    </section>
  );
}

type HomeData = {
  pages: Page[];
  files: number;
  generations: Generation[];
  productions: Production[];
};

function useHomeData(sections: HomepageSection[]) {
  const [data, setData] = useState<HomeData | null>(null);
  const enabledKeys = sections
    .filter((section) => section.enabled)
    .map((section) => section.key);
  const enabledKey = enabledKeys.join(",");

  useEffect(() => {
    let active = true;
    const hasChecklist = enabledKeys.includes("checklist");
    const hasContinue = enabledKeys.includes("continue");
    const hasRecentCreations = enabledKeys.includes("recentCreations");
    const needsPages = hasChecklist || hasContinue;
    const needsGenerations = hasChecklist || (hasContinue && !hasRecentCreations) || hasRecentCreations;
    const generationLimit = hasRecentCreations ? 8 : 1;
    const pagesRequest = needsPages
      ? fetch(`${API_BASE_URL}/api/pages`, { credentials: "include" }).then((response) =>
          response.ok ? (response.json() as Promise<Page[]>) : [],
        ).catch(() => [] as Page[])
      : Promise.resolve([] as Page[]);
    const filesRequest = hasChecklist
      ? listInstructionFiles().catch(() => [])
      : Promise.resolve([]);
    const generationsRequest = needsGenerations
      ? listGenerations({}, { limit: generationLimit }).catch(() => ({
          items: [] as Generation[],
        }))
      : Promise.resolve({ items: [] as Generation[] });
    const productionsRequest = hasChecklist
      ? listProductions().catch(() => [])
      : Promise.resolve([]);

    Promise.all([pagesRequest, filesRequest, generationsRequest, productionsRequest]).then(
      ([pages, files, generations, productions]) => {
        if (active) {
          setData({
            pages,
            files: files.length,
            generations: generations.items,
            productions,
          });
        }
      },
    );
    return () => {
      active = false;
    };
  }, [enabledKey]);

  return data;
}

function HomepageSectionRenderer({
  section,
  sections,
  user,
  data,
}: {
  section: HomepageSection;
  sections: HomepageSection[];
  user: HomepageProps["user"];
  data: HomeData | null;
}) {
  const title =
    section.key === "greeting"
      ? section.title.replaceAll("{username}", user.username)
      : section.title;
  const recentCreationsEnabled = sections.some(
    (item) => item.key === "recentCreations" && item.enabled,
  );

  switch (section.key) {
    case "greeting":
      return (
        <div className="home-page-intro">
          <p className="eyebrow">Framepost home</p>
          <h1 className="app-page-title">{title}</h1>
          <p className="app-page-description">Where would you like to start?</p>
        </div>
      );
    case "checklist":
      return <ChecklistSection title={title} data={data} />;
    case "quickPrompt":
      return <QuickPromptSection title={title} />;
    case "createTypes":
      return <CreateTypesSection title={title} />;
    case "continue":
      return (
        <ContinueSection
          title={title}
          data={data}
          recentCreationsEnabled={recentCreationsEnabled}
        />
      );
    case "recentCreations":
      return (
        <RecentCreationsSection
          title={title}
          generations={data?.generations ?? []}
        />
      );
    case "shortcuts":
      return <ShortcutsSection title={title} />;
    default:
      return null;
  }
}

type ChecklistStep = {
  label: string;
  to: string;
  done: boolean;
};

function ChecklistSection({
  title,
  data,
}: {
  title: string;
  data: HomeData | null;
}) {
  const [dismissed, setDismissed] = useState(
    () => localStorage.getItem(DISMISS_KEY) === "true",
  );
  useEffect(() => {
    const reset = () => setDismissed(false);
    window.addEventListener(ONBOARDING_RESET_EVENT, reset);
    return () => window.removeEventListener(ONBOARDING_RESET_EVENT, reset);
  }, []);

  if (!data) return null;
  const steps: ChecklistStep[] = [
    { label: "Create a page", to: "/pages/new", done: data.pages.length > 0 },
    { label: "Add an instruction file", to: "/files", done: data.files > 0 },
    {
      label: "Generate your first image",
      to: "/create",
      done: data.generations.length > 0,
    },
    {
      label: "Save a result to a production",
      to: "/productions",
      done: data.productions.some((production) => production.itemCount > 0),
    },
  ];
  if (dismissed || steps.every((step) => step.done)) return null;

  return (
    <section className="home-checklist" aria-label={title}>
      <div className="home-checklist-header">
        <h2>{title}</h2>
        <button
          type="button"
          className="icon-button"
          aria-label={`Dismiss ${title} checklist`}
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
  );
}

function QuickPromptSection({ title }: { title: string }) {
  const navigate = useNavigate();
  const [prompt, setPrompt] = useState("");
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
    <section className="home-quick-prompt-section" aria-label={title || "Quick prompt"}>
      {title && <h2>{title}</h2>}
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
    </section>
  );
}

function CreateTypesSection({ title }: { title: string }) {
  const [types, setTypes] = useState<CatalogGenerationType[]>([]);
  const [error, setError] = useState("");
  useEffect(() => {
    let active = true;
    getCatalog()
      .then((catalog) => {
        if (active) setTypes(catalog.generationTypes);
      })
      .catch((caught: unknown) => {
        if (active) {
          setError(caught instanceof Error ? caught.message : "Unable to load create types");
        }
      });
    return () => {
      active = false;
    };
  }, []);

  return (
    <section className="home-create-types" aria-label={title}>
      <h2>{title}</h2>
      {error && <p className="error" role="alert">{error}</p>}
      <ul className="home-shortcuts">
        {types.map((type) => {
          const Icon = type.id.toLowerCase() === "video"
            ? Clapperboard
            : type.id.toLowerCase() === "upscale"
              ? Maximize2
              : Image;
          return (
            <li key={type.id}>
              <Link className="home-shortcut" to={`/create/${type.id}`}>
                <span className="home-shortcut-icon">
                  <Icon size={20} strokeWidth={1.8} aria-hidden="true" />
                </span>
                <strong>{type.label}</strong>
                <span>{type.providers.map((provider) => provider.label).join(", ")}</span>
              </Link>
            </li>
          );
        })}
      </ul>
    </section>
  );
}

function ContinueSection({
  title,
  data,
  recentCreationsEnabled,
}: {
  title: string;
  data: HomeData | null;
  recentCreationsEnabled: boolean;
}) {
  if (!data) return null;
  const recentPage = data.pages
    .slice()
    .sort((a, b) => b.updatedAt.localeCompare(a.updatedAt))[0];
  const recentGeneration = recentCreationsEnabled ? null : data.generations[0];
  const recentOutput = recentGeneration?.outputs[0];

  return (
    <section className="home-continue" aria-label={title}>
      <h2>{title}</h2>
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
  );
}

function RecentCreationsSection({
  title,
  generations,
}: {
  title: string;
  generations: Generation[];
}) {
  const outputs = generations
    .flatMap((generation) => generation.outputs)
    .filter((output) => output.mediaType === "image" || output.mediaType === "video")
    .slice(0, 8);

  return (
    <section className="home-recent-creations" aria-label={title}>
      <h2>{title}</h2>
      {outputs.length > 0 ? (
        <div className="home-continue-cards">
          {outputs.map((output) => (
            <Link className="home-continue-card" to="/library" key={output.id}>
              {output.mediaType === "image" ? (
                <img src={output.url} alt="" />
              ) : (
                <video src={output.url} muted playsInline preload="metadata" />
              )}
              <span className="home-continue-text">
                <small>{output.mediaType === "image" ? "Image" : "Video"}</small>
                <strong>View in Library</strong>
              </span>
            </Link>
          ))}
        </div>
      ) : (
        <p className="app-page-description">Your recent creations will appear here.</p>
      )}
    </section>
  );
}

function ShortcutsSection({ title }: { title: string }) {
  return (
    <section className="home-shortcuts-section" aria-label={title}>
      <h2>{title}</h2>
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
