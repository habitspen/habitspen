// @vitest-environment happy-dom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, type ReactNode } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, describe, expect, it, vi } from "vitest";
import { HabitJournalCard } from "@/components/habits/habit-detail-screen";
import { HpToaster } from "@/components/hp";
import {
  JournalScreen,
  QuietEntryRow,
} from "@/components/journal/journal-screen";
import { MoodJournalCard } from "@/components/stats/stats-screen";
import type { Journal, JournalEntry, MoodStats } from "@/lib/api";
import { toDayString } from "@/lib/dates";

(globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;

const cleanups: (() => void)[] = [];

function mount(node: ReactNode) {
  const container = document.createElement("div");
  document.body.appendChild(container);
  let root!: Root;
  act(() => {
    root = createRoot(container);
    root.render(node);
  });
  const unmount = () => {
    act(() => {
      root.unmount();
    });
    container.remove();
  };
  cleanups.push(unmount);
  return {
    container,
    rerender: (next: ReactNode) =>
      act(() => {
        root.render(next);
      }),
  };
}

afterEach(() => {
  while (cleanups.length > 0) cleanups.pop()?.();
  vi.useRealTimers();
  vi.unstubAllGlobals();
  window.history.replaceState(null, "", "/");
  document.body.innerHTML = "";
});

const todayStr = toDayString(new Date());

const baseEntry: JournalEntry = {
  id: "entry-1",
  day: todayStr,
  entry_at: new Date(2026, 11, 8, 9, 54).getTime(),
  title: "",
  body: "**Focused** morning session\n- Deep work",
  mood: "good",
  tags: ["work"],
  habit_id: null,
  category_id: null,
  prompt_text: "",
  source_label: "",
  updated_at: new Date(2026, 11, 8, 9, 54).getTime(),
};

describe("QuietEntryRow", () => {
  it("renders titled vs untitled entries and AI source dot + label", () => {
    const { container, rerender } = mount(
      <QuietEntryRow
        entry={{
          ...baseEntry,
          title: "River run",
          body: "Strong #morning run",
          tags: ["morning"],
          source_label: "Claude",
        }}
        habit={null}
        category={null}
        onOpen={vi.fn()}
      />,
    );
    expect(container.querySelector(".hp-qe__title")?.textContent).toBe(
      "River run",
    );
    expect(container.querySelector(".hp-qe__tx")?.className).toContain(
      "is-sub",
    );
    expect(container.querySelector(".hp-ai-dot")).not.toBeNull();
    expect(container.textContent).toContain("Claude");
    expect(container.textContent).toContain("9:54");

    rerender(
      <QuietEntryRow
        entry={{
          ...baseEntry,
          title: "",
          prompt_text: "What stood out?",
          source_label: "",
        }}
        habit={null}
        category={null}
        onOpen={vi.fn()}
      />,
    );
    expect(container.querySelector(".hp-qe__title")).toBeNull();
    expect(container.querySelector(".hp-qe__tx")?.className).not.toContain(
      "is-sub",
    );
    expect(container.textContent).toContain("What stood out?");
    expect(container.querySelector(".hp-ai-dot")).toBeNull();
  });
});

describe("HabitJournalCard", () => {
  it("renders linked journal entries and Write entry button separate from check-in notes", () => {
    const onWrite = vi.fn();
    const { container } = mount(
      <HabitJournalCard
        entries={[{ ...baseEntry, source_label: "Claude" }]}
        today="2026-12-03"
        accent="#1D4ED8"
        onWrite={onWrite}
      />,
    );
    expect(container.textContent).toContain("Journal entries");
    expect(container.textContent).toContain("Added via Claude");
    expect(container.textContent).toContain("Focused morning session");

    const btn = Array.from(container.querySelectorAll("button")).find((b) =>
      b.textContent?.includes("Write entry"),
    )!;
    act(() => {
      btn.click();
    });
    expect(onWrite).toHaveBeenCalledTimes(1);
  });
});

describe("MoodJournalCard", () => {
  it("renders empty state when no moods are logged", () => {
    const empty: MoodStats = {
      days: 30,
      total_entries: 0,
      mood_counts: {},
      by_mood: [],
    };
    const { container } = mount(<MoodJournalCard stats={empty} range={30} />);
    expect(container.textContent).toContain(
      "No moods logged in the last 30 days yet.",
    );
  });

  it("renders populated mood rows and toggles accessible table view", () => {
    const populated: MoodStats = {
      days: 30,
      total_entries: 3,
      mood_counts: { great: 2, okay: 1 },
      by_mood: [
        { mood: "great", entry_count: 2, days_count: 2, average_score: 92.5 },
        { mood: "okay", entry_count: 1, days_count: 1, average_score: 65.0 },
      ],
    };
    const { container } = mount(
      <MoodJournalCard stats={populated} range={30} />,
    );
    expect(container.textContent).toContain("2 entries");
    expect(container.textContent).toContain("93% avg score (2 days)");

    const toggle = Array.from(container.querySelectorAll("button")).find((b) =>
      b.textContent?.includes("Show as table"),
    )!;
    act(() => {
      toggle.click();
    });
    expect(container.querySelector("table")).not.toBeNull();
    expect(container.textContent).toContain("93%");
    expect(container.textContent).toContain("65%");
  });
});

describe("Quiet JournalScreen flows", () => {
  const mainJournal: Journal = {
    id: "j-main",
    name: "Journal",
    color: "orange",
    is_main: true,
    position: 0,
    updated_at: 0,
  };
  const workJournal: Journal = {
    id: "j-work",
    name: "Work",
    color: "blue",
    is_main: false,
    position: 1,
    updated_at: 0,
  };

  function mountScreen(node: ReactNode) {
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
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
    cleanups.push(() => {
      act(() => root.unmount());
      client.clear();
      container.remove();
    });
    return container;
  }

  async function flush() {
    for (let i = 0; i < 6; i++) {
      await act(async () => {
        await new Promise((r) => setTimeout(r, 0));
      });
    }
  }

  function makeFetchMock(options: {
    entries: JournalEntry[];
    onPost?: (body: Record<string, unknown>) => Response | void;
    onPatch?: (body: Record<string, unknown>) => void;
    onDeleteEntry?: (id: string) => void;
    onDeleteJournal?: (id: string) => void;
  }) {
    const json = (data: unknown, status = 200) =>
      new Response(JSON.stringify(data), {
        status,
        headers: { "content-type": "application/json" },
      });

    return vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = new URL(String(input), "http://localhost");
      const method = (init?.method ?? "GET").toUpperCase();
      const body = init?.body ? JSON.parse(String(init.body)) : undefined;

      if (url.pathname === "/api/journals" && method === "GET") {
        return json([mainJournal, workJournal]);
      }
      if (url.pathname === "/api/journals/j-work" && method === "GET") {
        return json({ ...workJournal, entry_count: 42 });
      }
      if (url.pathname === "/api/journals/j-work" && method === "DELETE") {
        options.onDeleteJournal?.("j-work");
        return json({ deleted_entries: 42 });
      }
      if (url.pathname === "/api/journal" && method === "GET") {
        const jid = url.searchParams.get("journal_id");
        const q = (url.searchParams.get("q") ?? "").trim().toLowerCase();
        const tag = url.searchParams.get("tag");
        let items = jid
          ? options.entries.filter((e) => e.journal_id === jid)
          : [...options.entries];
        if (tag) items = items.filter((e) => e.tags.includes(tag));
        if (q) {
          items = items.filter(
            (e) =>
              (e.title ?? "").toLowerCase().includes(q) ||
              e.body.toLowerCase().includes(q) ||
              e.prompt_text.toLowerCase().includes(q) ||
              e.tags.some((t) => t.includes(q.replace(/^#/, ""))),
          );
        }
        return json({
          items,
          total: items.length,
          has_more: false,
          tags: [...new Set(options.entries.flatMap((e) => e.tags))],
        });
      }
      if (url.pathname === "/api/journal" && method === "POST") {
        const custom = options.onPost?.(body);
        if (custom) return custom;
        const created: JournalEntry = {
          ...baseEntry,
          id: `e-${options.entries.length + 1}`,
          day: body.day,
          title: body.title ?? "",
          body: body.body,
          mood: body.mood ?? null,
          tags: body.tags ?? [],
          journal_id: body.journal_id ?? "j-main",
          prompt_text: body.prompt_text ?? "",
        };
        options.entries.push(created);
        return json(created, 201);
      }
      if (url.pathname.startsWith("/api/journal/") && method === "PATCH") {
        const id = url.pathname.split("/").pop()!;
        options.onPatch?.(body);
        const idx = options.entries.findIndex((e) => e.id === id);
        if (idx >= 0) {
          options.entries[idx] = { ...options.entries[idx], ...body };
          return json(options.entries[idx]);
        }
        return json({}, 404);
      }
      if (url.pathname.startsWith("/api/journal/") && method === "DELETE") {
        const id = url.pathname.split("/").pop()!;
        options.onDeleteEntry?.(id);
        const idx = options.entries.findIndex((e) => e.id === id);
        if (idx >= 0) options.entries.splice(idx, 1);
        return json({ ok: true });
      }
      if (url.pathname === "/api/journal/prompts") return json([]);
      if (url.pathname === "/api/habits") return json([]);
      if (url.pathname === "/api/categories") return json([]);
      if (url.pathname === "/api/stats/scores") return json([]);
      return json({});
    });
  }

  it("supports Journals sheet switching, main-journal protection, delete count confirm, and moving entries", async () => {
    const entries: JournalEntry[] = [
      {
        ...baseEntry,
        id: "e1",
        journal_id: "j-main",
        title: "Morning note",
        body: "Started #focus",
        tags: ["focus"],
      },
    ];
    const patchCalls: Record<string, unknown>[] = [];
    const deleteJournalCalls: string[] = [];

    vi.stubGlobal(
      "fetch",
      makeFetchMock({
        entries,
        onPatch: (b) => patchCalls.push(b),
        onDeleteJournal: (id) => deleteJournalCalls.push(id),
      }),
    );

    const container = mountScreen(<JournalScreen />);
    await flush();

    // Open Journals sheet via "Journal." title button
    const titleBtn = container.querySelector(".hp-jt") as HTMLButtonElement;
    expect(titleBtn.textContent).toContain("Journal.");
    await act(async () => {
      titleBtn.click();
    });
    await flush();

    const journalsDialog = document.querySelector(
      '[role="dialog"][aria-label="Journals"]',
    )!;
    expect(journalsDialog.textContent).toContain("All journals");
    expect(journalsDialog.textContent).toContain("Work");
    expect(journalsDialog.textContent).toContain("New journal");

    // Edit main journal -> shows main journal note, no Delete journal button
    const editMainBtn = journalsDialog.querySelector(
      '[aria-label="Edit Journal"]',
    ) as HTMLButtonElement;
    await act(async () => {
      editMainBtn.click();
    });
    await flush();
    const editMainDialog = document.querySelector(
      '[role="dialog"][aria-label="Edit journal"]',
    )!;
    expect(editMainDialog.textContent).toContain(
      "Your main journal can be renamed but not deleted.",
    );
    expect(editMainDialog.textContent).not.toContain("Delete journal");
    const cancelMainBtn = Array.from(
      editMainDialog.querySelectorAll("button"),
    ).find((b) => b.textContent?.trim() === "Cancel")!;
    await act(async () => {
      cancelMainBtn.click();
    });
    await flush();

    // Tap entry row -> Entry Sheet -> Edit -> move journal to Work
    const entryRow = container.querySelector(".hp-qe") as HTMLButtonElement;
    await act(async () => {
      entryRow.click();
    });
    await flush();
    const entrySheet = document.querySelector(
      '[role="dialog"][aria-label="Journal entry"]',
    )!;
    const editEntryBtn = entrySheet.querySelector(
      '[aria-label="Edit entry"]',
    ) as HTMLButtonElement;
    await act(async () => {
      editEntryBtn.click();
    });
    await flush();

    const composerDialog = document.querySelector(
      '[role="dialog"][aria-label="Edit journal entry"]',
    )!;
    const journalPill = composerDialog.querySelector(
      '[aria-label="Journal: Journal"]',
    ) as HTMLButtonElement;
    await act(async () => {
      journalPill.click();
    });
    const workOpt = Array.from(
      composerDialog
        .querySelector('[aria-label="Journal picker"]')!
        .querySelectorAll("button"),
    ).find((b) => b.textContent?.trim() === "Work")!;
    await act(async () => {
      workOpt.click();
    });
    const saveBtn = composerDialog.querySelector(
      ".hp-fw__save",
    ) as HTMLButtonElement;
    await act(async () => {
      saveBtn.click();
    });
    await flush();
    expect(patchCalls[0]).toMatchObject({ journal_id: "j-work" });

    // Re-open Journals sheet -> Edit Work -> Delete -> confirms "Delete 'Work' and its 42 entries?"
    await act(async () => {
      titleBtn.click();
    });
    await flush();
    const editWorkBtn = document.querySelector(
      '[role="dialog"][aria-label="Journals"] [aria-label="Edit Work"]',
    ) as HTMLButtonElement;
    await act(async () => {
      editWorkBtn.click();
    });
    await flush();
    const delWorkBtn = Array.from(
      document.querySelectorAll('[role="dialog"] button'),
    ).find(
      (b) => b.textContent?.trim() === "Delete journal",
    ) as HTMLButtonElement;
    await act(async () => {
      delWorkBtn.click();
    });
    await flush();
    const confirmDialog = document.querySelector('[role="alertdialog"]')!;
    expect(confirmDialog.textContent).toContain(
      "Delete 'Work' and its 42 entries?",
    );
    const confirmDelBtn = Array.from(
      confirmDialog.querySelectorAll("button"),
    ).find(
      (b) => b.textContent?.trim() === "Delete journal",
    ) as HTMLButtonElement;
    await act(async () => {
      confirmDelBtn.click();
    });
    await flush();
    expect(deleteJournalCalls).toEqual(["j-work"]);
  });

  it("extracts inline #tags and preserves legacy tags on edit", async () => {
    const entries: JournalEntry[] = [
      {
        ...baseEntry,
        id: "e1",
        journal_id: "j-main",
        body: "First note",
        tags: ["legacy"],
      },
    ];
    const postCalls: Record<string, unknown>[] = [];
    const patchCalls: Record<string, unknown>[] = [];

    vi.stubGlobal(
      "fetch",
      makeFetchMock({
        entries,
        onPost: (b) => {
          postCalls.push(b);
          return undefined;
        },
        onPatch: (b) => patchCalls.push(b),
      }),
    );

    const container = mountScreen(<JournalScreen />);
    await flush();

    // Open Focus Writer via mobile pen FAB
    const fab = container.querySelector(".hp-j-fab") as HTMLButtonElement;
    await act(async () => {
      fab.click();
    });
    await flush();

    const composer = document.querySelector(
      '[role="dialog"][aria-label="New journal entry"]',
    )!;
    expect(composer.textContent).not.toContain("1 of 3 today");

    // Empty body -> shows "Write something first" toast
    const addBtn = composer.querySelector(".hp-fw__save") as HTMLButtonElement;
    await act(async () => {
      addBtn.click();
    });
    expect(document.body.textContent).toContain("Write something first");

    // Fill Title + Body with inline #tags
    const titleInput = composer.querySelector(
      "#" + composer.querySelector("input")!.id,
    ) as HTMLInputElement;
    const bodyInput = composer.querySelector("textarea") as HTMLTextAreaElement;
    const setVal = (
      el: HTMLInputElement | HTMLTextAreaElement,
      val: string,
    ) => {
      const proto =
        el instanceof HTMLTextAreaElement
          ? HTMLTextAreaElement.prototype
          : HTMLInputElement.prototype;
      const setter = Object.getOwnPropertyDescriptor(proto, "value")!.set!;
      setter.call(el, val);
      el.dispatchEvent(new Event("input", { bubbles: true }));
    };

    await act(async () => {
      setVal(titleInput, "Evening wrap");
      setVal(bodyInput, "Wrapped up #DeepWork and #Run");
    });
    await act(async () => {
      addBtn.click();
    });
    await flush();

    expect(postCalls[0]).toMatchObject({
      title: "Evening wrap",
      body: "Wrapped up #DeepWork and #Run",
      tags: ["deepwork", "run"],
    });
    expect(document.body.textContent).toContain("Entry saved");

    // Edit legacy entry e1 -> preserves legacy tag alongside new inline #tag
    const rows = container.querySelectorAll(".hp-qe");
    const legacyRow = Array.from(rows).find((r) =>
      r.textContent?.includes("First note"),
    ) as HTMLButtonElement;
    await act(async () => {
      legacyRow.click();
    });
    await flush();
    await act(async () => {
      (
        document.querySelector(
          '[role="dialog"][aria-label="Journal entry"] [aria-label="Edit entry"]',
        ) as HTMLButtonElement
      ).click();
    });
    await flush();
    const editComposer = document.querySelector(
      '[role="dialog"][aria-label="Edit journal entry"]',
    )!;
    const editBody = editComposer.querySelector("textarea")!;
    await act(async () => {
      setVal(editBody, "First note #fresh");
    });
    await act(async () => {
      (editComposer.querySelector(".hp-fw__save") as HTMLButtonElement).click();
    });
    await flush();
    expect(patchCalls[0]).toMatchObject({
      tags: ["fresh", "legacy"],
    });
  });

  it("supports instant Delete + Undo without deleting on server when undone, and commits on timeout", async () => {
    vi.useFakeTimers();
    const entries: JournalEntry[] = [
      {
        ...baseEntry,
        id: "e1",
        journal_id: "j-main",
        title: "Keep or delete",
        body: "Body #work",
        tags: ["work"],
      },
    ];
    const deleteCalls: string[] = [];

    vi.stubGlobal(
      "fetch",
      makeFetchMock({
        entries,
        onDeleteEntry: (id) => deleteCalls.push(id),
      }),
    );

    const container = mountScreen(<JournalScreen />);
    await act(async () => {
      await vi.advanceTimersByTimeAsync(50);
    });

    // Open entry sheet and tap Delete -> closes sheet & hides entry, NO DELETE yet
    await act(async () => {
      (container.querySelector(".hp-qe") as HTMLButtonElement).click();
    });
    await act(async () => {
      await vi.advanceTimersByTimeAsync(20);
    });
    const delBtn = document.querySelector(
      '[role="dialog"][aria-label="Journal entry"] [aria-label="Delete entry"]',
    ) as HTMLButtonElement;
    await act(async () => {
      delBtn.click();
    });
    expect(container.querySelectorAll(".hp-qe")).toHaveLength(0);
    expect(document.body.textContent).toContain("Entry deleted");
    expect(deleteCalls).toEqual([]);

    // Click Undo -> restores entry cleanly with 0 DELETE calls
    const undoBtn = document.querySelector(
      ".hp-toast__undo",
    ) as HTMLButtonElement;
    await act(async () => {
      undoBtn.click();
    });
    expect(container.querySelectorAll(".hp-qe")).toHaveLength(1);
    expect(deleteCalls).toEqual([]);

    // Delete again and let 4.5s toast expire -> commits server DELETE
    await act(async () => {
      (container.querySelector(".hp-qe") as HTMLButtonElement).click();
    });
    await act(async () => {
      await vi.advanceTimersByTimeAsync(20);
    });
    await act(async () => {
      (
        document.querySelector(
          '[role="dialog"][aria-label="Journal entry"] [aria-label="Delete entry"]',
        ) as HTMLButtonElement
      ).click();
    });
    expect(deleteCalls).toEqual([]);

    await act(async () => {
      await vi.advanceTimersByTimeAsync(4600);
    });
    expect(deleteCalls).toEqual(["e1"]);
  });

  it("filters by tapping inline #tag, Search bar, and honours ?compose=1&day=...", async () => {
    window.history.replaceState(null, "", "/journal?compose=1&day=2026-12-07");
    const entries: JournalEntry[] = [
      {
        ...baseEntry,
        id: "e1",
        journal_id: "j-main",
        title: "Alpha title",
        body: "Running #cardio",
        tags: ["cardio"],
      },
      {
        ...baseEntry,
        id: "e2",
        journal_id: "j-main",
        title: "Beta title",
        body: "Reading book",
        tags: [],
      },
    ];

    vi.stubGlobal("fetch", makeFetchMock({ entries }));
    const container = mountScreen(<JournalScreen />);
    await flush();

    // ?compose=1 opened Focus Writer for 2026-12-07
    const composer = document.querySelector(
      '[role="dialog"][aria-label="New journal entry"]',
    )!;
    expect(composer.getAttribute("aria-hidden")).toBeNull();
    await act(async () => {
      (composer.querySelector(".hp-j-sh__lnk") as HTMLButtonElement).click();
    });
    await flush();

    // Tap Alpha entry -> tap inline #cardio -> filters list & closes sheet
    const alphaRow = Array.from(container.querySelectorAll(".hp-qe")).find(
      (r) => r.textContent?.includes("Alpha title"),
    ) as HTMLButtonElement;
    await act(async () => {
      alphaRow.click();
    });
    await flush();
    const inlineTagBtn = document.querySelector(
      '[role="dialog"][aria-label="Journal entry"] .hp-md__tag--btn',
    ) as HTMLButtonElement;
    await act(async () => {
      inlineTagBtn.click();
    });
    await flush();
    expect(container.querySelectorAll(".hp-qe")).toHaveLength(1);
    expect(container.querySelector(".hp-j-fl")?.textContent).toContain(
      "#cardio",
    );

    // Clear chip
    await act(async () => {
      (container.querySelector(".hp-j-fl button") as HTMLButtonElement).click();
    });
    await flush();
    expect(container.querySelectorAll(".hp-qe")).toHaveLength(2);

    // Open Search bar and match by title
    const searchBtn = container.querySelector(
      '[aria-label="Search"]',
    ) as HTMLButtonElement;
    await act(async () => {
      searchBtn.click();
    });
    const searchInput = container.querySelector(
      "#hp-journal-search",
    ) as HTMLInputElement;
    await act(async () => {
      const setter = Object.getOwnPropertyDescriptor(
        HTMLInputElement.prototype,
        "value",
      )!.set!;
      setter.call(searchInput, "Beta");
      searchInput.dispatchEvent(new Event("input", { bubbles: true }));
    });
    await flush();
    expect(container.querySelectorAll(".hp-qe")).toHaveLength(1);
    expect(container.textContent).toContain("Beta title");
  });

  it("shows single right-side jump button only when > 20 entries exist and flips cleanly between top and bottom", async () => {
    const makeEntries = (n: number): JournalEntry[] =>
      Array.from({ length: n }, (_, i) => ({
        ...baseEntry,
        id: `e-${i + 1}`,
        journal_id: "j-main",
        body: `Entry number ${i + 1}`,
        entry_at: new Date(2026, 11, 8, 9, 0).getTime() - i * 60_000,
      }));

    // Simulate a tall scrollable document
    let currentY = 0;
    const scrollToSpy = vi.fn((arg: ScrollToOptions | number) => {
      if (
        typeof arg === "object" &&
        arg !== null &&
        typeof arg.top === "number"
      ) {
        currentY = arg.top;
      }
    });
    vi.stubGlobal("scrollTo", scrollToSpy);
    Object.defineProperty(window, "innerHeight", {
      value: 800,
      configurable: true,
    });
    Object.defineProperty(window, "scrollY", {
      get: () => currentY,
      configurable: true,
    });
    Object.defineProperty(document.documentElement, "scrollHeight", {
      value: 3200,
      configurable: true,
    });

    // 20 entries: jump button stays hidden
    vi.stubGlobal("fetch", makeFetchMock({ entries: makeEntries(20) }));
    const c20 = mountScreen(<JournalScreen />);
    await flush();
    expect(c20.querySelector(".hp-j-jump")).toBeNull();

    // 21 entries: single right-side jump button appears pointing down ("Scroll to bottom")
    vi.stubGlobal("fetch", makeFetchMock({ entries: makeEntries(21) }));
    const c21 = mountScreen(<JournalScreen />);
    await flush();
    await act(async () => {
      await new Promise((r) => setTimeout(r, 20));
    });
    const jumpBtn = () => c21.querySelector<HTMLButtonElement>(".hp-j-jump");
    expect(jumpBtn()).not.toBeNull();
    expect(jumpBtn()!.getAttribute("aria-label")).toBe("Scroll to bottom");
    expect(c21.querySelectorAll(".hp-j-jump")).toHaveLength(1);

    // Click -> smoothly scrolls to bottom and flips to "Scroll to top"
    await act(async () => {
      jumpBtn()!.click();
    });
    expect(scrollToSpy).toHaveBeenCalledWith(
      expect.objectContaining({ top: 2400 }),
    );
    expect(jumpBtn()!.getAttribute("aria-label")).toBe("Scroll to top");
    expect(
      jumpBtn()!.querySelector(".hp-j-jump__ic")?.classList.contains("is-up"),
    ).toBe(true);

    // Click again -> scrolls back to top (0) and flips back to "Scroll to bottom"
    await act(async () => {
      jumpBtn()!.click();
    });
    expect(scrollToSpy).toHaveBeenLastCalledWith(
      expect.objectContaining({ top: 0 }),
    );
    expect(jumpBtn()!.getAttribute("aria-label")).toBe("Scroll to bottom");
  });
});
