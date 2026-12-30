import { columnNames, parseCsvImport, parseCsvRows } from "./csv";
import { parseHabitsPenJson } from "./json";
import { parseLoopCsv } from "./loop";
import type { ImportPreview } from "./types";
import { readZipEntries } from "./zip";

export type { ImportMode, ImportPayload, ImportPreview } from "./types";
export { HABITS_CSV_TEMPLATE, JOURNAL_CSV_TEMPLATE } from "./csv";

export async function parseImportFile(file: File): Promise<ImportPreview> {
  const name = file.name.toLowerCase();
  if (name.endsWith(".zip")) {
    const buf = new Uint8Array(await file.arrayBuffer());
    // Every habit has a Checkmarks.csv of its own; the last one is of all.
    const wanted = [/checkmarks\.csv$/i, /habits\.csv$/i];
    const entries = await readZipEntries(buf, (names) =>
      wanted.flatMap((file) => names.findLast((n) => file.test(n)) ?? []),
    );
    const [checkmarks, habitsMeta] = wanted.map((file) => {
      const found = [...entries].find(([entry]) => file.test(entry));
      return found && new TextDecoder().decode(found[1]);
    });
    if (!checkmarks) {
      throw new Error("This ZIP archive does not contain Loop Checkmarks.csv.");
    }
    return parseLoopCsv(checkmarks, habitsMeta);
  }

  const text = await file.text();
  const trimmed = text.trimStart();
  if (name.endsWith(".json") || trimmed.startsWith("{")) {
    return parseHabitsPenJson(text);
  }

  // Loop's file has a column for each habit, ours one that is called "habit"
  // (or "body", in a journal).
  const [header = []] = parseCsvRows(trimmed.split(/\r?\n/, 1)[0] ?? "");
  const [first, ...others] = columnNames(header);
  const isLoop =
    first === "date" &&
    others.length > 0 &&
    !others.includes("habit") &&
    !others.includes("body");
  return isLoop ? parseLoopCsv(text) : parseCsvImport(text);
}
