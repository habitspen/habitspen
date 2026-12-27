"use client";

import { useSyncExternalStore } from "react";
import { isMarketingHost } from "./nav";

// Settings › Appearance (remembered per browser, surviving sign-out):
//
// - Theme (U4): "light" (Grey mist), "dark" (Graphite), "black" (OLED),
//   and "glass" (Liquid Glass), persisted under "hp-theme".
//   Marketing (/site) and info pages (/privacy, /terms, /help, /android)
//   stay forced to light.
// - Accent colour: Orange (default), Blue, Green or Magenta, persisted under
//   "hp-accent"; <html data-accent> unless Orange, and never on forced-light
//   pages.
// - Celebrations: whether Today plays the 100% celebration.
// - Motion: "Match my device" or "Reduce motion" (sets data-motion="reduce").

/** localStorage keys; motion and theme keys are also in lib/startup-boot.ts (STARTUP). */
export const CELEBRATIONS_KEY = "celebrations";
export const MOTION_KEY = "motion";
export const THEME_KEY = "hp-theme";
export const ACCENT_KEY = "hp-accent";

export type MotionChoice = "device" | "reduce";
export type ThemeId = "light" | "dark" | "black" | "glass";
export type AccentId = "orange" | "blue" | "green" | "magenta";

/** The names and order of the Android app (HpAccentId, app_controller.dart). */
export const ACCENTS: readonly { id: AccentId; name: string }[] = [
  { id: "orange", name: "Orange" },
  { id: "blue", name: "Blue" },
  { id: "green", name: "Green" },
  { id: "magenta", name: "Magenta" },
];

export const ALL_THEMES: readonly ThemeId[] = [
  "light",
  "dark",
  "black",
  "glass",
];

export const THEME_META_COLORS: Readonly<Record<ThemeId, string>> = {
  light: "#ffffff",
  dark: "#0a0a0a",
  black: "#000000",
  glass: "#0b0b10",
};

const FORCED_LIGHT_PATHS = new Set<string>([
  "/site",
  "/privacy",
  "/terms",
  "/help",
  "/android",
]);

const CHANGE = "habits:appearance";

// In-memory only: transient theme preview (used by /dev-ui).
let previewTheme: ThemeId | null = null;

function emit(): void {
  if (typeof window !== "undefined") {
    window.dispatchEvent(new Event(CHANGE));
  }
}

function read(key: string): string | null {
  try {
    return window.localStorage.getItem(key);
  } catch {
    return null;
  }
}

function write(key: string, value: string | null): void {
  try {
    if (value === null) window.localStorage.removeItem(key);
    else window.localStorage.setItem(key, value);
  } catch {}
  emit();
}

export function parseTheme(value: string | null | undefined): ThemeId {
  if (
    value === "light" ||
    value === "dark" ||
    value === "black" ||
    value === "glass"
  ) {
    return value;
  }
  return "light";
}

export function parseAccent(value: string | null | undefined): AccentId {
  return ACCENTS.find((a) => a.id === value)?.id ?? "orange";
}

export function isForcedLightPath(
  pathname: string,
  host?: string | null,
): boolean {
  if (isMarketingHost(host)) return true;
  const path = pathname.length > 1 ? pathname.replace(/\/+$/, "") : pathname;
  return FORCED_LIGHT_PATHS.has(path);
}

/**
 * Resolves the active theme given saved choice and transient preview.
 */
export function resolveActiveTheme(
  saved: ThemeId,
  preview: ThemeId | null,
): ThemeId {
  if (preview) return preview;
  return saved;
}

/** Writes data-theme onto <html> and syncs <meta name="theme-color">. */
export function applyThemeToDocument(theme: ThemeId): void {
  if (typeof document === "undefined") return;
  document.documentElement.setAttribute("data-theme", theme);
  try {
    const color = THEME_META_COLORS[theme];
    let meta =
      typeof document.querySelector === "function"
        ? document.querySelector('meta[name="theme-color"]')
        : null;
    if (
      !meta &&
      typeof document.createElement === "function" &&
      document.head
    ) {
      meta = document.createElement("meta");
      meta.setAttribute("name", "theme-color");
      document.head.appendChild(meta);
    }
    if (meta) meta.setAttribute("content", color);
  } catch {}
}

/** Writes data-accent onto <html>; Orange needs none (globals.css). */
export function applyAccentToDocument(accent: AccentId): void {
  if (typeof document === "undefined") return;
  if (accent === "orange") {
    document.documentElement.removeAttribute("data-accent");
  } else {
    document.documentElement.setAttribute("data-accent", accent);
  }
}

function onForcedLightPage(pathname?: string): boolean {
  const path =
    pathname ??
    (typeof window !== "undefined" ? (window.location?.pathname ?? "/") : "/");
  const host =
    typeof window !== "undefined" ? (window.location?.hostname ?? null) : null;
  return isForcedLightPath(path, host);
}

function currentDocumentTheme(pathname?: string): ThemeId {
  if (onForcedLightPage(pathname)) return "light";
  return resolveActiveTheme(themeChoice(), previewTheme);
}

