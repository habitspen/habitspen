// @vitest-environment happy-dom

import { act, useState } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  CircleButton,
  Confirm,
  PillButton,
  RaisedButton,
  ScoreRing,
  Sheet,
  SurfaceButton,
  Switch,
} from "./index";

vi.mock("next/link", () => ({
  default: ({
    href,
    children,
    ...rest
  }: {
    href: string;
    children: React.ReactNode;
    [k: string]: unknown;
  }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

// React 19 requires this flag for act() in non-Jest environments.
(globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;

function mount(node: React.ReactNode): {
  container: HTMLDivElement;
  unmount: () => void;
} {
  const container = document.createElement("div");
  document.body.appendChild(container);
  let root: Root;
  act(() => {
    root = createRoot(container);
    root.render(node);
  });
  return {
    container,
    unmount: () => {
      act(() => {
        root.unmount();
      });
      container.remove();
    },
  };
}

describe("Sheet", () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
    document.body.innerHTML = "";
  });

  it("does not yank focus back to the first input when parent re-renders with a new inline onClose", () => {
    function Harness() {
      const [first, setFirst] = useState("");
      const [second, setSecond] = useState("");
      const [, setTick] = useState(0);
      return (
        <div>
          <Sheet
            open={true}
            onClose={() => setTick((t) => t + 1)}
            label="Change email"
          >
            <input
              aria-label="New email"
              value={first}
              onChange={(e) => setFirst(e.target.value)}
            />
            <input
              aria-label="Password"
              type="password"
              value={second}
              onChange={(e) => setSecond(e.target.value)}
            />
          </Sheet>
        </div>
      );
    }

    const { unmount } = mount(<Harness />);
    act(() => {
      vi.advanceTimersByTime(100);
    });

    const input1 = document.querySelector<HTMLInputElement>(
      'input[aria-label="New email"]',
    )!;
    const input2 = document.querySelector<HTMLInputElement>(
      'input[aria-label="Password"]',
    )!;
    expect(document.activeElement).toBe(input1);

    act(() => {
      input2.focus();
    });
    expect(document.activeElement).toBe(input2);

    // Simulate typing 5 characters into input2 (each triggers a parent re-render with a new onClose)
    const setNativeValue = Object.getOwnPropertyDescriptor(
      HTMLInputElement.prototype,
      "value",
    )!.set!;
    let typed = "";
    for (const ch of "hello") {
      typed += ch;
      act(() => {
        setNativeValue.call(input2, typed);
        input2.dispatchEvent(new Event("input", { bubbles: true }));
      });
    }

    act(() => {
      vi.advanceTimersByTime(100);
    });

    expect(document.activeElement).toBe(input2);
    expect(input1.value).toBe("");
    expect(input2.value).toBe("hello");
    unmount();
  });

  it("traps Tab/Shift+Tab inside the sheet, marks background siblings inert, and restores focus on close", () => {
    function Harness() {
      const [open, setOpen] = useState(false);
      return (
        <div id="app-root">
          <button type="button" id="trigger" onClick={() => setOpen(true)}>
            Open
          </button>
          <Sheet open={open} onClose={() => setOpen(false)} label="Test sheet">
            <button type="button" id="first-btn">
              First
            </button>
            <button type="button" id="last-btn">
              Last
            </button>
          </Sheet>
        </div>
      );
    }

    const { container, unmount } = mount(<Harness />);
    const trigger = container.querySelector<HTMLButtonElement>("#trigger")!;
    act(() => {
      trigger.focus();
      trigger.click();
    });

    const appRoot = container;
    expect(appRoot.inert).toBe(true);

    const firstBtn = document.querySelector<HTMLButtonElement>("#first-btn")!;
    const lastBtn = document.querySelector<HTMLButtonElement>("#last-btn")!;

    act(() => {
      lastBtn.focus();
      document.dispatchEvent(
        new KeyboardEvent("keydown", {
          key: "Tab",
          bubbles: true,
          cancelable: true,
        }),
      );
    });
    expect(document.activeElement).toBe(firstBtn);

    act(() => {
      firstBtn.focus();
      document.dispatchEvent(
        new KeyboardEvent("keydown", {
          key: "Tab",
          shiftKey: true,
          bubbles: true,
          cancelable: true,
        }),
      );
    });
    expect(document.activeElement).toBe(lastBtn);

    // Close via Escape
    act(() => {
      document.dispatchEvent(
        new KeyboardEvent("keydown", {
          key: "Escape",
          bubbles: true,
          cancelable: true,
        }),
      );
    });

    expect(appRoot.inert).toBe(false);
    expect(document.activeElement).toBe(trigger);
    unmount();
  });
});

describe("Confirm", () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
    document.body.innerHTML = "";
  });

  it("focuses the safe keep button, closes only Confirm on Escape, and prevents double-submit", async () => {
    let resolveConfirm!: () => void;
    const onConfirm = vi.fn(
      () =>
        new Promise<void>((res) => {
          resolveConfirm = res;
        }),
    );

    function Harness() {
      const [sheetOpen, setSheetOpen] = useState(true);
      const [confirmOpen, setConfirmOpen] = useState(true);
      return (
        <div>
          <span data-testid="sheet-open">{String(sheetOpen)}</span>
          <span data-testid="confirm-open">{String(confirmOpen)}</span>
          <Sheet
            open={sheetOpen}
            onClose={() => setSheetOpen(false)}
            label="Edit"
          >
            <input aria-label="Name" defaultValue="Read" />
            {confirmOpen && (
              <Confirm
                title="Delete Read?"
                body="Gone forever."
                cta="Delete habit"
                keep="Keep it"
                onConfirm={onConfirm}
                onCancel={() => setConfirmOpen(false)}
              />
            )}
          </Sheet>
        </div>
      );
    }

    const { container, unmount } = mount(<Harness />);

    const buttons = Array.from(document.querySelectorAll("button"));
    const ctaBtn = buttons.find((b) => b.textContent === "Delete habit")!;
    const keepBtn = buttons.find((b) => b.textContent === "Keep it")!;

    expect(document.activeElement).toBe(keepBtn);
    expect(document.activeElement).not.toBe(ctaBtn);

    // Escape closes Confirm only, Sheet stays open
    act(() => {
      document.dispatchEvent(
        new KeyboardEvent("keydown", {
          key: "Escape",
          bubbles: true,
          cancelable: true,
        }),
      );
    });

    expect(
      container.querySelector('[data-testid="confirm-open"]')!.textContent,
    ).toBe("false");
    expect(
      container.querySelector('[data-testid="sheet-open"]')!.textContent,
    ).toBe("true");
    unmount();

    // Test double-submit guard
    const { unmount: unmount2 } = mount(
      <Confirm
        title="Delete?"
        body="Body"
        cta="Delete"
        keep="Keep"
        onConfirm={onConfirm}
        onCancel={() => {}}
      />,
    );
    const cta2 = Array.from(document.querySelectorAll("button")).find(
      (b) => b.textContent === "Delete",
    )!;
    const keep2 = Array.from(document.querySelectorAll("button")).find(
      (b) => b.textContent === "Keep",
    )!;

    act(() => {
      cta2.click();
      cta2.click();
    });

    expect(onConfirm).toHaveBeenCalledTimes(1);
    expect(cta2.disabled).toBe(true);
    expect(keep2.disabled).toBe(true);

    await act(async () => {
      resolveConfirm();
      await Promise.resolve();
    });
    unmount2();
  });
});

