// @vitest-environment happy-dom

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, type ReactNode } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import TodayLoading from "@/app/(app)/today/loading";
import AccountLayout from "@/app/(account)/layout";
import InfoLayout from "@/app/(info)/layout";
import { Landing } from "@/components/site/landing";
import { dismissHpToast, showHpToast } from "@/lib/hp-toast";
import { OUTDATED_EVENT } from "@/lib/version";
import { HpFrame } from "./hp-frame";
import { UpdateRequired } from "./update-required";

(globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;

let pathname = "/";
vi.mock("next/navigation", () => ({
  usePathname: () => pathname,
  useRouter: () => ({ push: vi.fn(), replace: vi.fn(), prefetch: vi.fn() }),
  useSearchParams: () => new URLSearchParams(""),
  useSelectedLayoutSegment: () => null,
}));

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

let root: Root;
let container: HTMLDivElement;
let client: QueryClient;

function render(node: ReactNode) {
  client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  container = document.createElement("div");
  document.body.appendChild(container);
  act(() => {
    root = createRoot(container);
    root.render(
      <QueryClientProvider client={client}>{node}</QueryClientProvider>,
    );
  });
}

async function settle() {
  for (let i = 0; i < 5; i++) {
    await act(async () => {
      await new Promise((r) => setTimeout(r, 0));
    });
  }
}

beforeEach(() => {
  pathname = "/";
  vi.stubGlobal(
    "fetch",
    vi.fn(
      async () =>
        new Response(
          JSON.stringify({
            id: "u1",
            email: "tess@example.com",
            display_name: "Tess",
          }),
          { status: 200, headers: { "content-type": "application/json" } },
        ),
    ),
  );
});

afterEach(() => {
  act(() => dismissHpToast());
  act(() => root.unmount());
  client.clear();
  container.remove();
  vi.unstubAllGlobals();
  document.body.innerHTML = "";
});

describe("The signed-in frame: one main landmark, a labelled bottom bar", () => {
  it("has exactly one <main> and one #content when Today's loading skeleton is inside", async () => {
    render(
      <HpFrame signedIn selected={0} onPress={() => {}}>
        <TodayLoading />
      </HpFrame>,
    );
    await settle();
    expect(document.querySelectorAll("main")).toHaveLength(1);
    expect(document.querySelectorAll("#content")).toHaveLength(1);
    expect(document.querySelector("main")!.id).toBe("content");
    // The skeleton is still announced as loading.
    expect(document.querySelector('[aria-label="Loading"]')).not.toBeNull();
  });

  it("shows a 14px label under every tab with Tiles label, sliding icon indicator, blur strip, and pop only on tab change", async () => {
    render(
      <HpFrame signedIn selected={2} onPress={() => {}}>
        <p>Journal</p>
      </HpFrame>,
    );
    await settle();
    const bar = document.querySelector<HTMLElement>("nav.hp-bnav")!;
    const links = Array.from(bar.querySelectorAll("a"));
    expect(links.map((a) => a.getAttribute("aria-label"))).toEqual([
      "Today",
      "Tiles",
      "Journal",
      "Stats",
      "Settings",
    ]);
    expect(
      links.map((a) => a.querySelector(".hp-bnav__label")?.textContent),
    ).toEqual(["Today", "Tiles", "Journal", "Stats", "Settings"]);
    expect(links.map((a) => a.getAttribute("aria-current"))).toEqual([
      null,
      null,
      "page",
      null,
      null,
    ]);
    expect(bar.querySelector(".hp-bnav__ind")).not.toBeNull();
    expect(document.querySelector(".hp-navblur")).not.toBeNull();
    expect(bar.querySelector(".hp-bnav__dot")).toBeNull();
    // No .is-pop animation on initial mount.
    expect(bar.querySelector(".is-pop")).toBeNull();

    // Switching tabs triggers .is-pop only on the newly selected tab.
    act(() => {
      root.render(
        <QueryClientProvider client={client}>
          <HpFrame signedIn selected={1} onPress={() => {}}>
            <p>Tiles</p>
          </HpFrame>
        </QueryClientProvider>,
      );
    });
    const updatedLinks = Array.from(bar.querySelectorAll("a"));
    expect(updatedLinks[1].className).toContain("is-pop");
    expect(updatedLinks[1].className).toContain("is-on");
    expect(updatedLinks[2].className).not.toContain("is-pop");

    // The desktop rail keeps icons only, logo tile, and initials avatar.
    const rail = document.querySelector("nav.hp-rail")!;
    expect(rail.querySelector(".hp-bnav__label")).toBeNull();
    expect(rail.querySelector(".hp-rail__logo")).not.toBeNull();
    expect(rail.querySelector(".hp-rail__me")?.textContent).toBe("T");
  });

  it("keeps its live regions in the page, and the toast sits low on a Settings group page", async () => {
    pathname = "/settings/account";
    render(
      <HpFrame signedIn selected={3} onPress={() => {}}>
        <p>Account</p>
      </HpFrame>,
    );
    await settle();
    expect(document.querySelector('[role="status"]')).not.toBeNull();
    expect(document.querySelector('[role="alert"]')).not.toBeNull();
    expect(document.querySelector("nav.hp-bnav")!.className).toContain(
      "is-hidden",
    );
    act(() => showHpToast("Saved"));
    expect(
      document.querySelector(".hp-toast")!.getAttribute("data-bar-hidden"),
    ).toBe("true");
  });
});

describe("Skip links and landmarks on the signed-out pages", () => {
  it("the website has a skip link to its main", () => {
    render(<Landing />);
    const skip = document.querySelector<HTMLAnchorElement>("a.hp-skip");
    expect(skip?.getAttribute("href")).toBe("#content");
    const main = document.querySelector("main")!;
    expect(main.id).toBe("content");
    expect(main.tabIndex).toBe(-1);
    expect(document.querySelectorAll("main")).toHaveLength(1);
  });

  it("the information pages have a skip link to their main", () => {
    render(
      <InfoLayout>
        <h1>Privacy</h1>
      </InfoLayout>,
    );
    expect(document.querySelector("a.hp-skip")?.getAttribute("href")).toBe(
      "#content",
    );
    const main = document.querySelector("main")!;
    expect(main.id).toBe("content");
    expect(main.tabIndex).toBe(-1);
    expect(document.querySelectorAll("main")).toHaveLength(1);
  });

  it("the account pages have a skip link to an anchor inside the frame's main", () => {
    render(
      <AccountLayout>
        <h1>Log in</h1>
      </AccountLayout>,
    );
    expect(document.querySelector("a.hp-skip")?.getAttribute("href")).toBe(
      "#content",
    );
    const target = document.querySelector<HTMLElement>("#content")!;
    expect(target.tabIndex).toBe(-1);
    expect(document.querySelectorAll("main")).toHaveLength(1);
    expect(document.querySelector("main")!.contains(target)).toBe(true);
    // The page follows the anchor within the card.
    expect(target.nextElementSibling?.textContent).toBe("Log in");
  });
});

describe("UpdateRequired is a real modal dialog", () => {
  it("makes the rest of the page inert, traps Tab, keeps focus on Reload, restores on unmount", async () => {
    render(
      <>
        <div id="app">
          <button type="button" id="behind">
            Behind
          </button>
        </div>
        <UpdateRequired />
      </>,
    );
    expect(document.querySelector('[role="alertdialog"]')).toBeNull();
    act(() => {
      window.dispatchEvent(new Event(OUTDATED_EVENT));
    });
    await settle();
    const dialog = document.querySelector<HTMLElement>('[role="alertdialog"]')!;
    expect(dialog).not.toBeNull();
    const reload = dialog.querySelector<HTMLButtonElement>("button")!;
    expect(reload.textContent).toBe("Reload");
    expect(document.activeElement).toBe(reload);
    expect(document.querySelector<HTMLElement>("#app")!.inert).toBe(true);

    // Tab and Shift+Tab stay on the one button.
    for (const shiftKey of [false, true]) {
      const event = new KeyboardEvent("keydown", {
        key: "Tab",
        shiftKey,
        bubbles: true,
        cancelable: true,
      });
      act(() => {
        document.dispatchEvent(event);
      });
      expect(event.defaultPrevented).toBe(true);
      expect(document.activeElement).toBe(reload);
    }

    act(() => root.unmount());
    expect(document.querySelector<HTMLElement>("#app")).toBeNull();
    // What it made inert is released (the container itself is the sibling here).
    expect(document.body.querySelectorAll("[inert]")).toHaveLength(0);
    root = createRoot(container);
  });
});
