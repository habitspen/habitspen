"use client";

// "Choose a new password." and "Password changed.": the end of a password
// reset, after the emailed code (reset-code-steps.tsx) or an older emailed
// link (/reset-password).

import { useState } from "react";
import { ApiError } from "@/lib/api";
import { MIN_PASSWORD_LENGTH } from "@/lib/links";
import {
  AuthBottom,
  AuthMessage,
  AuthStep,
  AuthStepForm,
  Email,
  formValues,
  MainButton,
  MainLink,
  PasswordField,
} from "./controls";

const HINT = `At least ${MIN_PASSWORD_LENGTH} characters.`;

export function NewPasswordForm({
  title = "Choose a new password.",
  subtitle,
  action = "Set new password",
  email,
  busy,
  error,
  onSubmit,
  onEdit,
}: {
  title?: string;
  /** Under the heading; the account's address by default. */
  subtitle?: React.ReactNode;
  /** What the button says. */
  action?: string;
  /** The account's address, for the heading and for password managers. */
  email: string;
  busy: boolean;
  /** The server's refusal (the email address as the password, say). */
  error: unknown;
  onSubmit: (password: string) => void;
  /** Typing again: the caller can clear the server's refusal. */
  onEdit?: () => void;
}) {
  const [problem, setProblem] = useState<{
    field: "password" | "repeat";
    message: string;
  } | null>(null);

  return (
    <AuthStepForm
      title={title}
      subtitle={
        subtitle ?? (
          <>
            For <Email>{email}</Email>.
          </>
        )
      }
      onSubmit={(event) => {
        event.preventDefault();
        if (busy) return;
        const { password = "", repeat = "" } = formValues(event.currentTarget);
        if (password.length < MIN_PASSWORD_LENGTH) {
          setProblem({
            field: "password",
            message: `Password must be at least ${MIN_PASSWORD_LENGTH} characters.`,
          });
        } else if (password !== repeat) {
          setProblem({
            field: "repeat",
            message: "The passwords don't match.",
          });
        } else {
          setProblem(null);
          onSubmit(password);
        }
      }}
      onChange={() => {
        setProblem(null);
        onEdit?.();
      }}
    >
      <div className="hp-fieldset">
        {/* Lets password managers save the new password for this account. */}
        <input
          type="email"
          name="username"
          autoComplete="username"
          value={email}
          readOnly
          hidden
        />
        <div className="hp-fields">
          <PasswordField
            id="password"
            label="New password"
            autoComplete="new-password"
            minLength={MIN_PASSWORD_LENGTH}
            maxLength={200}
            required
            invalid={
              problem?.field === "password" ||
              (error instanceof ApiError && error.code === "weak_password")
            }
            aria-describedby="password-message"
          />
          <PasswordField
            id="repeat"
            label="Repeat new password"
            autoComplete="new-password"
            maxLength={200}
            required
            invalid={problem?.field === "repeat"}
            aria-describedby="password-message"
          />
        </div>
        <AuthMessage
          id="password-message"
          error={problem?.message ?? error}
          note={HINT}
        />
      </div>
      <AuthBottom>
        <MainButton busy={busy}>{action}</MainButton>
      </AuthBottom>
    </AuthStepForm>
  );
}

/** The reset is done. */
export function PasswordChanged() {
  return (
    <AuthStep
      title="Password changed."
      subtitle="Log in with your new password. Every device was logged out, so log in on your phone again too. AI apps and access keys were disconnected: connect them again in Settings."
    >
      <AuthBottom>
        <MainLink href="/login" plain>
          Log in
        </MainLink>
      </AuthBottom>
    </AuthStep>
  );
}
