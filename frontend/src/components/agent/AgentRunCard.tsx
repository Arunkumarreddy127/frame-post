import { useState, type ReactNode } from "react";
import { Link } from "react-router-dom";
import {
  decideAction,
  decideBudget,
  answerQuestion,
  removeQueuedMessage,
  isActiveRun,
  reportProposalApplied,
} from "../../agentApi";
import type {
  AgentAction,
  AgentContextSnapshot,
  AgentRun,
  AgentRunStatus,
  InstructionFileProposal,
} from "../../types";
import { ChatMarkdown } from "../ChatMarkdown";
import { InstructionProposalCard } from "./InstructionProposalCard";
import { AssetProposalCard } from "./AssetProposalCard";
import { StyleProposalCard } from "./StyleProposalCard";

type RunProps = {
  run: AgentRun;
  pageId?: string;
  onRun: (run: AgentRun) => void;
};

type Props = RunProps & {
  currentStep: string | null;
  onContinue?: () => void;
  onApplyProposal: (proposal: InstructionFileProposal) => Promise<boolean>;
};

const STATUS_LABELS: Record<AgentRunStatus, string> = {
  QUEUED: "Starting",
  RUNNING: "Working",
  WAITING_APPROVAL: "Waiting for your approval",
  WAITING_INPUT: "Waiting for your answer",
  WAITING_GENERATION: "Generating",
  COMPLETED: "Completed",
  FAILED: "Failed",
  CANCELLED: "Stopped",
};

const ACTION_LABELS: Record<string, string> = {
  generate_image: "Image generation",
  generate_video: "Video generation",
};

/** Runs one decision at a time, so a card cannot be submitted twice. */
function useDecision(onRun: (run: AgentRun) => void) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function decide(request: () => Promise<AgentRun>) {
    setBusy(true);
    setError("");
    try {
      onRun(await request());
      return true;
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to complete the request",
      );
      return false;
    } finally {
      setBusy(false);
    }
  }

  return { busy, error, decide };
}

