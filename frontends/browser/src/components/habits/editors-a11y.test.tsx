// @vitest-environment happy-dom

import { act } from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  all,
  click,
  flush,
  installServer,
  makeHabit,
  makeRoutine,
  mount,
  newServer,
  one,
  setWidth,
} from "@/lib/testing/habits-server";
import { HabitsScreen } from "./habits-screen";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn(), replace: vi.fn(), prefetch: vi.fn() }),
  useSearchParams: () => new URLSearchParams(""),
  usePathname: () => "/habits",
}));

function row(name: string): HTMLElement {
  const found = all<HTMLElement>("[aria-label]").find((el) =>
    el.getAttribute("aria-label")!.startsWith(`Edit ${name}`),
  );
  if (!found) throw new Error(`No row for ${name}`);
  return found;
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

const focused = () => document.activeElement as HTMLElement;

function radios(group: string): HTMLElement[] {
  return Array.from(
    one(
      `[role="radiogroup"][aria-label="${group}"]`,
    ).querySelectorAll<HTMLElement>('[role="radio"]'),
  );
}
const checked = (group: string) =>
  radios(group).filter((r) => r.getAttribute("aria-checked") === "true");
const stops = (group: string) => radios(group).filter((r) => r.tabIndex === 0);

describe("Editors: radio groups have one tab stop and arrow keys", () => {
  beforeEach(() => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date(2026, 10, 18, 12, 0, 0));
    setWidth(390);
  });
  afterEach(() => {
    vi.clearAllTimers();
    vi.useRealTimers();
    vi.unstubAllGlobals();
    document.body.innerHTML = "";
  });

  it("Icon and Colour: the checked one is the tab stop; arrows move focus and choose, wrapping around", async () => {
    installServer(
      newServer({ habits: [makeHabit({ icon: "water", color: "aqua" })] }),
    );
    const page = mount(<HabitsScreen />);
    await flush();
    await click(row("Drink water"));

    for (const group of ["Icon", "Colour"]) {
      expect(stops(group), group).toHaveLength(1);
      expect(stops(group)[0], group).toBe(checked(group)[0]);
    }

    // Icon: ArrowRight picks the next icon and moves focus to it.
    const water = checked("Icon")[0];
    const list = radios("Icon");
    const next = list[(list.indexOf(water) + 1) % list.length];
    act(() => water.focus());
    key(water, "ArrowRight");
    await flush();
    expect(focused()).toBe(next);
    expect(next.getAttribute("aria-checked")).toBe("true");
    expect(checked("Icon")).toEqual([next]);
    expect(stops("Icon")).toEqual([next]);

    // ArrowLeft from the first icon wraps to the last.
    act(() => list[0].focus());
    key(list[0], "ArrowLeft");
    await flush();
    expect(focused()).toBe(list.at(-1));
    expect(checked("Icon")).toEqual([list.at(-1)]);

    // Colour: Down and Right both move on (Aqua is the third of nine).
    const colours = radios("Colour");
    expect(checked("Colour")[0].getAttribute("aria-label")).toBe("Aqua");
    act(() => checked("Colour")[0].focus());
    key(focused(), "ArrowDown");
    await flush();
    expect(focused().getAttribute("aria-label")).toBe("Yellow");
    expect(checked("Colour")).toEqual([focused()]);
    key(focused(), "End");
    await flush();
    expect(focused()).toBe(colours.at(-1));
    page.unmount();
  });

  it("Icon groups are tabs: one tab stop, arrows open the next group without changing the pick", async () => {
    installServer(
      newServer({ habits: [makeHabit({ icon: "water", color: "aqua" })] }),
    );
    const page = mount(<HabitsScreen />);
    await flush();
    await click(row("Drink water"));

    const tabs = Array.from(
      one(
        '[role="tablist"][aria-label="Icon groups"]',
      ).querySelectorAll<HTMLElement>('[role="tab"]'),
    );
    const open = tabs.filter((t) => t.getAttribute("aria-selected") === "true");
    expect(open).toHaveLength(1);
    expect(tabs.filter((t) => t.tabIndex === 0)).toEqual(open);
    const grid = one('[role="radiogroup"][aria-label="Icon"]');
    expect(open[0].getAttribute("aria-controls")).toBe(grid.id);

    act(() => open[0].focus());
    key(open[0], "ArrowRight");
    await flush();
    const next = tabs[(tabs.indexOf(open[0]) + 1) % tabs.length];
    expect(focused()).toBe(next);
    expect(next.getAttribute("aria-selected")).toBe("true");
    // Water isn't in this group: no icon is checked, the first is the stop.
    expect(checked("Icon")).toEqual([]);
    expect(stops("Icon")).toEqual([radios("Icon")[0]]);
    page.unmount();
  });

  it("Importance (a segmented control) moves and chooses with the arrows too", async () => {
    installServer(newServer({ habits: [makeHabit({ weight: 2 })] }));
    const page = mount(<HabitsScreen />);
    await flush();
    await click(row("Drink water"));
    await click(one("[data-more-options]"));

    const group = one('[role="radiogroup"][aria-label="Importance"]');
    const items = Array.from(
      group.querySelectorAll<HTMLElement>('[role="radio"]'),
    );
    expect(items.map((i) => i.tabIndex)).toEqual([-1, 0, -1]); // Medium is checked
    act(() => items[1].focus());
    key(items[1], "ArrowRight");
    await flush();
    expect(focused()).toBe(items[2]);
    expect(items.map((i) => i.getAttribute("aria-checked"))).toEqual([
      "false",
      "false",
      "true",
    ]);
    expect(items.map((i) => i.tabIndex)).toEqual([-1, -1, 0]);
    key(items[2], "ArrowRight"); // wraps
    await flush();
    expect(focused()).toBe(items[0]);
    page.unmount();
  });

  it("Sound and Vibration (routine editor) rove the same way", async () => {
    installServer(
      newServer({
        habits: [makeHabit({ category_ids: ["r1"], category_id: "r1" })],
        categories: [makeRoutine()],
      }),
    );
    const page = mount(<HabitsScreen initialTab="routines" />);
    await flush();
    await click(row("Evening"));
    await click(one("[data-more-options]"));

    for (const group of ["Icon", "Sound", "Vibration"]) {
      expect(stops(group), group).toHaveLength(1);
      const start = checked(group)[0];
      const list = radios(group);
      act(() => start.focus());
      key(start, "ArrowDown");
      await flush();
      const next = list[(list.indexOf(start) + 1) % list.length];
      expect(focused(), group).toBe(next);
      expect(checked(group), group).toEqual([next]);
      expect(stops(group), group).toEqual([next]);
    }
    page.unmount();
  });
});
