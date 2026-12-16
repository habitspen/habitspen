"use client";

import type { QueryClient } from "@tanstack/react-query";
import { useSyncExternalStore } from "react";
import { ApiError } from "./api";
import { fetchMe } from "./queries";

// Until the server has answered this page's /auth/me, the app's content is
// hidden (AppShell gives it the class signin-hidden; globals.css hides it
// while <html> lacks data-signed-in). A browser whose session was ended
// elsewhere (a password change, "Sign out other devices", "This wasn't me")
// then goes straight to the sign-in page, which the 401 triggers (Providers),
// without the main screen flashing up first. Any other answer shows the app,
// errors included, so the app can show them. The owner's choice (prompt 10);
// the phone app opens on its own data instead, because it works offline.
//
// It is invisible (the owner's choice, 26 November 2026: no loading screen):
// no cover of its own and no spinner, only the page's own background until
// the answer arrives, usually within a fraction of a second.
//
// A timer, not a CSS delay: the reduced-motion rule in globals.css sets every
// animation delay to 0.

/** Set on <html> once the app may show (CSS shows its content then). */
export const CONFIRMED = "data-signed-in";
export const SIGNED_IN_EVENT = "habits:signed-in";
/** The content is never hidden longer than this, whatever happens. */
export const GIVE_UP_MS = 10_000;

/**
 * The same safety net for a page whose scripts never load, as inline text
 * (AppShell puts it in the page): React can't show the content then.
 */
export const SAFETY_NET = `setTimeout(function(){document.documentElement.setAttribute("${CONFIRMED}","")},${GIVE_UP_MS})`;

function confirmed(): boolean {
  return document.documentElement.hasAttribute(CONFIRMED);
}

export function liftCover(): void {
  document.documentElement.setAttribute(CONFIRMED, "");
  window.dispatchEvent(new Event(SIGNED_IN_EVENT));
}

export function resetCover(): void {
  document.documentElement.removeAttribute(CONFIRMED);
  window.dispatchEvent(new Event(SIGNED_IN_EVENT));
}

/**
 * Re-verifies the active session (e.g. on bfcache restore or tab focus).
 * If the session belongs to a different account than cached, reloads cleanly.
 */
export async function recheckSession(
  client: QueryClient,
  expectedUserId?: number,
): Promise<void> {
  try {
    const me = await client.fetchQuery({
      queryKey: ["me"],
      queryFn: () => fetchMe(client),
      staleTime: 0,
    });
    if (expectedUserId !== undefined && me.id !== expectedUserId) {
      resetCover();
      client.clear();
      window.location.replace("/");
    }
  } catch {
    /* 401 is handled globally by QueryCache.onError */
  }
}

function subscribe(onChange: () => void): () => void {
  window.addEventListener(SIGNED_IN_EVENT, onChange);
  return () => window.removeEventListener(SIGNED_IN_EVENT, onChange);
}

/**
 * Whether the app may show. False on the server, so the page as sent keeps
 * its content hidden; it switches as soon as the server has answered.
 */
export function useSignInConfirmed(): boolean {
  return useSyncExternalStore(subscribe, confirmed, () => false);
}

/**
 * Asks the server once per page load (a fresh answer from earlier counts),
 * then shows the app; a 401 keeps it hidden while the browser goes to the
 * sign-in page. Returns the clean-up for an effect.
 */
export function checkSignIn(client: QueryClient): () => void {
  if (confirmed()) return () => {};
  let live = true;
  const giveUp = window.setTimeout(liftCover, GIVE_UP_MS);
  fetchMe(client).then(
    () => {
      if (live) liftCover();
    },
    (error: unknown) => {
      const signedOut = error instanceof ApiError && error.status === 401;
      if (live && !signedOut) liftCover();
    },
  );
  return () => {
    live = false;
    window.clearTimeout(giveUp);
  };
}
