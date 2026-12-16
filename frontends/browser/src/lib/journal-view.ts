// Pure view-model helpers for /journal, Today quick-add, Habit Detail journal card,
// and Stats Mood & Journal insight.

import curatedPromptsJson from "./journal-prompts.json";
import type {
  Journal,
  JournalEntry,
  JournalMood,
  JournalPrompt,
  ScorePoint,
} from "./api";
import { addDays, dayParts, formatDay, weekdayIndex } from "./dates";
import { extractInlineTags } from "./markdown";
import { daysInMonth, makeDay, monthTitle } from "./stats-view";

export interface CuratedPrompt {
  id: string;
  text: string;
  category: string;
}

export const CURATED_PROMPTS: readonly CuratedPrompt[] =
  curatedPromptsJson as CuratedPrompt[];

export interface JournalMoodMeta {
  id: JournalMood;
  label: string;
  color: string;
  tint: string;
  deep: string;
}

export const JOURNAL_MOODS: readonly JournalMoodMeta[] = [
  {
    id: "great",
    label: "Great",
    color: "#15803D",
    tint: "#D5E8DC",
    deep: "#166534",
  },
  {
    id: "good",
    label: "Good",
    color: "#0E7490",
    tint: "#D4E6EB",
    deep: "#155E75",
  },
  {
    id: "okay",
    label: "Okay",
    color: "#A16207",
    tint: "#F2E6C9",
    deep: "#854D0E",
  },
  {
    id: "low",
    label: "Low",
    color: "#6D28D9",
    tint: "#E5D8F8",
    deep: "#5B21B6",
  },
  {
    id: "rough",
    label: "Rough",
    color: "#B91C1C",
    tint: "#F2D4DA",
    deep: "#881337",
  },
] as const;

const MOOD_BY_ID = new Map<JournalMood, JournalMoodMeta>(
  JOURNAL_MOODS.map((m) => [m.id, m]),
);

export function moodMeta(
  mood: JournalMood | string | null | undefined,
): JournalMoodMeta | null {
  if (!mood) return null;
  return MOOD_BY_ID.get(mood as JournalMood) ?? null;
}

export const JOURNAL_TITLE_MAX = 120;
export const JOURNAL_BODY_MAX = 50_000;
export const JOURNAL_NAME_MAX = 40;
export const JOURNAL_PROMPT_MAX = 300;
export const JOURNAL_TAGS_MAX = 10;
export const MAIN_JOURNAL_NOTE =
  "Your main journal can be renamed but not deleted.";

export function deleteJournalConfirmTitle(
  name: string,
  entryCount: number,
): string {
  return `Delete '${name}' and its ${entryCount} ${entryCount === 1 ? "entry" : "entries"}?`;
}

export function sortJournals(journals: readonly Journal[]): Journal[] {
  return [...journals]
    .filter((j) => !j.deleted)
    .sort(
      (a, b) =>
        Number(b.is_main) - Number(a.is_main) ||
        a.position - b.position ||
        a.name.localeCompare(b.name),
    );
}

export function defaultJournalIdFor(
  journals: readonly Journal[],
  selectedJournalId: string | null,
): string | null {
  const live = sortJournals(journals);
  if (selectedJournalId && live.some((j) => j.id === selectedJournalId)) {
    return selectedJournalId;
  }
  return live.find((j) => j.is_main)?.id ?? live[0]?.id ?? null;
}
const JOURNAL_TAG_RE = /^[a-z0-9][a-z0-9_-]{0,29}$/;

