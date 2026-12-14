import { describe, expect, it } from "vitest";
import type { Entry, Habit, HabitStats, ScorePoint } from "./api";
import { addDays } from "./dates";
import {
  avgRounded,
  buildChartGeometry,
  buildHabitMonthGrid,
  buildStatsMonthGrid,
  buildTrendSeries,
  buildYearHeatmap,
  computeStatsSummary,
  earliestHabitDay,
  earliestStatsDay,
  extraMonthFetchRange,
  habitDayStatusText,
  habitWindowAverage,
  longDateLabel,
  monthsBetween,
  SHADES,
  shadeLevel,
  shadeOf,
  shiftMonth,
  shortDateLabel,
  splitTrailingStop,
  throughDate,
  yearHeatmapRange,
} from "./stats-view";

function makeHabit(overrides: Partial<Habit> = {}): Habit {
  return {
    id: "h1",
    category_id: null,
    category_ids: [],
    name: "Morning run",
    description: "",
    kind: "check",
    weight: 2,
    schedule: [{ start: "2026-01-01", weekdays: 127 }],
    reminder_time: null,
    color: "orange",
    icon: "run",
    tile_size: "compact",
    position: 0,
    start_date: "2026-01-01",
    archived_on: null,
    ...overrides,
  };
}

function makePoints(
  start: string,
  count: number,
  fn: (day: string, i: number) => Partial<ScorePoint>,
): ScorePoint[] {
  return Array.from({ length: count }, (_, i) => {
    const day = addDays(start, i);
    const base: ScorePoint = {
      day,
      score: 80,
      due: 5,
      done: 4,
      complete: 4,
    };
    return { ...base, ...fn(day, i) };
  });
}

describe("shades and date formatting", () => {
  it("maps 0% to neutral grey (shade 0) and 1..100% onto five orange shades (1..5)", () => {
    expect(shadeLevel(0)).toBe(0);
    expect(shadeLevel(1)).toBe(1);
    expect(shadeLevel(10)).toBe(1);
    expect(shadeLevel(19)).toBe(1);
    expect(shadeLevel(20)).toBe(2);
    expect(shadeLevel(39)).toBe(2);
    expect(shadeLevel(40)).toBe(3);
    expect(shadeLevel(60)).toBe(4);
    expect(shadeLevel(79)).toBe(4);
    expect(shadeLevel(80)).toBe(5);
    expect(shadeLevel(100)).toBe(5);
    expect(shadeOf(0)).not.toBe(shadeOf(10));
    expect(shadeOf(100)).toBe(SHADES[5]);
    expect(shadeOf(0)).toBe(SHADES[0]);
  });

  it("formats dates with day, month name, and year (never bare Today or Yesterday)", () => {
    expect(throughDate("2026-11-25")).toBe("25 November 2026");
    expect(throughDate("2026-01-05")).toBe("5 January 2026");
    expect(shortDateLabel("2026-11-05")).toBe("5 Nov");
    expect(longDateLabel("2026-11-25", "2026-11-25")).toBe("Today, 25 Nov");
    expect(longDateLabel("2026-11-24", "2026-11-25")).toBe("Yesterday, 24 Nov");
    expect(longDateLabel("2025-12-31", "2026-01-01")).toBe(
      "Yesterday, 31 Dec 2025",
    );
    expect(longDateLabel("2026-11-05", "2026-11-25")).toBe("Thu, 5 Nov");
    expect(longDateLabel("2025-11-12", "2026-11-25")).toBe("Wed, 12 Nov 2025");
  });

  it("uses exact half-up integer rounding in avgRounded (no IEEE-754 drift)", () => {
    // (10.1 + 10.2 + 11.2) = 31.5; / 3 = 10.5 -> half-up rounds to 11
    expect(avgRounded([10.1, 10.2, 11.2])).toBe(11);
    expect(avgRounded([10, 11])).toBe(11);
    expect(avgRounded([10, 10, 11])).toBe(10);
  });

  it("computes real average across due days for percent habits (10 days of 10% -> 10, not 100)", () => {
    const habit = makeHabit({
      id: "h-pct",
      kind: "percent",
      start_date: "2026-11-01",
      schedule: [{ start: "2026-11-01", weekdays: 127 }],
    });
    const entries = new Map<string, Entry>();
    for (let i = 1; i <= 10; i++) {
      const day = addDays("2026-11-10", i);
      entries.set(day, { habit_id: "h-pct", day, value: 10, note: "" });
    }
    // 10 days logged at 10%, over window ending 2026-11-20 (10 due days in 10-day history since start_date=Nov 11)
    const tenDayHabit = makeHabit({
      id: "h-pct",
      kind: "percent",
      start_date: "2026-11-11",
      schedule: [{ start: "2026-11-11", weekdays: 127 }],
    });
    expect(habitWindowAverage(tenDayHabit, entries, "2026-11-20", 30)).toBe(10);
    // Against Nov 1 start (20 due days, 10 logged at 10%, 10 missed at 0%) -> 5%
    expect(habitWindowAverage(habit, entries, "2026-11-20", 30)).toBe(5);
  });

  it("builds yearHeatmapRange for current year and historical calendar years", () => {
    expect(yearHeatmapRange(2026, "2026-11-25")).toEqual([
      "2025-12-29",
      "2026-11-25",
    ]);
    expect(yearHeatmapRange(2025, "2026-11-25")).toEqual([
      "2024-12-30",
      "2025-12-31",
    ]);
  });

  it("shifts months cleanly across year boundaries", () => {
    expect(shiftMonth(2026, 1, -1)).toEqual({ year: 2025, month: 12 });
    expect(shiftMonth(2025, 12, 1)).toEqual({ year: 2026, month: 1 });
    expect(shiftMonth(2026, 11, -14)).toEqual({ year: 2025, month: 9 });
    expect(monthsBetween(2025, 11, 2026, 11)).toBe(12);
  });

  it("avoids double stops on habit titles", () => {
    expect(splitTrailingStop("Morning run")).toEqual({
      text: "Morning run",
      stop: ".",
    });
    expect(splitTrailingStop("Read 20 pages.")).toEqual({
      text: "Read 20 pages",
      stop: ".",
    });
    expect(splitTrailingStop("Did you stretch?")).toEqual({
      text: "Did you stretch",
      stop: "?",
    });
  });
});

