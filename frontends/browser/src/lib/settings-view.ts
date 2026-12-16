// What Settings shows, worked out from the server's data as plain functions
// (components/settings/settings-screen.tsx draws it): the reminders list, the
// order of signed-in devices, the form checks, and a few words.

import type { Category, DeviceSession, Habit } from "./api";
import type { ThemeId } from "./appearance";
import { currentWeekdays } from "./habits";
import {
  clockOf,
  clockToMins,
  daysText,
  maskToDays,
  paletteEntry,
  routineSoundEntry,
  routineWeekdays,
} from "./hp-days";
import { habitCategoryIds } from "./routine";

export interface RingRow {
  id: string;
  kind: "routine" | "habit";
  targetId: string;
  /** "9:30" and "PM": the design sets the AM/PM smaller. */
  clock: string;
  ampm: "AM" | "PM";
  /** The routine's or habit's colour (light mode deep tone). */
  color: string;
  /** The routine's or habit's colour brightened for dark themes. */
  colorDark: string;
  name: string;
  /** "Routine · Sunrise · every day" or "Habit reminder · Mon, Wed, Fri". */
  sub: string;
}

function lowerDaysPhrase(days: string): string {
  const lower = /^(Every day|Weekdays|Weekends|No days)$|days a week$/.test(
    days,
  );
  return lower ? days.charAt(0).toLowerCase() + days.slice(1) : days;
}

/**
 * Notifications › "What rings": every routine that rings (has a start time,
 * at least one day picked, and at least one active habit) and every active
 * habit with its own reminder, in time order, each with its days.
 */
export function ringsList(
  habits: readonly Habit[],
  categories: readonly Category[] = [],
): RingRow[] {
  const activeHabits = habits.filter((habit) => !habit.archived_on);
  const nonEmptyCategoryIds = new Set<string>();
  for (const h of activeHabits) {
    for (const cid of habitCategoryIds(h)) {
      nonEmptyCategoryIds.add(cid);
    }
  }

  type Entry = {
    id: string;
    kind: "routine" | "habit";
    targetId: string;
    mins: number;
    kindOrder: number;
    name: string;
    color: string;
    colorDark: string;
    sub: string;
  };

  const rows: Entry[] = [];

  for (const cat of categories) {
    const mins = clockToMins(cat.start_time);
    const mask = routineWeekdays(cat);
    if (mins === null || mask === 0 || !nonEmptyCategoryIds.has(cat.id)) {
      continue;
    }
    const sound = routineSoundEntry(cat.sound);
    const days = lowerDaysPhrase(daysText(maskToDays(mask)));
    const entry = paletteEntry(cat.color, "gray");
    rows.push({
      id: `routine:${cat.id}`,
      kind: "routine",
      targetId: cat.id,
      mins,
      kindOrder: 0,
      name: cat.name,
      color: entry.color,
      colorDark: entry.dark,
      sub: `Routine · ${sound.name} · ${days}`,
    });
  }

  for (const habit of activeHabits) {
    const mins = clockToMins(habit.reminder_time);
    if (mins === null) continue;
    const days = lowerDaysPhrase(daysText(maskToDays(currentWeekdays(habit))));
    const entry = paletteEntry(habit.color);
    rows.push({
      id: habit.id,
      kind: "habit",
      targetId: habit.id,
      mins,
      kindOrder: 1,
      name: habit.name,
      color: entry.color,
      colorDark: entry.dark,
      sub: `Habit reminder · ${days}`,
    });
  }

  return rows
    .sort(
      (a, b) =>
        a.mins - b.mins ||
        a.kindOrder - b.kindOrder ||
        a.name.localeCompare(b.name),
    )
    .map(({ id, kind, targetId, mins, color, colorDark, name, sub }) => {
      const { clock, ampm } = clockOf(mins);
      return { id, kind, targetId, clock, ampm, color, colorDark, name, sub };
    });
}

/** Signed-in devices: this one first, then the most recently used. */
export function sortedSessions(
  sessions: readonly DeviceSession[],
): DeviceSession[] {
  return [...sessions].sort(
    (a, b) =>
      Number(b.current) - Number(a.current) || b.last_used_at - a.last_used_at,
  );
}

/** "1 device signed in", "3 devices signed in". */
export function devicesText(count: number): string {
  return `${count} ${count === 1 ? "device" : "devices"} signed in`;
}

/** Save is on whenever the trimmed name differs from the saved name (clearing to "" is allowed). */
export function nameSaveable(draft: string, saved: string): boolean {
  return draft.trim() !== saved.trim();
}

/** The password form's one error line (the design's words), or null. */
export function passwordProblem(next: string, repeat: string): string | null {
  if (next.length > 0 && next.length < 8) return "Use at least 8 characters.";
  if (repeat.length > 0 && next !== repeat) return "The passwords don’t match.";
  return null;
}

/** Whether "Change password" may be pressed. */
export function passwordReady(
  current: string,
  next: string,
  repeat: string,
): boolean {
  return current.length > 0 && next.length >= 8 && next === repeat;
}

/** A plausible email address (the server checks it properly). */
export function emailValid(email: string): boolean {
  const trimmed = email.trim();
  if (!trimmed || /\s/.test(trimmed)) return false;
  const at = trimmed.indexOf("@");
  if (at <= 0 || at !== trimmed.lastIndexOf("@")) return false;
  const domain = trimmed.slice(at + 1);
  const labels = domain.split(".");
  return labels.length >= 2 && labels.every((l) => l.length > 0);
}

/** Shown under the box while typing: spaces, or more than one "@". */
export function emailLooksWrong(email: string): boolean {
  const value = email.trim();
  return /\s/.test(value) || (value.match(/@/g) ?? []).length > 1;
}

/** The name the server gives an export (backend/app/routers/stats.py, _filename). */
export function exportFileName(
  extension: "json" | "csv" | "journal-csv",
  now: Date = new Date(),
): string {
  const y = now.getUTCFullYear();
  const m = String(now.getUTCMonth() + 1).padStart(2, "0");
  const d = String(now.getUTCDate()).padStart(2, "0");
  if (extension === "journal-csv") {
    return `habits-journal-${y}${m}${d}.csv`;
  }
  return `habits-export-${y}${m}${d}.${extension}`;
}

export function devicesHeading(used: number, limit = 16): string {
  return `Signed-in devices · ${used} of ${limit}`;
}

export interface ThemeOption {
  id: ThemeId;
  name: string;
  desc: string;
}

export const THEME_OPTIONS: readonly ThemeOption[] = [
  { id: "light", name: "Light", desc: "Grey mist" },
  { id: "dark", name: "Dark", desc: "Graphite" },
  { id: "black", name: "Black", desc: "True black for OLED" },
  {
    id: "glass",
    name: "Liquid Glass",
    desc: "Frosted, see-through",
  },
];

export function themeLabel(theme: ThemeId): string {
  return THEME_OPTIONS.find((t) => t.id === theme)?.name ?? "Light";
}
