// @vitest-environment happy-dom

import { act } from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { HABIT_ICON_GROUPS } from "@/lib/hp-days";
import { dismissHpToast } from "@/lib/hp-toast";
import {
  all,
  button,
  click,
  flush,
  installServer,
  labelled,
  makeHabit,
  makeRoutine,
  maybe,
  mount,
  newServer,
  one,
  press,
  setWidth,
  text,
  type,
} from "@/lib/testing/habits-server";
import { HabitsScreen } from "./habits-screen";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn(), replace: vi.fn(), prefetch: vi.fn() }),
  useSearchParams: () => new URLSearchParams(""),
  usePathname: () => "/habits",
}));

/** Opens the editor of the habit or routine whose row label starts "Edit <name>". */
function row(name: string): HTMLElement {
  const found = all<HTMLElement>("[aria-label]").find((el) =>
    el.getAttribute("aria-label")!.startsWith(`Edit ${name}`),
  );
  if (!found) throw new Error(`No row for ${name}`);
  return found;
}

/** Unfolds the open editor's "More options" (collapsed by default). */
async function openMore() {
  const fold = one<HTMLButtonElement>("[data-more-options]");
  if (fold.getAttribute("aria-expanded") !== "true") await click(fold);
}

function saveButton(): HTMLButtonElement {
  const head = one(".hp-editor__head");
  return Array.from(head.querySelectorAll("button")).at(-1)!;
}

function discardDialog(): HTMLElement | null {
  return maybe('[role="alertdialog"][aria-label="Discard unsaved changes?"]');
}

