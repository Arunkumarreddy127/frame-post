import { useCallback, useEffect, useState } from "react";
import { useConfirm } from "../ConfirmDialog";
import { LibraryPicker } from "../library/LibraryPicker";
import {
  draftShotList,
  errorMessage,
  generateClip,
  generateFrame,
  getClipPlan,
  getShotList,
  listAssets,
  saveShotList,
  setFrame,
  type Asset,
  type Clip,
  type ClipPlan,
  type ShotList,
  type Plan,
} from "../../creativeApi";
import { saveFile } from "../../generationApi";
import { creditsLabel } from "./CastPanel";
import { FeedbackPanel } from "./FeedbackPanel";

const SECONDS = [3, 4, 5, 6, 7, 8, 10, 12, 15];

type ClipBoardProps = {
  pageId: string;
  productionId: string;
  /** Called after a generation starts, so the production's items can be reloaded. */
  onGenerated: () => void;
};

/** Answers, shot list and clip generation of a production made from a format. */
export function ClipBoard({ pageId, productionId, onGenerated }: ClipBoardProps) {
  const [shotList, setShotList] = useState<ShotList | null>(null);
  const [clips, setClips] = useState<Clip[]>([]);
  const [assets, setAssets] = useState<Asset[]>([]);
  const [plan, setPlan] = useState<Plan | null>(null);
  const [busy, setBusy] = useState("");
  const [error, setError] = useState("");
  const [frameFor, setFrameFor] = useState<number | null>(null);
  const { confirm, dialog } = useConfirm();

  const show = useCallback((next: ShotList) => {
    setShotList(next);
    setClips(next.creative?.clips ?? []);
  }, []);

  const refreshPlan = useCallback(
    async () => setPlan(await getClipPlan(pageId, productionId)),
    [pageId, productionId],
  );

  useEffect(() => {
    let active = true;
    getShotList(pageId, productionId)
      .then(async (next) => {
        if (!active || !next.creative) return;
        show(next);
        const [nextAssets, nextPlan] = await Promise.all([
          listAssets(pageId),
          getClipPlan(pageId, productionId),
        ]);
        if (!active) return;
        setAssets(
          nextAssets.filter(
            (asset) =>
              asset.type !== "STYLE" &&
              (asset.scope === "PAGE" || asset.scopeId === productionId),
          ),
        );
        setPlan(nextPlan);
      })
      .catch((caught) => active && setError(errorMessage(caught)));
    return () => {
      active = false;
    };
  }, [pageId, productionId, show]);

  const processing = plan?.clips.some(
    (clip) => clip.status === "PROCESSING" || clip.frameStatus === "PROCESSING",
  );
  useEffect(() => {
    if (!processing) return;
    const timer = window.setTimeout(() => {
      getClipPlan(pageId, productionId)
        .then((next) => {
          setPlan(next);
          if (!next.clips.some((clip) => clip.status === "PROCESSING")) onGenerated();
        })
        .catch((caught) => setError(errorMessage(caught)));
    }, 4000);
    return () => window.clearTimeout(timer);
  }, [processing, plan, pageId, productionId, onGenerated]);

  const creative = shotList?.creative;
  if (!creative) {
    return error ? (
      <p className="error" role="alert">
        {error}
      </p>
    ) : null;
  }

  const dirty = JSON.stringify(clips) !== JSON.stringify(creative.clips);
  const firstFrame = creative.format.videoMode === "FIRST_FRAME";
  const pending = (plan?.clips ?? []).filter(
    (clip) => clip.status !== "PROCESSING" && clip.status !== "COMPLETED",
  );
  const ready = pending.filter((clip) => clip.problems.length === 0);
  const total = ready.some((clip) => clip.credits === null)
    ? null
    : ready.reduce((sum, clip) => sum + (clip.credits ?? 0), 0);

  async function run(name: string, action: () => Promise<void>) {
    setBusy(name);
    setError("");
    try {
      await action();
    } catch (caught) {
      setError(errorMessage(caught));
    } finally {
      setBusy("");
    }
  }

  const apply = (name: string, action: () => Promise<ShotList>) =>
    run(name, async () => {
      show(await action());
      await refreshPlan();
    });

  const edit = (index: number, change: Partial<Clip>) =>
    setClips((current) =>
      current.map((clip, position) =>
        position === index ? { ...clip, ...change } : clip,
      ),
    );

  async function draft() {
    if (
      clips.length > 0 &&
      !(await confirm({
        title: "Draft a new shot list?",
        message: "It replaces the current clips. Generated videos stay in the library.",
        confirmLabel: "Draft again",
      }))
    ) {
      return;
    }
    await apply("draft", () => draftShotList(pageId, productionId, creative!.version));
  }

  async function generate(selected: ClipPlan[]) {
    if (!plan) return;
    const known = selected.every((clip) => clip.credits !== null);
    const credits = known
      ? selected.reduce((sum, clip) => sum + (clip.credits ?? 0), 0)
      : null;
    const accepted = await confirm({
      title: `Generate ${selected.length} clip${selected.length === 1 ? "" : "s"}?`,
      message:
        credits === null
          ? "The price is not known in advance. Credits are charged for each clip."
          : `About ${credits} credits will be charged.`,
      confirmLabel: "Generate",
    });
    if (!accepted) return;
    await run("generate", async () => {
      let version = plan.version;
      try {
        for (const clip of selected) {
          const next = await generateClip(
            pageId,
            productionId,
            clip.order,
            version,
            clip.prompt,
          );
          version = next.creative!.version;
          show(next);
        }
      } finally {
        await refreshPlan();
        onGenerated();
      }
    });
  }

  async function makeFrame(clip: ClipPlan) {
    if (!plan || !clip.framePrompt) return;
    const accepted = await confirm({
      title: `Create the first frame of clip ${clip.order}?`,
      message:
        clip.frameCredits === null
          ? "The price is not known in advance."
          : `About ${clip.frameCredits} credits will be charged.`,
      confirmLabel: "Create frame",
    });
    if (!accepted) return;
    await apply(`frame-${clip.order}`, () =>
      generateFrame(pageId, productionId, clip.order, plan.version, clip.framePrompt!),
    );
    onGenerated();
  }

  function download() {
    void run("download", async () => {
      for (const clip of plan?.clips ?? []) {
        if (clip.status === "COMPLETED" && clip.videoKey) {
          const extension = clip.videoKey.split(".").pop() ?? "mp4";
          await saveFile(
            clip.videoKey,
            `clip-${String(clip.order).padStart(2, "0")}.${extension}`,
          );
        }
      }
    });
  }

  return (
    <section className="panel creative-panel" aria-label="Shot list">
      <div className="creative-header">
        <div>
          <h2>Shot list</h2>
          <p className="creative-muted">Format version {creative.formatVersion || "draft"}</p>
        </div>
        <div className="creative-actions">
          <button
            type="button"
            className="secondary-button small-button"
            disabled={Boolean(busy)}
            onClick={() => void draft()}
          >
            {busy === "draft"
              ? "Drafting..."
              : clips.length
                ? "Draft again"
                : "Draft shot list"}
          </button>
          {plan?.clips.some((clip) => clip.status === "COMPLETED") && (
            <button
              type="button"
              className="secondary-button small-button"
              disabled={Boolean(busy)}
              onClick={download}
            >
              Download clips in order
            </button>
          )}
        </div>
      </div>

      {shotList.answers.length > 0 && (
        <dl className="creative-summary">
          {shotList.answers.map((answer) => (
            <div key={answer.question}>
              <dt>{answer.question}</dt>
              <dd>{answer.answer}</dd>
            </div>
          ))}
        </dl>
      )}

      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}

      {clips.map((clip, index) => {
        const planned = dirty ? undefined : plan?.clips.find((item) => item.order === clip.order);
        return (
          <article className="creative-card creative-form" key={clip.id || index}>
            <div className="creative-header">
              <h3>Clip {index + 1}</h3>
              <button
                type="button"
                className="secondary-button small-button"
                onClick={() =>
                  setClips(
                    clips
                      .filter((_, position) => position !== index)
                      .map((item, position) => ({ ...item, order: position + 1 })),
                  )
                }
              >
                Remove
              </button>
            </div>
            <label>
              <span>Action</span>
              <textarea
                rows={3}
                maxLength={2000}
                value={clip.action}
                onChange={(event) => edit(index, { action: event.target.value })}
              />
            </label>
            <div className="creative-row">
              <label>
                <span>Camera</span>
                <input
                  maxLength={500}
                  value={clip.camera}
                  onChange={(event) => edit(index, { camera: event.target.value })}
                />
              </label>
              <label>
                <span>Seconds</span>
                <select
                  value={clip.seconds}
                  onChange={(event) =>
                    edit(index, { seconds: Number(event.target.value) })
                  }
                >
                  {SECONDS.map((value) => (
                    <option key={value}>{value}</option>
                  ))}
                </select>
              </label>
            </div>
            <div className="creative-chips" role="group" aria-label="Cast and location">
              {assets.map((asset) => (
                <label className="creative-check" key={asset.id}>
                  <input
                    type="checkbox"
                    checked={clip.assetIds.includes(asset.id)}
                    onChange={(event) =>
                      edit(index, {
                        assetIds: event.target.checked
                          ? [...clip.assetIds, asset.id]
                          : clip.assetIds.filter((id) => id !== asset.id),
                      })
                    }
                  />
                  {asset.name}
                </label>
              ))}
            </div>
            <details>
              <summary>Prompt</summary>
              <textarea
                rows={8}
                maxLength={7000}
                aria-label={`Prompt for clip ${index + 1}`}
                value={clip.prompt ?? planned?.prompt ?? ""}
                placeholder="Save the shot list to see the prompt"
                onChange={(event) => edit(index, { prompt: event.target.value || null })}
              />
              {clip.prompt !== null && (
                <button
                  type="button"
                  className="secondary-button small-button"
                  onClick={() => edit(index, { prompt: null })}
                >
                  Use the assembled prompt
                </button>
              )}
            </details>

            {planned && firstFrame && (
              <div className="creative-frame">
                {planned.frameUrl ? (
                  <img src={planned.frameUrl} alt={`First frame of clip ${planned.order}`} />
                ) : (
                  <span className="status">
                    {planned.frameStatus === "PROCESSING"
                      ? "Creating frame..."
                      : planned.frameStatus === "FAILED"
                        ? "Frame failed"
                        : "No first frame"}
                  </span>
                )}
                <button
                  type="button"
                  className="secondary-button small-button"
                  disabled={Boolean(busy) || planned.frameStatus === "PROCESSING"}
                  onClick={() => void makeFrame(planned)}
                >
                  {planned.frameUrl ? "Create again" : "Create frame"}
                  {creditsLabel(planned.frameCredits)}
                </button>
                <button
                  type="button"
                  className="secondary-button small-button"
                  disabled={Boolean(busy)}
                  onClick={() => setFrameFor(planned.order)}
                >
                  Choose from Library
                </button>
              </div>
            )}

            {planned && (
              <div className="creative-clip-status">
                {planned.videoUrl && (
                  <video src={planned.videoUrl} controls preload="metadata" playsInline />
                )}
                {planned.status && (
                  <span className="status" role="status">
                    {planned.status === "PROCESSING"
                      ? "Generating..."
                      : planned.status === "FAILED"
                        ? (planned.error ?? "Generation failed")
                        : planned.status.toLowerCase()}
                  </span>
                )}
                {planned.problems.map((problem) => (
                  <span className="error" key={problem}>
                    {problem}
                  </span>
                ))}
                {planned.problems.length === 0 && planned.status !== "PROCESSING" && (
                  <button
                    type="button"
                    className="secondary-button small-button"
                    disabled={Boolean(busy)}
                    onClick={() => void generate([planned])}
                  >
                    {planned.status === "COMPLETED" ? "Regenerate" : "Generate clip"}
                    {creditsLabel(planned.credits)}
                  </button>
                )}
              </div>
            )}
          </article>
        );
      })}

      <div className="creative-actions">
        <button
          type="button"
          className="secondary-button"
          disabled={clips.length >= 12}
          onClick={() =>
            setClips([
              ...clips,
              {
                id: "",
                order: clips.length + 1,
                action: "",
                camera: "",
                assetIds: [],
                seconds: Number(creative.format.videoSettings.duration),
                prompt: null,
                generationId: null,
                frameGenerationId: null,
              },
            ])
          }
        >
          Add clip
        </button>
        {dirty ? (
          <button
            type="button"
            className="primary-button"
            disabled={Boolean(busy) || clips.some((clip) => !clip.action.trim())}
            onClick={() =>
              void apply("save", () =>
                saveShotList(pageId, productionId, creative.version, clips),
              )
            }
          >
            {busy === "save" ? "Saving..." : "Save shot list"}
          </button>
        ) : (
          ready.length > 0 && (
            <button
              type="button"
              className="primary-button"
              disabled={Boolean(busy)}
              onClick={() => void generate(ready)}
            >
              {busy === "generate"
                ? "Starting..."
                : `Generate ${ready.length} clip${ready.length === 1 ? "" : "s"}${creditsLabel(total)}`}
            </button>
          )
        )}
      </div>

      {clips.length > 0 && <FeedbackPanel pageId={pageId} clips={creative.clips} />}

      {frameFor !== null && (
        <LibraryPicker
          pageId={pageId}
          accept={[]}
          mediaTypes={["image"]}
          limit={1}
          onClose={() => setFrameFor(null)}
          onSelect={([item]) => {
            const order = frameFor;
            setFrameFor(null);
            if (item) {
              void apply(`frame-${order}`, () =>
                setFrame(pageId, productionId, order, creative.version, item.generationId),
              );
            }
          }}
        />
      )}
      {dialog}
    </section>
  );
}
