import { parseCsvRows } from "./csv";
import { cut, logDays } from "./rules";
import type { ImportPreview } from "./types";

/**
 * Parses Loop Habit Tracker CSV exports (`Habits.csv` + `Checkmarks.csv`, or
 * `Checkmarks.csv` alone).
 */
export function parseLoopCsv(
  checkmarksText: string,
  habitsMetaText?: string,
): ImportPreview {
  const checkRows = parseCsvRows(checkmarksText);
  if (checkRows.length < 2) {
    throw new Error("Loop Checkmarks.csv has no rows.");
  }
  const headers = checkRows[0].map((h) => h.trim());
  if (headers[0].toLowerCase() !== "date") {
    throw new Error("This does not look like a Loop Checkmarks.csv file.");
  }

  const metaByName = new Map<string, { description: string; kind: string }>();
  if (habitsMetaText) {
    const metaRows = parseCsvRows(habitsMetaText);
    if (metaRows.length >= 2) {
      const mh = metaRows[0].map((h) => h.trim().toLowerCase());
      const iName = mh.indexOf("name");
      const iQuestion = mh.indexOf("question");
      const iDesc = mh.indexOf("description");
      const iType = mh.indexOf("type");
      for (let r = 1; r < metaRows.length; r++) {
        const line = metaRows[r];
        const name = (line[iName] ?? "").trim();
        if (!name) continue;
        const desc =
          (iDesc >= 0 ? line[iDesc] : "") ||
          (iQuestion >= 0 ? line[iQuestion] : "") ||
          "";
        const rawType =
          iType >= 0 ? (line[iType] ?? "").trim().toLowerCase() : "";
        const kind =
          rawType === "1" || rawType === "numerical" ? "percent" : "check";
        metaByName.set(name, { description: cut(desc.trim(), 2000), kind });
      }
    }
  }

  const isLogDay = logDays();
  const habitNames = headers.slice(1).filter((n) => n.length > 0);
  const habits: Record<string, unknown>[] = [];
  const entries: Record<string, unknown>[] = [];
  const earliestByHabit = new Map<string, string>();
  const habitIds = habitNames.map((_, idx) => `loop-${idx + 1}`);

  for (let r = 1; r < checkRows.length; r++) {
    const line = checkRows[r];
    const day = (line[0] ?? "").trim();
    if (!isLogDay(day)) continue;
    for (let c = 0; c < habitNames.length; c++) {
      const raw = (line[c + 1] ?? "").trim();
      if (!raw) continue;
      const num = Number(raw);
      if (!Number.isFinite(num) || num < 0) continue; // -1 = UNKNOWN in Loop
      const hid = habitIds[c];
      const prev = earliestByHabit.get(hid);
      if (!prev || day < prev) earliestByHabit.set(hid, day);

      const meta = metaByName.get(habitNames[c]);
      const isPercent = meta?.kind === "percent";
      const value = isPercent
        ? Math.max(0, Math.min(100, Math.round(num)))
        : num > 0
          ? 100
          : 0;
      entries.push({ habit_id: hid, day, value, note: "" });
    }
  }

  const fallbackStart = new Date().toISOString().slice(0, 10);
  for (let c = 0; c < habitNames.length; c++) {
    const name = habitNames[c];
    const hid = habitIds[c];
    const meta = metaByName.get(name);
    const startDate = earliestByHabit.get(hid) ?? fallbackStart;
    habits.push({
      id: hid,
      name: cut(name, 100),
      description: meta?.description ?? "",
      kind: meta?.kind ?? "check",
      schedule: [{ start: startDate, weekdays: 127 }],
      start_date: startDate,
      position: c,
    });
  }

  if (habits.length === 0) {
    throw new Error("No habits found in Loop export.");
  }

  return {
    sourceLabel: "Loop Habit Tracker",
    categories: 0,
    groups: 0,
    habits: habits.length,
    entries: entries.length,
    dayNotes: 0,
    journals: 0,
    journalEntries: 0,
    journalPrompts: 0,
    warnings: [],
    notes: [],
    payload: {
      categories: [],
      groups: [],
      habits,
      entries,
      day_notes: [],
      journals: [],
      journal_entries: [],
      journal_prompts: [],
    },
  };
}
