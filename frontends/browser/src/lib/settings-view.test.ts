import { describe, expect, it } from "vitest";
import type { Category, DeviceSession, Habit } from "./api";
import {
  devicesHeading,
  devicesText,
  emailLooksWrong,
  emailValid,
  exportFileName,
  nameSaveable,
  passwordProblem,
  passwordReady,
  ringsList,
  sortedSessions,
} from "./settings-view";

function habit(over: Partial<Habit>): Habit {
  return {
    id: "h",
    category_id: null,
    name: "Habit",
    description: "",
    kind: "check",
    weight: 2,
    schedule: [{ start: "2026-01-01", weekdays: 127 }],
    reminder_time: null,
    color: "blue",
    position: 0,
    start_date: "2026-01-01",
    archived_on: null,
    ...over,
  };
}

describe("Notifications › What rings", () => {
  it("lists every active habit with a reminder, in time order, with its days", () => {
    const rows = ringsList([
      habit({ id: "a", name: "Read 20 pages", reminder_time: "21:30" }),
      habit({ id: "b", name: "No reminder" }),
      habit({
        id: "c",
        name: "Gym",
        reminder_time: "06:30",
        color: "orange",
        schedule: [
          { start: "2026-01-01", weekdays: 127 },
          { start: "2026-06-01", weekdays: 0b10101 },
        ],
      }),
      habit({
        id: "d",
        name: "Old one",
        reminder_time: "07:00",
        archived_on: "2026-11-01",
      }),
      habit({ id: "e", name: "Stretch", reminder_time: "13:05" }),
    ]);
    expect(rows.map((r) => r.name)).toEqual([
      "Gym",
      "Stretch",
      "Read 20 pages",
    ]);
    expect(rows[0]).toMatchObject({
      clock: "6:30",
      ampm: "AM",
      color: "#C2410C",
      sub: "Habit reminder · Mon, Wed, Fri",
    });
    expect(rows[1]).toMatchObject({ clock: "1:05", ampm: "PM" });
    expect(rows[2].sub).toBe("Habit reminder · every day");
  });

  it("writes weekdays, weekends and counts in lower case after the dot", () => {
    const sub = (weekdays: number) =>
      ringsList([
        habit({
          reminder_time: "08:00",
          schedule: [{ start: "2026-01-01", weekdays }],
        }),
      ])[0].sub;
    expect(sub(0b0011111)).toBe("Habit reminder · weekdays");
    expect(sub(0b1100000)).toBe("Habit reminder · weekends");
    expect(sub(0b0001111)).toBe("Habit reminder · 4 days a week");
  });

  it("is empty when nothing has a reminder", () => {
    expect(ringsList([habit({})])).toEqual([]);
  });

  it("includes ringing routines alongside habits and skips untimed, muted, or empty routines", () => {
    const categories: Category[] = [
      {
        id: "r1",
        name: "Morning kickstart",
        color: "orange",
        position: 0,
        start_time: "06:30",
        weekdays: 127,
        sound: "sunrise",
        vibration: "heartbeat",
      },
      {
        id: "r2",
        name: "Workdays",
        color: "aqua",
        position: 1,
        start_time: "13:00",
        weekdays: 0b0011111,
        sound: "marimba",
        vibration: "rapid",
      },
      {
        id: "r-any",
        name: "Untimed",
        color: "violet",
        position: 2,
        start_time: null,
        weekdays: 127,
        sound: "chime",
        vibration: "pulse",
      },
      {
        id: "r-muted",
        name: "Muted",
        color: "blue",
        position: 3,
        start_time: "18:00",
        weekdays: 0,
        sound: "chime",
        vibration: "pulse",
      },
      {
        id: "r-empty",
        name: "Empty",
        color: "green",
        position: 4,
        start_time: "20:00",
        weekdays: 127,
        sound: "soft_bell",
        vibration: "long_wave",
      },
    ];
    const habits = [
      habit({
        id: "h1",
        name: "Run",
        category_ids: ["r1", "r-any", "r-muted"],
      }),
      habit({
        id: "h2",
        name: "Stretch",
        category_ids: ["r2"],
        reminder_time: "09:00",
      }),
      habit({
        id: "h3",
        name: "Archived only",
        category_ids: ["r-empty"],
        archived_on: "2026-11-01",
      }),
    ];
    const rows = ringsList(habits, categories);
    expect(rows.map((r) => [r.clock, r.ampm, r.name, r.sub])).toEqual([
      ["6:30", "AM", "Morning kickstart", "Routine · Sunrise · every day"],
      ["9:00", "AM", "Stretch", "Habit reminder · every day"],
      ["1:00", "PM", "Workdays", "Routine · Marimba · weekdays"],
    ]);
  });
});

