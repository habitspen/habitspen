// What the 6-digit code boxes (components/auth/code-boxes.tsx) talk to.
//
// The server emails a 6-digit code for a password reset ("Forgot password?"
// and "This wasn't me"; the owner's choice, 24 November 2026).
// `resetCodeService` checks it (POST /api/auth/password/code, which swaps the
// right code for a reset secret) and sends a new one (the same request as
// "Forgot password?").

import { ApiError, api } from "./api";

export type OtpErrorKind =
  "invalid" | "expired" | "rate_limited" | "mail_off" | "network" | "error";

export type OtpSendResult =
  | { ok: true; cooldownSeconds?: number }
  | {
      ok: false;
      kind: Exclude<OtpErrorKind, "invalid">;
      message: string;
      retryAfterSeconds?: number;
    };

export type OtpVerifyResult =
  | {
      ok: true;
      redirectTo?: string;
      /** A password reset: the secret to send with the new password. */
      token?: string;
    }
  | {
      ok: false;
      kind: OtpErrorKind;
      message: string;
      retryAfterSeconds?: number;
    };

export interface OtpService {
  sendOtp: (email: string) => Promise<OtpSendResult>;
  verifyOtp: (email: string, code: string) => Promise<OtpVerifyResult>;
  resendOtp: (email: string) => Promise<OtpSendResult>;
}

/**
 * Maps an HTTP/API error into a structured OTP error kind so the UI triggers
 * the FAILED morph ONLY on truly invalid codes, never on network outages or
 * expired/rate-limited states.
 */
export function classifyOtpError(error: unknown): {
  kind: OtpErrorKind;
  message: string;
  retryAfterSeconds?: number;
} {
  if (error instanceof ApiError) {
    if (error.code === "mail_off") {
      return {
        kind: "mail_off",
        message:
          error.message || "Email isn't set up on this server right now.",
      };
    }
    if (error.status === 0 || error.status >= 500) {
      return {
        kind: "network",
        message:
          error.message ||
          "Can't reach the server right now. Check your connection and try again.",
      };
    }
    if (error.status === 429) {
      return {
        kind: "rate_limited",
        message:
          error.message || "Too many attempts. Wait a moment and try again.",
        ...(error.retryAfter ? { retryAfterSeconds: error.retryAfter } : {}),
      };
    }
    if (
      error.status === 410 ||
      error.code === "code_gone" ||
      error.code === "link_gone"
    ) {
      return {
        kind: "expired",
        message:
          error.message ||
          "This verification code has expired. Request a new one.",
      };
    }
    if (
      error.code === "code_wrong" ||
      error.code === "invalid_otp" ||
      error.status === 400
    ) {
      return {
        kind: "invalid",
        message: error.message || "That code didn't match. Please try again.",
      };
    }
    return {
      kind: "error",
      message: error.message || "Something went wrong. Please try again.",
    };
  }
  return {
    kind: "network",
    message: "Connection interrupted. Check your network and try again.",
  };
}

/** Seconds before "Resend code" can be pressed again (matches server 1-minute cooldown). */
export const RESEND_COOLDOWN_SECONDS = 60;

/**
 * The password reset code for one address: `verifyOtp` swaps the right code
 * for the reset secret (in `token`); `sendOtp` / `resendOtp` email a new code
 * (the old one stops working). A wrong code is "invalid" (the FAILED morph,
 * with the server's sentence: tries left, or the last try); a code tried too
 * often is "expired"; waits are "rate_limited"; no answer is "network".
 */
export function resetCodeService(email: string): OtpService {
  const send = async (): Promise<OtpSendResult> => {
    try {
      await api.forgotPassword(email);
      return { ok: true, cooldownSeconds: RESEND_COOLDOWN_SECONDS };
    } catch (error) {
      const { kind, message, retryAfterSeconds } = classifyOtpError(error);
      return {
        ok: false,
        kind: kind === "invalid" ? "error" : kind,
        message,
        ...(retryAfterSeconds ? { retryAfterSeconds } : {}),
      };
    }
  };
  return {
    sendOtp: send,
    resendOtp: send,
    async verifyOtp(_email, code) {
      try {
        const result = await api.checkResetCode(email, code);
        return { ok: true, token: result.token };
      } catch (error) {
        return { ok: false, ...classifyOtpError(error) };
      }
    },
  };
}
