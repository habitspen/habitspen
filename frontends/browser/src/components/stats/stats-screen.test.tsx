// @vitest-environment happy-dom

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { Habit, HabitStats, ScorePoint } from "@/lib/api";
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

const sampleHabits: Habit[] = [
  {
    id: "h1",
    category_id: null,
    name: "Read",
    description: "",
    kind: "check",
    weight: 2,
    schedule: [{ start: "2026-09-01", weekdays: 127 }],
    reminder_time: null,
    color: "blue",
    icon: "book",
    tile_size: "compact",
    position: 0,
    start_date: "2026-09-01",
    archived_on: null,
  },
];

const sampleStats: HabitStats[] = [
  {
    habit_id: "h1",
    current_streak: 4,
    best_streak: 5,
    rate_7: 85.7,
    rate_30: 90.0,
    rate_90: 90.0,
    average_30: 90.0,
    total_done: 40,
  },
];

const sampleScores: ScorePoint[] = [
  {
    day: "2026-10-15",
    score: 100,
    due: 1,
    done: 1,
    complete: 1,
    is_perfect: true,
  },
  {
    day: "2026-11-30",
    score: 100,
    due: 1,
    done: 1,
    complete: 1,
    is_perfect: true,
  },
  {
    day: "2026-12-01",
    score: 0,
    due: 1,
    done: 0,
    complete: 0,
    is_perfect: false,
  },
];

async function flush() {
  for (let i = 0; i < 8; i++) {
    await act(async () => {
      vi.advanceTimersByTime(0);
      await Promise.resolve();
    });
  }
}

describe("StatsScreen month rollover and swipe guards", () => {
  beforeEach(() => {
    vi.useFakeTimers();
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
        if (url.pathname === "/api/habits") return json(sampleHabits);
        if (url.pathname === "/api/stats/habits") return json(sampleStats);
        if (url.pathname === "/api/stats/scores") return json(sampleScores);
        return json({});
      }),
    );
  });

  afterEach(() => {
    vi.clearAllTimers();
    vi.useRealTimers();
    vi.unstubAllGlobals();
    document.body.innerHTML = "";
  });

  it("keeps explicit past (year, month) pinned across Nov 30 -> Dec 1 and guards diagonal swipes", async () => {
    vi.setSystemTime(new Date(2026, 10, 30, 23, 59, 0)); // Nov 30 23:59
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false, staleTime: 60_000 } },
    });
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

    expect(container.textContent).toContain("November 2026");

    // Diagonal swipe on calendar grid must NOT change month
    const grid = container.querySelector<HTMLDivElement>(
      '[role="grid"][aria-label*="November 2026"]',
    )!;
    act(() => {
      grid.dispatchEvent(
        new PointerEvent("pointerdown", {
          bubbles: true,
          clientX: 100,
          clientY: 100,
        }),
      );
      grid.dispatchEvent(
        new PointerEvent("pointerup", {
          bubbles: true,
          clientX: 160,
          clientY: 160,
        }),
      );
    });
    await flush();
    expect(container.textContent).toContain("November 2026");

    // Go back one month to October 2026 and pick Oct 15
    const prevBtn = container.querySelector<HTMLButtonElement>(
      'button[aria-label="Previous month"]',
    )!;
    act(() => prevBtn.click());
    await flush();
    expect(container.textContent).toContain("October 2026");

    const oct15 = container.querySelector<HTMLButtonElement>(
      'button[aria-label*="15 Oct"]',
    )!;
    act(() => oct15.click());
    await flush();
    expect(container.textContent).toContain("Open day");

    // Midnight rollover Nov 30 -> Dec 1: explicit (2026, 10) stays on October 2026!
    act(() => {
      vi.advanceTimersByTime(2 * 60_000);
      window.dispatchEvent(new Event("focus"));
    });
    await flush();
    expect(container.textContent).toContain("October 2026");
    expect(container.textContent).toContain("Open day");

    act(() => root.unmount());
    queryClient.clear();
    container.remove();
  });
});

