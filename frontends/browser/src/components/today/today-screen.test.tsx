// @vitest-environment happy-dom

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { HpToaster } from "@/components/hp";
import type {
  Category,
  DayView,
  Habit,
  HabitStats,
  ScorePoint,
} from "@/lib/api";
import { setCelebrations } from "@/lib/appearance";
import { isScheduled, summarize } from "@/lib/habits";
import { dismissHpToast } from "@/lib/hp-toast";
import { TodayScreen } from "./today-screen";

// React 19 requires this flag for act() in non-Jest environments.
(globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;

let currentSearch = "";
const pushSpy = vi.fn();
const replaceSpy = vi.fn((url: string) => {
  const q = url.indexOf("?");
  currentSearch = q >= 0 ? url.slice(q + 1) : "";
});

vi.mock("next/navigation", () => ({
  useRouter: () => ({
    replace: replaceSpy,
    push: pushSpy,
  }),
  useSearchParams: () => new URLSearchParams(currentSearch),
}));

// ResizeObserver stub for RoutineCarousel / HabitGrid masonry in happy-dom
class StubResizeObserver {
  observe() {}
  unobserve() {}
  disconnect() {}
}
if (typeof globalThis.ResizeObserver === "undefined") {
  globalThis.ResizeObserver =
    StubResizeObserver as unknown as typeof ResizeObserver;
}

function makeHabit(overrides: Partial<Habit> = {}): Habit {
  return {
    id: "h-check",
    category_id: null,
    name: "Read",
    description: "",
    kind: "check",
    weight: 2,
    schedule: [{ start: "2024-01-01", weekdays: 127 }],
    reminder_time: null,
    color: "blue",
    icon: "book",
    tile_size: "compact",
    position: 0,
    start_date: "2024-01-01",
    archived_on: null,
    ...overrides,
  };
}

interface MockServer {
  habits: Habit[];
  categories: Category[];
  entries: Map<string, { value: number; note: string }>; // key: `${habitId}:${day}`
  mutations: { method: string; path: string; body?: unknown }[];
  dayRequests: string[];
  stats: HabitStats[];
  scoresOverride?: Map<string, ScorePoint>;
  journalCountsByDay?: Map<string, number>;
  /** Every GET /api/days/<day> answers 500 (Today's load fails). */
  failDays?: boolean;
  /** Entry writes wait for this before answering (a slow server). */
  gate?: Promise<"ok" | "fail">;
}

function installFetch(server: MockServer) {
  const fetchMock = vi.fn(
    async (input: RequestInfo | URL, init?: RequestInit) => {
      const rawUrl = typeof input === "string" ? input : input.toString();
      const url = new URL(rawUrl, "http://localhost");
      const method = (init?.method ?? "GET").toUpperCase();
      const path = url.pathname;

      const json = (body: unknown, status = 200) =>
        new Response(JSON.stringify(body), {
          status,
          headers: { "content-type": "application/json" },
        });

      if (path === "/api/habits" && method === "GET") {
        return json(server.habits);
      }
      if (path === "/api/categories" && method === "GET") {
        return json(server.categories);
      }
      if (path === "/api/habits/reorder" && method === "POST") {
        const body = JSON.parse(String(init?.body));
        server.mutations.push({ method, path, body });
        (body.ids as string[]).forEach((id, i) => {
          const h = server.habits.find((x) => x.id === id);
          if (h) h.position = i;
        });
        server.habits.sort((a, b) => a.position - b.position);
        return new Response(null, { status: 204 });
      }
      const habitPatch = /^\/api\/habits\/([^/]+)$/.exec(path);
      if (habitPatch && method === "PATCH") {
        const id = habitPatch[1];
        const body = JSON.parse(String(init?.body));
        server.mutations.push({ method, path, body });
        const h = server.habits.find((x) => x.id === id);
        if (h && body.tile_size) h.tile_size = body.tile_size;
        return json(h ?? { id, ...body });
      }
      if (path === "/api/stats/habits" && method === "GET") {
        return json(server.stats);
      }
      if (path === "/api/stats/scores" && method === "GET") {
        const start = url.searchParams.get("start") ?? "";
        const end = url.searchParams.get("end") ?? "";
        const list: ScorePoint[] = [];
        if (server.scoresOverride) {
          for (const p of server.scoresOverride.values()) {
            if (p.day >= start && p.day <= end) list.push(p);
          }
        }
        return json(list);
      }
      if (path === "/api/journal" && method === "GET") {
        const start = url.searchParams.get("start");
        const end = url.searchParams.get("end");
        const total =
          start && start === end
            ? (server.journalCountsByDay?.get(start) ?? 0)
            : 0;
        return json({ items: [], total, has_more: false, tags: [] });
      }
      if (path === "/api/journals" && method === "GET") {
        return json([]);
      }
      if (path === "/api/journal/prompts" && method === "GET") {
        return json([]);
      }
      const dayMatch = /^\/api\/days\/(\d{4}-\d{2}-\d{2})$/.exec(path);
      if (dayMatch && method === "GET") {
        const day = dayMatch[1];
        server.dayRequests.push(day);
        if (server.failDays) {
          return json({ detail: "Could not load today's habits." }, 500);
        }
        const items = server.habits
          .filter((h) => isScheduled(h, day))
          .map((h) => {
            const found = server.entries.get(`${h.id}:${day}`);
            return {
              habit: h,
              entry: found
                ? { habit_id: h.id, day, value: found.value, note: found.note }
                : null,
            };
          });
        const view: DayView = summarize(
          {
            day,
            score: null,
            due: 0,
            done: 0,
            complete: 0,
            logged: 0,
            note: "",
            items: [],
          },
          items,
        );
        return json(view);
      }
      const entryMatch = /^\/api\/entries\/([^/]+)\/(\d{4}-\d{2}-\d{2})$/.exec(
        path,
      );
      if (entryMatch && (method === "PUT" || method === "DELETE")) {
        const [, habitId, day] = entryMatch;
        const body = init?.body ? JSON.parse(String(init.body)) : undefined;
        server.mutations.push({ method, path, body });
        if (server.gate && (await server.gate) === "fail") {
          return json({ detail: "Server unavailable" }, 503);
        }
        if (method === "DELETE") {
          server.entries.delete(`${habitId}:${day}`);
          return new Response(null, { status: 204 });
        }
        server.entries.set(`${habitId}:${day}`, {
          value: body.value,
          note: body.note ?? "",
        });
        return json({
          habit_id: habitId,
          day,
          value: body.value,
          note: body.note ?? "",
        });
      }
      return json({ detail: "Not found" }, 404);
    },
  );
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

async function flush() {
  for (let i = 0; i < 8; i++) {
    await act(async () => {
      vi.advanceTimersByTime(0);
      await Promise.resolve();
    });
  }
}

function mountToday(server: MockServer) {
  installFetch(server);
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false, staleTime: 60_000 },
      mutations: { retry: false },
    },
  });
  const container = document.createElement("div");
  document.body.appendChild(container);
  let root!: Root;
  act(() => {
    root = createRoot(container);
    root.render(
      <QueryClientProvider client={queryClient}>
        <TodayScreen />
        <HpToaster />
      </QueryClientProvider>,
    );
  });
  return {
    container,
    queryClient,
    unmount: () => {
      act(() => root.unmount());
      queryClient.clear();
      container.remove();
    },
  };
}

