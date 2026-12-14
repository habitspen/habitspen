"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import {
  AuthBottom,
  AuthField,
  AuthMessage,
  AuthStep,
  AuthText,
  Email,
  formValues,
  MainLink,
  SecondaryButton,
} from "@/components/auth/controls";
import {
  LinkChecking,
  LinkFailed,
  LinkGone,
  linkGone,
  useLinkToken,
} from "@/components/link-page";
import { api } from "@/lib/api";
import { EMAIL_PATTERN } from "@/lib/auth-flow";

// Opened from the email sent at sign-up: confirms the address as soon as it
// opens (nothing to choose), then sends the visitor to log in.
export default function VerifyEmailPage() {
  const token = useLinkToken();
  const verify = useQuery({
    queryKey: ["verify", token],
    queryFn: () => api.verifyEmail(token!),
    enabled: !!token,
    retry: false,
    staleTime: Infinity,
    gcTime: 0,
  });

  if (token === null || linkGone(verify.error)) {
    return (
      <LinkGone message={verify.error?.message}>
        <SendAgain />
      </LinkGone>
    );
  }
  if (verify.error) {
    return (
      <LinkFailed
        title="Confirming your email"
        error={verify.error}
        retry={() => void verify.refetch()}
      />
    );
  }
  if (!verify.data) return <LinkChecking title="Confirming your email" />;

  return (
    <AuthStep
      title="Email confirmed."
      subtitle={
        <>
          <Email>{verify.data.email}</Email> is ready. Welcome to Habits Pen:
          log in here or in the phone app to start tracking.
        </>
      }
    >
      <AuthBottom>
        <MainLink href="/login">Log in</MainLink>
      </AuthBottom>
    </AuthStep>
  );
}

/** A new confirmation link, for a sign-up whose link ran out. */
function SendAgain() {
  const [problem, setProblem] = useState<string | null>(null);
  const features = useQuery({
    queryKey: ["features"],
    queryFn: api.features,
    staleTime: 60_000,
  });
  const mailOff = features.data?.email === false;
  const resend = useMutation({
    mutationFn: (email: string) => api.resendVerification(email),
  });
  if (resend.isSuccess) {
    return <AuthMessage note={resend.data.detail} />;
  }
  return (
    <form
      className="hp-fieldset"
      noValidate
      onSubmit={(event) => {
        event.preventDefault();
        if (resend.isPending || mailOff) return;
        const email = (formValues(event.currentTarget).email ?? "").trim();
        if (!EMAIL_PATTERN.test(email)) {
          setProblem("Enter a valid email address, like name@example.com.");
          return;
        }
        resend.mutate(email);
      }}
      onChange={() => setProblem(null)}
      style={{ gap: 12 }}
    >
      <AuthText>
        Signed up but didn&apos;t confirm yet? Get a new link:
      </AuthText>
      <AuthField
        id="email"
        label="Email"
        type="email"
        inputMode="email"
        autoComplete="email"
        placeholder="you@example.com"
        spellCheck={false}
        autoCapitalize="none"
        required
        invalid={Boolean(problem)}
      />
      <AuthMessage
        error={problem ?? resend.error}
        note={
          mailOff
            ? "Email isn't set up on this server right now, so confirmation links can't be sent."
            : undefined
        }
      />
      <SecondaryButton type="submit" disabled={resend.isPending || mailOff}>
        {resend.isPending ? "Sending…" : "Send a new link"}
      </SecondaryButton>
    </form>
  );
}
