// Pure arithmetic and view-model helpers for /stats and /habits/[id].
// All calendar math operates on "YYYY-MM-DD" strings and integer year/month
// pairs so Europe/London (and any other) daylight-saving transitions never
// shift a day or double-count a date.

import type { Entry, Habit, HabitStats, ScorePoint } from "./api";
import { addDays, parseDay, weekdayIndex } from "./dates";
import { isScheduled, isSuccess } from "./habits";
import { isPerfect } from "./streak";

/**
 * Six calendar heat shades:
 *   0 = 0% / missed / unlogged (neutral grey tint, never collides with 1%–19%)
 *   1..5 = 1–19%, 20–39%, 40–59%, 60–79%, 80–100% (the 15/35/55/78% steps are #EA580C over white; the top step is #C2410C so white day numbers pass 4.5:1).
 */
export const SHADES = [
  "#E4E4E7",
  "#FCE6DB",
  "#F8C5AA",
  "#F3A379",
  "#EE7D40",
  "#C2410C",
] as const;

/**
 * Colour of the day number on a calendar cell of [shade]: near-black on the
 * light shades 0 to 4 (7:1 or more), white on the deepest shade 5 (5.2:1).
 * The phone uses the same two colours (hp_theme.dart).
 */
export function shadeTextColor(shade: number): string {
  return shade >= 5 ? "#FFFFFF" : "#0A0A0A";
}

export const MON_SHORT = [
  "Jan",
  "Feb",
  "Mar",
  "Apr",
  "May",
  "Jun",
  "Jul",
  "Aug",
  "Sep",
  "Oct",
  "Nov",
  "Dec",
] as const;

export const MON_LONG = [
  "January",
  "February",
  "March",
  "April",
  "May",
  "June",
  "July",
  "August",
  "September",
  "October",
  "November",
  "December",
] as const;

export const WD_SHORT = [
  "Mon",
  "Tue",
  "Wed",
  "Thu",
  "Fri",
  "Sat",
  "Sun",
] as const;

export const STATS_RANGES = [7, 30, 90] as const;
export type StatsRange = (typeof STATS_RANGES)[number];

export function shadeLevel(value: number): 0 | 1 | 2 | 3 | 4 | 5 {
  const clamped = Math.max(0, Math.min(100, value));
  if (clamped <= 0) return 0;
  return (Math.min(4, Math.floor(clamped / 20)) + 1) as 1 | 2 | 3 | 4 | 5;
}

export function shadeOf(value: number): string {
  return SHADES[shadeLevel(value)];
}

export function splitDay(day: string): {
  year: number;
  month: number;
  date: number;
} {
  const [year, month, date] = day.split("-").map(Number);
  return { year, month, date };
}

export function makeDay(year: number, month: number, date: number): string {
  return `${year}-${String(month).padStart(2, "0")}-${String(date).padStart(2, "0")}`;
}

export function daysInMonth(year: number, month: number): number {
  return new Date(year, month, 0).getDate();
}

/** Shifts a 1-indexed (year, month) pair by [delta] months using integer math. */
export function shiftMonth(
  year: number,
  month: number,
  delta: number,
): { year: number; month: number } {
  const total = year * 12 + (month - 1) + delta;
  return {
    year: Math.floor(total / 12),
    month: (((total % 12) + 12) % 12) + 1,
  };
}

/** Whole months from (fromYear, fromMonth) to (toYear, toMonth). */
export function monthsBetween(
  fromYear: number,
  fromMonth: number,
  toYear: number,
  toMonth: number,
): number {
  return (toYear - fromYear) * 12 + (toMonth - fromMonth);
}

/** "25 November 2026" — always day, full month name, year. */
export function throughDate(day: string): string {
  const { year, month, date } = splitDay(day);
  return `${date} ${MON_LONG[month - 1]} ${year}`;
}

/** "5 Nov" — short axis label with month. */
export function shortDateLabel(day: string): string {
  const { month, date } = splitDay(day);
  return `${date} ${MON_SHORT[month - 1]}`;
}

/** "Today, 25 Nov", "Yesterday, 24 Nov", "Thu, 5 Nov", or "Thu, 5 Nov 2025" (always includes month; year when not this year). */
export function longDateLabel(day: string, today: string): string {
  const { year, month, date } = splitDay(day);
  const todayYear = splitDay(today).year;
  const yearSuffix = year !== todayYear ? ` ${year}` : "";
  if (day === today) return `Today, ${date} ${MON_SHORT[month - 1]}`;
  if (day === addDays(today, -1)) {
    return `Yesterday, ${date} ${MON_SHORT[month - 1]}${yearSuffix}`;
  }
  const wd = WD_SHORT[weekdayIndex(day)];
  return `${wd}, ${date} ${MON_SHORT[month - 1]}${yearSuffix}`;
}

