import { parseCsvImport } from "./csv";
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
    const entries = await readZipEntries(buf);
    const decoder = new TextDecoder();
    let checkmarks: string | undefined;
    let habitsMeta: string | undefined;
    for (const [entryName, data] of entries) {
      const lower = entryName.toLowerCase();
      if (lower.endsWith("checkmarks.csv")) checkmarks = decoder.decode(data);
      if (lower.endsWith("habits.csv")) habitsMeta = decoder.decode(data);
    }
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

  const firstLine = trimmed.split(/\r?\n/, 1)[0]?.toLowerCase() ?? "";
  if (
    firstLine.startsWith("date,") &&
    !firstLine.includes("habit,") &&
    !firstLine.includes("body")
  ) {
    return parseLoopCsv(text);
  }
  return parseCsvImport(text);
}