describe("computeStatsSummary", () => {
  it("excludes today from 7-day and 30-day averages and computes delta against prior 7 full days", () => {
    const today = "2026-11-25";
    // Build 31 days: 30 full days before today + today
    const start = addDays(today, -30);
    const points = makePoints(start, 31, (day) => {
      if (day === today) return { score: 20, due: 6, complete: 1 };
      if (day >= addDays(today, -7)) return { score: 80 }; // last 7 full days -> 80
      if (day >= addDays(today, -14)) return { score: 70 }; // prior 7 full days -> 70
      return { score: 50 }; // older 16 days -> 50
    });

    const habits = [
      makeHabit({ id: "a", name: "Run" }),
      makeHabit({ id: "b", name: "No sugar" }),
      makeHabit({ id: "c", name: "Archived", archived_on: "2026-11-01" }),
    ];
    const stats: HabitStats[] = [
      {
        habit_id: "a",
        current_streak: 12,
        best_streak: 21,
        rate_7: 100,
        rate_30: 93,
        rate_90: 88,
        average_30: 93,
        total_done: 40,
      },
      {
        habit_id: "b",
        current_streak: 21,
        best_streak: 30,
        rate_7: 100,
        rate_30: 97,
        rate_90: 91,
        average_30: 97,
        total_done: 50,
      },
      {
        habit_id: "c",
        current_streak: 99,
        best_streak: 99,
        rate_7: 100,
        rate_30: 100,
        rate_90: 100,
        average_30: 100,
        total_done: 99,
      },
    ];

    const summary = computeStatsSummary(points, habits, stats, today);
    expect(summary.todayScore).toBe(20);
    expect(summary.todayDue).toBe(6);
    expect(summary.todayComplete).toBe(1);
    expect(summary.avg7).toBe(80);
    expect(summary.prior7).toBe(70);
    expect(summary.delta7).toBe(10);
    // 30 full days: 7*80 + 7*70 + 16*50 = 560 + 490 + 800 = 1850 / 30 = 61.67 -> 62
    expect(summary.avg30).toBe(62);
    // Archived habit is ignored for longest current streak
    expect(summary.longestStreak).toEqual({
      streak: 21,
      habitId: "b",
      habitName: "No sugar",
    });
  });

  it("handles brand new accounts with no prior week or running streaks", () => {
    const today = "2026-11-25";
    const points: ScorePoint[] = [
      { day: "2026-11-24", score: 100, due: 2, done: 2, complete: 2 },
      { day: today, score: null, due: 0, done: 0, complete: 0 },
    ];
    const summary = computeStatsSummary(points, [makeHabit()], [], today);
    expect(summary.todayScore).toBeNull();
    expect(summary.avg7).toBe(100);
    expect(summary.prior7).toBeNull();
    expect(summary.delta7).toBeNull();
    expect(summary.longestStreak).toBeNull();
    expect(avgRounded([null, null])).toBeNull();
  });
});

