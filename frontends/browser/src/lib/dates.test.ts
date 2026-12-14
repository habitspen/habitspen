import { afterEach, describe, expect, it, vi } from "vitest";
import {
  addDays,
  dayParts,
  daysBetween,
  describeWeekdays,
  EVERY_DAY,
  fullDate,
  isDayString,
  monthEnd,
  monthStart,
  parseDay,
  relativeBadge,
  relativeDay,
  timeAgo,
  toDayString,
  today,
  weekdayIndex,
} from "./dates";

afterEach(() => {
  vi.useRealTimers();
});

describe("day strings", () => {
  it("writes a date as YYYY-MM-DD with leading zeros", () => {
    expect(toDayString(new Date(2026, 0, 5))).toBe("2026-01-05");
    expect(toDayString(new Date(2026, 10, 17))).toBe("2026-11-17");
  });

  it("reads a day back as local midnight", () => {
    const date = parseDay("2026-11-17");
    expect([date.getFullYear(), date.getMonth(), date.getDate()]).toEqual([
      2026, 10, 17,
    ]);
    expect(date.getHours()).toBe(0);
  });

  it("round-trips every day of a leap year", () => {
    let day = "2028-01-01";
    for (let count = 0; count < 366; count++) {
      expect(toDayString(parseDay(day))).toBe(day);
      day = addDays(day, 1);
    }
    expect(day).toBe("2029-01-01");
  });

  it("uses the local date, not the UTC one, just after midnight", () => {
    // 00:30 on 1 July in London is still 30 June in UTC.
    vi.useFakeTimers();
    vi.setSystemTime(new Date("2026-06-30T23:30:00Z"));
    expect(today()).toBe("2026-07-01");
  });
});

describe("isDayString", () => {
  it("accepts real days", () => {
    expect(isDayString("2026-11-17")).toBe(true);
    expect(isDayString("2028-02-29")).toBe(true);
  });

  it("rejects anything that is not YYYY-MM-DD", () => {
    for (const value of [
      null,
      undefined,
      "",
      "today",
      "2026-1-5",
      "2026/11/17",
      "17-11-2026",
      "2026-11-17T00:00",
      " 2026-11-17",
    ])
      expect(isDayString(value)).toBe(false);
  });

  it("rejects days that do not exist", () => {
    for (const value of [
      "2026-02-29", // not a leap year
      "2026-02-31",
      "2026-04-31",
      "2026-13-01",
      "2026-00-10",
      "2026-11-00",
      "2026-11-32",
    ])
      expect(isDayString(value)).toBe(false);
  });
});

describe("moving between days", () => {
  it("steps over month and year ends", () => {
    expect(addDays("2026-11-30", 1)).toBe("2026-12-01");
    expect(addDays("2026-12-31", 1)).toBe("2027-01-01");
    expect(addDays("2026-01-01", -1)).toBe("2025-12-31");
    expect(addDays("2026-03-01", -1)).toBe("2026-02-28");
    expect(addDays("2028-03-01", -1)).toBe("2028-02-29");
    expect(addDays("2026-11-17", 0)).toBe("2026-11-17");
  });

  it("keeps a day a day across the clocks changing", () => {
    // Clocks go forward on 29 March 2026 and back on 25 October 2026.
    expect(addDays("2026-03-28", 1)).toBe("2026-03-29");
    expect(addDays("2026-03-29", 1)).toBe("2026-03-30");
    expect(addDays("2026-10-24", 1)).toBe("2026-10-25");
    expect(addDays("2026-10-25", 1)).toBe("2026-10-26");
    expect(daysBetween("2026-03-28", "2026-03-30")).toBe(2);
    expect(daysBetween("2026-10-24", "2026-10-26")).toBe(2);
    expect(daysBetween("2026-03-01", "2026-11-01")).toBe(245);
  });

  it("counts days in either direction", () => {
    expect(daysBetween("2026-11-17", "2026-11-17")).toBe(0);
    expect(daysBetween("2026-11-10", "2026-11-17")).toBe(7);
    expect(daysBetween("2026-11-17", "2026-11-10")).toBe(-7);
    expect(daysBetween("2025-11-17", "2026-11-17")).toBe(365);
  });

  it("numbers weekdays from Monday, as the server's schedule does", () => {
    expect(weekdayIndex("2026-11-16")).toBe(0); // a Monday
    expect(weekdayIndex("2026-11-17")).toBe(1);
    expect(weekdayIndex("2026-11-21")).toBe(5); // Saturday
    expect(weekdayIndex("2026-11-22")).toBe(6); // Sunday
  });

  it("finds the ends of a month", () => {
    expect(monthStart("2026-11-17")).toBe("2026-11-01");
    expect(monthEnd("2026-11-17")).toBe("2026-11-30");
    expect(monthEnd("2026-12-05")).toBe("2026-12-31");
    expect(monthEnd("2026-02-10")).toBe("2026-02-28");
    expect(monthEnd("2028-02-10")).toBe("2028-02-29");
  });
});

