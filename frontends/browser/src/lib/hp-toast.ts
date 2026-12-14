"use client";

import { useSyncExternalStore } from "react";

/**
 * Short messages ("Created “Read”", "That change was not saved") for code that
 * isn't a component (the queries' error handlers) as well as for components.
 *
 * They show as the design's toast: a black pill with an orange tick (an
 * orange "i" for a problem) and an optional Undo, drawn by HpToaster, which
 * the Habits Pen frame mounts around every signed-in screen.
 */
export type ToastDismissReason = "timeout" | "dismiss" | "replaced" | "undo";

export interface HpToast {
  id: number;
  text: string;
  /** A second line: the server's reason for a refusal. */
  detail?: string;
  tone: "done" | "problem";
  undo?: () => void;
  onDismiss?: (reason: ToastDismissReason) => void;
}

const SHOW_MS = 4500;
/** A toast with Undo stays longer: there is something to reach and press (6.5 s). */
const UNDO_MS = 6500;
/** After the pointer or keyboard leaves a toast, it stays at least this long. */
const RESUME_MIN_MS = 2000;

let current: HpToast | null = null;
let nextId = 1;
let hosts = 0;
let timer: ReturnType<typeof setTimeout> | undefined;
let currentMs = SHOW_MS;
const listeners = new Set<() => void>();

function emit() {
  for (const listener of listeners) listener();
}

function subscribe(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

/** The toast showing now, or null. */
export function useHpToast(): HpToast | null {
  return useSyncExternalStore(
    subscribe,
    () => current,
    () => null,
  );
}

/** Hides the toast [id] (or whichever shows, without an id). */
export function dismissHpToast(
  id?: number,
  reason: ToastDismissReason = "dismiss",
): void {
  if (!current || (id !== undefined && current.id !== id)) return;
  const prev = current;
  current = null;
  clearTimeout(timer);
  emit();
  prev.onDismiss?.(reason);
}

/** Called by HpToaster while it is mounted; returns its unmount. */
export function registerHpToaster(): () => void {
  hosts++;
  return () => {
    hosts = Math.max(0, hosts - 1);
    if (hosts === 0) dismissHpToast();
  };
}

/** Shows a message in the design's toast (one at a time; a new one replaces it). */
export function showHpToast(
  text: string,
  options: {
    detail?: string;
    tone?: HpToast["tone"];
    undo?: () => void;
    onDismiss?: (reason: ToastDismissReason) => void;
    /** How long it stays, in ms (default 4.5 s; 6.5 s with Undo). */
    ms?: number;
  } = {},
): void {
  const prev = current;
  const id = nextId++;
  current = {
    id,
    text,
    detail: options.detail,
    tone: options.tone ?? "done",
    undo: options.undo,
    onDismiss: options.onDismiss,
  };
  currentMs = options.ms ?? (options.undo ? UNDO_MS : SHOW_MS);
  clearTimeout(timer);
  timer = setTimeout(() => dismissHpToast(id, "timeout"), currentMs);
  emit();
  prev?.onDismiss?.("replaced");
}

/** Holds the toast's timer while the pointer or keyboard is on it. */
export function pauseHpToast(): void {
  clearTimeout(timer);
}

/** Starts the toast's timer again when the pointer and keyboard have left. */
export function resumeHpToast(): void {
  if (!current) return;
  const id = current.id;
  clearTimeout(timer);
  timer = setTimeout(
    () => dismissHpToast(id, "timeout"),
    Math.max(currentMs, RESUME_MIN_MS),
  );
}

/** A success message, with Undo when [undo] is given. */
export function notifyDone(text: string, undo?: () => void): void {
  showHpToast(text, { undo });
}

/** A problem (a change not saved), with the server's reason under it. */
export function notifyProblem(text: string, detail?: string): void {
  showHpToast(text, { detail, tone: "problem" });
}