describe("Habits screen and editors (Prompt 08)", () => {
  beforeEach(() => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date(2026, 10, 18, 12, 0, 0));
    setWidth(390);
  });

  afterEach(() => {
    act(() => dismissHpToast());
    vi.clearAllTimers();
    vi.useRealTimers();
    vi.unstubAllGlobals();
    document.body.innerHTML = "";
  });

  it("shows, edits and clears a habit's description", async () => {
    const server = newServer({
      habits: [makeHabit({ description: "Keep a bottle on the desk" })],
    });
    installServer(server);
    const page = mount(<HabitsScreen />);
    await flush();

    await click(row("Drink water"));
    // Description sits under "More options": folded away, its summary says
    // there's a note.
    expect(maybe("#habit-description")).toBeNull();
    const fold = one("[data-more-options]");
    expect(fold.getAttribute("aria-expanded")).toBe("false");
    expect(fold.textContent).toBe(
      "More optionsMedium importance · no routine · no reminder · note",
    );
    await openMore();
    expect(fold.textContent).toBe("Fewer options");
    const box = one<HTMLInputElement>("#habit-description");
    expect(box.value).toBe("Keep a bottle on the desk");
    expect(box.placeholder).toBe("A short cue or goal (optional)");
    await type(box, "");
    expect(saveButton().getAttribute("aria-disabled")).toBe("false");
    await click(saveButton());

    expect(server.calls).toEqual([
      { method: "PATCH", path: "/api/habits/h1", body: { description: "" } },
    ]);
    expect(server.habits[0].description).toBe("");
    page.unmount();
  });

  it("asks before throwing away edits: Cancel, Escape, the backdrop; Keep editing keeps them", async () => {
    const server = newServer({ habits: [makeHabit()] });
    installServer(server);
    const page = mount(<HabitsScreen />);
    await flush();

    await click(row("Drink water"));
    const name = one<HTMLInputElement>("#habit-name");
    await type(name, "Drink more water");

    await click(button("Cancel"));
    expect(discardDialog()).not.toBeNull();
    await click(button("Keep editing"));
    expect(discardDialog()).toBeNull();
    expect(one<HTMLInputElement>("#habit-name").value).toBe("Drink more water");
    expect(document.querySelector(".hp-modal.is-open")).not.toBeNull();

    await press("Escape");
    expect(discardDialog()).not.toBeNull();
    // Escape in the question answers it (Keep editing), not the sheet.
    await press("Escape");
    expect(discardDialog()).toBeNull();
    expect(document.querySelector(".hp-modal.is-open")).not.toBeNull();

    await click(one(".hp-modal__backdrop"));
    expect(discardDialog()).not.toBeNull();
    await click(button("Discard"));
    expect(document.querySelector(".hp-modal.is-open")).toBeNull();
    expect(server.calls).toEqual([]);

    // Nothing edited: Cancel closes straight away.
    await click(row("Drink water"));
    await click(button("Cancel"));
    expect(discardDialog()).toBeNull();
    expect(document.querySelector(".hp-modal.is-open")).toBeNull();
    page.unmount();
  });

  it("on a computer, switching to another habit with unsaved edits asks first", async () => {
    setWidth(1280);
    const server = newServer({
      habits: [
        makeHabit({ id: "a", name: "Alpha", position: 0 }),
        makeHabit({ id: "b", name: "Bravo", position: 1 }),
      ],
    });
    installServer(server);
    const page = mount(<HabitsScreen />);
    await flush();

    await click(row("Alpha"));
    await type(one<HTMLInputElement>("#habit-name"), "Alpha one");
    await click(row("Bravo"));
    expect(discardDialog()).not.toBeNull();
    await click(button("Keep editing"));
    expect(one<HTMLInputElement>("#habit-name").value).toBe("Alpha one");

    await click(row("Bravo"));
    await click(button("Discard"));
    expect(one<HTMLInputElement>("#habit-name").value).toBe("Bravo");
    expect(server.calls).toEqual([]);
    page.unmount();
  });

  it("offers 81 icons in groups and 9 colours as 5 + 4, and a legacy automatic icon never reads as an edit", async () => {
    const server = newServer({
      habits: [makeHabit({ icon: "", color: "aqua", kind: "check" })],
    });
    installServer(server);
    const page = mount(<HabitsScreen />);
    await flush();

    await click(row("Drink water"));
    // Group chips over one grid: the open group is the one holding the
    // picked icon, and the picked icon's name shows beside the label.
    const tabs = all('[role="tablist"][aria-label="Icon groups"] [role="tab"]');
    expect(tabs.map((t) => t.textContent)).toEqual(
      HABIT_ICON_GROUPS.map((g) => g.name),
    );
    const openTab = () =>
      tabs.find((t) => t.getAttribute("aria-selected") === "true")!;
    expect(openTab().textContent).toBe(
      HABIT_ICON_GROUPS.find((g) => g.icons.some((c) => c.name === "water"))!
        .name,
    );
    expect(one("[data-icon-picked]").textContent).toBe("Water");
    const icons = one('[role="radiogroup"][aria-label="Icon"]');
    expect(icons.classList.contains("hp-iconpick")).toBe(true);
    // Every group, one at a time: 81 icons in all, each with its name in a
    // bubble (shown on hover and focus) and real role-based SVG shapes.
    let count = 0;
    for (const [g, tab] of tabs.entries()) {
      await click(tab);
      expect(openTab()).toBe(tab);
      const radios = all(
        '[role="radiogroup"][aria-label="Icon"] [role="radio"]',
      );
      expect(radios.map((r) => r.getAttribute("aria-label"))).toEqual(
        HABIT_ICON_GROUPS[g].icons.map((c) => c.label),
      );
      for (const r of radios) {
        expect(r.querySelector(".hp-iconpick__tip")!.textContent).toBe(
          r.getAttribute("aria-label"),
        );
        const shapes = r.querySelectorAll("svg path, svg rect, svg circle");
        expect(shapes.length).toBeGreaterThan(0);
      }
      count += radios.length;
    }
    expect(count).toBe(81);
    // The group holding the pick keeps a dot while another group is open.
    expect(
      Array.from(document.querySelectorAll(".hp-iconpick__dot")).map(
        (d) => d.parentElement!.textContent,
      ),
    ).toEqual([
      HABIT_ICON_GROUPS.find((g) => g.icons.some((c) => c.name === "water"))!
        .name,
    ]);
    await click(
      tabs.find(
        (t) =>
          t.textContent ===
          HABIT_ICON_GROUPS.find((g) =>
            g.icons.some((c) => c.name === "water"),
          )!.name,
      )!,
    );
    const colourRows = all(
      '[role="radiogroup"][aria-label="Colour"] .hp-swatches__row',
    );
    expect(colourRows.map((r) => r.children.length)).toEqual([5, 4]);

    // The automatic icon (aqua tick-off: Water) shows as picked; tapping it
    // again is not an unsaved change.
    const water = one('[aria-label="Icon"] [aria-label="Water"]');
    expect(water.getAttribute("aria-checked")).toBe("true");
    await click(water);
    expect(saveButton().getAttribute("aria-disabled")).toBe("true");
    await click(button("Cancel"));
    expect(discardDialog()).toBeNull();
    page.unmount();
  });

  it("says Avoid habits need confirming each day", async () => {
    installServer(newServer());
    const page = mount(<HabitsScreen />);
    await flush();
    await click(button("New habit"));
    const avoid = all('[aria-label="Type"] button').find(
      (b) => b.textContent === "Avoid",
    )!;
    await click(avoid);
    expect(text()).toContain("Mark each day clean or slipped.");
    expect(text()).not.toContain("Counts as clean unless you log a slip.");
    page.unmount();
  });

  it("routine editor: time under Start time, None vibration saved, muted hides Sound and Vibration", async () => {
    const server = newServer({
      habits: [makeHabit({ category_ids: ["r1"], category_id: "r1" })],
      categories: [makeRoutine()],
    });
    installServer(server);
    const page = mount(<HabitsScreen initialTab="routines" />);
    await flush();
    expect(one("h1").textContent).toBe("Tiles.");

    await click(row("Evening"));
    // One time stepper, right under the Start time switch, with its cue.
    expect(all('[aria-label="15 minutes earlier"]')).toHaveLength(1);
    expect(one("[data-routine-time]").textContent).toContain(
      "Tap time for exact minute",
    );
    expect(one("[data-routine-preview]").querySelector("button")).toBeNull();
    // End time, Rings on, Sound and Vibration sit under "More options".
    expect(maybe('[role="radiogroup"][aria-label="Sound"]')).toBeNull();
    expect(one("[data-more-options]").textContent).toBe(
      "More optionsEvery day · Chime · Pulse",
    );
    await openMore();
    expect(text()).toContain("Sound and vibration play on the Android app.");

    await click(labelled("None, Sound only"));
    expect(one("[data-routine-preview]").textContent).toContain(
      "Chime · No vibration",
    );
    await click(saveButton());
    expect(server.calls.at(-1)).toEqual({
      method: "PATCH",
      path: "/api/categories/r1",
      body: { vibration: "none" },
    });
    expect(server.categories[0].vibration).toBe("none");

    // Reopened: None is still picked. Unpick every "Rings on" day.
    await click(row("Evening"));
    await openMore();
    expect(labelled("None, Sound only").getAttribute("aria-checked")).toBe(
      "true",
    );
    expect(maybe('[role="radiogroup"][aria-label="Sound"]')).not.toBeNull();
    for (const day of [
      "Monday",
      "Tuesday",
      "Wednesday",
      "Thursday",
      "Friday",
      "Saturday",
      "Sunday",
    ]) {
      await click(labelled(day));
    }
    expect(maybe('[role="radiogroup"][aria-label="Sound"]')).toBeNull();
    expect(maybe('[role="radiogroup"][aria-label="Vibration"]')).toBeNull();
    expect(text()).toContain("No days picked · it won’t ring.");
    await click(labelled("Monday"));
    expect(maybe('[role="radiogroup"][aria-label="Sound"]')).not.toBeNull();
    page.unmount();
  });

  it("a ringing routine with no habits says it won't ring", async () => {
    const server = newServer({
      habits: [makeHabit({ category_ids: ["r1"], category_id: "r1" })],
      categories: [
        makeRoutine(),
        makeRoutine({ id: "r2", name: "Lunch", start_time: "13:00" }),
      ],
    });
    installServer(server);
    const page = mount(<HabitsScreen initialTab="routines" />);
    await flush();
    // In day order: Lunch (1 PM, no habits) before Evening (7 PM).
    const lines = all("[data-ring-line]").map((el) => el.textContent);
    expect(lines).toEqual(["Won’t ring without habits", "rings every day"]);

    await click(row("Lunch"));
    expect(one("[data-ring-needs-habit]").textContent).toBe(
      "Pick a habit for this routine to ring.",
    );
    page.unmount();
  });

  it("stops a sound preview when the phone sheet closes", async () => {
    const stopped: number[] = [];
    let made = 0;
    class FakeAudioContext {
      state = "running";
      currentTime = 0;
      destination = {};
      resume() {
        return Promise.resolve();
      }
      createOscillator() {
        const id = made++;
        return {
          frequency: { value: 0 },
          connect() {},
          start() {},
          // stop(when) schedules a note's end; stop() cuts it off now.
          stop(when?: number) {
            if (when === undefined) stopped.push(id);
          },
        };
      }
      createGain() {
        return {
          gain: { setValueAtTime() {}, exponentialRampToValueAtTime() {} },
          connect() {},
        };
      }
    }
    vi.stubGlobal("AudioContext", FakeAudioContext);
    const server = newServer({
      habits: [makeHabit({ category_ids: ["r1"], category_id: "r1" })],
      categories: [makeRoutine({ sound: "sunrise" })],
    });
    installServer(server);
    const page = mount(<HabitsScreen initialTab="routines" />);
    await flush();

    await click(row("Evening"));
    await openMore();
    await click(labelled("Play Sunrise"));
    expect(made).toBe(4);
    expect(stopped).toEqual([]);
    // Folding "More options" away stops it too.
    await click(one("[data-more-options]"));
    expect(stopped.sort()).toEqual([0, 1, 2, 3]);
    await openMore();
    await click(labelled("Play Sunrise"));
    expect(made).toBe(8);
    await click(button("Cancel")); // nothing edited: closes at once
    expect(document.querySelector(".hp-modal.is-open")).toBeNull();
    expect(stopped.sort((x, y) => x - y)).toEqual([0, 1, 2, 3, 4, 5, 6, 7]);
    page.unmount();
  });

  it("reorders habits with the arrows and by dragging; the order survives a reload", async () => {
    const server = newServer({
      habits: [
        makeHabit({ id: "a", name: "Alpha", position: 0 }),
        makeHabit({ id: "b", name: "Bravo", position: 1 }),
        makeHabit({ id: "c", name: "Charlie", position: 2 }),
      ],
    });
    installServer(server);
    const page = mount(<HabitsScreen />);
    await flush();

    await click(one("[data-reorder-toggle]"));
    await click(labelled("Move Charlie up"));
    await click(labelled("Move Charlie up"));
    expect(server.calls.map((c) => c.body)).toEqual([
      { ids: ["a", "c", "b"] },
      { ids: ["c", "a", "b"] },
    ]);
    expect(all("[data-reorder-row]").map((r) => r.dataset.reorderRow)).toEqual([
      "c",
      "a",
      "b",
    ]);
    expect(labelled("Move Charlie up").getAttribute("aria-disabled")).toBe(
      "true",
    );

    // Drag Charlie (row 0) below Bravo's middle: it goes last.
    vi.spyOn(Element.prototype, "getBoundingClientRect").mockImplementation(
      function (this: Element) {
        const rows = all("[data-reorder-row]");
        const i = rows.indexOf(this as HTMLElement);
        return { top: i * 70, height: 64, bottom: i * 70 + 64 } as DOMRect;
      },
    );
    const handle = labelled("Drag Charlie. Arrow keys move it");
    const pointer = (type: string, clientY: number) =>
      act(() => {
        handle.dispatchEvent(
          new PointerEvent(type, { bubbles: true, clientY, pointerId: 1 }),
        );
      });
    pointer("pointerdown", 30);
    pointer("pointermove", 180);
    await flush();
    expect(one(".hp-reorder-row.is-dragging").dataset.reorderRow).toBe("c");
    pointer("pointerup", 180);
    await flush();
    expect(server.calls.at(-1)!.body).toEqual({ ids: ["a", "b", "c"] });

    // A reload asks the server again: the saved positions hold.
    page.unmount();
    expect(
      [...server.habits]
        .sort((x, y) => x.position - y.position)
        .map((h) => [h.id, h.position]),
    ).toEqual([
      ["a", 0],
      ["b", 1],
      ["c", 2],
    ]);
    const again = mount(<HabitsScreen />);
    await flush();
    const names = all(".hp-arow:not(.hp-arow--archived)").map(
      (r) => r.getAttribute("aria-label")!.split(".")[0],
    );
    expect(names).toEqual(["Edit Alpha", "Edit Bravo", "Edit Charlie"]);
    again.unmount();
  });

  it("all archived: says so, offers New habit, and each archived row opens its page", async () => {
    const server = newServer({
      habits: [
        makeHabit({ id: "x", name: "Old run", archived_on: "2026-11-01" }),
      ],
    });
    installServer(server);
    const page = mount(<HabitsScreen />);
    await flush();
    expect(text()).toContain("All habits are archived");
    expect(text()).not.toContain("No habits yet");
    const empty = one("[data-empty-habits]");
    expect(empty.querySelector("button")?.textContent).toContain("New habit");
    const archived = one('[data-archived-row="x"]');
    expect(archived.querySelector("a")?.getAttribute("href")).toBe("/habits/x");
    expect(
      archived.querySelector('[aria-label="Restore Old run"]'),
    ).not.toBeNull();
    page.unmount();
  });

  it("under a load error, no 'No habits yet'", async () => {
    installServer(newServer({ failHabits: true }));
    const page = mount(<HabitsScreen />);
    await flush();
    expect(one('[role="alert"]').textContent).toContain(
      "Could not load your habits.",
    );
    expect(text()).not.toContain("No habits yet");
    page.unmount();
  });

  it("archive: the toast (saved name, Undo) waits for the server", async () => {
    let answer!: () => void;
    const server = newServer({ habits: [makeHabit()] });
    server.gate = new Promise<void>((resolve) => {
      answer = resolve;
    });
    installServer(server);
    const page = mount(<HabitsScreen />);
    await flush();

    await click(row("Drink water"));
    await type(one<HTMLInputElement>("#habit-name"), "Renamed but unsaved");
    await click(button("Archive habit"));
    expect(maybe(".hp-toast")).toBeNull();
    answer();
    await flush();
    const toast = one(".hp-toast");
    expect(toast.textContent).toContain("Drink water archived");
    expect(toast.textContent).not.toContain("Renamed");
    expect(toast.textContent).toContain("Undo");
    page.unmount();
  });

  it("shows importance as 1-3 dots with accessible text", async () => {
    installServer(
      newServer({
        habits: [
          makeHabit({ id: "a", name: "Alpha", weight: 1 }),
          makeHabit({ id: "b", name: "Bravo", weight: 3, position: 1 }),
        ],
      }),
    );
    const page = mount(<HabitsScreen />);
    await flush();
    const dots = all("[data-importance]");
    expect(dots.map((d) => d.querySelectorAll("i.is-on").length)).toEqual([
      1, 3,
    ]);
    expect(dots.map((d) => d.querySelector(".sr-only")?.textContent)).toEqual([
      "Low importance",
      "High importance",
    ]);
    page.unmount();
  });

  it("shows active habit count cleanly", async () => {
    const server = newServer({
      habits: [
        makeHabit({ id: "a", name: "Active", position: 0 }),
        makeHabit({
          id: "arch",
          name: "Old habit",
          position: 1,
          archived_on: "2026-11-01",
        }),
      ],
    });
    installServer(server);
    const page = mount(<HabitsScreen />);
    await flush();

    expect(text()).toContain("1 active habit");
    page.unmount();
  });

  it("uses a 2-way Habits | Routines segmented control (no Tasks) and respects reduced motion on pane slide", async () => {
    const server = newServer({
      habits: [makeHabit()],
      categories: [makeRoutine()],
    });
    installServer(server);
    const page = mount(<HabitsScreen />);
    await flush();

    const tabs = all('[role="tablist"] [role="tab"]');
    expect(tabs.map((t) => t.textContent)).toEqual(["Habits", "Routines"]);
    expect(text()).not.toContain("Tasks");

    // Switching with normal motion applies slide animation
    await click(tabs[1]);
    expect(
      one('[data-pane-slide="routines"]').classList.contains("hp-pane-slide-l"),
    ).toBe(true);

    // Switching with reduced motion omits slide animation
    document.documentElement.dataset.motion = "reduce";
    await click(tabs[0]);
    expect(
      one('[data-pane-slide="habits"]').classList.contains("hp-pane-slide-r"),
    ).toBe(false);
    delete document.documentElement.dataset.motion;
    page.unmount();
  });

  it("renders Today's timeline under both segments and live-ticks entries", async () => {
    const server = newServer({
      habits: [
        makeHabit({ id: "h1", name: "Morning run", category_ids: ["r1"] }),
      ],
      categories: [
        makeRoutine({
          id: "r1",
          name: "Morning kickstart",
          start_time: "07:00",
        }),
      ],
    });
    installServer(server);
    const page = mount(<HabitsScreen />);
    await flush();

    expect(one('section[aria-label="Today’s timeline"]')).not.toBeNull();
    const chip = one('[data-timeline-chip="h1"]');
    expect(chip.getAttribute("aria-checked")).toBe("false");
    await click(chip);
    expect(server.calls.at(-1)).toEqual({
      method: "PUT",
      path: "/api/entries/h1/2026-11-18",
      body: { value: 100 },
    });
    expect(one('[data-timeline-chip="h1"]').getAttribute("aria-checked")).toBe(
      "true",
    );

    // Visible under Routines segment too; unticking deletes entry
    await click(button("Routines"));
    expect(one('section[aria-label="Today’s timeline"]')).not.toBeNull();
    await click(one('[data-timeline-chip="h1"]'));
    expect(server.calls.at(-1)).toEqual({
      method: "DELETE",
      path: "/api/entries/h1/2026-11-18",
      body: undefined,
    });
    expect(one('[data-timeline-chip="h1"]').getAttribute("aria-checked")).toBe(
      "false",
    );
    page.unmount();
  });

  it("routine editor saves end_time and icon, and clears end_time when Start time is turned off", async () => {
    const server = newServer({
      habits: [makeHabit({ category_ids: ["r1"], category_id: "r1" })],
      categories: [makeRoutine()],
    });
    installServer(server);
    const page = mount(<HabitsScreen initialTab="routines" />);
    await flush();

    await click(row("Evening"));
    // The routine icon picker: Auto + 20, no group chips; Auto is picked.
    expect(maybe('[role="tablist"][aria-label="Icon groups"]')).toBeNull();
    expect(
      all('[role="radiogroup"][aria-label="Icon"] [role="radio"]'),
    ).toHaveLength(21);
    expect(one("[data-icon-picked]").textContent).toBe("Auto");
    expect(labelled("Automatic").getAttribute("aria-checked")).toBe("true");
    await openMore();
    await click(
      one(
        '[role="switch"][aria-label="End time"], [role="switch"][aria-labelledby$="-end-time-label"]',
      ),
    );
    expect(maybe("[data-routine-end-time]")).not.toBeNull();
    expect(one("[data-more-options]").textContent).toBe("Fewer options");
    await click(labelled("Morning"));
    expect(one("[data-icon-picked]").textContent).toBe("Morning");
    await click(saveButton());

    expect(server.calls.at(-1)).toEqual({
      method: "PATCH",
      path: "/api/categories/r1",
      body: { icon: "sunrise", end_time: "20:00" },
    });
    expect(server.categories[0].end_time).toBe("20:00");
    expect(server.categories[0].icon).toBe("sunrise");

    // Reopen: the summary shows the end time. Toggle Start time OFF: More
    // options (and End time with it) hides and end_time: null is sent.
    await click(row("Evening"));
    expect(one("[data-more-options]").textContent).toContain("until 8:00 PM");
    await click(one('[role="switch"][aria-labelledby$="-time-label"]'));
    expect(maybe("[data-more-options]")).toBeNull();
    expect(maybe("[data-routine-end-time]")).toBeNull();
    await click(saveButton());
    expect(server.calls.at(-1)).toEqual({
      method: "PATCH",
      path: "/api/categories/r1",
      body: { start_time: null, end_time: null },
    });
    page.unmount();
  });
});
