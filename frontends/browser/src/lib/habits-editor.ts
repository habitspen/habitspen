// Pure state & API mapping helpers for the Habits Pen habit and routine editors.
// Kept free of React so every rule (colour mapping, long-name caps, dirty
// detection, multi-routine payloads, next-routine subtitle) is unit-tested.

import type {
  Category,
  CategoryInput,
  Group,
  Habit,
  HabitIcon,
  HabitInput,
  Kind,
  RoutineIcon,
  RoutineSound,
  RoutineVibration,
  TileSize,
} from "./api";
import { currentWeekdays } from "./habits";
import {
  clockOf,
  clockToMins,
  daysText,
  daysToMask,
  DEFAULT_ROUTINE_SOUND,
  DEFAULT_ROUTINE_VIBE,
  type HpColorKey,
  isHabitIcon,
  isRoutineIcon,
  maskToDays,
  minsToClock,
  normalizeColor,
  normalizeRoutineSound,
  normalizeRoutineVibe,
  routineAlertText,
  routineWeekdays,
  timeText,
  WEIGHT_LABEL,
} from "./hp-days";
import { habitCategoryIds, inDayOrder, minuteOf } from "./routine";

export const HABIT_NAME_MAX = 60;
export const HABIT_NAME_SERVER_MAX = 100;
export const ROUTINE_NAME_MAX = 40;
export const ROUTINE_NAME_SERVER_MAX = 60;
/** Description: typing stops at 100; the server keeps up to 2000 (schemas.py Description), so an older, longer one stays saveable. */
export const HABIT_DESCRIPTION_MAX = 100;
export const HABIT_DESCRIPTION_SERVER_MAX = 2000;

export const ALL_DAYS = [1, 1, 1, 1, 1, 1, 1] as const;

export interface HabitDraft {
  id: string;
  name: string;
  /** Optional one-line cue or goal ("" when none). */
  description: string;
  /** Saved icon on the server, or "" when unset (automatic icon). */
  icon: HabitIcon;
  color: HpColorKey;
  kind: Kind;
  weight: 1 | 2 | 3;
  /** Monday-first 0/1 flags. */
  days: number[];
  reminder: boolean;
  /** Minutes after midnight for the habit's own reminder. */
  mins: number;
  tileSize: TileSize;
  /** Ordered routine ids this habit belongs to. */
  routineIds: string[];
  /** Its group, or null (none). */
  groupId: string | null;
  /** A new group to make with this habit on Save, or null (G21). */
  newGroupName: string | null;
}

export interface RoutineDraft {
  id: string;
  name: string;
  /** Whether the routine has a start time (A1: switch in editor, on by default for new). */
  hasTime: boolean;
  /** Minutes after midnight when hasTime is true. */
  mins: number;
  /** Whether the routine has an optional end time (only active while hasTime is true). */
  hasEndTime: boolean;
  /** Minutes after midnight when hasTime and hasEndTime are true. */
  endMins: number;
  /** Explicit routine icon, or "" for automatic from start_time. */
  icon: RoutineIcon;
  color: HpColorKey;
  /** Monday-first 0/1 flags for when the routine rings (all 0 = muted). */
  days: number[];
  sound: RoutineSound;
  vibe: RoutineVibration;
  /** Habit ids in this routine (archived habits included so editing preserves them). */
  habitIds: string[];
}

/**
 * Length as the server counts it (Python len(): Unicode code points), so an
 * emoji counts once, not as its two UTF-16 halves. Matches the phone's
 * `runes.length`.
 */
export function textLength(text: string): number {
  return Array.from(text).length;
}

/** The first [max] code points of [text], never half of an emoji. */
function takeCodePoints(text: string, max: number): string {
  return Array.from(text).slice(0, max).join("");
}

/**
 * Cap new name input at [softMax] code points (60 for habits, 40 for
 * routines), while allowing an existing longer name (up to the server's
 * [hardMax]) to stay intact or be shortened without truncating it on open.
 * Counts and cuts by code points, so an emoji is never split into an unpaired
 * surrogate (matches the phone's hpClampEditorName).
 */
export function clampEditorName(
  next: string,
  prev: string,
  softMax: number,
  hardMax: number,
): string {
  const nextLen = textLength(next);
  if (nextLen <= softMax) return next;
  const prevLen = textLength(prev);
  if (prevLen > softMax && nextLen <= prevLen) {
    return takeCodePoints(next, hardMax);
  }
  // Already at the cap: refuse the extra text (never cut the end off).
  if (prevLen >= softMax) return takeCodePoints(prev, hardMax);
  return takeCodePoints(next, softMax);
}

