import { describe, expect, it } from "vitest";
import type { DayItem, DayView, Entry, Habit, Kind } from "./api";
import {
  applyLogChange,
  currentWeekdays,
  isFinished,
  isScheduled,
  isSuccess,
  oneDecimal,
  restoreEntry,
  summarize,
} from "./habits";

// These rules exist three times (the server's scoring.py, the phone app's
// scoring.dart and here) and must agree. The figures below follow the
// server's.

function habit(overrides: Partial<Habit> = {}): Habit {
  return {
    id: "h1",
    category_id: null,
    name: "Read",
    description: "",
    kind: "check",
    weight: 2,
    schedule: [{ start: "2026-01-01", weekdays: 127 }],
    reminder_time: null,
    color: "blue",
    position: 0,
    start_date: "2026-01-01",
    archived_on: null,
    ...overrides,
  };
}

function item(
  id: string,
  kind: Kind,
  weight: number,
  value: number | null,
  note = "",
): DayItem {
  const entry: Entry | null =
    value === null ? null : { habit_id: id, day: "2026-11-17", value, note };
  return { habit: habit({ id, kind, weight }), entry };
}

function day(items: DayItem[]): DayView {
  return summarize(
    {
      day: "2026-11-17",
      score: null,
      due: 0,
      done: 0,
      complete: 0,
      logged: 0,
      note: "the day's own note",
      items: [],
    },
    items,
  );
}

describe("oneDecimal", () => {
  it("rounds to one decimal, halves up, like the server", () => {
    expect(oneDecimal(640, 7)).toBe(91.4); // 91.428...
    expect(oneDecimal(440, 7)).toBe(62.9); // 62.857...
    expect(oneDecimal(300, 7)).toBe(42.9);
    expect(oneDecimal(1, 4)).toBe(0.3); // 0.25: the half goes up
    expect(oneDecimal(1, 8)).toBe(0.1); // 0.125
    expect(oneDecimal(3, 20)).toBe(0.2); // 0.15: the half goes up
    expect(oneDecimal(2, 3)).toBe(0.7);
    expect(oneDecimal(0, 5)).toBe(0);
    expect(oneDecimal(500, 5)).toBe(100);
  });

  it("matches plain division wherever that is exact", () => {
    for (let numerator = 0; numerator <= 600; numerator += 5)
      expect(oneDecimal(numerator * 10, 100)).toBe(numerator / 10);
  });
});

describe("success and finished", () => {
  it("counts a percentage habit as a success with any progress", () => {
    expect(isSuccess("percent", 5)).toBe(true);
    expect(isSuccess("percent", 100)).toBe(true);
    expect(isSuccess("percent", 0)).toBe(false);
  });

  it("counts check and avoid habits as a success only at 100", () => {
    expect(isSuccess("check", 100)).toBe(true);
    expect(isSuccess("check", 0)).toBe(false);
    expect(isSuccess("avoid", 100)).toBe(true);
    expect(isSuccess("avoid", 0)).toBe(false);
  });

  it("never counts a habit that is not logged", () => {
    for (const kind of ["check", "percent", "avoid"] as const) {
      expect(isSuccess(kind, null)).toBe(false);
      expect(isSuccess(kind, undefined)).toBe(false);
      expect(isFinished(kind, null)).toBe(false);
      expect(isFinished(kind, undefined)).toBe(false);
    }
  });

  it("moves a habit to Done when it needs nothing more today", () => {
    expect(isFinished("check", 100)).toBe(true);
    expect(isFinished("check", 0)).toBe(false); // kept only for its note
    expect(isFinished("percent", 100)).toBe(true);
    expect(isFinished("percent", 95)).toBe(false);
    // An avoid habit is settled either way once it is answered.
    expect(isFinished("avoid", 100)).toBe(true);
    expect(isFinished("avoid", 0)).toBe(true);
  });
});

