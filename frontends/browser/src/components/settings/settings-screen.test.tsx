// @vitest-environment happy-dom

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, type ReactNode } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AuthForm } from "@/components/auth/auth-form";
import { ModeToggle } from "@/components/auth/mode-toggle";
import type { AuthFlowState } from "@/components/auth/use-auth-flow";
import { HpToaster } from "@/components/hp";
import { resetAppearanceMemory, THEME_KEY } from "@/lib/appearance";
import { APP_VERSION } from "@/lib/version";
import { SettingsGroupPanel, SettingsShell } from "./settings-screen";

(globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;

let mockSegment: string | null = null;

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
  useSelectedLayoutSegment: () => mockSegment,
  useParams: () => ({ group: mockSegment ?? "account" }),
  useRouter: () => ({ push: vi.fn(), replace: vi.fn(), prefetch: vi.fn() }),
  notFound: () => {
    throw new Error("NOT_FOUND");
  },
}));

function setWidth(width: number) {
  vi.stubGlobal("matchMedia", (query: string) => ({
    matches: width >= Number(/min-width:\s*(\d+)px/.exec(query)?.[1] ?? 0),
    media: query,
    addEventListener() {},
    removeEventListener() {},
    addListener() {},
    removeListener() {},
  }));
}

async function flush(rounds = 8) {
  for (let i = 0; i < rounds; i++) {
    await act(async () => {
      await new Promise((r) => setTimeout(r, 0));
    });
  }
}

function mountTree(node: ReactNode) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, staleTime: 60_000 } },
  });
  const container = document.createElement("div");
  document.body.appendChild(container);
  let root!: Root;
  act(() => {
    root = createRoot(container);
    root.render(
      <QueryClientProvider client={queryClient}>
        {node}
        <HpToaster />
      </QueryClientProvider>,
    );
  });
  return {
    container,
    queryClient,
    unmount() {
      act(() => root.unmount());
      queryClient.clear();
      container.remove();
    },
  };
}

function stubSettingsServer(
  calls: { method: string; path: string; body?: unknown }[],
) {
  const user = {
    id: "u1",
    email: "tess@example.com",
    display_name: "Tess",
    email_verified: true,
    created_at: 1700000000,
    notify_new_sign_in: false,
  };
  const json = (body: unknown, status = 200) =>
    new Response(JSON.stringify(body), {
      status,
      headers: { "content-type": "application/json" },
    });
  vi.stubGlobal(
    "fetch",
    vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = new URL(String(input), "http://localhost");
      const method = (init?.method ?? "GET").toUpperCase();
      const body = init?.body ? JSON.parse(String(init.body)) : undefined;
      if (method !== "GET") calls.push({ method, path: url.pathname, body });
      if (url.pathname === "/api/auth/me" && method === "GET")
        return json(user);
      if (url.pathname === "/api/auth/me" && method === "PATCH") {
        Object.assign(user, body);
        return json(user);
      }
      if (url.pathname === "/api/auth/sessions") {
        return json([
          {
            id: "s1",
            device_name: "Android phone",
            platform: "android",
            ip: "",
            created_at: 1700000000,
            last_used_at: 1700000000,
            current: true,
          },
        ]);
      }
      if (url.pathname === "/api/auth/activity") {
        return json({ items: [], has_more: false });
      }
      if (url.pathname === "/api/habits") {
        return json([
          {
            id: "h1",
            category_id: "r1",
            category_ids: ["r1"],
            name: "Stretch",
            description: "",
            kind: "check",
            weight: 2,
            schedule: [{ start: "2026-10-01", weekdays: 127 }],
            reminder_time: "09:00",
            color: "orange",
            icon: "run",
            tile_size: "compact",
            position: 0,
            start_date: "2026-10-01",
            archived_on: null,
          },
        ]);
      }
      if (url.pathname === "/api/categories") {
        return json([
          {
            id: "r1",
            name: "Morning",
            color: "orange",
            position: 0,
            start_time: "07:00",
            weekdays: 127,
            sound: "chime",
            vibration: "pulse",
          },
        ]);
      }
      return json({});
    }),
  );
  return user;
}

