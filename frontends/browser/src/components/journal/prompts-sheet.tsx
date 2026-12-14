"use client";

import { useState } from "react";
import { CircleButton, Confirm, Sheet } from "@/components/hp";
import type { JournalPrompt } from "@/lib/api";
import { notifyDone } from "@/lib/hp-toast";
import { JOURNAL_PROMPT_MAX } from "@/lib/journal-view";
import {
  useCreateJournalPrompt,
  useDeleteJournalPrompt,
  useUpdateJournalPrompt,
} from "@/lib/queries";

export function CustomPromptsSheet({
  open,
  prompts,
  onClose,
  onPick,
}: {
  open: boolean;
  prompts: readonly JournalPrompt[];
  onClose: () => void;
  onPick?: (prompt: JournalPrompt) => void;
}) {
  const createPrompt = useCreateJournalPrompt();
  const updatePrompt = useUpdateJournalPrompt();
  const deletePrompt = useDeleteJournalPrompt();

  const [newText, setNewText] = useState("");
  const [editingId, setEditingId] = useState<string | null>(null);
  const [editText, setEditText] = useState("");
  const [deleting, setDeleting] = useState<JournalPrompt | null>(null);
  const [error, setError] = useState<string | null>(null);

  const handleCreate = async (event: React.FormEvent) => {
    event.preventDefault();
    const trimmed = newText.trim();
    if (!trimmed) return;
    setError(null);
    try {
      await createPrompt.mutateAsync(trimmed);
      setNewText("");
      notifyDone("Prompt saved");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not save prompt.");
    }
  };

  const handleSaveEdit = async (id: string) => {
    const trimmed = editText.trim();
    if (!trimmed) return;
    setError(null);
    try {
      await updatePrompt.mutateAsync({ id, text: trimmed });
      setEditingId(null);
      setEditText("");
      notifyDone("Prompt updated");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not update prompt.");
    }
  };

  const handleDelete = async () => {
    if (!deleting) return;
    setError(null);
    try {
      await deletePrompt.mutateAsync(deleting.id);
      setDeleting(null);
      notifyDone("Prompt deleted");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not delete prompt.");
      setDeleting(null);
    }
  };

  return (
    <Sheet open={open} onClose={onClose} label="My prompts">
      <div className="hp-editor__head" style={{ padding: 0 }}>
        <h2
          className="hp-display"
          style={{ margin: 0, fontSize: 22, fontWeight: 600 }}
        >
          My prompts<span className="hp-dot">.</span>
        </h2>
        <CircleButton
          variant="surface"
          icon="close"
          iconSize={18}
          aria-label="Close My prompts"
          onClick={onClose}
        />
      </div>

      <p
        className="hp-muted"
        style={{ fontSize: 15, fontWeight: 500, margin: 0 }}
      >
        Add your own reflection questions. They sync across your devices.
      </p>

      <form onSubmit={handleCreate} className="hp-journal__prompt-form">
        <label htmlFor="hp-new-prompt" className="hp-sr">
          New reflection prompt
        </label>
        <input
          id="hp-new-prompt"
          type="text"
          className="hp-input"
          placeholder="Write a reflection question…"
          maxLength={JOURNAL_PROMPT_MAX}
          value={newText}
          onChange={(e) => setNewText(e.target.value)}
        />
        <button
          type="submit"
          disabled={!newText.trim() || createPrompt.isPending}
          className={`hp-fw__save hp-press-btn`}
          style={
            !newText.trim() || createPrompt.isPending
              ? { opacity: 0.45 }
              : undefined
          }
        >
          {createPrompt.isPending ? "Adding…" : "Add prompt"}
        </button>
      </form>

      {error && (
        <p role="alert" className="hp-err">
          {error}
        </p>
      )}

      {prompts.length === 0 ? (
        <p className="hp-muted" style={{ fontSize: 15, fontWeight: 500 }}>
          No custom prompts yet.
        </p>
      ) : (
        <ul className="hp-journal__prompt-list" aria-label="Custom prompts">
          {prompts.map((prompt) => {
            const isEditing = editingId === prompt.id;
            return (
              <li key={prompt.id} className="hp-journal__prompt-row">
                {isEditing ? (
                  <div className="hp-journal__prompt-edit">
                    <label
                      htmlFor={`hp-edit-prompt-${prompt.id}`}
                      className="hp-sr"
                    >
                      Edit prompt
                    </label>
                    <input
                      id={`hp-edit-prompt-${prompt.id}`}
                      type="text"
                      className="hp-input"
                      maxLength={JOURNAL_PROMPT_MAX}
                      value={editText}
                      onChange={(e) => setEditText(e.target.value)}
                    />
                    <div style={{ display: "flex", gap: 8 }}>
                      <button
                        type="button"
                        disabled={!editText.trim() || updatePrompt.isPending}
                        onClick={() => void handleSaveEdit(prompt.id)}
                        className="hp-abtn hp-abtn--fill hp-press"
                        style={{ height: 44 }}
                      >
                        Save
                      </button>
                      <button
                        type="button"
                        onClick={() => {
                          setEditingId(null);
                          setEditText("");
                        }}
                        className="hp-abtn hp-abtn--surface hp-press"
                        style={{ height: 44 }}
                      >
                        Cancel
                      </button>
                    </div>
                  </div>
                ) : (
                  <>
                    <span className="hp-journal__prompt-text">
                      {prompt.text}
                    </span>
                    <div className="hp-journal__prompt-actions">
                      {onPick && (
                        <button
                          type="button"
                          onClick={() => {
                            onPick(prompt);
                            onClose();
                          }}
                          className="hp-abtn hp-abtn--surface hp-press"
                          style={{
                            height: 44,
                            fontSize: 14,
                            padding: "0 14px",
                          }}
                        >
                          Use
                        </button>
                      )}
                      <CircleButton
                        variant="surface"
                        icon="pencil"
                        iconSize={17}
                        aria-label={`Edit prompt: ${prompt.text}`}
                        onClick={() => {
                          setEditingId(prompt.id);
                          setEditText(prompt.text);
                        }}
                      />
                      <CircleButton
                        variant="surface"
                        destructive
                        icon="trash"
                        iconSize={17}
                        aria-label={`Delete prompt: ${prompt.text}`}
                        onClick={() => setDeleting(prompt)}
                      />
                    </div>
                  </>
                )}
              </li>
            );
          })}
        </ul>
      )}

      {deleting && (
        <Confirm
          title="Delete prompt?"
          body="Past journal entries that answered this prompt will keep their wording."
          cta="Delete prompt"
          keep="Keep"
          busy={deletePrompt.isPending}
          onConfirm={handleDelete}
          onCancel={() => setDeleting(null)}
        />
      )}
    </Sheet>
  );
}