/** "November 2026". */
export function monthTitle(year: number, month: number): string {
  return `${MON_LONG[month - 1]} ${year}`;
}

/**
 * Rounded half-up average of non-null scores, or null when empty.
 * Uses scaled integer arithmetic so IEEE-754 drift (e.g. 10.1 + 10.2 + 11.2)
 * never misrounds a .5 boundary.
 */
export function avgRounded(values: readonly (number | null)[]): number | null {
  const SCALE = 1000;
  let sumScaled = 0;
  let count = 0;
  for (const v of values) {
    if (v !== null) {
      sumScaled += Math.round(v * SCALE);
      count++;
    }
  }
  if (count === 0) return null;
  const denom = count * SCALE;
  if (sumScaled >= 0) {
    return Math.floor((2 * sumScaled + denom) / (2 * denom));
  }
  return -Math.floor((2 * -sumScaled + denom) / (2 * denom));
}

export interface StatsSummary {
  todayScore: number | null;
  todayDue: number;
  todayComplete: number;
  avg7: number | null;
  prior7: number | null;
  /** Change in percentage points against the 7 full days before (rounded). */
  delta7: number | null;
  avg30: number | null;
  longestStreak: {
    streak: number;
    habitId: string;
    habitName: string;
  } | null;
}

/**
 * Summary figures for the four Stats tiles.
 * Averages count full days only: today is excluded.
 */
export function computeStatsSummary(
  points: readonly ScorePoint[],
  habits: readonly Habit[],
  habitStats: readonly HabitStats[],
  today: string,
): StatsSummary {
  const byDay = new Map(points.map((p) => [p.day, p]));
  const todayPoint = byDay.get(today) ?? null;

  const collect = (startAgo: number, count: number): (number | null)[] => {
    const out: (number | null)[] = [];
    for (let i = 0; i < count; i++) {
      const p = byDay.get(addDays(today, -(startAgo + i)));
      out.push(p ? p.score : null);
    }
    return out;
  };

  const avg7 = avgRounded(collect(1, 7));
  const prior7 = avgRounded(collect(8, 7));
  const delta7 = avg7 !== null && prior7 !== null ? avg7 - prior7 : null;
  const avg30 = avgRounded(collect(1, 30));

  const statsById = new Map(habitStats.map((s) => [s.habit_id, s]));
  let longestStreak: StatsSummary["longestStreak"] = null;
  for (const habit of habits) {
    if (habit.archived_on) continue;
    const streak = statsById.get(habit.id)?.current_streak ?? 0;
    if (streak > (longestStreak?.streak ?? 0)) {
      longestStreak = { streak, habitId: habit.id, habitName: habit.name };
    }
  }

  return {
    todayScore:
      todayPoint && todayPoint.score !== null
        ? Math.round(todayPoint.score)
        : null,
    todayDue: todayPoint?.due ?? 0,
    todayComplete: todayPoint?.complete ?? 0,
    avg7,
    prior7,
    delta7,
    avg30,
    longestStreak,
  };
}

/**
 * Earliest day with data for the account: earliest habit start_date or earliest
 * scored day, clamped to <= today.
 */
export function earliestStatsDay(
  habits: readonly Habit[],
  points: readonly ScorePoint[],
  today: string,
): string {
  let earliest = today;
  for (const h of habits) {
    if (h.start_date && h.start_date < earliest) earliest = h.start_date;
  }
  for (const p of points) {
    if (p.due > 0 && p.day < earliest) earliest = p.day;
  }
  return earliest;
}

/**
 * Fetches an extra /api/stats/scores window when the phone calendar moves
 * earlier than the initial 1-year range, respecting the server's 800-day cap.
 */
export function extraMonthFetchRange(
  shownYear: number,
  shownMonth: number,
  initialStart: string,
): [start: string, end: string] | null {
  const firstOfMonth = makeDay(shownYear, shownMonth, 1);
  if (firstOfMonth >= initialStart) return null;
  // Fetch up to 799 days ending the day before initialStart (or ending at the
  // end of the shown month if more than 800 days before initialStart).
  const dayBeforeInitial = addDays(initialStart, -1);
  const windowStart = addDays(dayBeforeInitial, -790);
  if (firstOfMonth >= windowStart) {
    return [windowStart, dayBeforeInitial];
  }
  const endOfMonth = makeDay(
    shownYear,
    shownMonth,
    daysInMonth(shownYear, shownMonth),
  );
  return [addDays(endOfMonth, -790), endOfMonth];
}

