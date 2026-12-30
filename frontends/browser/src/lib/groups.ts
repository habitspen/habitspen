/**
 * Groups (G5–G27): the name rules, the habit list split into parts, Reorder
 * mode's lines, and the folds each screen remembers. Mirrors the phone's
 * Groups.kt (:core:domain) and its Tiles Reorder list.
 */
import {
  type Group,
  type Habit,
  MAX_GROUP_NAME,
  RESERVED_GROUP_NAME,
} from "./api";

/** Characters as the server counts them (code points). */
const length = (text: string) => [...text].length;

/**
 * What group names are compared by (the server's group_name_key): capitals and
 * outer spaces make no difference, nor which of the two ways of writing an
 * accent a keyboard uses.
 */
const nameKey = (name: string) => name.normalize("NFC").trim().toLowerCase();

/**
 * Why [name] can't be a group's name, in words for people, or null (G16):
 * it needs a name, at most 40 characters, not "Completed", and no other live
 * group may have it already, capitals ignored. [renamingId] is the group
 * being renamed: its own name is fine. The server says the same.
 */
export function groupNameIssue(
  name: string,
  groups: readonly Group[],
  renamingId?: string,
): string | null {
  const trimmed = name.trim();
  if (!trimmed) return "Type a name for the group.";
  if (length(trimmed) > MAX_GROUP_NAME) {
    return `A group name can be up to ${MAX_GROUP_NAME} characters.`;
  }
  const key = nameKey(name);
  if (key === nameKey(RESERVED_GROUP_NAME)) {
    return `"${RESERVED_GROUP_NAME}" is used for done habits on Today. Choose another name.`;
  }
  for (const group of groups) {
    if (group.deleted || group.id === renamingId) continue;
    if (nameKey(group.name) === key) {
      return `You already have a group called ${group.name}.`;
    }
  }
  return null;
}

/** The live groups in their order (as the server sorts them). */
export function orderedGroups(groups: readonly Group[]): Group[] {
  return groups
    .filter((g) => !g.deleted)
    .sort(
      (a, b) =>
        a.position - b.position ||
        a.name.toLowerCase().localeCompare(b.name.toLowerCase()) ||
        a.name.localeCompare(b.name),
    );
}

/** The group [habit] is in, if [groupIds] (the live groups) has it. */
export function liveGroupId(
  habit: Pick<Habit, "group_id">,
  groupIds: ReadonlySet<string>,
): string | null {
  const id = habit.group_id ?? null;
  return id !== null && groupIds.has(id) ? id : null;
}

export const UNGROUPED = "ungrouped";

/** One part of the habit list: the ungrouped habits, or one group's. */
export interface HabitPart<H> {
  /** "ungrouped", or the group's id. */
  key: string;
  group: Group | null;
  habits: H[];
}

const ownGroup = (item: unknown) =>
  (item as Pick<Habit, "group_id">).group_id ?? null;

/**
 * [habits] (already in Habit order) split into parts (G19): ungrouped ones
 * first, when there are any, then each of [groups] (in order) with its
 * habits. [keepEmptyGroups]: Tiles shows a group with no habits (G15);
 * Today leaves it out. [groupIdOf] reads an item's group (a habit's own
 * group_id by default; a Today tile's habit's).
 */
export function habitParts<H>(
  habits: readonly H[],
  groups: readonly Group[],
  keepEmptyGroups = true,
  groupIdOf: (item: H) => string | null | undefined = ownGroup,
): HabitPart<H>[] {
  const ids = new Set(groups.map((g) => g.id));
  const ungrouped: H[] = [];
  const byGroup = new Map<string, H[]>(groups.map((g) => [g.id, []]));
  for (const habit of habits) {
    const id = liveGroupId({ group_id: groupIdOf(habit) }, ids);
    (id === null ? ungrouped : byGroup.get(id)!).push(habit);
  }
  const parts: HabitPart<H>[] = [];
  if (ungrouped.length > 0) {
    parts.push({ key: UNGROUPED, group: null, habits: ungrouped });
  }
  for (const group of groups) {
    const list = byGroup.get(group.id)!;
    if (keepEmptyGroups || list.length > 0) {
      parts.push({ key: group.id, group, habits: list });
    }
  }
  return parts;
}

/** [items] stably sorted by their part: ungrouped first, then each group. */
export function inParts<H>(
  items: readonly H[],
  groups: readonly Group[],
  groupIdOf: (item: H) => string | null | undefined = ownGroup,
): H[] {
  return habitParts(items, groups, false, groupIdOf).flatMap((p) => p.habits);
}

/** One line of Reorder mode on Tiles: a habit, or a group's heading. */
export type ReorderLine =
  | { kind: "habit"; id: string; habit: Habit }
  | { kind: "group"; id: string; group: Group };

export function reorderLines(
  habits: readonly Habit[],
  groups: readonly Group[],
): ReorderLine[] {
  return habitParts(habits, groups).flatMap((part) => [
    ...(part.group
      ? [{ kind: "group" as const, id: part.group.id, group: part.group }]
      : []),
    ...part.habits.map((habit) => ({
      kind: "habit" as const,
      id: habit.id,
      habit,
    })),
  ]);
}

/** What a finished move in Reorder mode saves. */
export type ReorderResult =
  | { kind: "groups"; ids: string[] }
  | { kind: "habits"; order: string[]; groupOf: Record<string, string | null> };

/**
 * Reorder mode's lines in their new order ([lines] after a move of the line
 * [movedId]): a moved heading changes only the groups' order (its habits go
 * with it); a moved habit takes the group of the last heading above it.
 */
export function reorderResult(
  lines: readonly ReorderLine[],
  movedId: string,
): ReorderResult {
  const moved = lines.find((l) => l.id === movedId);
  if (moved?.kind === "group") {
    return {
      kind: "groups",
      ids: lines.filter((l) => l.kind === "group").map((l) => l.id),
    };
  }
  let group: string | null = null;
  const order: string[] = [];
  const groupOf: Record<string, string | null> = {};
  for (const line of lines) {
    if (line.kind === "group") {
      group = line.id;
      continue;
    }
    order.push(line.id);
    groupOf[line.id] = group;
  }
  return { kind: "habits", order, groupOf };
}

/** The groups' ids with [id] moved [by] places, or null at an end. */
export function movedGroupIds(
  groups: readonly Group[],
  id: string,
  by: -1 | 1,
): string[] | null {
  const ids = groups.map((g) => g.id);
  const from = ids.indexOf(id);
  const to = from + by;
  if (from < 0 || to < 0 || to >= ids.length) return null;
  ids.splice(to, 0, ...ids.splice(from, 1));
  return ids;
}

/** The folds each screen remembers on this browser (G13). */
export const TILES_FOLDED_KEY = "hp-tiles-folded-groups";
export const TODAY_FOLDED_KEY = "hp-today-folded-groups";

export function readFolded(key: string): Set<string> {
  try {
    const raw = window.localStorage.getItem(key);
    const list: unknown = raw ? JSON.parse(raw) : [];
    return new Set(
      Array.isArray(list)
        ? list.filter((x): x is string => typeof x === "string")
        : [],
    );
  } catch {
    return new Set();
  }
}

export function writeFolded(key: string, folded: ReadonlySet<string>): void {
  try {
    window.localStorage.setItem(key, JSON.stringify([...folded]));
  } catch {
    /* private mode or full: the fold just isn't remembered */
  }
}
