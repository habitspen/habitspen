// A stand-in server and page for the Habits screen and habit page tests
// (real components, real TanStack Query, real fetch calls answered here).

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, type ReactNode } from "react";
import { createRoot, type Root } from "react-dom/client";
import { vi } from "vitest";
import { HpToaster } from "@/components/hp";
import type { Category, DayView, Entry, Habit, Journal } from "@/lib/api";
import { isScheduled } from "@/lib/habits";

// React 19 requires this flag for act() in non-Jest environments.
(globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;

export function makeHabit(overrides: Partial<Habit> = {}): Habit {
  return {
    id: "h1",
    category_id: null,
    category_ids: [],
    name: "Drink water",
    description: "",
    kind: "check",
    weight: 2,
    schedule: [{ start: "2026-10-01", weekdays: 127 }],
    reminder_time: null,
    color: "aqua",
    icon: "water",
    tile_size: "compact",
    position: 0,
    start_date: "2026-10-01",
    archived_on: null,
    ...overrides,
  };
}

export function makeRoutine(overrides: Partial<Category> = {}): Category {
  return {
    id: "r1",
    name: "Evening",
    color: "yellow",
    position: 0,
    start_time: "19:00",
    weekdays: 127,
    sound: "chime",
    vibration: "pulse",
    ...overrides,
  };
}

export interface TestServer {
  habits: Habit[];
  categories: Category[];
  entries: Entry[];
  journals?: Journal[];
  calls: { method: string; path: string; body?: unknown }[];
  /** GET /api/habits answers 500. */
  failHabits?: boolean;
  /** Writes wait for this before answering. */
  gate?: Promise<void>;
}

export function newServer(parts: Partial<TestServer> = {}): TestServer {
  return { habits: [], categories: [], entries: [], calls: [], ...parts };
}

export function installServer(server: TestServer) {
  const json = (body: unknown, status = 200) =>
    new Response(JSON.stringify(body), {
      status,
      headers: { "content-type": "application/json" },
    });
  const byPosition = () =>
    [...server.habits].sort((a, b) => a.position - b.position);
  vi.stubGlobal(
    "fetch",
    vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = new URL(String(input), "http://localhost");
      const method = (init?.method ?? "GET").toUpperCase();
      const path = url.pathname;
      const body = init?.body ? JSON.parse(String(init.body)) : undefined;
      if (method !== "GET") {
        server.calls.push({ method, path, body });
        if (server.gate) await server.gate;
      }
      if (path === "/api/journals" && method === "GET") {
        return json(
          server.journals ?? [
            {
              id: "j-main",
              name: "Journal",
              color: "orange",
              is_main: true,
              position: 0,
              updated_at: 0,
            },
          ],
        );
      }
      if (path === "/api/habits" && method === "GET") {
        if (server.failHabits) {
          return json({ detail: "Could not load your habits." }, 500);
        }
        return json(byPosition());
      }
      if (path === "/api/habits" && method === "POST") {
        const created: Habit = {
          ...body,
          id: `h-${server.habits.length + 1}`,
          category_id: body.category_id ?? null,
          category_ids: body.category_ids ?? [],
          schedule: [{ start: body.start_date, weekdays: body.weekdays }],
          position: server.habits.length,
          archived_on: null,
        };
        server.habits.push(created);
        return json(created, 201);
      }
      if (path === "/api/habits/reorder" && method === "POST") {
        (body.ids as string[]).forEach((id, i) => {
          const h = server.habits.find((x) => x.id === id);
          if (h) h.position = i;
        });
        return new Response(null, { status: 204 });
      }
      const habitEntries = /^\/api\/habits\/([^/]+)\/entries$/.exec(path);
      if (habitEntries && method === "GET") {
        return json(
          server.entries
            .filter((e) => e.habit_id === habitEntries[1])
            .sort((a, b) => b.day.localeCompare(a.day)),
        );
      }
      const habit = /^\/api\/habits\/([^/]+)$/.exec(path);
      if (habit && method === "PATCH") {
        const h = server.habits.find((x) => x.id === habit[1])!;
        Object.assign(h, body);
        return json(h);
      }
      if (habit && method === "DELETE") {
        server.habits = server.habits.filter((x) => x.id !== habit[1]);
        return new Response(null, { status: 204 });
      }
      if (path === "/api/categories" && method === "GET") {
        return json(server.categories);
      }
      if (path === "/api/categories" && method === "POST") {
        const created: Category = {
          id: `r-${server.categories.length + 1}`,
          name: body.name,
          color: body.color ?? "gray",
          position: server.categories.length,
          start_time: body.start_time ?? null,
          end_time: body.end_time ?? null,
          icon: body.icon ?? "",
          weekdays: body.weekdays ?? 127,
          sound: body.sound ?? "chime",
          vibration: body.vibration ?? "pulse",
        };
        server.categories.push(created);
        return json(created, 201);
      }
      const category = /^\/api\/categories\/([^/]+)$/.exec(path);
      if (category && method === "PATCH") {
        const c = server.categories.find((x) => x.id === category[1])!;
        const rest = { ...body };
        delete rest.habit_ids;
        Object.assign(c, rest);
        return json(c);
      }
      const dayMatch = /^\/api\/days\/(\d{4}-\d{2}-\d{2})$/.exec(path);
      if (dayMatch && method === "GET") {
        const day = dayMatch[1];
        const items = byPosition()
          .filter((h) => !h.archived_on && isScheduled(h, day))
          .map((habit) => ({
            habit,
            entry:
              server.entries.find(
                (e) => e.habit_id === habit.id && e.day === day,
              ) ?? null,
          }));
        const view: DayView = {
          day,
          score: null,
          due: items.length,
          done: 0,
          complete: 0,
          logged: items.filter((it) => it.entry !== null).length,
          is_perfect: false,
          note: "",
          items,
        };
        return json(view);
      }
      if (path === "/api/stats/habits") return json([]);
      if (path === "/api/stats/scores") return json([]);
      const entry = /^\/api\/entries\/([^/]+)\/(\d{4}-\d{2}-\d{2})$/.exec(path);
      if (entry && method === "PUT") {
        const [, habitId, day] = entry;
        const old = server.entries.find(
          (e) => e.habit_id === habitId && e.day === day,
        );
        const next: Entry = {
          habit_id: habitId,
          day,
          value: body.value,
          note: body.note ?? old?.note ?? "",
        };
        server.entries = server.entries.filter((e) => e !== old);
        server.entries.push(next);
        return json(next);
      }
      if (entry && method === "DELETE") {
        const [, habitId, day] = entry;
        server.entries = server.entries.filter(
          (e) => !(e.habit_id === habitId && e.day === day),
        );
        return new Response(null, { status: 204 });
      }
      return json({ detail: "Not found" }, 404);
    }),
  );
}

