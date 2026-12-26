import { describe, expect, it } from "vitest";
import { boot, bootScript, STARTUP } from "./startup-boot";
import { fakeBrowser, type FakeBrowserOptions } from "./testing/fake-browser";

/** Loads a page: what the script in <head> does before the first paint. */
function load(options: FakeBrowserOptions = {}) {
  const browser = fakeBrowser(options);
  boot(STARTUP);
  return browser;
}

describe("what is restored before the first paint", () => {
  it("applies valid saved themes and syncs theme-color meta", () => {
    const expected: Record<string, string> = {
      light: "#ffffff",
      dark: "#0a0a0a",
      black: "#000000",
      glass: "#0b0b10",
    };
    for (const [theme, color] of Object.entries(expected)) {
      const page = load({
        path: "/",
        storage: { "hp-theme": theme },
        metaThemeColor: "#ffffff",
      });
      expect(page.attributes.get("data-theme"), theme).toBe(theme);
      expect(page.themeColor, theme).toBe(color);
    }
  });

  it("falls back to light when theme storage is missing or invalid", () => {
    const empty = load({ path: "/" });
    expect(empty.attributes.get("data-theme")).toBe("light");
    expect(empty.themeColor).toBe("#ffffff");

    for (const bad of ["neon", "midnight", "", "DARK"]) {
      const page = load({ path: "/", storage: { "hp-theme": bad } });
      expect(page.attributes.get("data-theme"), bad).toBe("light");
      expect(page.themeColor, bad).toBe("#ffffff");
    }
  });

  it("forces light on marketing (/site, habitspen.com) and public info pages (U4)", () => {
    for (const path of [
      "/site",
      "/privacy",
      "/terms",
      "/help",
      "/android",
      "/privacy/",
    ]) {
      const page = load({ path, storage: { "hp-theme": "glass" } });
      expect(page.attributes.get("data-theme"), path).toBe("light");
      expect(page.themeColor, path).toBe("#ffffff");
    }
    const marketing = load({
      path: "/",
      hostname: "habitspen.com",
      storage: { "hp-theme": "black" },
    });
    expect(marketing.attributes.get("data-theme")).toBe("light");
    expect(marketing.themeColor).toBe("#ffffff");
  });

  it("applies saved theme on signed-out account pages too (U4)", () => {
    for (const path of [
      "/login",
      "/signup",
      "/forgot-password",
      "/oauth/authorize",
    ]) {
      const page = load({ path, storage: { "hp-theme": "dark" } });
      expect(page.attributes.get("data-theme"), path).toBe("dark");
      expect(page.themeColor, path).toBe("#0a0a0a");
    }
  });

  it("marks the page when this browser asked for less motion", () => {
    const page = load({ path: "/", storage: { motion: "reduce" } });
    expect(page.attributes.get("data-motion")).toBe("reduce");
  });

  it("does it on every page, the signed-out ones too", () => {
    for (const path of ["/login", "/stats", "/settings/appearance", "/nope"]) {
      const page = load({ path, storage: { motion: "reduce" } });
      expect(page.attributes.get("data-motion")).toBe("reduce");
    }
  });

  it("leaves data-motion alone otherwise, or for a value it does not know", () => {
    expect(load({ path: "/" }).attributes.has("data-motion")).toBe(false);
    expect(
      load({ path: "/", storage: { motion: "sideways" } }).attributes.has(
        "data-motion",
      ),
    ).toBe(false);
  });

  it("falls back quietly to light when the browser blocks storage", () => {
    const page = load({ path: "/", storageBlocked: true });
    expect(page.attributes.get("data-theme")).toBe("light");
    expect(page.attributes.has("data-motion")).toBe(false);
  });
});

describe("what the old dark look left in the browser", () => {
  it("is removed: accent, sidebar, background, and the old animation's keys", () => {
    const page = load({
      path: "/",
      storage: {
        accent: "rose",
        sidebar: "collapsed",
        "auth-gradient": "sunset",
        "last-active-at": String(Date.now()),
        "startup-owed": "1",
        motion: "reduce",
        celebrations: "off",
        "hp-theme": "dark",
      },
    });
    expect([...page.storage.keys()].sort()).toEqual([
      "celebrations",
      "hp-theme",
      "motion",
    ]);
    expect(page.attributes.has("data-accent")).toBe(false);
    expect(page.attributes.has("data-sidebar")).toBe(false);
    expect(page.attributes.has("data-auth-gradient")).toBe(false);
  });
});

describe("the accent colour before the first paint", () => {
  it("is put on <html> for a saved Blue, Green or Magenta", () => {
    for (const accent of ["blue", "green", "magenta"]) {
      for (const path of ["/", "/login"]) {
        const page = load({ path, storage: { "hp-accent": accent } });
        expect(page.attributes.get("data-accent"), accent).toBe(accent);
      }
    }
  });

  it("stays Orange with nothing saved, Orange saved or an unknown value", () => {
    for (const value of [undefined, "orange", "rose", "BLUE", ""]) {
      const page = load({
        path: "/",
        storage: value === undefined ? {} : { "hp-accent": value },
      });
      expect(page.attributes.has("data-accent"), value).toBe(false);
    }
  });

  it("never colours habitspen.com or the public info pages", () => {
    const storage = { "hp-accent": "blue" };
    for (const path of ["/site", "/privacy", "/terms", "/help", "/android"]) {
      expect(load({ path, storage }).attributes.has("data-accent")).toBe(false);
    }
    const marketing = load({ path: "/", hostname: "habitspen.com", storage });
    expect(marketing.attributes.has("data-accent")).toBe(false);
  });

  it("is applied by the inline script on its own", () => {
    const browser = fakeBrowser({
      path: "/stats",
      storage: { "hp-accent": "magenta" },
    });
    new Function(bootScript)();
    expect(browser.attributes.get("data-accent")).toBe("magenta");
  });
});

describe("no startup animation (the owner's choice, 26 November 2026)", () => {
  it("never puts one up, even after a night away", () => {
    for (const path of ["/", "/login", "/stats", "/habits/abc-123"]) {
      const page = load({
        path,
        storage: {
          "last-active-at": String(Date.now() - 30 * 60 * 60 * 1000),
          "startup-owed": "1",
        },
      });
      expect(page.attributes.has("data-splash")).toBe(false);
    }
  });
});

describe("the inline script", () => {
  it("stands entirely on its own", () => {
    const browser = fakeBrowser({
      path: "/login",
      storage: { motion: "reduce", "hp-theme": "glass", accent: "rose" },
    });
    new Function(bootScript)();
    expect(browser.attributes.get("data-theme")).toBe("glass");
    expect(browser.themeColor).toBe("#0b0b10");
    expect(browser.attributes.get("data-motion")).toBe("reduce");
    expect(browser.storage.has("accent")).toBe(false);
  });

  it("is small enough to sit in every page", () => {
    expect(bootScript.length).toBeLessThan(2200);
  });
});
