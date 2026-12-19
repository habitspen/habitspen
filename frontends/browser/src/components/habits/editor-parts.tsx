"use client";

// Shared parts of the habit and routine editors, matching the phone's
// hp_form_parts.dart: the compact grouped icon picker (group chips over one
// grid of six, each icon's name in a bubble on hover or keyboard focus and
// beside the label once picked) and the "More options" fold that keeps the
// less-used settings out of the way behind a one-line summary.

import { type ReactNode, useEffect, useId, useRef, useState } from "react";
import { iconGroupIndex } from "@/lib/habits-editor";
import { HpIcon as Icon, type IconName } from "@/lib/icons";
import { radioKeyHandler } from "@/lib/roving";

export interface IconChoice {
  /** The saved value ("" for the routine editor's Auto). */
  name: string;
  label: string;
  /** The drawing (Auto draws the icon it would pick). */
  icon: IconName;
}

/** Icons per row, as on the phone. */
const COLUMNS = 6;

export function IconPicker({
  groups,
  value,
  onPick,
  lead,
  light,
  dark,
  label = "Icon",
  dataKey = "icon",
}: {
  groups: readonly { name: string; icons: readonly IconChoice[] }[];
  /** The picked choice's value (a habit's automatic icon counts as picked). */
  value: string;
  onPick: (name: string) => void;
  /** An extra first choice shown before every group (routine Auto). */
  lead?: IconChoice;
  /** The habit or routine colour, Light and Dark. */
  light: string;
  dark: string;
  label?: string;
  /** Each icon gets `data-<dataKey>="<name|auto>"`. */
  dataKey?: string;
}) {
  const [group, setGroup] = useState(() => iconGroupIndex(groups, value));
  const open = groups[group] ?? groups[0];
  const choices = [...(lead ? [lead] : []), ...open.icons];
  const picked =
    lead && lead.name === value
      ? lead
      : groups.flatMap((g) => g.icons).find((c) => c.name === value);
  const gridId = useId();
  const rowRef = useRef<HTMLDivElement>(null);

  // The open group's chip is scrolled into view when the picker appears
  // (new habits open on a group far along the row). Only the chip row
  // moves, never the sheet.
  useEffect(() => {
    const row = rowRef.current;
    const chip = row?.querySelector<HTMLElement>('[aria-selected="true"]');
    if (!row || !chip || row.scrollWidth <= row.clientWidth) return;
    row.scrollLeft =
      chip.offsetLeft -
      row.offsetLeft -
      (row.clientWidth - chip.offsetWidth) / 2;
    // Only on first show: later the person scrolls the row themselves.
  }, []);

  const tabStop = choices.some((c) => c.name === value)
    ? value
    : choices[0]?.name;

  return (
    <div className="hp-afield">
      <div className="hp-afield__head">
        <span className="hp-afield__label">{label}</span>
        {picked && (
          <span
            data-icon-picked
            style={{ fontSize: 14, fontWeight: 700, textAlign: "end" }}
          >
            {picked.label}
          </span>
        )}
      </div>
      {groups.length > 1 && (
        <div
          ref={rowRef}
          role="tablist"
          aria-label={`${label} groups`}
          className="hp-iconpick__groups"
          onKeyDown={radioKeyHandler('[role="tab"]')}
        >
          {groups.map((g, i) => {
            const on = i === group;
            const holdsPick = g.icons.some((c) => c.name === value);
            return (
              <button
                key={g.name}
                type="button"
                role="tab"
                aria-selected={on}
                aria-controls={gridId}
                tabIndex={on ? 0 : -1}
                data-icon-group={g.name}
                className="hp-iconpick__chip hp-press"
                onClick={() => setGroup(i)}
              >
                {g.name}
                {holdsPick && !on && (
                  <span
                    aria-hidden="true"
                    className="hp-iconpick__dot hp-tinted"
                    style={
                      { "--hcl": light, "--hcd": dark } as React.CSSProperties
                    }
                  />
                )}
              </button>
            );
          })}
        </div>
      )}
      <div
        id={gridId}
        role="radiogroup"
        aria-label={label}
        className="hp-iconpick hp-tinted"
        style={{ "--hcl": light, "--hcd": dark } as React.CSSProperties}
        onKeyDown={radioKeyHandler()}
      >
        {choices.map((c, i) => {
          const on = c.name === value;
          const col = i % COLUMNS;
          return (
            <button
              key={c.name || "auto"}
              type="button"
              role="radio"
              aria-checked={on}
              aria-label={c.name === "" ? "Automatic" : c.label}
              tabIndex={c.name === tabStop ? 0 : -1}
              {...{ [`data-${dataKey}`]: c.name || "auto" }}
              data-edge={
                col === 0 ? "start" : col === COLUMNS - 1 ? "end" : undefined
              }
              data-first-row={i < COLUMNS ? "" : undefined}
              onClick={() => {
                if (!on) onPick(c.name);
              }}
              className="hp-iconpick__cell hp-press"
            >
              <Icon
                name={c.icon}
                size={22}
                active={on}
                color={on ? "var(--sxk)" : "var(--ink)"}
              />
              <span aria-hidden="true" className="hp-iconpick__tip">
                {c.label}
              </span>
            </button>
          );
        })}
      </div>
    </div>
  );
}

