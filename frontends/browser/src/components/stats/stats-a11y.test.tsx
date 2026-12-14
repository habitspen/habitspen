// @vitest-environment happy-dom

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { Habit, HabitStats, ScorePoint } from "@/lib/api";
import { addDays } from "@/lib/dates";
import { StatsScreen } from "./stats-screen";

(globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;

vi.mock("next/link", () => ({
  default: ({
    href,
    children,
    ...rest
  }: {
    href: string;
    children: React.ReactNode;
    [k: string]: unknown;
  }) => {
    const clean = { ...rest };
    delete clean.prefetch;
    delete clean.transitionTypes;
    return (
      <a href={href} {...clean}>
        {children}
      </a>
    );
  },
}));

const habit: Habit = {
  id: "h1",
  category_id: null,
  name: "Read",
  description: "",
  kind: "check",
  weight: 2,
  schedule: [{ start: "2026-01-01", weekdays: 127 }],
  reminder_time: null,
  color: "blue",
  icon: "book",
  tile_size: "compact",
  position: 0,
  start_date: "2026-01-01",
  archived_on: null,
};

const stats: HabitStats[] = [
  {
    habit_id: "h1",
    current_streak: 4,
    best_streak: 5,
    rate_7: 85.7,
    rate_30: 90,
    rate_90: 90,
    average_30: 90,
    total_done: 40,
  },
];

/** One point for every day from [start] to [end], like the server's answer. */
function scoresBetween(start: string, end: string): ScorePoint[] {
  const points: ScorePoint[] = [];
  for (let day = start, n = 0; day <= end; day = addDays(day, 1), n++) {
    const score = n % 3 === 0 ? 0 : n % 3 === 1 ? 100 : 50;
    points.push({
      day,
      score,
      due: 2,
      done: score / 50,
      complete: score === 100 ? 2 : score === 50 ? 1 : 0,
      is_perfect: score === 100,
    });
  }
  return points;
}

function stubMedia(width: number) {
  vi.stubGlobal("matchMedia", (query: string) => ({
    matches: width >= Number(/min-width:\s*(\d+)px/.exec(query)?.[1] ?? 0),
    media: query,
    addEventListener() {},
    removeEventListener() {},
    addListener() {},
    removeListener() {},
  }));
}

async function flush() {
  for (let i = 0; i < 8; i++) {
    await act(async () => {
      vi.advanceTimersByTime(0);
      await Promise.resolve();
    });
  }
}

async function renderStats(width: number) {
  stubMedia(width);
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, staleTime: 60_000 } },
  });
  vi.stubGlobal(
    "fetch",
    vi.fn(async (input: RequestInfo | URL) => {
      const url = new URL(
        typeof input === "string" ? input : input.toString(),
        "http://localhost",
      );
      const json = (body: unknown) =>
        new Response(JSON.stringify(body), {
          status: 200,
          headers: { "content-type": "application/json" },
        });
      if (url.pathname === "/api/habits") return json([habit]);
      if (url.pathname === "/api/stats/habits") return json(stats);
      if (url.pathname === "/api/stats/scores") {
        return json(
          scoresBetween(
            url.searchParams.get("start")!,
            url.searchParams.get("end")!,
          ),
        );
      }
      return json({});
    }),
  );
  const container = document.createElement("div");
  document.body.appendChild(container);
  let root!: Root;
  act(() => {
    root = createRoot(container);
    root.render(
      <QueryClientProvider client={queryClient}>
        <StatsScreen />
      </QueryClientProvider>,
    );
  });
  await flush();
  return {
    container,
    unmount() {
      act(() => root.unmount());
      queryClient.clear();
      container.remove();
    },
  };
}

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

function focused(): HTMLElement {
  return document.activeElement as HTMLElement;
}

