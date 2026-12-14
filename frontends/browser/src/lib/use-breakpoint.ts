"use client";

import { useSyncExternalStore } from "react";

/**
 * The Habits Pen breakpoints, the same as app/app.css: "phone" below 1024px,
 * "desktop" from 1024px, "ultra" from 1800px.
 *
 * Layout switches in CSS; this is only for the few places JavaScript must know.
 * It is read synchronously from matchMedia (no first render as "phone" that
 * flips after an effect), so nothing rebuilds or flashes on a wide screen.
 * Signed-in pages render in the browser only (useBrowserOnly), so the server's
 * answer ("phone") is never used to hydrate them.
 */
export type Breakpoint = "phone" | "desktop" | "ultra";

export const DESKTOP_MIN = 1024;
export const ULTRA_MIN = 1800;

/** The breakpoint of a window [width] pixels wide. */
export function breakpointOf(width: number): Breakpoint {
  if (width >= ULTRA_MIN) return "ultra";
  if (width >= DESKTOP_MIN) return "desktop";
  return "phone";
}

const DESKTOP_QUERY = `(min-width: ${DESKTOP_MIN}px)`;
const ULTRA_QUERY = `(min-width: ${ULTRA_MIN}px)`;

function subscribe(onChange: () => void): () => void {
  const queries = [matchMedia(DESKTOP_QUERY), matchMedia(ULTRA_QUERY)];
  for (const q of queries) q.addEventListener("change", onChange);
  return () => {
    for (const q of queries) q.removeEventListener("change", onChange);
  };
}

function snapshot(): Breakpoint {
  if (matchMedia(ULTRA_QUERY).matches) return "ultra";
  if (matchMedia(DESKTOP_QUERY).matches) return "desktop";
  return "phone";
}

export function useBreakpoint(): Breakpoint {
  return useSyncExternalStore(subscribe, snapshot, () => "phone");
}
