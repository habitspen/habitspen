"use client";

import { useSyncExternalStore } from "react";
import { today } from "./dates";

function subscribe(onChange: () => void): () => void {
  // Re-check when the tab comes back into view and once a minute, so a tab
  // left open overnight rolls over to the new day by itself.
  const timer = window.setInterval(onChange, 60_000);
  document.addEventListener("visibilitychange", onChange);
  window.addEventListener("focus", onChange);
  return () => {
    window.clearInterval(timer);
    document.removeEventListener("visibilitychange", onChange);
    window.removeEventListener("focus", onChange);
  };
}

/** The device's current local date as "YYYY-MM-DD", kept up to date. */
export function useToday(): string {
  return useSyncExternalStore(subscribe, today, today);
}

/** Minutes since midnight now, in local time, kept up to date (within a
 * minute): Today's timeline moves "Now" on with it. */
export function useMinute(): number {
  return useSyncExternalStore(subscribe, minuteNow, () => 0);
}

function minuteNow(): number {
  const now = new Date();
  return now.getHours() * 60 + now.getMinutes();
}
