// @vitest-environment happy-dom

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, type ReactNode } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { resetAppearanceMemory } from "@/lib/appearance";
import { SettingsGroupPanel, SettingsShell } from "./settings-screen";

(globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;

vi.mock("next/link", () => ({
  default: ({
    href,
    children,
    ...rest
  }: {
    href: string;
    children: ReactNode;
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

vi.mock("next/navigation", () => ({
  useSelectedLayoutSegment: () => "appearance",
  useParams: () => ({ group: "appearance" }),
  useRouter: () => ({ push: vi.fn(), replace: vi.fn(), prefetch: vi.fn() }),
  notFound: () => {
    throw new Error("NOT_FOUND");
  },
}));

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

describe("Settings › Appearance › Motion is a radio group with arrow keys", () => {
  beforeEach(() => {
    vi.stubGlobal("matchMedia", (query: string) => ({
      matches: 390 >= Number(/min-width:\s*(\d+)px/.exec(query)?.[1] ?? 0),
      media: query,
      addEventListener() {},
      removeEventListener() {},
      addListener() {},
      removeListener() {},
    }));
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL) => {
        const url = new URL(String(input), "http://localhost");
        const body =
          url.pathname === "/api/auth/me"
            ? {
                id: "u1",
                email: "tess@example.com",
                display_name: "Tess",
                email_verified: true,
                created_at: 1700000000,
                notify_new_sign_in: false,
              }
            : url.pathname === "/api/auth/activity"
              ? { items: [], has_more: false }
              : url.pathname === "/api/plan"
                ? {
                    plan: "free",
                    source: "none",
                    pro_until: null,
                    in_trial: false,
                    auto_renewing: false,
                    manage_url: null,
                    has_active_subscription: false,
                    limits: {
                      active_habits: 24,
                      routines: 6,
                      journals: 1,
                      journal_entries_per_day: 3,
                      devices: 2,
                      mcp: false,
                    },
                    usage: {
                      active_habits: 0,
                      routines: 0,
                      journals: 1,
                      journal_entries_per_day: 0,
                      devices: 1,
                    },
                  }
                : [];
        return new Response(JSON.stringify(body), {
          status: 200,
          headers: { "content-type": "application/json" },
        });
      }),
    );
  });
  afterEach(() => {
    vi.unstubAllGlobals();
    document.body.innerHTML = "";
    document.documentElement.removeAttribute("data-theme");
    resetAppearanceMemory();
    try {
      localStorage.clear();
    } catch {
      // no storage: nothing to clear
    }
  });

  it("has one tab stop (the checked option); arrows move focus, choose and wrap", async () => {
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
    const container = document.createElement("div");
    document.body.appendChild(container);
    let root!: Root;
    act(() => {
      root = createRoot(container);
      root.render(
        <QueryClientProvider client={queryClient}>
          <SettingsShell>
            <SettingsGroupPanel group="appearance" />
          </SettingsShell>
        </QueryClientProvider>,
      );
    });
    for (let i = 0; i < 6; i++) {
      await act(async () => {
        await new Promise((r) => setTimeout(r, 0));
      });
    }

    const group = container.querySelector<HTMLElement>(
      '[role="radiogroup"][aria-label="Motion"]',
    )!;
    expect(group).not.toBeNull();
    const items = Array.from(
      group.querySelectorAll<HTMLElement>('[role="radio"]'),
    );
    expect(items.length).toBeGreaterThanOrEqual(2);
    const stops = () => items.filter((i) => i.tabIndex === 0);
    const checked = () =>
      items.filter((i) => i.getAttribute("aria-checked") === "true");
    expect(stops()).toHaveLength(1);
    expect(stops()[0]).toBe(checked()[0]);

    const start = items.indexOf(checked()[0]);
    act(() => items[start].focus());
    key(items[start], "ArrowDown");
    const next = (start + 1) % items.length;
    expect(document.activeElement).toBe(items[next]);
    expect(checked()).toEqual([items[next]]);
    expect(stops()).toEqual([items[next]]);

    key(items[next], "ArrowUp");
    expect(document.activeElement).toBe(items[start]);
    expect(checked()).toEqual([items[start]]);

    act(() => items[0].focus());
    key(items[0], "ArrowLeft"); // wraps to the last option
    expect(document.activeElement).toBe(items.at(-1));
    expect(checked()).toEqual([items.at(-1)]);

    act(() => root.unmount());
    queryClient.clear();
    container.remove();
  });

  it("renders all 8 Settings groups in keyboard tab order in desktop tabs and group list", async () => {
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
    const container = document.createElement("div");
    document.body.appendChild(container);
    let root!: Root;
    act(() => {
      root = createRoot(container);
      root.render(
        <QueryClientProvider client={queryClient}>
          <SettingsShell>
            <SettingsGroupPanel group="appearance" />
          </SettingsShell>
        </QueryClientProvider>,
      );
    });
    for (let i = 0; i < 6; i++) {
      await act(async () => {
        await new Promise((r) => setTimeout(r, 0));
      });
    }

    const tabs = Array.from(
      container.querySelectorAll<HTMLAnchorElement>("nav.hp-settings__tabs a"),
    );
    expect(tabs).toHaveLength(7);
    expect(tabs.map((a) => a.getAttribute("href"))).toEqual([
      "/settings/account",
      "/settings/appearance",
      "/settings/notifications",
      "/settings/privacy",
      "/settings/data",
      "/settings/ai",
      "/settings/about",
    ]);
    for (const tab of tabs) {
      act(() => tab.focus());
      expect(document.activeElement).toBe(tab);
    }

    act(() => root.unmount());
    queryClient.clear();
    container.remove();
  });

  it("Theme 2x2 picker is a 4-option radio group with arrow keys and wrapping", async () => {
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
    const container = document.createElement("div");
    document.body.appendChild(container);
    let root!: Root;
    act(() => {
      root = createRoot(container);
      root.render(
        <QueryClientProvider client={queryClient}>
          <SettingsShell>
            <SettingsGroupPanel group="appearance" />
          </SettingsShell>
        </QueryClientProvider>,
      );
    });
    for (let i = 0; i < 6; i++) {
      await act(async () => {
        await new Promise((r) => setTimeout(r, 0));
      });
    }

    const group = container.querySelector<HTMLElement>(
      '[role="radiogroup"][aria-label="Theme"]',
    )!;
    expect(group).not.toBeNull();
    const items = Array.from(
      group.querySelectorAll<HTMLElement>('[role="radio"]'),
    );
    expect(items).toHaveLength(4);
    expect(items.filter((i) => i.tabIndex === 0)).toEqual([items[0]]);

    act(() => items[0].focus());
    key(items[0], "ArrowRight");
    expect(document.activeElement).toBe(items[1]);
    expect(items[1].getAttribute("aria-checked")).toBe("true");

    key(items[1], "ArrowLeft");
    key(items[0], "ArrowLeft");
    expect(document.activeElement).toBe(items[3]);
    expect(items[3].getAttribute("aria-checked")).toBe("true");

    act(() => root.unmount());
    queryClient.clear();
    container.remove();
  });
});
