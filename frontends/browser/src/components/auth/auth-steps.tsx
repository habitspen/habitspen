"use client";

// The step after signing up: the confirmation link is on its way.

import { formatCountdown } from "@/lib/cooldown";
import {
  AuthBottom,
  AuthMessage,
  AuthStep,
  AuthText,
  Email,
  MainButton,
  MainLink,
  SecondaryButton,
} from "./controls";
import type { AuthFlowState } from "./use-auth-flow";

export function CheckEmailStep({
  flow,
  email,
}: {
  flow: AuthFlowState;
  email: string;
}) {
  const { resendVerify, resendWait } = flow;

  return (
    <AuthStep
      title="Check your email."
      subtitle={
        <>
          We sent a confirmation link to <Email>{email}</Email>. Open it to
          confirm your address, then log in here or in the phone app.
        </>
      }
    >
      <div className="hp-fieldset">
        <AuthText>
          The link works for 24 hours. Nothing there? Check your spam folder, or
          send it again.
        </AuthText>
        <AuthMessage
          error={resendVerify.error}
          note={resendVerify.isSuccess ? "Sent again. Check your email." : null}
        />
      </div>

      <AuthBottom>
        <MainButton
          type="button"
          onClick={() => {
            flow.backToForm();
            flow.switchMode("login");
          }}
        >
          Back to log in
        </MainButton>
        <SecondaryButton
          disabled={resendWait > 0 || resendVerify.isPending}
          onClick={() => resendVerify.mutate(email)}
        >
          {resendVerify.isPending
            ? "Sending…"
            : resendWait > 0
              ? `Send it again in ${formatCountdown(resendWait)}`
              : "Send it again"}
        </SecondaryButton>
      </AuthBottom>
    </AuthStep>
  );
}

/** Shown on /signup or /login?switch=1 when this browser already has an active session. */
export function AlreadySignedInStep({ flow }: { flow: AuthFlowState }) {
  const user = flow.existingUser;
  if (!user) return null;
  const isSignup = flow.mode === "signup";
  return (
    <AuthStep
      title="Already signed in."
      subtitle={
        <>
          This browser is signed in as <Email>{user.email}</Email>.
        </>
      }
    >
      <AuthText>
        {isSignup
          ? "To create a different account, sign out of this one first."
          : "Continue to your account, or sign out to switch to another."}
      </AuthText>
      <AuthMessage error={flow.switchOutError} />
      <AuthBottom>
        <MainLink href={flow.redirectTarget} plain>
          Continue as {user.display_name || user.email}
        </MainLink>
        <SecondaryButton
          disabled={flow.switchOut.isPending}
          onClick={() => flow.switchOut.mutate()}
        >
          {flow.switchOut.isPending
            ? "Signing out…"
            : isSignup
              ? "Sign out to create an account"
              : "Sign out and switch account"}
        </SecondaryButton>
      </AuthBottom>
    </AuthStep>
  );
}