/**
 * "More options": a row with a one-line summary of what's inside; pressing
 * it unfolds [children] below (collapsed by default, like the phone).
 */
export function MoreOptions({
  summary,
  children,
  onToggle,
}: {
  summary: string;
  children: ReactNode;
  onToggle?: (open: boolean) => void;
}) {
  const [open, setOpen] = useState(false);
  const bodyId = useId();
  return (
    <div className="hp-more">
      <button
        type="button"
        aria-expanded={open}
        aria-controls={bodyId}
        data-more-options
        className="hp-more__head hp-press"
        onClick={() => {
          setOpen(!open);
          onToggle?.(!open);
        }}
      >
        <span className="hp-more__text">
          <span className="hp-more__title">
            {open ? "Fewer options" : "More options"}
          </span>
          {!open && <span className="hp-more__sum">{summary}</span>}
        </span>
        <span aria-hidden="true" className="hp-more__chev" data-open={open}>
          <Icon name="down" size={20} color="var(--mute)" />
        </span>
      </button>
      <div id={bodyId} className="hp-more__body" hidden={!open}>
        {open && children}
      </div>
    </div>
  );
}

/** Header row shared by the phone sheet and the desktop panel: Cancel/Close · title · Save/Add (off until valid and changed). */
export function EditorHeader({
  title,
  saveLabel,
  canSave,
  busy = false,
  onSave,
  onClose,
  closeLabel,
}: {
  title: string;
  saveLabel: string;
  canSave: boolean;
  busy?: boolean;
  onSave: () => void;
  onClose: () => void;
  closeLabel: string;
}) {
  const ready = canSave && !busy;
  return (
    <div className="hp-editor__head">
      <button
        type="button"
        onClick={onClose}
        className="hp-abtn hp-abtn--ghost"
        style={{
          height: 44,
          padding: "0 12px",
          color: "var(--mute)",
          fontWeight: 600,
        }}
        data-skip
      >
        {closeLabel}
      </button>
      <h2
        className="hp-display"
        style={{ margin: 0, fontSize: 18, fontWeight: 600 }}
      >
        {title}
      </h2>
      <button
        type="button"
        aria-disabled={!ready}
        onClick={() => ready && onSave()}
        className="hp-press"
        style={{
          height: 44,
          padding: "0 20px",
          borderRadius: 22,
          border: 0,
          background: ready ? "var(--rev)" : "var(--tint)",
          color: ready ? "var(--revi)" : "var(--mute)",
          fontSize: 16,
          fontWeight: 700,
          cursor: ready ? "pointer" : "default",
          transition: "background 0.25s ease, color 0.25s ease",
        }}
      >
        {saveLabel}
      </button>
    </div>
  );
}

export function FieldLabel({
  children,
  right,
  htmlFor,
}: {
  children: ReactNode;
  right?: ReactNode;
  htmlFor?: string;
}) {
  return (
    <div className="hp-afield__head">
      {htmlFor ? (
        <label htmlFor={htmlFor} className="hp-afield__label">
          {children}
        </label>
      ) : (
        <span className="hp-afield__label">{children}</span>
      )}
      {right}
    </div>
  );
}