function setRangeValue(input: HTMLInputElement, value: number) {
  const setter = Object.getOwnPropertyDescriptor(
    HTMLInputElement.prototype,
    "value",
  )!.set!;
  setter.call(input, String(value));
  input.dispatchEvent(new Event("input", { bubbles: true }));
}

function selectedDayInWeek(container: HTMLElement): string | null {
  return (
    container
      .querySelector<HTMLButtonElement>('.hp-week button[aria-pressed="true"]')
      ?.getAttribute("data-day") ?? null
  );
}

describe("TodayScreen rebuilt UI & parity regressions", () => {
  beforeEach(() => {
    vi.useFakeTimers();
    vi.stubGlobal("requestIdleCallback", undefined);
    currentSearch = "";
    replaceSpy.mockClear();
    pushSpy.mockClear();
    setCelebrations(true);
  });

  afterEach(() => {
    act(() => dismissHpToast());
    vi.clearAllTimers();
    vi.useRealTimers();
    vi.unstubAllGlobals();
    document.body.innerHTML = "";
    window.localStorage.clear();
  });

  it("renders short month header with no % on ScoreRing, rolls over midnight, and pins explicit past selections", async () => {
    // Sunday 2026-11-29 23:59 local time
    vi.setSystemTime(new Date(2026, 10, 29, 23, 59, 0));
    const server: MockServer = {
      habits: [makeHabit()],
      categories: [],
      entries: new Map([["h-check:2026-11-29", { value: 100, note: "" }]]),
      mutations: [],
      dayRequests: [],
      stats: [],
    };
    const { container, unmount } = mountToday(server);
    await flush();

    // Header shows short month + orange dot ("Nov.") and ScoreRing animates to 100 without %
    act(() => {
      vi.advanceTimersByTime(750);
    });
    expect(container.querySelector("h1")?.textContent).toBe("Nov.");
    const ring = container.querySelector("[data-daily-score]")!;
    expect(ring.getAttribute("data-daily-score")).toBe("100");
    expect(ring.textContent).toBe("100");
    expect(ring.textContent).not.toContain("%");
    expect(selectedDayInWeek(container)).toBe("2026-11-29");
    // No old summary card
    expect(container.querySelector("[data-day-summary]")).toBeNull();

    // Advance past midnight into Monday 2026-11-30 00:01
    act(() => {
      vi.advanceTimersByTime(2 * 60_000);
      window.dispatchEvent(new Event("focus"));
    });
    await flush();

    expect(selectedDayInWeek(container)).toBe("2026-11-30");
    unmount();

    // Explicit past Friday 2026-11-27 stays pinned across midnight rollover
    vi.setSystemTime(new Date(2026, 10, 29, 23, 59, 0));
    const server2: MockServer = {
      habits: [makeHabit()],
      categories: [],
      entries: new Map(),
      mutations: [],
      dayRequests: [],
      stats: [],
    };
    const m2 = mountToday(server2);
    await flush();

    const fridayBtn = m2.container.querySelector<HTMLButtonElement>(
      'button[data-day="2026-11-27"]',
    )!;
    act(() => fridayBtn.click());
    await flush();
    expect(selectedDayInWeek(m2.container)).toBe("2026-11-27");

    act(() => {
      vi.advanceTimersByTime(2 * 60_000);
      window.dispatchEvent(new Event("focus"));
    });
    await flush();
    expect(selectedDayInWeek(m2.container)).toBe("2026-11-27");
    m2.unmount();
  });

  it("keeps past days editable (U2) and locks future days with the preview banner", async () => {
    vi.setSystemTime(new Date(2026, 10, 18, 12, 0, 0)); // Wed Nov 18
    const server: MockServer = {
      habits: [
        makeHabit({ id: "h-check", name: "Read", kind: "check" }),
        makeHabit({ id: "h-avoid", name: "No sugar", kind: "avoid" }),
        makeHabit({ id: "h-pct", name: "Study", kind: "percent" }),
      ],
      categories: [],
      entries: new Map(),
      mutations: [],
      dayRequests: [],
      stats: [],
    };
    const { container, unmount } = mountToday(server);
    await flush();

    // 1) Past day (Tuesday Nov 17) is editable (U2)
    const pastBtn = container.querySelector<HTMLButtonElement>(
      'button[data-day="2026-11-17"]',
    )!;
    act(() => pastBtn.click());
    await flush();
    expect(container.textContent).not.toContain(
      "Future days are view-only previews.",
    );
    // Today pill appears when away from today
    const todayPill = Array.from(container.querySelectorAll("button")).find(
      (b) => b.textContent === "Today",
    );
    expect(todayPill).toBeTruthy();

    const pastCheck = container.querySelector<HTMLButtonElement>(
      'button[aria-label="Read, not done"]',
    )!;
    expect(pastCheck.disabled).toBe(false);
    act(() => pastCheck.click());
    await flush();
    expect(server.mutations).toEqual([
      {
        method: "PUT",
        path: "/api/entries/h-check/2026-11-17",
        body: { value: 100 },
      },
    ]);

    // 2) Future day (Friday Nov 20) shows view-only banner and disables all controls
    server.mutations.length = 0;
    const futureBtn = container.querySelector<HTMLButtonElement>(
      'button[data-day="2026-11-20"]',
    )!;
    act(() => futureBtn.click());
    await flush();

    expect(container.textContent).toContain(
      "Future days are view-only previews.",
    );

    const checkBtn = container.querySelector<HTMLButtonElement>(
      'button[aria-label="Read, not done"]',
    )!;
    const cleanBtn = container.querySelector<HTMLButtonElement>(
      'button[aria-label="No sugar, stayed clean"]',
    )!;
    const slipBtn = container.querySelector<HTMLButtonElement>(
      'button[aria-label="No sugar, slipped"]',
    )!;
    const slider = container.querySelector<HTMLInputElement>(
      'input[aria-label="Study progress"]',
    )!;

    expect(checkBtn.disabled).toBe(true);
    expect(cleanBtn.disabled).toBe(true);
    expect(slipBtn.disabled).toBe(true);
    expect(slider.disabled).toBe(true);

    act(() => {
      checkBtn.click();
      cleanBtn.click();
      slipBtn.click();
      setRangeValue(slider, 50);
    });
    await flush();
    expect(server.mutations).toHaveLength(0);

    // Tapping Today pill jumps right back to today
    const backToday = Array.from(container.querySelectorAll("button")).find(
      (b) => b.textContent === "Today",
    )!;
    act(() => backToday.click());
    await flush();
    expect(selectedDayInWeek(container)).toBe("2026-11-18");
    unmount();
  });

  it("opens collapsible month calendar, navigates months, disables future days, picks a day, and closes", async () => {
    vi.setSystemTime(new Date(2026, 11, 8, 12, 0, 0)); // Tue Dec 8, 2026
    const server: MockServer = {
      habits: [makeHabit({ start_date: "2024-06-01" })],
      categories: [],
      entries: new Map(),
      mutations: [],
      dayRequests: [],
      stats: [],
    };
    const { container, unmount } = mountToday(server);
    await flush();

    expect(container.querySelector("h1")?.textContent).toBe("Dec.");
    const calBtn = container.querySelector<HTMLButtonElement>(
      'button[aria-label="Open calendar"]',
    )!;
    expect(calBtn.getAttribute("aria-expanded")).toBe("false");

    // Open month calendar
    act(() => calBtn.click());
    await flush();
    expect(calBtn.getAttribute("aria-expanded")).toBe("true");
    expect(container.textContent).toContain("December 2026");

    // Today (Dec 8) is marked selected & today; future day (Dec 9) is disabled
    const dec8 = container.querySelector<HTMLButtonElement>(
      '.hp-mcal button[data-day="2026-12-08"]',
    )!;
    const dec9 = container.querySelector<HTMLButtonElement>(
      '.hp-mcal button[data-day="2026-12-09"]',
    )!;
    expect(dec8.classList.contains("is-sel")).toBe(true);
    expect(dec8.classList.contains("is-td")).toBe(true);
    expect(dec9.disabled).toBe(true);

    // Next month is disabled on current month; Previous month steps to November 2026
    const nextMo = container.querySelector<HTMLButtonElement>(
      'button[aria-label="Next month"]',
    )!;
    const prevMo = container.querySelector<HTMLButtonElement>(
      'button[aria-label="Previous month"]',
    )!;
    expect(nextMo.disabled).toBe(true);
    expect(prevMo.disabled).toBe(false);

    act(() => prevMo.click());
    await flush();
    expect(container.textContent).toContain("November 2026");
    expect(container.querySelector("h1")?.textContent).toBe("Nov.");

    // Pick Nov 12 -> jumps to Nov 12 week and closes calendar
    const nov12 = container.querySelector<HTMLButtonElement>(
      '.hp-mcal button[data-day="2026-11-12"]',
    )!;
    act(() => nov12.click());
    await flush();

    expect(container.querySelector(".hp-mcal")).toBeNull();
    expect(selectedDayInWeek(container)).toBe("2026-11-12");
    expect(server.dayRequests).toContain("2026-11-12");
    unmount();
  });

  it("expands Routine Snap Cards, shows live countdown + time ranges, and syncs ticks with Habit Tiles", async () => {
    // 12:02 PM -> Midday reset at 13:00–17:00 is "Starts in 58 min"
    vi.setSystemTime(new Date(2026, 11, 8, 12, 2, 0));
    const server: MockServer = {
      habits: [
        makeHabit({
          id: "h-run",
          name: "Morning run",
          kind: "check",
          category_ids: ["r-am"],
          position: 0,
        }),
        makeHabit({
          id: "h-sugar",
          name: "No sugar",
          kind: "avoid",
          category_ids: ["r-mid"],
          position: 1,
        }),
        makeHabit({
          id: "h-read",
          name: "Read 20 pages",
          kind: "percent",
          category_ids: ["r-mid"],
          position: 2,
        }),
      ],
      categories: [
        {
          id: "r-am",
          name: "Morning kickstart",
          color: "orange",
          position: 0,
          start_time: "07:00",
          end_time: "09:00",
          icon: "sunrise",
        },
        {
          id: "r-mid",
          name: "Midday reset",
          color: "aqua",
          position: 1,
          start_time: "13:00",
          end_time: "17:00",
          icon: "sun",
        },
        {
          id: "r-any",
          name: "Anytime",
          color: "violet",
          position: 2,
          start_time: null,
        },
      ],
      entries: new Map([["h-run:2026-12-08", { value: 100, note: "" }]]),
      mutations: [],
      dayRequests: [],
      stats: [],
    };
    const { container, unmount } = mountToday(server);
    await flush();

    const midCard = container.querySelector<HTMLElement>(
      '[data-routine-id="r-mid"]',
    )!;
    const anyCard = container.querySelector<HTMLElement>(
      '[data-routine-id="r-any"]',
    )!;
    expect(midCard.classList.contains("is-nx")).toBe(true);
    expect(midCard.textContent).toContain("Starts in 58 min");
    expect(midCard.textContent).toContain("1:00–5:00PM");
    expect(midCard.textContent).toContain("4 h");
    expect(midCard.textContent).toContain("0 of 2 habits");
    expect(anyCard.textContent).toContain("Any");

    // Open Midday reset Snap Card
    const toggleBtn = midCard.querySelector<HTMLButtonElement>(".hp-sn-h")!;
    act(() => toggleBtn.click());
    await flush();
    expect(toggleBtn.getAttribute("aria-expanded")).toBe("true");

    // Tick Avoid habit ("No sugar") inside Snap Card -> PUT 100 (Clean), synced to Habit Tile
    const rows = midCard.querySelectorAll<HTMLButtonElement>(".hp-sn-hm");
    expect(rows).toHaveLength(2);
    act(() => rows[0].click());
    await flush();
    expect(server.mutations[0]).toEqual({
      method: "PUT",
      path: "/api/entries/h-sugar/2026-12-08",
      body: { value: 100 },
    });
    const cleanBtn = container.querySelector<HTMLButtonElement>(
      'button[aria-label="No sugar, stayed clean"]',
    )!;
    expect(cleanBtn.getAttribute("aria-pressed")).toBe("true");

    // Tick Percent habit ("Read 20 pages") inside Snap Card -> PUT 100, then re-tap -> DELETE (0%)
    act(() => rows[1].click());
    await flush();
    expect(server.mutations[1]).toEqual({
      method: "PUT",
      path: "/api/entries/h-read/2026-12-08",
      body: { value: 100 },
    });
    expect(midCard.textContent).toContain("Done");

    act(() => rows[1].click());
    await flush();
    expect(server.mutations[2]).toEqual({
      method: "DELETE",
      path: "/api/entries/h-read/2026-12-08",
      body: undefined,
    });
    unmount();
  });

  it("routine footer arrow turns over, rows fold with habit icons, and Current slides to the routine whose time it is (12 Dec)", async () => {
    // 07:30: Morning (07:00–09:00) is under way but already done, so the
    // featured card is Midday; Current is Morning.
    vi.setSystemTime(new Date(2026, 11, 8, 7, 30, 0));
    const server: MockServer = {
      habits: [
        makeHabit({
          id: "h-run",
          name: "Morning run",
          kind: "check",
          icon: "run",
          category_ids: ["r-am"],
          position: 0,
        }),
        makeHabit({
          id: "h-water",
          name: "Drink water",
          kind: "check",
          category_ids: ["r-mid"],
          position: 1,
        }),
      ],
      categories: [
        {
          id: "r-am",
          name: "Morning",
          color: "orange",
          position: 0,
          start_time: "07:00",
          end_time: "09:00",
          icon: "sunrise",
        },
        {
          id: "r-mid",
          name: "Midday",
          color: "aqua",
          position: 1,
          start_time: "13:00",
          end_time: "17:00",
          icon: "sun",
        },
      ],
      entries: new Map([["h-run:2026-12-08", { value: 100, note: "" }]]),
      mutations: [],
      dayRequests: [],
      stats: [],
    };
    const { container, unmount } = mountToday(server);
    await flush();

    const amCard = container.querySelector<HTMLElement>(
      '[data-routine-id="r-am"]',
    )!;
    const fold = amCard.querySelector<HTMLElement>(".hp-sn-fold")!;
    const arrow = amCard.querySelector<HTMLElement>(".hp-sn-ar")!;
    expect(amCard.querySelector(".hp-sn-tg")!.textContent).toBe("Tap to open");
    expect(arrow.classList.contains("is-up")).toBe(false);
    // Folded rows stay out of reach (no focus, hidden from screen readers).
    expect(fold.classList.contains("is-open")).toBe(false);
    expect(fold.hasAttribute("inert")).toBe(true);

    // Current: at 07:30 Morning (07:00-09:00) is the current routine, so the
    // carousel defaults to Morning and Current shows "Current routine, shown".
    const current = () =>
      container.querySelector<HTMLButtonElement>(".hp-sn-cur")!;
    expect(current().getAttribute("aria-label")).toBe("Current routine, shown");
    expect(current().classList.contains("is-here")).toBe(true);

    // Switching to Midday makes Current offer to slide back to Morning.
    const middayDot = container.querySelector<HTMLButtonElement>(
      'button[aria-label="Show Midday"]',
    )!;
    act(() => middayDot.click());
    await flush();
    expect(current().getAttribute("aria-label")).toBe(
      "Show the current routine",
    );
    expect(current().classList.contains("is-here")).toBe(false);

    act(() => current().click());
    await flush();
    expect(current().getAttribute("aria-label")).toBe("Current routine, shown");
    expect(current().classList.contains("is-here")).toBe(true);

    act(() => amCard.querySelector<HTMLButtonElement>(".hp-sn-h")!.click());
    await flush();
    expect(amCard.querySelector(".hp-sn-tg")!.textContent).toBe("Close");
    expect(arrow.classList.contains("is-up")).toBe(true);
    expect(fold.classList.contains("is-open")).toBe(true);
    expect(fold.hasAttribute("inert")).toBe(false);
    // The count stays visible while open, and each row has the habit's icon.
    expect(amCard.querySelector(".hp-sn-cb")!.textContent).toContain(
      "1 of 1 habit",
    );
    const row = amCard.querySelector<HTMLElement>(".hp-sn-hm")!;
    expect(row.querySelector(".hp-sn-hi svg")).not.toBeNull();

    unmount();
  });

  it("clears Avoid on repeated Clean/Slip tap, clears Percent on 0%, updates live streaks, and commits slider once on release", async () => {
    vi.setSystemTime(new Date(2026, 10, 18, 12, 0, 0));
    const server: MockServer = {
      habits: [
        makeHabit({ id: "h-avoid", name: "No sugar", kind: "avoid" }),
        makeHabit({
          id: "h-pct",
          name: "Study",
          kind: "percent",
          position: 1,
        }),
      ],
      categories: [],
      entries: new Map([["h-pct:2026-11-18", { value: 60, note: "" }]]),
      mutations: [],
      dayRequests: [],
      stats: [
        {
          habit_id: "h-avoid",
          current_streak: 4,
          best_streak: 10,
          total_done: 10,
          rate_7: 80,
          rate_30: 80,
          rate_90: 80,
          average_30: 80,
        },
        {
          habit_id: "h-pct",
          current_streak: 7, // includes today at 60% via server isSuccess
          best_streak: 7,
          total_done: 7,
          rate_7: 100,
          rate_30: 100,
          rate_90: 100,
          average_30: 80,
        },
      ],
    };
    const { container, unmount } = mountToday(server);
    await flush();

    const avoidTile = () =>
      container.querySelector<HTMLElement>('[data-habit-id="h-avoid"]')!;
    const pctTile = () =>
      container.querySelector<HTMLElement>('[data-habit-id="h-pct"]')!;
    // Initial mount: no animation classes; Avoid unconfirmed = 4 unlit, Percent 60% = 7 lit (> 0%)
    expect(avoidTile().querySelector(".hp-stk")?.textContent).toContain("4");
    expect(avoidTile().querySelector(".hp-stk.is-lit")).toBeNull();
    expect(avoidTile().querySelector(".hp-stk.is-nu")).toBeNull();
    expect(pctTile().querySelector(".hp-stk")?.textContent).toContain("7");
    expect(pctTile().querySelector(".hp-stk.is-lit")).toBeTruthy();

    // Tap Clean -> PUT 100, moves to Completed section and streak rolls 4 -> 5 lit
    const cleanBtn = () =>
      container.querySelector<HTMLButtonElement>(
        'button[aria-label="No sugar, stayed clean"]',
      )!;
    act(() => cleanBtn().click());
    await flush();
    expect(server.mutations[0]).toEqual({
      method: "PUT",
      path: "/api/entries/h-avoid/2026-11-18",
      body: { value: 100 },
    });
    expect(avoidTile().querySelector(".hp-stk.is-lit")?.textContent).toContain(
      "5",
    );
    expect(
      avoidTile().closest('[data-habit-section="completed"]'),
    ).toBeTruthy();

    // Tap Clean again -> DELETE (clears to unconfirmed, 4 unlit, back in Incomplete)
    act(() => cleanBtn().click());
    await flush();
    expect(server.mutations[1]).toEqual({
      method: "DELETE",
      path: "/api/entries/h-avoid/2026-11-18",
      body: undefined,
    });
    expect(server.entries.has("h-avoid:2026-11-18")).toBe(false);
    expect(
      avoidTile().closest('[data-habit-section="incomplete"]'),
    ).toBeTruthy();

    // Tap Slip -> PUT 0 (streak becomes 0 unlit), then tap Slip again -> DELETE
    const slipBtn = () =>
      container.querySelector<HTMLButtonElement>(
        'button[aria-label="No sugar, slipped"]',
      )!;
    act(() => slipBtn().click());
    await flush();
    expect(server.mutations[2]).toEqual({
      method: "PUT",
      path: "/api/entries/h-avoid/2026-11-18",
      body: { value: 0 },
    });
    expect(avoidTile().querySelector(".hp-stk")?.textContent).toContain("0");
    expect(avoidTile().querySelector(".hp-hcard.is-slip")).toBeTruthy();

    act(() => slipBtn().click());
    await flush();
    expect(server.mutations[3]).toEqual({
      method: "DELETE",
      path: "/api/entries/h-avoid/2026-11-18",
      body: undefined,
    });

    // Drag percentage slider across 10 steps from 60% -> 0% before pointerup
    server.mutations.length = 0;
    const slider = container.querySelector<HTMLInputElement>(
      'input[aria-label="Study progress"]',
    )!;
    act(() => {
      slider.dispatchEvent(
        new PointerEvent("pointerdown", { bubbles: true, clientX: 60 }),
      );
      for (const step of [55, 50, 45, 40, 35, 30, 25, 20, 15, 0]) {
        setRangeValue(slider, step);
      }
    });
    expect(server.mutations).toHaveLength(0);
    // Mid-drag at 0%: flame dims and decrements from 7 -> 6 before release
    expect(pctTile().querySelector(".hp-stk")?.textContent).toContain("6");
    expect(pctTile().querySelector(".hp-stk.is-lit")).toBeNull();

    // Release pointer -> EXACTLY 1 request (DELETE for 0%)
    act(() => {
      slider.dispatchEvent(
        new PointerEvent("pointerup", { bubbles: true, clientX: 0 }),
      );
    });
    await flush();
    expect(server.mutations).toEqual([
      {
        method: "DELETE",
        path: "/api/entries/h-pct/2026-11-18",
        body: undefined,
      },
    ]);
    unmount();
  });

  it("Create FAB menu has exactly Routine and Habit (U1, never Task), closes on Escape/scrim, and opens editors", async () => {
    vi.setSystemTime(new Date(2026, 11, 8, 12, 0, 0));
    const server: MockServer = {
      habits: [makeHabit()],
      categories: [],
      entries: new Map(),
      mutations: [],
      dayRequests: [],
      stats: [],
      journalCountsByDay: new Map([["2026-12-08", 2]]),
    };
    const { container, unmount } = mountToday(server);
    await flush();

    // The centred "Write about today · N" pill shows the day's live count
    const qjBtn = container.querySelector<HTMLButtonElement>(".hp-qj")!;
    expect(qjBtn.textContent).toBe("Write about today · 2");
    expect(qjBtn.getAttribute("aria-label")).toBe(
      "Write about today, 2 entries",
    );

    const fab = container.querySelector<HTMLButtonElement>(
      'button[aria-label="Create new"]',
    )!;
    expect(fab.getAttribute("aria-expanded")).toBe("false");

    // Open Create menu
    act(() => fab.click());
    await flush();
    expect(fab.classList.contains("is-open")).toBe(true);
    const items = Array.from(
      container.querySelectorAll<HTMLButtonElement>(
        '.hp-addm [role="menuitem"]',
      ),
    );
    expect(items).toHaveLength(2);
    expect(items[0].textContent).toContain("Routine");
    expect(items[1].textContent).toContain("Habit");
    expect(container.querySelector(".hp-addm")?.textContent).not.toContain(
      "Task",
    );

    // Escape closes menu
    act(() => {
      window.dispatchEvent(
        new KeyboardEvent("keydown", { key: "Escape", bubbles: true }),
      );
    });
    await flush();
    expect(container.querySelector(".hp-addm")).toBeNull();

    // Re-open and click scrim to close
    act(() => fab.click());
    await flush();
    const scrim = container.querySelector<HTMLElement>(".hp-adds")!;
    act(() => scrim.click());
    await flush();
    expect(container.querySelector(".hp-addm")).toBeNull();

    // Re-open and click Habit -> opens HabitEditorSheet
    act(() => fab.click());
    await flush();
    const habitItem = Array.from(
      container.querySelectorAll<HTMLButtonElement>(
        '.hp-addm [role="menuitem"]',
      ),
    ).find((b) => b.textContent?.includes("Habit"))!;
    act(() => habitItem.click());
    await flush();
    expect(container.querySelector(".hp-addm")).toBeNull();
    expect(document.querySelector('[role="dialog"]')).toBeTruthy();
    unmount();
  });

  it("supports ArrowLeft, ArrowRight, and T shortcuts while ignoring inputs, open sheets, and Create menu", async () => {
    vi.setSystemTime(new Date(2026, 10, 18, 12, 0, 0)); // Wed Nov 18
    const server: MockServer = {
      habits: [makeHabit()],
      categories: [],
      entries: new Map(),
      mutations: [],
      dayRequests: [],
      stats: [],
    };
    const { container, unmount } = mountToday(server);
    await flush();
    expect(selectedDayInWeek(container)).toBe("2026-11-18");

    // ArrowLeft moves to Tuesday Nov 17
    act(() => {
      window.dispatchEvent(
        new KeyboardEvent("keydown", { key: "ArrowLeft", bubbles: true }),
      );
    });
    await flush();
    expect(selectedDayInWeek(container)).toBe("2026-11-17");

    // T returns to Today
    act(() => {
      window.dispatchEvent(
        new KeyboardEvent("keydown", { key: "t", bubbles: true }),
      );
    });
    await flush();
    expect(selectedDayInWeek(container)).toBe("2026-11-18");

    // ArrowLeft while focused inside an <input> is ignored
    const input = document.createElement("input");
    container.appendChild(input);
    input.focus();
    act(() => {
      input.dispatchEvent(
        new KeyboardEvent("keydown", { key: "ArrowLeft", bubbles: true }),
      );
    });
    await flush();
    expect(selectedDayInWeek(container)).toBe("2026-11-18");
    input.remove();

    // ArrowLeft while Create menu is open is ignored
    const fab = container.querySelector<HTMLButtonElement>(
      'button[aria-label="Create new"]',
    )!;
    act(() => fab.click());
    await flush();
    act(() => {
      window.dispatchEvent(
        new KeyboardEvent("keydown", { key: "ArrowLeft", bubbles: true }),
      );
    });
    await flush();
    expect(selectedDayInWeek(container)).toBe("2026-11-18");
    unmount();
  });

  it("opens /?day=2024-06-15 (2+ years ago) on its exact date without clamping", async () => {
    vi.setSystemTime(new Date(2026, 10, 18, 12, 0, 0));
    currentSearch = "day=2024-06-15";
    const server: MockServer = {
      habits: [makeHabit({ start_date: "2024-01-01" })],
      categories: [],
      entries: new Map(),
      mutations: [],
      dayRequests: [],
      stats: [],
    };
    const { container, unmount } = mountToday(server);
    await flush();

    expect(container.querySelector("h1")?.textContent).toBe("Jun.");
    expect(selectedDayInWeek(container)).toBe("2024-06-15");
    expect(server.dayRequests).toContain("2024-06-15");
    unmount();
  });

  it("Edit layout resizes tiles, reorders via keyboard/buttons, and blocks logging & tile navigation", async () => {
    vi.setSystemTime(new Date(2026, 10, 18, 12, 0, 0));
    const server: MockServer = {
      habits: [
        makeHabit({ id: "a", name: "Alpha", kind: "avoid", position: 0 }),
        makeHabit({
          id: "b",
          name: "Bravo",
          kind: "percent",
          tile_size: "wide",
          position: 1,
        }),
        makeHabit({ id: "c", name: "Charlie", kind: "check", position: 2 }),
      ],
      categories: [],
      entries: new Map([["b:2026-11-18", { value: 60, note: "" }]]),
      mutations: [],
      dayRequests: [],
      stats: [],
    };
    const { container, unmount } = mountToday(server);
    await flush();

    const order = () =>
      Array.from(
        container.querySelectorAll<HTMLElement>(".hp-hpi[data-habit-id]"),
      ).map((t) => t.dataset.habitId);
    expect(order()).toEqual(["a", "b", "c"]);

    // Enter Edit layout
    const editBtn = Array.from(container.querySelectorAll("button")).find((b) =>
      b.textContent?.includes("Edit layout"),
    )!;
    act(() => editBtn.click());
    await flush();

    // No hint line pushes the tiles down (as on Android)
    expect(container.textContent).not.toContain("Drag to reorder");
    expect(container.querySelector(".hp-hpg.is-jig")).toBeTruthy();
    // The top button hides in place (nothing moves) and the + button turns
    // into a floating Done.
    expect(editBtn.style.visibility).toBe("hidden");
    expect(editBtn.getAttribute("aria-hidden")).toBe("true");
    expect(
      container.querySelector('button[aria-label="Create new"]'),
    ).toBeNull();
    const floatingDone = container.querySelector<HTMLButtonElement>(
      "button.hp-edit-done",
    )!;
    expect(floatingDone.textContent).toBe("Done");

    // Controls are locked while editing
    const clean = container.querySelector<HTMLButtonElement>(
      'button[aria-label="Alpha, stayed clean"]',
    )!;
    const slider = container.querySelector<HTMLInputElement>(
      'input[aria-label="Bravo progress"]',
    )!;
    expect(clean.disabled).toBe(true);
    expect(slider.disabled).toBe(true);

    // Tapping a tile body opens nothing while editing
    act(() => {
      container
        .querySelector<HTMLElement>('[data-habit-id="a"] .hp-hcard')!
        .click();
    });
    expect(pushSpy).not.toHaveBeenCalled();

    // Resize badge toggles Bravo wide -> compact and persists via PATCH
    const resizeBtn = container.querySelector<HTMLButtonElement>(
      'button[aria-label="Make Bravo compact"]',
    )!;
    act(() => resizeBtn.click());
    await flush();
    expect(server.mutations.at(-1)).toEqual({
      method: "PATCH",
      path: "/api/habits/b",
      body: { tile_size: "compact" },
    });

    // Reorder Alpha later -> POST /api/habits/reorder
    const moveLater = container.querySelector<HTMLButtonElement>(
      'button[aria-label="Move Alpha later"]',
    )!;
    act(() => moveLater.click());
    await flush();
    expect(server.mutations.at(-1)).toEqual({
      method: "POST",
      path: "/api/habits/reorder",
      body: { ids: ["b", "a", "c"] },
    });
    expect(order()).toEqual(["b", "a", "c"]);
    // Zero entry mutations during Edit layout
    expect(
      server.mutations.filter((m) => m.path.startsWith("/api/entries")),
    ).toEqual([]);

    // Done ends Edit layout and brings the + button back
    act(() => floatingDone.click());
    await flush();
    expect(container.querySelector(".hp-hpg.is-jig")).toBeNull();
    expect(container.querySelector("button.hp-edit-done")).toBeNull();
    expect(
      container.querySelector('button[aria-label="Create new"]'),
    ).toBeTruthy();
    expect(editBtn.style.visibility).toBe("");
    unmount();
  });

  it("opens Habit Detail from a tile's body, but not from its tick", async () => {
    vi.setSystemTime(new Date(2026, 10, 18, 12, 0, 0));
    const server: MockServer = {
      habits: [makeHabit({ id: "h-check", name: "Read", kind: "check" })],
      categories: [],
      entries: new Map(),
      mutations: [],
      dayRequests: [],
      stats: [],
    };
    const { container, unmount } = mountToday(server);
    await flush();

    act(() => {
      container
        .querySelector<HTMLButtonElement>(
          'button[aria-label="Read, not done"]',
        )!
        .click();
    });
    await flush();
    expect(pushSpy).not.toHaveBeenCalled();
    expect(server.mutations).toHaveLength(1);

    const card = container.querySelector<HTMLElement>(
      '[data-habit-id="h-check"] .hp-hcard',
    )!;
    act(() => card.click());
    expect(pushSpy).toHaveBeenCalledWith("/habits/h-check?from=today");
    expect(card.querySelector("a")?.getAttribute("href")).toBe(
      "/habits/h-check?from=today",
    );
    unmount();
  });

  it("celebrates exact 100% on ScoreRing only once server confirms, respecting Celebrations OFF & past days", async () => {
    vi.setSystemTime(new Date(2026, 10, 18, 12, 0, 0));
    const vibrateSpy = vi.fn(() => true);
    Object.defineProperty(navigator, "vibrate", {
      value: vibrateSpy,
      configurable: true,
      writable: true,
    });

    let answer!: (v: "ok" | "fail") => void;
    const server: MockServer = {
      habits: [makeHabit({ id: "h1", name: "Read", kind: "check" })],
      categories: [],
      entries: new Map(),
      mutations: [],
      dayRequests: [],
      stats: [],
      gate: new Promise((r) => (answer = r)),
    };

    // 1) Waits for server confirmation before celebrating
    const m1 = mountToday(server);
    await flush();
    act(() => {
      m1.container
        .querySelector<HTMLButtonElement>(
          'button[aria-label="Read, not done"]',
        )!
        .click();
    });
    await flush();
    expect(m1.container.querySelector(".hp-cel")).toBeNull();
    expect(vibrateSpy).not.toHaveBeenCalled();

    await act(async () => {
      answer("ok");
      await Promise.resolve();
    });
    await flush();
    expect(vibrateSpy).toHaveBeenCalledTimes(1);
    expect(m1.container.querySelector(".hp-cel")).toBeTruthy();
    expect(document.querySelector(".hp-toast")?.textContent).toContain(
      "Perfect day",
    );
    act(() => dismissHpToast());
    m1.unmount();

    // 2) Server refusal rolls back and never celebrates
    vibrateSpy.mockClear();
    server.entries.clear();
    server.gate = Promise.resolve("fail");
    const m2 = mountToday(server);
    await flush();
    act(() => {
      m2.container
        .querySelector<HTMLButtonElement>(
          'button[aria-label="Read, not done"]',
        )!
        .click();
    });
    await flush();
    expect(vibrateSpy).not.toHaveBeenCalled();
    expect(m2.container.querySelector(".hp-cel")).toBeNull();
    act(() => dismissHpToast());
    m2.unmount();

    // 3) Celebrations OFF does not vibrate or fire live celebration rings
    vibrateSpy.mockClear();
    server.entries.clear();
    server.gate = undefined;
    setCelebrations(false);
    const m3 = mountToday(server);
    await flush();
    act(() => {
      m3.container
        .querySelector<HTMLButtonElement>(
          'button[aria-label="Read, not done"]',
        )!
        .click();
    });
    await flush();
    expect(vibrateSpy).not.toHaveBeenCalled();
    expect(m3.container.querySelector(".hp-cel__ring.is-live")).toBeNull();
    m3.unmount();
  });

  it("un-ticking a habit with a note offers 6.5s Undo restoring both value and note (D3)", async () => {
    vi.setSystemTime(new Date(2026, 10, 18, 12, 0, 0));
    const server: MockServer = {
      habits: [
        makeHabit({ id: "h-read", name: "Read" }),
        makeHabit({ id: "h-walk", name: "Walk", position: 1 }),
      ],
      categories: [],
      entries: new Map([
        ["h-read:2026-11-18", { value: 100, note: "Chapter 3, slow going" }],
        ["h-walk:2026-11-18", { value: 100, note: "" }],
      ]),
      mutations: [],
      dayRequests: [],
      stats: [],
    };
    const { container, unmount } = mountToday(server);
    await flush();

    // No note -> no Undo toast
    act(() => {
      container
        .querySelector<HTMLButtonElement>('button[aria-label="Walk, done"]')!
        .click();
    });
    await flush();
    expect(document.querySelector(".hp-toast")).toBeNull();

    // With note -> Undo toast stays alive past 6s and restores value + note
    act(() => {
      container
        .querySelector<HTMLButtonElement>('button[aria-label="Read, done"]')!
        .click();
    });
    await flush();
    const toast = document.querySelector(".hp-toast")!;
    expect(toast.textContent).toContain("Cleared Read and its note");

    act(() => {
      vi.advanceTimersByTime(6000);
    });
    const undo = Array.from(
      document.querySelectorAll<HTMLButtonElement>(".hp-toast button"),
    ).find((b) => b.textContent === "Undo")!;
    expect(undo).toBeTruthy();
    act(() => undo.click());
    await flush();

    expect(server.mutations.at(-1)).toEqual({
      method: "PUT",
      path: "/api/entries/h-read/2026-11-18",
      body: { value: 100, note: "Chapter 3, slow going" },
    });
    expect(server.entries.get("h-read:2026-11-18")).toEqual({
      value: 100,
      note: "Chapter 3, slow going",
    });
    unmount();
  });

  it("shows error with Try again on failed load, and calm empty states for rest days and new accounts", async () => {
    vi.setSystemTime(new Date(2026, 10, 18, 12, 0, 0)); // Wednesday
    const server: MockServer = {
      habits: [
        makeHabit({
          id: "sat",
          name: "Hike",
          schedule: [{ start: "2024-01-01", weekdays: 0b0100000 }],
        }),
      ],
      categories: [],
      entries: new Map(),
      mutations: [],
      dayRequests: [],
      stats: [],
      failDays: true,
    };
    const mErr = mountToday(server);
    await flush();
    expect(
      mErr.container.querySelector('[role="alert"]')?.textContent,
    ).toContain("Try again");
    expect(mErr.container.textContent).not.toContain("Rest day");
    mErr.unmount();

    const mRest = mountToday({ ...server, failDays: false });
    await flush();
    expect(mRest.container.textContent).toContain(
      "Rest day — nothing scheduled",
    );
    // Centred, no box: Create habit and Write about today side by side, and
    // no second Write pill below.
    const restEmpty = mRest.container.querySelector(".hp-today-empty")!;
    expect(
      Array.from(restEmpty.querySelectorAll("button")).map(
        (b) => b.textContent,
      ),
    ).toEqual(["Create habit", "Write about today"]);
    expect(mRest.container.querySelector(".hp-a-qj")).toBeNull();
    mRest.unmount();

    const mNew = mountToday({ ...server, failDays: false, habits: [] });
    await flush();
    expect(mNew.container.textContent).toContain(
      "No habits yet — add your first habit",
    );
    mNew.unmount();
  });

  it("ignores diagonal swipes on the week strip and suppresses child click after horizontal swipe", async () => {
    vi.setSystemTime(new Date(2026, 10, 18, 12, 0, 0)); // Wed Nov 18
    const server: MockServer = {
      habits: [makeHabit()],
      categories: [],
      entries: new Map(),
      mutations: [],
      dayRequests: [],
      stats: [],
    };
    const { container, unmount } = mountToday(server);
    await flush();

    const weekGroup = container.querySelector<HTMLDivElement>(".hp-week")!;
    // Diagonal scroll must not change week
    act(() => {
      weekGroup.dispatchEvent(
        new PointerEvent("pointerdown", {
          bubbles: true,
          clientX: 100,
          clientY: 100,
        }),
      );
      weekGroup.dispatchEvent(
        new PointerEvent("pointerup", {
          bubbles: true,
          clientX: 160,
          clientY: 150,
        }),
      );
    });
    await flush();
    expect(selectedDayInWeek(container)).toBe("2026-11-18");

    // Clean horizontal swipe right goes to previous week (Sun Nov 15) and suppresses child click
    const monBtn = container.querySelector<HTMLButtonElement>(
      'button[data-day="2026-11-16"]',
    )!;
    act(() => {
      monBtn.dispatchEvent(
        new PointerEvent("pointerdown", {
          bubbles: true,
          clientX: 100,
          clientY: 100,
        }),
      );
      monBtn.dispatchEvent(
        new PointerEvent("pointerup", {
          bubbles: true,
          clientX: 180,
          clientY: 105,
        }),
      );
      monBtn.click();
    });
    await flush();
    expect(selectedDayInWeek(container)).toBe("2026-11-15");
    unmount();
  });

  it("splits Today into a not-done part and a Completed part (also in Edit layout, not on Future days) and supports hold-to-edit-layout", async () => {
    vi.setSystemTime(new Date(2026, 10, 18, 14, 0, 0)); // Wed Nov 18, 2:00 PM
    const server: MockServer = {
      habits: [
        makeHabit({ id: "h1", name: "Read", kind: "check", position: 0 }),
        makeHabit({ id: "h2", name: "Study", kind: "percent", position: 1 }),
        makeHabit({ id: "h3", name: "Stretch", kind: "check", position: 2 }),
      ],
      categories: [
        {
          id: "r1",
          name: "Morning",
          color: "orange",
          position: 0,
          start_time: "07:00",
          end_time: "09:00",
          icon: "sunrise",
        },
        {
          id: "r2",
          name: "Afternoon",
          color: "aqua",
          position: 1,
          start_time: "13:00",
          end_time: "17:00",
          icon: "sun",
        },
      ],
      entries: new Map([
        ["h1:2026-11-18", { value: 100, note: "" }],
        ["h2:2026-11-18", { value: 45, note: "" }],
      ]),
      mutations: [],
      dayRequests: [],
      stats: [],
    };
    server.habits[0].category_ids = ["r1"];
    server.habits[1].category_ids = ["r2"];
    server.habits[2].category_ids = ["r2"];

    const { container, unmount } = mountToday(server);
    await flush();

    // Routine carousel defaults to Afternoon (currentIndex = 1, not index 0), and Morning is shaded done
    const dots = container.querySelectorAll<HTMLButtonElement>(".hp-sn-dot");
    expect(dots[0].getAttribute("aria-selected")).toBe("false");
    expect(dots[1].getAttribute("aria-selected")).toBe("true");
    const morningCard = container.querySelector<HTMLElement>(
      '[data-routine-id="r1"]',
    )!;
    expect(morningCard.classList.contains("is-full")).toBe(true);
    expect(morningCard.querySelector(".hp-sn-st--done")).toBeTruthy();

    // The not-done part (Study 45%, Stretch 0%) has no heading; the
    // Completed part (Read 100%) has a heading with no count (G2).
    const incSec = () =>
      container.querySelector<HTMLElement>('[data-habit-section="incomplete"]');
    const compSec = () =>
      container.querySelector<HTMLElement>('[data-habit-section="completed"]');
    const idsIn = (el: HTMLElement | null) =>
      Array.from(el?.querySelectorAll<HTMLElement>(".hp-hpi") ?? []).map(
        (t) => t.dataset.habitId,
      );
    expect(container.textContent).not.toContain("Incomplete");
    expect(incSec()?.querySelector(".hp-hsec-hd")).toBeNull();
    expect(idsIn(incSec())).toEqual(["h2", "h3"]);
    expect(compSec()?.querySelector(".hp-hsec-hd")?.textContent).toBe(
      "Completed",
    );
    expect(idsIn(compSec())).toEqual(["h1"]);

    // Holding a slider or tick button does NOT enter Edit layout
    const slider = container.querySelector<HTMLInputElement>(
      'input[aria-label="Study progress"]',
    )!;
    act(() => {
      slider.dispatchEvent(
        new PointerEvent("pointerdown", {
          bubbles: true,
          pointerId: 1,
          clientX: 40,
          clientY: 40,
        }),
      );
      vi.advanceTimersByTime(500);
      window.dispatchEvent(
        new PointerEvent("pointerup", { bubbles: true, pointerId: 1 }),
      );
    });
    expect(container.querySelector(".hp-hpg.is-jig")).toBeNull();

    // Holding a tile body for 420ms enters Edit layout, keeps the two parts apart, and suppresses tile open
    const tileCard = container.querySelector<HTMLElement>(
      '[data-habit-id="h3"] .hp-hcard',
    )!;
    act(() => {
      tileCard.dispatchEvent(
        new PointerEvent("pointerdown", {
          bubbles: true,
          pointerId: 2,
          clientX: 60,
          clientY: 60,
        }),
      );
      vi.advanceTimersByTime(450);
      window.dispatchEvent(
        new PointerEvent("pointerup", { bubbles: true, pointerId: 2 }),
      );
      tileCard.click();
    });
    await flush();
    expect(container.querySelector(".hp-hpg.is-jig")).toBeTruthy();
    expect(idsIn(incSec())).toEqual(["h2", "h3"]);
    expect(idsIn(compSec())).toEqual(["h1"]);
    expect(pushSpy).not.toHaveBeenCalled();

    // Step moves stay inside a part: Stretch is last of the not-done part,
    // Read is alone in the done part, and Study moves past Stretch only.
    const moveBtn = (label: string) =>
      container.querySelector<HTMLButtonElement>(
        `button[aria-label="${label}"]`,
      )!;
    expect(moveBtn("Move Stretch later").getAttribute("aria-disabled")).toBe(
      "true",
    );
    expect(moveBtn("Move Study earlier").getAttribute("aria-disabled")).toBe(
      "true",
    );
    expect(moveBtn("Move Read earlier").getAttribute("aria-disabled")).toBe(
      "true",
    );
    expect(moveBtn("Move Read later").getAttribute("aria-disabled")).toBe(
      "true",
    );
    act(() => moveBtn("Move Study later").click());
    await flush();
    expect(server.mutations.at(-1)).toEqual({
      method: "POST",
      path: "/api/habits/reorder",
      body: { ids: ["h1", "h3", "h2"] },
    });
    expect(idsIn(incSec())).toEqual(["h3", "h2"]);
    expect(idsIn(compSec())).toEqual(["h1"]);

    // Future preview also shows unsplit grid
    const doneBtn = Array.from(container.querySelectorAll("button")).find((b) =>
      b.textContent?.includes("Done"),
    )!;
    act(() => doneBtn.click());
    await flush();
    const futureBtn = container.querySelector<HTMLButtonElement>(
      'button[data-day="2026-11-20"]',
    )!;
    act(() => futureBtn.click());
    await flush();
    expect(incSec()).toBeNull();
    expect(compSec()).toBeNull();
    unmount();
  });

  it("folds the Completed part from its heading and remembers it in this browser", async () => {
    vi.setSystemTime(new Date(2026, 10, 18, 12, 0, 0));
    const server: MockServer = {
      habits: [
        makeHabit({ id: "h1", name: "Read", kind: "check", position: 0 }),
        makeHabit({ id: "h2", name: "Walk", kind: "check", position: 1 }),
      ],
      categories: [],
      entries: new Map([["h1:2026-11-18", { value: 100, note: "" }]]),
      mutations: [],
      dayRequests: [],
      stats: [],
    };
    const first = mountToday(server);
    await flush();
    const heading = () =>
      first.container.querySelector<HTMLButtonElement>(".hp-hsec-hd__btn")!;
    const body = () =>
      first.container.querySelector<HTMLElement>(".hp-hsec-body")!;
    expect(heading().getAttribute("aria-expanded")).toBe("true");
    expect(body().classList.contains("is-folded")).toBe(false);

    act(() => heading().click());
    await flush();
    expect(heading().getAttribute("aria-expanded")).toBe("false");
    expect(body().classList.contains("is-folded")).toBe(true);
    expect(body().hasAttribute("inert")).toBe(true);
    expect(window.localStorage.getItem("hp-today-completed-folded")).toBe("on");
    // Folding saves nothing on the server
    expect(server.mutations).toEqual([]);
    first.unmount();

    // A fresh visit starts folded; opening it forgets the choice
    const second = mountToday(server);
    await flush();
    const heading2 =
      second.container.querySelector<HTMLButtonElement>(".hp-hsec-hd__btn")!;
    expect(heading2.getAttribute("aria-expanded")).toBe("false");
    act(() => heading2.click());
    await flush();
    expect(heading2.getAttribute("aria-expanded")).toBe("true");
    expect(window.localStorage.getItem("hp-today-completed-folded")).toBeNull();
    second.unmount();
  });

  it("restores untapped completed habits to their exact original index in Incomplete", async () => {
    vi.setSystemTime(new Date(2026, 10, 18, 12, 0, 0));
    const server: MockServer = {
      habits: [
        makeHabit({ id: "h1", name: "First", kind: "check", position: 0 }),
        makeHabit({ id: "h2", name: "Second", kind: "check", position: 1 }),
        makeHabit({ id: "h3", name: "Third", kind: "check", position: 2 }),
      ],
      categories: [],
      entries: new Map(),
      mutations: [],
      dayRequests: [],
      stats: [],
    };
    const { container, unmount } = mountToday(server);
    await flush();

    const incompleteIds = () =>
      Array.from(
        container.querySelectorAll<HTMLElement>(
          '[data-habit-section="incomplete"] .hp-hpi',
        ),
      ).map((el) => el.dataset.habitId);
    const completedIds = () =>
      Array.from(
        container.querySelectorAll<HTMLElement>(
          '[data-habit-section="completed"] .hp-hpi',
        ),
      ).map((el) => el.dataset.habitId);

    expect(incompleteIds()).toEqual(["h1", "h2", "h3"]);
    expect(completedIds()).toEqual([]);

    // Complete top habit (h1)
    const tick1 = container.querySelector<HTMLButtonElement>(
      'button[aria-label="First, not done"]',
    )!;
    act(() => tick1.click());
    await flush();
    expect(incompleteIds()).toEqual(["h2", "h3"]);
    expect(completedIds()).toEqual(["h1"]);

    // Untap h1 -> returns to index 0 (top), never at the bottom
    const untick1 = container.querySelector<HTMLButtonElement>(
      'button[aria-label="First, done"]',
    )!;
    act(() => untick1.click());
    await flush();
    expect(incompleteIds()).toEqual(["h1", "h2", "h3"]);
    expect(completedIds()).toEqual([]);

    unmount();
  });
});
