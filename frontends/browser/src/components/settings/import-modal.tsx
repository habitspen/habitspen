"use client";

import { useQueryClient } from "@tanstack/react-query";
import { useRef, useState } from "react";
import { Sheet, useToast } from "@/components/hp";
import { api } from "@/lib/api";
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

export function ImportModal({
  open,
  onClose,
}: {
  open: boolean;
  onClose: () => void;
}) {
  const client = useQueryClient();
  const showToast = useToast();
  const inputRef = useRef<HTMLInputElement>(null);

  const [preview, setPreview] = useState<ImportPreview | null>(null);
  const [mode, setMode] = useState<ImportMode>("merge");
  const [confirmReplace, setConfirmReplace] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const reset = () => {
    setPreview(null);
    setMode("merge");
    setConfirmReplace(false);
    setError(null);
    setBusy(false);
  };

  const handleClose = () => {
    if (busy) return;
    reset();
    onClose();
  };

  const handleFile = async (file: File | undefined) => {
    if (!file) return;
    setError(null);
    setConfirmReplace(false);
    try {
      const parsed = await parseImportFile(file);
      setPreview(parsed);
    } catch (e) {
      setPreview(null);
      setError(e instanceof Error ? e.message : "Could not read this file.");
    }
  };

  const runImport = async () => {
    if (!preview || busy) return;
    if (mode === "replace" && !confirmReplace) {
      setConfirmReplace(true);
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const res = await api.importData({
        mode,
        ...preview.payload,
      });
      await client.invalidateQueries();
      showToast(
        `Imported ${res.imported.habits} habits, ${res.imported.entries} entries, and ${res.imported.journal_entries} journal entries.`,
      );
      reset();
      onClose();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Import failed.");
      setBusy(false);
    }
  };

  return (
    <Sheet open={open} onClose={handleClose} label="Import data">
      <div style={{ display: "grid", gap: 16 }}>
        <div>
          <h2 className="hp-h2" style={{ margin: 0 }}>
            Import data
          </h2>
          <p className="hp-muted" style={{ margin: "6px 0 0", fontSize: 15 }}>
            Import a Habits Pen JSON backup, a CSV spreadsheet, or a Loop Habit
            Tracker export (.csv or .zip).
          </p>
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

        <div style={{ display: "flex", gap: 10, flexWrap: "wrap" }}>
          <button
            type="button"
            className="hp-abtn hp-abtn--out hp-press"
            onClick={() => inputRef.current?.click()}
            disabled={busy}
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

        {error && (
          <p
            role="alert"
            style={{
              margin: 0,
              fontSize: 14,
              fontWeight: 600,
              color: "var(--hp-del)",
            }}
          >
            {error}
          </p>
        )}

        {preview && (
          <div className="hp-scard" style={{ display: "grid", gap: 12 }}>
            <div>
              <strong style={{ fontSize: 15 }}>{preview.sourceLabel}</strong>
              <p
                className="hp-muted"
                style={{ margin: "4px 0 0", fontSize: 14 }}
              >
                {preview.categories} routines · {preview.habits} habits ·{" "}
                {preview.entries} check-ins · {preview.journals} journals ·{" "}
                {preview.journalEntries} journal entries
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
                  onChange={() => {
                    setMode("merge");
                    setConfirmReplace(false);
                  }}
                />
                <span>
                  <b>Merge</b> — keep your existing data and add imported items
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
                  onChange={() => {
                    setMode("replace");
                    setConfirmReplace(false);
                  }}
                />
                <span>
                  <b>Replace all</b> — erase current data and restore from this
                  file
                </span>
              </label>
            </div>

            {confirmReplace && (
              <p
                role="alert"
                style={{
                  margin: 0,
                  fontSize: 14,
                  fontWeight: 600,
                  color: "var(--hp-del)",
                }}
              >
                Click &ldquo;Confirm replace &amp; import&rdquo; to permanently
                overwrite your current habits, logs, and journal entries.
              </p>
            )}

            <div
              style={{ display: "flex", gap: 10, justifyContent: "flex-end" }}
            >
              <button
                type="button"
                className="hp-abtn hp-abtn--out hp-press"
                onClick={handleClose}
                disabled={busy}
              >
                Cancel
              </button>
              <button
                type="button"
                className="hp-abtn hp-abtn--pri hp-press"
                onClick={() => void runImport()}
                disabled={busy}
              >
                {busy
                  ? "Importing…"
                  : confirmReplace
                    ? "Confirm replace & import"
                    : "Import"}
              </button>
            </div>
          </div>
        )}
      </div>
    </Sheet>
  );
}
