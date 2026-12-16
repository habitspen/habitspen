"use client";

// "Forgot password?": the address, then the emailed 6-digit code, then a new
// password (components/auth/reset-code-steps.tsx). The server answers the
// same whether or not the address has an account.

import { useMutation, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import {
  AuthBottom,
  AuthField,
  AuthMessage,
  AuthStepForm,
  formValues,
  MainButton,
  SecondaryLink,
} from "@/components/auth/controls";
import { ResetCodeSteps } from "@/components/auth/reset-code-steps";
import { api } from "@/lib/api";
import { EMAIL_PATTERN } from "@/lib/auth-flow";
import { useHydrated } from "@/lib/browser";
import { formatCountdown, useRateLimitCooldown } from "@/lib/cooldown";

export default function ForgotPasswordPage() {
  const hydrated = useHydrated();
  /** The address typed, kept for the box when going back from the code. */
  const [email, setEmail] = useState("");
  const [problem, setProblem] = useState<string | null>(null);
  const features = useQuery({
    queryKey: ["features"],
    queryFn: api.features,
    staleTime: 60_000,
  });
  const mailOff = features.data?.email === false;
  const forgot = useMutation({
    mutationFn: (address: string) => api.forgotPassword(address),
  });
  const cooldown = useRateLimitCooldown(forgot.error);

  if (forgot.isSuccess) {
    return (
      <ResetCodeSteps
        email={email}
        onBack={() => forgot.reset()}
        title="Check your email."
      />
    );
  }

  return (
    <AuthStepForm
      title="Forgot your password?"
      subtitle="Enter your email and we'll send you a 6-digit code to choose a new one."
      onSubmit={(event) => {
        event.preventDefault();
        if (forgot.isPending || mailOff || cooldown.active) return;
        const address = (formValues(event.currentTarget).email ?? "").trim();
        setEmail(address);
        if (!EMAIL_PATTERN.test(address)) {
          setProblem("Enter a valid email address, like name@example.com.");
          return;
        }
        forgot.mutate(address);
      }}
      onChange={() => {
        setProblem(null);
        if (forgot.isError) forgot.reset();
      }}
    >
      <div className="hp-fieldset">
        <AuthField
          id="email"
          label="Email"
          type="email"
          inputMode="email"
          autoComplete="username"
          placeholder="you@example.com"
          spellCheck={false}
          autoCapitalize="none"
          maxLength={254}
          required
          defaultValue={email}
          invalid={Boolean(problem)}
          aria-describedby="email-message"
        />
        <AuthMessage
          id="email-message"
          error={problem ?? forgot.error}
          note={
            mailOff
              ? "Email isn't set up on this server right now, so reset codes can't be sent."
              : undefined
          }
        />
      </div>
      <AuthBottom>
        {/* Disabled until React has taken over (the browser would send it). */}
        <MainButton
          busy={forgot.isPending}
          disabled={!hydrated || mailOff || cooldown.active}
        >
          {cooldown.active
            ? `Try again in ${formatCountdown(cooldown.seconds)}`
            : "Send the code"}
        </MainButton>
        <SecondaryLink href="/login">Back to log in</SecondaryLink>
      </AuthBottom>
    </AuthStepForm>
  );
}
