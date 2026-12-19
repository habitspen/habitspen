import { describe, expect, it } from "vitest";
import type { Category, Habit } from "./api";
import {
  buildHabitCreateInput,
  buildHabitUpdatePatch,
  buildRoutineCreateInput,
  buildRoutineUpdatePatch,
  canSaveHabitDraft,
  canSaveRoutineDraft,
  clampEditorName,
  formatRoutineTimeRange,
  HABIT_DESCRIPTION_MAX,
  HABIT_DESCRIPTION_SERVER_MAX,
  HABIT_NAME_MAX,
  HABIT_NAME_SERVER_MAX,
  habitMoreSummary,
  iconGroupIndex,
  iconPick,
  isHabitDraftDirty,
  isRoutineDraftDirty,
  longNameCaption,
  makeHabitDraft,
  makeRoutineDraft,
  moveItem,
  moveNextTo,
  reorderedHabitIds,
  ringDaysLabel,
  routineMoreSummary,
  ROUTINE_NAME_MAX,
  ROUTINE_NAME_SERVER_MAX,
  routinesSubtitle,
  textLength,
} from "./habits-editor";
import { HABIT_ICON_CHOICES, HABIT_ICON_GROUPS } from "./hp-days";
import { habitIcon } from "./today-view";

/** True when [text] holds half of a UTF-16 surrogate pair on its own. */
function hasLoneSurrogate(text: string): boolean {
  for (let i = 0; i < text.length; i++) {
    const unit = text.charCodeAt(i);
    if (unit >= 0xd800 && unit <= 0xdbff) {
      const next = text.charCodeAt(i + 1);
      if (!(next >= 0xdc00 && next <= 0xdfff)) return true;
      i++;
    } else if (unit >= 0xdc00 && unit <= 0xdfff) {
      return true;
    }
  }
  return false;
}

function sampleHabit(overrides: Partial<Habit> = {}): Habit {
  return {
    id: "h1",
    category_id: "r1",
    category_ids: ["r1", "r2"],
    name: "Drink water",
    description: "Keep a bottle on the desk",
    kind: "check",
    weight: 1,
    schedule: [{ start: "2026-10-01", weekdays: 127 }],
    reminder_time: "09:30",
    color: "aqua",
    icon: "water",
    tile_size: "compact",
    position: 0,
    start_date: "2026-10-01",
    archived_on: null,
    ...overrides,
  };
}

function sampleCategory(overrides: Partial<Category> = {}): Category {
  return {
    id: "r1",
    name: "Morning kickstart",
    color: "orange",
    position: 0,
    start_time: "06:30",
    ...overrides,
  };
}

