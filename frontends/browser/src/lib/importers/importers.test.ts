import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";
import { parseCsvImport } from "./csv";
import { parseHabitsPenJson } from "./json";
import { parseLoopCsv } from "./loop";

const SHARED_CASES = resolve(process.cwd(), "../../shared/import-cases");

describe("importers", () => {
  it("parses Habits Pen v2 JSON fixture", () => {
    const raw = readFileSync(
      resolve(SHARED_CASES, "habits-pen-v2.json"),
      "utf8",
    );
    const preview = parseHabitsPenJson(raw);
    expect(preview.sourceLabel).toBe("Habits Pen backup (v2)");
    expect(preview.categories).toBe(1);
    expect(preview.habits).toBe(1);
    expect(preview.entries).toBe(1);
    expect(preview.dayNotes).toBe(1);
    expect(preview.journals).toBe(1);
    expect(preview.journalEntries).toBe(1);
    expect(preview.journalPrompts).toBe(1);
  });

  it("parses habits CSV fixture with routines and kinds", () => {
    const raw = readFileSync(
      resolve(SHARED_CASES, "habits-sample.csv"),
      "utf8",
    );
    const preview = parseCsvImport(raw);
    expect(preview.sourceLabel).toBe("Habits CSV");
    expect(preview.categories).toBe(1);
    expect(preview.habits).toBe(2);
    expect(preview.entries).toBe(3);
  });

  it("parses journal CSV fixture with secondary journals and tags", () => {
    const raw = readFileSync(
      resolve(SHARED_CASES, "journal-sample.csv"),
      "utf8",
    );
    const preview = parseCsvImport(raw);
    expect(preview.sourceLabel).toBe("Journal CSV");
    expect(preview.journals).toBe(1); // "Work" (Journal maps to main)
    expect(preview.journalEntries).toBe(2);
    expect(preview.payload.journal_entries[1].tags).toEqual([
      "work",
      "shipping",
    ]);
  });

  it("parses Loop Habit Tracker Checkmarks.csv + Habits.csv", () => {
    const checkmarks = "Date,Read,Water\n2026-12-01,2,80\n2026-12-02,0,-1\n";
    const meta =
      "Position,Name,Question,Description,NumRepetitions,Interval,Color,Type\n" +
      "1,Read,Did you read?,20 pages,1,1,#0000ff,0\n" +
      "2,Water,Drink water,,1,1,#00aaff,1\n";
    const preview = parseLoopCsv(checkmarks, meta);
    expect(preview.sourceLabel).toBe("Loop Habit Tracker");
    expect(preview.habits).toBe(2);
    expect(preview.entries).toBe(3); // -1 skipped
    expect(preview.payload.habits[1].kind).toBe("percent");
  });
});
