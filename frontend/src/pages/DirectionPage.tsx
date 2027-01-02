import { FormEvent, useCallback, useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { AppShell } from "../components/AppShell";
import { CardForm } from "../components/creative/CardForm";
import { CastPanel } from "../components/creative/CastPanel";
import { FromFormatForm } from "../components/creative/FromFormatForm";
import { FormatForm } from "../components/creative/FormatForm";
import {
  draftDirection,
  errorMessage,
  getDirection,
  getFormat,
  getStyleOptions,
  lockFormat,
  type DirectionCard,
  type Format,
  type StyleCatalog,
} from "../creativeApi";
import { getCatalog } from "../generationApi";
import type { ShellRouteProps } from "../types";

const STEPS = [
  { id: "start", label: "Start" },
  { id: "card", label: "Direction card" },
  { id: "cast", label: "Cast and world" },
  { id: "test", label: "Test production" },
  { id: "lock", label: "Lock" },
] as const;

type StepId = (typeof STEPS)[number]["id"];

const MAX_SCREENSHOTS = 8;

export function DirectionPage({
  user,
  onLogout,
  pageId: routePageId,
}: ShellRouteProps & { pageId?: string }) {
  const params = useParams<{ pageId?: string }>();
  const pageId = routePageId ?? params.pageId ?? "";
  const navigate = useNavigate();

  const [step, setStep] = useState<StepId>("start");
  const [card, setCard] = useState<DirectionCard | null>(null);
  const [format, setFormat] = useState<Format | null>(null);
  const [catalog, setCatalog] = useState<StyleCatalog | null>(null);
  const [imageModels, setImageModels] = useState<string[]>([]);
  const [error, setError] = useState("");

  const load = useCallback(() => {
    return Promise.all([getDirection(pageId), getFormat(pageId), getStyleOptions()]).then(
      ([nextCard, nextFormat, nextCatalog]) => {
        setCard(nextCard);
        setFormat(nextFormat);
        setCatalog(nextCatalog);
        return nextCard;
      },
    );
  }, [pageId]);

  useEffect(() => {
    load()
      .then((loaded) => {
        if (loaded.version > 0 && (loaded.look || loaded.idea)) setStep("card");
      })
      .catch((caught) => setError(errorMessage(caught)));
    getCatalog()
      .then((generators) =>
        setImageModels([
          "qwen-image-2-1",
          ...generators.generationTypes
            .flatMap((type) => type.providers)
            .filter((provider) => provider.id === "gpt-image")
            .flatMap((provider) => provider.availableModels),
        ]),
      )
      .catch(() => undefined);
  }, [load]);

  const index = STEPS.findIndex((item) => item.id === step);
  const next = STEPS[index + 1];

  return (
    <AppShell
      user={user}
      onLogout={onLogout}
      pageTitle="Direction"
      sidebar="page"
      pageId={pageId}
      backTo={`/pages/${pageId}`}
    >
      <section className="panel creative-panel">
        <div className="creative-header">
          <div>
            <p className="eyebrow">Creative direction</p>
            <h2 className="app-page-title">Direction</h2>
            <p className="app-page-description">
              Decide how this page looks and feels once. Later posts only need an idea.
            </p>
          </div>
          <Link to={`/pages/${pageId}`} className="secondary-button small-button">
            Skip for now
          </Link>
        </div>
        <nav className="creative-steps" aria-label="Setup steps">
          {STEPS.map((item, position) => (
            <button
              type="button"
              key={item.id}
              className={item.id === step ? "active" : ""}
              aria-current={item.id === step ? "step" : undefined}
              onClick={() => {
                setStep(item.id);
                void load().catch((caught) => setError(errorMessage(caught)));
              }}
            >
              <span>{position + 1}</span>
              {item.label}
            </button>
          ))}
        </nav>

        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}

        {!card || !format || !catalog ? (
          !error && <p className="status">Loading direction...</p>
        ) : step === "start" ? (
          <StartStep
            pageId={pageId}
            card={card}
            onDrafted={() => {
              void load().then(() => setStep("card"));
            }}
          />
        ) : step === "card" ? (
          <CardForm pageId={pageId} card={card} catalog={catalog} onSaved={setCard} />
        ) : step === "cast" ? (
          <div className="creative-stack">
            <p className="status">
              These are also in the <Link to={`/pages/${pageId}/assets`}>Assets</Link> tab.
            </p>
            <CastPanel pageId={pageId} />
          </div>
        ) : step === "test" ? (
          <div className="creative-stack">
            <FormatForm
              key={format.lockVersion ?? "new"}
              pageId={pageId}
              format={format}
              imageModels={imageModels}
              onSaved={setFormat}
            />
            {format.storyPattern && (
              <div className="creative-card">
                <h3>Try a production</h3>
                <p className="status">
                  Generate it from the production page, then report anything that looks wrong.
                </p>
                <FromFormatForm
                  pageId={pageId}
                  format={format}
                  onCreated={(productionId) =>
                    navigate(`/pages/${pageId}/productions/${productionId}`)
                  }
                />
              </div>
            )}
          </div>
        ) : (
          <LockStep pageId={pageId} card={card} format={format} onLocked={setFormat} />
        )}

        {card && next && step !== "start" && (
          <div className="creative-actions">
            <button type="button" className="primary-button" onClick={() => setStep(next.id)}>
              Next: {next.label}
            </button>
          </div>
        )}
      </section>
    </AppShell>
  );
}

