import { isHabitIcon, normalizeColor } from "../hp-days";
import {
  JOURNAL_BODY_MAX,
  JOURNAL_NAME_MAX,
  JOURNAL_PROMPT_MAX,
  JOURNAL_TITLE_MAX,
  moodMeta,
  normalizeTags,
} from "../journal-view";
import { cut, logDays } from "./rules";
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

const VALID_KINDS = new Set(["check", "percent", "avoid"]);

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

/** The names of a header's columns, as they are looked up. */
export const columnNames = (header: readonly string[]): string[] =>
  header.map((name) => name.trim().toLowerCase());

// Both exports put a ' in front of a cell a spreadsheet would run as a formula
// (backend/app/routers/stats.py FORMULA, the same rule). It is taken off again.
const GUARD = /^'(?='*(?:[ \t\n\v\f\r\xa0]*[=+\-@]|[\t\r\n]))/;

/** Reads the cells of a file by the names of their columns. */
class Columns {
  /** The server's export calls the day "day"; the templates and the Android app's export "date". */
  readonly isServerExport: boolean;

  constructor(private readonly names: readonly string[]) {
    this.isServerExport = names.includes("day");
  }

  has(name: string): boolean {
    return this.names.includes(name);
  }

  /** A cell without the spaces around it, or [missing] where the row has none. */
  word(row: readonly string[], name: string, missing = ""): string {
    return this.cell(row, name, missing).trim();
  }

  /** Text somebody wrote: exactly as it was when it comes from the server. */
  text(row: readonly string[], name: string): string {
    const cell = this.cell(row, name, "");
    return this.isServerExport ? cell : cell.trim();
  }

  day(row: readonly string[]): string {
    return this.word(row, this.isServerExport ? "day" : "date");
  }

  private cell(row: readonly string[], name: string, missing: string): string {
    const cell = row[this.names.indexOf(name)] ?? missing;
    return cell.startsWith("'") ? cell.replace(GUARD, "") : cell;
  }
}

/**
 * The names in a cell that can hold several. A `;` stands between them, and one
 * that belongs to a name is written `\;` (stats.py `_names`).
 */
function namesIn(cell: string): string[] {
  const names = cell.match(/(?:\\[\\;]|[^;])+/g) ?? [];
  return names
    .map((name) => name.replace(/\\([\\;])/g, "$1").trim())
    .filter((name) => name !== "");
}

/** Rows for things a file only names (routines, groups, journals), each once. */
class Named {
  readonly rows: Record<string, unknown>[] = [];
  private readonly ids = new Map<string, string>();

  constructor(
    private readonly prefix: string,
    private readonly longest: number,
    private readonly more: (
      index: number,
    ) => Record<string, unknown> = () => ({}),
  ) {}

  idOf(name: string): string {
    let id = this.ids.get(name);
    if (!id) {
      const index = this.rows.length;
      id = `${this.prefix}-${index + 1}`;
      this.ids.set(name, id);
      this.rows.push({
        id,
        name: cut(name, this.longest),
        position: index,
        ...this.more(index),
      });
    }
    return id;
  }
}

export function parseCsvImport(text: string): ImportPreview {
  const [header, ...rows] = parseCsvRows(text);
  if (rows.length === 0) {
    throw new Error("This CSV file has no data rows.");
  }
  const columns = new Columns(columnNames(header));
  if (columns.has("day") || columns.has("date")) {
    if (columns.has("body")) return parseJournalCsv(rows, columns);
    if (columns.has("habit")) return parseHabitsCsv(rows, columns);
  }
  throw new Error(
    "Unrecognized CSV columns. Expected habits CSV (date,habit,routine,kind,value,note) or journal CSV (date,journal,title,body,mood,tags).",
  );
}

/** What an export says about a habit, in each of its rows. */
const ABOUT_A_HABIT = [
  "kind",
  "routines",
  "routine",
  "weight",
  "color",
  "icon",
  "tile_size",
  "group",
];

type ReadHabit = { id: string; kind: string; start_date: string };

/** Habits the file can't tell apart, and how many rows each day has had. */
interface Alike {
  habits: ReadHabit[];
  rowsOn: Map<string, number>;
}