describe("Stats month calendar (including Europe/London DST months)", () => {
  it("handles March spring-forward (29 Mar 2026) and October fall-back (25 Oct 2026) with exact day counts", () => {
    const today = "2026-11-25";
    const earliest = "2026-01-01";

    // March 2026: starts Sunday (lead = 6), 31 days, clocks spring forward on 29 March in Europe/London
    const marchPoints = makePoints("2026-03-01", 31, (day) =>
      day === "2026-03-29"
        ? { score: 100, due: 4, complete: 4 }
        : { score: 60 },
    );
    const marchMap = new Map(marchPoints.map((p) => [p.day, p]));
    const march = buildStatsMonthGrid(2026, 3, today, earliest, marchMap);
    expect(march.name).toBe("March 2026");
    expect(march.lead).toBe(6);
    expect(march.cells).toHaveLength(31);
    expect(march.cells[28].day).toBe("2026-03-29");
    expect(march.cells[28].score).toBe(100);
    expect(march.cells[30].day).toBe("2026-03-31");
    expect(march.perfectDays).toBe(1);

    // October 2026: starts Thursday (lead = 3), 31 days, clocks fall back on 25 October in Europe/London
    const octPoints = makePoints("2026-10-01", 31, (day) =>
      day === "2026-10-25"
        ? { score: null, due: 0, done: 0, complete: 0 }
        : { score: 80 },
    );
    const octMap = new Map(octPoints.map((p) => [p.day, p]));
    const oct = buildStatsMonthGrid(2026, 10, today, earliest, octMap);
    expect(oct.name).toBe("October 2026");
    expect(oct.lead).toBe(3);
    expect(oct.cells).toHaveLength(31);
    expect(oct.cells[24].day).toBe("2026-10-25");
    expect(oct.cells[24].kind).toBe("nothing-due");
    expect(oct.cells[30].day).toBe("2026-10-31");
    expect(oct.average).toBe(80);
  });

  it("marks before-start, future, today, and nothing-due days properly and excludes today from monthly average", () => {
    const today = "2026-11-15";
    const earliest = "2026-11-05";
    const points: ScorePoint[] = [
      { day: "2026-11-05", score: 100, due: 2, done: 2, complete: 2 },
      { day: "2026-11-06", score: 50, due: 2, done: 1, complete: 1 },
      { day: "2026-11-07", score: null, due: 0, done: 0, complete: 0 },
      { day: "2026-11-15", score: 0, due: 2, done: 0, complete: 0 },
    ];
    const grid = buildStatsMonthGrid(
      2026,
      11,
      today,
      earliest,
      new Map(points.map((p) => [p.day, p])),
    );
    expect(grid.cells[3].kind).toBe("before"); // Nov 4
    expect(grid.cells[4].kind).toBe("scored"); // Nov 5
    expect(grid.cells[6].kind).toBe("nothing-due"); // Nov 7
    expect(grid.cells[14].isToday).toBe(true); // Nov 15
    expect(grid.cells[15].kind).toBe("future"); // Nov 16
    // Average of Nov 5 (100) and Nov 6 (50) = 75; today (0) excluded!
    expect(grid.average).toBe(75);
    expect(grid.perfectDays).toBe(1);
  });

  it("computes earliest day and extra fetch range when swiping past 1 year", () => {
    const earliest = earliestStatsDay(
      [makeHabit({ start_date: "2025-05-01" })],
      [],
      "2026-11-25",
    );
    expect(earliest).toBe("2025-05-01");
    expect(extraMonthFetchRange(2026, 10, "2025-11-24")).toBeNull();
    const extra = extraMonthFetchRange(2025, 5, "2025-11-24");
    expect(extra).not.toBeNull();
    expect(extra![1]).toBe("2025-11-23");
    expect(extra![0] <= "2025-05-01").toBe(true);
  });
});

describe("buildYearHeatmap", () => {
  it("groups 53 weeks newest-first and places year on first visible month label and every January", () => {
    // 2025-11-24 is a Monday; 367 days reaches 2026-11-25 (Wednesday)
    const points = makePoints("2025-11-24", 367, () => ({ score: 75 }));
    const weeks = buildYearHeatmap(points);
    expect(weeks).toHaveLength(53);
    // Newest week is first in the returned array (for row-reverse)
    expect(weeks[0].weekIndex).toBe(52);
    expect(weeks[0].days[2]?.day).toBe("2026-11-25");
    expect(weeks[0].days[3]).toBeNull();

    const labels = [...weeks]
      .reverse()
      .map((w) => w.label)
      .filter(Boolean);
    // Week 0 is 24 Nov 2025 (partial week: next Monday is 1 Dec 2025), so first label is Dec 2025
    expect(labels[0]).toBe("Dec 2025");
    expect(labels[1]).toBe("Jan 2026");
    expect(labels[2]).toBe("Feb");
    expect(labels[labels.length - 1]).toBe("Nov");
  });
});