function StartStep({
  pageId,
  card,
  onDrafted,
}: {
  pageId: string;
  card: DirectionCard;
  onDrafted: () => void;
}) {
  const [description, setDescription] = useState(card.idea);
  const [screenshots, setScreenshots] = useState<File[]>([]);
  const [drafting, setDrafting] = useState(false);
  const [error, setError] = useState("");

  async function submit(event: FormEvent) {
    event.preventDefault();
    setDrafting(true);
    setError("");
    try {
      await draftDirection(pageId, { description: description.trim(), screenshots });
      onDrafted();
    } catch (caught) {
      setError(errorMessage(caught));
    } finally {
      setDrafting(false);
    }
  }

  return (
    <form className="creative-form" onSubmit={submit}>
      <label>
        <span>Describe your idea</span>
        <textarea
          rows={5}
          maxLength={2000}
          value={description}
          placeholder="e.g. Short funny videos about a cat who runs a tiny bakery"
          onChange={(event) => setDescription(event.target.value)}
        />
      </label>
      <label>
        <span>Screenshots of content you like (optional, up to {MAX_SCREENSHOTS})</span>
        <input
          type="file"
          multiple
          accept="image/png,image/jpeg,image/webp"
          onChange={(event) =>
            setScreenshots(Array.from(event.target.files ?? []).slice(0, MAX_SCREENSHOTS))
          }
        />
      </label>
      <p className="status">
        Screenshots are only used to draft the style and pattern. Characters are
        invented for you, not copied. Drafting is charged like a chat message.
      </p>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <div className="creative-actions">
        <button
          type="submit"
          className="primary-button"
          disabled={drafting || (!description.trim() && screenshots.length === 0)}
        >
          {drafting ? "Drafting..." : "Draft my direction"}
        </button>
      </div>
    </form>
  );
}

function LockStep({
  pageId,
  card,
  format,
  onLocked,
}: {
  pageId: string;
  card: DirectionCard;
  format: Format;
  onLocked: (format: Format) => void;
}) {
  const [locking, setLocking] = useState(false);
  const [error, setError] = useState("");
  const locked = format.status === "LOCKED";

  async function lock() {
    setLocking(true);
    setError("");
    try {
      onLocked(await lockFormat(pageId, format.lockVersion));
    } catch (caught) {
      setError(errorMessage(caught));
    } finally {
      setLocking(false);
    }
  }

  return (
    <div className="creative-stack">
      <dl className="creative-summary">
        <dt>Look</dt>
        <dd>{card.look || "Not set"}</dd>
        <dt>Motion</dt>
        <dd>{card.motion || "Not set"}</dd>
        <dt>Tone</dt>
        <dd>{card.tone || "Not set"}</dd>
        <dt>Story pattern</dt>
        <dd>{format.storyPattern || "Not set"}</dd>
        <dt>Each post</dt>
        <dd>
          {format.videoSettings.clipCount} clips of {format.videoSettings.duration}s,{" "}
          {format.videoSettings.aspectRatio}
        </dd>
      </dl>
      <p className="status" role="status">
        {locked
          ? `Version ${format.version} is locked. Editing the format creates a new draft.`
          : format.version > 0
            ? `Draft changes since version ${format.version}.`
            : "Not locked yet."}
      </p>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <div className="creative-actions">
        <button
          type="button"
          className="primary-button"
          disabled={locking || locked}
          onClick={() => void lock()}
        >
          {locking ? "Locking..." : `Lock version ${format.version + (locked ? 0 : 1)}`}
        </button>
        <Link to={`/pages/${pageId}/productions`} className="secondary-button">
          Go to productions
        </Link>
      </div>
    </div>
  );
}
