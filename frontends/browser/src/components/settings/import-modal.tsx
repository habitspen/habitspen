"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { Sheet } from "@/components/hp";
import { activityWhen } from "@/lib/activity";
import {
  ASK_MS,
  cancelImport,
  followImport,
  forgetImport,
  importQueries,
  isUnfinished,
  leaveImport,
  outcomeWords,
  sendImport,
  setImportDialogOpen,
  useImportRun,
} from "@/lib/import-run";
import {
  HABITS_CSV_TEMPLATE,
  type ImportMode,
  type ImportPreview,
  JOURNAL_CSV_TEMPLATE,
  parseImportFile,
} from "@/lib/importers";

function downloadTextFile(filename: string, text: string): void {
  const blob = new Blob(["\uFEFF" + text], { type: "text/csv;charset=utf-8" });
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  a.click();
  URL.revokeObjectURL(url);
}

const PROGRESS = {
  sending: "Sending your file… Keep this page open.",
  checking: "The connection was lost. Checking whether your file arrived…",
  waiting: "Your import is waiting for its turn. You can close this page.",
  running: "Importing… You can close this page and keep using Habits Pen.",
  saving: "Almost done…",
} as const;

const noteStyle = { margin: 0, fontSize: 14, fontWeight: 600 } as const;
const problemStyle = { ...noteStyle, color: "var(--hp-error)" } as const;

/** Where an import stands, until it is over (lib/import-run.ts). */
function Progress({
  step,
  replaces,
  unreachable,
  onCancel,
  onClose,
}: {
  step: keyof typeof PROGRESS;
  replaces: boolean;
  unreachable: boolean;
  /** Undefined: it can't be cancelled (any more). */
  onCancel?: () => Promise<string | null>;
  onClose: () => void;
}) {
  const [cancelling, setCancelling] = useState(false);
  const [note, setNote] = useState<string | null>(null);
  const onServer = step !== "sending" && step !== "checking";
  return (
    <div className="hp-scard" style={{ display: "grid", gap: 12 }}>
      <div style={{ display: "flex", gap: 12, alignItems: "center" }}>
        <span className="hp-import-spinner" aria-hidden="true" />
        <p
          role="status"
          style={{ margin: 0, fontSize: 15, fontWeight: 600, lineHeight: 1.4 }}
        >
          {PROGRESS[step]}
        </p>
      </div>
      {replaces && step === "running" && (
        <p className="hp-muted" style={{ margin: 0, fontSize: 14 }}>
          Changes you make until it&rsquo;s done are replaced too.
        </p>
      )}
      {unreachable && (
        <p className="hp-muted" style={{ margin: 0, fontSize: 14 }}>
          Can&rsquo;t reach the server right now. The import goes on without
          this page.
        </p>
      )}
      {note && (
        <p role="alert" style={noteStyle}>
          {note}
        </p>
      )}
      {onServer && (
        <div style={{ display: "flex", gap: 10, justifyContent: "flex-end" }}>
          {onCancel && (
            <button
              type="button"
              className="hp-abtn hp-abtn--out hp-press"
              disabled={cancelling}
              onClick={() => {
                setCancelling(true);
                setNote(null);
                void onCancel()
                  .then(setNote)
                  .finally(() => setCancelling(false));
              }}
            >
              {cancelling ? "Cancelling…" : "Cancel import"}
            </button>
          )}
          <button
            type="button"
            className="hp-abtn hp-abtn--fill hp-press"
            onClick={onClose}
          >
            Close
          </button>
        </div>
      )}
    </div>
  );
}