/**
 * The note under a name box whose saved name is longer than new names may be
 * (an older or synced name): it can stay or be shortened, not grown.
 */
export function longNameCaption(name: string, softMax: number): string | null {
  return textLength(name) > softMax
    ? `Longer than ${softMax} characters. You can keep it or shorten it.`
    : null;
}

/** Initial draft for creating or editing a habit. */
/**
 * The editor's starting point for [habit] (null: a new one). [groupIds],
 * the live groups: a habit in a group that no longer exists starts with none.
 */
export function makeHabitDraft(
  habit: Habit | null,
  groupIds?: ReadonlySet<string>,
): HabitDraft {
  if (!habit) {
    return {
      id: "",
      name: "",
      description: "",
      icon: "sun",
      color: "blue",
      kind: "check",
      weight: 2,
      days: [...ALL_DAYS],
      reminder: false,
      mins: 8 * 60, // 8:00 AM
      // New habits get a full-width tile on Today (owner, 16 Dec 2026).
      tileSize: "wide",
      routineIds: [],
      groupId: null,
      newGroupName: null,
    };
  }
  const groupId = habit.group_id ?? null;
  const remMins = clockToMins(habit.reminder_time);
  const weight =
    habit.weight === 1 || habit.weight === 3 ? habit.weight : (2 as const);
  return {
    id: habit.id,
    name: habit.name,
    description: habit.description ?? "",
    icon: isHabitIcon(habit.icon) ? habit.icon : "",
    color: normalizeColor(habit.color, "blue"),
    kind: habit.kind,
    weight,
    days: maskToDays(currentWeekdays(habit)),
    reminder: remMins !== null,
    mins: remMins ?? 8 * 60,
    tileSize: habit.tile_size === "wide" ? "wide" : "compact",
    routineIds: habitCategoryIds(habit),
    groupId:
      groupId !== null && (!groupIds || groupIds.has(groupId)) ? groupId : null,
    newGroupName: null,
  };
}

/** Initial draft for creating or editing a routine. */
export function makeRoutineDraft(
  category: Category | null,
  habits: readonly Habit[],
): RoutineDraft {
  if (!category) {
    return {
      id: "",
      name: "",
      hasTime: true,
      mins: 19 * 60, // 7:00 PM (matches handoff openRoutine(null): 1140)
      hasEndTime: false,
      endMins: 20 * 60,
      icon: "",
      color: "yellow",
      days: [...ALL_DAYS],
      sound: DEFAULT_ROUTINE_SOUND,
      vibe: DEFAULT_ROUTINE_VIBE,
      habitIds: [],
    };
  }
  const parsed = clockToMins(category.start_time);
  const parsedEnd = parsed !== null ? clockToMins(category.end_time) : null;
  const mins = parsed ?? 12 * 60; // 12:00 PM if the user switches Start time on
  const memberIds = habits
    .filter((h) => habitCategoryIds(h).includes(category.id))
    .map((h) => h.id);
  return {
    id: category.id,
    name: category.name,
    hasTime: parsed !== null,
    mins,
    hasEndTime: parsed !== null && parsedEnd !== null,
    endMins: parsedEnd ?? (mins + 60) % 1440,
    icon: isRoutineIcon(category.icon) ? category.icon : "",
    color: normalizeColor(category.color, "gray"),
    days: maskToDays(routineWeekdays(category)),
    sound: normalizeRoutineSound(category.sound),
    vibe: normalizeRoutineVibe(category.vibration),
    habitIds: memberIds,
  };
}

/** Effective end_time ("HH:MM" or null) for a routine draft. */
export function effectiveRoutineEndTime(
  draft: Pick<RoutineDraft, "hasTime" | "hasEndTime" | "endMins">,
): string | null {
  return draft.hasTime && draft.hasEndTime ? minsToClock(draft.endMins) : null;
}

function sameSet(a: readonly string[], b: readonly string[]): boolean {
  if (a.length !== b.length) return false;
  const set = new Set(a);
  return b.every((id) => set.has(id));
}

