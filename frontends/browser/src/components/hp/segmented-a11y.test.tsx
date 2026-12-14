// @vitest-environment happy-dom

import { act, useState } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, describe, expect, it } from "vitest";
import { Segmented } from "./index";

(globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;

let root: Root;
let container: HTMLDivElement;

function Harness({
  role,
  disabledAt,
}: {
  role: "radiogroup" | "tablist";
  disabledAt?: boolean;
}) {
  const [value, setValue] = useState<7 | 30 | 90>(30);
  return (
    <Segmented
      label="Trend range"
      role={role}
      value={value}
      onChange={setValue}
      disabled={disabledAt}
      options={[
        { value: 7, label: "7 days" },
        { value: 30, label: "30 days" },
        { value: 90, label: "90 days" },
      ]}
    />
  );
}

function mountHarness(props: Parameters<typeof Harness>[0]) {
  container = document.createElement("div");
  document.body.appendChild(container);
  act(() => {
    root = createRoot(container);
    root.render(<Harness {...props} />);
  });
  return Array.from(container.querySelectorAll<HTMLButtonElement>("button"));
}

function key(el: Element, name: string, init: KeyboardEventInit = {}) {
  const event = new KeyboardEvent("keydown", {
    key: name,
    bubbles: true,
    cancelable: true,
    ...init,
  });
  act(() => {
    el.dispatchEvent(event);
  });
  return event;
}

afterEach(() => {
  act(() => root.unmount());
  container.remove();
  document.body.innerHTML = "";
});

describe("Segmented: roving tab stop and arrow keys", () => {
  it("radio group: the checked option is the only tab stop, arrows move focus and choose", () => {
    const [a, b, c] = mountHarness({ role: "radiogroup" });
    expect([a, b, c].map((x) => x.tabIndex)).toEqual([-1, 0, -1]);
    act(() => b.focus());
    const event = key(b, "ArrowRight");
    expect(event.defaultPrevented).toBe(true);
    expect(document.activeElement).toBe(c);
    expect([a, b, c].map((x) => x.getAttribute("aria-checked"))).toEqual([
      "false",
      "false",
      "true",
    ]);
    expect([a, b, c].map((x) => x.tabIndex)).toEqual([-1, -1, 0]);
    key(c, "ArrowRight"); // wraps
    expect(document.activeElement).toBe(a);
    key(a, "ArrowUp"); // wraps back
    expect(document.activeElement).toBe(c);
    key(c, "Home");
    expect(document.activeElement).toBe(a);
    key(a, "End");
    expect(document.activeElement).toBe(c);
    // Modified keys are the browser's.
    const modified = key(c, "ArrowLeft", { altKey: true });
    expect(modified.defaultPrevented).toBe(false);
    expect(document.activeElement).toBe(c);
  });

  it("tab list: keeps tab semantics and the same keys", () => {
    const [a, b, c] = mountHarness({ role: "tablist" });
    expect(container.querySelector('[role="tablist"]')).not.toBeNull();
    expect([a, b, c].map((x) => x.getAttribute("role"))).toEqual([
      "tab",
      "tab",
      "tab",
    ]);
    expect([a, b, c].map((x) => x.tabIndex)).toEqual([-1, 0, -1]);
    act(() => b.focus());
    key(b, "ArrowLeft");
    expect(document.activeElement).toBe(a);
    expect(a.getAttribute("aria-selected")).toBe("true");
    expect(b.getAttribute("aria-selected")).toBe("false");
    expect([a, b, c].map((x) => x.tabIndex)).toEqual([0, -1, -1]);
  });

  it("a disabled control takes no keys", () => {
    const [a, b, c] = mountHarness({ role: "radiogroup", disabledAt: true });
    expect([a, b, c].every((x) => x.disabled)).toBe(true);
    key(b, "ArrowRight");
    expect(b.getAttribute("aria-checked")).toBe("true");
  });
});
