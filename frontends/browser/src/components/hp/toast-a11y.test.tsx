// @vitest-environment happy-dom

import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { dismissHpToast, showHpToast } from "@/lib/hp-toast";
import { HpToaster } from "./index";

(globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;

let root: Root;
let container: HTMLDivElement;

function mountToaster(barHidden = false) {
  container = document.createElement("div");
  document.body.appendChild(container);
  act(() => {
    root = createRoot(container);
    root.render(<HpToaster barHidden={barHidden} />);
  });
}

const show = (...args: Parameters<typeof showHpToast>) =>
  act(() => showHpToast(...args));
const advance = (ms: number) => act(() => vi.advanceTimersByTime(ms));
const card = () => document.querySelector(".hp-toast");
const status = () => document.querySelector('[role="status"]')!;
const alert = () => document.querySelector('[role="alert"]')!;

describe("HpToaster: live regions, timing, pause and Dismiss", () => {
  beforeEach(() => {
    vi.useFakeTimers();
    mountToaster();
  });
  afterEach(() => {
    act(() => dismissHpToast());
    act(() => root.unmount());
    container.remove();
    vi.useRealTimers();
    document.body.innerHTML = "";
  });

  it("has both live regions in the page before any toast, and no card", () => {
    expect(status()).not.toBeNull();
    expect(alert()).not.toBeNull();
    expect(card()).toBeNull();
    expect(status().textContent).toBe("");
    expect(alert().textContent).toBe("");
  });

  it("announces a done message politely and a problem assertively", () => {
    show("Created Read");
    expect(status().querySelector(".hp-toast")?.textContent).toContain(
      "Created Read",
    );
    expect(alert().textContent).toBe("");
    show("That change was not saved", { tone: "problem", detail: "Offline" });
    expect(alert().querySelector(".hp-toast")?.textContent).toContain(
      "That change was not saved",
    );
    expect(status().textContent).toBe("");
  });

  it("keeps a message 4.5 s and an Undo message 6.5 s (an explicit time still wins)", () => {
    show("Created Read");
    advance(4499);
    expect(card()).not.toBeNull();
    advance(1);
    expect(card()).toBeNull();

    show("Archived Read", { undo: () => {} });
    advance(6400);
    expect(card()).not.toBeNull();
    expect(document.querySelector(".hp-toast__undo")).not.toBeNull();
    expect(
      Array.from(document.querySelectorAll(".hp-toast button")).map(
        (b) => b.getAttribute("aria-label") ?? b.textContent,
      ),
    ).toEqual(["Undo", "Dismiss"]);
    advance(100);
    expect(card()).toBeNull();

    show("Quick", { undo: () => {}, ms: 1000 });
    advance(999);
    expect(card()).not.toBeNull();
    advance(1);
    expect(card()).toBeNull();
  });

  it("holds the timer while the pointer is on the toast and restarts it after", () => {
    show("Archived Read", { undo: () => {} });
    const el = card()!;
    act(() => {
      el.dispatchEvent(new MouseEvent("mouseover", { bubbles: true }));
    });
    advance(60_000);
    expect(card()).not.toBeNull();
    act(() => {
      el.dispatchEvent(new MouseEvent("mouseout", { bubbles: true }));
    });
    advance(6499);
    expect(card()).not.toBeNull();
    advance(1);
    expect(card()).toBeNull();
  });

  it("holds the timer while focus is inside and gives at least 2 s afterwards", () => {
    show("Saved", { ms: 500 });
    const dismiss = document.querySelector<HTMLButtonElement>(
      'button[aria-label="Dismiss"]',
    )!;
    act(() => dismiss.focus());
    advance(30_000);
    expect(card()).not.toBeNull();
    act(() => dismiss.blur());
    advance(1999);
    expect(card()).not.toBeNull();
    advance(1);
    expect(card()).toBeNull();
  });

  it("closes with Dismiss, a 44 px button with a name", () => {
    show("Created Read");
    const dismiss = document.querySelector<HTMLButtonElement>(
      'button[aria-label="Dismiss"]',
    )!;
    expect(dismiss.className).toContain("hp-toast__x");
    act(() => dismiss.click());
    expect(card()).toBeNull();
  });

  it("marks itself when the bottom bar is hidden, so it can sit lower", () => {
    act(() => root.render(<HpToaster barHidden />));
    show("Created Read");
    expect(card()!.getAttribute("data-bar-hidden")).toBe("true");
    act(() => root.render(<HpToaster />));
    expect(card()!.hasAttribute("data-bar-hidden")).toBe(false);
  });
});
