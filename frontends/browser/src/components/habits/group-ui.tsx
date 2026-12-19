"use client";

import { useEffect, useRef, useState } from "react";
import { Confirm, Sheet } from "@/components/hp";
import { type Group, MAX_GROUP_NAME } from "@/lib/api";
import { groupNameIssue } from "@/lib/groups";
import { clampEditorName, textLength } from "@/lib/habits-editor";
import { HpIcon as Icon } from "@/lib/icons";
import { EditorHeader, FieldLabel } from "./editor-parts";

/**
 * A group's heading on Tiles and Today (G11): the look of Today's
 * Completed heading, no count, an arrow that folds it. With [onEdit]
 * (Group mode on Tiles), a pencil after it renames or deletes the group.
 */
export function GroupHeading({
  title,
  open,
  onToggle,
  onEdit,
  groupId,
}: {
  title: string;
  open: boolean;
  onToggle: () => void;
  onEdit?: () => void;
  groupId?: string;
}) {
  return (
    <h3 className="hp-hsec-hd hp-group-hd" data-group-heading={groupId}>
      <button
        type="button"
        className="hp-hsec-hd__btn hp-hit"
        aria-expanded={open}
        onClick={onToggle}
      >
        <span className="hp-hsec-hd__title">{title}</span>
        <Icon
          name="right"
          size={18}
          width={2.2}
          color="var(--mute)"
          className="hp-hsec-hd__arrow"
        />
      </button>
      {onEdit && (
        <button
          type="button"
          className="hp-group-hd__edit hp-press"
          aria-label={`Rename or delete the group ${title}`}
          data-group-edit={groupId}
          onClick={onEdit}
        >
          <Icon name="pencil" size={18} width={2.2} />
        </button>
      )}
    </h3>
  );
}

/** Where "Move N to a group" sends the selected habits. */
export type GroupMove =
  { kind: "group"; group: Group } | { kind: "none" } | { kind: "new" };

/** The list of places for the selected habits: a new group, a group, or none. */
export function MoveToGroupSheet({
  open,
  count,
  groups,
  onPick,
  onClose,
}: {
  open: boolean;
  count: number;
  groups: readonly Group[];
  onPick: (move: GroupMove) => void;
  onClose: () => void;
}) {
  const title = `Move ${count} ${count === 1 ? "habit" : "habits"} to`;
  return (
    <Sheet open={open} onClose={onClose} label={title}>
      <h2 className="hp-display hp-move-sheet__title">{title}</h2>
      <div className="hp-move-sheet__list" role="list">
        <button
          type="button"
          role="listitem"
          className="hp-move-sheet__row hp-press"
          data-move-new-group
          onClick={() => onPick({ kind: "new" })}
        >
          <Icon name="plus" size={18} width={2.4} />
          New group…
        </button>
        {groups.map((group) => (
          <button
            key={group.id}
            type="button"
            role="listitem"
            className="hp-move-sheet__row hp-press"
            data-move-to={group.id}
            onClick={() => onPick({ kind: "group", group })}
          >
            {group.name}
          </button>
        ))}
        <button
          type="button"
          role="listitem"
          className="hp-move-sheet__row hp-move-sheet__row--none hp-press"
          data-move-no-group
          onClick={() => onPick({ kind: "none" })}
        >
          No group
        </button>
      </div>
    </Sheet>
  );
}

/**
 * New group / Edit group (G16, G17): a name (at most 40 characters, not
 * "Completed", not another group's); editing also offers Delete group,
 * which asks first and says its habits stay, without a group.
 */
export function GroupNameSheet({
  open,
  group,
  groups,
  habitCount = 0,
  busy = false,
  onSave,
  onDelete,
  onClose,
}: {
  open: boolean;
  /** The group being edited, or null for a new one. */
  group: Group | null;
  groups: readonly Group[];
  habitCount?: number;
  busy?: boolean;
  onSave: (name: string) => void | Promise<unknown>;
  onDelete?: () => void | Promise<unknown>;
  onClose: () => void;
}) {
  return (
    <Sheet
      open={open}
      onClose={onClose}
      label={group ? "Edit group" : "New group"}
    >
      {open && (
        <GroupNameForm
          // A fresh form on every open.
          key={group?.id ?? "new"}
          group={group}
          groups={groups}
          habitCount={habitCount}
          busy={busy}
          onSave={onSave}
          onDelete={onDelete}
          onClose={onClose}
        />
      )}
    </Sheet>
  );
}

