import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { deflateRawSync } from "node:zlib";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { parseCsvImport } from "./csv";
import { parseImportFile } from "./index";
import { parseHabitsPenJson } from "./json";
import { parseLoopCsv } from "./loop";
import type { ImportPreview } from "./types";
import { readZipEntries } from "./zip";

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

type Row = Record<string, unknown>;
type Tables = Record<
  | "categories"
  | "groups"
  | "habits"
  | "entries"
  | "journals"
  | "journal_entries",
  Row[]
>;

/** What a file holds, with names in place of its made-up ids. */
function byName(tables: Tables) {
  const nameOf = (rows: Row[], id: unknown) =>
    rows.find((row) => row.id === id)?.name ?? null;
  const main = tables.journals.find((journal) => journal.is_main)?.id;
  return {
    routines: tables.categories.map((routine) => routine.name),
    groups: tables.groups.map((group) => group.name),
    habits: tables.habits.map((habit) => ({
      name: habit.name,
      kind: habit.kind,
      weight: habit.weight,
      color: habit.color,
      icon: habit.icon ?? "",
      tile_size: habit.tile_size,
      routines: (habit.category_ids as string[]).map((id) =>
        nameOf(tables.categories, id),
      ),
      group: nameOf(tables.groups, habit.group_id),
      start_date: habit.start_date,
      schedule: habit.schedule,
      position: habit.position,
    })),
    entries: tables.entries.map(({ habit_id, day, value, note }) => ({
      habit: tables.habits.findIndex((habit) => habit.id === habit_id),
      day,
      value,
      note,
    })),
    journals: tables.journals
      .filter((journal) => !journal.is_main)
      .map((journal) => journal.name),
    journalEntries: tables.journal_entries.map((entry) => ({
      journal:
        entry.journal_id === main || entry.journal_id === null
          ? "main"
          : nameOf(tables.journals, entry.journal_id),
      day: entry.day,
      entry_at: entry.entry_at,
      mood: entry.mood,
      tags: entry.tags,
      prompt_text: entry.prompt_text,
      title: entry.title,
      body: entry.body,
    })),
  };
}

const names = (preview: ImportPreview) => byName(preview.payload);