export function AgentRunCard({
  run,
  pageId,
  currentStep,
  onRun,
  onContinue,
  onApplyProposal,
}: Props) {
  const active = isActiveRun(run);
  const queue = useDecision(onRun);
  const empty =
    !active &&
    run.actions.length === 0 &&
    run.plan.length === 0 &&
    run.activity.length === 0 &&
    run.proposals.length === 0 &&
    !run.limitReached &&
    run.status === "COMPLETED";
  if (empty) {
    return run.context ? <ContextUsed context={run.context} /> : null;
  }

  return (
    <article className="chat-message assistant agent-run" aria-label="Agent task">
      <div className="chat-message-header">
        <span className="chat-message-role">agent</span>
        <span
          className={`agent-status agent-status-${run.status.toLowerCase()}`}
          role="status"
        >
          {STATUS_LABELS[run.status]}
        </span>
      </div>

      {(run.activity.length > 0 || (active && currentStep)) && (
        <details className="agent-steps" open={active}>
          <summary>Steps</summary>
          <ol>
            {run.activity.map((step, index) => (
              <li key={index}>{step}</li>
            ))}
            {active && currentStep && (
              <li className="agent-step-current">{currentStep}…</li>
            )}
          </ol>
        </details>
      )}

      {run.plan.length > 0 && (
        <ul className="agent-checklist" aria-label="Task checklist">
          {run.plan.map((item, index) => (
            <li key={index} className={`agent-plan-${item.status}`}>
              <input
                type="checkbox"
                checked={item.status === "done"}
                readOnly
                tabIndex={-1}
                aria-label={item.status.replace("_", " ")}
              />
              <span>{item.text}</span>
            </li>
          ))}
        </ul>
      )}

      {run.context && <ContextUsed context={run.context} />}

      {active && run.replyText && (
        <ChatMarkdown content={run.replyText} copyable={false} />
      )}

      {run.budgetRequest && active && (
        <BudgetCard
          key={run.budgetRequest.callId}
          run={run}
          onRun={onRun}
        />
      )}
      {run.budget && (
        <p className="agent-budget-summary">
          Budget: {run.budget.committed.toLocaleString()} of{" "}
          {run.budget.maxCredits.toLocaleString()} credits used ·{" "}
          {Math.max(
            0,
            run.budget.maxCredits - run.budget.committed,
          ).toLocaleString()}{" "}
          remaining
          {run.budget.committed > run.budget.maxCredits && " (over budget)"}
        </p>
      )}

      {run.actions.map((action) => (
        <ActionCard
          key={action.id}
          action={action}
          run={run}
          pageId={pageId}
          onRun={onRun}
        />
      ))}

      {run.question && active && (
        <QuestionCard key={run.question.callId} run={run} onRun={onRun} />
      )}

      {run.proposals.map((proposal) =>
        proposal.kind === "asset" ? (
          pageId && (
            <AssetProposalCard
              key={proposal.callId}
              proposal={proposal}
              pageId={pageId}
              onApplied={() => reportProposalApplied(run.id, proposal.callId)}
            />
          )
        ) : proposal.kind === "style" ? (
          pageId && (
            <StyleProposalCard
              key={proposal.callId}
              proposal={proposal}
              pageId={pageId}
              onApplied={() => reportProposalApplied(run.id, proposal.callId)}
            />
          )
        ) : (
          <InstructionProposalCard
            key={proposal.callId}
            proposal={proposal as unknown as InstructionFileProposal}
            onApply={async (file) => {
              const applied = await onApplyProposal(file);
              if (applied) reportProposalApplied(run.id, proposal.callId);
              return applied;
            }}
          />
        ),
      )}

      {active && (run.steering.length > 0 || run.queued.length > 0) && (
        <ul className="agent-follow-ups" aria-label="Waiting messages">
          {run.steering.map((message) => (
            <li key={message.id}>
              <span className="agent-follow-up-kind">Next step</span>
              <span>{message.content}</span>
            </li>
          ))}
          {run.queued.map((message) => (
            <li key={message.id}>
              <span className="agent-follow-up-kind">Queued</span>
              <span>{message.content}</span>
              <button
                type="button"
                className="secondary-button small-button"
                disabled={queue.busy}
                onClick={() =>
                  void queue.decide(() =>
                    removeQueuedMessage(run.id, message.id),
                  )
                }
              >
                Remove
              </button>
            </li>
          ))}
        </ul>
      )}
      {queue.error && <CardError>{queue.error}</CardError>}

      {run.status === "FAILED" && run.error && <CardError>{run.error}</CardError>}
      {onContinue && (run.limitReached || run.status === "FAILED") && (
        <div className="agent-card-actions">
          <button
            type="button"
            className="secondary-button small-button"
            onClick={onContinue}
          >
            Continue
          </button>
        </div>
      )}
    </article>
  );
}

const CONTEXT_LABELS: Record<string, string> = {
  application: "Agent rules",
  page: "Page",
  instructions: "Instruction files",
  style: "Page style",
  production: "Production",
  assets: "Assets",
  manifest: "Other productions and assets",
  run_state: "This task",
};

function ContextUsed({ context }: { context: AgentContextSnapshot }) {
  return (
    <details className="agent-steps">
      <summary>Context used</summary>
      <ul>
        {context.blocks.map((block) => (
          <li key={block.name}>
            {CONTEXT_LABELS[block.name] ?? block.name} ·{" "}
            {block.tokens.toLocaleString()} tokens
          </li>
        ))}
      </ul>
      {context.dropped.length > 0 && (
        <p>Left out to fit the budget: {context.dropped.join(", ")}</p>
      )}
    </details>
  );
}

function CardError({ children }: { children: ReactNode }) {
  return (
    <p className="error" role="alert">
      {children}
    </p>
  );
}

/** The editable values of a paid call. Video settings sit under {@code inputs}. */
function editableValues(action: AgentAction): Array<[string, string]> {
  const source =
    action.toolName === "generate_video"
      ? ((action.params.inputs ?? {}) as Record<string, unknown>)
      : Object.fromEntries(
          ["prompt", "model", "size", "quality", "count"]
            .filter((key) => action.params[key] !== undefined)
            .map((key) => [key, action.params[key]]),
        );
  return Object.entries(source).map(([key, value]) => [key, String(value)]);
}

function editedParams(
  action: AgentAction,
  values: Record<string, string>,
): Record<string, unknown> {
  if (action.toolName === "generate_video") return { inputs: values };
  return values.count === undefined
    ? values
    : { ...values, count: Number(values.count) };
}

