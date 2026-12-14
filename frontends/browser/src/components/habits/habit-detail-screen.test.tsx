// @vitest-environment happy-dom

import { act } from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  all,
  button,
  click,
  flush,
  installServer,
  makeHabit,
  maybe,
  mount,
  newServer,
  one,
  setWidth,
  type,
} from "@/lib/testing/habits-server";
import { HabitDetailScreen } from "./habit-detail-screen";

let mockHabitId = "h1";
const push = vi.fn();
vi.mock("next/navigation", () => ({
  useRouter: () => ({ push, replace: vi.fn(), prefetch: vi.fn() }),
  useSearchParams: () => new URLSearchParams(""),
  useParams: () => ({ id: mockHabitId }),
  usePathname: () => `/habits/${mockHabitId}`,
}));

function dayCell(date: number): HTMLElement {
  const cell = all('[role="gridcell"]').find(
    (c) =>
      c.textContent === String(date) &&
      c.getAttribute("aria-disabled") !== "true",
  );
  if (!cell) throw new Error(`No day ${date} on the calendar`);
  return cell;
}

describe("Habit page notes (Prompt 08, D3)", () => {
  beforeEach(() => {
    mockHabitId = "h1";
    document.title = "Habit · Habits Pen";
    vi.useFakeTimers();
    vi.setSystemTime(new Date(2026, 10, 18, 12, 0, 0));
    setWidth(390);
    push.mockClear();
  });

  afterEach(() => {
    vi.clearAllTimers();
    vi.useRealTimers();
    vi.unstubAllGlobals();
    document.body.innerHTML = "";
  });

  it("adds a note to a logged day, and a tapped note picks its day here instead of leaving for Today", async () => {
    const server = newServer({
      habits: [makeHabit()],
      entries: [
        { habit_id: "h1", day: "2026-11-16", value: 100, note: "" },
        { habit_id: "h1", day: "2026-11-10", value: 100, note: "Felt great" },
        { habit_id: "h1", day: "2026-10-28", value: 100, note: "Rainy day" },
      ],
    });
    installServer(server);
    const page = mount(<HabitDetailScreen />);
    await flush();
    await act(async () => {
      vi.advanceTimersByTime(1000);
      await Promise.resolve();
    });

    // A logged day without a note: "Add note".
    await click(dayCell(16));
    expect(one("[data-note-edit]").textContent).toBe("Add note");
    await click(one("[data-note-edit]"));
    await type(
      one<HTMLTextAreaElement>("[data-note-editor] textarea"),
      "Walked after lunch",
    );
    await click(button("Save note"));
    expect(server.calls).toEqual([
      {
        method: "PUT",
        path: "/api/entries/h1/2026-11-16",
        body: { value: 100, note: "Walked after lunch" },
      },
    ]);
    await flush();
    const notes = one('section[aria-label="Notes"]');
    expect(notes.textContent).toContain("Walked after lunch");
    expect(one("[data-note-edit]").textContent).toBe("Edit note");

    // Tapping last month's note shows that day on this calendar.
    await click(one('[data-note-day="2026-10-28"]'));
    expect(
      one('section[aria-label="Habit history by month"] h2').textContent,
    ).toBe("October 2026");
    expect(dayCell(28).getAttribute("aria-selected")).toBe("true");
    expect(one("[data-picked-note]").textContent).toBe("“Rainy day”");
    expect(one("[data-note-edit]").textContent).toBe("Edit note");
    expect(push).not.toHaveBeenCalled();
    // The old dead end (a link to Today, where notes don't show) is gone.
    expect(notes.querySelector('a[href^="/?day="], a[href="/"]')).toBeNull();
    page.unmount();
  });

  it("edits and clears a note; an unlogged day offers no note box", async () => {
    const server = newServer({
      habits: [makeHabit()],
      entries: [
        { habit_id: "h1", day: "2026-11-10", value: 100, note: "Felt great" },
      ],
    });
    installServer(server);
    const page = mount(<HabitDetailScreen />);
    await flush();
    await act(async () => {
      vi.advanceTimersByTime(1000);
      await Promise.resolve();
    });

    await click(dayCell(12)); // due, not logged
    expect(maybe("[data-note-edit]")).toBeNull();

    await click(one('[data-note-day="2026-11-10"]'));
    await click(one("[data-note-edit]"));
    const box = one<HTMLTextAreaElement>("[data-note-editor] textarea");
    expect(box.value).toBe("Felt great");
    await type(box, "");
    await click(button("Save note"));
    expect(server.calls.at(-1)).toEqual({
      method: "PUT",
      path: "/api/entries/h1/2026-11-10",
      body: { value: 100, note: "" },
    });
    await flush();
    expect(one('section[aria-label="Notes"]').textContent).toContain(
      "No notes yet",
    );
    page.unmount();
  });

  it("an archived habit's page offers Restore and, through Edit, Delete", async () => {
    const server = newServer({
      habits: [makeHabit({ archived_on: "2026-11-05" })],
    });
    installServer(server);
    const page = mount(<HabitDetailScreen />);
    await flush();
    await act(async () => {
      vi.advanceTimersByTime(1000);
      await Promise.resolve();
    });

    expect(button("Restore")).toBeTruthy();
    await click(button("Edit"));
    await click(button("Delete habit"));
    expect(
      maybe('[role="alertdialog"][aria-label="Delete Drink water?"]'),
    ).not.toBeNull();
    page.unmount();
  });
});

