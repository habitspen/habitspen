"use client";

// The step after signing up: the confirmation link is on its way.

import {
  AuthBottom,
  AuthMessage,
  AuthStep,
  AuthText,
  Email,
  MainButton,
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
              ? `Send it again in ${resendWait}s`
              : "Send it again"}
        </SecondaryButton>
      </AuthBottom>
    </AuthStep>
  );
}