export function ImportModal({
  open,
  onClose,
}: {
  open: boolean;
  onClose: () => void;
}) {
  const client = useQueryClient();
  const inputRef = useRef<HTMLInputElement>(null);

  const [preview, setPreview] = useState<ImportPreview | null>(null);
  const [mode, setMode] = useState<ImportMode>("merge");
  const [confirmReplace, setConfirmReplace] = useState(false);
  const [fileError, setFileError] = useState<string | null>(null);

  // What this tab sends or follows, and otherwise the account's newest import,
  // from whichever device.
  const run = useImportRun();
  const following = run.phase === "following";
  const followed = useQuery({
    ...importQueries.one(run.id ?? "none"),
    enabled: open && following,
    refetchInterval: (query) =>
      isUnfinished(query.state.data) ? ASK_MS : false,
  });
  const newest = useQuery({
    ...importQueries.current(),
    enabled: open && run.phase === "idle",
  });
  const job = following ? followed.data : undefined;
  const asked = following ? followed : newest;

  useEffect(() => {
    setImportDialogOpen(open);
    return () => setImportDialogOpen(false);
  }, [open]);
  const elsewhere = newest.data;
  useEffect(() => {
    if (open && elsewhere && isUnfinished(elsewhere)) {
      followImport(client, elsewhere);
    }
  }, [client, open, elsewhere, run.phase]);

  const clearFile = () => {
    setPreview(null);
    setMode("merge");
    setConfirmReplace(false);
    setFileError(null);
  };

  const handleClose = () => {
    // The file isn't kept: the next one starts with choosing it.
    clearFile();
    leaveImport(client);
    onClose();
  };

  const chooseMode = (next: ImportMode) => {
    setMode(next);
    setConfirmReplace(false);
    forgetImport();
  };

  const handleFile = async (file: File | undefined) => {
    if (!file) return;
    setFileError(null);
    setConfirmReplace(false);
    forgetImport();
    try {
      const parsed = await parseImportFile(file);
      setPreview(parsed);
    } catch (e) {
      setPreview(null);
      setFileError(
        e instanceof Error ? e.message : "Could not read this file.",
      );
    }
  };

  const runImport = () => {
    if (!preview) return;
    if (mode === "replace" && !confirmReplace) {
      setConfirmReplace(true);
      return;
    }
    setConfirmReplace(false);
    void sendImport(client, { mode, ...preview.payload });
  };

  const cancel = async (id: string): Promise<string | null> => {
    try {
      const after = await cancelImport(client, id);
      return after.state === "saving"
        ? "Too late to cancel: your import is already being saved."
        : null;
    } catch (e) {
      return e instanceof Error ? e.message : "Couldn't cancel the import.";
    }
  };

  const step =
    run.phase === "sending" || run.phase === "checking"
      ? run.phase
      : job?.state === "waiting" ||
          job?.state === "running" ||
          job?.state === "saving"
        ? job.state
        : null;
  const done = job?.state === "done" ? job : null;
  const problem =
    fileError ??
    run.problem ??
    (job?.state === "failed" ? outcomeWords(job) : null);
  const last =
    run.phase === "idle" && !problem && elsewhere && !isUnfinished(elsewhere)
      ? elsewhere
      : null;

  return (
    <Sheet open={open} onClose={handleClose} label="Import data">
      <div style={{ display: "grid", gap: 16 }}>
        <div>
          <h2 className="hp-h2" style={{ margin: 0 }}>
            Import data
          </h2>
          {!step && !done && (
            <p className="hp-muted" style={{ margin: "6px 0 0", fontSize: 15 }}>
              Import a Habits Pen JSON backup, a CSV spreadsheet, or a Loop
              Habit Tracker export (.csv or .zip).
            </p>
          )}
        </div>

        <input
          ref={inputRef}
          type="file"
          accept=".json,.csv,.zip,application/json,text/csv,application/zip"
          style={{ display: "none" }}
          onChange={(e) => {
            void handleFile(e.target.files?.[0]);
            e.target.value = "";
          }}
        />

        {step && (
          <Progress
            key={run.id}
            step={step}
            replaces={job?.mode === "replace"}
            unreachable={
              following && (asked.isError || asked.fetchStatus === "paused")
            }
            onCancel={
              job && (step === "waiting" || step === "running")
                ? () => cancel(job.id)
                : undefined
            }
            onClose={handleClose}
          />
        )}

        {done && (
          <div className="hp-scard" style={{ display: "grid", gap: 12 }}>
            <p
              role="status"
              style={{
                margin: 0,
                fontSize: 15,
                fontWeight: 600,
                lineHeight: 1.4,
              }}
            >
              {outcomeWords(done)}
            </p>
            <div
              style={{
                display: "flex",
                gap: 10,
                flexWrap: "wrap",
                justifyContent: "flex-end",
              }}
            >
              <button
                type="button"
                className="hp-abtn hp-abtn--out hp-press"
                onClick={() => {
                  clearFile();
                  forgetImport();
                }}
              >
                Import another file
              </button>
              <button
                type="button"
                className="hp-abtn hp-abtn--fill hp-press"
                onClick={handleClose}
              >
                Done
              </button>
            </div>
          </div>
        )}

        {!step && !done && (
          <>
            <div style={{ display: "flex", gap: 10, flexWrap: "wrap" }}>
              <button
                type="button"
                className="hp-abtn hp-abtn--out hp-press"
                onClick={() => inputRef.current?.click()}
              >
                {preview ? "Choose a different file" : "Choose file"}
              </button>
              <button
                type="button"
                className="hp-abtn hp-abtn--out hp-press"
                onClick={() =>
                  downloadTextFile(
                    "habits-pen-habits-template.csv",
                    HABITS_CSV_TEMPLATE,
                  )
                }
              >
                Habits CSV template
              </button>
              <button
                type="button"
                className="hp-abtn hp-abtn--out hp-press"
                onClick={() =>
                  downloadTextFile(
                    "habits-pen-journal-template.csv",
                    JOURNAL_CSV_TEMPLATE,
                  )
                }
              >
                Journal CSV template
              </button>
            </div>

            {problem && (
              <p role="alert" style={problemStyle}>
                {problem}
              </p>
            )}
            {job?.state === "cancelled" && !problem && (
              <p role="status" style={noteStyle}>
                {outcomeWords(job)}
              </p>
            )}
            {last && !preview && (
              <p className="hp-muted" style={{ margin: 0, fontSize: 14 }}>
                <b>
                  Last import,{" "}
                  {activityWhen(last.finished_at ?? last.created_at)}:
                </b>{" "}
                {outcomeWords(last)}
              </p>
            )}

            {preview && (
              <div className="hp-scard" style={{ display: "grid", gap: 12 }}>
                <div>
                  <strong style={{ fontSize: 15 }}>
                    {preview.sourceLabel}
                  </strong>
                  <p
                    className="hp-muted"
                    style={{ margin: "4px 0 0", fontSize: 14 }}
                  >
                    {preview.categories} routines · {preview.groups} groups ·{" "}
                    {preview.habits} habits · {preview.entries} check-ins ·{" "}
                    {preview.journals} journals · {preview.journalEntries}{" "}
                    journal entries
                  </p>
                  {preview.warnings.length > 0 && (
                    <p
                      className="hp-muted"
                      style={{ margin: "6px 0 0", fontSize: 14 }}
                    >
                      {preview.warnings.length} row(s) skipped due to missing or
                      invalid fields.
                    </p>
                  )}
                  {preview.notes.map((note) => (
                    <p
                      key={note}
                      className="hp-muted"
                      style={{ margin: "6px 0 0", fontSize: 14 }}
                    >
                      {note}
                    </p>
                  ))}
                </div>

                <div style={{ display: "grid", gap: 8 }}>
                  <label
                    style={{
                      display: "flex",
                      gap: 8,
                      alignItems: "center",
                      fontSize: 14,
                    }}
                  >
                    <input
                      type="radio"
                      name="import-mode"
                      checked={mode === "merge"}
                      onChange={() => chooseMode("merge")}
                    />
                    <span>
                      <b>Merge</b> — keep your existing data and add imported
                      items
                    </span>
                  </label>
                  <label
                    style={{
                      display: "flex",
                      gap: 8,
                      alignItems: "center",
                      fontSize: 14,
                    }}
                  >
                    <input
                      type="radio"
                      name="import-mode"
                      checked={mode === "replace"}
                      onChange={() => chooseMode("replace")}
                    />
                    <span>
                      <b>Replace all</b> — erase current data and restore from
                      this file
                    </span>
                  </label>
                </div>

                {confirmReplace && (
                  <p role="alert" style={problemStyle}>
                    Click &ldquo;Confirm replace &amp; import&rdquo; to
                    permanently overwrite your current habits, logs, and journal
                    entries. Changes you make until it&rsquo;s done are replaced
                    too.
                  </p>
                )}

                <div
                  style={{
                    display: "flex",
                    gap: 10,
                    justifyContent: "flex-end",
                  }}
                >
                  <button
                    type="button"
                    className="hp-abtn hp-abtn--out hp-press"
                    onClick={handleClose}
                  >
                    Cancel
                  </button>
                  <button
                    type="button"
                    className="hp-abtn hp-abtn--fill hp-press"
                    onClick={runImport}
                  >
                    {confirmReplace ? "Confirm replace & import" : "Import"}
                  </button>
                </div>
              </div>
            )}
          </>
        )}
      </div>
    </Sheet>
  );
}
