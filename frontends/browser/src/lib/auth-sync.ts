"use client";

const CHANNEL_NAME = "habits-auth";
const STORAGE_KEY = "hp-auth-sync";
const PREFILL_KEY = "hp-prefill-email";
const TAB_ID = Math.random().toString(36).slice(2);

export type AuthSyncEvent =
  | { kind: "login"; userId: number; at: number; from?: string }
  | { kind: "logout"; at: number; from?: string };

function parseEvent(raw: unknown): AuthSyncEvent | null {
  if (!raw || typeof raw !== "object") return null;
  const candidate = raw as Record<string, unknown>;
  if (typeof candidate.at !== "number") return null;
  const from = typeof candidate.from === "string" ? candidate.from : undefined;
  if (candidate.kind === "logout") {
    return { kind: "logout", at: candidate.at, from };
  }
  if (candidate.kind === "login" && typeof candidate.userId === "number") {
    return { kind: "login", userId: candidate.userId, at: candidate.at, from };
  }
  return null;
}

/**
 * Notifies other open tabs of a login or logout using BroadcastChannel with a
 * localStorage storage-event fallback. Only carries event kind + numeric userId.
 */
export function broadcastAuthEvent(
  event: { kind: "login"; userId: number } | { kind: "logout" },
): void {
  if (typeof window === "undefined") return;
  const payload: AuthSyncEvent = { ...event, at: Date.now(), from: TAB_ID };
  try {
    if (typeof BroadcastChannel !== "undefined") {
      const ch = new BroadcastChannel(CHANNEL_NAME);
      ch.postMessage(payload);
      ch.close();
    }
  } catch {
    /* ignore */
  }
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(payload));
  } catch {
    /* ignore */
  }
}

/**
 * Subscribes to login/logout events from other tabs. Deduplicates identical
 * timestamps delivered via both BroadcastChannel and localStorage.
 */
export function subscribeAuthEvents(
  onEvent: (event: AuthSyncEvent) => void,
): () => void {
  if (typeof window === "undefined") return () => {};
  let lastSeen = "";
  const deliver = (event: AuthSyncEvent | null) => {
    if (!event || event.from === TAB_ID) return;
    const key = `${event.kind}:${event.at}:${event.kind === "login" ? event.userId : ""}`;
    if (key === lastSeen) return;
    lastSeen = key;
    onEvent(event);
  };

  let channel: BroadcastChannel | null = null;
  try {
    if (typeof BroadcastChannel !== "undefined") {
      channel = new BroadcastChannel(CHANNEL_NAME);
      channel.onmessage = (msg) => deliver(parseEvent(msg.data));
    }
  } catch {
    channel = null;
  }

  const onStorage = (ev: StorageEvent) => {
    if (ev.key !== STORAGE_KEY || !ev.newValue) return;
    try {
      deliver(parseEvent(JSON.parse(ev.newValue)));
    } catch {
      /* ignore */
    }
  };
  window.addEventListener("storage", onStorage);

  return () => {
    window.removeEventListener("storage", onStorage);
    try {
      channel?.close();
    } catch {
      /* ignore */
    }
  };
}

/** Stores a confirmed email in read-once sessionStorage for /login prefill. */
export function setPrefillEmail(email: string): void {
  if (typeof window === "undefined") return;
  try {
    const clean = email.trim();
    if (clean) window.sessionStorage.setItem(PREFILL_KEY, clean);
  } catch {
    /* ignore */
  }
}

/** Reads and immediately removes any prefill email from sessionStorage. */
export function takePrefillEmail(): string {
  if (typeof window === "undefined") return "";
  try {
    const value = window.sessionStorage.getItem(PREFILL_KEY) ?? "";
    if (value) window.sessionStorage.removeItem(PREFILL_KEY);
    return value;
  } catch {
    return "";
  }
}