export function isHabitDraftDirty(
  draft: HabitDraft,
  orig: HabitDraft,
  isNew: boolean,
): boolean {
  if (isNew) return draft.name.trim().length > 0;
  return (
    draft.name.trim() !== orig.name.trim() ||
    draft.description.trim() !== orig.description.trim() ||
    draft.icon !== orig.icon ||
    draft.color !== orig.color ||
    draft.weight !== orig.weight ||
    daysToMask(draft.days) !== daysToMask(orig.days) ||
    draft.reminder !== orig.reminder ||
    (draft.reminder && draft.mins !== orig.mins) ||
    draft.tileSize !== orig.tileSize ||
    !sameSet(draft.routineIds, orig.routineIds) ||
    draft.groupId !== orig.groupId ||
    draft.newGroupName !== null
  );
}

export function canSaveHabitDraft(
  draft: HabitDraft,
  orig: HabitDraft,
  isNew: boolean,
): boolean {
  const trimmed = draft.name.trim();
  if (trimmed.length === 0 || textLength(trimmed) > HABIT_NAME_SERVER_MAX) {
    return false;
  }
  if (textLength(draft.description.trim()) > HABIT_DESCRIPTION_SERVER_MAX) {
    return false;
  }
  if (daysToMask(draft.days) === 0) return false;
  return isHabitDraftDirty(draft, orig, isNew);
}

export function isRoutineDraftDirty(
  draft: RoutineDraft,
  orig: RoutineDraft,
  isNew: boolean,
): boolean {
  if (isNew) return draft.name.trim().length > 0;
  return (
    draft.name.trim() !== orig.name.trim() ||
    draft.color !== orig.color ||
    draft.icon !== orig.icon ||
    draft.hasTime !== orig.hasTime ||
    effectiveRoutineEndTime(draft) !== effectiveRoutineEndTime(orig) ||
    (draft.hasTime &&
      (draft.mins !== orig.mins ||
        daysToMask(draft.days) !== daysToMask(orig.days) ||
        draft.sound !== orig.sound ||
        draft.vibe !== orig.vibe)) ||
    !sameSet(draft.habitIds, orig.habitIds)
  );
}

export function canSaveRoutineDraft(
  draft: RoutineDraft,
  orig: RoutineDraft,
  isNew: boolean,
): boolean {
  const trimmed = draft.name.trim();
  if (trimmed.length === 0 || textLength(trimmed) > ROUTINE_NAME_SERVER_MAX) {
    return false;
  }
  return isRoutineDraftDirty(draft, orig, isNew);
}

/** Build the POST /api/habits body from a new habit draft. */
export function buildHabitCreateInput(
  draft: HabitDraft,
  today: string,
): HabitInput {
  return {
    name: draft.name.trim(),
    description: draft.description.trim(),
    kind: draft.kind,
    weight: draft.weight,
    weekdays: daysToMask(draft.days),
    reminder_time: draft.reminder ? minsToClock(draft.mins) : null,
    color: draft.color,
    icon: draft.icon,
    tile_size: draft.tileSize,
    category_id: draft.routineIds[0] ?? null,
    category_ids: draft.routineIds,
    // A new group is made after the habit, with it inside.
    group_id: draft.newGroupName === null ? draft.groupId : null,
    start_date: today,
  };
}

/**
 * Build the PATCH /api/habits/{id} body for an existing habit.
 * Sends only what changed: description (trimmed; "" clears it) only when it
 * was edited, start_date never; weekdays + effective_from only when the
 * weekday mask actually changed.
 */
export function buildHabitUpdatePatch(
  draft: HabitDraft,
  orig: HabitDraft,
  today: string,
): Record<string, unknown> {
  const changes: Record<string, unknown> = {};
  if (draft.name.trim() !== orig.name.trim()) changes.name = draft.name.trim();
  if (draft.description.trim() !== orig.description.trim()) {
    changes.description = draft.description.trim();
  }
  if (draft.icon !== orig.icon) changes.icon = draft.icon;
  if (draft.color !== orig.color) changes.color = draft.color;
  if (draft.weight !== orig.weight) changes.weight = draft.weight;
  if (draft.tileSize !== orig.tileSize) changes.tile_size = draft.tileSize;
  const nextMask = daysToMask(draft.days);
  if (nextMask !== daysToMask(orig.days)) {
    changes.weekdays = nextMask;
    changes.effective_from = today;
  }
  const nextRem = draft.reminder ? minsToClock(draft.mins) : null;
  const origRem = orig.reminder ? minsToClock(orig.mins) : null;
  if (nextRem !== origRem) changes.reminder_time = nextRem;
  if (!sameSet(draft.routineIds, orig.routineIds)) {
    changes.category_ids = draft.routineIds;
    changes.category_id = draft.routineIds[0] ?? null;
  }
  // A new group moves the habit in once it's made (after this patch).
  if (draft.newGroupName === null && draft.groupId !== orig.groupId) {
    changes.group_id = draft.groupId;
  }
  return changes;
}

