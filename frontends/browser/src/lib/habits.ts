import type { DayItem, DayView, Entry, Habit, Kind } from "./api";

export const KIND_LABELS: Record<Kind, string> = {
  check: "Check-off",
  percent: "Percentage",
  avoid: "Avoid",
};

export const KIND_HELP: Record<Kind, string> = {
  check: "Done or not done. One tap.",
  percent: "Enter how much you completed, 0 to 100%.",
  avoid: "Something to stay away from. Confirm each day that you stayed clean.",
};

export const WEIGHT_LABELS: Record<number, string> = {
  1: "Low",
  2: "Medium",
  3: "High",
};

/** The weekdays a habit is due on right now (its latest schedule segment). */
export function currentWeekdays(habit: Habit): number {
  return habit.schedule[habit.schedule.length - 1]?.weekdays ?? 127;
}

/**
 * Whether the habit was due on [day], following its schedule as it was then.
 * The same rule as the backend's scoring Plan; used to mark a habit's calendar.
 */
export function isScheduled(habit: Habit, day: string): boolean {
  if (day < habit.start_date) return false;
  if (habit.archived_on && day >= habit.archived_on) return false;
  const segments = [...habit.schedule].sort((a, b) =>
    a.start.localeCompare(b.start),
  );
  let mask = segments[0]?.weekdays ?? 127;
  for (const segment of segments) {
    if (segment.start > day) break;
    mask = segment.weekdays;
  }
  const [y, m, d] = day.split("-").map(Number);
  const weekday = (new Date(y, m - 1, d).getDay() + 6) % 7;
  return ((mask >> weekday) & 1) === 1;
}

// The same rules as the backend's scoring module, used to update the screen
// instantly while a change is being saved.

export function isSuccess(
  kind: Kind,
  value: number | null | undefined,
): boolean {
  if (value === null || value === undefined) return false;
  return kind === "percent" ? value > 0 : value >= 100;
}

/**
 * Whether a habit needs nothing more on a day: ticked, at 100%, or an avoid
 * habit logged either way. Finished habits move down to the Done section.
 * (Display only; scores and streaks follow the rules above.)
 */
export function isFinished(
  kind: Kind,
  value: number | null | undefined,
): boolean {
  if (value === null || value === undefined) return false;
  return kind === "avoid" || value >= 100;
}

/**
 * numerator / denominator rounded to one decimal, halves rounding up. Done in
 * whole numbers so this matches the server and the phone app exactly.
 */
export function oneDecimal(numerator: number, denominator: number): number {
  return Math.floor((20 * numerator + denominator) / (2 * denominator)) / 10;
}

/** What logging does to one habit on a day: set a value (and maybe its note), or back to "not logged". */
export type LogChange = { value: number; note?: string } | { clear: true };

/** The day's entry for a habit after [change]; a note that is not given is kept. */
function entryAfter(
  item: DayItem,
  day: string,
  change: LogChange,
): Entry | null {
  if ("clear" in change) return null;
  return {
    habit_id: item.habit.id,
    day,
    value: change.value,
    note: change.note ?? item.entry?.note ?? "",
  };
}

/**
 * The day as it will be once [change] to one habit is saved, with its score
 * and counts worked out again. Shown at once, while the server is still
 * being told. A habit that is not on the day leaves it as it was.
 * Clearing an entry logged on an unscheduled day removes the item immediately
 * so due/score don't temporarily inflate with a phantom value=0 entry.
 */
export function applyLogChange(
  view: DayView,
  habitId: string,
  change: LogChange,
): DayView {
  const items: DayItem[] = [];
  for (const item of view.items) {
    if (item.habit.id !== habitId) {
      items.push(item);
      continue;
    }
    const nextEntry = entryAfter(item, view.day, change);
    if (nextEntry === null && !isScheduled(item.habit, view.day)) {
      continue;
    }
    items.push({ ...item, entry: nextEntry });
  }
  return summarize(view, items);
}

/**
 * The day with one habit's entry put back to [entry], for when saving a
 * change failed. Only that habit is touched, so changes made to other habits
 * in the meantime stay. Re-inserts an unscheduled habit if it was removed by
 * an optimistic clear.
 */
export function restoreEntry(
  view: DayView,
  habitId: string,
  entry: Entry | null,
  habit?: Habit,
  index?: number,
): DayView {
  let found = false;
  const items = view.items.map((item) => {
    if (item.habit.id !== habitId) return item;
    found = true;
    return { ...item, entry };
  });
  if (!found && entry !== null && habit) {
    const insertAt =
      index !== undefined
        ? Math.max(0, Math.min(items.length, index))
        : items.length;
    items.splice(insertAt, 0, { habit, entry });
  }
  return summarize(view, items);
}

export function summarize(day: DayView, items: DayItem[]): DayView {
  const totalWeight = items.reduce((sum, item) => sum + item.habit.weight, 0);
  const earned = items.reduce(
    (sum, item) => sum + item.habit.weight * (item.entry?.value ?? 0),
    0,
  );
  const complete = items.filter(
    (item) => (item.entry?.value ?? 0) >= 100,
  ).length;
  return {
    ...day,
    items,
    due: items.length,
    logged: items.filter((item) => item.entry !== null).length,
    done: items.filter((item) => isSuccess(item.habit.kind, item.entry?.value))
      .length,
    complete,
    score: totalWeight === 0 ? null : oneDecimal(earned, totalWeight),
    is_perfect: items.length > 0 && complete === items.length,
  };
}
