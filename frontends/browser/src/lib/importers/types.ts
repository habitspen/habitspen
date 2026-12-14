export type ImportMode = "merge" | "replace";

export interface ImportPayload {
  mode: ImportMode;
  categories: Record<string, unknown>[];
  habits: Record<string, unknown>[];
  entries: Record<string, unknown>[];
  day_notes: Record<string, unknown>[];
  journals: Record<string, unknown>[];
  journal_entries: Record<string, unknown>[];
  journal_prompts: Record<string, unknown>[];
}

export interface ImportPreview {
  sourceLabel: string;
  categories: number;
  habits: number;
  entries: number;
  dayNotes: number;
  journals: number;
  journalEntries: number;
  journalPrompts: number;
  warnings: string[];
  payload: Omit<ImportPayload, "mode">;
}
