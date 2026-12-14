import { describe, expect, it } from "vitest";
import type { Category, DayView, Habit, ScorePoint } from "./api";
import {
  buildTodayHabitTiles,
  buildTodayRoutines,
  buildWeekBars,
  daySummary,
  earliestMonthFor,
  formatCountdown,
  formatRoutineClock,
  formatRoutineDuration,
  formatStartsIn,
  habitColorPair,
  habitIcon,
  longWeekdayMonthDay,
  monthCalendarCells,
  monthYearLabel,
  shortMonthName,
  timelineRows,
  weekAverage,
  weekDates,
  weekLabel,
  weekRangeText,
} from "./today-view";

function makeHabit(overrides: Partial<Habit> = {}): Habit {
  return {
    id: "h1",
    category_id: null,
    name: "Morning run",
    description: "",
    kind: "check",
    weight: 2,
    schedule: [{ start: "2026-11-01", weekdays: 127 }],
    reminder_time: null,
    color: "orange",
    tile_size: "compact",
    position: 0,
    start_date: "2026-11-01",
    archived_on: null,
    ...overrides,
  };
}

describe("today-view helpers", () => {
  it("builds Monday-to-Sunday week dates around today", () => {
    // 2026-11-15 is a Sunday
    expect(weekDates("2026-11-15", 0)).toEqual([
      "2026-11-09",
      "2026-11-10",
      "2026-11-11",
      "2026-11-12",
      "2026-11-13",
      "2026-11-14",
      "2026-11-15",
    ]);
    expect(weekDates("2026-11-15", -1)[0]).toBe("2026-11-02");
    expect(weekDates("2026-11-15", 1)[0]).toBe("2026-11-16");
  });

  it("formats week labels", () => {
    expect(weekLabel(0)).toBe("This week");
    expect(weekLabel(-1)).toBe("Last week");
    expect(weekLabel(1)).toBe("Next week");
    expect(weekLabel(-3)).toBe("3 weeks ago");
    expect(weekLabel(2)).toBe("In 2 weeks");
  });

  it("formats 24h routine clock into 12h + AM/PM", () => {
    expect(formatRoutineClock("06:30")).toEqual({ time: "6:30", ampm: "AM" });
    expect(formatRoutineClock("13:00")).toEqual({ time: "1:00", ampm: "PM" });
    expect(formatRoutineClock("00:15")).toEqual({ time: "12:15", ampm: "AM" });
    expect(formatRoutineClock("12:00")).toEqual({ time: "12:00", ampm: "PM" });
    expect(formatRoutineClock(null)).toEqual({ time: "Any", ampm: "" });
  });

  it("formats countdown durations", () => {
    expect(formatCountdown(70)).toBe("in 1 h 10 m");
    expect(formatCountdown(120)).toBe("in 2 h");
    expect(formatCountdown(25)).toBe("in 25 m");
  });

  it("maps colours and icons deterministically", () => {
    expect(habitColorPair("orange")).toEqual({
      color: "#C2410C",
      tint: "#F4DDD3",
    });
    expect(habitColorPair("unknown")).toEqual(habitColorPair("blue"));
    // The design's palette: berry red (error red stays unique), deeper yellow.
    expect(habitColorPair("red")).toEqual({
      color: "#9F1239",
      tint: "#F2D4DA",
    });
    expect(habitColorPair("yellow")).toEqual({
      color: "#B45309",
      tint: "#F2E6C9",
    });
    // Gray is now the design's real Slate Gray (SPEC-tokens-and-icons.md §3).
    expect(habitColorPair("gray")).toEqual({
      color: "#52525B",
      tint: "#E4E4E7",
    });
    expect(habitColorPair("sky")).toEqual(habitColorPair("aqua"));
    // Explicit saved icon wins over deterministic fallback.
    expect(habitIcon({ kind: "check", color: "orange", icon: "leaf" })).toBe(
      "leaf",
    );
    expect(habitIcon({ kind: "check", color: "orange", icon: "" })).toBe("run");
    expect(habitIcon({ kind: "check", color: "orange" })).toBe("run");
    expect(habitIcon({ kind: "percent", color: "blue" })).toBe("book");
    expect(habitIcon({ kind: "avoid", color: "green" })).toBe("shield");
    expect(habitIcon({ kind: "avoid", color: "magenta" })).toBe("phone");
  });

  it("marks crowns only on exact 100% days, not 99.6% rounded up", () => {
    const days = weekDates("2026-11-11", 0); // Wed Nov 11
    const scores = new Map<string, ScorePoint>([
      [
        "2026-11-09",
        { day: "2026-11-09", score: 100, due: 2, done: 2, complete: 2 },
      ],
      [
        "2026-11-10",
        { day: "2026-11-10", score: 99.6, due: 2, done: 2, complete: 1 },
      ],
    ]);
    const todayView: DayView = {
      day: "2026-11-11",
      score: 60,
      due: 2,
      done: 1,
      complete: 1,
      logged: 1,
      note: "",
      items: [],
    };
    const habits = [makeHabit()];
    const bars = buildWeekBars(days, "2026-11-11", scores, todayView, habits);
    expect(bars[0].perfect).toBe(true);
    expect(bars[1].displayScore).toBe(100);
    expect(bars[1].perfect).toBe(false);
    expect(bars[2].isToday).toBe(true);
    expect(bars[2].displayScore).toBe(60);
    expect(bars[3].isFuture).toBe(true);
    expect(bars[3].due).toBe(1);
    expect(weekAverage(bars)).toBe(87); // (100 + 99.6 + 60) / 3 = 86.53 -> 87
  });

  it("builds routine Snap Cards with done/next/later states, end_time ranges, durations, and icons", () => {
    const c1: Category = {
      id: "c1",
      name: "Morning",
      color: "orange",
      position: 0,
      start_time: "06:30",
      end_time: "08:30",
    };
    const c2: Category = {
      id: "c2",
      name: "Midday",
      color: "aqua",
      position: 1,
      start_time: "13:00",
      end_time: "17:00",
      icon: "sun",
    };
    const c3: Category = {
      id: "c3",
      name: "Wind down",
      color: "violet",
      position: 2,
      start_time: "22:30",
      end_time: null,
    };
    const h1 = makeHabit({ id: "h1", category_id: "c1", color: "orange" });
    const h2 = makeHabit({ id: "h2", category_id: "c2", color: "violet" });
    const h3 = makeHabit({ id: "h3", category_id: "c3", color: "blue" });
    const items = [
      {
        habit: h1,
        entry: { habit_id: "h1", day: "2026-11-15", value: 100, note: "" },
      },
      { habit: h2, entry: null },
      { habit: h3, entry: null },
    ];
    // At 11:50 (710 min): Morning is Done, Midday is Next ("Starts in 1 h 10 min"), Wind down is Later
    const cards = buildTodayRoutines(
      items,
      [c1, c2, c3],
      [h1, h2, h3],
      11 * 60 + 50,
    );
    expect(cards).toHaveLength(3);
    expect(cards[0].state).toBe("done");
    expect(cards[0].pillKind).toBe("done");
    expect(cards[0].pillText).toBe("Done");
    expect(cards[0].icon).toBe("sunrise");
    expect(cards[0].duration).toBe("2 h");
    expect(cards[0].allDone).toBe(true);
    expect(cards[1].state).toBe("next");
    expect(cards[1].pillKind).toBe("next");
    expect(cards[1].pillText).toBe("Starts in 1 h 10 min");
    expect(cards[1].endTime).toBe("5:00");
    expect(cards[1].duration).toBe("4 h");
    expect(cards[1].icon).toBe("sun");
    expect(cards[2].state).toBe("later");
    expect(cards[2].pillText).toBe("Later");
    expect(cards[2].endTime).toBeNull();
    expect(cards[2].duration).toBeNull();
    expect(cards[2].icon).toBe("moon");
  });

  it("shows a habit belonging to two routines in both routine cards and timeline rows", () => {
    const c1: Category = {
      id: "c1",
      name: "Morning kickstart",
      color: "orange",
      position: 0,
      start_time: "06:30",
    };
    const c2: Category = {
      id: "c2",
      name: "Midday reset",
      color: "aqua",
      position: 1,
      start_time: "13:00",
    };
    const water = makeHabit({
      id: "h-water",
      name: "Drink water",
      category_id: "c1",
      category_ids: ["c1", "c2"],
      icon: "water",
      color: "aqua",
    });
    const calm = makeHabit({
      id: "h-calm",
      name: "Meditate",
      category_id: "c2",
      category_ids: ["c2"],
      icon: "calm",
      color: "violet",
    });
    const items = [
      {
        habit: water,
        entry: { habit_id: "h-water", day: "2026-11-15", value: 100, note: "" },
      },
      { habit: calm, entry: null },
    ];
    const cards = buildTodayRoutines(
      items,
      [c1, c2],
      [water, calm],
      11 * 60 + 50,
    );
    expect(cards[0].habitNames).toEqual(["Drink water"]);
    expect(cards[0].habits).toEqual(["water"]);
    expect(cards[0].status).toBe("Done");
    expect(cards[1].habitNames).toEqual(["Drink water", "Meditate"]);
    expect(cards[1].habits).toEqual(["water", "calm"]);
    expect(cards[1].finished).toBe(1);
    expect(cards[1].total).toBe(2);
  });

  it("builds habit tiles with tile_size and filled state", () => {
    const h1 = makeHabit({
      id: "h1",
      kind: "check",
      color: "orange",
      tile_size: "wide",
    });
    const h2 = makeHabit({
      id: "h2",
      name: "Read",
      kind: "percent",
      color: "blue",
      tile_size: "compact",
    });
    const view: DayView = {
      day: "2026-11-15",
      score: 80,
      due: 2,
      done: 2,
      complete: 1,
      logged: 2,
      note: "",
      items: [
        {
          habit: h1,
          entry: { habit_id: "h1", day: "2026-11-15", value: 100, note: "" },
        },
        {
          habit: h2,
          entry: { habit_id: "h2", day: "2026-11-15", value: 60, note: "" },
        },
      ],
    };
    const tiles = buildTodayHabitTiles(view, new Map(), [view]);
    expect(tiles[0].filled).toBe(true);
    expect(tiles[0].tileSize).toBe("wide");
    expect(tiles[1].filled).toBe(false);
    expect(tiles[1].value).toBe(60);
  });

  it("lists the timeline: today's statuses, days/sound/vibration, other days' tallies", () => {
    const c1: Category = {
      id: "c1",
      name: "Morning",
      color: "orange",
      position: 0,
      start_time: "06:30",
      weekdays: 127,
      sound: "sunrise",
      vibration: "heartbeat",
    };
    const c2: Category = {
      id: "c2",
      name: "Midday",
      color: "aqua",
      position: 1,
      start_time: "13:00",
      weekdays: 0b0011111,
      sound: "chime",
      vibration: "pulse",
    };
    const c3: Category = {
      id: "c3",
      name: "Empty",
      color: "violet",
      position: 2,
      start_time: null,
    };
    const h1 = makeHabit({ id: "h1", name: "Run", category_id: "c1" });
    const h2 = makeHabit({ id: "h2", name: "Water", category_id: "c2" });
    const h3 = makeHabit({ id: "h3", name: "Meditate", category_id: "c2" });
    const items = [
      {
        habit: h1,
        entry: { habit_id: "h1", day: "2026-11-15", value: 100, note: "" },
      },
      { habit: h2, entry: null },
      {
        habit: h3,
        entry: { habit_id: "h3", day: "2026-11-15", value: 100, note: "" },
      },
    ];
    const all = [h1, h2, h3];
    const today = timelineRows(
      buildTodayRoutines(items, [c1, c2, c3], all, 11 * 60 + 50),
      true,
    );
    expect(today.map((r) => r.status)).toEqual([
      "Done",
      "Starts in 1 h 10 min",
      "No habits due",
    ]);
    expect(today[0]).toMatchObject({
      time: "6:30",
      ampm: "AM",
      name: "Morning",
      detail: "Every day · Sunrise · Heartbeat",
    });
    expect(today[1].detail).toBe("Weekdays · Chime · Pulse");
    expect(today[1].state).toBe("next");
    expect(today[2]).toMatchObject({ time: "Any", detail: "No habits yet" });

    const pastDay = timelineRows(
      buildTodayRoutines(items, [c1, c2, c3], all, null),
      false,
    );
    expect(pastDay.map((r) => r.status)).toEqual([
      "1 of 1 done",
      "1 of 2 done",
      "No habits due",
    ]);
    expect(pastDay.every((r) => r.state === "later")).toBe(true);
  });

  it("summarises the day in one line: slipped Avoid habits are slipped, never to go (D1, D4)", () => {
    // 3 done, 1 percentage at 60%, 1 slipped Avoid, 1 unlogged Check.
    const tiles = [
      { complete: true, value: 100, kind: "check" as const, logged: true },
      { complete: true, value: 100, kind: "avoid" as const, logged: true },
      { complete: true, value: 100, kind: "percent" as const, logged: true },
      { complete: false, value: 60, kind: "percent" as const, logged: true },
      { complete: false, value: 0, kind: "avoid" as const, logged: true },
      { complete: false, value: 0, kind: "check" as const, logged: false },
    ];
    const today = daySummary(tiles, "today");
    expect(today).toEqual({
      done: 3,
      inProgress: 1,
      slipped: 1,
      left: 1,
      total: 6,
      text: "3 done · 1 in progress · 1 slipped · 1 to go",
    });
    // An unlogged Avoid habit is still to go; only a logged 0 is a slip.
    expect(
      daySummary(
        [{ complete: false, value: 0, kind: "avoid", logged: false }],
        "today",
      ).text,
    ).toBe("0 done · 1 to go");
    // A past day's unfinished habits were missed.
    expect(daySummary(tiles, "past").text).toBe(
      "3 done · 1 in progress · 1 slipped · 1 missed",
    );
    // Everything done: "All N done", with no hollow "Nothing left".
    expect(
      daySummary(
        [
          { complete: true, value: 100, kind: "check", logged: true },
          { complete: true, value: 100, kind: "avoid", logged: true },
        ],
        "today",
      ).text,
    ).toBe("All 2 done");
    expect(daySummary(tiles, "future").text).toBe("6 planned");
    expect(daySummary([], "today").text).toBe("");
  });

  it("counts +N from every habit due, not from the five icons kept (8-habit routine)", () => {
    const c1: Category = {
      id: "c1",
      name: "Morning",
      color: "orange",
      position: 0,
      start_time: "06:30",
    };
    const c2: Category = {
      id: "c2",
      name: "Anytime",
      color: "aqua",
      position: 1,
      start_time: null,
    };
    const habits = Array.from({ length: 8 }, (_, i) =>
      makeHabit({
        id: `h${i}`,
        name: `Habit ${i}`,
        category_id: i < 8 ? "c1" : null,
        category_ids: ["c1", "c2"],
      }),
    );
    const items = habits.map((habit) => ({ habit, entry: null }));
    const cards = buildTodayRoutines(items, [c1, c2], habits, 5 * 60);
    for (const card of cards) {
      expect(card.habitCount).toBe(8);
      expect(card.habits).toHaveLength(5);
      expect(card.habitLabels).toEqual([
        "Habit 0",
        "Habit 1",
        "Habit 2",
        "Habit 3",
        "Habit 4",
      ]);
    }
  });

  it("shows no habit icons and no bell for a routine with no habits due, and says missed on a past day", () => {
    const ringing: Category = {
      id: "c1",
      name: "Morning",
      color: "orange",
      position: 0,
      start_time: "06:30",
      weekdays: 127,
    };
    const idle: Category = {
      id: "c2",
      name: "Weekend",
      color: "aqua",
      position: 1,
      start_time: "09:00",
      weekdays: 127,
    };
    const run = makeHabit({ id: "h1", name: "Run", category_id: "c1" });
    const saturdayOnly = makeHabit({
      id: "h2",
      name: "Hike",
      category_id: "c2",
      schedule: [{ start: "2026-11-01", weekdays: 0b0100000 }],
    });
    const items = [{ habit: run, entry: null }];
    const [morning, weekend] = buildTodayRoutines(
      items,
      [ringing, idle],
      [run, saturdayOnly],
      6 * 60 + 40,
    );
    expect(morning.rings).toBe(true);
    expect(morning.state).toBe("next");
    expect(weekend.status).toBe("No habits due");
    expect(weekend.rings).toBe(false);
    expect(weekend.habits).toEqual([]);
    expect(weekend.habitCount).toBe(0);

    const [pastMorning] = buildTodayRoutines(
      items,
      [ringing, idle],
      [run, saturdayOnly],
      null,
    );
    expect(pastMorning.status).toBe("1 left");
  });

  it("reads 'Ready for today' for an Avoid habit on Monday morning, not '0 of 1 clean this week'", () => {
    const avoid = makeHabit({ id: "a1", name: "No sugar", kind: "avoid" });
    // Monday 2026-11-16, nothing logged yet.
    const monday: DayView = {
      day: "2026-11-16",
      score: 0,
      due: 1,
      done: 0,
      complete: 0,
      logged: 0,
      note: "",
      items: [{ habit: avoid, entry: null }],
    };
    const week = [monday, undefined, undefined, undefined, undefined];
    const [tile] = buildTodayHabitTiles(monday, new Map(), week, "2026-11-16");
    expect(tile.wideMeta).toBe("Ready for today");

    // Once today is logged it counts.
    const logged: DayView = {
      ...monday,
      items: [
        {
          habit: avoid,
          entry: { habit_id: "a1", day: "2026-11-16", value: 100, note: "" },
        },
      ],
    };
    const [after] = buildTodayHabitTiles(
      logged,
      new Map(),
      [logged],
      "2026-11-16",
    );
    expect(after.wideMeta).toBe("1 of 1 clean this week");
  });

  it("includes the 4-digit year in date header, week range, and bar labels when browsing outside the current year (weekOffset = -53)", () => {
    const today = "2026-11-15";
    const oldWeek = weekDates(today, -53);
    expect(oldWeek[0].startsWith("2025-")).toBe(true);
    expect(longWeekdayMonthDay(oldWeek[0], today)).toContain("2025");
    expect(weekRangeText(oldWeek[0], oldWeek[6], today)).toContain("2025");
    // Same-year week omits the year.
    const thisWeek = weekDates(today, 0);
    expect(longWeekdayMonthDay(thisWeek[0], today)).not.toContain("2026");
    expect(weekRangeText(thisWeek[0], thisWeek[6], today)).not.toContain(
      "2026",
    );
    // Cross-year week (Dec 2025 – Jan 2026) includes both years.
    expect(weekRangeText("2025-12-29", "2026-01-04", today)).toBe(
      "Dec 29, 2025 – Jan 4, 2026",
    );
    // Bar aria labels on -53 weeks include the year too.
    const bars = buildWeekBars(
      oldWeek,
      today,
      new Map([
        [
          oldWeek[0],
          { day: oldWeek[0], score: 80, due: 1, done: 1, complete: 1 },
        ],
      ]),
      undefined,
      [makeHabit({ start_date: "2025-01-01" })],
    );
    expect(bars[0].ariaLabel).toContain("2025");
  });

  it("keeps wide tile schedule capitalization consistent and never lowercases weekday names", () => {
    const daily = makeHabit({
      id: "h-daily",
      name: "Fajr Salah",
      kind: "check",
      tile_size: "wide",
      schedule: [{ start: "2026-11-01", weekdays: 127 }],
    });
    const mwf = makeHabit({
      id: "h-mwf",
      name: "Gym",
      kind: "check",
      tile_size: "wide",
      schedule: [{ start: "2026-11-01", weekdays: 1 | 4 | 16 }], // Mon, Wed, Fri
    });
    const pct = makeHabit({
      id: "h-pct",
      name: "Read",
      kind: "percent",
      description: "Before bed",
      tile_size: "wide",
      schedule: [{ start: "2026-11-01", weekdays: 1 | 4 | 16 }],
    });
    const view: DayView = {
      day: "2026-11-18",
      score: 0,
      due: 3,
      done: 0,
      complete: 0,
      logged: 0,
      note: "",
      items: [
        { habit: daily, entry: null },
        { habit: mwf, entry: null },
        { habit: pct, entry: null },
      ],
    };
    const [tDaily, tMwf, tPct] = buildTodayHabitTiles(
      view,
      new Map([
        [
          "h-mwf",
          {
            habit_id: "h-mwf",
            current_streak: 5,
            best_streak: 5,
            total_done: 5,
            rate_7: 50,
            rate_30: 50,
            rate_90: 50,
            average_30: 50,
          },
        ],
      ]),
      [],
      "2026-11-18",
    );
    expect(tDaily.wideMeta).toBe("Every day");
    expect(tMwf.wideMeta).toBe("5-day streak · Mon, Wed, Fri");
    expect(tPct.wideMeta).toBe("Before bed · Mon, Wed, Fri");
  });

  it("formats Snap Card start countdowns and durations (including overnight and null end_time, U8)", () => {
    expect(formatStartsIn(58)).toBe("Starts in 58 min");
    expect(formatStartsIn(130)).toBe("Starts in 2 h 10 min");
    expect(formatStartsIn(120)).toBe("Starts in 2 h");
    expect(formatStartsIn(0)).toBe("Now");

    expect(formatRoutineDuration("13:00", "17:00")).toBe("4 h");
    expect(formatRoutineDuration("07:00", "08:30")).toBe("1 h 30 m");
    expect(formatRoutineDuration("22:30", "00:15")).toBe("1 h 45 m");
    expect(formatRoutineDuration("07:00", null)).toBeNull();
    expect(formatRoutineDuration(null, "09:00")).toBeNull();
    expect(formatRoutineDuration("07:00", "07:00")).toBeNull();
  });

  it("computes short month header, month calendar grid, and dynamic earliest month", () => {
    expect(shortMonthName("2026-12-08")).toBe("Dec");
    expect(shortMonthName("2026-01-05")).toBe("Jan");
    expect(monthYearLabel(2026, 11)).toBe("December 2026");

    // December 2026 starts on Tuesday -> 1 leading null spacer, 31 days
    const dec = monthCalendarCells(2026, 11);
    expect(dec[0]).toBeNull();
    expect(dec[1]).toBe("2026-12-01");
    expect(dec[dec.length - 1]).toBe("2026-12-31");
    expect(dec).toHaveLength(32);

    // At least 11 months back (Dec 2026 -> Jan 2026)
    expect(earliestMonthFor("2026-12-08", [])).toEqual({
      year: 2026,
      month: 0,
    });
    // Expands back dynamically to cover earliest habit history
    expect(
      earliestMonthFor("2026-12-08", [makeHabit({ start_date: "2024-06-15" })]),
    ).toEqual({ year: 2024, month: 5 });
  });
});
