"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import {
  AuthBottom,
  AuthField,
  AuthMessage,
  AuthStep,
  AuthText,
  Email,
  formValues,
  MainButton,
  MainLink,
  SecondaryButton,
  SecondaryLink,
} from "@/components/auth/controls";
import { NewPasswordForm } from "@/components/auth/new-password-form";
import {
  LinkChecking,
  LinkFailed,
  LinkGone,
  linkGone,
  useLink,
  useLinkToken,
} from "@/components/link-page";
import { ApiError, api } from "@/lib/api";
import { EMAIL_PATTERN } from "@/lib/auth-flow";
import { broadcastAuthEvent, setPrefillEmail } from "@/lib/auth-sync";
import { formatCountdown, useRateLimitCooldown } from "@/lib/cooldown";

// Opened from the email sent at sign-up: confirms the address as soon as it
// opens, then sends the visitor to log in. There is nothing to choose, unless
// the address was signed up more than once: then the password is chosen here,
// by the person who has the email (ChoosePassword).
export default function VerifyEmailPage() {
  const client = useQueryClient();
  const token = useLinkToken();
  const verify = useQuery({
    queryKey: ["verify", token],
    queryFn: () => api.verifyEmail(token!),
    enabled: !!token,
    retry: false,
    staleTime: Infinity,
    gcTime: 0,
  });
  const currentSession = useQuery({
    queryKey: ["me-optional"],
    queryFn: api.me,
    enabled: !!verify.data,
    retry: false,
    staleTime: 0,
    meta: { skipAuthRedirect: true },
  });
  const switchOut = useMutation({
    mutationFn: api.logout,
    onSuccess: () => {
      if (!verify.data) return;
      client.clear();
      broadcastAuthEvent({ kind: "logout" });
      setPrefillEmail(verify.data.email);
      // eslint-disable-next-line @next/next/no-location-assign-relative-destination
      window.location.assign("/login");
    },
    onError: (error) => {
      if (error instanceof ApiError && error.status === 401 && verify.data) {
        client.clear();
        broadcastAuthEvent({ kind: "logout" });
        setPrefillEmail(verify.data.email);
        // eslint-disable-next-line @next/next/no-location-assign-relative-destination
        window.location.assign("/login");
      }
    },
  });

  if (token === null || linkGone(verify.error)) {
    return (
      <LinkGone message={verify.error?.message}>
        <SendAgain />
      </LinkGone>
    );
  }
  if (token && passwordNeeded(verify.error)) {
    return (
      <ChoosePassword
        token={token}
        onConfirmed={(done) => client.setQueryData(["verify", token], done)}
      />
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

  const confirmedEmail = verify.data.email;
  const activeUser = currentSession.data;
  const sameUser =
    activeUser &&
    activeUser.email.toLowerCase() === confirmedEmail.toLowerCase();
  const otherUser = activeUser && !sameUser ? activeUser : null;

  return (
    <AuthStep
      title="Email confirmed."
      subtitle={
        sameUser ? (
          <>
            <Email>{confirmedEmail}</Email> is ready.
          </>
        ) : (
          <>
            <Email>{confirmedEmail}</Email> is ready. Welcome to Habits Pen: log
            in here or in the phone app to start tracking.
          </>
        )
      }
    >
      {otherUser && (
        <>
          <AuthText>
            This browser is currently signed in as{" "}
            <Email>{otherUser.email}</Email>.
          </AuthText>
          <AuthMessage error={switchOut.error} />
        </>
      )}
      <AuthBottom>
        {sameUser ? (
          <MainLink href="/" plain>
            Open Habits Pen
          </MainLink>
        ) : otherUser ? (
          <>
            <MainButton
              type="button"
              busy={switchOut.isPending}
              onClick={() => switchOut.mutate()}
            >
              Sign out &amp; log in as {confirmedEmail}
            </MainButton>
            <SecondaryLink href="/" plain>
              Stay signed in
            </SecondaryLink>
          </>
        ) : (
          <MainLink href="/login" plain>
            Log in
          </MainLink>
        )}
      </AuthBottom>
    </AuthStep>
  );
}

/** The address was signed up more than once, so the link alone isn't enough. */
function passwordNeeded(error: unknown): boolean {
  return error instanceof ApiError && error.code === "password_needed";
}

/** Whoever opened the emailed link chooses the password, then it's confirmed. */
function ChoosePassword({
  token,
  onConfirmed,
}: {
  token: string;
  onConfirmed: (done: { email: string }) => void;
}) {
  const link = useLink("verify");
  const confirm = useMutation({
    mutationFn: (password: string) => api.verifyEmail(token, password),
    onSuccess: onConfirmed,
  });
  if (link.step === "reading") return <LinkChecking title="Your password" />;
  if (link.step === "gone" || linkGone(confirm.error)) {
    return (
      <LinkGone
        message={link.step === "gone" ? link.message : confirm.error?.message}
      >
        <SendAgain />
      </LinkGone>
    );
  }
  if (link.step === "failed") {
    return (
      <LinkFailed title="Your password" error={link.error} retry={link.retry} />
    );
  }
  return (
    <NewPasswordForm
      title="Choose your password."
      subtitle={
        <>
          <Email>{link.link.email}</Email> was signed up more than once, so
          choose the password you want to log in with.
        </>
      }
      action="Confirm my email"
      email={link.link.email}
      busy={confirm.isPending}
      error={confirm.error}
      onSubmit={(password) => confirm.mutate(password)}
      onEdit={() => {
        if (confirm.isError) confirm.reset();
      }}
    />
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
  const cooldown = useRateLimitCooldown(resend.error);
  if (resend.isSuccess) {
    return <AuthMessage note={resend.data.detail} />;
  }
  return (
    <form
      className="hp-fieldset"
      noValidate
      onSubmit={(event) => {
        event.preventDefault();
        if (resend.isPending || mailOff || cooldown.active) return;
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
      <SecondaryButton
        type="submit"
        disabled={resend.isPending || mailOff || cooldown.active}
      >
        {resend.isPending
          ? "Sending…"
          : cooldown.active
            ? `Try again in ${formatCountdown(cooldown.seconds)}`
            : "Send a new link"}
      </SecondaryButton>
    </form>
  );
}
