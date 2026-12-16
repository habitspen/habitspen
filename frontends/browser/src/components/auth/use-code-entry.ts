"use client";

// The state of the 6-digit code boxes (code-boxes.tsx draws them): the
// digits, checking a full code with the server (lib/otp.ts), the ACCEPT and
// FAILED waves, and "Resend code" with its wait.

import { useCallback, useEffect, useRef, useState } from "react";
import { formatRateLimitMessage, useDeadlineCountdown } from "@/lib/cooldown";
import {
  type OtpSendResult,
  type OtpVerifyResult,
  RESEND_COOLDOWN_SECONDS,
} from "@/lib/otp";

export type CodePhase = "idle" | "verifying" | "accepted" | "failed";

export const CODE_LENGTH = 6;

const SUBMIT_DELAY_MS = 120;
const MIN_VERIFY_MS = 350;
const ACCEPT_WAVE_STEP_MS = 62;
const ACCEPT_HOLD_MS = 1100;
const FAIL_WAVE_STEP_MS = 44;
const FAIL_HOLD_MS = 1300;

export interface CodeEntryOptions {
  /** Checks a full code. Never logged. */
  verify: (code: string) => Promise<OtpVerifyResult>;
  /** After ACCEPT has shown for a moment. */
  onAccepted: (result: Extract<OtpVerifyResult, { ok: true }>) => void;
  /** Sends a new code. */
  resend?: () => Promise<OtpSendResult>;
  /** Seconds before "Resend code" can be pressed (one was just sent). */
  initialCooldown?: number;
}

