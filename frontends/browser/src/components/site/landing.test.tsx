// @vitest-environment happy-dom

import { act, type ReactNode } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import AndroidPage from "@/app/(info)/android/page";
import HelpPage from "@/app/(info)/help/page";
import PrivacyPage from "@/app/(info)/privacy/page";
import TermsPage from "@/app/(info)/terms/page";
import SiteHomePage from "@/app/site/page";
import { SITE_FAQ } from "@/lib/site-faq";
import { getSupportLinks } from "@/lib/support-links";
import { Landing } from "./landing";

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

function mountNode(node: ReactNode) {
  const container = document.createElement("div");
  document.body.appendChild(container);
  let root!: Root;
  act(() => {
    root = createRoot(container);
    root.render(node);
  });
  return {
    container,
    unmount() {
      act(() => root.unmount());
      container.remove();
    },
  };
}

describe("Open-source landing, support links, and info pages", () => {
  beforeEach(() => {
    document.body.innerHTML = "";
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("renders open-source & voluntary support links without pricing/paywalls", () => {
    const { container, unmount } = mountNode(<Landing />);
    const text = container.textContent ?? "";
    expect(text).toContain("100% free & ad-free");
    expect(text).toContain("AGPL-3.0");
    for (const link of getSupportLinks()) {
      expect(container.querySelector(`a[href="${link.href}"]`)).not.toBeNull();
    }
    expect(text).not.toContain("Buy in the Android app");
    unmount();
  });

  it("renders FAQ items and info pages cleanly without Play billing", () => {
    expect(SITE_FAQ.length).toBeGreaterThanOrEqual(5);
    for (const node of [
      <SiteHomePage key="site" />,
      <AndroidPage key="android" />,
      <HelpPage key="help" />,
      <PrivacyPage key="privacy" />,
      <TermsPage key="terms" />,
    ]) {
      const { container, unmount } = mountNode(node);
      const text = container.textContent ?? "";
      expect(text.length).toBeGreaterThan(100);
      expect(text).not.toContain("Google Play subscription");
      unmount();
    }
  });
});
