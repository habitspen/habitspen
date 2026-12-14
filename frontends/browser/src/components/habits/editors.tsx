"use client";

import Link from "next/link";
import {
  type ReactNode,
  useCallback,
  useEffect,
  useRef,
  useState,
} from "react";
import {
  Confirm,
  DaysPicker,
  Segmented,
  Sheet,
  Switch,
  TimeStepper,
  WeightBars,
} from "@/components/hp";
import { type Category, type Habit, type RoutineSound } from "@/lib/api";
import {
  buildHabitCreateInput,
  buildHabitUpdatePatch,
  buildRoutineCreateInput,
  buildRoutineUpdatePatch,
  canSaveHabitDraft,
  canSaveRoutineDraft,
  clampEditorName,
  effectiveRoutineEndTime,
  formatRoutineTimeRange,
  HABIT_DESCRIPTION_MAX,
  HABIT_DESCRIPTION_SERVER_MAX,
  HABIT_NAME_MAX,
  HABIT_NAME_SERVER_MAX,
  type HabitDraft,
  iconPick,
  isHabitDraftDirty,
  isRoutineDraftDirty,
  longNameCaption,
  makeHabitDraft,
  makeRoutineDraft,
  ROUTINE_NAME_MAX,
  ROUTINE_NAME_SERVER_MAX,
  type RoutineDraft,
  textLength,
} from "@/lib/habits-editor";
import {
  autoRoutineIcon,
  daysText,
  daysToMask,
  HABIT_ICON_CHOICES,
  HP_PALETTE,
  type HpColorKey,
  LOG_TYPES,
  minsToClock,
  paletteEntry,
  resolveRoutineIcon,
  ROUTINE_ICON_CHOICES,
  ROUTINE_SOUNDS,
  ROUTINE_VIBES,
  routineAlertText,
  routineWeekdays,
  timeText,
  WEIGHT_HINT,
  WEIGHT_LABEL,
} from "@/lib/hp-days";
import { notifyDone, notifyProblem } from "@/lib/hp-toast";
import { HpIcon as Icon } from "@/lib/icons";
import {
  useArchiveHabit,
  useCreateCategory,
  useCreateHabit,
  useDeleteCategory,
  useDeleteHabit,
  useUpdateCategory,
  useUpdateHabit,
} from "@/lib/queries";
import { radioKeyHandler } from "@/lib/roving";
import { inDayOrder, minuteOf } from "@/lib/routine";
import { previewSound, previewVibe, stopSoundPreview } from "@/lib/sound";
import { formatRoutineDuration, habitIcon } from "@/lib/today-view";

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

