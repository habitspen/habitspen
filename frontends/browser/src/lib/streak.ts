import type { Kind, ScorePoint } from "./api";
import { addDays } from "./dates";
import { isSuccess } from "./habits";

/**
 * The 100% celebration's "N-day streak" (the owner's choices, 26 November
 * 2026): perfect days (a score of exactly 100%) in a row, ending today. A day
 * with nothing due (no score) is skipped: it neither breaks nor adds to the
 * streak.
 */

/** Days the server is asked for at a time (its limit is 800). */
export const STREAK_WINDOW_DAYS = 364;
/** Maximum history scanned (about ten years), matching Mobile `Repository.maxHistoryDays`. */
export const MAX_HISTORY_DAYS = 3660;
/** How many windows back the count goes at most. */
export const STREAK_MAX_WINDOWS = Math.ceil(
  MAX_HISTORY_DAYS / STREAK_WINDOW_DAYS,
);

export type PerfectInput =
  | number
  | null
  | undefined
  | Pick<ScorePoint, "score" | "due" | "complete" | "is_perfect">;

/**
 * Exact 100% perfection check matching the backend `DayTotals.is_perfect`
 * contract (Prompt 01): a day is perfect only when `due > 0` and every due
 * habit achieved `100` (never when `99.95%` rounds to `100.0`).
 */
export function isPerfect(value: PerfectInput): boolean {
  if (value === null || value === undefined) return false;
  if (typeof value === "number") return value >= 100;
  if (typeof value.is_perfect === "boolean") return value.is_perfect;
  return (
    value.due > 0 &&
    value.complete === value.due &&
    value.score !== null &&
    value.score >= 100
  );
}

/**
 * Perfect days in a row walking back from [latest] through [points] (one per
 * day, as /api/stats/scores answers). `open` is true when the walk reached the
 * oldest point without a break, after at least one day with a score: older
 * days could carry the run on. A window with no score at all (before the
 * account had habits) closes it.
 */
export function perfectRunBack(
  points: readonly ScorePoint[],
  latest: string,
): { days: number; open: boolean } {
  if (points.length === 0) return { days: 0, open: false };
  const byDay = new Map(points.map((p) => [p.day, p]));
  const earliest = points.reduce(
    (min, p) => (p.day < min ? p.day : min),
    points[0].day,
  );
  let days = 0;
  let scored = false;
  for (let day = latest; day >= earliest; day = addDays(day, -1)) {
    const point = byDay.get(day);
    if (!point || point.score === null) continue;
    scored = true;
    if (!isPerfect(point)) return { days, open: false };
    days++;
  }
  return { days, open: scored };
}

/**
 * The run of perfect days before [today], asking [fetchScores] for a window of
 * days at a time until the run breaks or reaches [earliestDay] / [MAX_HISTORY_DAYS].
 */
export async function perfectRunBefore(
  today: string,
  fetchScores: (start: string, end: string) => Promise<ScorePoint[]>,
  earliestDay?: string | null,
): Promise<number> {
  const yesterday = addDays(today, -1);
  if (earliestDay && earliestDay > yesterday) return 0;
  const historyFloor = addDays(today, -MAX_HISTORY_DAYS);
  const floor =
    earliestDay && earliestDay > historyFloor ? earliestDay : historyFloor;

  let total = 0;
  let end = yesterday;
  while (end >= floor) {
    const windowStart = addDays(end, -(STREAK_WINDOW_DAYS - 1));
    const start = windowStart < floor ? floor : windowStart;
    const run = perfectRunBack(await fetchScores(start, end), end);
    total += run.days;
    if (!run.open || start <= floor) break;
    end = addDays(start, -1);
  }
  return total;
}

/**
 * The streak shown with today's day/score [todayDay] (live, so a tick counts at
 * once) after a run of [runBefore] perfect days. 0 when today isn't perfect;
 * a today with nothing due is skipped like any other such day.
 */
export function perfectStreak(
  todayDay: PerfectInput,
  runBefore: number,
): number {
  if (todayDay === null || todayDay === undefined) return runBefore;
  if (typeof todayDay !== "number" && todayDay.score === null) return runBefore;
  return isPerfect(todayDay) ? runBefore + 1 : 0;
}

/**
 * Whether a change of today's state from [before] to [after] crosses into
 * exact 100%: the moment the celebration plays.
 */
export function crossesIntoPerfect(
  before: PerfectInput,
  after: PerfectInput,
): boolean {
  return !isPerfect(before) && isPerfect(after);
}

/**
 * Derive a habit's streak up to yesterday from the server's `current_streak`
 * (which uses `isSuccess` on today when today has a committed entry). Never
 * alters `lib/habits.ts` scoring rules.
 */
export function streakBeforeTodayFromStats(
  serverStreak: number,
  kind: Kind,
  serverLogged: boolean,
  serverValue: number | null,
): number {
  const safe = Math.max(0, serverStreak);
  if (!serverLogged || serverValue === null) return safe;
  return isSuccess(kind, serverValue) ? Math.max(0, safe - 1) : safe;
}

/**
 * Live per-habit streak display on Today's habit tiles (`🔥` + number):
 * - Check: 100% completes today (`base + 1`, lit); below 100% stays `base` unlit.
 * - Percent: any logged progress > 0% lights today (`base + 1`, lit), matching
 *   Android `today_view.dart` and `habits.ts`'s `isSuccess`; 0% stays `base` unlit.
 * - Avoid: Clean (`logged && value >= 100`) = `base + 1` lit; Unconfirmed = `base` unlit;
 *   Slipped (`logged && value === 0`) = `0` unlit.
 */
export function liveHabitStreak(
  streakBeforeToday: number,
  kind: Kind,
  logged: boolean,
  value: number,
): { count: number; lit: boolean } {
  const base = Math.max(0, streakBeforeToday);
  if (kind === "avoid") {
    if (logged && value >= 100) return { count: base + 1, lit: true };
    if (logged && value === 0) return { count: 0, lit: false };
    return { count: base, lit: false };
  }
  if (kind === "percent") {
    if (logged && value > 0) return { count: base + 1, lit: true };
    return { count: base, lit: false };
  }
  if (value >= 100) return { count: base + 1, lit: true };
  return { count: base, lit: false };
}