describe("Shared foundation controls", () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
    document.documentElement.removeAttribute("data-motion");
    document.body.innerHTML = "";
  });

  it("renders SurfaceButton, RaisedButton, PillButton, CircleButton (with nudge), and Switch", () => {
    const onToggle = vi.fn();
    const { container, unmount } = mount(
      <div>
        <SurfaceButton icon="layout">Edit layout</SurfaceButton>
        <RaisedButton icon="check" active tilt accentCheck>
          Done
        </RaisedButton>
        <PillButton active>Today</PillButton>
        <CircleButton
          size={40}
          icon="cl"
          nudge="left"
          aria-label="Previous month"
        />
        <Switch on={false} onChange={onToggle} label="Celebrate" />
      </div>,
    );

    const edit = container.querySelector<HTMLButtonElement>(".hp-surf")!;
    expect(edit.textContent).toContain("Edit layout");
    const done =
      container.querySelector<HTMLButtonElement>(".hp-raised.hp-eon")!;
    expect(done.textContent).toContain("Done");
    expect(done.className).toContain("hp-tlt");

    const pill = container.querySelector<HTMLButtonElement>(".hp-pill.is-on")!;
    expect(pill.textContent).toBe("Today");

    const prev = container.querySelector<HTMLButtonElement>(
      'button[aria-label="Previous month"]',
    )!;
    expect(prev.className).toContain("hp-circ");
    expect(prev.className).toContain("hp-hit");
    act(() => prev.click());
    expect(prev.className).toContain("hp-nud-l");
    act(() => vi.advanceTimersByTime(350));
    expect(prev.className).not.toContain("hp-nud-l");

    const sw = container.querySelector<HTMLButtonElement>('[role="switch"]')!;
    expect(sw.getAttribute("aria-checked")).toBe("false");
    act(() => sw.click());
    expect(onToggle).toHaveBeenCalledWith(true);
    unmount();
  });

  it("renders ScoreRing with centred tabular number (no %) and updates instantly under reduced motion", () => {
    document.documentElement.setAttribute("data-motion", "reduce");
    function RingHarness() {
      const [score, setScore] = useState(68);
      return (
        <div>
          <ScoreRing score={score} />
          <button type="button" onClick={() => setScore(92)}>
            Bump
          </button>
        </div>
      );
    }
    const { container, unmount } = mount(<RingHarness />);
    const num = container.querySelector<HTMLElement>(".hp-ring__num")!;
    expect(num.textContent).toBe("68");
    expect(num.textContent).not.toContain("%");
    act(() => container.querySelector("button")!.click());
    expect(num.textContent).toBe("92");
    unmount();
  });
});
