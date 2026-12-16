"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import {
  AuthBottom,
  AuthField,
  AuthLink,
  AuthMessage,
  AuthStep,
  AuthStepForm,
  AuthText,
  Email,
  formValues,
  MainButton,
  SecondaryLink,
} from "@/components/auth/controls";
import {
  LinkChecking,
  LinkFailed,
  LinkGone,
  linkGone,
  useLink,
  useLinkToken,
} from "@/components/link-page";
import { api } from "@/lib/api";
import { EMAIL_PATTERN } from "@/lib/auth-flow";
import { broadcastAuthEvent } from "@/lib/auth-sync";
import { useHydrated } from "@/lib/browser";
import { formatCountdown, useRateLimitCooldown } from "@/lib/cooldown";

// The public page for deleting an account: works without the app and without logging in.
export default function DeleteAccountPage() {
  const token = useLinkToken();
  if (token === undefined) return <LinkChecking title="Delete your account" />;
  return token ? <ConfirmDeletion /> : <AskForLink />;
}

const WHAT_GOES =
  "Deleting removes your habits, your log, your notes and the account itself, and logs out every device. It can't be undone.";

function AskForLink() {
  const hydrated = useHydrated();
  const [problem, setProblem] = useState<string | null>(null);
  const features = useQuery({
    queryKey: ["features"],
    queryFn: api.features,
    staleTime: 60_000,
  });
  const mailOff = features.data?.email === false;
  const ask = useMutation({
    mutationFn: (email: string) => api.requestDeletion(email),
  });
  const cooldown = useRateLimitCooldown(ask.error);

  if (ask.isSuccess) {
    return (
      <AuthStep title="Check your email." subtitle={ask.data.detail}>
        <AuthText>
          The link works for 1 hour and asks you to confirm once more. Nothing
          is deleted until you do.
        </AuthText>
      </AuthStep>
    );
  }

  return (
    <AuthStepForm
      title="Delete your account."
      subtitle="Enter the email address of your Habits Pen account. We'll send it a link to confirm the deletion."
      onSubmit={(event) => {
        event.preventDefault();
        if (ask.isPending || mailOff || cooldown.active) return;
        const email = (formValues(event.currentTarget).email ?? "").trim();
        if (!EMAIL_PATTERN.test(email)) {
          setProblem("Enter a valid email address, like name@example.com.");
          return;
        }
        ask.mutate(email);
      }}
      onChange={() => {
        setProblem(null);
        if (ask.isError) ask.reset();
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
          invalid={Boolean(problem)}
        />
        <AuthMessage
          error={problem ?? ask.error}
          note={
            mailOff
              ? "Email isn't set up on this server right now, so deletion links can't be sent. Log in to delete your account in Settings."
              : undefined
          }
        />
      </div>
      <AuthText>
        {WHAT_GOES} Copies in the server&apos;s encrypted backups disappear
        within 32 days. Want a copy first? Log in and export your data from
        Settings, where you can also delete the account.
      </AuthText>
      <AuthBottom>
        <MainButton
          busy={ask.isPending}
          disabled={!hydrated || mailOff || cooldown.active}
        >
          {cooldown.active
            ? `Try again in ${formatCountdown(cooldown.seconds)}`
            : "Send the deletion link"}
        </MainButton>
        <SecondaryLink href="/login">Log in instead</SecondaryLink>
      </AuthBottom>
    </AuthStepForm>
  );
}

function ConfirmDeletion() {
  const link = useLink("delete");
  const remove = useMutation({
    mutationFn: () =>
      api.confirmDeletion(link.step === "ready" ? link.token : ""),
    onSuccess: () => broadcastAuthEvent({ kind: "logout" }),
  });

  if (remove.isSuccess) {
    return (
      <AuthStep
        title="Account deleted."
        subtitle={
          <>
            <Email>{remove.data.email}</Email> and everything in it were
            deleted. Phones remove their copy the next time they connect.
          </>
        }
      >
        <AuthText>
          Thanks for using Habits Pen.{" "}
          <AuthLink href="/signup">Create a new account</AuthLink>
        </AuthText>
      </AuthStep>
    );
  }
  if (link.step === "reading") {
    return <LinkChecking title="Delete your account" />;
  }
  if (link.step === "gone" || linkGone(remove.error)) {
    return (
      <LinkGone
        message={link.step === "gone" ? link.message : remove.error?.message}
        again={{ href: "/delete-account", label: "Ask for a new link" }}
      />
    );
  }
  if (link.step === "failed") {
    return (
      <LinkFailed
        title="Delete your account"
        error={link.error}
        retry={link.retry}
      />
    );
  }

  return (
    <AuthStep
      title="Delete your account?"
      subtitle={
        <>
          This deletes the Habits Pen account <Email>{link.link.email}</Email>{" "}
          for good.
        </>
      }
    >
      <AuthText>
        {WHAT_GOES} Copies in the server&apos;s encrypted backups disappear
        within 32 days.
      </AuthText>
      <AuthMessage error={remove.error} />
      <AuthBottom>
        <MainButton
          type="button"
          busy={remove.isPending}
          onClick={() => remove.mutate()}
        >
          Delete my account
        </MainButton>
        <SecondaryLink href="/" plain>
          Keep my account
        </SecondaryLink>
      </AuthBottom>
    </AuthStep>
  );
}