describe("our own exports", () => {
  // The server's test makes the two CSV files anew from the backup
  // (backend/tests/test_import.py), so this is what people really download.
  const own = JSON.parse(
    readFileSync(resolve(SHARED_CASES, "own-csv.json"), "utf8"),
  ) as { backup: Tables; habits_csv: string; journal_csv: string };
  const backup = byName(own.backup);

  it("brings back all that the habits CSV says", () => {
    const preview = parseCsvImport(own.habits_csv);
    expect(preview.warnings).toEqual([]);
    expect(preview.notes).toEqual([]);
    expect(names(preview)).toEqual({
      ...backup,
      journals: [],
      journalEntries: [],
    });
    expect([
      preview.categories,
      preview.groups,
      preview.habits,
      preview.entries,
    ]).toEqual([3, 2, 4, 7]);
  });

  it("brings back all that the journal CSV says, except links", () => {
    const preview = parseCsvImport(own.journal_csv);
    expect(preview.warnings).toEqual([]);
    expect(names(preview)).toMatchObject({
      journals: backup.journals,
      journalEntries: backup.journalEntries,
    });
    expect(preview.notes).toEqual([
      "2 entries lose their links to a habit or routine. Only a JSON backup brings links back.",
    ]);
  });

  it("brings back a JSON backup whole, with its groups", () => {
    const preview = parseHabitsPenJson(JSON.stringify(own.backup));
    expect(preview.groups).toBe(2);
    expect(names(preview)).toEqual(backup);
    // One from before there were groups.
    const before = { ...own.backup, groups: undefined };
    expect(parseHabitsPenJson(JSON.stringify(before)).payload.groups).toEqual(
      [],
    );
  });

  it("keeps two habits of one name apart, on the same day too", () => {
    const entriesOf = (csv: string) =>
      names(parseCsvImport(csv)).entries.map((e) => [e.habit, e.value]);
    const head =
      "day,habit,kind,value,note,routines,weight,color,icon,tile_size,group\n";
    const teeth = entriesOf(
      head +
        "2026-12-01,Brush teeth,check,100,,Morning,2,blue,tooth,compact,\n" +
        "2026-12-01,Brush teeth,check,0,,Evening,2,blue,tooth,compact,\n" +
        "2026-12-02,Brush teeth,check,100,,Evening,2,blue,tooth,compact,\n" +
        // Added by hand: it belongs to the first of that name.
        "2026-12-03,Brush teeth,,100\n",
    );
    expect(teeth).toEqual([
      [0, 100],
      [1, 0],
      [1, 100],
      [0, 100],
    ]);
    // Even two that look the same: a habit has one row a day.
    const same = ",check,100,,,2,blue,,wide,\n";
    const walks = entriesOf(
      `${head}2026-12-01,Walk${same}2026-12-01,Walk${same}2026-12-02,Walk${same}`,
    );
    expect(walks).toEqual([
      [0, 100],
      [1, 100],
      [0, 100],
    ]);
    // The Android app's file has fewer columns.
    const pills = entriesOf(
      "date,habit,routine,kind,value,note,group\n" +
        "2026-12-01,Pill,Morning,check,100,,\n" +
        "2026-12-01,Pill,Evening,check,0,,\n",
    );
    expect(pills).toEqual([
      [0, 100],
      [1, 0],
    ]);
    // By hand, a second row for a day is a mistake: the first one counts.
    const byHand = entriesOf(
      "date,habit,routine,kind,value,note\n" +
        "2026-12-01,Pill,Morning,check,100,\n" +
        "2026-12-01,Pill,Evening,check,0,\n",
    );
    expect(byHand).toEqual([[0, 100]]);
  });

  it("reads the Android app's two files", () => {
    const habits = parseCsvImport(
      "\uFEFFdate,habit,routine,kind,value,note,group\r\n" +
        "2026-12-01,Read,Morning; Evening,check,100,'- ten pages,Health\r\n" +
        "2026-12-02,Read,Morning; Evening,check,0,,Health\r\n",
    );
    expect(names(habits)).toMatchObject({
      routines: ["Morning", "Evening"],
      groups: ["Health"],
      habits: [
        { name: "Read", routines: ["Morning", "Evening"], group: "Health" },
      ],
      entries: [{ note: "- ten pages" }, { note: "" }],
    });
    const journal = parseCsvImport(
      "\uFEFFdate,journal,title,body,mood,tags\r\n" +
        '2026-12-01,Journal,,"=1, as text",good,"reading, to-do"\r\n' +
        "2026-12-01,Work,,'=1,okay,\r\n",
    );
    expect(names(journal).journalEntries).toMatchObject([
      { journal: "main", body: "=1, as text", tags: ["reading", "to-do"] },
      { journal: "Work", body: "=1", mood: "okay", tags: [] },
    ]);
  });
});