describe("buildTrendSeries and buildChartGeometry", () => {
  it("excludes today, splits daily lines across nothing-due gaps, and marks lone days as dots", () => {
    const today = "2026-11-25";
    const start = addDays(today, -14);
    const points = makePoints(start, 15, (day) => {
      if (day === "2026-11-20" || day === "2026-11-22") {
        return { score: null, due: 0, done: 0, complete: 0 };
      }
      if (day === "2026-11-21") return { score: 90 };
      return { score: 70 };
    });
    const series = buildTrendSeries(points, today, 7);
    expect(series).toHaveLength(7);
    expect(series[0].day).toBe("2026-11-18");
    expect(series[6].day).toBe("2026-11-24"); // today excluded

    const geom = buildChartGeometry(series, 400, 7);
    // Nov 18-19 (segment 1), Nov 20 null, Nov 21 lone dot, Nov 22 null, Nov 23-24 (segment 2)
    expect(geom.dailyPaths).toHaveLength(2);
    expect(geom.loneDots).toHaveLength(1);
    expect(geom.avgPath.startsWith("M")).toBe(true);
    expect(geom.areaPath.endsWith("Z")).toBe(true);
    expect(geom.ticks).toHaveLength(7);
    expect(geom.ticks[0].label).toBe("18 Nov");
    expect(geom.ticks[0].anchor).toBe("start");
    expect(geom.ticks[6].label).toBe("24 Nov");
    expect(geom.ticks[6].anchor).toBe("end");
  });

  it("renders a single daily point and average dot on Day 2 (1 full day of history)", () => {
    const today = "2026-11-25";
    const points: ScorePoint[] = [
      { day: "2026-11-24", score: 85, due: 2, done: 2, complete: 1 },
      { day: today, score: 50, due: 2, done: 1, complete: 1 },
    ];
    const series = buildTrendSeries(points, today, 7);
    const geom = buildChartGeometry(series, 400, 7);
    expect(geom.dailyPaths).toHaveLength(0);
    expect(geom.loneDots).toHaveLength(1);
    expect(geom.avgDot).not.toBeNull();
  });
});

describe("buildHabitMonthGrid", () => {
  it("maps done, partial, missed, slipped, not-due, pending, before, and future accurately", () => {
    const habit = makeHabit({
      id: "h-pct",
      kind: "percent",
      start_date: "2026-11-03",
      // Mon..Fri only (bits 0..4 = 31)
      schedule: [{ start: "2026-11-03", weekdays: 31 }],
    });
    const entries: Entry[] = [
      { habit_id: "h-pct", day: "2026-11-03", value: 100, note: "Great start" },
      { habit_id: "h-pct", day: "2026-11-04", value: 60, note: "" },
      { habit_id: "h-pct", day: "2026-11-06", value: 10, note: "" },
    ];
    const today = "2026-11-09"; // Monday
    const earliest = earliestHabitDay(habit, entries, today);
    const grid = buildHabitMonthGrid(
      habit,
      new Map(entries.map((e) => [e.day, e])),
      2026,
      11,
      today,
      earliest,
    );

    expect(grid.cells[1].status).toBe("before"); // Nov 2
    expect(grid.cells[2].status).toBe("done"); // Nov 3 (Tue)
    expect(grid.cells[2].shade).toBe(5);
    expect(grid.cells[2].note).toBe("Great start");
    expect(grid.cells[3].status).toBe("partial"); // Nov 4 (Wed)
    expect(grid.cells[3].shade).toBe(4);
    expect(grid.cells[4].status).toBe("missed"); // Nov 5 (Thu, 0%)
    expect(grid.cells[4].shade).toBe(0);
    expect(grid.cells[5].status).toBe("partial"); // Nov 6 (Fri, 10%)
    expect(grid.cells[5].shade).toBe(1);
    expect(grid.cells[5].shade).not.toBe(grid.cells[4].shade);
    expect(grid.cells[6].status).toBe("not-due"); // Nov 7 (Sat)
    expect(grid.cells[6].shade).toBe(-1);
    expect(grid.cells[8].status).toBe("pending"); // Nov 9 (Mon, today)
    expect(grid.cells[8].isToday).toBe(true);
    expect(grid.cells[9].status).toBe("future"); // Nov 10
    expect(grid.dueDays).toBe(4); // Tue 3, Wed 4, Thu 5, Fri 6
    expect(grid.doneDays).toBe(3); // Tue 3 (100%), Wed 4 (60%), Fri 6 (10%)
    expect(habitDayStatusText(grid.cells[3])).toBe("60% done");
  });
});