/** Persisted theme choice from localStorage ("hp-theme"), defaulting to "light". */
export function themeChoice(): ThemeId {
  return parseTheme(read(THEME_KEY));
}

/** Persists a theme choice to localStorage and clears any transient preview. */
export function setThemeChoice(theme: ThemeId): void {
  previewTheme = null;
  write(THEME_KEY, theme);
  applyThemeToDocument(currentDocumentTheme());
}

/** Persisted accent choice ("hp-accent"), defaulting to "orange". */
export function accentChoice(): AccentId {
  return parseAccent(read(ACCENT_KEY));
}

/** Persists an accent choice and colours the page at once. */
export function setAccentChoice(accent: AccentId): void {
  write(ACCENT_KEY, accent === "orange" ? null : accent);
  syncDocumentAccent();
}

/**
 * Puts the saved accent on the page. Reads storage itself, not a render's
 * value: hydration renders with the default first, which would flash orange.
 */
export function syncDocumentAccent(pathname?: string): void {
  applyAccentToDocument(
    onForcedLightPage(pathname) ? "orange" : accentChoice(),
  );
}

/** Transient in-memory theme preview for the design preview page (never persisted to localStorage). */
export function getPreviewTheme(): ThemeId | null {
  return previewTheme;
}

export function setPreviewTheme(theme: ThemeId | null): void {
  if (previewTheme === theme) return;
  previewTheme = theme;
  applyThemeToDocument(currentDocumentTheme());
  emit();
}

export function clearPreviewTheme(): void {
  if (previewTheme === null) return;
  previewTheme = null;
  applyThemeToDocument(currentDocumentTheme());
  emit();
}

export function selectTheme(theme: ThemeId): void {
  setThemeChoice(theme);
}

/** Returns the active resolved theme right now (non-hook). */
export function activeTheme(): ThemeId {
  return resolveActiveTheme(themeChoice(), previewTheme);
}

/** Resets in-memory preview (used in tests). */
export function resetAppearanceMemory(): void {
  previewTheme = null;
}

/** Whether Today celebrates a perfect day (on unless switched off here). */
export function celebrationsOn(): boolean {
  return read(CELEBRATIONS_KEY) !== "off";
}

export function setCelebrations(on: boolean): void {
  write(CELEBRATIONS_KEY, on ? null : "off");
}

export function motionChoice(): MotionChoice {
  return read(MOTION_KEY) === "reduce" ? "reduce" : "device";
}

export function setMotionChoice(choice: MotionChoice): void {
  const root = document.documentElement;
  if (choice === "reduce") root.setAttribute("data-motion", "reduce");
  else root.removeAttribute("data-motion");
  write(MOTION_KEY, choice === "reduce" ? "reduce" : null);
}

/**
 * Whether to keep still: the device asks for less motion, or this browser
 * chose "Reduce motion". Code that moves things itself (a count-up, a
 * carousel's glide) asks this instead of the media query alone.
 */
export function motionReduced(): boolean {
  if (document.documentElement.getAttribute("data-motion") === "reduce")
    return true;
  return window.matchMedia("(prefers-reduced-motion: reduce)").matches;
}

function subscribe(onChange: () => void): () => void {
  // Another tab changing a choice fires "storage" here.
  window.addEventListener(CHANGE, onChange);
  window.addEventListener("storage", onChange);
  return () => {
    window.removeEventListener(CHANGE, onChange);
    window.removeEventListener("storage", onChange);
  };
}

export function useThemeChoice(): ThemeId {
  return useSyncExternalStore(subscribe, themeChoice, () => "light");
}

export function useAccentChoice(): AccentId {
  return useSyncExternalStore(subscribe, accentChoice, () => "orange");
}

export function usePreviewTheme(): ThemeId | null {
  return useSyncExternalStore(subscribe, getPreviewTheme, () => null);
}

/**
 * Active theme for rendering & document sync.
 */
export function useActiveTheme(): ThemeId {
  const saved = useThemeChoice();
  const preview = usePreviewTheme();
  return resolveActiveTheme(saved, preview);
}

export function useCelebrations(): boolean {
  return useSyncExternalStore(subscribe, celebrationsOn, () => true);
}

export function useMotionChoice(): MotionChoice {
  return useSyncExternalStore(subscribe, motionChoice, () => "device");
}

/**
 * Follows another tab's motion choice: it changed localStorage, so mark this
 * page too (the first paint already has it, from lib/startup-boot.ts).
 */
export function followMotionChoice(): () => void {
  const sync = () => {
    const root = document.documentElement;
    if (motionChoice() === "reduce") root.setAttribute("data-motion", "reduce");
    else root.removeAttribute("data-motion");
  };
  window.addEventListener("storage", sync);
  return () => window.removeEventListener("storage", sync);
}

/** Follows another tab's theme and accent choice across storage events. */
export function followThemeChoice(getPathname?: () => string): () => void {
  const sync = () => {
    applyThemeToDocument(currentDocumentTheme(getPathname?.()));
    syncDocumentAccent(getPathname?.());
  };
  window.addEventListener("storage", sync);
  return () => window.removeEventListener("storage", sync);
}