describe("habits-editor helpers", () => {
  it("caps new names at 60/40 while keeping existing longer names editable and saveable", () => {
    expect(
      clampEditorName(
        "a".repeat(70),
        "a".repeat(59),
        HABIT_NAME_MAX,
        HABIT_NAME_SERVER_MAX,
      ),
    ).toHaveLength(60);
    // Existing 72-char name stays intact when unchanged or shortened, cannot grow past 72.
    const long72 = "x".repeat(72);
    expect(
      clampEditorName(
        long72 + "y",
        long72,
        HABIT_NAME_MAX,
        HABIT_NAME_SERVER_MAX,
      ),
    ).toBe(long72);
    expect(
      clampEditorName(
        long72.slice(0, 68),
        long72,
        HABIT_NAME_MAX,
        HABIT_NAME_SERVER_MAX,
      ),
    ).toHaveLength(68);
    expect(
      clampEditorName(
        "b".repeat(50),
        "b".repeat(39),
        ROUTINE_NAME_MAX,
        ROUTINE_NAME_SERVER_MAX,
      ),
    ).toHaveLength(40);

    // An existing 72-char habit name can still save when another field changes.
    const existing = sampleHabit({ name: long72 });
    const orig = makeHabitDraft(existing);
    const edited = { ...orig, color: "violet" as const };
    expect(canSaveHabitDraft(edited, orig, false)).toBe(true);
  });

  it("enables Save/Add only when name is filled, >= 1 weekday, and dirty", () => {
    const fresh = makeHabitDraft(null);
    expect(canSaveHabitDraft(fresh, fresh, true)).toBe(false);
    expect(canSaveHabitDraft({ ...fresh, name: "   " }, fresh, true)).toBe(
      false,
    );
    expect(canSaveHabitDraft({ ...fresh, name: "Stretch" }, fresh, true)).toBe(
      true,
    );
    expect(
      canSaveHabitDraft(
        { ...fresh, name: "Stretch", days: [0, 0, 0, 0, 0, 0, 0] },
        fresh,
        true,
      ),
    ).toBe(false);

    const existing = makeHabitDraft(sampleHabit());
    expect(canSaveHabitDraft(existing, existing, false)).toBe(false);
    expect(
      canSaveHabitDraft({ ...existing, color: "violet" }, existing, false),
    ).toBe(true);
  });

  it("builds habit create and minimal PATCH payloads (preserving description/start_date)", () => {
    const fresh = {
      ...makeHabitDraft(null),
      name: "  Stretch  ",
      icon: "leaf" as const,
      color: "green" as const,
      weight: 3 as const,
      days: [1, 1, 1, 1, 1, 0, 0],
      reminder: true,
      mins: 7 * 60 + 20, // exact minute 07:20
      tileSize: "wide" as const,
      routineIds: ["r1", "r2"],
    };
    expect(buildHabitCreateInput(fresh, "2026-11-26")).toEqual({
      name: "Stretch",
      description: "",
      kind: "check",
      weight: 3,
      weekdays: 31,
      reminder_time: "07:20",
      color: "green",
      icon: "leaf",
      tile_size: "wide",
      category_id: "r1",
      category_ids: ["r1", "r2"],
      group_id: null,
      start_date: "2026-11-26",
    });

    const orig = makeHabitDraft(sampleHabit());
    const renamed = { ...orig, name: "Hydrate", color: "blue" as const };
    const patch = buildHabitUpdatePatch(renamed, orig, "2026-11-26");
    expect(patch).toEqual({ name: "Hydrate", color: "blue" });
    expect("description" in patch).toBe(false);
    expect("start_date" in patch).toBe(false);
    expect("effective_from" in patch).toBe(false);

    // Changing weekdays adds effective_from = today.
    const scheduleEdited = { ...orig, days: [1, 1, 1, 1, 1, 0, 0] };
    expect(buildHabitUpdatePatch(scheduleEdited, orig, "2026-11-26")).toEqual({
      weekdays: 31,
      effective_from: "2026-11-26",
    });
  });

  it("handles timed and untimed routines and keeps archived habit membership", () => {
    const untimed = sampleCategory({
      id: "r-any",
      start_time: null,
      color: "gray",
    });
    const hActive = sampleHabit({ id: "h1", category_ids: ["r-any"] });
    const hArchived = sampleHabit({
      id: "h2",
      category_ids: ["r-any"],
      archived_on: "2026-11-20",
    });
    const orig = makeRoutineDraft(untimed, [hActive, hArchived]);
    expect(orig.hasTime).toBe(false);
    expect(orig.color).toBe("gray");
    expect(orig.habitIds).toEqual(["h1", "h2"]);
    expect(canSaveRoutineDraft(orig, orig, false)).toBe(false);

    // Turning Start time on and picking 5:20 AM (exact minute).
    const timed = { ...orig, hasTime: true, mins: 5 * 60 + 20 };
    expect(canSaveRoutineDraft(timed, orig, false)).toBe(true);
    expect(buildRoutineUpdatePatch(timed, orig)).toEqual({
      start_time: "05:20",
    });

    // New routine defaults to Start time on, Every day, Chime, Pulse.
    const fresh = makeRoutineDraft(null, [hActive]);
    expect(fresh.hasTime).toBe(true);
    expect(fresh.days).toEqual([1, 1, 1, 1, 1, 1, 1]);
    expect(fresh.sound).toBe("chime");
    expect(fresh.vibe).toBe("pulse");
    expect(
      buildRoutineCreateInput({
        ...fresh,
        name: "Evening",
        hasTime: false,
        habitIds: ["h1"],
      }),
    ).toEqual({
      name: "Evening",
      color: "yellow",
      start_time: null,
      end_time: null,
      icon: "",
      weekdays: 127,
      sound: "chime",
      vibration: "pulse",
      habit_ids: ["h1"],
    });

    // Editing days, sound, vibration produces minimal PATCH (including 0 = muted).
    const timedOrig = makeRoutineDraft(
      sampleCategory({
        weekdays: 127,
        sound: "chime",
        vibration: "pulse",
      }),
      [hActive],
    );
    const edited = {
      ...timedOrig,
      days: [1, 1, 1, 1, 1, 0, 0],
      sound: "sunrise" as const,
      vibe: "heartbeat" as const,
    };
    expect(canSaveRoutineDraft(edited, timedOrig, false)).toBe(true);
    expect(buildRoutineUpdatePatch(edited, timedOrig)).toEqual({
      weekdays: 31,
      sound: "sunrise",
      vibration: "heartbeat",
    });

    const muted = { ...timedOrig, days: [0, 0, 0, 0, 0, 0, 0] };
    expect(canSaveRoutineDraft(muted, timedOrig, false)).toBe(true);
    expect(buildRoutineUpdatePatch(muted, timedOrig)).toEqual({ weekdays: 0 });
  });

  it("formats the routines subtitle with the next timed routine", () => {
    const categories = [
      sampleCategory({
        id: "r1",
        name: "Morning kickstart",
        start_time: "06:30",
      }),
      sampleCategory({ id: "r2", name: "Midday reset", start_time: "13:00" }),
      sampleCategory({ id: "r3", name: "Anytime", start_time: null }),
    ];
    expect(routinesSubtitle(categories, 11 * 60 + 50)).toBe(
      "3 routines · next Midday reset at 1:00 PM",
    );
    expect(routinesSubtitle(categories, 23 * 60)).toBe("3 routines");
    expect(routinesSubtitle([categories[2]], 8 * 60)).toBe("1 routine");
  });

  it("filters routinesSubtitle to routines that ring today and have at least one active habit", () => {
    const muted = sampleCategory({
      id: "r-muted",
      name: "Quiet",
      start_time: "09:00",
      weekdays: 0,
    });
    const sundayOnly = sampleCategory({
      id: "r-sun",
      name: "Sunday reset",
      start_time: "10:00",
      weekdays: 1 << 6, // Sunday only
    });
    const emptyMon = sampleCategory({
      id: "r-empty",
      name: "Empty Monday",
      start_time: "11:00",
      weekdays: 1 << 0, // Monday
    });
    const archivedOnlyMon = sampleCategory({
      id: "r-arch",
      name: "Old Monday",
      start_time: "11:30",
      weekdays: 1 << 0, // Monday
    });
    const activeMon = sampleCategory({
      id: "r-mon",
      name: "Focus block",
      start_time: "14:00",
      weekdays: 1 << 0, // Monday
    });
    const habits = [
      sampleHabit({ id: "h-muted", category_ids: ["r-muted"] }),
      sampleHabit({ id: "h-sun", category_ids: ["r-sun"] }),
      sampleHabit({
        id: "h-arch",
        category_ids: ["r-arch"],
        archived_on: "2026-11-01",
      }),
      sampleHabit({ id: "h-mon", category_ids: ["r-mon"] }),
    ];

    // Monday (weekdayIndex = 0) at 8:00 AM: muted, Sunday-only, empty, and archived-only are skipped.
    expect(
      routinesSubtitle(
        [muted, sundayOnly, emptyMon, archivedOnlyMon],
        8 * 60,
        0,
        habits,
      ),
    ).toBe("4 routines");
    expect(
      routinesSubtitle(
        [muted, sundayOnly, emptyMon, archivedOnlyMon, activeMon],
        8 * 60,
        0,
        habits,
      ),
    ).toBe("5 routines · next Focus block at 2:00 PM");
  });
  it("caps names by code points: an emoji at the cap is never cut in half (Prompt 08)", () => {
    const run = "🏃";
    const typed = "a".repeat(59) + run; // 60 characters, 61 UTF-16 units
    const kept = clampEditorName(typed, "a".repeat(59), 60, 100);
    expect(kept).toBe(typed);
    expect(hasLoneSurrogate(kept)).toBe(false);
    // One emoji too many: the whole emoji goes, not its second half.
    const over = clampEditorName(typed + run, typed, 60, 100);
    expect(over).toBe(typed);
    expect(hasLoneSurrogate(over)).toBe(false);
    expect(textLength(over)).toBe(60);
    // Typing into the middle of a name already at the cap is refused,
    // never cutting the end off the name.
    expect(
      clampEditorName(
        "b".repeat(10) + "X" + "b".repeat(50),
        "b".repeat(60),
        60,
        100,
      ),
    ).toBe("b".repeat(60));
    // A pasted run of emoji past the routine cap also stays whole.
    const routine = clampEditorName(run.repeat(45), "", 40, 60);
    expect(textLength(routine)).toBe(40);
    expect(hasLoneSurrogate(routine)).toBe(false);
  });

  it("keeps an existing 65-emoji name saveable: 65 characters, not 130 UTF-16 units", () => {
    const name = "🏃".repeat(65);
    expect(name.length).toBe(130);
    expect(textLength(name)).toBe(65);
    const orig = makeHabitDraft(sampleHabit({ name }));
    expect(canSaveHabitDraft({ ...orig, color: "violet" }, orig, false)).toBe(
      true,
    );
    // Editing the long name keeps it intact rather than cutting it to 60.
    expect(clampEditorName(name, name, 60, 100)).toBe(name);
    expect(longNameCaption(name, 60)).toMatch(/longer than 60/i);
    expect(longNameCaption("🏃".repeat(60), 60)).toBeNull();
  });

  it("edits, saves and clears a habit's description", () => {
    const orig = makeHabitDraft(sampleHabit());
    expect(orig.description).toBe("Keep a bottle on the desk");
    // Clearing it sends "" (it used to be impossible to see or clear).
    const cleared = { ...orig, description: "" };
    expect(isHabitDraftDirty(cleared, orig, false)).toBe(true);
    expect(buildHabitUpdatePatch(cleared, orig, "2026-11-26")).toEqual({
      description: "",
    });
    const edited = { ...orig, description: "  Before lunch  " };
    expect(buildHabitUpdatePatch(edited, orig, "2026-11-26")).toEqual({
      description: "Before lunch",
    });
    // Only spaces changed: nothing to save.
    expect(
      isHabitDraftDirty(
        { ...orig, description: " Keep a bottle on the desk " },
        orig,
        false,
      ),
    ).toBe(false);
    const fresh = {
      ...makeHabitDraft(null),
      name: "Read",
      description: " 10 pages ",
    };
    expect(buildHabitCreateInput(fresh, "2026-11-26").description).toBe(
      "10 pages",
    );
    // Typing stops at 100; an older, longer one stays and can be saved.
    expect(
      textLength(
        clampEditorName(
          "x".repeat(120),
          "x".repeat(100),
          HABIT_DESCRIPTION_MAX,
          HABIT_DESCRIPTION_SERVER_MAX,
        ),
      ),
    ).toBe(100);
    const longOld = makeHabitDraft(
      sampleHabit({ description: "y".repeat(300) }),
    );
    expect(canSaveHabitDraft({ ...longOld, weight: 3 }, longOld, false)).toBe(
      true,
    );
  });

  it("never marks a habit with an automatic icon dirty when its shown icon is tapped", () => {
    const legacy = sampleHabit({ icon: "", color: "aqua", kind: "check" });
    const orig = makeHabitDraft(legacy);
    expect(orig.icon).toBe("");
    const shown = habitIcon({
      kind: orig.kind,
      color: orig.color,
      icon: orig.icon,
    });
    expect(shown).toBe("water");
    expect(iconPick(orig, "water", shown)).toBeNull();
    const other = iconPick(orig, "run", shown);
    expect(other).toEqual({ icon: "run" });
    expect(isHabitDraftDirty({ ...orig, ...other }, orig, false)).toBe(true);
  });

  it("gives every automatic icon from the 24 the editor offers (no star, no check)", () => {
    const offered = new Set<string>(HABIT_ICON_CHOICES.map((c) => c.name));
    const colors = [
      "blue",
      "orange",
      "aqua",
      "yellow",
      "magenta",
      "green",
      "violet",
      "red",
      "gray",
      "teal",
      "nonsense",
    ];
    for (const kind of ["check", "percent", "avoid"] as const) {
      for (const color of colors) {
        expect(offered.has(habitIcon({ kind, color, icon: "" }))).toBe(true);
      }
    }
  });

  it("moves habits and numbers every habit 0, 1, 2 for the server", () => {
    expect(moveItem(["a", "b", "c"], 2, 0)).toEqual(["c", "a", "b"]);
    expect(moveItem(["a", "b", "c"], 0, 9)).toEqual(["b", "c", "a"]);
    expect(moveItem(["a", "b", "c"], 1, 1)).toEqual(["a", "b", "c"]);
    const habits = [
      sampleHabit({ id: "a" }),
      sampleHabit({ id: "x", archived_on: "2026-11-01" }),
      sampleHabit({ id: "b" }),
      sampleHabit({ id: "c" }),
    ];
    // Active ones in the new order, then the archived one: positions 0..3.
    expect(reorderedHabitIds(habits, ["c", "a", "b"])).toEqual([
      "c",
      "a",
      "b",
      "x",
    ]);
    // Today's ‹ ›: past the shown neighbour; hidden habits keep their place.
    expect(moveNextTo(["a", "h", "b", "c"], "a", "b", true)).toEqual([
      "h",
      "b",
      "a",
      "c",
    ]);
    expect(moveNextTo(["a", "h", "b", "c"], "c", "b", false)).toEqual([
      "a",
      "h",
      "c",
      "b",
    ]);
  });

  it("saves vibration None and keeps it on reopening (D5)", () => {
    const category = sampleCategory({ sound: "chime", vibration: "pulse" });
    const orig = makeRoutineDraft(category, []);
    const none = { ...orig, vibe: "none" as const };
    expect(buildRoutineUpdatePatch(none, orig)).toEqual({ vibration: "none" });
    expect(
      makeRoutineDraft(sampleCategory({ vibration: "none" }), []).vibe,
    ).toBe("none");
    expect(
      buildRoutineCreateInput({
        ...makeRoutineDraft(null, []),
        name: "Fajr",
        vibe: "none",
      }).vibration,
    ).toBe("none");
  });

  it("reads, patches, and clears routine end_time and icon, and formats time ranges", () => {
    const existing = sampleCategory({
      start_time: "07:00",
      end_time: "09:00",
      icon: "sunrise",
    });
    const orig = makeRoutineDraft(existing, []);
    expect(orig.hasEndTime).toBe(true);
    expect(orig.endMins).toBe(9 * 60);
    expect(orig.icon).toBe("sunrise");
    expect(isRoutineDraftDirty(orig, orig, false)).toBe(false);

    // Changing icon or end time marks dirty and patches minimally.
    const edited = { ...orig, endMins: 9 * 60 + 30, icon: "sun" as const };
    expect(isRoutineDraftDirty(edited, orig, false)).toBe(true);
    expect(buildRoutineUpdatePatch(edited, orig)).toEqual({
      end_time: "09:30",
      icon: "sun",
    });

    // Toggling Start time OFF clears both start_time and end_time to null.
    const untimed = { ...orig, hasTime: false };
    expect(buildRoutineUpdatePatch(untimed, orig)).toEqual({
      start_time: null,
      end_time: null,
    });

    // Time range & ring days formatting helpers
    expect(formatRoutineTimeRange("07:00", "09:00")).toBe("7:00–9:00 AM");
    expect(formatRoutineTimeRange("11:30", "13:00")).toBe("11:30 AM–1:00 PM");
    expect(formatRoutineTimeRange("07:00", null)).toBe("7:00 AM");
    expect(formatRoutineTimeRange(null, "09:00")).toBe("Any");
    expect(ringDaysLabel(127)).toBe("every day");
    expect(ringDaysLabel(31)).toBe("Mon–Fri");
    expect(ringDaysLabel(96)).toBe("Sat–Sun");
  });
});

