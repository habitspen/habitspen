import type { ImportPreview } from "./types";

function asRows(value: unknown): Record<string, unknown>[] {
  if (!Array.isArray(value)) return [];
  return value.filter(
    (item): item is Record<string, unknown> =>
      typeof item === "object" && item !== null && !Array.isArray(item),
  );
}

/**
 * Parses Habits Pen JSON backups (v2, v1, or legacy GET /api/export).
 */
export function parseHabitsPenJson(text: string): ImportPreview {
  let raw: unknown;
  try {
    raw = JSON.parse(text);
  } catch {
    throw new Error("This file is not valid JSON.");
  }
  if (typeof raw !== "object" || raw === null || Array.isArray(raw)) {
    throw new Error("This JSON file does not look like a Habits Pen export.");
  }
  const obj = raw as Record<string, unknown>;
  const format = obj.format;
  const version = obj.version;
  if (format !== undefined && format !== "habits-pen-backup") {
    throw new Error("This file is from a different app or format.");
  }
  if (version !== undefined && (typeof version !== "number" || version > 2)) {
    throw new Error("This backup uses a newer format than this app supports.");
  }
  const hasKnownTable =
    "habits" in obj ||
    "categories" in obj ||
    "entries" in obj ||
    "journal_entries" in obj;
  if (!hasKnownTable) {
    throw new Error("No habits or journal data found in this JSON file.");
  }

  const categories = asRows(obj.categories);
  const groups = asRows(obj.groups);
  const habits = asRows(obj.habits);
  const entries = asRows(obj.entries);
  const dayNotes = asRows(obj.day_notes);
  const journals = asRows(obj.journals);
  const journalEntries = asRows(obj.journal_entries);
  const journalPrompts = asRows(obj.journal_prompts);

  return {
    sourceLabel:
      format === "habits-pen-backup"
        ? `Habits Pen backup (v${typeof version === "number" ? version : 1})`
        : "Habits Pen JSON export",
    categories: categories.length,
    groups: groups.length,
    habits: habits.length,
    entries: entries.length,
    dayNotes: dayNotes.length,
    journals: journals.length,
    journalEntries: journalEntries.length,
    journalPrompts: journalPrompts.length,
    warnings: [],
    notes: [],
    payload: {
      categories,
      groups,
      habits,
      entries,
      day_notes: dayNotes,
      journals,
      journal_entries: journalEntries,
      journal_prompts: journalPrompts,
    },
  };
}
