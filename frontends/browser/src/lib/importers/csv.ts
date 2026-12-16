import { JOURNAL_BODY_MAX } from "../journal-view";
import type { ImportPreview } from "./types";

export const HABITS_CSV_TEMPLATE =
  "date,habit,routine,kind,value,note\n2026-12-01,Read,Morning,check,100,Chapter 3\n2026-12-01,Water,,percent,80,\n";

export const JOURNAL_CSV_TEMPLATE =
  'date,journal,title,body,mood,tags\n2026-12-01,Journal,Evening note,"Good progress #reading",good,reading\n';

export function parseCsvRows(input: string): string[][] {
  const text = input.replace(/^\uFEFF/, "");
  const rows: string[][] = [];
  let row: string[] = [];
  let field = "";
  let inQuotes = false;

  for (let i = 0; i < text.length; i++) {
    const ch = text[i];
    if (inQuotes) {
      if (ch === '"') {
        if (text[i + 1] === '"') {
          field += '"';
          i++;
        } else {
          inQuotes = false;
        }
      } else {
        field += ch;
      }
      continue;
    }
    if (ch === '"') {
      inQuotes = true;
    } else if (ch === ",") {
      row.push(field);
      field = "";
    } else if (ch === "\r") {
      if (text[i + 1] === "\n") i++;
      row.push(field);
      rows.push(row);
      row = [];
      field = "";
    } else if (ch === "\n") {
      row.push(field);
      rows.push(row);
      row = [];
      field = "";
    } else {
      field += ch;
    }
  }
  if (field.length > 0 || row.length > 0) {
    row.push(field);
    rows.push(row);
  }
  return rows.filter((r) => r.some((cell) => cell.trim() !== ""));
}

const ISO_DAY = /^\d{4}-\d{2}-\d{2}$/;
const VALID_KINDS = new Set(["check", "percent", "avoid"]);
const VALID_MOODS = new Set(["great", "good", "okay", "low", "rough"]);

function parseHabitValue(raw: string, kind: string): number {
  const s = raw.trim().toLowerCase();
  if (s === "yes" || s === "true" || s === "done" || s === "clean") return 100;
  if (s === "no" || s === "false" || s === "skip" || s === "slip") return 0;
  const num = Number(s);
  if (!Number.isFinite(num)) return 0;
  const clamped = Math.max(0, Math.min(100, Math.round(num)));
  if (kind === "percent") return clamped;
  return clamped > 0 ? 100 : 0;
}

export function parseCsvImport(text: string): ImportPreview {
  const rows = parseCsvRows(text);
  if (rows.length < 2) {
    throw new Error("This CSV file has no data rows.");
  }
  const headers = rows[0].map((h) => h.trim().toLowerCase());
  const idx = (name: string) => headers.indexOf(name);

  if (idx("body") !== -1 && idx("date") !== -1) {
    return parseJournalCsv(rows, headers);
  }
  if (idx("habit") !== -1 && idx("date") !== -1) {
    return parseHabitsCsv(rows, headers);
  }
  throw new Error(
    "Unrecognized CSV columns. Expected habits CSV (date,habit,routine,kind,value,note) or journal CSV (date,journal,title,body,mood,tags).",
  );
}

