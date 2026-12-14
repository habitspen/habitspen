"use client";

import { useQuery } from "@tanstack/react-query";
import { useSyncExternalStore } from "react";
import {
  AuthBottom,
  AuthMessage,
  AuthStep,
  MainLink,
  SecondaryLink,
} from "@/components/auth/controls";
import { ApiError, api, type LinkInfo } from "@/lib/api";
import { clearLinkToken, subscribeLinkToken, takeLinkToken } from "@/lib/links";

/**
 * A link pasted into the address bar of a page that is already open only
 * changes the part after "#", and browsers don't reload for that. This reloads
 * so the page starts over with the new link.
 */
function onNewLink(onStoreChange: () => void): () => void {
  const reload = () => {
    if (window.location.hash.length > 1) window.location.reload();
  };
  window.addEventListener("hashchange", reload);
  const unsub = subscribeLinkToken(onStoreChange);
  return () => {
    window.removeEventListener("hashchange", reload);
    unsub();
  };
}

/**
 * The secret of the emailed link this page was opened with: undefined while
 * prerendered, null when the address has none.
 */
export function useLinkToken(): string | null | undefined {
  return useSyncExternalStore(onNewLink, takeLinkToken, () => undefined);
}

export type LinkState =
  | { step: "reading" }
  | { step: "gone"; message?: string }
  | { step: "failed"; error: unknown; retry: () => void }
  | { step: "ready"; token: string; link: LinkInfo };

/**
 * The link this page was opened with, checked with the server without using it.
 */
export function useLink(purpose: LinkInfo["purpose"]): LinkState {
  const token = useLinkToken();
  const check = useQuery({
    queryKey: ["link", token],
    queryFn: () => api.checkLink(token!),
    enabled: !!token,
    retry: false,
    staleTime: Infinity,
    gcTime: 0,
  });
  if (token === undefined) return { step: "reading" };
  if (token === null) return { step: "gone" };
  if (check.data) {
    return check.data.purpose === purpose
      ? { step: "ready", token, link: check.data }
      : { step: "gone" };
  }
  if (check.error) {
    return linkGone(check.error)
      ? { step: "gone", message: check.error.message }
      : {
          step: "failed",
          error: check.error,
          retry: () => void check.refetch(),
        };
  }
  return { step: "reading" };
}

/** The server said this link can't be used (expired, used, unknown). */
export function linkGone(error: unknown): error is ApiError {
  return error instanceof ApiError && error.code === "link_gone";
}

/** While the link is being checked. */
export function LinkChecking({ title }: { title: string }) {
  return (
    <AuthStep title={title}>
      <div className="hp-skeleton" role="status" aria-label="Checking the link">
        <span style={{ width: "80%" }} />
        <span style={{ width: "60%" }} />
      </div>
    </AuthStep>
  );
}

/** The link can't be used: say so, and where to get a new one. */
export function LinkGone({
  message,
  again,
  children,
}: {
  message?: string;
  again?: { href: string; label: string; onClick?: () => void };
  children?: React.ReactNode;
}) {
  return (
    <AuthStep
      title="This link doesn't work."
      subtitle={
        message ??
        "It may have expired or been used already, or it was copied only in part."
      }
    >
      {children}
      <AuthBottom>
        {again ? (
          <>
            <MainLink
              href={again.href}
              onClick={() => {
                clearLinkToken();
                again.onClick?.();
              }}
            >
              {again.label}
            </MainLink>
            <SecondaryLink href="/login">Log in</SecondaryLink>
          </>
        ) : (
          <MainLink href="/login">Log in</MainLink>
        )}
      </AuthBottom>
    </AuthStep>
  );
}

/** Checking the link failed for another reason (offline, server busy). */
export function LinkFailed({
  title,
  error,
  retry,
}: {
  title: string;
  error: unknown;
  retry: () => void;
}) {
  return (
    <AuthStep title={title}>
      <AuthMessage error={error} onRetry={retry} />
    </AuthStep>
  );
}