describe("Stats: the year heatmap is one tab stop with arrow keys", () => {
  beforeEach(() => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date(2026, 10, 20, 12, 0, 0)); // Fri 20 Nov 2026
  });
  afterEach(() => {
    vi.clearAllTimers();
    vi.useRealTimers();
    vi.unstubAllGlobals();
    document.body.innerHTML = "";
  });

  const cells = (root: ParentNode) =>
    Array.from(
      root.querySelectorAll<HTMLButtonElement>(
        'button[role="gridcell"].hp-heat',
      ),
    );

  it("has exactly one tab stop, on the newest day", async () => {
    const { container, unmount } = await renderStats(1280);
    const all = cells(container);
    expect(all.length).toBeGreaterThan(300);
    const stops = all.filter((c) => c.tabIndex === 0);
    expect(stops).toHaveLength(1);
    expect(stops[0].dataset.day).toBe("2026-11-20");
    expect(all.filter((c) => c.tabIndex === -1)).toHaveLength(all.length - 1);
    unmount();
  });

  it("moves by what you see: right is a week later, down a day later, and selects", async () => {
    const { container, unmount } = await renderStats(1280);
    const grid = container.querySelector<HTMLElement>(
      '[aria-label^="One square per day"]',
    )!;
    const at = (day: string) =>
      grid.querySelector<HTMLButtonElement>(`[data-day="${day}"]`)!;
    act(() => at("2026-11-20").focus());

    key(focused(), "ArrowLeft"); // newest week is on the right: left = earlier
    expect(focused().dataset.day).toBe("2026-11-13");
    expect(focused().getAttribute("aria-selected")).toBe("true");
    key(focused(), "ArrowRight");
    expect(focused().dataset.day).toBe("2026-11-20");
    key(focused(), "ArrowUp"); // up the column: the day before
    expect(focused().dataset.day).toBe("2026-11-19");
    key(focused(), "ArrowDown");
    expect(focused().dataset.day).toBe("2026-11-20");
    // Nothing later than the last day of data: the key does nothing.
    key(focused(), "ArrowRight");
    expect(focused().dataset.day).toBe("2026-11-20");
    key(focused(), "ArrowDown");
    expect(focused().dataset.day).toBe("2026-11-20");

    // The tab stop follows focus and the selection.
    key(focused(), "ArrowLeft");
    const stops = cells(container).filter((c) => c.tabIndex === 0);
    expect(stops.map((c) => c.dataset.day)).toEqual(["2026-11-13"]);
    expect(
      cells(container).filter(
        (c) => c.getAttribute("aria-selected") === "true",
      ),
    ).toHaveLength(1);

    key(focused(), "Home");
    const oldest = cells(container)
      .map((c) => c.dataset.day!)
      .sort()[0];
    expect(focused().dataset.day).toBe(oldest);
    key(focused(), "End");
    expect(focused().dataset.day).toBe("2026-11-20");
    unmount();
  });
});

