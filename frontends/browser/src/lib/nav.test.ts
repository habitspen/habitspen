import { describe, expect, it } from "vitest";
import {
  activeIndex,
  DESTINATIONS,
  isActive,
  isPublicPath,
  siteHostAction,
  skipsWhenSignedIn,
} from "./nav";

describe("isActive", () => {
  it("matches Today on the home page and /today", () => {
    expect(isActive("/", "/")).toBe(true);
    expect(isActive("/today", "/")).toBe(true);
    expect(isActive("/today/", "/")).toBe(true);
    expect(isActive("/habits", "/")).toBe(false);
    expect(isActive("/stats", "/")).toBe(false);
  });

  it("matches a destination and the pages under it", () => {
    expect(isActive("/habits", "/habits")).toBe(true);
    expect(isActive("/habits/abc-123", "/habits")).toBe(true);
    expect(isActive("/habits/", "/habits")).toBe(true);
    expect(isActive("/settings", "/settings")).toBe(true);
  });

  it("is not fooled by a longer name that starts the same", () => {
    expect(isActive("/habits-archive", "/habits")).toBe(false);
    expect(isActive("/statsy", "/stats")).toBe(false);
  });
});

describe("activeIndex", () => {
  it("is the position of the page's destination", () => {
    expect(activeIndex("/")).toBe(0);
    expect(activeIndex("/habits")).toBe(1);
    expect(activeIndex("/habits/abc-123")).toBe(1);
    expect(activeIndex("/journal")).toBe(2);
    expect(activeIndex("/stats")).toBe(3);
    expect(activeIndex("/settings")).toBe(4);
  });

  it("is -1 for a page that belongs to none", () => {
    expect(activeIndex("/login")).toBe(-1);
    expect(activeIndex("/nope/deeper")).toBe(-1);
  });

  it("is the destination just pressed, until its page arrives", () => {
    expect(activeIndex("/", "/stats")).toBe(3);
    expect(activeIndex("/", "/journal")).toBe(2);
    expect(activeIndex("/habits/abc-123", "/")).toBe(0);
    expect(activeIndex("/stats", null)).toBe(3);
  });

  it("selects exactly one destination for each of them", () => {
    expect(DESTINATIONS.map((d) => d.label)).toEqual([
      "Today",
      "Tiles",
      "Journal",
      "Stats",
      "Settings",
    ]);
    expect(DESTINATIONS.map((d) => d.href)).toEqual([
      "/",
      "/habits",
      "/journal",
      "/stats",
      "/settings",
    ]);
    for (const [index, destination] of DESTINATIONS.entries()) {
      expect(activeIndex(destination.href)).toBe(index);
      const matches = DESTINATIONS.filter((other) =>
        isActive(destination.href, other.href),
      );
      expect(matches).toHaveLength(1);
    }
  });
});

describe("pages for visitors who aren't signed in", () => {
  it("lets them reach the account pages", () => {
    for (const path of [
      "/login",
      "/signup",
      "/forgot-password",
      "/verify-email",
      "/reset-password",
      "/confirm-email",
      "/delete-account",
      "/delete-account/",
      "/not-me",
      "/not-signed-up",
      "/privacy",
      "/terms",
      "/help",
      "/android",
      "/site",
    ])
      expect(isPublicPath(path), path).toBe(true);
  });

  it("keeps the app's own pages for signed-in visitors", () => {
    for (const path of [
      "/",
      "/habits",
      "/habits/abc",
      "/journal",
      "/stats",
      "/settings",
      "/oauth/authorize",
    ])
      expect(isPublicPath(path), path).toBe(false);
    expect(isPublicPath("/signup-extra")).toBe(false);
    expect(isPublicPath("/login/x")).toBe(false);
  });

  it("sends signed-in visitors past signing in or up, but not past the links", () => {
    expect(skipsWhenSignedIn("/login")).toBe(true);
    expect(skipsWhenSignedIn("/login", "?switch=1")).toBe(false);
    expect(skipsWhenSignedIn("/signup/")).toBe(false);
    // A signed-in browser opens these from email too (a new address, say).
    for (const path of [
      "/confirm-email",
      "/verify-email",
      "/delete-account",
      "/not-me",
      "/not-signed-up",
      // Signed-in people read the privacy policy from Settings.
      "/privacy",
      "/terms",
      "/help",
      "/site",
    ])
      expect(skipsWhenSignedIn(path), path).toBe(false);
  });
});

describe("siteHostAction", () => {
  it("leaves web.habitspen.com and local dev hosts to normal app routing", () => {
    expect(siteHostAction("web.habitspen.com", "/")).toBeNull();
    expect(siteHostAction("localhost:3005", "/")).toBeNull();
    expect(siteHostAction("127.0.0.1:13000", "/login")).toBeNull();
    expect(siteHostAction(null, "/")).toBeNull();
  });

  it("rewrites habitspen.com/ to /site and allows the information pages", () => {
    expect(siteHostAction("habitspen.com", "/")).toEqual({
      type: "rewrite",
      pathname: "/site",
    });
    for (const path of [
      "/privacy",
      "/terms",
      "/help",
      "/android",
      "/robots.txt",
      "/sitemap.xml",
    ]) {
      expect(siteHostAction("habitspen.com:443", path), path).toEqual({
        type: "allow",
      });
    }
    expect(siteHostAction("habitspen.com", "/unknown-page")).toEqual({
      type: "allow",
    });
  });

  it("redirects app paths on habitspen.com to web.habitspen.com", () => {
    expect(siteHostAction("habitspen.com", "/login")).toEqual({
      type: "redirect",
      destination: "https://web.habitspen.com/login",
    });
    expect(siteHostAction("habitspen.com", "/signup", "?next=/stats")).toEqual({
      type: "redirect",
      destination: "https://web.habitspen.com/signup?next=/stats",
    });
    expect(siteHostAction("habitspen.com", "/delete-account")).toEqual({
      type: "redirect",
      destination: "https://web.habitspen.com/delete-account",
    });
    expect(siteHostAction("habitspen.com", "/today")).toEqual({
      type: "redirect",
      destination: "https://web.habitspen.com/today",
    });
    expect(siteHostAction("habitspen.com", "/journal")).toEqual({
      type: "redirect",
      destination: "https://web.habitspen.com/journal",
    });
    expect(siteHostAction("habitspen.com", "/habits/abc-123")).toEqual({
      type: "redirect",
      destination: "https://web.habitspen.com/habits/abc-123",
    });
    expect(siteHostAction("habitspen.com", "/settings/privacy")).toEqual({
      type: "redirect",
      destination: "https://web.habitspen.com/settings/privacy",
    });
    expect(
      siteHostAction("habitspen.com", "/oauth/authorize", "?client_id=abc"),
    ).toEqual({
      type: "redirect",
      destination: "https://web.habitspen.com/oauth/authorize?client_id=abc",
    });
  });

  it("redirects www.habitspen.com to habitspen.com", () => {
    expect(siteHostAction("www.habitspen.com", "/privacy")).toEqual({
      type: "redirect",
      destination: "https://habitspen.com/privacy",
    });
  });
});
