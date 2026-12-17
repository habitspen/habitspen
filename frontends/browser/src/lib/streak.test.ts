import { describe, expect, it, vi } from "vitest";
import type { ScorePoint } from "./api";
import { addDays } from "./dates";
import {
  crossesIntoPerfect,
  liveHabitStreak,
  MAX_HISTORY_DAYS,
  perfectRunBack,
  perfectRunBefore,
  perfectStreak,
  STREAK_WINDOW_DAYS,
  streakBeforeTodayFromStats,
} from "./streak";

/** One point per day from [start], with the given scores (null = nothing due). */
function points(start: string, scores: (number | null)[]): ScorePoint[] {
  return scores.map((score, i) => ({
    day: addDays(start, i),
    score,
    due: score === null ? 0 : 2,
    done: score === null ? 0 : score >= 100 ? 2 : 1,
    complete: score === null ? 0 : score >= 100 ? 2 : 1,
    is_perfect: score !== null && score >= 100,
  }));
}

describe("the celebration's streak", () => {
  it("counts perfect days back from the latest, stopping at the first that isn't", () => {
    const run = perfectRunBack(
      points("2026-11-10", [100, 60, 100, 100, 100]),
      "2026-11-14",
    );
    expect(run).toEqual({ days: 3, open: false });
  });

  it("skips days with nothing due: they neither break nor count", () => {
    const run = perfectRunBack(
      points("2026-11-10", [80, 100, null, 100, null]),
      "2026-11-14",
    );
    expect(run).toEqual({ days: 2, open: false });
  });

  it("needs exactly 100: 99.6 breaks the run", () => {
    expect(
      perfectRunBack(points("2026-11-12", [99.6, 100]), "2026-11-13").days,
    ).toBe(1);
  });

  it("is open when it reaches the window's start unbroken, closed when the window had no scores", () => {
    expect(
      perfectRunBack(points("2026-11-12", [100, 100]), "2026-11-13"),
    ).toEqual({ days: 2, open: true });
    expect(
      perfectRunBack(points("2026-11-12", [null, null]), "2026-11-13"),
    ).toEqual({ days: 0, open: false });
    expect(perfectRunBack([], "2026-11-13")).toEqual({ days: 0, open: false });
  });

  it("asks for older windows only while the run carries on", async () => {
    const today = "2026-11-26";
    const n = STREAK_WINDOW_DAYS;
    // Every day of the first window perfect, then 3 more before an 80% day.
    const fetch = vi.fn(async (start: string, end: string) => {
      if (end === addDays(today, -1)) return points(start, Array(n).fill(100));
      const scores: number[] = Array(n).fill(80);
      scores.splice(n - 3, 3, 100, 100, 100);
      return points(start, scores);
    });
    await expect(perfectRunBefore(today, fetch)).resolves.toBe(n + 3);
    expect(fetch).toHaveBeenCalledTimes(2);
    expect(fetch.mock.calls[0]).toEqual([
      addDays(today, -n),
      addDays(today, -1),
    ]);
    expect(fetch.mock.calls[1][1]).toBe(addDays(today, -n - 1));
  });

  it("adds today's live score at once, and is 0 when today isn't perfect", () => {
    expect(perfectStreak(100, 21)).toBe(22);
    expect(perfectStreak(80, 21)).toBe(0);
    // nothing due today: skipped like any other such day
    expect(perfectStreak(null, 21)).toBe(21);
  });

  it("knows the moment a score crosses into 100%", () => {
    expect(crossesIntoPerfect(80, 100)).toBe(true);
    expect(crossesIntoPerfect(null, 100)).toBe(true);
    expect(crossesIntoPerfect(100, 100)).toBe(false);
    expect(crossesIntoPerfect(100, 80)).toBe(false);
    expect(crossesIntoPerfect(80, 99.6)).toBe(false);
  });

  it("never treats a 99.95%+ day rounded to 100.0 (is_perfect: false) as perfect", () => {
    const almostPerfect: ScorePoint = {
      day: "2026-11-12",
      score: 100,
      due: 101,
      done: 101,
      complete: 100,
      is_perfect: false,
    };
    const trulyPerfect: ScorePoint = {
      day: "2026-11-13",
      score: 100,
      due: 101,
      done: 101,
      complete: 101,
      is_perfect: true,
    };
    expect(perfectRunBack([almostPerfect, trulyPerfect], "2026-11-13")).toEqual(
      { days: 1, open: false },
    );
    expect(perfectStreak(almostPerfect, 5)).toBe(0);
    expect(crossesIntoPerfect(null, almostPerfect)).toBe(false);
    expect(crossesIntoPerfect(almostPerfect, trulyPerfect)).toBe(true);
  });

  it("does not fire a wasted second fetch for a 5-day-old account with earliestDay", async () => {
    const today = "2026-11-26";
    const earliestDay = "2026-11-21";
    const fetch = vi.fn(async (start: string, end: string) => {
      expect(start).toBe(earliestDay);
      expect(end).toBe("2026-11-25");
      return points(start, [100, 100, 100, 100, 100]);
    });
    await expect(perfectRunBefore(today, fetch, earliestDay)).resolves.toBe(5);
    expect(fetch).toHaveBeenCalledTimes(1);
  });

  it("returns 0 with 0 fetches when earliestDay is today", async () => {
    const fetch = vi.fn(async () => []);
    await expect(
      perfectRunBefore("2026-11-26", fetch, "2026-11-26"),
    ).resolves.toBe(0);
    expect(fetch).not.toHaveBeenCalled();
  });

  it("caps history at MAX_HISTORY_DAYS (3660) matching mobile", async () => {
    expect(MAX_HISTORY_DAYS).toBe(3660);
    const today = "2026-11-26";
    const fetch = vi.fn(async (start: string, end: string) => {
      const days: ScorePoint[] = [];
      for (let d = start; d <= end; d = addDays(d, 1)) {
        days.push({
          day: d,
          score: 100,
          due: 1,
          done: 1,
          complete: 1,
          is_perfect: true,
        });
      }
      return days;
    });
    const run = await perfectRunBefore(today, fetch);
    expect(run).toBe(MAX_HISTORY_DAYS);
  });
});

