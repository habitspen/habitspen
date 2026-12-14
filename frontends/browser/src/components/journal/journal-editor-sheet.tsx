"use client";

import { useState } from "react";
import { EditorHeader, Swatches } from "@/components/habits/editors";
import { Confirm, Sheet } from "@/components/hp";
import { type Journal } from "@/lib/api";
import { clampEditorName, textLength } from "@/lib/habits-editor";
import { type HpColorKey, normalizeColor } from "@/lib/hp-days";
import { notifyDone, notifyProblem } from "@/lib/hp-toast";
import {
  deleteJournalConfirmTitle,
  JOURNAL_NAME_MAX,
  MAIN_JOURNAL_NOTE,
} from "@/lib/journal-view";
import {
  useCreateJournal,
  useDeleteJournal,
  useJournalDetail,
  useUpdateJournal,
} from "@/lib/queries";

export function JournalEditorSheet({
  open,
  journal,
  onClose,
  onCreated,
  onDeleted,
}: {
  open: boolean;
  journal: Journal | null;
  onClose: () => void;
  onCreated?: (journal: Journal) => void;
  onDeleted?: (id: string) => void;
}) {
  const isNew = journal === null;
  return (
    <Sheet
      open={open}
      onClose={onClose}
      label={isNew ? "New journal" : "Edit journal"}
      variant="auto"
    >
      {open && (
        <JournalEditorInner
          key={journal?.id ?? "new"}
          journal={journal}
          onClose={onClose}
          onCreated={onCreated}
          onDeleted={onDeleted}
        />
      )}
    </Sheet>
  );
}

function JournalEditorInner({
  journal,
  onClose,
  onCreated,
  onDeleted,
}: {
  journal: Journal | null;
  onClose: () => void;
  onCreated?: (journal: Journal) => void;
  onDeleted?: (id: string) => void;
}) {
  const isNew = journal === null;
  const origName = journal?.name ?? "";
  const origColor: HpColorKey = normalizeColor(journal?.color, "orange");

  const [name, setName] = useState(origName);
  const [color, setColor] = useState<HpColorKey>(origColor);
  const [confirmDelete, setConfirmDelete] = useState(false);

  const createJournal = useCreateJournal();
  const updateJournal = useUpdateJournal();
  const deleteJournal = useDeleteJournal();
  const detailQuery = useJournalDetail(
    journal?.id ?? null,
    !isNew && !journal?.is_main,
  );

  const trimmed = name.trim();
  const changed = trimmed !== origName || color !== origColor;
  const canSave = trimmed.length > 0 && (isNew || changed);
  const busy =
    createJournal.isPending ||
    updateJournal.isPending ||
    deleteJournal.isPending;

  const save = async () => {
    if (!canSave || busy) return;
    try {
      if (isNew) {
        const created = await createJournal.mutateAsync({
          name: trimmed,
          color,
        });
        notifyDone(`${created.name} added`);
        onCreated?.(created);
      } else {
        await updateJournal.mutateAsync({
          id: journal.id,
          changes: {
            ...(trimmed !== origName ? { name: trimmed } : {}),
            ...(color !== origColor ? { color } : {}),
          },
        });
        notifyDone("Journal saved");
      }
      onClose();
    } catch (error) {
      notifyProblem(
        isNew ? "Could not add journal" : "Could not save journal",
        error instanceof Error ? error.message : undefined,
      );
    }
  };

  const remove = async () => {
    if (isNew || !journal || journal.is_main || busy) return;
    try {
      await deleteJournal.mutateAsync(journal.id);
      setConfirmDelete(false);
      onDeleted?.(journal.id);
      onClose();
      notifyDone(`${journal.name} deleted`);
    } catch (error) {
      notifyProblem(
        "Could not delete journal",
        error instanceof Error ? error.message : undefined,
      );
    }
  };

  const entryCount = detailQuery.data?.entry_count ?? 0;

  return (
    <div className="hp-editor">
      <EditorHeader
        title={isNew ? "New journal" : "Edit journal"}
        saveLabel={isNew ? "Add" : "Save"}
        canSave={canSave}
        busy={busy}
        onSave={() => void save()}
        onClose={onClose}
        closeLabel="Cancel"
      />
      <div className="hp-editor__body">
        <div className="hp-afield" style={{ gap: 8 }}>
          <div className="hp-afield__head">
            <label htmlFor="journal-name" className="hp-afield__label">
              Name
            </label>
            <span
              className="hp-muted"
              style={{ fontSize: 14, fontWeight: 600 }}
            >
              {textLength(name)}/{JOURNAL_NAME_MAX}
            </span>
          </div>
          <input
            id="journal-name"
            className="hp-input hp-input--title"
            type="text"
            placeholder="e.g. Work"
            value={name}
            onChange={(e) =>
              setName(
                clampEditorName(
                  e.target.value,
                  name,
                  JOURNAL_NAME_MAX,
                  JOURNAL_NAME_MAX,
                ),
              )
            }
          />
        </div>

        <Swatches value={color} onChange={setColor} label="Colour" />

        {!isNew && journal && (
          <div
            style={{
              display: "flex",
              flexDirection: "column",
              gap: 10,
              paddingTop: 12,
              borderTop: "1px solid var(--line)",
            }}
          >
            {journal.is_main ? (
              <p className="hp-ahint" style={{ textAlign: "center" }}>
                {MAIN_JOURNAL_NOTE}
              </p>
            ) : (
              <button
                type="button"
                onClick={() => setConfirmDelete(true)}
                className="hp-abtn hp-abtn--ghost hp-press-btn"
                style={{ color: "var(--del)", width: "100%" }}
              >
                Delete journal
              </button>
            )}
          </div>
        )}
      </div>

      {confirmDelete && journal && !journal.is_main && (
        <Confirm
          title={
            detailQuery.data
              ? deleteJournalConfirmTitle(journal.name, entryCount)
              : `Delete '${journal.name}'?`
          }
          body={
            detailQuery.isPending
              ? "Loading entry count…"
              : "Its entries will be permanently removed. This can’t be undone."
          }
          cta="Delete journal"
          keep="Keep it"
          busy={detailQuery.isPending || deleteJournal.isPending}
          onConfirm={() => void remove()}
          onCancel={() => setConfirmDelete(false)}
        />
      )}
    </div>
  );
}
