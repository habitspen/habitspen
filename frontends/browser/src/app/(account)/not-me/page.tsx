"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import {
  AuthBottom,
  AuthMessage,
  AuthStep,
  AuthText,
  Email,
  MainButton,
  MainLink,
  SecondaryLink,
} from "@/components/auth/controls";
import { ResetCodeSteps } from "@/components/auth/reset-code-steps";
import {
  LinkChecking,
  LinkFailed,
  LinkGone,
  linkGone,
  useLink,
} from "@/components/link-page";
import { api } from "@/lib/api";
import { broadcastAuthEvent } from "@/lib/auth-sync";

const TITLE = "Wasn't you?";

export default function NotMePage() {
  const client = useQueryClient();
  const link = useLink("not_me");
  const secure = useMutation({
    mutationFn: () => api.notMe(link.step === "ready" ? link.token : ""),
    // This browser was logged out too: forget whatever it held.
    onSuccess: () => {
      client.clear();
      broadcastAuthEvent({ kind: "logout" });
    },
  });

  if (secure.isSuccess) {
    const done = secure.data;
    const signedOut = (
      <>
        Every device was logged out and your old password no longer works
        {done.restored_email && (
          <>
            , and the account&apos;s email is <Email>{done.email}</Email> again
          </>
        )}
        .
      </>
    );
    if (done.reset_sent) {
      // The code went to the account's address: enter it here, then choose
      // a new password (components/auth/reset-code-steps.tsx).
      return (
        <ResetCodeSteps
          email={done.email}
          title="Your account is secured."
          description={
            <>
              {signedOut} Now enter the 6-digit code we sent there, and choose a
              new password you don&apos;t use anywhere else. The code works for
              15 minutes.
            </>
          }
        />
      );
    }
    return (
      <AuthStep title="Your account is secured." subtitle={signedOut}>
        <AuthText>
          Email isn&apos;t set up on this server right now, so no code was sent.
          Choose a new password with &ldquo;Forgot password?&rdquo; on the
          log-in page once it is.
        </AuthText>
        <AuthBottom>
          <MainLink href="/login">Log in</MainLink>
        </AuthBottom>
      </AuthStep>
    );
  }
  if (link.step === "reading") return <LinkChecking title={TITLE} />;
  if (link.step === "gone" || linkGone(secure.error)) {
    return (
      <LinkGone
        message={link.step === "gone" ? link.message : secure.error?.message}
        again={{ href: "/forgot-password", label: "Choose a new password" }}
      >
        <AuthText>
          These links work for 7 days, once. If someone else may know your
          password, choose a new one: that logs out every device.
        </AuthText>
      </LinkGone>
    );
  }
  if (link.step === "failed") {
    return <LinkFailed title={TITLE} error={link.error} retry={link.retry} />;
  }

  const restore =
    link.link.new_email && link.link.new_email !== link.link.email
      ? link.link.new_email
      : null;

  return (
    <AuthStep
      title={TITLE}
      subtitle={
        <>
          Secure the Habits Pen account <Email>{link.link.email}</Email>.
        </>
      }
    >
      <ul className="hp-list">
        <li>Your current password stops working right away.</li>
        <li>Every device is logged out, this one too.</li>
        <li>
          Any change waiting for confirmation, such as a new email address, is
          cancelled.
        </li>
        {restore && (
          <li>
            The account&apos;s email goes back to <Email>{restore}</Email>.
          </li>
        )}
        <li>
          We send {restore ? "that address" : "you"} a 6-digit code to choose a
          new password.
        </li>
      </ul>
      <AuthMessage error={secure.error} />
      <AuthBottom>
        <MainButton
          type="button"
          busy={secure.isPending}
          onClick={() => secure.mutate()}
        >
          Secure my account
        </MainButton>
        <SecondaryLink href="/" plain>
          It was me
        </SecondaryLink>
      </AuthBottom>
    </AuthStep>
  );
}