describe("Prompt 09 Settings IA, forms & Auth chrome", () => {
  beforeEach(() => {
    mockSegment = null;
    setWidth(390);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    document.body.innerHTML = "";
    document.documentElement.removeAttribute("data-theme");
    document.documentElement.removeAttribute("data-accent");
    document.documentElement.removeAttribute("data-motion");
    resetAppearanceMemory();
    try {
      localStorage.clear();
    } catch {}
  });

  it("renders Profile card and all 7 grouped Settings rows with live values", async () => {
    stubSettingsServer([]);
    const page = mountTree(
      <SettingsShell>
        <SettingsGroupPanel group="account" />
      </SettingsShell>,
    );
    await flush();

    // Top profile card links to Account
    const profileCard = page.container.querySelector(
      'a.hp-profile-card[href="/settings/account"]',
    );
    expect(profileCard).not.toBeNull();
    expect(profileCard?.textContent).toContain("Tess");
    expect(profileCard?.textContent).toContain("tess@example.com");
    expect(profileCard?.textContent).not.toContain("devices");

    // Mobile 7-row grouped card includes Account through About with live values
    const listLinks = Array.from(
      page.container.querySelectorAll("nav.hp-settings__list a"),
    );
    expect(listLinks).toHaveLength(7);
    expect(listLinks[0].getAttribute("href")).toBe("/settings/account");
    const listText =
      page.container.querySelector("nav.hp-settings__list")?.textContent ?? "";
    // Account, Appearance and Notifications carry no value (owner, 12 Dec).
    const values = Array.from(
      page.container.querySelectorAll("nav.hp-settings__list .hp-glist__val"),
    ).map((el) => el.textContent);
    expect(values).not.toContain("tess@example.com");
    expect(values).not.toContain("Light");
    expect(values.join(" ")).not.toContain("ringing");
    expect(listText).toContain("Up to date");
    expect(listText).toContain(APP_VERSION);

    // Desktop pill tabs keep all 7 groups
    const tabLinks = page.container.querySelectorAll("nav.hp-settings__tabs a");
    expect(tabLinks).toHaveLength(7);
    expect(tabLinks[0].getAttribute("href")).toBe("/settings/account");
    expect(tabLinks[1].getAttribute("href")).toBe("/settings/appearance");
    page.unmount();
  });

  it("Appearance 4-theme picker persists all 4 themes immediately", async () => {
    stubSettingsServer([]);
    mockSegment = "appearance";
    const page = mountTree(
      <SettingsShell>
        <SettingsGroupPanel group="appearance" />
      </SettingsShell>,
    );
    await flush();

    const themeGroup = page.container.querySelector(
      '[role="radiogroup"][aria-label="Theme"]',
    )!;
    expect(themeGroup).not.toBeNull();
    const options = Array.from(
      themeGroup.querySelectorAll<HTMLButtonElement>('[role="radio"]'),
    );
    expect(options).toHaveLength(4);
    expect(options.map((o) => o.dataset.themeOption)).toEqual([
      "light",
      "dark",
      "black",
      "glass",
    ]);

    // Selecting Dark persists immediately
    await act(async () => {
      options[1].click();
    });
    expect(document.documentElement.getAttribute("data-theme")).toBe("dark");
    expect(localStorage.getItem(THEME_KEY)).toBe("dark");

    // Selecting Black & Liquid Glass persists immediately
    await act(async () => {
      options[2].click();
    });
    expect(document.documentElement.getAttribute("data-theme")).toBe("black");
    expect(localStorage.getItem(THEME_KEY)).toBe("black");

    await act(async () => {
      options[3].click();
    });
    expect(document.documentElement.getAttribute("data-theme")).toBe("glass");
    expect(localStorage.getItem(THEME_KEY)).toBe("glass");

    // Motion & feel box shows Celebrate perfect days, Match device/Reduce, and Android haptics note
    expect(page.container.textContent).toContain("Rings and flame at 100%");
    expect(page.container.textContent).toContain("Match device");
    expect(page.container.textContent).toContain("Reduce");
    expect(page.container.textContent).toContain("Vibrate on ticks");
    expect(page.container.querySelectorAll('[role="switch"]')).toHaveLength(1);

    page.unmount();
    expect(document.documentElement.getAttribute("data-theme")).toBe("glass");
  });

  it("Appearance offers the Android app's four accent colours", async () => {
    stubSettingsServer([]);
    mockSegment = "appearance";
    const page = mountTree(
      <SettingsShell>
        <SettingsGroupPanel group="appearance" />
      </SettingsShell>,
    );
    await flush();

    const group = page.container.querySelector(
      '[role="radiogroup"][aria-label="Accent colour"]',
    )!;
    const options = Array.from(
      group.querySelectorAll<HTMLButtonElement>('[role="radio"]'),
    );
    expect(options.map((o) => o.textContent)).toEqual([
      "Orange",
      "Blue",
      "Green",
      "Magenta",
    ]);
    expect(options.map((o) => o.getAttribute("aria-label"))).toEqual([
      "Orange accent colour",
      "Blue accent colour",
      "Green accent colour",
      "Magenta accent colour",
    ]);
    const picked = () => options.map((o) => o.getAttribute("aria-checked"));
    expect(picked()).toEqual(["true", "false", "false", "false"]);

    await act(async () => {
      options[1].click();
    });
    expect(picked()).toEqual(["false", "true", "false", "false"]);
    expect(document.documentElement.getAttribute("data-accent")).toBe("blue");
    expect(localStorage.getItem("hp-accent")).toBe("blue");

    await act(async () => {
      options[0].click();
    });
    expect(document.documentElement.hasAttribute("data-accent")).toBe(false);
    expect(localStorage.getItem("hp-accent")).toBeNull();
    page.unmount();
  });

  it("Auth ModeToggle uses semantic theme tokens instead of hardcoded #fff", () => {
    const page = mountTree(
      <ModeToggle mode="login" onChange={vi.fn()} switches={0} />,
    );
    const buttons = Array.from(
      page.container.querySelectorAll<HTMLButtonElement>("button"),
    );
    expect(buttons[0].style.color).toBe("var(--revi)");
    expect(buttons[1].style.color).toBe("var(--mute)");
    page.unmount();
  });

  it("omits retired dark-look note from Appearance and puts orange stop on sub-page headings", async () => {
    stubSettingsServer([]);
    mockSegment = "appearance";
    const page = mountTree(
      <SettingsShell>
        <SettingsGroupPanel group="appearance" />
      </SettingsShell>,
    );
    await flush();

    expect(page.container.textContent?.toLowerCase()).not.toContain(
      "dark look",
    );
    const h1 = page.container.querySelector(".hp-settings__head h1");
    expect(h1?.textContent).toBe("Appearance.");
    expect(h1?.querySelector(".hp-dot")).not.toBeNull();
    page.unmount();
  });

  it("allows clearing Display Name back to empty string and PATCHes it", async () => {
    const calls: { method: string; path: string; body?: unknown }[] = [];
    stubSettingsServer(calls);
    mockSegment = "account";
    const page = mountTree(
      <SettingsShell>
        <SettingsGroupPanel group="account" />
      </SettingsShell>,
    );
    await flush();

    const input = page.container.querySelector<HTMLInputElement>(
      'input[aria-label="Name"], input[placeholder*="name" i], input[value="Tess"]',
    )!;
    expect(input).not.toBeNull();
    const setValue = Object.getOwnPropertyDescriptor(
      HTMLInputElement.prototype,
      "value",
    )!.set!;
    await act(async () => {
      setValue.call(input, "");
      input.dispatchEvent(new Event("input", { bubbles: true }));
      input.dispatchEvent(new Event("change", { bubbles: true }));
    });
    await flush();

    const saveBtn = Array.from(
      page.container.querySelectorAll<HTMLButtonElement>("button"),
    ).find((b) => b.textContent?.trim() === "Save")!;
    expect(saveBtn).not.toBeNull();
    expect(saveBtn.disabled).toBe(false);
    await act(async () => {
      saveBtn.click();
    });
    await flush();

    expect(calls).toContainEqual({
      method: "PATCH",
      path: "/api/auth/me",
      body: { display_name: "" },
    });
    page.unmount();
  });

  it("omits trailing separator on Devices without IP, makes What rings tappable, and styles About Pen with weight 300", async () => {
    stubSettingsServer([]);
    mockSegment = "privacy";
    const priv = mountTree(<SettingsGroupPanel group="privacy" />);
    await flush();
    expect(priv.container.textContent).toContain("Android phone");
    expect(priv.container.textContent).toContain("Signed-in devices · 1 of 16");
    expect(priv.container.textContent).not.toContain("· This device ·");
    expect(priv.container.textContent).not.toMatch(/This device\s*·\s*$/);
    priv.unmount();

    mockSegment = "notifications";
    const notif = mountTree(<SettingsGroupPanel group="notifications" />);
    await flush();
    const ringButtons = Array.from(
      notif.container.querySelectorAll<HTMLButtonElement>("button"),
    );
    expect(ringButtons.some((b) => b.textContent?.includes("Morning"))).toBe(
      true,
    );
    expect(ringButtons.some((b) => b.textContent?.includes("Stretch"))).toBe(
      true,
    );
    notif.unmount();

    mockSegment = "about";
    const about = mountTree(<SettingsGroupPanel group="about" />);
    await flush();
    const penSpan = Array.from(about.container.querySelectorAll("span")).find(
      (s) => s.textContent?.trim() === "Pen",
    );
    expect(penSpan).not.toBeNull();
    expect(penSpan?.style.fontWeight).toBe("300");
    about.unmount();
  });

  it("removes redundant bottom account switch button in AuthForm and labels Name (optional)", async () => {
    const flow = {
      mode: "signup",
      switches: 0,
      email: "",
      name: "",
      password: "",
      setEmail: vi.fn(),
      setName: vi.fn(),
      setPassword: vi.fn(),
      switchMode: vi.fn(),
      submit: vi.fn(),
      busy: false,
      error: null,
      existingEmail: false,
      unverifiedEmail: null,
      registered: null,
      features: { registration: true, email: true },
      canSignUp: true,
      login: {
        isSuccess: false,
        isPending: false,
        isError: false,
        error: null,
      },
      signUp: {
        isSuccess: false,
        isPending: false,
        isError: false,
        error: null,
      },
      server: { ok: true, rechecking: false, check: vi.fn() },
      refs: {
        emailRef: { current: null },
        nameRef: { current: null },
        passwordRef: { current: null },
      },
    } as unknown as AuthFlowState;

    const page = mountTree(<AuthForm flow={flow} />);
    await flush();

    expect(page.container.textContent).toContain("Name (optional)");
    expect(page.container.textContent).toContain("One small habit a day.");
    expect(page.container.textContent).not.toContain("Free to start.");
    expect(page.container.textContent).not.toContain("Create new account");
    expect(page.container.textContent).not.toContain(
      "I already have an account",
    );
    page.unmount();
  });

  it("Settings › About links Privacy (no external arrow), Terms, Help, support email, and Web licences", async () => {
    stubSettingsServer([]);
    mockSegment = "about";
    const about = mountTree(<SettingsGroupPanel group="about" />);
    await flush();

    const text = about.container.textContent ?? "";
    expect(text).not.toContain("only in the Android app");
    expect(text).not.toContain("The full licence list is in the Android app");

    const privacyLink = about.container.querySelector('a[href="/privacy"]');
    expect(privacyLink).not.toBeNull();
    expect(privacyLink?.querySelector("svg")).toBeNull();
    expect(about.container.querySelector('a[href="/terms"]')).not.toBeNull();
    expect(about.container.querySelector('a[href="/help"]')).not.toBeNull();
    expect(
      about.container.querySelector('a[href="mailto:support@habitspen.com"]'),
    ).not.toBeNull();

    const licBtn = Array.from(
      about.container.querySelectorAll<HTMLButtonElement>("button"),
    ).find((b) => b.textContent?.includes("open-source licences"));
    expect(licBtn).not.toBeNull();
    await act(async () => {
      licBtn!.click();
    });
    await flush();
    expect(document.body.textContent).toContain("Next.js");
    expect(document.body.textContent).toContain("SIL Open Font License");
    about.unmount();
  });
});
