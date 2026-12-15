// The log-in / sign-up flow's decisions, kept apart from its screens so they
// can be unit tested (auth-flow.test.ts): what a form is missing, which step
// the page shows, and what screen readers hear. The screens live in
// components/auth/auth-flow.tsx.

import { MIN_PASSWORD_LENGTH } from "./links";
import type { Mode } from "./motion";

export type AuthMode = Mode;

/** Which step of the flow the page shows. */
export type FlowView =
  /** The log-in / sign-up form. */
  | { kind: "form" }
  /** After signing up: "Check your email" for the confirmation link. */
  | { kind: "verify-link"; email: string }
  /** Signed in: Today is opening. */
  | { kind: "ready"; email: string };

/** One "@", something before it, and a dot in the part after it. */
export const EMAIL_PATTERN = /^[^@\s]+@[^@\s.][^@\s]*\.[^@\s.]+$/;

/** Each mode's address and tab title, so switching modes can update both. */
export const MODE_PAGES: Record<AuthMode, { path: string; title: string }> = {
  login: { path: "/login", title: "Log in · Habits Pen" },
  signup: { path: "/signup", title: "Sign up · Habits Pen" },
};

/** What is wrong with a filled-in form, checked before asking the server. */
export interface FieldProblem {
  field: "email" | "password";
  message: string;
}

/**
 * The first problem with the form, or null when it can be sent. Only the
 * shape is checked here; the server decides whether the password is right
 * (or, for a new account, not the email address).
 */
export function credentialProblem(
  mode: AuthMode,
  email: string,
  password: string,
): FieldProblem | null {
  if (!EMAIL_PATTERN.test(email)) {
    return {
      field: "email",
      message: "Enter a valid email address, like name@example.com.",
    };
  }
  if (mode === "signup" && password.length < MIN_PASSWORD_LENGTH) {
    return {
      field: "password",
      message: `Password must be at least ${MIN_PASSWORD_LENGTH} characters.`,
    };
  }
  if (mode === "login" && !password) {
    return { field: "password", message: "Enter your password." };
  }
  return null;
}

/** Where the flow stands, as screen readers need it. */
export interface FlowState {
  view: FlowView;
  /** Logging in or creating the account is under way. */
  signingIn: boolean;
  signingUp: boolean;
}

/** What screen readers hear when the flow moves on ("" says nothing). */
export function flowAnnouncement({
  view,
  signingIn,
  signingUp,
}: FlowState): string {
  switch (view.kind) {
    case "ready":
      return "Logged in. Opening Habits Pen.";
    case "verify-link":
      return `Confirmation link sent to ${view.email}.`;
    case "form":
      return signingIn
        ? "Logging in."
        : signingUp
          ? "Creating your account."
          : "";
  }
}