describe("Signed-in devices", () => {
  const session = (over: Partial<DeviceSession>): DeviceSession => ({
    id: "s",
    device_name: "Chrome on Windows",
    platform: "web",
    ip: "203.0.113.4",
    created_at: 0,
    last_used_at: 0,
    current: false,
    ...over,
  });

  it("puts this device first, then the most recently used", () => {
    const order = sortedSessions([
      session({ id: "old", last_used_at: 1 }),
      session({ id: "new", last_used_at: 9 }),
      session({ id: "me", last_used_at: 5, current: true }),
    ]).map((s) => s.id);
    expect(order).toEqual(["me", "new", "old"]);
  });

  it("counts them in words", () => {
    expect(devicesText(1)).toBe("1 device signed in");
    expect(devicesText(3)).toBe("3 devices signed in");
  });
});

describe("Account's forms", () => {
  it("saves a name whenever it changed, including clearing back to empty", () => {
    expect(nameSaveable("Tess", "Tess")).toBe(false);
    expect(nameSaveable("  Tess ", "Tess")).toBe(false);
    expect(nameSaveable("   ", "Tess")).toBe(true);
    expect(nameSaveable("", "Tess")).toBe(true);
    expect(nameSaveable("", "")).toBe(false);
    expect(nameSaveable("   ", "")).toBe(false);
    expect(nameSaveable("Tess T", "Tess")).toBe(true);
    expect(nameSaveable("Tess", "")).toBe(true);
  });

  it("checks a new password as the design says", () => {
    expect(passwordProblem("", "")).toBeNull();
    expect(passwordProblem("short", "")).toBe("Use at least 8 characters.");
    expect(passwordProblem("short", "other")).toBe(
      "Use at least 8 characters.",
    );
    expect(passwordProblem("long enough", "long enougj")).toBe(
      "The passwords don’t match.",
    );
    expect(passwordProblem("long enough", "")).toBeNull();
    expect(passwordReady("", "long enough", "long enough")).toBe(false);
    expect(passwordReady("old", "long enough", "long enough")).toBe(true);
    expect(passwordReady("old", "long enough", "long")).toBe(false);
  });

  it("checks a new email address lightly", () => {
    expect(emailValid("sam@example.com")).toBe(true);
    expect(emailValid("sam@example")).toBe(false);
    expect(emailValid("a@.com")).toBe(false);
    expect(emailValid("a@b.com.")).toBe(false);
    expect(emailValid("a@b..com")).toBe(false);
    expect(emailLooksWrong("sam @example.com")).toBe(true);
    expect(emailLooksWrong("sam@@example.com")).toBe(true);
    expect(emailLooksWrong("sam@example")).toBe(false);
  });
});

describe("Export", () => {
  it("names the file as the server does (UTC date)", () => {
    const now = new Date(Date.UTC(2026, 10, 5, 23, 30));
    expect(exportFileName("json", now)).toBe("habits-export-20261105.json");
    expect(exportFileName("csv", now)).toBe("habits-export-20261105.csv");
    expect(exportFileName("journal-csv", now)).toBe(
      "habits-journal-20261105.csv",
    );
  });

  it("formats devicesHeading", () => {
    expect(devicesHeading(2, 16)).toBe("Signed-in devices · 2 of 16");
    expect(devicesHeading(3)).toBe("Signed-in devices · 3 of 16");
  });
});