describe("schedule", () => {
  it("is every day when there is no schedule at all", () => {
    expect(currentWeekdays(habit({ schedule: [] }))).toBe(127);
    expect(isScheduled(habit({ schedule: [] }), "2026-11-17")).toBe(true);
  });

  it("is not due before it starts or once archived", () => {
    const one = habit({ start_date: "2026-11-10", archived_on: "2026-11-20" });
    expect(isScheduled(one, "2026-11-09")).toBe(false);
    expect(isScheduled(one, "2026-11-10")).toBe(true);
    expect(isScheduled(one, "2026-11-19")).toBe(true);
    // The day it is archived no longer counts.
    expect(isScheduled(one, "2026-11-20")).toBe(false);
    expect(isScheduled(one, "2026-12-01")).toBe(false);
  });

  it("follows the chosen weekdays", () => {
    const weekdays = habit({
      schedule: [{ start: "2026-01-01", weekdays: 0b0011111 }],
    });
    expect(isScheduled(weekdays, "2026-11-16")).toBe(true); // Monday
    expect(isScheduled(weekdays, "2026-11-20")).toBe(true); // Friday
    expect(isScheduled(weekdays, "2026-11-21")).toBe(false); // Saturday
    expect(isScheduled(weekdays, "2026-11-22")).toBe(false); // Sunday
  });

  it("keeps the old days for the past when the days change", () => {
    const changed = habit({
      // Given out of order on purpose: the order must not matter.
      schedule: [
        { start: "2026-11-16", weekdays: 0b1100000 }, // weekends, from the 16th
        { start: "2026-01-01", weekdays: 0b0011111 }, // weekdays, until then
      ],
    });
    expect(isScheduled(changed, "2026-11-13")).toBe(true); // Friday, old rule
    expect(isScheduled(changed, "2026-11-14")).toBe(false); // Saturday, old rule
    expect(isScheduled(changed, "2026-11-16")).toBe(false); // Monday, new rule
    expect(isScheduled(changed, "2026-11-21")).toBe(true); // Saturday, new rule
    expect(currentWeekdays(changed)).toBe(0b0011111); // the last one listed
  });

  it("uses the first rule for days before any rule begins", () => {
    const late = habit({
      start_date: "2026-01-01",
      schedule: [{ start: "2026-06-01", weekdays: 0b0000001 }], // Mondays
    });
    expect(isScheduled(late, "2026-03-02")).toBe(true); // a Monday
    expect(isScheduled(late, "2026-03-03")).toBe(false);
  });
});

describe("summarize", () => {
  it("weights the day's score by importance", () => {
    // The browser test's own example: (3*100 + 2*70 + 2*100) / 7 = 91.4
    const view = day([
      item("a", "check", 3, 100),
      item("b", "percent", 2, 70),
      item("c", "avoid", 2, 100),
    ]);
    expect(view.score).toBe(91.4);
    expect(view.due).toBe(3);
    expect(view.logged).toBe(3);
    expect(view.done).toBe(3); // 70% is progress, so a success
    expect(view.complete).toBe(2); // but not complete
  });

  it("counts a habit that is not logged as zero", () => {
    const view = day([item("a", "check", 3, 100), item("b", "check", 1, null)]);
    expect(view.score).toBe(75);
    expect(view.logged).toBe(1);
    expect(view.done).toBe(1);
    expect(view.complete).toBe(1);
  });

  it("counts a slip as logged but neither done nor complete", () => {
    const view = day([item("a", "avoid", 2, 0)]);
    expect(view.score).toBe(0);
    expect(view.logged).toBe(1);
    expect(view.done).toBe(0);
    expect(view.complete).toBe(0);
  });

  it("has no score on a day with nothing due", () => {
    const view = day([]);
    expect(view.score).toBeNull();
    expect(view.due).toBe(0);
  });

  it("reaches exactly 100 only when everything is complete", () => {
    expect(
      day([item("a", "check", 1, 100), item("b", "percent", 3, 100)]).score,
    ).toBe(100);
    expect(
      day([item("a", "check", 1, 100), item("b", "percent", 3, 95)]).score,
    ).toBe(96.3);
  });

  it("keeps everything else about the day", () => {
    const view = day([item("a", "check", 1, 100)]);
    expect(view.day).toBe("2026-11-17");
    expect(view.note).toBe("the day's own note");
  });
});

