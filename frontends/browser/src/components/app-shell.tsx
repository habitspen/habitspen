"use client";

import { useQueryClient } from "@tanstack/react-query";
import { usePathname } from "next/navigation";
import { useEffect, useState } from "react";
import type { User } from "@/lib/api";
import { followMotionChoice } from "@/lib/appearance";
import { subscribeAuthEvents } from "@/lib/auth-sync";
import { useHydrated } from "@/lib/browser";
import { activeIndex } from "@/lib/nav";
import {
  checkSignIn,
  recheckSession,
  resetCover,
  SAFETY_NET,
  useSignInConfirmed,
} from "@/lib/sign-in-check";
import { HpFrame } from "./hp-frame";
import { ImportWatcher } from "./import-watcher";

/**
 * Navigation around every signed-in page: the Habits Pen frame (hp-frame.tsx:
 * a black side rail from 1024px, a floating bar below). Contains nothing
 * private itself.
 *
 * Until the server has confirmed the sign-in (lib/sign-in-check.ts) the
 * content is hidden (signin-hidden) and inert, with no cover or spinner of its
 * own: only the page's background shows meanwhile (the owner's choice, 26
 * November 2026: no loading screen).
 */
export function AppShell({ children }: { children: React.ReactNode }) {
  const pathname = usePathname();
  // Hidden until the server has confirmed the sign-in (lib/sign-in-check.ts).
  const client = useQueryClient();
  const signedIn = useSignInConfirmed();
  const hydrated = useHydrated();
  useEffect(() => checkSignIn(client), [client]);
  // Keep multiple open tabs aligned on login/logout and guard against bfcache.
  useEffect(() => {
    const stopSync = subscribeAuthEvents((event) => {
      const current = client.getQueryData<User>(["me"]);
      if (event.kind === "logout") {
        resetCover();
        client.clear();
        window.location.replace("/login");
        return;
      }
      if (current && event.userId !== current.id) {
        resetCover();
        client.clear();
        window.location.replace("/");
      }
    });
    const onPageShow = (event: PageTransitionEvent) => {
      if (event.persisted) {
        const current = client.getQueryData<User>(["me"]);
        void recheckSession(client, current?.id);
      }
    };
    const onVisible = () => {
      if (document.visibilityState === "visible") {
        const current = client.getQueryData<User>(["me"]);
        if (current) void recheckSession(client, current.id);
      }
    };
    window.addEventListener("pageshow", onPageShow);
    document.addEventListener("visibilitychange", onVisible);
    return () => {
      stopSync();
      window.removeEventListener("pageshow", onPageShow);
      document.removeEventListener("visibilitychange", onVisible);
    };
  }, [client]);
  // Another tab chose "Reduce motion" (Settings › Appearance): calm this one too.
  useEffect(() => followMotionChoice(), []);
  // The destination just pressed is shown as selected at once, before its
  // page has arrived. Forgotten as soon as the address changes.
  const [pressed, setPressed] = useState<{ href: string; from: string } | null>(
    null,
  );
  if (pressed && pressed.from !== pathname) {
    setPressed(null);
  }
  useEffect(() => {
    if (!pressed) return;
    const t = window.setTimeout(() => setPressed(null), 1500);
    return () => window.clearTimeout(t);
  }, [pressed]);
  const selected = activeIndex(
    pathname,
    pressed && pressed.from === pathname ? pressed.href : null,
  );
  const onPress = (href: string) => {
    if (href === pathname) return;
    setPressed({ href, from: pathname });
  };

  return (
    <>
      {/* Shows the content even if the app's code never loads. Only in the
          page as sent, the one place it can run: a script React adds later
          never runs, and React warns about it (tracker P21). */}
      {!signedIn && !hydrated && (
        <script
          id="signin-safety-net"
          dangerouslySetInnerHTML={{ __html: SAFETY_NET }}
        />
      )}
      <HpFrame signedIn={signedIn} selected={selected} onPress={onPress}>
        {children}
      </HpFrame>
      <ImportWatcher />
    </>
  );
}