describe("a CSV file made by hand", () => {
  // Which days are still to come depends on the day it is.
  beforeEach(() => {
    vi.useFakeTimers({ now: Date.UTC(2026, 11, 30, 23, 59), toFake: ["Date"] });
  });
  afterEach(() => vi.useRealTimers());

  const HABITS = "date,habit,routine,kind,value,note\n";
  const JOURNAL = "date,journal,title,body,mood,tags\n";
  const days = (preview: ImportPreview) =>
    preview.payload.entries.map((entry) => entry.day);

  it("leaves out days that don't exist, or that nothing can be logged for", () => {
    const wrong = [
      "2026-02-31",
      "2026-13-01",
      "2025-02-29",
      "1999-12-31",
      "2101-01-01",
      "2027-01-01",
      "31.12.2026",
      "",
    ];
    const right = ["2000-01-01", "2024-02-29", "2026-12-31"];
    const rows = [...wrong, ...right].map((day) => `${day},Read,,check,100,x`);
    const preview = parseCsvImport(HABITS + rows.join("\n"));
    expect(days(preview)).toEqual(right);
    expect(preview.warnings).toHaveLength(wrong.length);
    expect(preview.warnings[0]).toContain("Skipped row 2:");
    expect(() =>
      parseCsvImport(HABITS + "2026-02-31,Run,Morning,check,100,\n"),
    ).toThrow("No valid habit rows");

    const loop = parseLoopCsv(
      "Date,Read\n2026-02-31,2\n2026-02-28,2\n2101-01-01,2\n",
    );
    expect(days(loop)).toEqual(["2026-02-28"]);
    expect(() =>
      parseCsvImport(JOURNAL + "2026-02-31,Journal,,Body,,\n"),
    ).toThrow("No valid journal rows");
  });

  it("keeps ten tags, as many as an entry can have", () => {
    const tags = Array.from({ length: 15 }, (_, i) => `#Tag${i}`).join("; ");
    const preview = parseCsvImport(
      `${JOURNAL}2026-12-01,,,Body,,"${tags}"\n2026-12-01,,,Body,,"a,b;c d,a,?"\n`,
    );
    const [many, mixed] = preview.payload.journal_entries;
    expect(many.tags).toEqual(Array.from({ length: 10 }, (_, i) => `tag${i}`));
    expect(mixed.tags).toEqual(["a", "b", "c", "d"]);
  });

  it("does without columns and cells that are missing", () => {
    const preview = parseCsvImport("date,habit\n2026-12-01,Read\n");
    expect(preview.payload.entries[0].value).toBe(100);
    const [habit] = preview.payload.habits;
    // The server's defaults, not made-up ones.
    for (const field of ["weight", "color", "icon", "tile_size"]) {
      expect(habit).not.toHaveProperty(field);
    }
    const short = parseCsvImport(HABITS + "2026-12-01,Read\n");
    expect(short.payload.entries[0]).toMatchObject({ value: 100, note: "" });
    const odd = parseCsvImport(
      "day,habit,kind,value,note,routines,weight,color,icon,tile_size,group\n" +
        "2026-12-01,Read,nonsense,100,,;; ,9,Sky,nonsense,huge,\n",
    );
    expect(odd.payload.habits[0]).toMatchObject({
      kind: "check",
      color: "aqua",
      category_ids: [],
      group_id: null,
    });
    expect(odd.payload.habits[0]).not.toHaveProperty("weight");
  });

  it("takes noon where the time of an entry can't be read", () => {
    const at = (cell: string) =>
      parseCsvImport(`day,journal,entry_at,body\n2026-12-01,,${cell},Body\n`)
        .payload.journal_entries[0].entry_at;
    expect(at("1796104800123")).toBe(1796104800123);
    const noon = Date.UTC(2026, 11, 1, 12);
    for (const cell of ["", "1.7961E+12", "12", "9796104800123", "noon"]) {
      expect(at(cell), cell).toBe(noon);
    }
  });

  it("cuts long texts between characters, as the server counts them", () => {
    const preview = parseCsvImport(
      `${HABITS}2026-12-01,${"🙂".repeat(120)},${"🙂".repeat(60)},check,100,\n`,
    );
    expect(preview.payload.habits[0].name).toBe("🙂".repeat(100));
    expect(preview.payload.categories[0].name).toBe("🙂".repeat(60));
  });
});