/** Pretends the window is [width] px wide (the app's breakpoints read matchMedia). */
export function setWidth(width: number) {
  vi.stubGlobal("matchMedia", (query: string) => {
    const minWidth = /min-width:\s*(\d+)px/.exec(query);
    return {
      matches: minWidth ? width >= Number(minWidth[1]) : false,
      media: query,
      addEventListener() {},
      removeEventListener() {},
      addListener() {},
      removeListener() {},
    };
  });
}

export async function flush(rounds = 10) {
  for (let i = 0; i < rounds; i++) {
    await act(async () => {
      vi.advanceTimersByTime(0);
      await Promise.resolve();
    });
  }
}

export function mount(node: ReactNode) {
  const client = new QueryClient({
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
      <QueryClientProvider client={client}>
        {node}
        <HpToaster />
      </QueryClientProvider>,
    );
  });
  return {
    container,
    unmount: () => {
      act(() => root.unmount());
      client.clear();
      container.remove();
    },
  };
}

/** Visible elements only: a closed Sheet stays in the page, aria-hidden. */
function visible(el: Element): boolean {
  return !el.closest('[aria-hidden="true"], [inert]');
}

export function all<T extends Element = HTMLElement>(selector: string): T[] {
  return Array.from(document.querySelectorAll<T>(selector)).filter(visible);
}

export function one<T extends Element = HTMLElement>(selector: string): T {
  const found = all<T>(selector);
  if (found.length === 0)
    throw new Error(`Nothing visible matches ${selector}`);
  return found[0];
}

export function maybe<T extends Element = HTMLElement>(
  selector: string,
): T | null {
  return all<T>(selector)[0] ?? null;
}

/** The visible button whose text is exactly [text]. */
export function button(text: string): HTMLButtonElement {
  const found = all<HTMLButtonElement>("button").find(
    (b) => b.textContent?.trim() === text,
  );
  if (!found) throw new Error(`No visible button "${text}"`);
  return found;
}

export function labelled<T extends Element = HTMLElement>(label: string): T {
  return one<T>(`[aria-label="${label}"]`);
}

export async function click(el: Element) {
  act(() => {
    (el as HTMLElement).click();
  });
  await flush();
}

/** Types into an input or textarea the way React sees it. */
export async function type(
  el: HTMLInputElement | HTMLTextAreaElement,
  value: string,
) {
  const proto =
    el instanceof HTMLTextAreaElement
      ? HTMLTextAreaElement.prototype
      : HTMLInputElement.prototype;
  act(() => {
    Object.getOwnPropertyDescriptor(proto, "value")!.set!.call(el, value);
    el.dispatchEvent(new Event("input", { bubbles: true }));
  });
  await flush();
}

export async function press(key: string) {
  act(() => {
    document.dispatchEvent(
      new KeyboardEvent("keydown", { key, bubbles: true, cancelable: true }),
    );
  });
  await flush();
}

export function text(): string {
  return all("body > *")
    .map((el) => el.textContent ?? "")
    .join(" ");
}
