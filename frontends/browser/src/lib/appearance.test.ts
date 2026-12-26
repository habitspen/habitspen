import { afterEach, describe, expect, it } from "vitest";
import {
  ACCENT_KEY,
  accentChoice,
  activeTheme,
  celebrationsOn,
  clearPreviewTheme,
  followMotionChoice,
  followThemeChoice,
  getPreviewTheme,
  isForcedLightPath,
  motionChoice,
  motionReduced,
  parseTheme,
  resetAppearanceMemory,
  resolveActiveTheme,
  selectTheme,
  setAccentChoice,
  setCelebrations,
  setMotionChoice,
  setThemeChoice,
  syncDocumentAccent,
  THEME_KEY,
  themeChoice,
} from "./appearance";
import { fakeBrowser } from "./testing/fake-browser";

afterEach(() => {
  resetAppearanceMemory();
});

describe("Settings › Appearance: 4-theme engine (all unlocked)", () => {
  it("defaults to light and parses valid themes only", () => {
    fakeBrowser();
    expect(themeChoice()).toBe("light");
    expect(parseTheme("dark")).toBe("dark");
    expect(parseTheme("black")).toBe("black");
    expect(parseTheme("glass")).toBe("glass");
    expect(parseTheme("invalid")).toBe("light");
    expect(parseTheme(null)).toBe("light");
  });

  it("persists all 4 themes under hp-theme and syncs document + meta theme-color", () => {
    const browser = fakeBrowser({ metaThemeColor: "#ffffff" });
    selectTheme("dark");
    expect(browser.storage.get(THEME_KEY)).toBe("dark");
    expect(themeChoice()).toBe("dark");
    expect(activeTheme()).toBe("dark");
    expect(browser.attributes.get("data-theme")).toBe("dark");
    expect(browser.themeColor).toBe("#0a0a0a");

    selectTheme("glass");
    expect(browser.storage.get(THEME_KEY)).toBe("glass");
    expect(getPreviewTheme()).toBeNull();
    expect(activeTheme()).toBe("glass");
    expect(browser.attributes.get("data-theme")).toBe("glass");
    expect(browser.themeColor).toBe("#0b0b10");

    selectTheme("black");
    expect(browser.storage.get(THEME_KEY)).toBe("black");
    expect(activeTheme()).toBe("black");
    expect(browser.attributes.get("data-theme")).toBe("black");
    expect(browser.themeColor).toBe("#000000");
  });

  it("supports transient preview (used by /dev-ui) without writing to localStorage", () => {
    const browser = fakeBrowser({
      path: "/dev-ui",
      storage: { [THEME_KEY]: "light" },
      metaThemeColor: "#ffffff",
    });

    // Navigating away clears preview back to saved theme.
    expect(resolveActiveTheme("light", "glass")).toBe("glass");
    expect(browser.storage.get(THEME_KEY)).toBe("light");
    clearPreviewTheme();
    expect(getPreviewTheme()).toBeNull();
    expect(activeTheme()).toBe("light");
  });

  it("keeps marketing (/site, habitspen.com) and info pages forced light while allowing account pages to follow theme", () => {
    expect(isForcedLightPath("/site")).toBe(true);
    expect(isForcedLightPath("/privacy")).toBe(true);
    expect(isForcedLightPath("/terms")).toBe(true);
    expect(isForcedLightPath("/help")).toBe(true);
    expect(isForcedLightPath("/android")).toBe(true);
    expect(isForcedLightPath("/", "habitspen.com")).toBe(true);
    expect(isForcedLightPath("/", "www.habitspen.com")).toBe(true);

    expect(isForcedLightPath("/", "web.habitspen.com")).toBe(false);
    expect(isForcedLightPath("/login", "web.habitspen.com")).toBe(false);
    expect(isForcedLightPath("/signup", "web.habitspen.com")).toBe(false);
    expect(isForcedLightPath("/oauth/authorize", "web.habitspen.com")).toBe(
      false,
    );
  });

  it("follows another tab's theme change via storage event", () => {
    const browser = fakeBrowser({ path: "/" });
    const stop = followThemeChoice(() => "/");
    browser.storage.set(THEME_KEY, "dark");
    window.dispatchEvent(new Event("storage"));
    expect(browser.attributes.get("data-theme")).toBe("dark");
    expect(browser.themeColor).toBe("#0a0a0a");
    setThemeChoice("light");
    expect(browser.attributes.get("data-theme")).toBe("light");
    stop();
  });
});