describe("More options summaries (match the phone's editors)", () => {
  it("habit: importance, routines in day order, reminder, and a note", () => {
    const draft = makeHabitDraft(null);
    expect(habitMoreSummary(draft, [])).toBe(
      "Medium importance · no routine · no reminder",
    );
    const categories = [
      sampleCategory({ id: "r1", name: "Evening", start_time: "19:00" }),
      sampleCategory({ id: "r2", name: "Morning", start_time: "07:00" }),
      sampleCategory({ id: "r3", name: "Lunch", start_time: "12:30" }),
    ];
    expect(
      habitMoreSummary(
        {
          ...draft,
          weight: 3,
          routineIds: ["r1", "r2"],
          reminder: true,
          mins: 7 * 60 + 30,
          description: "  Keep it short ",
        },
        categories,
      ),
    ).toBe("High importance · Morning, Evening · reminder 7:30 AM · note");
    expect(
      habitMoreSummary({ ...draft, weight: 1, description: "   " }, []),
    ).toBe("Low importance · no routine · no reminder");
  });

  it("routine: end time, ring days, sound and vibration only while it rings", () => {
    const draft = makeRoutineDraft(sampleCategory(), []);
    expect(
      routineMoreSummary({
        ...draft,
        hasTime: true,
        hasEndTime: false,
        days: [1, 1, 1, 1, 1, 1, 1],
        sound: "chime",
        vibe: "pulse",
      }),
    ).toBe("Every day · Chime · Pulse");
    expect(
      routineMoreSummary({
        ...draft,
        hasTime: true,
        hasEndTime: true,
        endMins: 20 * 60,
        days: [1, 1, 1, 1, 1, 0, 0],
        sound: "silent",
        vibe: "none",
      }),
    ).toBe("until 8:00 PM · Weekdays · Silent · Banner only");
    expect(
      routineMoreSummary({
        ...draft,
        hasTime: true,
        hasEndTime: false,
        days: [0, 0, 0, 0, 0, 0, 0],
      }),
    ).toBe("won’t ring");
  });

  it("finds the icon group holding an icon, else the first", () => {
    const water = HABIT_ICON_GROUPS.findIndex((g) =>
      g.icons.some((c) => c.name === "water"),
    );
    expect(iconGroupIndex(HABIT_ICON_GROUPS, "water")).toBe(water);
    expect(iconGroupIndex(HABIT_ICON_GROUPS, "tv")).toBe(
      HABIT_ICON_GROUPS.length - 1,
    );
    expect(iconGroupIndex(HABIT_ICON_GROUPS, "nope")).toBe(0);
    expect(iconGroupIndex(HABIT_ICON_GROUPS, "")).toBe(0);
  });
});
