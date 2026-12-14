// Today's collections as a timeline (the owner's choice, 24 November 2026).
// The phone app has the same rules in frontends/mobile/lib/data/routine.dart;
// routine.test.ts and its test/routine_test.dart check the same cases
// (shared/routine-cases.json).

import type { Category, DayItem, Habit } from "./api";
import { isFinished } from "./habits";

/** Deduplicated routine ids this habit belongs to (falling back to category_id). */
export function habitCategoryIds(
  habit: Pick<Habit, "category_id" | "category_ids">,
): string[] {
  const raw =
    habit.category_ids && habit.category_ids.length > 0
      ? habit.category_ids
      : habit.category_id
        ? [habit.category_id]
        : [];
  return [...new Set(raw)];
}

/** Minutes since midnight of an "HH:MM" time, or null. */
export function minuteOf(time: string | null | undefined): number | null {
  if (!time || !/^\d\d:\d\d$/.test(time)) return null;
  return Number(time.slice(0, 2)) * 60 + Number(time.slice(3));
}

/** Minutes since midnight of [date] in local time. */
export function minuteOfDay(date: Date): number {
  return date.getHours() * 60 + date.getMinutes();
}

/** "now": the collection under way (the latest whose time has come);
 * "next": the next one still to do. */
export type StopMark = "none" | "now" | "next";

/** One collection on the day's timeline, with the habits due in it. */
export interface RoutineStop {
  /** Null for the habits that have no collection ("Other"). */
  category: Category | null;
  items: DayItem[];
  mark: StopMark;
  /** Its time has gone by: a later collection has started, or the day shown
   * is over. One with habits left then says how many. */
  passed: boolean;
  /** The stop that stands out: "Now", or "Next" when nothing is under way. */
  featured: boolean;
  finished: number;
  total: number;
}

export const isComplete = (stop: RoutineStop) => stop.finished === stop.total;

function stableByTime<T>(list: T[], minute: (item: T) => number): T[] {
  return list
    .map((item, index) => ({ item, index }))
    .sort((a, b) => minute(a.item) - minute(b.item) || a.index - b.index)
    .map(({ item }) => item);
}

/**
 * Collections in the timeline's order: those with a start time by their
 * time, then the rest in their own order (the server sends them by position).
 */
export function inDayOrder(categories: Category[]): Category[] {
  const timed = categories.filter((c) => minuteOf(c.start_time) !== null);
  return [
    ...stableByTime(timed, (c) => minuteOf(c.start_time)!),
    ...categories.filter((c) => minuteOf(c.start_time) === null),
  ];
}

/**
 * The routine whose time it is at [minute] (minutes since midnight, today
 * only), as an index into [routines] (Today's cards, in day order), for the
 * "Current" button (the owner's choice, 12 December 2026). Unlike
 * [routine]'s Now/Next it ignores whether the habits are done and honours
 * an end time:
 *
 * 1. Only routines with habits due count ([due], ids), unless none have any.
 * 2. Current: started (start <= now) and not yet ended (no end time, an end
 *    equal to the start, or now before the end; an end before the start runs
 *    past midnight, so it lasts until midnight). The latest start wins.
 * 3. Else the next routine to start (before the first, or in a gap).
 * 4. Else the one that started last (after the day's last routine).
 *
 * Null when no counted routine has a start time: callers then use the
 * featured card, else the first. Mirrors routine.dart's currentRoutineIndex.
 */
export function currentRoutineIndex(
  routines: Pick<Category, "id" | "start_time" | "end_time">[],
  minute: number,
  due?: Set<string>,
): number | null {
  let pool = routines
    .map((_, i) => i)
    .filter((i) => !due || due.has(routines[i].id));
  if (pool.length === 0) pool = routines.map((_, i) => i);
  const timed = pool.filter((i) => minuteOf(routines[i].start_time) !== null);
  if (timed.length === 0) return null;

  const startOf = (i: number) => minuteOf(routines[i].start_time)!;
  const runsAt = (i: number) => {
    const start = startOf(i);
    if (start > minute) return false;
    const end = minuteOf(routines[i].end_time);
    if (end === null || end <= start) return true;
    return minute < end;
  };
  // The first of equal candidates wins, so ties follow the cards' order.
  const best = (
    candidates: number[],
    better: (a: number, b: number) => boolean,
  ): number | null => {
    let pick: number | null = null;
    for (const i of candidates) if (pick === null || better(i, pick)) pick = i;
    return pick;
  };

  return (
    best(timed.filter(runsAt), (a, b) => startOf(a) > startOf(b)) ??
    best(
      timed.filter((i) => startOf(i) > minute),
      (a, b) => startOf(a) < startOf(b),
    ) ??
    best(timed, (a, b) => startOf(a) > startOf(b))
  );
}

/**
 * The collections with habits due, in timeline order, then the habits
 * without a collection. [minute] is the time now (minutes since midnight)
 * when the day shown is today, or null for a past day.
 */
export function routine(
  items: DayItem[],
  categories: Category[],
  minute: number | null,
): RoutineStop[] {
  const stop = (category: Category | null): RoutineStop => ({
    category,
    items: [],
    mark: "none",
    passed: false,
    featured: false,
    finished: 0,
    total: 0,
  });
  const stops = new Map(categories.map((c) => [c.id, stop(c)]));
  const other = stop(null);
  for (const item of items) {
    // A habit may sit in several routines; unknown/deleted routine ids are
    // ignored, and a habit in no live routine goes into "Other".
    const targets = habitCategoryIds(item.habit)
      .map((id) => stops.get(id))
      .filter((s): s is RoutineStop => Boolean(s));
    if (targets.length === 0) targets.push(other);
    const done = isFinished(item.habit.kind, item.entry?.value);
    for (const target of targets) {
      target.items.push(item);
      target.total++;
      if (done) target.finished++;
    }
  }
  const filled = [...stops.values()].filter((s) => s.items.length > 0);
  const timeOf = (s: RoutineStop) => minuteOf(s.category?.start_time);
  const timed = stableByTime(
    filled.filter((s) => timeOf(s) !== null),
    (s) => timeOf(s)!,
  );
  const list = [
    ...timed,
    ...filled.filter((s) => timeOf(s) === null),
    ...(other.items.length > 0 ? [other] : []),
  ];

  if (minute === null) {
    for (const s of list) s.passed = true;
    return list;
  }
  if (timed.length === 0) {
    // No times at all: the first collection with habits left is next.
    const next = list.find((s) => !isComplete(s));
    if (next) {
      next.mark = "next";
      next.featured = true;
    }
    return list;
  }
  let current = -1;
  timed.forEach((s, index) => {
    if (timeOf(s)! <= minute) current = index;
  });
  for (let i = 0; i < current; i++) timed[i].passed = true;
  const under = current >= 0 ? timed[current] : null;
  if (under && !isComplete(under)) {
    under.mark = "now";
    under.featured = true;
  }
  const next = timed.slice(current + 1).find((s) => !isComplete(s));
  if (next) {
    next.mark = "next";
    next.featured = !under || isComplete(under);
  }
  return list;
}