/** Normalizes a single tag without leading `#`, or returns null if invalid. */
export function normalizeTag(raw: string): string | null {
  const tag = raw.trim().replace(/^#+/, "").toLowerCase();
  if (!JOURNAL_TAG_RE.test(tag)) return null;
  return tag;
}

/** Normalizes, deduplicates in order, and caps tags at 10. */
export function normalizeTags(rawTags: readonly string[]): string[] {
  const out: string[] = [];
  const seen = new Set<string>();
  for (const raw of rawTags) {
    const tag = normalizeTag(raw);
    if (!tag || seen.has(tag)) continue;
    seen.add(tag);
    out.push(tag);
    if (out.length >= JOURNAL_TAGS_MAX) break;
  }
  return out;
}

export function tagSuggestions(
  query: string,
  allTags: readonly string[],
  selectedTags: readonly string[],
  limit = 6,
): string[] {
  const needle = query.trim().replace(/^#+/, "").toLowerCase();
  const chosen = new Set(selectedTags);
  const candidates = allTags.filter((t) => !chosen.has(t));
  if (!needle) return candidates.slice(0, limit);
  const starts = candidates.filter((t) => t.startsWith(needle));
  const contains = candidates.filter(
    (t) => !t.startsWith(needle) && t.includes(needle),
  );
  return [...starts, ...contains].slice(0, limit);
}

export interface PromptChoice {
  id: string;
  text: string;
  custom: boolean;
}

export function allPrompts(
  customPrompts: readonly JournalPrompt[],
  curated: readonly CuratedPrompt[] = CURATED_PROMPTS,
): PromptChoice[] {
  return [
    ...customPrompts.map((p) => ({
      id: `custom:${p.id}`,
      text: p.text,
      custom: true,
    })),
    ...curated.map((p) => ({ id: p.id, text: p.text, custom: false })),
  ];
}

/** Picks a prompt, never repeating [currentId] when more than 1 prompt exists. */
export function shufflePrompt(
  pool: readonly PromptChoice[],
  currentId: string | null,
  rand: () => number = Math.random,
): PromptChoice | null {
  if (pool.length === 0) return null;
  if (pool.length === 1) return pool[0];
  const candidates = currentId ? pool.filter((p) => p.id !== currentId) : pool;
  const list = candidates.length > 0 ? candidates : pool;
  const idx = Math.floor(Math.max(0, Math.min(0.999999, rand())) * list.length);
  return list[idx];
}

/** Formats a millisecond timestamp as 12-hour local time, e.g. "2:15 PM". */
export function formatEntryTime(entryAtMs: number): string {
  const date = new Date(entryAtMs);
  const h = date.getHours();
  const m = date.getMinutes();
  const clock = `${((h + 11) % 12) + 1}:${m < 10 ? "0" : ""}${m}`;
  return `${clock} ${h < 12 ? "AM" : "PM"}`;
}

/** Formats a millisecond timestamp as 24-hour local time without leading zero, e.g. "9:54". */
export function formatQuietTime(entryAtMs: number): string {
  const date = new Date(entryAtMs);
  return `${date.getHours()}:${String(date.getMinutes()).padStart(2, "0")}`;
}

/** Formats a millisecond timestamp as 24-hour local time zero-padded, e.g. "09:54". */
export function formatSheetTime(entryAtMs: number): string {
  const date = new Date(entryAtMs);
  return `${String(date.getHours()).padStart(2, "0")}:${String(date.getMinutes()).padStart(2, "0")}`;
}

/** Compact daily habit score summary for a journal day header, or null if 0 due. */
export function dayScoreSummary(
  point: Pick<ScorePoint, "score" | "due" | "complete"> | null | undefined,
): string | null {
  if (!point || point.due <= 0 || point.score === null) return null;
  return `${Math.round(point.score)}% · ${point.complete} of ${point.due} done`;
}

/** Date-with-month heading for a journal day group, e.g. "Thursday, 3 December". */
export function journalDayHeading(day: string, today: string): string {
  const sameYear = day.slice(0, 4) === today.slice(0, 4);
  return formatDay(day, {
    weekday: "long",
    month: "long",
    day: "numeric",
    ...(sameYear ? {} : { year: "numeric" }),
  });
}

/** Date-with-month heading for a journal day group, e.g. "Today, 8 Dec". */
export function journalDayLabel(day: string, today: string): string {
  const p = dayParts(day);
  const sameYear = day.slice(0, 4) === today.slice(0, 4);
  const yearSuffix = sameYear ? "" : ` ${p.year}`;
  if (day === today) return `Today, ${p.date} ${p.monthShort}${yearSuffix}`;
  if (day === addDays(today, -1))
    return `Yesterday, ${p.date} ${p.monthShort}${yearSuffix}`;
  return `${p.weekday}, ${p.date} ${p.monthShort}${yearSuffix}`;
}

/** Returns tags stored on [entry] that are not already written inline as #tag in body. */
export function legacyTagsNotInBody(
  entry: Pick<JournalEntry, "body" | "tags">,
): string[] {
  const inline = new Set(extractInlineTags(entry.body));
  return entry.tags.filter((t) => !inline.has(t.toLowerCase()));
}

/** Returns unique tags combining inline #tags in body and stored entry tags. */
export function allEntryTags(
  entry: Pick<JournalEntry, "body" | "tags">,
): string[] {
  const out: string[] = [];
  const seen = new Set<string>();
  for (const t of [...extractInlineTags(entry.body), ...entry.tags]) {
    const norm = t.toLowerCase();
    if (seen.has(norm)) continue;
    seen.add(norm);
    out.push(norm);
  }
  return out;
}

export interface JournalDayGroup {
  day: string;
  entries: JournalEntry[];
}

/** Groups entries by day (newest day first, newest entry_at first within a day). */
export function groupJournalEntries(
  entries: readonly JournalEntry[],
): JournalDayGroup[] {
  const sorted = [...entries].sort(
    (a, b) =>
      b.day.localeCompare(a.day) ||
      b.entry_at - a.entry_at ||
      b.id.localeCompare(a.id),
  );
  const groups: JournalDayGroup[] = [];
  for (const entry of sorted) {
    const last = groups[groups.length - 1];
    if (last && last.day === entry.day) {
      last.entries.push(entry);
    } else {
      groups.push({ day: entry.day, entries: [entry] });
    }
  }
  return groups;
}

export interface JournalFilter {
  q?: string;
  mood?: JournalMood | null;
  tag?: string | null;
  habitId?: string | null;
  categoryId?: string | null;
  day?: string | null;
}

export function filterJournalEntries(
  entries: readonly JournalEntry[],
  filter: JournalFilter,
): JournalEntry[] {
  const q = filter.q?.trim().toLowerCase() ?? "";
  const tag = filter.tag ? normalizeTag(filter.tag) : null;
  return entries.filter((e) => {
    if (filter.mood && e.mood !== filter.mood) return false;
    if (tag && !e.tags.includes(tag)) return false;
    if (filter.habitId && e.habit_id !== filter.habitId) return false;
    if (filter.categoryId && e.category_id !== filter.categoryId) return false;
    if (filter.day && e.day !== filter.day) return false;
    if (q) {
      const qTag = q.startsWith("#") ? q.slice(1) : q;
      const inTitle = (e.title ?? "").toLowerCase().includes(q);
      const inBody = e.body.toLowerCase().includes(q);
      const inPrompt = e.prompt_text.toLowerCase().includes(q);
      const inTags = qTag.length > 0 && e.tags.some((t) => t.includes(qTag));
      if (!inTitle && !inBody && !inPrompt && !inTags) return false;
    }
    return true;
  });
}

export interface JournalCalendarCell {
  day: string;
  dayOfMonth: number;
  count: number;
  isToday: boolean;
  isFuture: boolean;
}

export interface JournalCalendarGrid {
  year: number;
  month: number;
  name: string;
  lead: number;
  cells: JournalCalendarCell[];
}

export function buildJournalCalendarGrid(
  year: number,
  month: number,
  today: string,
  countsByDay: ReadonlyMap<string, number>,
): JournalCalendarGrid {
  const total = daysInMonth(year, month);
  const lead = weekdayIndex(makeDay(year, month, 1));
  const cells: JournalCalendarCell[] = [];
  for (let d = 1; d <= total; d++) {
    const day = makeDay(year, month, d);
    cells.push({
      day,
      dayOfMonth: d,
      count: countsByDay.get(day) ?? 0,
      isToday: day === today,
      isFuture: day > today,
    });
  }
  return { year, month, name: monthTitle(year, month), lead, cells };
}

/** Plain-text snippet for compact cards (strips Markdown markers). */
export function entrySnippet(body: string, maxLen = 140): string {
  const flat = body
    .replace(/\*\*([^*]+)\*\*/g, "$1")
    .replace(/\*([^*]+)\*/g, "$1")
    .replace(/^[ \t]*[-*][ \t]+/gm, "")
    .replace(/\s+/g, " ")
    .trim();
  if (flat.length <= maxLen) return flat;
  return `${flat.slice(0, maxLen - 1).trimEnd()}…`;
}

/** Relative label for day badges when helpful ("Today", "Yesterday"). */
export function journalDayBadge(day: string, today: string): string | null {
  if (day === today) return "Today";
  if (day === addDays(today, -1)) return "Yesterday";
  return null;
}
