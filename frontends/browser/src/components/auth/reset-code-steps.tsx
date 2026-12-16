"use client";

// A password reset after the 6-digit code was emailed ("Forgot password?",
// "This wasn't me"; the owner's choice, 24 November 2026): the code in the
// six boxes (code-boxes.tsx), then the new password, then "Password changed".
//
// The server swaps the right code for a reset secret (lib/otp.ts,
// resetCodeService), and the secret goes back with the new password
// (api.resetPassword). So a password the server refuses (the email address, say)
// can be tried again without a new code; the secret works for 30 minutes.

import { useMutation } from "@tanstack/react-query";
import { useMemo, useState } from "react";
import { linkGone } from "@/components/link-page";
import { api } from "@/lib/api";
import { formatCountdown } from "@/lib/cooldown";
import { resetCodeService } from "@/lib/otp";
import { CodeBoxes } from "./code-boxes";
import {
  AuthBottom,
  AuthMessage,
  AuthStep,
  AuthStepForm,
  AuthText,
  Email,
  MainButton,
  SecondaryButton,
} from "./controls";
import { CheckIcon } from "./icons";
import { NewPasswordForm, PasswordChanged } from "./new-password-form";
import { useCodeEntry } from "./use-code-entry";

export interface ResetCodeStepsProps {
  /** The address the code went to. */
  email: string;
  /** Back to the email box ("Forgot password?" only). */
  onBack?: () => void;
  /** The heading over the code boxes. */
  title?: string;
  /** The line under it. */
  description?: React.ReactNode;
}

export function ResetCodeSteps({
  email,
  onBack,
  title = "Enter the code.",
  description,
}: ResetCodeStepsProps) {
  /** The reset secret, once the right code was entered. */
  const [token, setToken] = useState<string | null>(null);
  const [resending, setResending] = useState(false);
  const [resendError, setResendError] = useState<string | null>(null);
  const reset = useMutation({
    mutationFn: (password: string) => api.resetPassword(token ?? "", password),
  });

  if (reset.isSuccess) return <PasswordChanged />;

  if (token) {
    // The secret ran out (30 minutes): back to a fresh code.
    if (linkGone(reset.error)) {
      return (
        <AuthStep title="The code ran out.">
          <AuthText>
            That took longer than 30 minutes, so the code no longer works. We
            can send you a new one.
          </AuthText>
          <AuthMessage error={resendError} />
          <AuthBottom>
            <MainButton
              type="button"
              busy={resending}
              onClick={async () => {
                if (resending) return;
                setResending(true);
                setResendError(null);
                try {
                  const result = await resetCodeService(email).resendOtp(email);
                  if (result.ok) {
                    reset.reset();
                    setToken(null);
                  } else {
                    setResendError(result.message);
                  }
                } catch {
                  setResendError(
                    "Couldn't send a new code. Check your connection.",
                  );
                } finally {
                  setResending(false);
                }
              }}
            >
              Send a new code
            </MainButton>
          </AuthBottom>
        </AuthStep>
      );
    }
    return (
      <NewPasswordForm
        email={email}
        busy={reset.isPending}
        error={reset.error}
        onSubmit={(password) => reset.mutate(password)}
        onEdit={() => {
          if (reset.isError) reset.reset();
        }}
      />
    );
  }

  return (
    <CodeStep
      email={email}
      title={title}
      description={
        description ?? (
          <>
            If <Email>{email}</Email> has a Habits Pen account, we sent it a
            6-digit code. It works for 15 minutes.
          </>
        )
      }
      onBack={onBack}
      onAccepted={setToken}
    />
  );
}

function CodeStep({
  email,
  title,
  description,
  onBack,
  onAccepted,
}: {
  email: string;
  title: string;
  description: React.ReactNode;
  onBack?: () => void;
  onAccepted: (token: string | null) => void;
}) {
  const service = useMemo(() => resetCodeService(email), [email]);
  const entry = useCodeEntry({
    verify: (code) => service.verifyOtp(email, code),
    resend: () => service.resendOtp(email),
    onAccepted: (result) => onAccepted(result.token ?? null),
  });
  const { phase, cooldown, resending } = entry;
  const settled = phase === "accepted";

  return (
    <AuthStepForm title={title} subtitle={description} onSubmit={entry.submit}>
      <div className="hp-fieldset">
        <CodeBoxes entry={entry} describedBy="code-message" />
        <AuthMessage id="code-message" error={entry.error} note={entry.note} />
      </div>
      <AuthBottom>
        <MainButton
          busy={phase === "verifying"}
          disabled={settled}
          icon={
            settled ? (
              <CheckIcon size={20} className="hp-cta__check" />
            ) : undefined
          }
        >
          Verify code
        </MainButton>
        <p className="hp-row">
          Didn&apos;t get it?
          <button
            type="button"
            className="hp-inline-action"
            disabled={cooldown > 0 || resending || phase !== "idle"}
            onClick={() => void entry.sendAgain()}
          >
            {resending
              ? "Sending…"
              : cooldown > 0
                ? `Resend in ${formatCountdown(cooldown)}`
                : "Resend code"}
          </button>
        </p>
        {onBack && (
          <SecondaryButton
            disabled={phase === "verifying" || settled}
            onClick={onBack}
          >
            Use a different email
          </SecondaryButton>
        )}
      </AuthBottom>
    </AuthStepForm>
  );
}