describe("live habit tile streaks", () => {
  it("derives streak-before-today from server HabitStats using existing isSuccess rules", () => {
    // Check: done today -> server streak already includes +1
    expect(streakBeforeTodayFromStats(5, "check", true, 100)).toBe(4);
    expect(streakBeforeTodayFromStats(4, "check", false, null)).toBe(4);
    // Avoid: clean today -> -1; unlogged -> unchanged; slipped -> 0 stays 0
    expect(streakBeforeTodayFromStats(5, "avoid", true, 100)).toBe(4);
    expect(streakBeforeTodayFromStats(3, "avoid", false, null)).toBe(3);
    expect(streakBeforeTodayFromStats(0, "avoid", true, 0)).toBe(0);
    // Percent: server isSuccess("percent", 60) is true, so server streak includes today
    expect(streakBeforeTodayFromStats(7, "percent", true, 60)).toBe(6);
    expect(streakBeforeTodayFromStats(7, "percent", true, 100)).toBe(6);
    expect(streakBeforeTodayFromStats(6, "percent", false, null)).toBe(6);
    // Clamps safely at 0
    expect(streakBeforeTodayFromStats(0, "check", true, 100)).toBe(0);
  });

  it("computes live streak number and lit flame state for Check, Avoid, and Percent", () => {
    // Check
    expect(liveHabitStreak(4, "check", false, 0)).toEqual({
      count: 4,
      lit: false,
    });
    expect(liveHabitStreak(4, "check", true, 100)).toEqual({
      count: 5,
      lit: true,
    });
    // Avoid: Clean = +1 lit, Unconfirmed = base unlit, Slip = 0 unlit
    expect(liveHabitStreak(4, "avoid", true, 100)).toEqual({
      count: 5,
      lit: true,
    });
    expect(liveHabitStreak(4, "avoid", false, 0)).toEqual({
      count: 4,
      lit: false,
    });
    expect(liveHabitStreak(4, "avoid", true, 0)).toEqual({
      count: 0,
      lit: false,
    });
    // Percent: any logged progress > 0% becomes +1 lit; 0% / unlogged stays base unlit
    expect(liveHabitStreak(6, "percent", true, 5)).toEqual({
      count: 7,
      lit: true,
    });
    expect(liveHabitStreak(6, "percent", true, 60)).toEqual({
      count: 7,
      lit: true,
    });
    expect(liveHabitStreak(6, "percent", true, 100)).toEqual({
      count: 7,
      lit: true,
    });
    expect(liveHabitStreak(6, "percent", true, 0)).toEqual({
      count: 6,
      lit: false,
    });
    expect(liveHabitStreak(6, "percent", false, 0)).toEqual({
      count: 6,
      lit: false,
    });
  });
});