export function useCodeEntry({
  verify,
  onAccepted,
  resend,
  initialCooldown = RESEND_COOLDOWN_SECONDS,
}: CodeEntryOptions) {
  const [code, setCode] = useState("");
  const [phase, setPhase] = useState<CodePhase>("idle");
  const [waveIndex, setWaveIndex] = useState(-1);
  const [focused, setFocused] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [rateLimitBase, setRateLimitBase] = useState<string | null>(null);
  const [note, setNote] = useState<string | null>(null);
  const [resending, setResending] = useState(false);
  const countdown = useDeadlineCountdown();
  // Bumped for each typed box, so its digit drops in anew.
  const [slotKeys, setSlotKeys] = useState<number[]>(() =>
    Array(CODE_LENGTH).fill(0),
  );

  // The input, kept in a closure made once (not a ref), so nothing handed
  // out here is read while rendering (the React Compiler's rule).
  const [input] = useState(() => {
    let element: HTMLInputElement | null = null;
    return {
      /** Spread on the <input>. */
      props: {
        ref: (node: HTMLInputElement | null) => {
          element = node;
        },
      },
      focus: () => element?.focus({ preventScroll: true }),
    };
  });
  const timersRef = useRef<number[]>([]);
  const mountedRef = useRef(true);
  const verifyRef = useRef(verify);
  const onAcceptedRef = useRef(onAccepted);

  useEffect(() => {
    verifyRef.current = verify;
    onAcceptedRef.current = onAccepted;
  });

  const schedule = useCallback((fn: () => void, ms: number) => {
    const id = window.setTimeout(() => {
      timersRef.current = timersRef.current.filter((item) => item !== id);
      if (mountedRef.current) fn();
    }, ms);
    timersRef.current.push(id);
  }, []);

  const startCountdown = countdown.start;
  useEffect(() => {
    if (initialCooldown > 0) startCountdown(initialCooldown);
  }, [initialCooldown, startCountdown]);

  useEffect(() => {
    mountedRef.current = true;
    // The cursor goes to the boxes on desktops; on touch screens that would
    // pop the keyboard up before the person has read the page.
    if (window.matchMedia("(pointer: fine)").matches) {
      input.focus();
    }
    return () => {
      mountedRef.current = false;
      for (const id of timersRef.current) window.clearTimeout(id);
      timersRef.current = [];
    };
  }, [input]);

  const runVerify = useCallback(
    async (submitted: string) => {
      setPhase("verifying");
      setError(null);
      setRateLimitBase(null);
      setNote(null);
      const startedAt = performance.now();

      let result: OtpVerifyResult;
      try {
        result = await verifyRef.current(submitted);
      } catch {
        result = {
          ok: false,
          kind: "network",
          message:
            "Can't reach the server right now. Check your connection and try again.",
        };
      }
      if (!mountedRef.current) return;

      const wait = Math.max(0, MIN_VERIFY_MS - (performance.now() - startedAt));
      schedule(() => {
        if (result.ok) {
          setPhase("accepted");
          setWaveIndex(0);
          for (let i = 1; i < CODE_LENGTH; i++) {
            schedule(() => setWaveIndex(i), i * ACCEPT_WAVE_STEP_MS);
          }
          schedule(
            () => onAcceptedRef.current(result),
            (CODE_LENGTH - 1) * ACCEPT_WAVE_STEP_MS + ACCEPT_HOLD_MS,
          );
          return;
        }
        // Only a wrong code gets FAILED; an expired code, a wait or no
        // connection just says so.
        if (result.kind === "invalid") {
          setPhase("failed");
          setWaveIndex(0);
          for (let i = 1; i < CODE_LENGTH; i++) {
            schedule(() => setWaveIndex(i), i * FAIL_WAVE_STEP_MS);
          }
          schedule(
            () => {
              setCode("");
              setWaveIndex(-1);
              setPhase("idle");
              setError(result.message);
              input.focus();
            },
            (CODE_LENGTH - 1) * FAIL_WAVE_STEP_MS + FAIL_HOLD_MS,
          );
          return;
        }
        setPhase("idle");
        setWaveIndex(-1);
        if (result.kind === "rate_limited" && result.retryAfterSeconds) {
          setRateLimitBase(result.message);
          setError(null);
          countdown.start(result.retryAfterSeconds);
        } else {
          setRateLimitBase(null);
          setError(result.message);
        }
        input.focus();
      }, wait);
    },
    [schedule, input, countdown],
  );

  const onChange = (raw: string) => {
    if (phase !== "idle") return;
    const digits = raw.replace(/\D/g, "").slice(0, CODE_LENGTH);
    if (digits === code) return;
    setError(null);
    setRateLimitBase(null);
    setNote(null);
    setSlotKeys((keys) =>
      keys.map((key, i) =>
        digits[i] && digits[i] !== code[i] ? key + 1 : key,
      ),
    );
    setCode(digits);
    if (digits.length === CODE_LENGTH) {
      schedule(() => void runVerify(digits), SUBMIT_DELAY_MS);
    }
  };

  /** The main button (or Enter): checks the code, or asks for the rest. */
  const submit = (event: React.FormEvent) => {
    event.preventDefault();
    if (phase !== "idle") return;
    if (code.length < CODE_LENGTH) {
      setError(`Enter all ${CODE_LENGTH} digits of the code.`);
      input.focus();
      return;
    }
    void runVerify(code);
  };

  const sendAgain = async () => {
    if (!resend || countdown.active || resending || phase !== "idle") return;
    setResending(true);
    setError(null);
    setRateLimitBase(null);
    setNote(null);
    try {
      const result = await resend();
      if (!mountedRef.current) return;
      if (result.ok) {
        countdown.start(result.cooldownSeconds ?? RESEND_COOLDOWN_SECONDS);
        setCode("");
        setWaveIndex(-1);
        setNote("A new code is on its way. The one before no longer works.");
        input.focus();
      } else {
        if (result.retryAfterSeconds) {
          setRateLimitBase(result.message);
          setError(null);
          countdown.start(result.retryAfterSeconds);
        } else {
          setError(result.message);
        }
      }
    } catch {
      if (mountedRef.current) {
        setError("Couldn't send a new code. Check your connection.");
      }
    } finally {
      if (mountedRef.current) setResending(false);
    }
  };

  const displayError =
    rateLimitBase && countdown.active
      ? formatRateLimitMessage(rateLimitBase, countdown.seconds)
      : error;
  const displayNote =
    note ??
    (rateLimitBase && countdown.expired ? "You can try again now." : null);

  return {
    code,
    phase,
    waveIndex,
    focused,
    setFocused,
    error: displayError,
    note: displayNote,
    cooldown: countdown.seconds,
    resending,
    slotKeys,
    inputProps: input.props,
    focus: input.focus,
    onChange,
    submit,
    sendAgain,
    canResend: Boolean(resend),
  };
}

export type CodeEntry = ReturnType<typeof useCodeEntry>;