function referenceCount(action: AgentAction) {
  const refs = (action.params.input_refs ??
    action.params.file_inputs ??
    []) as object;
  const assetImages = (action.params.asset_images ?? []) as string[];
  return Object.keys(refs).length + assetImages.length;
}

function ActionCard({
  action,
  run,
  pageId,
  onRun,
}: RunProps & { action: AgentAction }) {
  const { busy, error, decide } = useDecision(onRun);
  const [editing, setEditing] = useState<Record<string, string> | null>(null);
  const [rejecting, setRejecting] = useState(false);
  const [instructions, setInstructions] = useState("");
  const pending =
    action.status === "PENDING" && !action.approved && isActiveRun(run);
  const title = ACTION_LABELS[action.toolName] ?? action.toolName;
  const values = editableValues(action);
  const references = referenceCount(action);
  const credits = action.actualCredits ?? action.estimatedCredits;

  return (
    <section className="agent-card" aria-label={title}>
      <header>
        <strong>{title}</strong>
        {action.toolName === "generate_video" && (
          <span>{action.workflowKey}</span>
        )}
        <span className={`agent-status agent-status-${action.status.toLowerCase()}`}>
          {pending ? "Needs approval" : action.status.toLowerCase()}
        </span>
      </header>

      {editing ? (
        <form
          className="agent-edit"
          onSubmit={(event) => {
            event.preventDefault();
            void decide(() =>
              decideAction(run.id, action.id, "edit", {
                params: editedParams(action, editing),
              }),
            ).then((saved) => saved && setEditing(null));
          }}
        >
          {Object.entries(editing).map(([key, value]) => (
            <label key={key}>
              <span>{key}</span>
              {key === "prompt" ? (
                <textarea
                  rows={4}
                  value={value}
                  onChange={(event) =>
                    setEditing({ ...editing, [key]: event.target.value })
                  }
                />
              ) : (
                <input
                  value={value}
                  onChange={(event) =>
                    setEditing({ ...editing, [key]: event.target.value })
                  }
                />
              )}
            </label>
          ))}
          <div className="agent-card-actions">
            <button
              type="submit"
              className="secondary-button small-button"
              disabled={busy}
            >
              Save changes
            </button>
            <button
              type="button"
              className="secondary-button small-button"
              disabled={busy}
              onClick={() => setEditing(null)}
            >
              Cancel
            </button>
          </div>
        </form>
      ) : (
        <dl className="agent-params">
          {values.map(([key, value]) => (
            <div key={key}>
              <dt>{key}</dt>
              <dd>{value}</dd>
            </div>
          ))}
          {typeof action.params.final_prompt === "string" && (
            <div>
              <dt>final prompt</dt>
              <dd style={{ whiteSpace: "pre-wrap" }}>{action.params.final_prompt}</dd>
            </div>
          )}
          {references > 0 && (
            <div>
              <dt>reference files</dt>
              <dd>{references}</dd>
            </div>
          )}
        </dl>
      )}

      <p className="agent-cost">
        {credits === null
          ? "Cost unknown until it finishes"
          : `${action.actualCredits === null ? "Estimated " : ""}${credits.toLocaleString()} credits`}
        {pending && ` · Balance ${run.balanceCredits.toLocaleString()}`}
      </p>

      {action.error && <CardError>{action.error}</CardError>}

      {pending && !editing && (
        <>
          {rejecting && (
            <label className="agent-field">
              <span>Tell the agent what to change (optional)</span>
              <textarea
                rows={2}
                value={instructions}
                onChange={(event) => setInstructions(event.target.value)}
              />
            </label>
          )}
          <div className="agent-card-actions">
            <button
              type="button"
              className="primary-button small-button"
              disabled={busy}
              onClick={() =>
                void decide(() => decideAction(run.id, action.id, "approve"))
              }
            >
              Approve
            </button>
            <button
              type="button"
              className="secondary-button small-button"
              disabled={busy}
              onClick={() => setEditing(Object.fromEntries(values))}
            >
              Edit
            </button>
            <button
              type="button"
              className="secondary-button small-button danger-button"
              disabled={busy}
              onClick={() =>
                rejecting
                  ? void decide(() =>
                      decideAction(run.id, action.id, "reject", {
                        instructions,
                      }),
                    )
                  : setRejecting(true)
              }
            >
              {rejecting ? "Confirm reject" : "Reject"}
            </button>
          </div>
        </>
      )}
      {error && <CardError>{error}</CardError>}

      {action.generation && action.generation.outputs.length > 0 && (
        <div className="agent-results">
          {action.generation.outputs.map((output) =>
            output.contentType?.startsWith("video/") ? (
              <video key={output.key} src={output.url} controls preload="metadata" />
            ) : (
              <a key={output.key} href={output.url} target="_blank" rel="noreferrer">
                <img src={output.url} alt={output.name} loading="lazy" />
              </a>
            ),
          )}
        </div>
      )}
      {pageId && action.productionId && action.status === "SUCCEEDED" && (
        <Link to={`/pages/${pageId}/productions/${action.productionId}`}>
          Open production
        </Link>
      )}
    </section>
  );
}