/** Build the POST /api/categories body from a routine draft. */
export function buildRoutineCreateInput(draft: RoutineDraft): CategoryInput {
  return {
    name: draft.name.trim(),
    color: draft.color,
    start_time: draft.hasTime ? minsToClock(draft.mins) : null,
    end_time: effectiveRoutineEndTime(draft),
    icon: draft.icon,
    weekdays: daysToMask(draft.days),
    sound: draft.sound,
    vibration: draft.vibe,
    habit_ids: draft.habitIds,
  };
}

/** Build the PATCH /api/categories/{id} body from a routine draft. */
export function buildRoutineUpdatePatch(
  draft: RoutineDraft,
  orig: RoutineDraft,
): Partial<CategoryInput> {
  const changes: Partial<CategoryInput> = {};
  if (draft.name.trim() !== orig.name.trim()) changes.name = draft.name.trim();
  if (draft.color !== orig.color) changes.color = draft.color;
  if (draft.icon !== orig.icon) changes.icon = draft.icon;
  const nextTime = draft.hasTime ? minsToClock(draft.mins) : null;
  const origTime = orig.hasTime ? minsToClock(orig.mins) : null;
  if (nextTime !== origTime) changes.start_time = nextTime;
  const nextEnd = effectiveRoutineEndTime(draft);
  const origEnd = effectiveRoutineEndTime(orig);
  if (nextEnd !== origEnd) changes.end_time = nextEnd;
  if (draft.hasTime) {
    const nextMask = daysToMask(draft.days);
    if (nextMask !== daysToMask(orig.days)) changes.weekdays = nextMask;
    if (draft.sound !== orig.sound) changes.sound = draft.sound;
    if (draft.vibe !== orig.vibe) changes.vibration = draft.vibe;
  }
  if (!sameSet(draft.habitIds, orig.habitIds)) {
    changes.habit_ids = draft.habitIds;
  }
  return changes;
}

/**
 * What picking [choice] in the Icon grid changes. A habit with no saved icon
 * (icon "") shows its automatic icon as picked; tapping that same icon again
 * changes nothing, so the editor never claims unsaved changes it can't show.
 */
export function iconPick(
  draft: Pick<HabitDraft, "icon">,
  choice: Exclude<HabitIcon, "">,
  shown: string,
): Partial<HabitDraft> | null {
  if (choice === draft.icon || choice === shown) return null;
  return { icon: choice };
}

/** [items] with the item at [from] moved to [to] (clamped to the list). */
export function moveItem<T>(
  items: readonly T[],
  from: number,
  to: number,
): T[] {
  const next = [...items];
  if (from < 0 || from >= next.length) return next;
  const target = Math.max(0, Math.min(next.length - 1, to));
  if (target === from) return next;
  const [item] = next.splice(from, 1);
  next.splice(target, 0, item);
  return next;
}

/**
 * [order] with [id] moved to just before (or, [after], just after)
 * [targetId]: how Today's Edit layout moves a tile past its neighbour while
 * habits that day doesn't show keep their places in the full order.
 */
export function moveNextTo(
  order: readonly string[],
  id: string,
  targetId: string,
  after: boolean,
): string[] {
  if (id === targetId || !order.includes(id) || !order.includes(targetId)) {
    return [...order];
  }
  const rest = order.filter((x) => x !== id);
  rest.splice(rest.indexOf(targetId) + (after ? 1 : 0), 0, id);
  return rest;
}

/**
 * The full order to send to POST /api/habits/reorder once the active habits
 * are in [activeOrder]: those first, then every other habit (archived ones)
 * in its current order, so all get positions 0, 1, 2, ... (the server and the
 * phone's Repository.reorderHabits both number them in list order).
 */
export function reorderedHabitIds(
  habits: readonly Pick<Habit, "id">[],
  activeOrder: readonly string[],
): string[] {
  const known = new Set(habits.map((h) => h.id));
  const active = activeOrder.filter((id) => known.has(id));
  const placed = new Set(active);
  return [
    ...active,
    ...habits.filter((h) => !placed.has(h.id)).map((h) => h.id),
  ];
}

/**
 * Routines subtitle line: "3 routines · next Midday reset at 1:00 PM".
 * Filters to timed routines that ring today (weekdays bit set, never muted)
 * and have at least one active habit when [habits] is provided.
 */