describe("Prompt 09 Stats semantics, Day-1 chart, desktop year switcher & date parity", () => {
  afterEach(() => {
    vi.clearAllTimers();
    vi.useRealTimers();
    vi.unstubAllGlobals();
    document.body.innerHTML = "";
  });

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

  async function renderStats(
    habits: Habit[],
    stats: HabitStats[],
    scores: ScorePoint[],
    onScoresFetch?: (url: URL) => ScorePoint[] | undefined,
  ) {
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
        if (url.pathname === "/api/habits") return json(habits);
        if (url.pathname === "/api/stats/habits") return json(stats);
        if (url.pathname === "/api/stats/scores") {
          return json(onScoresFetch?.(url) ?? scores);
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

  it("shows honest average_30 for percent habits, neutral 0-pt delta, completed-days note, and month on PickLine", async () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date(2026, 10, 20, 12, 0, 0)); // 20 Nov 2026
    stubMedia(390);
    const pctHabit: Habit = {
      id: "h-pct",
      category_id: null,
      name: "Read pages",
      description: "",
      kind: "percent",
      weight: 2,
      schedule: [{ start: "2026-11-01", weekdays: 127 }],
      reminder_time: null,
      color: "blue",
      icon: "book",
      tile_size: "compact",
      position: 0,
      start_date: "2026-11-01",
      archived_on: null,
    };
    const pctStats: HabitStats[] = [
      {
        habit_id: "h-pct",
        current_streak: 10,
        best_streak: 10,
        rate_7: 100,
        rate_30: 100,
        rate_90: 100,
        average_30: 10,
        total_done: 10,
      },
    ];
    // 14 full days all at 50% -> delta7 === 0
    const scores: ScorePoint[] = [];
    for (let d = 6; d <= 20; d++) {
      const day = `2026-11-${String(d).padStart(2, "0")}`;
      scores.push({
        day,
        score: d === 20 ? 10 : 50,
        due: 1,
        done: 1,
        complete: 0,
        is_perfect: false,
      });
    }
    const { container, unmount } = await renderStats(
      [pctHabit],
      pctStats,
      scores,
    );

    expect(container.textContent).toContain("averages use completed days");
    expect(container.textContent).not.toContain("Show the last");
    expect(container.textContent).toContain("0 pts vs prior 7 days");
    expect(container.textContent).not.toContain("+0 pts");
    const byHabitLink = container.querySelector('a[href^="/habits/h-pct"]');
    expect(byHabitLink?.textContent).toContain("Avg 10%");
    expect(byHabitLink?.textContent).toContain("30-day average: 10%");
    expect(byHabitLink?.textContent).not.toContain("100%");

    // Pick today (20 Nov) -> PickLine must include month name ("Today, 20 Nov")
    const todayBtn = container.querySelector<HTMLButtonElement>(
      'button[aria-label*="Today, 20 Nov"]',
    )!;
    expect(todayBtn).not.toBeNull();
    act(() => todayBtn.click());
    await flush();
    expect(container.textContent).toContain("Today, 20 Nov");
    unmount();
  });

  it("shows Day-1 empty message with 0 full days and draws daily + average dots with 1 full day", async () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date(2026, 10, 20, 12, 0, 0));
    stubMedia(390);

    // 0 full days (only today)
    const day1 = await renderStats(sampleHabits, sampleStats, [
      {
        day: "2026-11-20",
        score: 100,
        due: 1,
        done: 1,
        complete: 1,
        is_perfect: true,
      },
    ]);
    expect(day1.container.textContent).toContain(
      "Trends appear after your first full day",
    );
    expect(day1.container.textContent).not.toContain(
      "Touch the chart to read a day.",
    );
    day1.unmount();

    // 1 full day (yesterday + today)
    const day2 = await renderStats(sampleHabits, sampleStats, [
      {
        day: "2026-11-19",
        score: 80,
        due: 1,
        done: 1,
        complete: 1,
        is_perfect: false,
      },
      {
        day: "2026-11-20",
        score: 100,
        due: 1,
        done: 1,
        complete: 1,
        is_perfect: true,
      },
    ]);
    expect(day2.container.textContent).not.toContain(
      "Trends appear after your first full day",
    );
    expect(day2.container.querySelector("[data-lone-dot]")).not.toBeNull();
    expect(day2.container.querySelector("[data-avg-dot]")).not.toBeNull();
    day2.unmount();
  });

  it("lets desktop users switch YearHeatmap to an earlier year and links Manage habits when all are archived", async () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date(2026, 10, 20, 12, 0, 0));
    stubMedia(1280);
    const archivedHabit: Habit = {
      ...sampleHabits[0],
      start_date: "2025-03-01",
      archived_on: "2026-11-10",
    };
    const fetchedRanges: string[] = [];
    const { container, unmount } = await renderStats(
      [archivedHabit],
      sampleStats,
      sampleScores,
      (url) => {
        fetchedRanges.push(
          `${url.searchParams.get("start")}..${url.searchParams.get("end")}`,
        );
        return sampleScores;
      },
    );

    expect(container.textContent).toContain("All habits are archived.");
    const manageLink = Array.from(container.querySelectorAll("a")).find(
      (a) => a.textContent?.trim() === "Manage habits",
    );
    expect(manageLink?.getAttribute("href")).toBe("/habits");

    const prevYearBtn = container.querySelector<HTMLButtonElement>(
      'button[aria-label="Previous year"]',
    )!;
    expect(prevYearBtn).not.toBeNull();
    expect(prevYearBtn.disabled).toBe(false);
    act(() => prevYearBtn.click());
    await flush();
    expect(fetchedRanges.some((r) => r.endsWith("..2025-12-31"))).toBe(true);
    unmount();
  });
});
