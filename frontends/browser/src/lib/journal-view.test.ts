import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import type { Journal, JournalEntry } from "./api";
import { AA_TEXT, contrastRatio } from "./contrast";
import {
  allEntryTags,
  allPrompts,
  CURATED_PROMPTS,
  dayScoreSummary,
  defaultJournalIdFor,
  deleteJournalConfirmTitle,
  filterJournalEntries,
  formatQuietTime,
  formatSheetTime,
  groupJournalEntries,
  JOURNAL_MOODS,
  journalDayLabel,
  legacyTagsNotInBody,
  normalizeTag,
  normalizeTags,
  shufflePrompt,
  sortJournals,
  tagSuggestions,
} from "./journal-view";

function makeEntry(overrides: Partial<JournalEntry> = {}): JournalEntry {
  return {
    id: "e1",
    day: "2026-12-03",
    entry_at: 1_764_756_000_000,
    body: "Default body",
    mood: null,
    tags: [],
    habit_id: null,
    category_id: null,
    prompt_text: "",
    source_label: "",
    updated_at: 1_764_756_000_000,
    ...overrides,
  };
}

describe("journal-view helpers", () => {
  it("groups entries newest day first and newest entry_at first within a day", () => {
    const groups = groupJournalEntries([
      makeEntry({ id: "a", day: "2026-12-01", entry_at: 100 }),
      makeEntry({ id: "b", day: "2026-12-03", entry_at: 200 }),
      makeEntry({ id: "c", day: "2026-12-03", entry_at: 500 }),
    ]);
    expect(groups.map((g) => g.day)).toEqual(["2026-12-03", "2026-12-01"]);
    expect(groups[0].entries.map((e) => e.id)).toEqual(["c", "b"]);
  });

  it("formats daily habit score summary and hides when 0 due", () => {
    expect(dayScoreSummary({ score: 80.4, due: 5, complete: 4 })).toBe(
      "80% · 4 of 5 done",
    );
    expect(dayScoreSummary({ score: null, due: 0, complete: 0 })).toBeNull();
    expect(dayScoreSummary(null)).toBeNull();
  });

  it("shuffles prompts without repeating the current prompt when >1 exist", () => {
    const shared = JSON.parse(
      readFileSync(
        new URL("../../../../shared/journal-prompts.json", import.meta.url),
        "utf8",
      ),
    );
    expect(CURATED_PROMPTS).toEqual(shared);
    expect(CURATED_PROMPTS).toHaveLength(24);
    const pool = allPrompts([]);
    const current = pool[0].id;
    for (const r of [0, 0.25, 0.5, 0.99]) {
      const picked = shufflePrompt(pool, current, () => r);
      expect(picked).not.toBeNull();
      expect(picked!.id).not.toBe(current);
    }
    expect(shufflePrompt([pool[0]], pool[0].id)?.id).toBe(pool[0].id);
  });

  it("normalizes, deduplicates, and caps tags at 10", () => {
    expect(normalizeTag(" #Work ")).toBe("work");
    expect(normalizeTag("bad tag!")).toBeNull();
    expect(
      normalizeTags([
        "#Work",
        "work",
        "t1",
        "t2",
        "t3",
        "t4",
        "t5",
        "t6",
        "t7",
        "t8",
        "t9",
        "t10",
        "t11",
      ]),
    ).toEqual(["work", "t1", "t2", "t3", "t4", "t5", "t6", "t7", "t8", "t9"]);
    expect(
      tagSuggestions("wo", ["work", "workout", "gratitude"], ["work"]),
    ).toEqual(["workout"]);
  });

  it("filters by query, mood, tag, and linked habit/routine", () => {
    const entries = [
      makeEntry({
        id: "1",
        body: "Great run today",
        mood: "great",
        tags: ["fitness"],
        habit_id: "h1",
      }),
      makeEntry({
        id: "2",
        body: "Quiet evening",
        mood: "good",
        tags: ["wind_down"],
        category_id: "c1",
      }),
    ];
    expect(
      filterJournalEntries(entries, {
        q: "run",
        mood: "great",
        tag: "fitness",
        habitId: "h1",
      }).map((e) => e.id),
    ).toEqual(["1"]);
    expect(
      filterJournalEntries(entries, { categoryId: "c1" }).map((e) => e.id),
    ).toEqual(["2"]);

    const titled = [
      makeEntry({
        id: "t1",
        title: "Long meeting",
        body: "Skipped walk",
        prompt_text: "What drained you?",
        tags: ["office"],
      }),
    ];
    expect(filterJournalEntries(titled, { q: "meeting" })).toHaveLength(1);
    expect(filterJournalEntries(titled, { q: "drained" })).toHaveLength(1);
    expect(filterJournalEntries(titled, { q: "#office" })).toHaveLength(1);
  });

  it("formats Quiet day labels, 24h times, and legacy tag helpers", () => {
    expect(journalDayLabel("2026-12-08", "2026-12-08")).toBe("Today, 8 Dec");
    expect(journalDayLabel("2026-12-07", "2026-12-08")).toBe(
      "Yesterday, 7 Dec",
    );
    expect(journalDayLabel("2026-12-06", "2026-12-08")).toBe("Sunday, 6 Dec");
    expect(journalDayLabel("2025-12-06", "2026-12-08")).toContain("2025");

    const am = new Date(2026, 11, 8, 9, 54).getTime();
    expect(formatQuietTime(am)).toBe("9:54");
    expect(formatSheetTime(am)).toBe("09:54");

    const entry = makeEntry({
      body: "Morning #run",
      tags: ["run", "legacy"],
    });
    expect(legacyTagsNotInBody(entry)).toEqual(["legacy"]);
    expect(allEntryTags(entry)).toEqual(["run", "legacy"]);
  });

  it("passes WCAG AA contrast (>= 4.5:1) on all 5 mood pill colours", () => {
    expect(JOURNAL_MOODS).toHaveLength(5);
    for (const m of JOURNAL_MOODS) {
      expect(
        contrastRatio(m.deep, m.tint),
        `${m.id} deep on tint`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
      expect(
        contrastRatio(m.color, "#FFFFFF"),
        `${m.id} on white`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
    }
  });

  it("sorts journals with main first, picks defaultJournalIdFor, and formats deleteJournalConfirmTitle", () => {
    const journals: Journal[] = [
      {
        id: "j-work",
        name: "Work",
        color: "blue",
        is_main: false,
        position: 2,
        updated_at: 0,
      },
      {
        id: "j-main",
        name: "Journal",
        color: "orange",
        is_main: true,
        position: 1,
        updated_at: 0,
      },
      {
        id: "j-del",
        name: "Deleted",
        color: "red",
        is_main: false,
        position: 0,
        updated_at: 0,
        deleted: true,
      },
    ];
    expect(sortJournals(journals).map((j) => j.id)).toEqual([
      "j-main",
      "j-work",
    ]);
    expect(defaultJournalIdFor(journals, null)).toBe("j-main");
    expect(defaultJournalIdFor(journals, "j-work")).toBe("j-work");
    expect(defaultJournalIdFor(journals, "j-missing")).toBe("j-main");

    expect(deleteJournalConfirmTitle("Work", 0)).toBe(
      "Delete 'Work' and its 0 entries?",
    );
    expect(deleteJournalConfirmTitle("Work", 1)).toBe(
      "Delete 'Work' and its 1 entry?",
    );
    expect(deleteJournalConfirmTitle("Work", 42)).toBe(
      "Delete 'Work' and its 42 entries?",
    );
  });
});