export function routinesSubtitle(
  categories: readonly Category[],
  nowMins: number,
  todayWeekday?: number,
  habits?: readonly Habit[],
): string {
  const count = `${categories.length} ${categories.length === 1 ? "routine" : "routines"}`;
  const ordered = inDayOrder([...categories]);
  let activeRoutineIds: Set<string> | null = null;
  if (habits !== undefined) {
    activeRoutineIds = new Set<string>();
    for (const h of habits) {
      if (h.archived_on) continue;
      for (const cid of habitCategoryIds(h)) {
        activeRoutineIds.add(cid);
      }
    }
  }
  const next = ordered.find((c) => {
    const m = minuteOf(c.start_time);
    if (m === null || m <= nowMins) return false;
    const mask = routineWeekdays(c);
    if (mask === 0) return false;
    if (todayWeekday !== undefined && ((mask >> todayWeekday) & 1) === 0) {
      return false;
    }
    if (activeRoutineIds !== null && !activeRoutineIds.has(c.id)) {
      return false;
    }
    return true;
  });
  if (!next) return count;
  const m = minuteOf(next.start_time)!;
  return `${count} · next ${next.name} at ${timeText(m)}`;
}

/**
 * Formats a routine's start and optional end time for Tiles rows and Snap Card
 * previews: "7:00–9:00 AM", "11:30 AM–1:00 PM", "7:00 AM", or "Any".
 */
export function formatRoutineTimeRange(
  startTime: string | null | undefined,
  endTime?: string | null | undefined,
): string {
  const startMins = clockToMins(startTime);
  if (startMins === null) return "Any";
  const s = clockOf(startMins);
  const endMins = clockToMins(endTime);
  if (endMins === null) return `${s.clock} ${s.ampm}`;
  const e = clockOf(endMins);
  return s.ampm === e.ampm
    ? `${s.clock}–${e.clock} ${e.ampm}`
    : `${s.clock} ${s.ampm}–${e.clock} ${e.ampm}`;
}

/** Inline weekday label after "rings " on Tiles routine rows. */
export function ringDaysLabel(mask: number): string {
  const text = daysText(maskToDays(mask));
  if (text === "Every day") return "every day";
  if (text === "Weekdays") return "Mon–Fri";
  if (text === "Weekends") return "Sat–Sun";
  return text;
}

/**
 * The one-line summary on the habit editor's closed "More options" fold
 * (matches the phone's habit_form_screen.dart): importance, routines,
 * reminder, and "note" when there is a description.
 */
export function habitMoreSummary(
  draft: Pick<
    HabitDraft,
    "weight" | "routineIds" | "reminder" | "mins" | "description"
  > &
    Partial<Pick<HabitDraft, "groupId" | "newGroupName">>,
  categories: readonly Category[],
  groups: readonly Pick<Group, "id" | "name">[] = [],
): string {
  const picked = inDayOrder([...categories]).filter((r) =>
    draft.routineIds.includes(r.id),
  );
  const groupName =
    draft.newGroupName ?? groups.find((g) => g.id === draft.groupId)?.name;
  return [
    `${WEIGHT_LABEL[draft.weight]} importance`,
    ...(groupName ? [groupName] : []),
    picked.length === 0 ? "no routine" : picked.map((r) => r.name).join(", "),
    draft.reminder ? `reminder ${timeText(draft.mins)}` : "no reminder",
    ...(draft.description.trim() ? ["note"] : []),
  ].join(" · ");
}

/**
 * The one-line summary on the routine editor's closed "More options" fold
 * (shown only while the routine has a start time; matches the phone's
 * collection_sheet.dart): end time, ring days, and its sound and vibration.
 */
export function routineMoreSummary(
  draft: Pick<
    RoutineDraft,
    "hasTime" | "hasEndTime" | "endMins" | "days" | "sound" | "vibe"
  >,
): string {
  const mask = daysToMask(draft.days);
  const ringing = draft.hasTime && mask > 0;
  return [
    ...(draft.hasEndTime ? [`until ${timeText(draft.endMins)}`] : []),
    mask === 0 ? "won’t ring" : daysText(draft.days),
    ...(ringing ? [routineAlertText(draft.sound, draft.vibe)] : []),
  ].join(" · ");
}

/** Index of the group holding icon [value] (the first group when none does). */
export function iconGroupIndex(
  groups: readonly { icons: readonly { name: string }[] }[],
  value: string,
): number {
  const i = groups.findIndex((g) => g.icons.some((c) => c.name === value));
  return i < 0 ? 0 : i;
}
