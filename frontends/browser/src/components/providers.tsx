"use client";

import {
  MutationCache,
  QueryCache,
  QueryClient,
  QueryClientProvider,
} from "@tanstack/react-query";
import { usePathname } from "next/navigation";
import { Suspense, useEffect, useState } from "react";
import { UpdateRequired } from "@/components/update-required";
import { ApiError } from "@/lib/api";
import {
  applyThemeToDocument,
  clearPreviewTheme,
  followMotionChoice,
  followThemeChoice,
  isForcedLightPath,
  syncDocumentAccent,
  useAccentChoice,
  useActiveTheme,
} from "@/lib/appearance";
import { safeRedirect } from "@/lib/redirect";

/** Computes the redirect destination for a 401 API error, or null if none. */
export function authErrorRedirect(
  error: unknown,
  location: Pick<Location, "pathname" | "search">,
): string | null {
  if (!(error instanceof ApiError) || error.status !== 401) return null;
  if (error.code === "account_deleted") return "/login?deleted=1";
  if (location.pathname === "/login") return null;
  const next = safeRedirect(`${location.pathname}${location.search}`, "/");
  return next === "/" ? "/login" : `/login?next=${encodeURIComponent(next)}`;
}

let signingOut = false;

/** Prevents an in-flight 401 from hijacking an intentional sign-out redirect. */
export function markSigningOut(): void {
  signingOut = true;
}

// Any "not signed in" answer from the API sends the browser to the login page.
export function handleAuthError(error: unknown, skipRedirect = false) {
  if (skipRedirect || signingOut) return;
  const target = authErrorRedirect(error, window.location);
  if (target) {
    // A full page load on purpose: it drops everything held in memory.
    window.location.assign(target);
  }
}

function isAppearanceRoute(pathname: string): boolean {
  const clean = pathname.length > 1 ? pathname.replace(/\/+$/, "") : pathname;
  return clean === "/settings/appearance" || clean === "/dev-ui";
}

/**
 * Keeps <html data-theme> and <meta name="theme-color"> synchronized with the
 * active theme, forced-light marketing/info routes (U4), transient theme
 * preview clearing when navigating away from Appearance or the design preview,
 * and cross-tab storage updates.
 */
function ThemeSync() {
  const pathname = usePathname() ?? "/";
  const activeTheme = useActiveTheme();
  const accent = useAccentChoice();

  useEffect(() => {
    if (!isAppearanceRoute(pathname)) {
      clearPreviewTheme();
    }
  }, [pathname]);

  useEffect(() => {
    const host =
      typeof window !== "undefined" ? window.location.hostname : null;
    const effective = isForcedLightPath(pathname, host) ? "light" : activeTheme;
    applyThemeToDocument(effective);
  }, [pathname, activeTheme]);

  useEffect(() => {
    syncDocumentAccent(pathname);
  }, [pathname, accent]);

  useEffect(() => {
    const stopTheme = followThemeChoice(() => pathname);
    const stopMotion = followMotionChoice();
    return () => {
      stopTheme();
      stopMotion();
    };
  }, [pathname]);

  return null;
}

export function Providers({ children }: { children: React.ReactNode }) {
  const [client] = useState(
    () =>
      new QueryClient({
        queryCache: new QueryCache({
          onError: (error, query) =>
            handleAuthError(error, query.meta?.skipAuthRedirect === true),
        }),
        mutationCache: new MutationCache({
          onError: (error) => handleAuthError(error),
        }),
        defaultOptions: {
          queries: {
            staleTime: 20_000,
            // Retry network hiccups and server errors, never "you did it wrong" answers.
            retry: (failures, error) =>
              failures < 2 &&
              !(
                error instanceof ApiError &&
                error.status >= 400 &&
                error.status < 500
              ),
          },
        },
      }),
  );
  return (
    <QueryClientProvider client={client}>
      <Suspense fallback={null}>
        <ThemeSync />
      </Suspense>
      {children}
      <UpdateRequired />
    </QueryClientProvider>
  );
}
