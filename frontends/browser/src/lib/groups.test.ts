import { describe, expect, it } from "vitest";
import type { Group, Habit } from "./api";
import {
  groupNameIssue,
  habitParts,
  inParts,
  liveGroupId,
  movedGroupIds,
  orderedGroups,
  reorderLines,
  reorderResult,
  UNGROUPED,
} from "./groups";
import {
  buildHabitCreateInput,
  buildHabitUpdatePatch,
  habitMoreSummary,
  isHabitDraftDirty,
  makeHabitDraft,
} from "./habits-editor";

function group(id: string, name: string, position: number): Group {
  return { id, name, position, updated_at: 1 };
}

function habit(id: string, groupId: string | null = null): Habit {
  return {
    id,
    category_id: null,
    category_ids: [],
    group_id: groupId,
    name: id,
    description: "",
    kind: "check",
    weight: 2,
    schedule: [{ start: "2026-12-01", weekdays: 127 }],
    reminder_time: null,
    color: "blue",
    icon: "book",
    tile_size: "compact",
    position: 0,
    start_date: "2026-12-01",
    archived_on: null,
  };
}

const health = group("g-health", "Health", 0);
const mind = group("g-mind", "Mind", 1);
const later = group("g-later", "Later", 2);

describe("group names (G16)", () => {
  it("needs a name, at most 40 characters, not Completed, not taken", () => {
    expect(groupNameIssue("  ", [])).toBe("Type a name for the group.");
    expect(groupNameIssue("x".repeat(40), [])).toBeNull();
    // Counted as the server counts: an emoji is one character.
    expect(groupNameIssue("🙂".repeat(40), [])).toBeNull();
    expect(groupNameIssue("x".repeat(41), [])).toBe(
      "A group name can be up to 40 characters.",
    );
    expect(groupNameIssue("completed", [])).toBe(
      '"Completed" is used for done habits on Today. Choose another name.',
    );
    expect(groupNameIssue(" health ", [health])).toBe(
      "You already have a group called Health.",
    );
    // An accent is written as one character with its letter, or as its own.
    expect(
      groupNameIssue("cafe\u0301", [group("g", "Caf\u00e9", 0)]),
    ).toContain("You already have a group called");
    // Its own name is fine while renaming; a deleted group's is free.
    expect(groupNameIssue("HEALTH", [health], health.id)).toBeNull();
    expect(groupNameIssue("Health", [{ ...health, deleted: true }])).toBeNull();
  });
});

describe("parts (G19)", () => {
  it("puts ungrouped habits first, then each group in its order", () => {
    const habits = [
      habit("read", mind.id),
      habit("loose"),
      habit("run", health.id),
      habit("stale", "g-gone"),
      habit("walk", health.id),
    ];
    const groups = orderedGroups([later, mind, health]);
    expect(groups.map((g) => g.id)).toEqual([health.id, mind.id, later.id]);
    const parts = habitParts(habits, groups);
    expect(parts.map((p) => p.key)).toEqual([
      UNGROUPED,
      health.id,
      mind.id,
      later.id,
    ]);
    // A habit whose group is gone is ungrouped; Habit order stays inside.
    expect(parts[0].habits.map((h) => h.id)).toEqual(["loose", "stale"]);
    expect(parts[1].habits.map((h) => h.id)).toEqual(["run", "walk"]);
    // Tiles keeps the empty group; Today leaves it out.
    expect(parts[3].habits).toEqual([]);
    expect(habitParts(habits, groups, false).map((p) => p.key)).toEqual([
      UNGROUPED,
      health.id,
      mind.id,
    ]);
    expect(inParts(habits, groups).map((h) => h.id)).toEqual([
      "loose",
      "stale",
      "run",
      "walk",
      "read",
    ]);
    expect(liveGroupId(habit("x", "g-gone"), new Set([health.id]))).toBeNull();
  });
});

describe("Reorder mode with groups (G23)", () => {
  const habits = [
    habit("loose"),
    habit("run", health.id),
    habit("walk", health.id),
    habit("read", mind.id),
  ];
  const groups = [health, mind];

  it("a habit moved past a heading joins that group", () => {
    const lines = reorderLines(habits, groups);
    expect(lines.map((l) => l.id)).toEqual([
      "loose",
      health.id,
      "run",
      "walk",
      mind.id,
      "read",
    ]);
    // "loose" one place down: below the Health heading.
    const next = [lines[1], lines[0], ...lines.slice(2)];
    expect(reorderResult(next, "loose")).toEqual({
      kind: "habits",
      order: ["loose", "run", "walk", "read"],
      groupOf: {
        loose: health.id,
        run: health.id,
        walk: health.id,
        read: mind.id,
      },
    });
    // "read" up above the Mind heading: it joins Health.
    const up = [...lines.slice(0, 4), lines[5], lines[4]];
    const result = reorderResult(up, "read");
    expect(result.kind === "habits" && result.groupOf.read).toBe(health.id);
  });

  it("a moved heading only changes the groups' order", () => {
    const lines = reorderLines(habits, groups);
    const mindFirst = [
      lines[0],
      lines[4],
      lines[1],
      lines[2],
      lines[3],
      lines[5],
    ];
    expect(reorderResult(mindFirst, mind.id)).toEqual({
      kind: "groups",
      ids: [mind.id, health.id],
    });
    expect(movedGroupIds(groups, mind.id, -1)).toEqual([mind.id, health.id]);
    expect(movedGroupIds(groups, mind.id, 1)).toBeNull();
  });
});

describe("the habit editor's Group (G21)", () => {
  it("keeps a live group, forgets a gone one, and saves the choice", () => {
    const live = new Set([health.id]);
    expect(makeHabitDraft(habit("run", health.id), live).groupId).toBe(
      health.id,
    );
    expect(makeHabitDraft(habit("run", "g-gone"), live).groupId).toBeNull();

    const orig = makeHabitDraft(habit("run", health.id), live);
    const none = { ...orig, groupId: null };
    expect(isHabitDraftDirty(none, orig, false)).toBe(true);
    expect(buildHabitUpdatePatch(none, orig, "2026-12-19")).toEqual({
      group_id: null,
    });
    // A new group's name: nothing about the group in the patch; the group
    // is made afterwards with the habit inside.
    const named = { ...orig, groupId: null, newGroupName: "Mind" };
    expect(isHabitDraftDirty(named, orig, false)).toBe(true);
    expect(buildHabitUpdatePatch(named, orig, "2026-12-19")).toEqual({});

    const fresh = { ...makeHabitDraft(null), name: "Walk", groupId: mind.id };
    expect(buildHabitCreateInput(fresh, "2026-12-19").group_id).toBe(mind.id);
    expect(
      buildHabitCreateInput(
        { ...fresh, groupId: null, newGroupName: "New" },
        "2026-12-19",
      ).group_id,
    ).toBeNull();
  });

  it("names the group in the More options summary", () => {
    const d = { ...makeHabitDraft(null), groupId: health.id };
    expect(habitMoreSummary(d, [], [health])).toBe(
      "Medium importance · Health · no routine · no reminder",
    );
    expect(
      habitMoreSummary({ ...d, groupId: null, newGroupName: "Mind" }, [], []),
    ).toBe("Medium importance · Mind · no routine · no reminder");
  });
});