describe("Prompt 09 Habit Detail percentage honesty & binary calendar legend", () => {
  beforeEach(() => {
    mockHabitId = "h1";
    document.title = "Habit · Habits Pen";
    vi.useFakeTimers();
    vi.setSystemTime(new Date(2026, 10, 20, 12, 0, 0)); // 20 Nov 2026
    setWidth(390);
    push.mockClear();
  });

  afterEach(() => {
    vi.clearAllTimers();
    vi.useRealTimers();
    vi.unstubAllGlobals();
    document.body.innerHTML = "";
  });

  it("shows 30-day average (10%, not 100%), Days with progress, and distinct 0% vs 10% shades for percent habits", async () => {
    const entries = Array.from({ length: 10 }, (_, i) => ({
      habit_id: "h1",
      day: `2026-11-${String(10 + i).padStart(2, "0")}`,
      value: 10,
      note: "",
    }));
    const server = newServer({
      habits: [
        makeHabit({
          id: "h1",
          name: "Read pages",
          kind: "percent",
          start_date: "2026-11-08",
          schedule: [{ start: "2026-11-08", weekdays: 127 }],
        }),
      ],
      entries,
    });
    // Also respond with realistic backend average_30=10, rate_30=100 for stats
    installServer(server);
    const origFetch = globalThis.fetch;
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
        const url = new URL(String(input), "http://localhost");
        if (url.pathname === "/api/stats/habits") {
          return new Response(
            JSON.stringify([
              {
                habit_id: "h1",
                current_streak: 10,
                best_streak: 10,
                rate_7: 100,
                rate_30: 100,
                rate_90: 100,
                average_30: 10,
                total_done: 10,
              },
            ]),
            { status: 200, headers: { "content-type": "application/json" } },
          );
        }
        return origFetch(input, init);
      }),
    );

    const page = mount(<HabitDetailScreen />);
    await flush();
    await act(async () => {
      vi.advanceTimersByTime(1000);
      await Promise.resolve();
    });

    const text = document.body.textContent ?? "";
    expect(text).toContain("30-day average");
    expect(text).toContain("30-day average10%");
    expect(text).toContain("Days with progress");
    expect(text).toContain("Logged all time");
    expect(text).toContain("Last 30 days10%");
    expect(text).not.toContain("30-day average100%");
    expect(text).not.toContain("Last 30 days100%");
    expect(maybe('[data-calendar-legend="percent"]')).not.toBeNull();

    // Nov 9 is missed (0%), Nov 10 is logged (10%): distinct shades!
    const missedBg = dayCell(9).style.background;
    const lowProgressBg = dayCell(10).style.background;
    expect(missedBg).not.toBe(lowProgressBg);
    page.unmount();
  });

  it("renders a crisp 2-state legend (Done / Missed / Not due) on binary check habit calendars", async () => {
    const server = newServer({
      habits: [
        makeHabit({ id: "h1", kind: "check", start_date: "2026-11-01" }),
      ],
      entries: [{ habit_id: "h1", day: "2026-11-18", value: 100, note: "" }],
    });
    installServer(server);
    const page = mount(<HabitDetailScreen />);
    await flush();
    await act(async () => {
      vi.advanceTimersByTime(1000);
      await Promise.resolve();
    });

    const legend = one('[data-calendar-legend="binary"]');
    expect(legend.textContent).toContain("Done");
    expect(legend.textContent).toContain("Missed");
    expect(legend.textContent).toContain("Not due");
    expect(legend.textContent).not.toContain("100%");
    expect(maybe('[data-calendar-legend="percent"]')).toBeNull();
    page.unmount();
  });

  it("updates document.title to <habit.name> · Habits Pen and distinguishes non-UUID vs deleted habit", async () => {
    const server = newServer({
      habits: [makeHabit({ id: "h1", name: "Morning run" })],
      entries: [],
    });
    installServer(server);
    const page = mount(<HabitDetailScreen />);
    await flush();
    await act(async () => {
      vi.advanceTimersByTime(1000);
      await Promise.resolve();
    });
    expect(document.title).toBe("Morning run · Habits Pen");
    page.unmount();

    // Non-UUID URL -> "Habit not found." without querying /entries
    mockHabitId = "not-a-uuid";
    const bad = mount(<HabitDetailScreen />);
    await flush();
    expect(document.body.textContent).toContain("Habit not found.");
    expect(document.body.textContent).not.toContain("This habit was deleted.");
    bad.unmount();

    // Valid missing UUID -> "This habit was deleted."
    mockHabitId = "11111111-1111-4111-8111-111111111111";
    const missing = mount(<HabitDetailScreen />);
    await flush();
    expect(document.body.textContent).toContain("This habit was deleted.");
    missing.unmount();
  });

  it("shows Back to tiles by default and renders cleanly across all 4 data-themes", async () => {
    const server = newServer({
      habits: [makeHabit({ id: "h1", name: "Morning run" })],
      entries: [{ habit_id: "h1", day: "2026-11-18", value: 100, note: "" }],
    });
    installServer(server);
    for (const theme of ["light", "dark", "black", "glass"] as const) {
      document.documentElement.dataset.theme = theme;
      const page = mount(<HabitDetailScreen />);
      await flush();
      const back = one('a[aria-label="Back to tiles"]');
      expect(back.textContent).toContain("Tiles");
      expect(dayCell(18).style.background).toBe("var(--hp-cal-s5)");
      expect(dayCell(18).style.color).toBe("var(--hp-cal-t5)");
      page.unmount();
    }
    delete document.documentElement.dataset.theme;
  });
});
