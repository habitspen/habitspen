import { describe, expect, it } from "vitest";
import { nextGridIndex, radioNextIndex, rovingTabIndex } from "./roving";

describe("nextGridIndex", () => {
  // A month starting on Wednesday: two blanks, then 1..31 (rows of 7).
  const lead = 2;
  const count = lead + 31;
  const month = {
    count,
    stepX: 1,
    stepY: 7,
    rowSize: 7,
    isDisabled: (i: number) => i < lead,
  };

  it("moves a day or a week at a time", () => {
    expect(nextGridIndex(10, "ArrowRight", month)).toBe(11);
    expect(nextGridIndex(10, "ArrowLeft", month)).toBe(9);
    expect(nextGridIndex(10, "ArrowDown", month)).toBe(17);
    expect(nextGridIndex(10, "ArrowUp", month)).toBe(3);
  });

  it("skips disabled cells and never leaves the grid", () => {
    // Left of the 1st (index 2) is a blank: stay.
    expect(nextGridIndex(2, "ArrowLeft", month)).toBe(2);
    // Up from the 2nd week's first cells would land on a blank: stay.
    expect(nextGridIndex(2, "ArrowUp", month)).toBe(2);
    expect(nextGridIndex(count - 1, "ArrowRight", month)).toBe(count - 1);
    expect(nextGridIndex(count - 1, "ArrowDown", month)).toBe(count - 1);
    const future = { ...month, isDisabled: (i: number) => i < lead || i > 20 };
    expect(nextGridIndex(20, "ArrowRight", future)).toBe(20);
    expect(nextGridIndex(19, "ArrowDown", future)).toBe(19);
  });

  it("jumps over a run of disabled cells in the arrow's direction", () => {
    const gap = {
      ...month,
      isDisabled: (i: number) => i < lead || (i >= 10 && i <= 12),
    };
    expect(nextGridIndex(9, "ArrowRight", gap)).toBe(13);
    expect(nextGridIndex(13, "ArrowLeft", gap)).toBe(9);
  });

  it("Home and End go to the ends of the week", () => {
    expect(nextGridIndex(10, "Home", month)).toBe(7);
    expect(nextGridIndex(10, "End", month)).toBe(13);
    // The first week starts with blanks: Home lands on the 1st.
    expect(nextGridIndex(5, "Home", month)).toBe(2);
    // The last week is short: End lands on the last day.
    expect(nextGridIndex(count - 2, "End", month)).toBe(count - 1);
  });

  it("ignores other keys", () => {
    expect(nextGridIndex(10, "a", month)).toBe(10);
    expect(nextGridIndex(10, "Tab", month)).toBe(10);
  });

  it("follows the heatmap's visual order: right is a week later, down a day", () => {
    const heat = {
      count: 21,
      stepX: 7,
      stepY: 1,
      isDisabled: (i: number) => i === 20,
    };
    expect(nextGridIndex(3, "ArrowRight", heat)).toBe(10);
    expect(nextGridIndex(10, "ArrowLeft", heat)).toBe(3);
    expect(nextGridIndex(3, "ArrowDown", heat)).toBe(4);
    expect(nextGridIndex(3, "ArrowUp", heat)).toBe(2);
    // No data at 20: right from 13 stays.
    expect(nextGridIndex(13, "ArrowRight", heat)).toBe(13);
    expect(nextGridIndex(8, "Home", heat)).toBe(0);
    expect(nextGridIndex(8, "End", heat)).toBe(19);
  });
});

describe("radioNextIndex", () => {
  it("wraps with arrows and jumps with Home and End", () => {
    expect(radioNextIndex(0, "ArrowRight", 3)).toBe(1);
    expect(radioNextIndex(2, "ArrowRight", 3)).toBe(0);
    expect(radioNextIndex(0, "ArrowLeft", 3)).toBe(2);
    expect(radioNextIndex(1, "ArrowDown", 3)).toBe(2);
    expect(radioNextIndex(1, "ArrowUp", 3)).toBe(0);
    expect(radioNextIndex(1, "Home", 3)).toBe(0);
    expect(radioNextIndex(1, "End", 3)).toBe(2);
    expect(radioNextIndex(1, "Enter", 3)).toBeNull();
    expect(radioNextIndex(0, "ArrowRight", 0)).toBeNull();
  });

  it("skips disabled items", () => {
    expect(radioNextIndex(0, "ArrowRight", 3, (i) => i === 1)).toBe(2);
    expect(radioNextIndex(0, "ArrowRight", 3, () => true)).toBeNull();
  });
});

describe("rovingTabIndex", () => {
  it("gives the checked item the tab stop, or the first when none is", () => {
    expect([0, 1, 2].map((i) => rovingTabIndex(i, 1))).toEqual([-1, 0, -1]);
    expect([0, 1, 2].map((i) => rovingTabIndex(i, -1))).toEqual([0, -1, -1]);
  });
});
