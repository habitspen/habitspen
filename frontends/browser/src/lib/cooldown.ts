"use client";

import { useCallback, useEffect, useState } from "react";
import { ApiError } from "./api";

/** Compact live timer for buttons: "45s", "1m 59s", "1h 02m 05s". */
export function formatCountdown(seconds: number): string {
  const s = Math.max(0, Math.ceil(seconds));
  if (s < 60) return `${s}s`;
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const rem = s % 60;
  if (h > 0) {
    return `${h}h ${String(m).padStart(2, "0")}m ${String(rem).padStart(2, "0")}s`;
  }
  return `${m}m ${String(rem).padStart(2, "0")}s`;
}

/** Natural live timer for error sentences: "45 seconds", "1m 59s", "1h 02m 05s". */
export function formatCountdownWords(seconds: number): string {
  const s = Math.max(0, Math.ceil(seconds));
  if (s <= 1) return "1 second";
  if (s < 60) return `${s} seconds`;
  return formatCountdown(s);
}

/**
 * Replaces a static server wait ("Try again in 1 minute." or "Wait a moment
 * and try again.") with a live ticking countdown. Calendar-date refusals
 * (e.g. "until 18 Dec 2026...") are left untouched.
 */
export function formatRateLimitMessage(
  message: string,
  remainingSeconds: number,
): string {
  if (remainingSeconds <= 0) return "You can try again now.";
  const live = `Try again in ${formatCountdownWords(remainingSeconds)}.`;
  if (/\bTry again in (?:about )?[^.]+\.?/i.test(message)) {
    return message.replace(/\bTry again in (?:about )?[^.]+\.?/i, live);
  }
  if (/\bWait a moment and try again\.?/i.test(message)) {
    return message.replace(/\bWait a moment and try again\.?/i, live);
  }
  return message;
}

/**
 * True when a 429 message comes from a per-IP or global limit rather than a
 * per-recipient email limit (so editing the email box shouldn't clear it).
 */
export function isPerIpCooldown(message: string): boolean {
  const lower = message.toLowerCase();
  if (lower.includes("to that address")) return false;
  return (
    lower.includes("too many sign-up") ||
    lower.includes("too many failed sign-in") ||
    lower.includes("too many requests") ||
    lower.includes("too many emails asked for") ||
    lower.includes("too many confirmation emails") ||
    lower.includes("too many links") ||
    lower.includes("too many codes")
  );
}

function readStoredDeadline(storageKey?: string): number | null {
  if (!storageKey || typeof window === "undefined") return null;
  try {
    const raw = window.sessionStorage.getItem(storageKey);
    if (!raw) return null;
    const parsed = Number.parseInt(raw, 10);
    if (!Number.isFinite(parsed) || parsed <= Date.now()) {
      window.sessionStorage.removeItem(storageKey);
      return null;
    }
    return parsed;
  } catch {
    return null;
  }
}

function writeStoredDeadline(
  storageKey: string | undefined,
  endsAt: number | null,
): void {
  if (!storageKey || typeof window === "undefined") return;
  try {
    if (endsAt === null) {
      window.sessionStorage.removeItem(storageKey);
    } else {
      window.sessionStorage.setItem(storageKey, String(endsAt));
    }
  } catch {
    /* private mode / blocked storage */
  }
}

function computeSecondsLeft(endsAt: number | null): number {
  if (endsAt === null) return 0;
  return Math.max(0, Math.ceil((endsAt - Date.now()) / 1000));
}

/**
 * Deadline-based countdown timer that stays accurate across background tabs
 * and browser throttling.
 */
export function useDeadlineCountdown(storageKey?: string) {
  const [endsAt, setEndsAt] = useState<number | null>(null);
  const [seconds, setSeconds] = useState(0);
  const [expired, setExpired] = useState(false);

  // Restore persisted deadline after mount so SSR/prerender stays pure.
  useEffect(() => {
    const stored = readStoredDeadline(storageKey);
    if (stored === null) return;
    let live = true;
    queueMicrotask(() => {
      if (!live) return;
      setEndsAt(stored);
      setSeconds(computeSecondsLeft(stored));
      setExpired(false);
    });
    return () => {
      live = false;
    };
  }, [storageKey]);

  useEffect(() => {
    if (endsAt === null) return;
    const sync = () => {
      const left = computeSecondsLeft(endsAt);
      setSeconds(left);
      if (left <= 0) {
        setEndsAt(null);
        setExpired(true);
        writeStoredDeadline(storageKey, null);
      }
    };
    sync();
    const id = window.setInterval(sync, 1000);
    const onResume = () => {
      if (document.visibilityState !== "hidden") sync();
    };
    document.addEventListener("visibilitychange", onResume);
    window.addEventListener("focus", onResume);
    return () => {
      window.clearInterval(id);
      document.removeEventListener("visibilitychange", onResume);
      window.removeEventListener("focus", onResume);
    };
  }, [endsAt, storageKey]);

  const start = useCallback(
    (durationSeconds: number) => {
      const clean = Math.max(0, Math.ceil(durationSeconds));
      if (clean <= 0) {
        setEndsAt(null);
        setSeconds(0);
        setExpired(false);
        writeStoredDeadline(storageKey, null);
        return;
      }
      const target = Date.now() + clean * 1000;
      setEndsAt(target);
      setSeconds(clean);
      setExpired(false);
      writeStoredDeadline(storageKey, target);
    },
    [storageKey],
  );

  const clear = useCallback(() => {
    setEndsAt(null);
    setSeconds(0);
    setExpired(false);
    writeStoredDeadline(storageKey, null);
  }, [storageKey]);

  return { seconds, start, clear, active: seconds > 0, expired };
}

/**
 * Tracks a live countdown when an API mutation fails with HTTP 429 + Retry-After.
 */
export function useRateLimitCooldown(
  error: unknown,
  options?: { storageKey?: string },
) {
  const timer = useDeadlineCountdown(options?.storageKey);
  const [baseMessage, setBaseMessage] = useState<string | null>(null);
  const [handledError, setHandledError] = useState<unknown>(null);

  if (error !== handledError) {
    setHandledError(error);
    if (
      error instanceof ApiError &&
      error.status === 429 &&
      error.retryAfter &&
      error.retryAfter > 0
    ) {
      setBaseMessage(error.message);
      timer.start(error.retryAfter);
    } else if (!error && !timer.active) {
      setBaseMessage(null);
    }
  }

  const clear = useCallback(() => {
    setBaseMessage(null);
    timer.clear();
  }, [timer]);

  const liveMessage =
    baseMessage && timer.active
      ? formatRateLimitMessage(baseMessage, timer.seconds)
      : timer.expired
        ? "You can try again now."
        : null;

  return {
    seconds: timer.seconds,
    active: timer.active,
    expired: timer.expired,
    baseMessage,
    liveMessage,
    clear,
  };
}