function parseHabitsCsv(rows: string[][], headers: string[]): ImportPreview {
  const col = (name: string) => headers.indexOf(name);
  const iDate = col("date");
  const iHabit = col("habit");
  const iRoutine = col("routine");
  const iKind = col("kind");
  const iValue = col("value");
  const iNote = col("note");

  const routineIds = new Map<string, string>();
  const categories: Record<string, unknown>[] = [];
  const habitIds = new Map<string, string>();
  const habitKinds = new Map<string, string>();
  const habitStart = new Map<string, string>();
  const habits: Record<string, unknown>[] = [];
  const entries: Record<string, unknown>[] = [];
  const entryKeys = new Set<string>();
  const warnings: string[] = [];

  for (let r = 1; r < rows.length; r++) {
    const line = rows[r];
    const day = (line[iDate] ?? "").trim();
    const habitName = (line[iHabit] ?? "").trim();
    if (!ISO_DAY.test(day) || !habitName) {
      warnings.push(`Skipped row ${r + 1}: invalid date or habit name.`);
      continue;
    }
    const routineName = iRoutine >= 0 ? (line[iRoutine] ?? "").trim() : "";
    let catId: string | null = null;
    if (routineName) {
      catId = routineIds.get(routineName) ?? null;
      if (!catId) {
        catId = `cat-${categories.length + 1}`;
        routineIds.set(routineName, catId);
        categories.push({
          id: catId,
          name: routineName.slice(0, 60),
          position: categories.length,
        });
      }
    }

    const rawKind =
      iKind >= 0 ? (line[iKind] ?? "").trim().toLowerCase() : "check";
    const kind = VALID_KINDS.has(rawKind) ? rawKind : "check";

    let hid = habitIds.get(habitName);
    if (!hid) {
      hid = `hab-${habits.length + 1}`;
      habitIds.set(habitName, hid);
      habitKinds.set(hid, kind);
      habitStart.set(hid, day);
      habits.push({
        id: hid,
        name: habitName.slice(0, 100),
        kind,
        category_id: catId,
        category_ids: catId ? [catId] : [],
        schedule: [{ start: day, weekdays: 127 }],
        start_date: day,
        position: habits.length,
      });
    } else if (day < (habitStart.get(hid) ?? day)) {
      habitStart.set(hid, day);
      const hObj = habits.find((h) => h.id === hid);
      if (hObj) {
        hObj.start_date = day;
        hObj.schedule = [{ start: day, weekdays: 127 }];
      }
    }

    const effectiveKind = habitKinds.get(hid) ?? kind;
    const rawVal = iValue >= 0 ? (line[iValue] ?? "100") : "100";
    const value = parseHabitValue(rawVal, effectiveKind);
    const note = iNote >= 0 ? (line[iNote] ?? "").trim().slice(0, 5000) : "";
    const key = `${hid}:${day}`;
    if (!entryKeys.has(key)) {
      entryKeys.add(key);
      entries.push({ habit_id: hid, day, value, note });
    }
  }

  if (habits.length === 0) {
    throw new Error("No valid habit rows found in this CSV file.");
  }

  return {
    sourceLabel: "Habits CSV",
    categories: categories.length,
    habits: habits.length,
    entries: entries.length,
    dayNotes: 0,
    journals: 0,
    journalEntries: 0,
    journalPrompts: 0,
    warnings,
    payload: {
      categories,
      habits,
      entries,
      day_notes: [],
      journals: [],
      journal_entries: [],
      journal_prompts: [],
    },
  };
}

function parseJournalCsv(rows: string[][], headers: string[]): ImportPreview {
  const col = (name: string) => headers.indexOf(name);
  const iDate = col("date");
  const iJournal = col("journal");
  const iTitle = col("title");
  const iBody = col("body");
  const iMood = col("mood");
  const iTags = col("tags");

  const journalIds = new Map<string, string>();
  const journals: Record<string, unknown>[] = [];
  const journalEntries: Record<string, unknown>[] = [];
  const warnings: string[] = [];

  for (let r = 1; r < rows.length; r++) {
    const line = rows[r];
    const day = (line[iDate] ?? "").trim();
    const body = (line[iBody] ?? "").trim();
    if (!ISO_DAY.test(day) || !body) {
      warnings.push(`Skipped row ${r + 1}: invalid date or empty body.`);
      continue;
    }
    const jName = iJournal >= 0 ? (line[iJournal] ?? "").trim() : "Journal";
    let jid: string | null = null;
    if (jName && jName.toLowerCase() !== "journal") {
      jid = journalIds.get(jName) ?? null;
      if (!jid) {
        jid = `j-${journals.length + 1}`;
        journalIds.set(jName, jid);
        journals.push({
          id: jid,
          name: jName.slice(0, 40),
          is_main: false,
          position: journals.length + 1,
        });
      }
    }

    const title = iTitle >= 0 ? (line[iTitle] ?? "").trim().slice(0, 120) : "";
    const rawMood = iMood >= 0 ? (line[iMood] ?? "").trim().toLowerCase() : "";
    const mood = VALID_MOODS.has(rawMood) ? rawMood : null;
    const rawTags = iTags >= 0 ? (line[iTags] ?? "") : "";
    const tags = rawTags
      .split(/[,\s]+/)
      .map((t) => t.trim().replace(/^#/, "").toLowerCase())
      .filter((t) => /^[a-z0-9][a-z0-9_-]{0,29}$/.test(t));

    const entryAt = Date.parse(`${day}T12:00:00Z`) || Date.now();
    journalEntries.push({
      id: `je-${journalEntries.length + 1}`,
      journal_id: jid,
      day,
      entry_at: entryAt,
      title,
      body: body.slice(0, JOURNAL_BODY_MAX),
      mood,
      tags: Array.from(new Set(tags)).slice(0, 20),
    });
  }

  if (journalEntries.length === 0) {
    throw new Error("No valid journal rows found in this CSV file.");
  }

  return {
    sourceLabel: "Journal CSV",
    categories: 0,
    habits: 0,
    entries: 0,
    dayNotes: 0,
    journals: journals.length,
    journalEntries: journalEntries.length,
    journalPrompts: 0,
    warnings,
    payload: {
      categories: [],
      habits: [],
      entries: [],
      day_notes: [],
      journals,
      journal_entries: journalEntries,
      journal_prompts: [],
    },
  };
}