describe("what kind of file it is", () => {
  const kindOf = async (text: string, name = "file.csv") =>
    (await parseImportFile(new File([text], name))).sourceLabel;

  it("goes by the names of the columns", async () => {
    expect(await kindOf("date,habit\n2026-12-01,Read\n")).toBe("Habits CSV");
    expect(await kindOf("\uFEFFdate, Habit \r\n2026-12-01,Read\r\n")).toBe(
      "Habits CSV",
    );
    expect(await kindOf("date,body\n2026-12-01,Fine\n")).toBe("Journal CSV");
    // Loop's columns are habits, and those can be called nearly the same.
    for (const header of ["Date,Read", '"Date","Body scan","Good habit"']) {
      expect(await kindOf(`${header}\n2026-12-01,2,2\n`), header).toBe(
        "Loop Habit Tracker",
      );
    }
    await expect(kindOf("date\n2026-12-01\n")).rejects.toThrow("Unrecognized");
    await expect(kindOf("")).rejects.toThrow("no data rows");
  });
});

/** A ZIP archive with these files, packed or as they are. */
function zipOf(files: [name: string, data: Uint8Array, packed?: boolean][]) {
  const locals: Buffer[] = [];
  const directory: Buffer[] = [];
  let at = 0;
  for (const [name, data, packed = true] of files) {
    const body = packed ? deflateRawSync(data) : Buffer.from(data);
    const title = Buffer.from(name);
    const local = Buffer.alloc(30);
    local.writeUInt32LE(0x04034b50, 0);
    local.writeUInt16LE(title.length, 26);
    const central = Buffer.alloc(46);
    central.writeUInt32LE(0x02014b50, 0);
    central.writeUInt16LE(packed ? 8 : 0, 10);
    central.writeUInt32LE(body.length, 20);
    central.writeUInt16LE(title.length, 28);
    central.writeUInt32LE(at, 42);
    locals.push(local, title, body);
    directory.push(central, title);
    at += local.length + title.length + body.length;
  }
  const end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50, 0);
  end.writeUInt16LE(files.length, 10);
  end.writeUInt32LE(at, 16);
  return new Uint8Array(Buffer.concat([...locals, ...directory, end]));
}

describe("ZIP archives", () => {
  const text = (words: string) => new TextEncoder().encode(words);
  const MB = 1024 * 1024;

  it("reads Loop's two files out of its archive, and only those", async () => {
    const days = "Date,Read\n2026-12-01,2\n";
    const zip = zipOf([
      // Were it unpacked, there would be no room for the others.
      ["001 Read/Checkmarks.csv", new Uint8Array(51 * MB)],
      ["001 Read/Scores.csv", text("2026-12-01,0.05\n")],
      ["Habits.csv", text("Name,Description\nRead,Ten pages\n"), false],
      ["Checkmarks.csv", text(days)],
    ]);
    const preview = await parseImportFile(new File([zip], "Loop.zip"));
    expect(preview.sourceLabel).toBe("Loop Habit Tracker");
    expect(preview.payload.habits).toMatchObject([
      { name: "Read", description: "Ten pages" },
    ]);
  });

  it("stops at 50 MB, however small the archive is", async () => {
    const half = new Uint8Array(30 * MB);
    const zip = zipOf([
      ["a/Checkmarks.csv", half],
      ["Checkmarks.csv", half],
    ]);
    expect(zip.length).toBeLessThan(MB);
    await expect(readZipEntries(zip)).rejects.toThrow("too large to import");
    const one = await readZipEntries(zip, (names) => names.slice(1));
    expect([...one.keys()]).toEqual(["Checkmarks.csv"]);
    expect(one.get("Checkmarks.csv")).toHaveLength(30 * MB);
  });

  it("refuses too many files, and one that is damaged", async () => {
    const many = Array.from({ length: 4097 }, (_, i): [string, Uint8Array] => [
      `${i}.csv`,
      text("x"),
    ]);
    await expect(readZipEntries(zipOf(many))).rejects.toThrow("too many files");
    const damaged = zipOf([["Checkmarks.csv", text("words ".repeat(99))]]);
    damaged.fill(0xff, 44, 54);
    await expect(readZipEntries(damaged)).rejects.toThrow("is damaged");
    await expect(readZipEntries(text("PK"))).rejects.toThrow("not a valid ZIP");
  });
});