function FieldLabel({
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

export function Swatches({
  value,
  onChange,
  label,
}: {
  value: HpColorKey;
  onChange: (key: HpColorKey) => void;
  label: string;
}) {
  const active = paletteEntry(value);
  return (
    <div className="hp-afield">
      <FieldLabel
        right={
          <span style={{ fontSize: 14, fontWeight: 700 }}>{active.name}</span>
        }
      >
        {label}
      </FieldLabel>
      {/* Two centred rows, 5 + 4: never a lone colour on a row of its own. */}
      <div
        role="radiogroup"
        aria-label={label}
        className="hp-swatches"
        onKeyDown={radioKeyHandler()}
      >
        {[HP_PALETTE.slice(0, 5), HP_PALETTE.slice(5)].map((row, r) => (
          <div key={r} className="hp-swatches__row">
            {row.map((c) => {
              const on = c.key === active.key;
              return (
                <button
                  key={c.key}
                  type="button"
                  role="radio"
                  aria-checked={on}
                  aria-label={c.name}
                  tabIndex={on ? 0 : -1}
                  onClick={() => onChange(c.key)}
                  className="hp-round hp-tinted"
                  style={
                    {
                      "--hcl": c.light,
                      "--hcd": c.dark,
                      width: 44,
                      height: 44,
                      borderRadius: 22,
                      background: "var(--c)",
                      boxShadow: on
                        ? "0 0 0 3px var(--bg), 0 0 0 5.5px var(--c)"
                        : "none",
                      transition: "box-shadow 0.25s ease",
                    } as React.CSSProperties
                  }
                >
                  {on && (
                    <Icon
                      name="check"
                      size={18}
                      width={3.2}
                      color="var(--sxk)"
                    />
                  )}
                </button>
              );
            })}
          </div>
        ))}
      </div>
    </div>
  );
}

function NameField({
  id,
  value,
  onChange,
  softMax,
  hardMax,
  placeholder,
}: {
  id: string;
  value: string;
  onChange: (v: string) => void;
  softMax: number;
  hardMax: number;
  placeholder: string;
}) {
  // Counted like the server counts (code points): an emoji is one character.
  const caption = longNameCaption(value, softMax);
  const captionId = `${id}-long`;
  return (
    <div className="hp-afield" style={{ gap: 8 }}>
      <FieldLabel
        htmlFor={id}
        right={
          <span className="hp-muted" style={{ fontSize: 14, fontWeight: 600 }}>
            {textLength(value)}/{softMax}
          </span>
        }
      >
        Name
      </FieldLabel>
      <input
        id={id}
        className="hp-input hp-input--title"
        type="text"
        placeholder={placeholder}
        value={value}
        aria-describedby={caption ? captionId : undefined}
        onChange={(e) =>
          onChange(clampEditorName(e.target.value, value, softMax, hardMax))
        }
      />
      {caption && (
        <p id={captionId} className="hp-ahint" data-long-name>
          {caption}
        </p>
      )}
    </div>
  );
}

/** Optional one-line habit description: a short cue or goal, shown on the habit's page. */
function DescriptionField({
  id,
  value,
  onChange,
}: {
  id: string;
  value: string;
  onChange: (v: string) => void;
}) {
  return (
    <div className="hp-afield" style={{ gap: 8 }}>
      <FieldLabel
        htmlFor={id}
        right={
          <span className="hp-muted" style={{ fontSize: 14, fontWeight: 600 }}>
            {textLength(value)}/{HABIT_DESCRIPTION_MAX}
          </span>
        }
      >
        Description
      </FieldLabel>
      <input
        id={id}
        className="hp-input"
        type="text"
        placeholder="Short cue or goal (optional)"
        value={value}
        onChange={(e) =>
          onChange(
            clampEditorName(
              e.target.value,
              value,
              HABIT_DESCRIPTION_MAX,
              HABIT_DESCRIPTION_SERVER_MAX,
            ),
          )
        }
      />
    </div>
  );
}

/** "Discard unsaved changes?" over an editor with edits not saved yet. */
export function DiscardConfirm({
  kind,
  onKeep,
  onDiscard,
}: {
  kind: "habit" | "routine";
  onKeep: () => void;
  onDiscard: () => void;
}) {
  return (
    <Confirm
      title="Discard unsaved changes?"
      body={`Your changes to this ${kind} haven’t been saved.`}
      cta="Discard"
      keep="Keep editing"
      onConfirm={onDiscard}
      onCancel={onKeep}
    />
  );
}

function routineTimeLabel(startTime: string | null): string {
  const m = minuteOf(startTime);
  return m === null ? "Any" : timeText(m);
}

function routineHintPart(category: Category): string {
  const m = minuteOf(category.start_time);
  return m === null ? category.name : `${category.name} at ${timeText(m)}`;
}

/** Edit / new habit form body. Live preview tile on top; changes stay in the draft until Save. */
export function HabitEditor({
  d,
  set,
  categories,
  isNew,
  idPrefix = "habit",
}: {
  d: HabitDraft;
  set: (p: Partial<HabitDraft>) => void;
  categories: readonly Category[];
  isNew: boolean;
  idPrefix?: string;
}) {
  const col = paletteEntry(d.color, "blue");
  const ordered = inDayOrder([...categories]);
  const inR = ordered.filter((r) => d.routineIds.includes(r.id));
  const previewIcon = habitIcon({ kind: d.kind, color: d.color, icon: d.icon });
  const anyDay = d.days.some(Boolean);
  const remLabelId = `${idPrefix}-rem-label`;

  return (
    <>
      <div
        aria-label="Preview on Today"
        className="hp-tinted"
        style={
          {
            "--hcl": col.light,
            "--hcd": col.dark,
            borderRadius: 22,
            background: "color-mix(in srgb, var(--c) 14%, var(--hsrf))",
            boxShadow: "var(--hair)",
            padding: 16,
            display: "flex",
            alignItems: "center",
            gap: 14,
            transition: "background 0.3s ease",
          } as React.CSSProperties
        }
      >
        <span
          style={{
            flex: "0 0 42px",
            height: 42,
            borderRadius: 14,
            background: "color-mix(in srgb, var(--c) 16%, transparent)",
            display: "grid",
            placeItems: "center",
            transition: "background 0.3s ease",
          }}
        >
          <Icon name={previewIcon} size={22} active color="var(--c)" />
        </span>
        <span
          style={{
            flex: 1,
            minWidth: 0,
            display: "flex",
            flexDirection: "column",
            gap: 3,
          }}
        >
          <span
            style={{
              fontSize: 17,
              fontWeight: 700,
              lineHeight: 1.2,
              color: d.name.trim() ? "var(--ink)" : "var(--mute)",
              overflow: "hidden",
              textOverflow: "ellipsis",
            }}
          >
            {d.name.trim() || "New habit"}
          </span>
          <span className="hp-muted" style={{ fontSize: 14, fontWeight: 600 }}>
            {daysText(d.days)} · {WEIGHT_LABEL[d.weight]} importance
          </span>
        </span>
        {d.kind === "check" && (
          <span
            aria-hidden="true"
            style={{
              width: 40,
              height: 40,
              borderRadius: 20,
              background: "var(--raise)",
              boxShadow: "inset 0 0 0 2px var(--c)",
            }}
          />
        )}
        {d.kind === "percent" && (
          <span
            aria-hidden="true"
            style={{
              display: "flex",
              flexDirection: "column",
              alignItems: "flex-end",
              gap: 6,
            }}
          >
            <span
              className="hp-display"
              style={{ fontSize: 20, fontWeight: 600 }}
            >
              60%
            </span>
            <span
              style={{
                width: 64,
                height: 8,
                borderRadius: 4,
                background: "var(--tint)",
                overflow: "hidden",
              }}
            >
              <span
                style={{
                  display: "block",
                  width: "60%",
                  height: 8,
                  borderRadius: 4,
                  background: "var(--c)",
                }}
              />
            </span>
          </span>
        )}
        {d.kind === "avoid" && (
          <span
            aria-hidden="true"
            style={{
              height: 32,
              padding: "0 12px",
              borderRadius: 16,
              background: "var(--c)",
              color: "var(--sxk)",
              fontSize: 14,
              fontWeight: 700,
              display: "inline-flex",
              alignItems: "center",
            }}
          >
            Clean
          </span>
        )}
      </div>

      <NameField
        id={`${idPrefix}-name`}
        value={d.name}
        onChange={(name) => set({ name })}
        softMax={HABIT_NAME_MAX}
        hardMax={HABIT_NAME_SERVER_MAX}
        placeholder="e.g. Stretch for 10 minutes"
      />

      <DescriptionField
        id={`${idPrefix}-description`}
        value={d.description}
        onChange={(description) => set({ description })}
      />

      <div className="hp-afield">
        <FieldLabel>Icon</FieldLabel>
        <div
          role="radiogroup"
          aria-label="Icon"
          className="hp-icongrid hp-tinted"
          style={
            {
              "--hcl": col.light,
              "--hcd": col.dark,
            } as React.CSSProperties
          }
          onKeyDown={radioKeyHandler()}
        >
          {HABIT_ICON_CHOICES.map((ic, i) => {
            const on = ic.name === previewIcon;
            const stop =
              on ||
              (i === 0 &&
                !HABIT_ICON_CHOICES.some((x) => x.name === previewIcon));
            return (
              <button
                key={ic.name}
                type="button"
                role="radio"
                aria-checked={on}
                aria-label={ic.label}
                tabIndex={stop ? 0 : -1}
                data-icon={ic.name}
                onClick={() => {
                  const change = iconPick(d, ic.name, previewIcon);
                  if (change) set(change);
                }}
                className="hp-round hp-press"
                style={{
                  width: 44,
                  height: 44,
                  borderRadius: 15,
                  background: on ? "var(--c)" : "var(--card)",
                  boxShadow: on ? "none" : "var(--hair)",
                  transition: "background 0.2s ease",
                }}
              >
                <Icon
                  name={ic.name}
                  size={20}
                  active={on}
                  color={on ? "var(--sxk)" : "var(--ink)"}
                />
              </button>
            );
          })}
        </div>
      </div>

      <Swatches
        value={d.color}
        onChange={(color) => set({ color })}
        label="Colour"
      />

      <div className="hp-afield">
        <FieldLabel>How you log it</FieldLabel>
        <Segmented
          label="How you log it"
          value={d.kind}
          onChange={(kind) => set({ kind })}
          disabled={!isNew}
          options={LOG_TYPES.map((t) => ({ value: t.id, label: t.label }))}
        />
        <p className="hp-ahint">
          {isNew
            ? LOG_TYPES.find((t) => t.id === d.kind)?.hint
            : "To log it differently, make a new habit."}
        </p>
      </div>

      <div className="hp-afield">
        <FieldLabel>Importance</FieldLabel>
        <Segmented
          label="Importance"
          value={d.weight}
          onChange={(weight) => set({ weight })}
          options={([1, 2, 3] as const).map((k) => ({
            value: k,
            label: (
              <span
                style={{ display: "inline-flex", alignItems: "center", gap: 8 }}
              >
                <WeightBars
                  w={k}
                  bar={3.5}
                  on={k === d.weight ? "var(--on2)" : "var(--mute)"}
                  off="var(--line2)"
                />
                {WEIGHT_LABEL[k]}
              </span>
            ),
          }))}
        />
        <p className="hp-ahint">{WEIGHT_HINT[d.weight]}</p>
      </div>

      <div
        className="hp-tinted"
        style={
          {
            "--hcl": col.light,
            "--hcd": col.dark,
          } as React.CSSProperties
        }
      >
        <DaysPicker
          label="Due on"
          days={d.days}
          onChange={(days) => set({ days })}
          color="var(--c)"
        />
        {!anyDay && (
          <p className="hp-err" style={{ marginTop: 8 }}>
            Pick at least one day.
          </p>
        )}
      </div>

      <div className="hp-afield">
        <FieldLabel>Part of routines</FieldLabel>
        {ordered.length > 0 ? (
          <div
            role="group"
            aria-label="Part of routines"
            style={{ display: "flex", flexWrap: "wrap", gap: 8 }}
          >
            {ordered.map((r) => {
              const on = d.routineIds.includes(r.id);
              const rc = paletteEntry(r.color, "gray");
              return (
                <button
                  key={r.id}
                  type="button"
                  aria-pressed={on}
                  className="hp-achip hp-tinted hp-press"
                  onClick={() =>
                    set({
                      routineIds: on
                        ? d.routineIds.filter((x) => x !== r.id)
                        : [...d.routineIds, r.id],
                    })
                  }
                  style={
                    {
                      "--hcl": rc.light,
                      "--hcd": rc.dark,
                      paddingLeft: 10,
                      background: on ? "var(--c)" : "var(--card)",
                      color: on ? "var(--sxk)" : "var(--ink)",
                      boxShadow: on ? "none" : "var(--hair)",
                      gap: 8,
                    } as React.CSSProperties
                  }
                >
                  <span
                    style={{
                      width: 24,
                      height: 24,
                      borderRadius: 12,
                      background: on
                        ? "color-mix(in srgb, var(--sxk) 22%, transparent)"
                        : "color-mix(in srgb, var(--c) 14%, transparent)",
                      display: "inline-grid",
                      placeItems: "center",
                    }}
                  >
                    <Icon
                      name={on ? "check" : "plus"}
                      size={12}
                      width={3.6}
                      color={on ? "var(--sxk)" : "var(--c)"}
                    />
                  </span>
                  {r.name}
                  <span style={{ fontWeight: 600 }}>
                    {routineTimeLabel(r.start_time)}
                  </span>
                </button>
              );
            })}
          </div>
        ) : null}
        <p className="hp-ahint">
          {ordered.length === 0
            ? "No routines yet. Create a routine to group habits on Today."
            : inR.some((r) => r.start_time !== null && routineWeekdays(r) > 0)
              ? `Reminded with ${inR
                  .filter(
                    (r) => r.start_time !== null && routineWeekdays(r) > 0,
                  )
                  .map(routineHintPart)
                  .join(" and ")}.`
              : inR.length > 0
                ? `Shown in ${inR.map(routineHintPart).join(" and ")} on Today.`
                : "Not in a routine. Add it to one to be reminded with it, or give it its own reminder."}
        </p>
      </div>

      <div className="hp-afield">
        <FieldLabel>Reminder</FieldLabel>
        <div
          style={{
            borderRadius: 24,
            background: "var(--card)",
            boxShadow: "var(--hair)",
            padding: "6px 6px 6px 16px",
            display: "flex",
            flexDirection: "column",
          }}
        >
          <div
            style={{
              display: "flex",
              alignItems: "center",
              gap: 12,
              minHeight: 56,
            }}
          >
            <Icon name="bell" size={20} />
            <span
              style={{
                flex: 1,
                display: "flex",
                flexDirection: "column",
                gap: 2,
              }}
            >
              <span id={remLabelId} style={{ fontSize: 16, fontWeight: 700 }}>
                Its own reminder
              </span>
              <span
                className="hp-muted"
                style={{ fontSize: 14, fontWeight: 500 }}
              >
                {d.reminder
                  ? `Rings at ${timeText(d.mins)}`
                  : inR.some(
                        (r) => r.start_time !== null && routineWeekdays(r) > 0,
                      )
                    ? "Off · the routine reminds you"
                    : "Off"}
              </span>
            </span>
            <Switch
              on={d.reminder}
              onChange={(reminder) => set({ reminder })}
              labelledBy={remLabelId}
            />
          </div>
          {d.reminder && (
            <div
              style={{
                borderTop: "1px solid var(--hp-line)",
                margin: "0 10px 0 0",
                padding: "10px 0 6px",
                animation: "hp-popIn 0.3s var(--hp-ease-out) both",
              }}
            >
              <TimeStepper
                mins={d.mins}
                onChange={(mins) => set({ mins })}
                size="sm"
              />
            </div>
          )}
        </div>
        <p className="hp-ahint">
          Reminders ring on your Android phone on the days the habit is due.
        </p>
      </div>

      <div
        className="hp-afield hp-tinted"
        style={
          {
            "--hcl": col.light,
            "--hcd": col.dark,
          } as React.CSSProperties
        }
      >
        <FieldLabel>Tile on Today</FieldLabel>
        <Segmented
          label="Tile on Today"
          value={d.tileSize}
          onChange={(tileSize) => set({ tileSize })}
          height={48}
          options={(["compact", "wide"] as const).map((z) => {
            const on = d.tileSize === z;
            const g = on ? "var(--c)" : "var(--mute)";
            return {
              value: z,
              label: (
                <span
                  style={{
                    display: "inline-flex",
                    alignItems: "center",
                    gap: 10,
                  }}
                >
                  <span aria-hidden="true" style={{ display: "flex", gap: 3 }}>
                    {z === "wide" ? (
                      <span
                        style={{
                          width: 30,
                          height: 16,
                          borderRadius: 4,
                          background: g,
                        }}
                      />
                    ) : (
                      <>
                        <span
                          style={{
                            width: 13,
                            height: 16,
                            borderRadius: 4,
                            background: g,
                          }}
                        />
                        <span
                          style={{
                            width: 13,
                            height: 16,
                            borderRadius: 4,
                            background: on
                              ? "color-mix(in srgb, var(--c) 24%, transparent)"
                              : "var(--line2)",
                          }}
                        />
                      </>
                    )}
                  </span>
                  {z === "wide" ? "Full" : "Half"}
                </span>
              ),
            };
          })}
        />
      </div>
    </>
  );
}

/**
 * Edit / new routine form body: a visual preview card (like the habit
 * editor's), Name, Start time (switch, with the time stepper right under it),
 * Card colour, Rings on, Habits, and, only while the routine rings, Sound and
 * Vibration. [active] is false while a phone sheet holding it is closed: any
 * sound preview stops with it.
 */
export function RoutineEditor({
  d,
  set,
  habits,
  idPrefix = "routine",
  active = true,
}: {
  d: RoutineDraft;
  set: (p: Partial<RoutineDraft>) => void;
  habits: readonly Habit[];
  idPrefix?: string;
  active?: boolean;
}) {
  const [playing, setPlaying] = useState<RoutineSound | null>(null);
  const timerRef = useRef<number | null>(null);

  const daysMask = daysToMask(d.days);
  // Sound and Vibration only matter while the routine rings.
  const ringing = d.hasTime && daysMask > 0;

  useEffect(() => {
    return () => {
      if (timerRef.current !== null) window.clearTimeout(timerRef.current);
      stopSoundPreview();
    };
  }, []);

  // The phone sheet stays mounted once closed, and the Sound list hides when
  // the routine stops ringing: the preview must not play on behind either.
  useEffect(() => {
    if (!active || !ringing) stopSoundPreview();
  }, [active, ringing]);

  const play = (id: RoutineSound) => {
    if (timerRef.current !== null) {
      window.clearTimeout(timerRef.current);
      timerRef.current = null;
    }
    if (playing === id) {
      stopSoundPreview();
      setPlaying(null);
      return;
    }
    setPlaying(id);
    void previewSound(id).then((ms) => {
      if (ms <= 0) {
        setPlaying((current) => (current === id ? null : current));
        return;
      }
      timerRef.current = window.setTimeout(() => {
        setPlaying((current) => (current === id ? null : current));
        timerRef.current = null;
      }, ms);
    });
  };

  const col = paletteEntry(d.color, "gray");
  const activeHabits = habits.filter((h) => !h.archived_on);
  const selectedActive = activeHabits.filter((h) => d.habitIds.includes(h.id));
  const timeSwitchLabelId = `${idPrefix}-time-label`;
  const endSwitchLabelId = `${idPrefix}-end-time-label`;
  const startClock = d.hasTime ? minsToClock(d.mins) : null;
  const endClock = effectiveRoutineEndTime(d);
  const previewRange = formatRoutineTimeRange(startClock, endClock);
  const previewDuration =
    d.hasTime && d.hasEndTime
      ? formatRoutineDuration(startClock, endClock)
      : null;
  const previewIcon = resolveRoutineIcon(d.icon, startClock);
  const shownPlaying = active ? playing : null;

  return (
    <>
      <div
        aria-label="Preview"
        data-routine-preview
        className="hp-tinted"
        style={
          {
            "--hcl": col.light,
            "--hcd": col.dark,
            borderRadius: 24,
            background: "color-mix(in srgb, var(--c) 13%, var(--hsrf))",
            boxShadow: "var(--hair)",
            padding: 16,
            display: "flex",
            flexDirection: "column",
            gap: 12,
            transition: "background 0.3s ease",
          } as React.CSSProperties
        }
      >
        <div
          style={{
            display: "flex",
            alignItems: "center",
            justifyContent: "space-between",
            gap: 10,
          }}
        >
          <span
            style={{
              display: "flex",
              alignItems: "center",
              gap: 10,
              minWidth: 0,
              flex: 1,
            }}
          >
            <span
              style={{
                width: 40,
                height: 40,
                borderRadius: 13,
                display: "grid",
                placeItems: "center",
                flex: "none",
                background: "color-mix(in srgb, var(--c) 16%, transparent)",
                color: "var(--c)",
              }}
            >
              <Icon name={previewIcon} size={20} color="var(--c)" />
            </span>
            <span
              className="hp-display"
              style={{
                fontSize: 21,
                fontWeight: 600,
                lineHeight: 1.2,
                letterSpacing: -0.2,
                color: d.name.trim() ? "var(--ink)" : "var(--mute)",
                overflow: "hidden",
                textOverflow: "ellipsis",
                whiteSpace: "nowrap",
              }}
            >
              {d.name.trim() || "New routine"}
            </span>
          </span>
          {d.hasTime && (
            <span
              style={{
                height: 28,
                padding: "0 10px",
                borderRadius: 999,
                background: "var(--tint)",
                color: "var(--mute)",
                fontSize: 14,
                fontWeight: 700,
                display: "inline-flex",
                alignItems: "center",
                whiteSpace: "nowrap",
                flex: "none",
              }}
            >
              {daysText(d.days)}
            </span>
          )}
        </div>
        <div
          style={{
            display: "flex",
            alignItems: "center",
            justifyContent: "space-between",
            gap: 8,
            flexWrap: "wrap",
          }}
        >
          <span
            style={{
              display: "inline-flex",
              alignItems: "center",
              gap: 8,
              color: "var(--mute)",
            }}
          >
            <Icon name="clock" size={18} color="var(--mute)" />
            <span
              className="hp-display"
              style={{
                fontSize: 24,
                fontWeight: 600,
                lineHeight: 1,
                letterSpacing: -0.3,
                color: "var(--ink)",
                fontVariantNumeric: "tabular-nums",
              }}
            >
              {previewRange}
            </span>
          </span>
          {previewDuration ? (
            <span
              className="hp-muted"
              style={{ fontSize: 14, fontWeight: 600 }}
            >
              {previewDuration}
            </span>
          ) : (
            !d.hasTime && (
              <span
                className="hp-muted"
                style={{ fontSize: 14, fontWeight: 600 }}
              >
                No fixed time
              </span>
            )
          )}
        </div>
        <div
          style={{
            display: "flex",
            alignItems: "center",
            flexWrap: "wrap",
            gap: 8,
          }}
        >
          {selectedActive.length > 0 ? (
            selectedActive.map((h) => {
              const hc = paletteEntry(h.color, "blue");
              return (
                <span
                  key={h.id}
                  className="hp-tinted"
                  style={
                    {
                      "--hcl": hc.light,
                      "--hcd": hc.dark,
                      width: 34,
                      height: 34,
                      borderRadius: 17,
                      background: "var(--raise)",
                      boxShadow: "var(--hair)",
                      display: "grid",
                      placeItems: "center",
                    } as React.CSSProperties
                  }
                >
                  <Icon name={habitIcon(h)} size={16} color="var(--c)" />
                </span>
              );
            })
          ) : (
            <span
              className="hp-muted"
              style={{
                height: 34,
                display: "inline-flex",
                alignItems: "center",
                fontSize: 14,
                fontWeight: 600,
              }}
            >
              No habits yet
            </span>
          )}
          {d.hasTime && (
            <span
              className="hp-muted"
              style={{ fontSize: 14, fontWeight: 600 }}
            >
              {daysMask > 0 ? routineAlertText(d.sound, d.vibe) : "Muted"}
            </span>
          )}
        </div>
      </div>

      <NameField
        id={`${idPrefix}-name`}
        value={d.name}
        onChange={(name) => set({ name })}
        softMax={ROUTINE_NAME_MAX}
        hardMax={ROUTINE_NAME_SERVER_MAX}
        placeholder="e.g. Evening reset"
      />

      <div className="hp-afield">
        <div
          style={{
            borderRadius: 24,
            background: "var(--card)",
            boxShadow: "var(--hair)",
            padding: "6px 6px 6px 16px",
            display: "flex",
            flexDirection: "column",
          }}
        >
          <div
            style={{
              display: "flex",
              alignItems: "center",
              gap: 12,
              minHeight: 56,
            }}
          >
            <Icon name="clock" size={20} />
            <span
              style={{
                flex: 1,
                display: "flex",
                flexDirection: "column",
                gap: 2,
              }}
            >
              <span
                id={timeSwitchLabelId}
                style={{ fontSize: 16, fontWeight: 700 }}
              >
                Start time
              </span>
              <span
                className="hp-muted"
                style={{ fontSize: 14, fontWeight: 500 }}
              >
                {d.hasTime
                  ? timeText(d.mins)
                  : "Off · shows as Any, won’t ring"}
              </span>
            </span>
            <Switch
              on={d.hasTime}
              onChange={(hasTime) =>
                set(
                  hasTime
                    ? { hasTime: true }
                    : { hasTime: false, hasEndTime: false },
                )
              }
              labelledBy={timeSwitchLabelId}
            />
          </div>
          {d.hasTime && (
            <>
              <div
                data-routine-time
                style={{
                  borderTop: "1px solid var(--line)",
                  margin: "0 10px 0 0",
                  padding: "10px 0 6px",
                  animation: "hp-popIn 0.3s var(--hp-ease-out) both",
                }}
              >
                <TimeStepper
                  mins={d.mins}
                  onChange={(mins) => set({ mins })}
                  size="sm"
                />
              </div>
              <div
                style={{
                  borderTop: "1px solid var(--line)",
                  margin: "0 10px 0 0",
                  padding: "4px 0",
                  display: "flex",
                  alignItems: "center",
                  gap: 12,
                  minHeight: 56,
                }}
              >
                <Icon name="clock" size={20} color="var(--mute)" />
                <span
                  style={{
                    flex: 1,
                    display: "flex",
                    flexDirection: "column",
                    gap: 2,
                  }}
                >
                  <span
                    id={endSwitchLabelId}
                    style={{ fontSize: 16, fontWeight: 700 }}
                  >
                    End time
                  </span>
                  <span
                    className="hp-muted"
                    style={{ fontSize: 14, fontWeight: 500 }}
                  >
                    {d.hasEndTime
                      ? `${timeText(d.endMins)}${previewDuration ? ` · ${previewDuration}` : ""}`
                      : "Off · optional"}
                  </span>
                </span>
                <Switch
                  on={d.hasEndTime}
                  onChange={(hasEndTime) =>
                    set({
                      hasEndTime,
                      endMins:
                        hasEndTime && d.endMins === d.mins
                          ? (d.mins + 60) % 1440
                          : d.endMins,
                    })
                  }
                  labelledBy={endSwitchLabelId}
                />
              </div>
              {d.hasEndTime && (
                <div
                  data-routine-end-time
                  style={{
                    borderTop: "1px solid var(--line)",
                    margin: "0 10px 0 0",
                    padding: "10px 0 6px",
                    animation: "hp-popIn 0.3s var(--hp-ease-out) both",
                  }}
                >
                  <TimeStepper
                    mins={d.endMins}
                    onChange={(endMins) => set({ endMins })}
                    size="sm"
                  />
                </div>
              )}
            </>
          )}
        </div>
      </div>

      <div className="hp-afield">
        <FieldLabel
          right={
            <span
              className="hp-muted"
              style={{ fontSize: 14, fontWeight: 600 }}
            >
              {d.icon === ""
                ? "Auto"
                : ROUTINE_ICON_CHOICES.find((x) => x.name === d.icon)?.label}
            </span>
          }
        >
          Icon
        </FieldLabel>
        <div
          role="radiogroup"
          aria-label="Icon"
          className="hp-ricongrid hp-tinted"
          style={
            {
              "--hcl": col.light,
              "--hcd": col.dark,
            } as React.CSSProperties
          }
          onKeyDown={radioKeyHandler()}
        >
          {(
            [
              {
                value: "" as const,
                label: "Auto",
                aria: "Automatic",
                icon: autoRoutineIcon(startClock),
              },
              ...ROUTINE_ICON_CHOICES.map((c) => ({
                value: c.name,
                label: c.label,
                aria: c.label,
                icon: c.name,
              })),
            ] as const
          ).map((choice) => {
            const on = d.icon === choice.value;
            return (
              <button
                key={choice.value || "auto"}
                type="button"
                role="radio"
                aria-checked={on}
                aria-label={choice.aria}
                tabIndex={on ? 0 : -1}
                data-routine-icon={choice.value || "auto"}
                onClick={() => set({ icon: choice.value })}
                className="hp-press"
                style={{
                  minHeight: 60,
                  borderRadius: 16,
                  border: 0,
                  background: on ? "var(--c)" : "var(--card)",
                  color: on ? "var(--sxk)" : "var(--ink)",
                  boxShadow: on ? "none" : "var(--hair)",
                  display: "flex",
                  flexDirection: "column",
                  alignItems: "center",
                  justifyContent: "center",
                  gap: 4,
                  padding: "8px 4px",
                  fontSize: 14,
                  fontWeight: 600,
                  cursor: "pointer",
                  transition: "background 0.2s ease, color 0.2s ease",
                }}
              >
                <Icon
                  name={choice.icon}
                  size={20}
                  active={on}
                  color={on ? "var(--sxk)" : "var(--ink)"}
                />
                <span>{choice.label}</span>
              </button>
            );
          })}
        </div>
      </div>

      <Swatches
        value={d.color}
        onChange={(color) => set({ color })}
        label="Card colour"
      />

      {d.hasTime && (
        <div
          className="hp-tinted"
          style={
            {
              "--hcl": col.light,
              "--hcd": col.dark,
            } as React.CSSProperties
          }
        >
          <DaysPicker
            label="Rings on"
            days={d.days}
            onChange={(days) => set({ days })}
            color="var(--c)"
          />
          {daysMask === 0 && (
            <p className="hp-ahint" style={{ marginTop: 8 }}>
              No days picked · this routine won’t ring.
            </p>
          )}
        </div>
      )}

      <div className="hp-afield">
        <FieldLabel
          right={
            <span style={{ fontSize: 14, fontWeight: 700 }}>
              {selectedActive.length}{" "}
              {selectedActive.length === 1 ? "habit" : "habits"}
            </span>
          }
        >
          Habits in this routine
        </FieldLabel>
        {activeHabits.length === 0 ? (
          <p className="hp-ahint">
            No active habits yet. Add habits first to include them in a routine.
          </p>
        ) : (
          <div
            style={{
              display: "grid",
              gridTemplateColumns: "repeat(2, minmax(0, 1fr))",
              gap: 10,
            }}
          >
            {activeHabits.map((h) => {
              const on = d.habitIds.includes(h.id);
              const hc = paletteEntry(h.color, "blue");
              return (
                <button
                  key={h.id}
                  type="button"
                  aria-pressed={on}
                  className="hp-tinted hp-press"
                  onClick={() =>
                    set({
                      habitIds: on
                        ? d.habitIds.filter((x) => x !== h.id)
                        : [...d.habitIds, h.id],
                    })
                  }
                  style={
                    {
                      "--hcl": hc.light,
                      "--hcd": hc.dark,
                      minHeight: 60,
                      borderRadius: 20,
                      border: 0,
                      background: on ? "var(--c)" : "var(--card)",
                      boxShadow: on ? "none" : "var(--hair)",
                      padding: "8px 12px 8px 8px",
                      display: "flex",
                      alignItems: "center",
                      gap: 10,
                      cursor: "pointer",
                      textAlign: "left",
                      transition: "background 0.2s ease",
                    } as React.CSSProperties
                  }
                >
                  <span
                    style={{
                      flex: "0 0 40px",
                      height: 40,
                      borderRadius: 14,
                      background: on
                        ? "color-mix(in srgb, var(--sxk) 22%, transparent)"
                        : "color-mix(in srgb, var(--c) 14%, transparent)",
                      display: "grid",
                      placeItems: "center",
                    }}
                  >
                    <Icon
                      name={habitIcon(h)}
                      size={18}
                      active={on}
                      color={on ? "var(--sxk)" : "var(--c)"}
                    />
                  </span>
                  <span
                    style={{
                      flex: 1,
                      minWidth: 0,
                      fontSize: 15,
                      fontWeight: 700,
                      lineHeight: 1.15,
                      color: on ? "var(--sxk)" : "var(--ink)",
                    }}
                  >
                    {h.name}
                  </span>
                </button>
              );
            })}
          </div>
        )}
        {ringing && selectedActive.length === 0 && (
          <p className="hp-ahint" data-ring-needs-habit>
            Add at least one habit for this routine to ring.
          </p>
        )}
      </div>

      {ringing && (
        <>
          <div className="hp-afield">
            <FieldLabel>Sound</FieldLabel>
            <div
              role="radiogroup"
              aria-label="Sound"
              onKeyDown={radioKeyHandler()}
              style={{
                borderRadius: 24,
                background: "var(--card)",
                boxShadow: "var(--hair)",
                padding: 6,
                display: "flex",
                flexDirection: "column",
                gap: 4,
              }}
            >
              {ROUTINE_SOUNDS.map((s, i) => {
                const on = d.sound === s.id;
                const stop =
                  on ||
                  (i === 0 && !ROUTINE_SOUNDS.some((x) => x.id === d.sound));
                const pl = shownPlaying === s.id;
                return (
                  <div
                    key={s.id}
                    style={{
                      display: "flex",
                      alignItems: "center",
                      gap: 6,
                      borderRadius: 18,
                      background: on ? "var(--raise)" : "transparent",
                      boxShadow: on ? "var(--raisesh)" : "none",
                      paddingRight: 6,
                    }}
                  >
                    <button
                      type="button"
                      role="radio"
                      aria-checked={on}
                      tabIndex={stop ? 0 : -1}
                      onClick={() => {
                        set({ sound: s.id });
                        if (s.notes.length > 0) {
                          play(s.id);
                        } else {
                          stopSoundPreview();
                          setPlaying(null);
                        }
                      }}
                      style={{
                        flex: 1,
                        minHeight: 56,
                        border: 0,
                        background: "transparent",
                        display: "flex",
                        alignItems: "center",
                        gap: 12,
                        padding: "0 12px",
                        cursor: "pointer",
                        textAlign: "left",
                      }}
                    >
                      <span
                        style={{
                          flex: "0 0 22px",
                          height: 22,
                          borderRadius: 11,
                          background: on ? "var(--rev)" : "transparent",
                          boxShadow: on
                            ? "none"
                            : "inset 0 0 0 2px var(--mute)",
                          display: "grid",
                          placeItems: "center",
                        }}
                      >
                        <span
                          style={{
                            width: 8,
                            height: 8,
                            borderRadius: 4,
                            background: "var(--revi)",
                            opacity: on ? 1 : 0,
                          }}
                        />
                      </span>
                      <span
                        style={{
                          display: "flex",
                          flexDirection: "column",
                          gap: 1,
                        }}
                      >
                        <span style={{ fontSize: 16, fontWeight: 700 }}>
                          {s.name}
                        </span>
                        <span
                          className="hp-muted"
                          style={{ fontSize: 14, fontWeight: 500 }}
                        >
                          {s.desc}
                        </span>
                      </span>
                    </button>
                    {s.notes.length > 0 && (
                      <button
                        type="button"
                        aria-label={`${pl ? "Stop" : "Play"} ${s.name}`}
                        onClick={() => play(s.id)}
                        className="hp-round hp-press"
                        style={{
                          width: 44,
                          height: 44,
                          borderRadius: 22,
                          background: pl
                            ? "var(--acc)"
                            : on
                              ? "var(--srf)"
                              : "var(--raise)",
                          boxShadow: pl ? "none" : "var(--hair)",
                        }}
                      >
                        {pl ? (
                          <span aria-hidden="true" className="hp-eq">
                            <span />
                            <span />
                            <span />
                          </span>
                        ) : (
                          <svg
                            width="14"
                            height="14"
                            viewBox="0 0 24 24"
                            aria-hidden="true"
                          >
                            <path d="M7 4l13 8-13 8z" fill="var(--ink)" />
                          </svg>
                        )}
                      </button>
                    )}
                  </div>
                );
              })}
            </div>
          </div>

          <div className="hp-afield">
            <FieldLabel
              right={
                <span
                  className="hp-muted"
                  style={{ fontSize: 14, fontWeight: 600 }}
                >
                  Buzzes on Android when picked
                </span>
              }
            >
              Vibration
            </FieldLabel>
            <div
              role="radiogroup"
              aria-label="Vibration"
              onKeyDown={radioKeyHandler()}
              style={{
                display: "grid",
                gridTemplateColumns: "repeat(2, minmax(0, 1fr))",
                gap: 10,
              }}
            >
              {ROUTINE_VIBES.map((v, i) => {
                const on = d.vibe === v.id;
                const stop =
                  on ||
                  (i === 0 && !ROUTINE_VIBES.some((x) => x.id === d.vibe));
                // "None" spans the row: 1 + 2 x 2, never a lone last tile.
                const none = v.pattern.length === 0;
                return (
                  <button
                    key={v.id}
                    type="button"
                    role="radio"
                    aria-checked={on}
                    tabIndex={stop ? 0 : -1}
                    aria-label={`${v.name}, ${v.desc}`}
                    data-vibe={v.id}
                    className="hp-press"
                    onClick={() => {
                      set({ vibe: v.id });
                      previewVibe(v.id);
                    }}
                    style={{
                      gridColumn: none ? "1 / -1" : undefined,
                      height: none ? 56 : 80,
                      borderRadius: 22,
                      border: 0,
                      background: on ? "var(--rev)" : "var(--card)",
                      boxShadow: on ? "none" : "var(--hair)",
                      padding: none ? "0 16px" : 14,
                      display: "flex",
                      flexDirection: none ? "row" : "column",
                      justifyContent: "space-between",
                      alignItems: none ? "center" : "flex-start",
                      cursor: "pointer",
                      textAlign: "left",
                    }}
                  >
                    <span
                      style={{
                        fontSize: 15,
                        fontWeight: 700,
                        color: on ? "var(--revi)" : "var(--ink)",
                      }}
                    >
                      {v.name}
                    </span>
                    {none ? (
                      <span
                        style={{
                          fontSize: 14,
                          fontWeight: 600,
                          color: on ? "var(--revi)" : "var(--mute)",
                        }}
                      >
                        {v.desc}
                      </span>
                    ) : (
                      <span
                        aria-hidden="true"
                        style={{
                          display: "flex",
                          alignItems: "center",
                          height: 14,
                          width: "100%",
                        }}
                      >
                        {v.segs.map(([w, isOn], k) => (
                          <span
                            key={k}
                            style={{
                              width: w,
                              height: isOn ? 12 : 0,
                              borderRadius: 4,
                              background: isOn
                                ? on
                                  ? "var(--acc)"
                                  : "var(--mute)"
                                : "transparent",
                            }}
                          />
                        ))}
                      </span>
                    )}
                  </button>
                );
              })}
            </div>
            <p className="hp-ahint">
              Routine sounds and vibration ring on the Android app.
            </p>
          </div>
        </>
      )}
    </>
  );
}

/**
 * Standalone Habit editor in a Sheet (used by Today's + button and
 * /habits/<id>'s Edit). With unsaved changes, Cancel, a tap on the backdrop
 * and Escape ask "Discard unsaved changes?" first.
 */
export function HabitEditorSheet({
  open,
  habit,
  categories,
  today,
  onClose,
  showHistoryLink = false,
  onDeleted,
}: {
  open: boolean;
  habit: Habit | null;
  categories: readonly Category[];
  today: string;
  onClose: () => void;
  showHistoryLink?: boolean;
  onDeleted?: (id: string) => void;
}) {
  const isNew = habit === null;
  const guard = useDiscardGuard(onClose);
  return (
    <Sheet
      open={open}
      onClose={guard.requestClose}
      label={isNew ? "New habit" : "Edit habit"}
      variant="auto"
      tall
    >
      {open && (
        <HabitSheetInner
          key={habit?.id ?? "new"}
          habit={habit}
          categories={categories}
          today={today}
          onClose={onClose}
          guard={guard}
          showHistoryLink={showHistoryLink}
          onDeleted={onDeleted}
        />
      )}
    </Sheet>
  );
}

type DiscardGuard = ReturnType<typeof useDiscardGuard>;

/**
 * The "Discard unsaved changes?" step between a close request and [onClose]:
 * the editor inside reports whether it has unsaved changes (setDirty); a close
 * request then either closes at once or asks first.
 */
function useDiscardGuard(onClose: () => void) {
  const [dirty, setDirty] = useState(false);
  const [asking, setAsking] = useState(false);
  return {
    asking,
    setDirty,
    requestClose: () => {
      if (dirty) setAsking(true);
      else onClose();
    },
    keepEditing: () => setAsking(false),
    discard: () => {
      setAsking(false);
      setDirty(false);
      onClose();
    },
  };
}

/** Tells [guard] whether the editor has unsaved changes, and forgets them on close. */
function useReportDirty(guard: DiscardGuard, dirty: boolean) {
  const { setDirty } = guard;
  useEffect(() => {
    setDirty(dirty);
  }, [dirty, setDirty]);
  useEffect(() => () => setDirty(false), [setDirty]);
}

function HabitSheetInner({
  habit,
  categories,
  today,
  onClose,
  guard,
  showHistoryLink,
  onDeleted,
}: {
  habit: Habit | null;
  categories: readonly Category[];
  today: string;
  onClose: () => void;
  guard: DiscardGuard;
  showHistoryLink: boolean;
  onDeleted?: (id: string) => void;
}) {
  const isNew = habit === null;
  const [orig] = useState(() => makeHabitDraft(habit));
  const [draft, setDraft] = useState<HabitDraft>(() => makeHabitDraft(habit));
  const [confirm, setConfirm] = useState(false);

  const createHabit = useCreateHabit();
  const updateHabit = useUpdateHabit();
  const archiveHabit = useArchiveHabit();
  const deleteHabit = useDeleteHabit(onDeleted);

  const busy =
    createHabit.isPending ||
    updateHabit.isPending ||
    archiveHabit.isPending ||
    deleteHabit.isPending;
  const canSave = canSaveHabitDraft(draft, orig, isNew);
  useReportDirty(guard, isHabitDraftDirty(draft, orig, isNew));

  const patch = useCallback((p: Partial<HabitDraft>) => {
    setDraft((prev) => ({ ...prev, ...p }));
  }, []);

  const save = async () => {
    if (!canSave || busy) return;
    try {
      if (isNew) {
        const input = buildHabitCreateInput(draft, today);
        await createHabit.mutateAsync(input);
        notifyDone(`${input.name} added`);
      } else {
        const changes = buildHabitUpdatePatch(draft, orig, today);
        await updateHabit.mutateAsync({ id: draft.id, changes });
        notifyDone("Habit saved");
      }
      onClose();
    } catch (error) {
      notifyProblem(
        isNew ? "Could not add habit" : "Could not save habit",
        error instanceof Error ? error.message : undefined,
      );
    }
  };

  const archive = () => {
    if (isNew || !habit) return;
    // The saved name, never an unsaved edit in the box; the toast (with
    // Undo) only once the server has archived it.
    const { id, name } = habit;
    onClose();
    archiveHabit
      .mutateAsync({ id, archived_on: today })
      .then(() =>
        notifyDone(`${name} archived`, () => {
          archiveHabit.mutate({ id, archived_on: null });
        }),
      )
      .catch(() => {
        /* useArchiveHabit already said it failed */
      });
  };

  const remove = async () => {
    if (isNew || !habit) return;
    const { id, name } = habit;
    try {
      await deleteHabit.mutateAsync(id);
      setConfirm(false);
      onClose();
      notifyDone(`${name} deleted`);
    } catch (error) {
      notifyProblem(
        "Could not delete habit",
        error instanceof Error ? error.message : undefined,
      );
    }
  };

  return (
    <div className="hp-editor">
      <EditorHeader
        title={isNew ? "New habit" : "Edit habit"}
        saveLabel={isNew ? "Add" : "Save"}
        canSave={canSave}
        busy={busy}
        onSave={() => void save()}
        onClose={guard.requestClose}
        closeLabel="Cancel"
      />
      <div className="hp-editor__body">
        <HabitEditor
          d={draft}
          set={patch}
          categories={categories}
          isNew={isNew}
          idPrefix="sheet-habit"
        />
        {!isNew && habit && (
          <div
            style={{
              display: "flex",
              flexDirection: "column",
              gap: 10,
              paddingTop: 12,
              borderTop: "1px solid var(--line)",
            }}
          >
            {showHistoryLink && (
              <Link
                href={`/habits/${habit.id}`}
                onClick={onClose}
                className="hp-abtn hp-abtn--surface hp-press"
                style={{ width: "100%" }}
              >
                <Icon name="stats" size={18} />
                View history &amp; stats
              </Link>
            )}
            {!habit.archived_on && (
              <>
                <button
                  type="button"
                  onClick={archive}
                  className="hp-abtn hp-abtn--out hp-press"
                  style={{ width: "100%" }}
                >
                  <Icon name="archive" size={18} />
                  Archive habit
                </button>
                <p className="hp-ahint" style={{ textAlign: "center" }}>
                  Hides it from Today. Its history and streaks are kept.
                </p>
              </>
            )}
            <button
              type="button"
              onClick={() => setConfirm(true)}
              className="hp-abtn hp-abtn--ghost"
              style={{ color: "var(--del)", width: "100%" }}
            >
              Delete habit
            </button>
          </div>
        )}
      </div>
      {confirm && habit && (
        <Confirm
          title={`Delete ${habit.name}?`}
          cta="Delete habit"
          keep="Keep it"
          onConfirm={remove}
          onCancel={() => setConfirm(false)}
          body="Its logs, notes and streaks are removed from Habits Pen. This can’t be undone. Archive it instead to keep its history."
        />
      )}
      {guard.asking && !confirm && (
        <DiscardConfirm
          kind="habit"
          onKeep={guard.keepEditing}
          onDiscard={guard.discard}
        />
      )}
    </div>
  );
}

/**
 * Standalone Routine editor in a Sheet (used by Today's routine pencil and
 * New button). Unsaved changes are guarded like the habit editor's.
 */
export function RoutineEditorSheet({
  open,
  category,
  habits,
  onClose,
}: {
  open: boolean;
  category: Category | null;
  habits: readonly Habit[];
  onClose: () => void;
}) {
  const isNew = category === null;
  const guard = useDiscardGuard(onClose);
  return (
    <Sheet
      open={open}
      onClose={guard.requestClose}
      label={isNew ? "New routine" : "Edit routine"}
      variant="auto"
      tall
    >
      {open && (
        <RoutineSheetInner
          key={category?.id ?? "new"}
          category={category}
          habits={habits}
          onClose={onClose}
          guard={guard}
        />
      )}
    </Sheet>
  );
}

function RoutineSheetInner({
  category,
  habits,
  onClose,
  guard,
}: {
  category: Category | null;
  habits: readonly Habit[];
  onClose: () => void;
  guard: DiscardGuard;
}) {
  const isNew = category === null;
  const [orig] = useState(() => makeRoutineDraft(category, habits));
  const [draft, setDraft] = useState<RoutineDraft>(() =>
    makeRoutineDraft(category, habits),
  );
  const [confirm, setConfirm] = useState(false);

  const createCategory = useCreateCategory();
  const updateCategory = useUpdateCategory();
  const deleteCategory = useDeleteCategory();

  const busy =
    createCategory.isPending ||
    updateCategory.isPending ||
    deleteCategory.isPending;
  const canSave = canSaveRoutineDraft(draft, orig, isNew);
  useReportDirty(guard, isRoutineDraftDirty(draft, orig, isNew));

  const patch = useCallback((p: Partial<RoutineDraft>) => {
    setDraft((prev) => ({ ...prev, ...p }));
  }, []);

  const save = async () => {
    if (!canSave || busy) return;
    try {
      if (isNew) {
        const input = buildRoutineCreateInput(draft);
        await createCategory.mutateAsync(input);
        notifyDone(`${input.name} added`);
      } else {
        const changes = buildRoutineUpdatePatch(draft, orig);
        await updateCategory.mutateAsync({ id: draft.id, ...changes });
        notifyDone("Routine saved");
      }
      onClose();
    } catch (error) {
      notifyProblem(
        isNew ? "Could not add routine" : "Could not save routine",
        error instanceof Error ? error.message : undefined,
      );
    }
  };

  const remove = async () => {
    if (isNew || !category) return;
    const { id, name } = category;
    try {
      await deleteCategory.mutateAsync(id);
      setConfirm(false);
      onClose();
      notifyDone(`${name} deleted`);
    } catch (error) {
      notifyProblem(
        "Could not delete routine",
        error instanceof Error ? error.message : undefined,
      );
    }
  };

  return (
    <div className="hp-editor">
      <EditorHeader
        title={isNew ? "New routine" : "Edit routine"}
        saveLabel={isNew ? "Add" : "Save"}
        canSave={canSave}
        busy={busy}
        onSave={() => void save()}
        onClose={guard.requestClose}
        closeLabel="Cancel"
      />
      <div className="hp-editor__body">
        <RoutineEditor
          d={draft}
          set={patch}
          habits={habits}
          idPrefix="sheet-routine"
        />
        {!isNew && (
          <div
            style={{
              display: "flex",
              flexDirection: "column",
              gap: 10,
              paddingTop: 6,
              borderTop: "1px solid var(--line)",
            }}
          >
            <button
              type="button"
              onClick={() => setConfirm(true)}
              className="hp-abtn hp-abtn--ghost"
              style={{ color: "var(--del)", width: "100%" }}
            >
              Delete routine
            </button>
          </div>
        )}
      </div>
      {confirm && category && (
        <Confirm
          title={`Delete ${category.name}?`}
          cta="Delete routine"
          keep="Keep it"
          onConfirm={remove}
          onCancel={() => setConfirm(false)}
          body="Its habits stay on Today; they just won’t ring together any more. This can’t be undone."
        />
      )}
      {guard.asking && !confirm && (
        <DiscardConfirm
          kind="routine"
          onKeep={guard.keepEditing}
          onDiscard={guard.discard}
        />
      )}
    </div>
  );
}
