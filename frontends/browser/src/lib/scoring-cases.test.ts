import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import type { DayItem, DayView, Habit, Kind, Segment } from "./api";
import { isScheduled, isSuccess, oneDecimal, summarize } from "./habits";

// The scoring rules' shared example cases (shared/scoring-cases.json at the
// repository root), generated from the server's rules by
// backend/tests/scoring_cases.py. The server and the phone app check their
// copies of the rules against the same file. A case that fails here is a
// disagreement with the server: a question for the owner, not something to
// settle by changing one copy. The web has no streaks or rates of its own (it
// shows the server's), so it checks the rules it has.
//
// Read when the tests run, not imported: the web app's Docker build checks
// the types of these files with only frontends/browser in reach.

type HabitCase = {
  id?: string;
  kind: Kind;
  weight: number;
  start_date: string;
  archived_on: string | null;
  schedule: Segment[];
};

type Cases = {
  one_decimal: {
    numerator: number;
    denominator: number;
    expected: number;
    note: string;
  }[];
  is_success: { kind: Kind; value: number | null; expected: boolean }[];
  scheduled: {
    name: string;
    habit: HabitCase;
    expected: Record<string, boolean>;
  }[];
  day_score: {
    name: string;
    items: [number, number | null][];
    expected: number | null;
  }[];
  days: {
    name: string;
    day: string;
    habits: HabitCase[];
    values: Record<string, number>;
    expected: {
      counted: string[];
      score: number | null;
      due: number;
      done: number;
      complete: number;
      logged: number;
    };
  }[];
};

const cases: Cases = JSON.parse(
  readFileSync(
    new URL("../../../../shared/scoring-cases.json", import.meta.url),
    "utf8",
  ),
);

function habit(spec: HabitCase, id = "h"): Habit {
  return {
    id: spec.id ?? id,
    category_id: null,
    name: spec.id ?? id,
    description: "",
    kind: spec.kind,
    weight: spec.weight,
    schedule: spec.schedule,
    reminder_time: null,
    color: "blue",
    position: 0,
    start_date: spec.start_date,
    archived_on: spec.archived_on,
  };
}

const EMPTY_DAY: Omit<DayView, "day"> = {
  score: null,
  due: 0,
  done: 0,
  complete: 0,
  logged: 0,
  note: "",
  items: [],
};

describe("shared scoring cases", () => {
  it("rounds to one decimal, halves up", () => {
    for (const c of cases.one_decimal) {
      expect(oneDecimal(c.numerator, c.denominator), c.note).toBe(c.expected);
    }
  });

  it("decides success per kind", () => {
    for (const c of cases.is_success) {
      expect(isSuccess(c.kind, c.value), `${c.kind} ${c.value}`).toBe(
        c.expected,
      );
    }
  });

  for (const c of cases.scheduled) {
    it(`scheduled: ${c.name}`, () => {
      const h = habit(c.habit);
      const got = Object.fromEntries(
        Object.keys(c.expected).map((day) => [day, isScheduled(h, day)]),
      );
      expect(got).toEqual(c.expected);
    });
  }

  for (const c of cases.day_score) {
    it(`day score: ${c.name}`, () => {
      const items: DayItem[] = c.items.map(([weight, value], n) => ({
        habit: habit(
          {
            kind: "percent",
            weight,
            start_date: "2026-03-02",
            archived_on: null,
            schedule: [],
          },
          `h${n}`,
        ),
        entry:
          value === null
            ? null
            : { habit_id: `h${n}`, day: "2026-03-02", value, note: "" },
      }));
      expect(summarize({ ...EMPTY_DAY, day: "2026-03-02" }, items).score).toBe(
        c.expected,
      );
    });
  }

  // The server decides which habits are on a day's view; the web shows them
  // and works out the totals again after each change (summarize). Here the
  // habits that count are picked with the web's own isScheduled.
  for (const c of cases.days) {
    it(`day: ${c.name}`, () => {
      const items: DayItem[] = c.habits
        .map((spec) => habit(spec))
        .filter((h) => c.values[h.id] !== undefined || isScheduled(h, c.day))
        .map((h) => ({
          habit: h,
          entry:
            c.values[h.id] === undefined
              ? null
              : {
                  habit_id: h.id,
                  day: c.day,
                  value: c.values[h.id],
                  note: "",
                },
        }));
      expect(items.map((item) => item.habit.id)).toEqual(c.expected.counted);
      const view = summarize({ ...EMPTY_DAY, day: c.day }, items);
      const { score, due, done, complete, logged } = c.expected;
      expect({
        score: view.score,
        due: view.due,
        done: view.done,
        complete: view.complete,
        logged: view.logged,
      }).toEqual({ score, due, done, complete, logged });
    });
  }
});
