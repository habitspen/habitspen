"use client";

import { useMutation } from "@tanstack/react-query";
import {
  AuthBottom,
  AuthLink,
  AuthMessage,
  AuthStep,
  AuthText,
  Email,
  MainButton,
} from "@/components/auth/controls";
import {
  LinkChecking,
  LinkFailed,
  LinkGone,
  linkGone,
  useLink,
} from "@/components/link-page";
import { api } from "@/lib/api";

const TITLE = "Didn't sign up?";

/** "21 December 2026": always with its month. */
function longDate(ms: number): string {
  return new Date(ms).toLocaleDateString("en-GB", {
    day: "numeric",
    month: "long",
    year: "numeric",
  });
}

export default function NotSignedUpPage() {
  const link = useLink("verify");
  const refuse = useMutation({
    mutationFn: () => api.refuseSignUp(link.step === "ready" ? link.token : ""),
  });

  if (refuse.isSuccess) {
    return (
      <AuthStep
        title="Sign-up deleted."
        subtitle={
          <>
            Nothing is left of the sign-up for{" "}
            <Email>{refuse.data.email}</Email>.
          </>
        }
      >
        <AuthText>
          This address gets no more sign-up emails from Habits Pen until{" "}
          {longDate(refuse.data.blocked_until)}. Thanks for telling us.
        </AuthText>
      </AuthStep>
    );
  }
  if (link.step === "reading") return <LinkChecking title={TITLE} />;
  if (link.step === "gone" || linkGone(refuse.error)) {
    return (
      <LinkGone
        message={link.step === "gone" ? link.message : refuse.error?.message}
      >
        <AuthText>
          This link works for 24 hours, until the address is confirmed. If an
          account was made with your address and you don&apos;t want it, delete
          it on the <AuthLink href="/delete-account">deletion page</AuthLink>.
        </AuthText>
      </LinkGone>
    );
  }
  if (link.step === "failed") {
    return <LinkFailed title={TITLE} error={link.error} retry={link.retry} />;
  }

  return (
    <AuthStep
      title={TITLE}
      subtitle={
        <>
          Someone signed up for Habits Pen with <Email>{link.link.email}</Email>
          .
        </>
      }
    >
      <ul className="hp-list">
        <li>The sign-up is deleted.</li>
        <li>
          This address gets no sign-up emails from Habits Pen for 30 days.
        </li>
        <li>
          Whoever keeps signing up with other people&apos;s addresses is stopped
          from asking for more emails.
        </li>
      </ul>
      <AuthText>
        Did you sign up after all? Then open &ldquo;Confirm my email&rdquo; in
        the email instead.
      </AuthText>
      <AuthMessage error={refuse.error} />
      <AuthBottom>
        <MainButton
          type="button"
          busy={refuse.isPending}
          onClick={() => refuse.mutate()}
        >
          I didn&apos;t sign up for this
        </MainButton>
      </AuthBottom>
    </AuthStep>
  );
}