function parseHabitsCsv(rows: string[][], columns: Columns): ImportPreview {
  const isLogDay = logDays();
  const routines = new Named("cat", 60);
  const groups = new Named("grp", 60);
  const habits: ReadHabit[] = [];
  const known = new Map<string, Alike>();
  const entries: Record<string, unknown>[] = [];
  const warnings: string[] = [];
  // The server's export and the Android app's; the template has no groups.
  const isExport = columns.isServerExport || columns.has("group");
  // Filled in every row an app wrote, seldom in one somebody added.
  const always = columns.has("weight") ? "weight" : "kind";

  rows.forEach((row, index) => {
    const word = (name: string) => columns.word(row, name);
    const day = columns.day(row);
    const name = word("habit");
    if (!isLogDay(day) || !name) {
      warnings.push(`Skipped row ${index + 2}: invalid date or habit name.`);
      return;
    }

    // Two habits can have one name. In an export the rest of the row tells them
    // apart; a row somebody added with less in it is the first one's.
    const key =
      isExport && word(always)
        ? [name, ...ABOUT_A_HABIT.map(word)].join("\0")
        : name;
    let alike = known.get(key);
    if (!alike) {
      alike = { habits: [], rowsOn: new Map() };
      known.set(key, alike);
      if (!known.has(name)) known.set(name, alike);
    }
    // A habit has one row a day. One more is, in an export, another habit that
    // looks the same, and in a file made by hand a mistake: the first counts.
    const nth = alike.rowsOn.get(day) ?? 0;
    alike.rowsOn.set(day, nth + 1);
    if (nth > 0 && !isExport) return;
    let habit = alike.habits[nth];
    if (!habit) {
      // Its first row says what it is like.
      const kind = word("kind").toLowerCase();
      const weight = Number(word("weight"));
      const color = word("color");
      const icon = word("icon");
      const tileSize = word("tile_size");
      const group = word("group");
      const categoryIds = [
        ...new Set(
          namesIn(word("routines") || word("routine")).map((routine) =>
            routines.idOf(routine),
          ),
        ),
      ];
      const made = {
        id: `hab-${habits.length + 1}`,
        name: cut(name, 100),
        kind: VALID_KINDS.has(kind) ? kind : "check",
        ...([1, 2, 3].includes(weight) && { weight }),
        ...(color && { color: normalizeColor(color) }),
        ...(isHabitIcon(icon) && { icon }),
        ...((tileSize === "wide" || tileSize === "compact") && {
          tile_size: tileSize,
        }),
        category_id: categoryIds[0] ?? null,
        category_ids: categoryIds,
        group_id: group ? groups.idOf(group) : null,
        schedule: [{ start: day, weekdays: 127 }],
        start_date: day,
        position: habits.length,
      };
      habit = made;
      habits.push(made);
      alike.habits.push(made);
    } else if (day < habit.start_date) {
      Object.assign(habit, {
        start_date: day,
        schedule: [{ start: day, weekdays: 127 }],
      });
    }

    entries.push({
      habit_id: habit.id,
      day,
      value: parseHabitValue(columns.word(row, "value", "100"), habit.kind),
      note: cut(columns.text(row, "note"), 5000),
    });
  });

  if (habits.length === 0) {
    throw new Error("No valid habit rows found in this CSV file.");
  }

  return {
    sourceLabel: "Habits CSV",
    categories: routines.rows.length,
    groups: groups.rows.length,
    habits: habits.length,
    entries: entries.length,
    dayNotes: 0,
    journals: 0,
    journalEntries: 0,
    journalPrompts: 0,
    warnings,
    notes: [],
    payload: {
      categories: routines.rows,
      groups: groups.rows,
      habits,
      entries,
      day_notes: [],
      journals: [],
      journal_entries: [],
      journal_prompts: [],
    },
  };
}

/** When an entry was written, or noon of its day where the file doesn't say. */
function writtenAt(cell: string, day: string): number {
  // Digits only: a spreadsheet may have saved it as "1.7985E+12", hours off.
  const at = /^\d+$/.test(cell) ? Number(cell) : 0;
  const isTime = at >= Date.UTC(2000, 0, 1) && at <= Date.now() + 86_400_000;
  return isTime ? at : Date.parse(`${day}T12:00:00Z`);
}

function parseJournalCsv(rows: string[][], columns: Columns): ImportPreview {
  const isLogDay = logDays();
  const journals = new Named("j", JOURNAL_NAME_MAX, (index) => ({
    is_main: false,
    position: index + 1,
  }));
  const journalEntries: Record<string, unknown>[] = [];
  const warnings: string[] = [];
  let linked = 0;

  rows.forEach((row, index) => {
    const word = (name: string) => columns.word(row, name);
    const day = columns.day(row);
    const body = columns.text(row, "body");
    if (!isLogDay(day) || !body.trim()) {
      warnings.push(`Skipped row ${index + 2}: invalid date or empty body.`);
      return;
    }
    const journal = word("journal");
    const isMain = !journal || journal.toLowerCase() === "journal";
    if (word("linked_name")) linked += 1;
    journalEntries.push({
      id: `je-${journalEntries.length + 1}`,
      journal_id: isMain ? null : journals.idOf(journal),
      day,
      entry_at: writtenAt(word("entry_at"), day),
      title: cut(word("title"), JOURNAL_TITLE_MAX),
      body: cut(body, JOURNAL_BODY_MAX),
      mood: moodMeta(word("mood").toLowerCase())?.id ?? null,
      tags: normalizeTags(word("tags").split(/[;,\s]+/)),
      prompt_text: cut(columns.text(row, "prompt"), JOURNAL_PROMPT_MAX),
    });
  });

  if (journalEntries.length === 0) {
    throw new Error("No valid journal rows found in this CSV file.");
  }

  return {
    sourceLabel: "Journal CSV",
    categories: 0,
    groups: 0,
    habits: 0,
    entries: 0,
    dayNotes: 0,
    journals: journals.rows.length,
    journalEntries: journalEntries.length,
    journalPrompts: 0,
    warnings,
    notes:
      linked > 0
        ? [
            `${linked} ${linked === 1 ? "entry loses its link" : "entries lose their links"} to a habit or routine. Only a JSON backup brings links back.`,
          ]
        : [],
    payload: {
      categories: [],
      groups: [],
      habits: [],
      entries: [],
      day_notes: [],
      journals: journals.rows,
      journal_entries: journalEntries,
      journal_prompts: [],
    },
  };
}