describe("Settings › Appearance: accent colour", () => {
  it("is Orange until another is picked, and remembered in this browser", () => {
    const browser = fakeBrowser();
    expect(accentChoice()).toBe("orange");
    for (const accent of ["blue", "green", "magenta"] as const) {
      setAccentChoice(accent);
      expect(accentChoice()).toBe(accent);
      expect(browser.storage.get(ACCENT_KEY)).toBe(accent);
      expect(browser.attributes.get("data-accent")).toBe(accent);
    }
    setAccentChoice("orange");
    expect(accentChoice()).toBe("orange");
    expect(browser.storage.has(ACCENT_KEY)).toBe(false);
    expect(browser.attributes.has("data-accent")).toBe(false);
  });

  it("leaves public pages Orange, and colours again on return", () => {
    const browser = fakeBrowser({ storage: { [ACCENT_KEY]: "green" } });
    syncDocumentAccent("/settings/appearance");
    expect(browser.attributes.get("data-accent")).toBe("green");
    syncDocumentAccent("/privacy");
    expect(browser.attributes.has("data-accent")).toBe(false);
    syncDocumentAccent("/");
    expect(browser.attributes.get("data-accent")).toBe("green");
  });

  it("follows a change made in another tab", () => {
    const browser = fakeBrowser({ path: "/" });
    const stop = followThemeChoice(() => "/");
    browser.storage.set(ACCENT_KEY, "magenta");
    window.dispatchEvent(new Event("storage"));
    expect(browser.attributes.get("data-accent")).toBe("magenta");
    stop();
  });
});

describe("Settings › Appearance: celebrations and motion", () => {
  it("celebrates by default, and remembers switching it off and on", () => {
    const browser = fakeBrowser();
    expect(celebrationsOn()).toBe(true);
    setCelebrations(false);
    expect(browser.storage.get("celebrations")).toBe("off");
    expect(celebrationsOn()).toBe(false);
    setCelebrations(true);
    expect(browser.storage.has("celebrations")).toBe(false);
    expect(celebrationsOn()).toBe(true);
  });

  it("follows the device by default", () => {
    fakeBrowser();
    expect(motionChoice()).toBe("device");
    expect(motionReduced()).toBe(false);
  });

  it("Reduce motion marks the page at once and is remembered", () => {
    const browser = fakeBrowser();
    setMotionChoice("reduce");
    expect(browser.attributes.get("data-motion")).toBe("reduce");
    expect(browser.storage.get("motion")).toBe("reduce");
    expect(motionReduced()).toBe(true);
    setMotionChoice("device");
    expect(browser.attributes.has("data-motion")).toBe(false);
    expect(browser.storage.has("motion")).toBe(false);
    expect(motionReduced()).toBe(false);
  });

  it("the device asking for less motion is kept still whatever the choice", () => {
    fakeBrowser({ reducedMotion: true });
    expect(motionChoice()).toBe("device");
    expect(motionReduced()).toBe(true);
  });

  it("tells every open page when a choice changes", () => {
    const browser = fakeBrowser();
    setCelebrations(false);
    setMotionChoice("reduce");
    expect(
      browser.events.filter((e) => e === "habits:appearance"),
    ).toHaveLength(2);
  });

  it("follows another tab's motion choice", () => {
    const browser = fakeBrowser();
    const stop = followMotionChoice();
    browser.storage.set("motion", "reduce");
    window.dispatchEvent(new Event("storage"));
    expect(browser.attributes.get("data-motion")).toBe("reduce");
    browser.storage.delete("motion");
    window.dispatchEvent(new Event("storage"));
    expect(browser.attributes.has("data-motion")).toBe(false);
    stop();
  });

  it("keeps working when the browser blocks storage", () => {
    fakeBrowser({ storageBlocked: true });
    expect(themeChoice()).toBe("light");
    expect(celebrationsOn()).toBe(true);
    expect(motionChoice()).toBe("device");
    expect(() => setCelebrations(false)).not.toThrow();
    expect(() => setThemeChoice("dark")).not.toThrow();
  });
});