/** Monday-aligned [start, end] range covering calendar [year] (capped at [today]). */
export function yearHeatmapRange(
  year: number,
  today: string,
): [start: string, end: string] {
  const jan1 = makeDay(year, 1, 1);
  const start = addDays(jan1, -weekdayIndex(jan1));
  const dec31 = makeDay(year, 12, 31);
  const end = dec31 > today ? today : dec31;
  return [start, end];
}

export interface StatsMonthCell {
  day: string;
  dayOfMonth: number;
  kind: "before" | "future" | "nothing-due" | "scored";
  isToday: boolean;
  score: number | null;
  shade: -1 | 0 | 1 | 2 | 3 | 4 | 5;
  due: number;
  complete: number;
}

export interface StatsMonthGrid {
  year: number;
  month: number;
  name: string;
  lead: number;
  cells: StatsMonthCell[];
  average: number | null;
  perfectDays: number;
}

/** Builds a Monday-first month grid for the Stats phone calendar. */
export function buildStatsMonthGrid(
  year: number,
  month: number,
  today: string,
  earliestDay: string,
  scoresByDay: ReadonlyMap<string, ScorePoint>,
): StatsMonthGrid {
  const total = daysInMonth(year, month);
  const first = makeDay(year, month, 1);
  const lead = weekdayIndex(first);
  const fullScores: (number | null)[] = [];
  let perfectDays = 0;
  const cells: StatsMonthCell[] = [];

  for (let d = 1; d <= total; d++) {
    const day = makeDay(year, month, d);
    const isToday = day === today;
    if (day > today) {
      cells.push({
        day,
        dayOfMonth: d,
        kind: "future",
        isToday: false,
        score: null,
        shade: -1,
        due: 0,
        complete: 0,
      });
      continue;
    }
    if (day < earliestDay) {
      cells.push({
        day,
        dayOfMonth: d,
        kind: "before",
        isToday: false,
        score: null,
        shade: -1,
        due: 0,
        complete: 0,
      });
      continue;
    }
    const point = scoresByDay.get(day);
    if (!point || point.score === null) {
      cells.push({
        day,
        dayOfMonth: d,
        kind: "nothing-due",
        isToday,
        score: null,
        shade: -1,
        due: 0,
        complete: 0,
      });
      continue;
    }
    const rounded = Math.round(point.score);
    if (!isToday) {
      fullScores.push(point.score);
      if (isPerfect(point)) perfectDays++;
    }
    cells.push({
      day,
      dayOfMonth: d,
      kind: "scored",
      isToday,
      score: rounded,
      shade: shadeLevel(rounded),
      due: point.due,
      complete: point.complete,
    });
  }

  return {
    year,
    month,
    name: monthTitle(year, month),
    lead,
    cells,
    average: avgRounded(fullScores),
    perfectDays,
  };
}

export interface HeatmapWeek {
  weekIndex: number;
  label: string;
  days: (ScorePoint | null)[];
}

/**
 * Groups the past-year score points (starting on a Monday) into ~53 week
 * columns, returned newest-first so `flex-direction: row-reverse` anchors the
 * latest week on the right. Month labels mark the start of each month; the
 * first visible label and every January carry the year.
 */
export function buildYearHeatmap(points: readonly ScorePoint[]): HeatmapWeek[] {
  if (points.length === 0) return [];
  const numWeeks = Math.ceil(points.length / 7);
  const startMonth = splitDay(points[0].day).month;
  const weeks: HeatmapWeek[] = [];

  for (let q = 0; q < numWeeks; q++) {
    const w = numWeeks - 1 - q; // newest first
    const firstPoint = points[w * 7];
    const firstParts = splitDay(firstPoint.day);
    const prevMonth = w === 0 ? -1 : splitDay(points[(w - 1) * 7].day).month;
    const partial =
      w === 0 &&
      points.length > 7 &&
      splitDay(points[7].day).month !== firstParts.month;
    const firstLabel =
      w === 0 ? !partial : w === 1 && startMonth !== firstParts.month;
    const label =
      firstParts.month !== prevMonth && !partial
        ? `${MON_SHORT[firstParts.month - 1]}${firstLabel || firstParts.month === 1 ? ` ${firstParts.year}` : ""}`
        : "";
    const days: (ScorePoint | null)[] = [];
    for (let r = 0; r < 7; r++) {
      days.push(points[w * 7 + r] ?? null);
    }
    weeks.push({ weekIndex: w, label, days });
  }
  return weeks;
}