describe("applyLogChange", () => {
  const before = day([
    item("a", "check", 3, null),
    item("b", "percent", 2, 40, "slow start"),
    item("c", "avoid", 2, null),
  ]);

  it("logs a habit and works the day out again", () => {
    const after = applyLogChange(before, "a", { value: 100 });
    expect(after.items[0].entry).toEqual({
      habit_id: "a",
      day: "2026-11-17",
      value: 100,
      note: "",
    });
    expect(after.score).toBe(oneDecimal(3 * 100 + 2 * 40, 7));
    expect(after.logged).toBe(2);
    expect(after.complete).toBe(1);
  });

  it("keeps the note when only the value changes", () => {
    const after = applyLogChange(before, "b", { value: 80 });
    expect(after.items[1].entry).toMatchObject({
      value: 80,
      note: "slow start",
    });
  });

  it("replaces the note when one is given, even an empty one", () => {
    expect(
      applyLogChange(before, "b", { value: 40, note: "better" }).items[1].entry
        ?.note,
    ).toBe("better");
    expect(
      applyLogChange(before, "b", { value: 40, note: "" }).items[1].entry?.note,
    ).toBe("");
  });

  it("clears a habit back to not logged", () => {
    const after = applyLogChange(before, "b", { clear: true });
    expect(after.items[1].entry).toBeNull();
    expect(after.score).toBe(0);
    expect(after.logged).toBe(0);
  });

  it("removes an unscheduled habit optimistically on clear instead of leaving a phantom 0 item", () => {
    // 2026-11-17 is a Tuesday (weekdayIndex = 1); h-mon is only scheduled on Mondays (bit 0 = 1).
    const monOnly = habit({
      id: "h-mon",
      weight: 2,
      schedule: [{ start: "2026-01-01", weekdays: 1 }],
    });
    const tueDue = habit({ id: "h-due", weight: 2 });
    const start = day([
      {
        habit: tueDue,
        entry: { habit_id: "h-due", day: "2026-11-17", value: 100, note: "" },
      },
      {
        habit: monOnly,
        entry: { habit_id: "h-mon", day: "2026-11-17", value: 100, note: "" },
      },
    ]);
    expect(start.due).toBe(2);
    expect(start.score).toBe(100);

    const after = applyLogChange(start, "h-mon", { clear: true });
    expect(after.items.map((it) => it.habit.id)).toEqual(["h-due"]);
    expect(after.due).toBe(1);
    expect(after.score).toBe(100);
    expect(after.is_perfect).toBe(true);

    // If the DELETE fails, restoreEntry puts the unscheduled item back at its original index.
    const rolledBack = restoreEntry(
      after,
      "h-mon",
      start.items[1].entry,
      monOnly,
      1,
    );
    expect(rolledBack.items.map((it) => it.habit.id)).toEqual([
      "h-due",
      "h-mon",
    ]);
    expect(rolledBack.due).toBe(2);
    expect(rolledBack.score).toBe(100);
  });

  it("sets is_perfect false when 99.95%+ rounds display score to 100.0", () => {
    // 100 habits of weight 2 at 100 + 1 habit of weight 1 at 95 -> 20095 / 201 = 99.975% -> rounds to 100.0
    const items: DayItem[] = [
      ...Array.from({ length: 100 }, (_, i) => item(`h${i}`, "check", 2, 100)),
      item("h-pct", "percent", 1, 95),
    ];
    const view = day(items);
    expect(view.score).toBe(100);
    expect(view.due).toBe(101);
    expect(view.complete).toBe(100);
    expect(view.is_perfect).toBe(false);
  });

  it("leaves the day alone for a habit that is not on it", () => {
    const after = applyLogChange(before, "zzz", { value: 100 });
    expect(after).toEqual(before);
  });

  it("never changes the day it was given", () => {
    const snapshot = structuredClone(before);
    applyLogChange(before, "a", { value: 100 });
    applyLogChange(before, "b", { clear: true });
    expect(before).toEqual(snapshot);
  });

  it("makes a perfect day when the last habit is completed", () => {
    let view = before;
    view = applyLogChange(view, "a", { value: 100 });
    view = applyLogChange(view, "b", { value: 100 });
    expect(view.score).toBeLessThan(100);
    view = applyLogChange(view, "c", { value: 100 });
    expect(view.score).toBe(100);
    expect(view.complete).toBe(3);
  });
});

describe("restoreEntry", () => {
  it("puts back one habit and keeps changes made to others meanwhile", () => {
    const start = day([
      item("a", "check", 1, null),
      item("b", "check", 1, null),
    ]);
    // Two ticks in a row; then the first one's save fails.
    const both = applyLogChange(
      applyLogChange(start, "a", { value: 100 }),
      "b",
      { value: 100 },
    );
    const after = restoreEntry(both, "a", null);
    expect(after.items[0].entry).toBeNull();
    expect(after.items[1].entry?.value).toBe(100); // b's tick survives
    expect(after.score).toBe(50);
    expect(after.complete).toBe(1);
  });

  it("puts back the value and note a habit had before", () => {
    const start = day([item("a", "percent", 1, 40, "note")]);
    const changed = applyLogChange(start, "a", { value: 90, note: "new" });
    const after = restoreEntry(changed, "a", start.items[0].entry);
    expect(after).toEqual(start);
  });
});