describe("wording", () => {
  it("always gives the month with the date", () => {
    expect(fullDate("2026-11-17")).toMatch(/November/);
    expect(fullDate("2026-11-17")).toMatch(/2026/);
    expect(fullDate("2026-11-17")).toMatch(/17/);
    const parts = dayParts("2026-11-17");
    expect(parts.weekday).toBe("Tuesday");
    expect(parts.month).toBe("November");
    expect(parts.monthShort).toBe("Nov");
    expect(parts.date).toBe(17);
    expect(parts.year).toBe(2026);
  });

  it("says how far back a day is, for the first week only", () => {
    const now = "2026-11-17";
    expect(relativeBadge("2026-11-17", now)).toBe("Today");
    expect(relativeBadge("2026-11-16", now)).toBe("Yesterday");
    expect(relativeBadge("2026-11-15", now)).toBe("2 days ago");
    expect(relativeBadge("2026-11-11", now)).toBe("6 days ago");
    expect(relativeBadge("2026-11-10", now)).toBeNull();
    // Never for a day that has not come yet.
    expect(relativeBadge("2026-11-18", now)).toBeNull();
  });

  it("names today and yesterday, and dates the rest", () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date(2026, 10, 17, 12));
    expect(relativeDay("2026-11-17")).toBe("Today");
    expect(relativeDay("2026-11-16")).toBe("Yesterday");
    expect(relativeDay("2026-11-10")).toMatch(/Nov/);
    expect(relativeDay("2026-11-10")).not.toMatch(/2026/);
    // Another year is said, so the date cannot be mistaken.
    expect(relativeDay("2025-11-10")).toMatch(/2025/);
  });

  it("describes how long ago something happened", () => {
    vi.useFakeTimers();
    const now = new Date(2026, 10, 17, 12).getTime();
    vi.setSystemTime(now);
    const minute = 60_000;
    expect(timeAgo(now)).toBe("just now");
    expect(timeAgo(now - 89_000)).toBe("just now");
    expect(timeAgo(now - 5 * minute)).toBe("5 minutes ago");
    expect(timeAgo(now - 60 * minute)).toBe("1 hour ago");
    expect(timeAgo(now - 5 * 60 * minute)).toBe("5 hours ago");
    expect(timeAgo(now - 24 * 60 * minute)).toBe("yesterday");
    expect(timeAgo(now - 3 * 24 * 60 * minute)).toBe("3 days ago");
    expect(timeAgo(now - 60 * 24 * 60 * minute)).toMatch(/2026/);
    // A clock that is a little ahead of the server's never says "in the future".
    expect(timeAgo(now + 5 * minute)).toBe("just now");
  });

  it("describes a habit's weekdays", () => {
    expect(describeWeekdays(EVERY_DAY)).toBe("Every day");
    expect(describeWeekdays(0b0011111)).toBe("Weekdays");
    expect(describeWeekdays(0b1100000)).toBe("Weekends");
    expect(describeWeekdays(0b0010101)).toBe("Mon, Wed, Fri");
    expect(describeWeekdays(0b1000000)).toBe("Sun");
  });
});