export interface TrendRow {
  day: string;
  score: number | null;
  avg7: number | null;
}

/**
 * Last [range] full days (today excluded) with each day's daily score and
 * 7-day rolling average ending on that day (inclusive).
 */
export function buildTrendSeries(
  points: readonly ScorePoint[],
  today: string,
  range: StatsRange,
): TrendRow[] {
  const byDay = new Map(points.map((p) => [p.day, p]));
  const rows: TrendRow[] = [];
  for (let offset = range; offset >= 1; offset--) {
    const day = addDays(today, -offset);
    const point = byDay.get(day);
    const score =
      point && point.score !== null ? Math.round(point.score) : null;
    const trailing: (number | null)[] = [];
    for (let k = 6; k >= 0; k--) {
      const p = byDay.get(addDays(day, -k));
      trailing.push(p ? p.score : null);
    }
    rows.push({ day, score, avg7: avgRounded(trailing) });
  }
  return rows;
}

export interface ChartGeometry {
  xAt: (index: number) => number;
  yAt: (value: number) => number;
  dailyPaths: string[];
  loneDots: [number, number][];
  avgPath: string;
  avgDot: [number, number] | null;
  areaPath: string;
  ticks: {
    index: number;
    x: number;
    label: string;
    anchor: "start" | "middle" | "end";
  }[];
}

/** Computes SVG coordinates and paths for the custom Stats trend chart. */
export function buildChartGeometry(
  series: readonly TrendRow[],
  width: number,
  range: StatsRange,
): ChartGeometry {
  const denom = Math.max(1, series.length - 1);
  const xAt = (j: number) => 46 + (j * (width - 50)) / denom;
  const yAt = (v: number) => 160 - v * 1.5;

  const dailyPaths: string[] = [];
  const loneDots: [number, number][] = [];
  let seg: string[] = [];
  const flush = () => {
    if (seg.length > 1) {
      dailyPaths.push("M" + seg.join("L"));
    } else if (seg.length === 1) {
      const [a, b] = seg[0].split(",").map(Number);
      loneDots.push([a, b]);
    }
    seg = [];
  };
  series.forEach((row, j) => {
    if (row.score === null) flush();
    else seg.push(`${xAt(j).toFixed(1)},${yAt(row.score).toFixed(1)}`);
  });
  flush();

  const avgPoints = series
    .map((row, j) =>
      row.avg7 === null
        ? null
        : `${xAt(j).toFixed(1)},${yAt(row.avg7).toFixed(1)}`,
    )
    .filter((p): p is string => p !== null);
  const avgPath = avgPoints.length > 1 ? "M" + avgPoints.join("L") : "";
  const avgDot: [number, number] | null =
    avgPoints.length === 1
      ? (avgPoints[0].split(",").map(Number) as [number, number])
      : null;
  const areaPath =
    avgPoints.length > 1
      ? `${avgPath}L${avgPoints[avgPoints.length - 1].split(",")[0]},160L${avgPoints[0].split(",")[0]},160Z`
      : "";

  const nx = range === 7 ? 7 : 4;
  const tickIndices = Array.from({ length: nx }, (_, q) =>
    Math.round((q * (series.length - 1)) / Math.max(1, nx - 1)),
  );
  const ticks = tickIndices.map((index, q) => {
    const day = series[index]?.day;
    const label = day ? shortDateLabel(day) : "";
    const anchor: "start" | "middle" | "end" =
      q === 0 ? "start" : q === tickIndices.length - 1 ? "end" : "middle";
    return { index, x: xAt(index), label, anchor };
  });

  return { xAt, yAt, dailyPaths, loneDots, avgPath, avgDot, areaPath, ticks };
}

// ---------------------------------------------------------------- habit page

/** Mean percentage value across due days in the last [window] days (null when never due). */
export function habitWindowAverage(
  habit: Habit,
  entriesByDay: ReadonlyMap<string, Entry>,
  today: string,
  window: number,
): number | null {
  let due = 0;
  let total = 0;
  for (let offset = 0; offset < window; offset++) {
    const day = addDays(today, -offset);
    const entry = entriesByDay.get(day);
    if (entry === undefined && (day === today || !isScheduled(habit, day))) {
      continue;
    }
    due++;
    total += entry?.value ?? 0;
  }
  if (due === 0) return null;
  return Math.floor((20 * total + due) / (2 * due)) / 10;
}

export type HabitDayStatus =
  | "before"
  | "future"
  | "done"
  | "clean"
  | "partial"
  | "not-done"
  | "slipped"
  | "missed"
  | "pending"
  | "not-due";