function GroupNameForm({
  group,
  groups,
  habitCount,
  busy,
  onSave,
  onDelete,
  onClose,
}: {
  group: Group | null;
  groups: readonly Group[];
  habitCount: number;
  busy: boolean;
  onSave: (name: string) => void | Promise<unknown>;
  onDelete?: () => void | Promise<unknown>;
  onClose: () => void;
}) {
  const [name, setName] = useState(group?.name ?? "");
  const [error, setError] = useState<string | null>(null);
  const [confirm, setConfirm] = useState(false);
  const changed = name.trim() !== (group?.name ?? "").trim();
  const canSave = name.trim().length > 0 && changed;

  const save = () => {
    const problem = groupNameIssue(name, groups, group?.id);
    if (problem) {
      setError(problem);
      return;
    }
    void onSave(name.trim());
  };

  const deleteBody =
    habitCount === 0
      ? "It has no habits."
      : habitCount === 1
        ? "Its habit stays, without a group."
        : `Its ${habitCount} habits stay, without a group.`;

  return (
    <div className="hp-editor">
      <EditorHeader
        title={group ? "Edit group" : "New group"}
        saveLabel={group ? "Save" : "Create"}
        canSave={canSave}
        busy={busy}
        onSave={save}
        onClose={onClose}
        closeLabel="Cancel"
      />
      <form
        className="hp-editor__body"
        onSubmit={(e) => {
          e.preventDefault();
          if (canSave && !busy) save();
        }}
      >
        <div className="hp-afield" style={{ gap: 8 }}>
          <FieldLabel
            htmlFor="group-name"
            right={
              <span
                className="hp-muted"
                style={{ fontSize: 14, fontWeight: 600 }}
              >
                {textLength(name)}/{MAX_GROUP_NAME}
              </span>
            }
          >
            Name
          </FieldLabel>
          <input
            id="group-name"
            className="hp-input hp-input--title"
            type="text"
            placeholder="Health, Work, Evening…"
            value={name}
            autoComplete="off"
            aria-invalid={error ? true : undefined}
            aria-describedby={error ? "group-name-error" : undefined}
            onChange={(e) => {
              setName(
                clampEditorName(e.target.value, name, MAX_GROUP_NAME, 60),
              );
              setError(null);
            }}
          />
          {error && (
            <p
              id="group-name-error"
              className="hp-ahint"
              role="alert"
              data-group-name-error
              style={{ color: "var(--del)", fontWeight: 600 }}
            >
              {error}
            </p>
          )}
        </div>
        {group && onDelete && (
          <button
            type="button"
            className="hp-abtn hp-abtn--ghost"
            style={{ color: "var(--del)", width: "100%" }}
            data-group-delete
            onClick={() => setConfirm(true)}
          >
            Delete group
          </button>
        )}
      </form>
      {confirm && group && onDelete && (
        <Confirm
          title={`Delete the group ${group.name}?`}
          body={deleteBody}
          cta="Delete group"
          keep="Keep it"
          onConfirm={onDelete}
          onCancel={() => setConfirm(false)}
        />
      )}
    </div>
  );
}

/**
 * "New group" over the habit editor (G21): a name, checked now; the group
 * is made with the habit when the habit is saved. Escape or Cancel closes
 * only this card.
 */
export function GroupNameCard({
  groups,
  onCreate,
  onCancel,
}: {
  groups: readonly Group[];
  onCreate: (name: string) => void;
  onCancel: () => void;
}) {
  const [name, setName] = useState("");
  const [error, setError] = useState<string | null>(null);
  const cardRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const onCancelRef = useRef(onCancel);
  useEffect(() => {
    onCancelRef.current = onCancel;
  });

  useEffect(() => {
    const prev = document.activeElement as HTMLElement | null;
    inputRef.current?.focus();
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        e.preventDefault();
        e.stopPropagation();
        e.stopImmediatePropagation();
        onCancelRef.current();
        return;
      }
      const card = cardRef.current;
      if (e.key !== "Tab" || !card) return;
      const focusables = [
        ...card.querySelectorAll<HTMLElement>("input, button:not([disabled])"),
      ];
      if (focusables.length === 0) return;
      const first = focusables[0];
      const last = focusables[focusables.length - 1];
      const active = document.activeElement as HTMLElement | null;
      if (e.shiftKey && (active === first || !card.contains(active))) {
        e.preventDefault();
        last.focus();
      } else if (!e.shiftKey && (active === last || !card.contains(active))) {
        e.preventDefault();
        first.focus();
      }
    };
    document.addEventListener("keydown", onKey, true);
    return () => {
      document.removeEventListener("keydown", onKey, true);
      if (prev?.isConnected) prev.focus?.({ preventScroll: true });
    };
  }, []);

  const create = () => {
    const problem = groupNameIssue(name, groups);
    if (problem) {
      setError(problem);
      return;
    }
    onCreate(name.trim());
  };

  return (
    <div className="hp-confirm" data-group-name-card>
      <div
        ref={cardRef}
        role="alertdialog"
        aria-modal="true"
        aria-label="New group"
        className="hp-confirm__card"
      >
        <h3
          className="hp-display"
          style={{
            margin: 0,
            fontSize: 22,
            fontWeight: 600,
            letterSpacing: -0.4,
          }}
        >
          New group
        </h3>
        <form
          style={{ display: "flex", flexDirection: "column", gap: 10 }}
          onSubmit={(e) => {
            e.preventDefault();
            create();
          }}
        >
          <div className="hp-afield" style={{ gap: 8 }}>
            <FieldLabel
              htmlFor="new-group-name"
              right={
                <span
                  className="hp-muted"
                  style={{ fontSize: 14, fontWeight: 600 }}
                >
                  {textLength(name)}/{MAX_GROUP_NAME}
                </span>
              }
            >
              Name
            </FieldLabel>
            <input
              ref={inputRef}
              id="new-group-name"
              className="hp-input"
              type="text"
              placeholder="Health, Work, Evening…"
              value={name}
              autoComplete="off"
              aria-invalid={error ? true : undefined}
              aria-describedby={error ? "new-group-name-error" : undefined}
              onChange={(e) => {
                setName(
                  clampEditorName(e.target.value, name, MAX_GROUP_NAME, 60),
                );
                setError(null);
              }}
            />
            {error && (
              <p
                id="new-group-name-error"
                className="hp-ahint"
                role="alert"
                data-group-name-error
                style={{ color: "var(--del)", fontWeight: 600 }}
              >
                {error}
              </p>
            )}
          </div>
          <button
            type="submit"
            className="hp-abtn hp-abtn--fill hp-press"
            aria-disabled={!name.trim() || undefined}
          >
            Create
          </button>
          <button
            type="button"
            className="hp-abtn hp-abtn--ghost"
            onClick={onCancel}
          >
            Cancel
          </button>
        </form>
      </div>
    </div>
  );
}