describe("Stats: the month calendar is a grid of weeks", () => {
  beforeEach(() => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date(2026, 10, 20, 12, 0, 0));
  });
  afterEach(() => {
    vi.clearAllTimers();
    vi.useRealTimers();
    vi.unstubAllGlobals();
    document.body.innerHTML = "";
  });

  it("puts every cell in a row, one tab stop, disabled days out of the tab order", async () => {
    const { container, unmount } = await renderStats(390);
    const section = container.querySelector(
      'section[aria-label="Daily score by month"]',
    )!;
    const grid = section.querySelector<HTMLElement>('[role="grid"]')!;
    const gridcells = Array.from(
      grid.querySelectorAll<HTMLElement>('[role="gridcell"]'),
    );
    expect(gridcells.length).toBe(6 + 30); // November 2026 starts on a Sunday
    for (const cell of gridcells) {
      const row = cell.closest('[role="row"]');
      expect(row, cell.getAttribute("aria-label") ?? "blank").not.toBeNull();
      expect(row!.parentElement).toBe(grid);
    }
    // Six blanks, then 30 days in rows of seven.
    const rows = grid.querySelectorAll('[role="row"]');
    expect(rows).toHaveLength(6);
    expect(Array.from(rows).every((r) => r.children.length <= 7)).toBe(true);

    const buttons = gridcells.filter((c) => c.tagName === "BUTTON");
    expect(buttons.filter((b) => b.tabIndex === 0)).toHaveLength(1);
    expect(buttons.find((b) => b.tabIndex === 0)!.dataset.day).toBe(
      "2026-11-20",
    );
    const disabled = buttons.filter(
      (b) => b.getAttribute("aria-disabled") === "true",
    );
    expect(disabled).toHaveLength(10); // 21..30 still to come
    expect(disabled.every((b) => b.tabIndex === -1)).toBe(true);
    unmount();
  });

  it("moves with the arrows and skips days that can't be used", async () => {
    const { container, unmount } = await renderStats(390);
    const grid = container.querySelector<HTMLElement>(
      'section[aria-label="Daily score by month"] [role="grid"]',
    )!;
    const at = (day: string) =>
      grid.querySelector<HTMLButtonElement>(`[data-day="${day}"]`)!;
    act(() => at("2026-11-20").focus());
    key(focused(), "ArrowRight"); // 21 is still to come
    expect(focused().dataset.day).toBe("2026-11-20");
    key(focused(), "ArrowDown"); // so is 27
    expect(focused().dataset.day).toBe("2026-11-20");
    key(focused(), "ArrowUp");
    expect(focused().dataset.day).toBe("2026-11-13");
    key(focused(), "ArrowLeft");
    expect(focused().dataset.day).toBe("2026-11-12");
    key(focused(), "Home"); // Monday of that week
    expect(focused().dataset.day).toBe("2026-11-09");
    key(focused(), "End"); // Sunday
    expect(focused().dataset.day).toBe("2026-11-15");
    // The 1st is a Sunday: left of it and above it are blanks.
    act(() => at("2026-11-01").focus());
    key(focused(), "ArrowLeft");
    expect(focused().dataset.day).toBe("2026-11-01");
    key(focused(), "ArrowUp");
    expect(focused().dataset.day).toBe("2026-11-01");
    // Arrows move focus only: picking is Enter or Space on the button.
    expect(at("2026-11-01").getAttribute("aria-selected")).toBe("false");
    unmount();
  });
});

describe("Stats: the trend chart reads on every screen", () => {
  beforeEach(() => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date(2026, 10, 20, 12, 0, 0));
  });
  afterEach(() => {
    vi.clearAllTimers();
    vi.useRealTimers();
    vi.unstubAllGlobals();
    document.body.innerHTML = "";
  });

  it("offers the table on a phone, with column headers and a keyboard-reachable scroller", async () => {
    const { container, unmount } = await renderStats(390);
    const toggle = Array.from(container.querySelectorAll("button")).find(
      (b) => b.textContent?.trim() === "Show as table",
    )!;
    expect(toggle).toBeTruthy();
    act(() => toggle.click());
    await flush();
    const headers = container.querySelectorAll("table.hp-table th");
    expect(headers).toHaveLength(3);
    expect(Array.from(headers).map((h) => h.getAttribute("scope"))).toEqual([
      "col",
      "col",
      "col",
    ]);
    const region = container.querySelector<HTMLElement>(
      '[role="region"][aria-label*="table"]',
    )!;
    expect(region.tabIndex).toBe(0);
    expect(region.contains(container.querySelector("table"))).toBe(true);
    unmount();
  });

  it("lets a finger scroll the page over the chart, and its tooltip is not a live region", async () => {
    const { container, unmount } = await renderStats(1280);
    const overlay = container.querySelector<HTMLElement>(
      "[data-chart-overlay]",
    )!;
    expect(overlay.style.touchAction).toBe("pan-y");
    vi.spyOn(overlay, "getBoundingClientRect").mockReturnValue({
      left: 0,
      top: 0,
      right: 300,
      bottom: 170,
      width: 300,
      height: 170,
      x: 0,
      y: 0,
      toJSON: () => ({}),
    });
    act(() => {
      overlay.dispatchEvent(
        new MouseEvent("pointermove", {
          bubbles: true,
          clientX: 150,
          clientY: 40,
        }),
      );
    });
    const tip = container.querySelector(".hp-tip")!;
    expect(tip).not.toBeNull();
    expect(tip.getAttribute("role")).toBeNull();
    expect(tip.closest('[role="status"]')).toBeNull();
    unmount();
  });
});
