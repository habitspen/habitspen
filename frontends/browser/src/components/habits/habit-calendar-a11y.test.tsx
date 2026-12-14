// @vitest-environment happy-dom

import { act } from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  flush,
  installServer,
  makeHabit,
  mount,
  newServer,
  setWidth,
} from "@/lib/testing/habits-server";
import { HabitDetailScreen } from "./habit-detail-screen";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn(), replace: vi.fn(), prefetch: vi.fn() }),
  useSearchParams: () => new URLSearchParams(""),
  useParams: () => ({ id: "h1" }),
  usePathname: () => "/habits/h1",
}));

function key(el: Element, name: string) {
  act(() => {
    el.dispatchEvent(
      new KeyboardEvent("keydown", {
        key: name,
        bubbles: true,
        cancelable: true,
      }),
    );
  });
}

const focused = () => document.activeElement as HTMLElement;

describe("Habit page: the month calendar is a grid of weeks", () => {
  beforeEach(() => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date(2026, 10, 18, 12, 0, 0)); // Wed 18 Nov 2026
    setWidth(390);
  });
  afterEach(() => {
    vi.clearAllTimers();
    vi.useRealTimers();
    vi.unstubAllGlobals();
    document.body.innerHTML = "";
  });

  async function open() {
    installServer(newServer({ habits: [makeHabit()] }));
    const page = mount(<HabitDetailScreen />);
    await flush();
    const grid = document.querySelector<HTMLElement>(
      'section[aria-label="Habit history by month"] [role="grid"]',
    )!;
    expect(grid).not.toBeNull();
    return { page, grid };
  }

  it("puts every cell in a row of the grid, with one tab stop and disabled days out of the tab order", async () => {
    const { page, grid } = await open();
    const cells = Array.from(
      grid.querySelectorAll<HTMLElement>('[role="gridcell"]'),
    );
    expect(cells.length).toBe(6 + 30); // November 2026 starts on a Sunday
    for (const cell of cells) {
      const row = cell.closest('[role="row"]');
      expect(row).not.toBeNull();
      expect(row!.parentElement).toBe(grid);
    }
    const buttons = cells.filter((c) => c.tagName === "BUTTON");
    const stops = buttons.filter((b) => b.tabIndex === 0);
    expect(stops).toHaveLength(1);
    expect(stops[0].dataset.day).toBe("2026-11-18");
    const disabled = buttons.filter(
      (b) => b.getAttribute("aria-disabled") === "true",
    );
    expect(disabled).toHaveLength(12); // 19..30 are still to come
    expect(disabled.every((b) => b.tabIndex === -1)).toBe(true);
    page.unmount();
  });

  it("moves with the arrows, skips days that can't be used, and leaves picking to Enter", async () => {
    const { page, grid } = await open();
    const at = (day: string) =>
      grid.querySelector<HTMLButtonElement>(`[data-day="${day}"]`)!;
    act(() => at("2026-11-18").focus());
    key(focused(), "ArrowRight");
    expect(focused().dataset.day).toBe("2026-11-18");
    key(focused(), "ArrowDown");
    expect(focused().dataset.day).toBe("2026-11-18");
    key(focused(), "ArrowUp");
    expect(focused().dataset.day).toBe("2026-11-11");
    key(focused(), "ArrowLeft");
    expect(focused().dataset.day).toBe("2026-11-10");
    key(focused(), "ArrowDown");
    expect(focused().dataset.day).toBe("2026-11-17");
    key(focused(), "Home");
    expect(focused().dataset.day).toBe("2026-11-16");
    key(focused(), "End");
    expect(focused().dataset.day).toBe("2026-11-18");
    expect(at("2026-11-11").getAttribute("aria-selected")).toBe("false");
    page.unmount();
  });
});