export interface HabitMonthCell {
  day: string;
  dayOfMonth: number;
  status: HabitDayStatus;
  isToday: boolean;
  value: number | null;
  shade: -1 | 0 | 1 | 2 | 3 | 4 | 5;
  due: boolean;
  note: string;
}

export interface HabitMonthGrid {
  year: number;
  month: number;
  name: string;
  lead: number;
  cells: HabitMonthCell[];
  dueDays: number;
  doneDays: number;
}

export function earliestHabitDay(
  habit: Pick<Habit, "start_date">,
  entries: readonly Entry[],
  today: string,
): string {
  let earliest = habit.start_date || today;
  for (const e of entries) {
    if (e.day < earliest) earliest = e.day;
  }
  return earliest > today ? today : earliest;
}

/**
 * Builds a Monday-first month grid for one habit's own page, using the Stats
 * calendar's five orange shades for logged/missed days and outlined squares
 * for days not due.
 */
export function buildHabitMonthGrid(
  habit: Habit,
  entriesByDay: ReadonlyMap<string, Entry>,
  year: number,
  month: number,
  today: string,
  earliestDay: string,
): HabitMonthGrid {
  const total = daysInMonth(year, month);
  const first = makeDay(year, month, 1);
  const lead = weekdayIndex(first);
  const cells: HabitMonthCell[] = [];
  let dueDays = 0;
  let doneDays = 0;

  for (let d = 1; d <= total; d++) {
    const day = makeDay(year, month, d);
    const isToday = day === today;
    if (day > today) {
      cells.push({
        day,
        dayOfMonth: d,
        status: "future",
        isToday: false,
        value: null,
        shade: -1,
        due: false,
        note: "",
      });
      continue;
    }
    if (day < earliestDay) {
      cells.push({
        day,
        dayOfMonth: d,
        status: "before",
        isToday: false,
        value: null,
        shade: -1,
        due: false,
        note: "",
      });
      continue;
    }
    const entry = entriesByDay.get(day);
    const due = isScheduled(habit, day);
    const note = entry?.note ?? "";

    if (entry !== undefined) {
      const value = entry.value;
      const status: HabitDayStatus =
        value >= 100
          ? habit.kind === "avoid"
            ? "clean"
            : "done"
          : value > 0
            ? "partial"
            : habit.kind === "avoid"
              ? "slipped"
              : "not-done";
      dueDays++;
      if (isSuccess(habit.kind, value)) doneDays++;
      cells.push({
        day,
        dayOfMonth: d,
        status,
        isToday,
        value,
        shade: shadeLevel(value),
        due: true,
        note,
      });
    } else if (due) {
      if (isToday) {
        cells.push({
          day,
          dayOfMonth: d,
          status: "pending",
          isToday: true,
          value: null,
          shade: -1,
          due: true,
          note: "",
        });
      } else {
        dueDays++;
        cells.push({
          day,
          dayOfMonth: d,
          status: "missed",
          isToday: false,
          value: null,
          shade: 0,
          due: true,
          note: "",
        });
      }
    } else {
      cells.push({
        day,
        dayOfMonth: d,
        status: "not-due",
        isToday,
        value: null,
        shade: -1,
        due: false,
        note: "",
      });
    }
  }

  return {
    year,
    month,
    name: monthTitle(year, month),
    lead,
    cells,
    dueDays,
    doneDays,
  };
}

/** Human-readable status phrase for a tapped day on a habit's month calendar. */
export function habitDayStatusText(cell: HabitMonthCell): string {
  switch (cell.status) {
    case "done":
      return "Done";
    case "clean":
      return "Stayed clean";
    case "partial":
      return `${cell.value ?? 0}% done`;
    case "slipped":
      return "Slipped";
    case "not-done":
      return "Not done";
    case "missed":
      return "Missed";
    case "pending":
      return "Due today";
    case "not-due":
      return "Not due";
    case "before":
      return "Before you started";
    case "future":
      return "Still to come";
  }
}

/** Guard against double punctuation when adding the design's orange full stop. */
export function splitTrailingStop(title: string): {
  text: string;
  stop: string;
} {
  const trimmed = title.trimEnd();
  const last = trimmed.slice(-1);
  if (last === "." || last === "?" || last === "!") {
    return { text: trimmed.slice(0, -1), stop: last };
  }
  return { text: trimmed, stop: "." };
}

/** Parse helper re-export check for tests. */
export function weekdayOf(day: string): number {
  return (parseDay(day).getDay() + 6) % 7;
}
