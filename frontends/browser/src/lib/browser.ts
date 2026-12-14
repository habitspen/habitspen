"use client";

import { use, useSyncExternalStore } from "react";
import { browser } from "react-dom";

/**
 * Call at the top of a page that only makes sense in the visitor's browser
 * (it reads their clock, the address bar and their signed-in data). On the
 * server it hands over to the nearest loading fallback instead of rendering.
 */
export function useBrowserOnly(): void {
  use(
    browser("This page depends on the visitor's clock and signed-in session."),
  );
}

const never = () => () => {};

/**
 * False in the page as the server sent it, true once React has taken it
 * over. For controls that must not be used before then: a form submitted in
 * that instant is handled by the browser alone, which just reloads the page.
 */
export function useHydrated(): boolean {
  return useSyncExternalStore(
    never,
    () => true,
    () => false,
  );
}

/** A short vibration on phones that support it, e.g. when ticking a habit. */
export function vibrate(pattern: number | number[] = 8): void {
  try {
    navigator.vibrate?.(pattern);
  } catch {
    /* not supported */
  }
}
