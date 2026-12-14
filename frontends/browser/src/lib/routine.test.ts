// Today's timeline against the cases the phone app checks too
// (shared/routine-cases.json).

import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import type { Category, DayItem, Habit, Kind } from "./api";
import { currentRoutineIndex, inDayOrder, minuteOf, routine } from "./routine";

interface Cases {
  collections: {
    id: string;
    name: string;
    position: number;
    start_time: string | null;
  }[];
  habits: { id: string; collection: string | null; kind: Kind }[];
  cases: {
    name: string;
    minute: number | null;
    collections?: Cases["collections"];
    logged: Record<string, number>;
    expect: unknown[];
  }[];
  current_collections: {
    id: string;
    start_time: string | null;
    end_time: string | null;
  }[];
  current_cases: {
    name: string;
    minute: number;
    due: string[];
    expect: string | null;
  }[];
}

const file: Cases = JSON.parse(
  readFileSync(
    new URL("../../../../shared/routine-cases.json", import.meta.url),
    "utf8",
  ),
);
const DAY = "2026-03-02";

const collections = (list: Cases["collections"]): Category[] =>
  list
    .map((c) => ({ ...c, color: "gray" }))
    .sort((a, b) => a.position - b.position);

const habits: Habit[] = file.habits.map((h) => ({
  id: h.id,
  category_id: h.collection,
  name: h.id,
  description: "",
  kind: h.kind,
  weight: 2,
  schedule: [{ start: DAY, weekdays: 127 }],
  reminder_time: null,
  color: "blue",
  position: 0,
  start_date: DAY,
  archived_on: null,
}));

describe("the timeline follows the shared cases", () => {
  for (const c of file.cases) {
    it(c.name, () => {
      const items: DayItem[] = habits.map((habit) => ({
        habit,
        entry:
          c.logged[habit.id] === undefined
            ? null
            : {
                habit_id: habit.id,
                day: DAY,
                value: c.logged[habit.id],
                note: "",
              },
      }));
      const stops = routine(
        items,
        collections(c.collections ?? file.collections),
        c.minute,
      );
      expect(
        stops.map((stop) => ({
          stop: stop.category?.id ?? null,
          mark: stop.mark,
          featured: stop.featured,
          passed: stop.passed,
          finished: stop.finished,
          total: stop.total,
        })),
      ).toEqual(c.expect);
    });
  }
});

describe("the Current button follows the shared cases", () => {
  const cards = file.current_collections;
  for (const c of file.current_cases) {
    it(c.name, () => {
      const index = currentRoutineIndex(cards, c.minute, new Set(c.due));
      expect(index === null ? null : cards[index].id).toBe(c.expect);
    });
  }
});

describe("collections", () => {
  it("read times as minutes since midnight", () => {
    expect(minuteOf("05:20")).toBe(320);
    expect(minuteOf("23:59")).toBe(1439);
    expect(minuteOf(null)).toBeNull();
    expect(minuteOf("5:20")).toBeNull();
  });

  it("list the timed ones by time, then the rest in their own order", () => {
    const order = inDayOrder(collections(file.collections)).map((c) => c.id);
    expect(order).toEqual([
      "fajr",
      "empty",
      "zohr",
      "asr",
      "maghrib",
      "isha",
      "anytime",
      "learning",
    ]);
  });
});