function BudgetCard({ run, onRun }: Omit<RunProps, "pageId">) {
  const request = run.budgetRequest!;
  const { busy, error, decide } = useDecision(onRun);
  const [maximum, setMaximum] = useState(
    request.totalCredits === null ? "" : String(request.totalCredits),
  );
  const [instructions, setInstructions] = useState("");
  const maxCredits = Number(maximum);

  return (
    <section className="agent-card" aria-label="Budget request">
      <header>
        <strong>Budget request</strong>
        <span>Balance {run.balanceCredits.toLocaleString()}</span>
      </header>
      <ol className="agent-budget-steps">
        {request.steps.map((step, index) => (
          <li key={index}>
            <span>{step.description}</span>
            <span>
              {step.estimatedCredits === null
                ? "cost unknown"
                : `${step.estimatedCredits.toLocaleString()} credits`}
            </span>
          </li>
        ))}
      </ol>
      <label className="agent-field">
        <span>Maximum credits</span>
        <input
          type="number"
          min={1}
          step={1}
          value={maximum}
          onChange={(event) => setMaximum(event.target.value)}
        />
      </label>
      <label className="agent-field">
        <span>Changes, if you reject (optional)</span>
        <input
          value={instructions}
          onChange={(event) => setInstructions(event.target.value)}
        />
      </label>
      <div className="agent-card-actions">
        <button
          type="button"
          className="primary-button small-button"
          disabled={busy || !Number.isInteger(maxCredits) || maxCredits < 1}
          onClick={() =>
            void decide(() => decideBudget(run.id, true, maxCredits))
          }
        >
          Approve budget
        </button>
        <button
          type="button"
          className="secondary-button small-button danger-button"
          disabled={busy}
          onClick={() =>
            void decide(() =>
              decideBudget(run.id, false, undefined, instructions),
            )
          }
        >
          Reject
        </button>
      </div>
      {error && <CardError>{error}</CardError>}
    </section>
  );
}

function QuestionCard({ run, onRun }: Omit<RunProps, "pageId">) {
  const question = run.question!;
  const { busy, error, decide } = useDecision(onRun);
  const [answer, setAnswer] = useState("");
  const send = (value: string) =>
    void decide(() => answerQuestion(run.id, value));

  return (
    <section className="agent-card" aria-label="Question from the agent">
      <p>{question.text}</p>
      {question.choices && question.choices.length > 0 && (
        <div className="agent-card-actions">
          {question.choices.map((choice) => (
            <button
              key={choice}
              type="button"
              className="secondary-button small-button"
              disabled={busy}
              onClick={() => send(choice)}
            >
              {choice}
            </button>
          ))}
        </div>
      )}
      <form
        className="agent-answer"
        onSubmit={(event) => {
          event.preventDefault();
          if (answer.trim()) send(answer.trim());
        }}
      >
        <input
          aria-label="Your answer"
          placeholder="Type an answer"
          value={answer}
          onChange={(event) => setAnswer(event.target.value)}
        />
        <button
          type="submit"
          className="secondary-button small-button"
          disabled={busy || !answer.trim()}
        >
          Answer
        </button>
      </form>
      {error && <CardError>{error}</CardError>}
    </section>
  );
}
