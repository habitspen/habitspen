"use client";

// The log-in and sign-up pages (/login and /signup render this). The flow
// talks to the live server (email, password, and an emailed link to confirm
// the address); the page around it is app/(account)/layout.tsx.
//
//   use-auth-flow.ts   state, server calls, what each press does
//   auth-form.tsx      the form (also while Today opens: a tick on the button)
//   auth-steps.tsx     "Check your email" after signing up
//   lib/auth-flow.ts   the decisions, unit tested

import type { AuthMode } from "@/lib/auth-flow";
import { AuthForm } from "./auth-form";
import { AlreadySignedInStep, CheckEmailStep } from "./auth-steps";
import { Announce } from "./controls";
import { useAuthFlow } from "./use-auth-flow";

export type { AuthMode } from "@/lib/auth-flow";

export function AuthFlow({ initialMode }: { initialMode: AuthMode }) {
  const flow = useAuthFlow(initialMode);
  const { view, existingUser } = flow;

  return (
    <>
      {existingUser && view.kind === "form" ? (
        <AlreadySignedInStep flow={flow} />
      ) : view.kind === "verify-link" ? (
        <CheckEmailStep flow={flow} email={view.email} />
      ) : (
        <AuthForm flow={flow} />
      )}
      <Announce>{flow.announcement}</Announce>
    </>
  );
}
