"use client";

// The log-in / sign-up form (the owner's design, 25 November 2026). Every
// element that differs between the two modes is a Swap (motion in
// lib/motion.ts); the Name row opens with animated grid rows. Phones and
// wide screens arrange it differently (the approved canvases):
//   phone  "Welcome back." + a line, the toggle, the boxes, "Forgot password?"
//          on the right, then the main button, a grey secondary button and the
//          terms, pinned low
//   wide   "Log in to Habits Pen.", the toggle, the boxes, the main button,
//          "Forgot password?" (or the terms) centred under it, then the
//          orange-outlined secondary button
// Both arrangements are in the page; CSS shows one (app/habits-pen.css), so
// the tab order always follows what is on screen. The state and what each
// press does come from useAuthFlow (use-auth-flow.ts).

import { useMutation } from "@tanstack/react-query";
import Link from "next/link";
import { ApiError, api } from "@/lib/api";
import { useHydrated } from "@/lib/browser";
import { formatCountdown, useDeadlineCountdown } from "@/lib/cooldown";
import { MIN_PASSWORD_LENGTH } from "@/lib/links";
import { slotStyle } from "@/lib/motion";
import { AuthField, AuthMessage, PasswordField } from "./controls";
import { ArrowIcon, CheckIcon, InfoIcon, Spinner } from "./icons";
import { ModeToggle } from "./mode-toggle";
import { Swap } from "./swap";
import type { AuthFlowState } from "./use-auth-flow";

const EASE_OUT = "cubic-bezier(0.22, 1, 0.36, 1)";

/** The line under the boxes: errors and notes share it (controls.tsx). */
const MESSAGE_ID = "form-message";

export function AuthForm({ flow }: { flow: AuthFlowState }) {
  const { mode, login, features, canSignUp } = flow;
  const { emailRef, nameRef, passwordRef } = flow.refs;
  const hydrated = useHydrated();
  const isLogin = mode === "login";
  const canReset = features?.email !== false;
  const go = flow.switchMode;

  const loggedIn = login.isSuccess;
  const coolingDown = flow.cooldownSeconds > 0;
  const arrowClass = flow.switches > 0 ? "hp-cta__arrow--confirm" : undefined;
  const icon = flow.busy ? (
    <Spinner />
  ) : loggedIn ? (
    <CheckIcon size={20} className="hp-cta__check" />
  ) : (
    <ArrowIcon key={flow.switches} className={arrowClass} />
  );
  const message = formMessage(flow);
  const describedBy = message.open ? MESSAGE_ID : undefined;

  const forgot = (className: string) =>
    canReset ? (
      <Link href="/forgot-password" className={className}>
        Forgot password?
      </Link>
    ) : null;

  const terms = (
    <p className="hp-terms">
      By signing up you agree to the&nbsp;<Link href="/terms">Terms</Link>
      &nbsp;and&nbsp;<Link href="/privacy">Privacy Policy</Link>.
    </p>
  );

  return (
    <form className="hp-form" noValidate onSubmit={flow.submit}>
      {/* Phones: the big heading and a line under it. */}
      <Swap
        mode={mode}
        dx={18}
        delay={110}
        className="hp-head"
        login={
          <>
            <h1>
              Welcome back<span className="hp-dot">.</span>
            </h1>
            <p>Pick up your streaks where you left them.</p>
          </>
        }
        signup={
          <>
            <h1>
              Start fresh<span className="hp-dot">.</span>
            </h1>
            <p>One small habit a day.</p>
          </>
        }
      />
      {/* Wide screens: one line. */}
      <Swap
        mode={mode}
        dx={18}
        delay={110}
        className="hp-head-wide"
        login={
          <h1>
            Log in to Habits Pen<span className="hp-dot">.</span>
          </h1>
        }
        signup={
          <h1>
            Create your account<span className="hp-dot">.</span>
          </h1>
        }
      />

      {/* Hidden when this server takes no sign-ups. */}
      {canSignUp && (
        <ModeToggle mode={mode} onChange={go} switches={flow.switches} />
      )}

      <div className="hp-fieldset">
        {/* Name: the row opens/closes, its contents settle in a beat later. */}
        <div
          className="hp-expand"
          style={{
            gridTemplateRows: isLogin ? "0fr" : "1fr",
            transition: isLogin
              ? "grid-template-rows 0.46s cubic-bezier(0.4, 0, 0.2, 1) 60ms"
              : `grid-template-rows 0.58s ${EASE_OUT}`,
          }}
        >
          <div>
            <div
              className="hp-field"
              inert={isLogin}
              style={slotStyle(!isLogin, { dy: -8, delay: 120, scale: 0.97 })}
            >
              <label htmlFor="name">Name (optional)</label>
              <input
                ref={nameRef}
                id="name"
                name="name"
                type="text"
                autoComplete="name"
                placeholder="What should we call you?"
                maxLength={100}
                onChange={flow.clearErrors}
              />
            </div>
          </div>
        </div>

        <div className="hp-fields">
          <AuthField
            id="email"
            label="Email"
            type="email"
            inputRef={emailRef}
            inputMode="email"
            autoComplete={isLogin ? "username" : "email"}
            placeholder="you@example.com"
            spellCheck={false}
            autoCapitalize="none"
            maxLength={254}
            required
            defaultValue={flow.savedEmail}
            invalid={
              Boolean(flow.emailError) || flow.loginRefused || flow.emailTaken
            }
            aria-describedby={describedBy}
            onChange={flow.clearErrors}
          />
          <PasswordField
            id="password"
            label="Password"
            inputRef={passwordRef}
            autoComplete={isLogin ? "current-password" : "new-password"}
            minLength={isLogin ? undefined : MIN_PASSWORD_LENGTH}
            maxLength={200}
            required
            invalid={Boolean(flow.passwordError) || flow.loginRefused}
            aria-describedby={describedBy}
            onChange={flow.clearErrors}
            onKeyDown={flow.checkCapsLock}
            onKeyUp={flow.checkCapsLock}
            onBlur={() => flow.setCapsLock(false)}
          />
        </div>

        <AuthMessage
          id={MESSAGE_ID}
          error={message.error}
          errorAction={message.errorAction}
          note={message.note}
          onRetry={message.onRetry}
        />

        {/* Phones: "Forgot password?" on the right, or the password hint. */}
        <Swap
          mode={mode}
          dx={8}
          delay={190}
          className="hp-aux"
          login={forgot("hp-forgot")}
          signup={
            <p className="hp-hint">
              <InfoIcon />
              At least {MIN_PASSWORD_LENGTH} characters
            </p>
          }
        />
      </div>

      <div className="hp-bottom">
        <button
          type="submit"
          className="hp-cta hp-press"
          aria-label={isLogin ? "Log in" : "Create account"}
          aria-busy={flow.busy || undefined}
          // Disabled until React has taken over: pressed earlier, the
          // browser would send the form itself and just reload the page.
          disabled={!hydrated || loggedIn || coolingDown}
        >
          <Swap
            mode={mode}
            dx={14}
            delay={70}
            style={{ position: "absolute", inset: 0 }}
            login={
              <>
                {!isLogin || !coolingDown
                  ? "Log in"
                  : `Try again in ${formatCountdown(flow.cooldownSeconds)}`}
                <span className="hp-cta__icon">{icon}</span>
              </>
            }
            signup={
              <>
                {isLogin || !coolingDown
                  ? "Create account"
                  : `Try again in ${formatCountdown(flow.cooldownSeconds)}`}
                <span className="hp-cta__icon">{icon}</span>
              </>
            }
          />
        </button>

        {/* Wide screens: "Forgot password?" or the terms, under the button. */}
        <Swap
          mode={mode}
          dx={8}
          delay={190}
          className="hp-aux-wide"
          login={forgot("hp-forgot-wide")}
          signup={terms}
        />

        {/* Phones: the terms under the buttons, for sign-up. */}
        <Swap
          mode={mode}
          dy={6}
          dx={0}
          delay={230}
          className="hp-terms-slot"
          login={null}
          signup={terms}
        />
      </div>
    </form>
  );
}

/**
 * What the line under the boxes says, most important first: a problem with
 * the form or the server's refusal (red), then the notes.
 */
function formMessage(flow: AuthFlowState): {
  open: boolean;
  error?: string | Error | null;
  errorAction?: React.ReactNode;
  note?: React.ReactNode;
  onRetry?: () => void;
} {
  const { mode, login, signUp, server, features } = flow;
  const error =
    flow.emailError ??
    flow.passwordError ??
    (mode === "login" && login.isError && !flow.unverified
      ? login.error
      : null) ??
    (mode === "signup" && signUp.isError && !flow.emailTaken
      ? signUp.error
      : null);
  if (error) return { open: true, error };

  if (flow.emailTaken && signUp.error) {
    const canReset = features?.email !== false;
    return {
      open: true,
      error: signUp.error,
      errorAction: (
        <>
          {" "}
          <button
            type="button"
            className="hp-inline-action"
            onClick={() => flow.switchMode("login")}
          >
            Log in
          </button>
          {canReset && (
            <>
              {" or "}
              <Link href="/forgot-password" className="hp-inline-action">
                Forgot password?
              </Link>
            </>
          )}
        </>
      ),
    };
  }

  if (flow.unverified && login.error) {
    return {
      open: true,
      note: (
        <UnverifiedNote
          message={login.error.message}
          getEmail={() => (flow.refs.emailRef.current?.value ?? "").trim()}
        />
      ),
    };
  }
  if (flow.signupClosed) {
    return {
      open: true,
      note:
        features?.email === false
          ? "Sign-up isn't available yet: this server can't send email."
          : "Sign-up is closed on this server for now.",
    };
  }
  if (!server.ok) {
    return server.rechecking
      ? { open: true, note: "Checking the server again…" }
      : {
          open: true,
          error:
            "The server isn't answering right now, so logging in may not work. Check your connection, then try again.",
          onRetry: server.recheck,
        };
  }
  if (mode === "login" && flow.justDeleted) {
    return {
      open: true,
      note: "Your account was deleted. Thanks for using Habits Pen.",
    };
  }
  if (flow.capsLock) return { open: true, note: "Caps Lock is on." };
  return { open: false };
}

/** Right password, but the address isn't confirmed yet: offer a new link. */
function UnverifiedNote({
  message,
  getEmail,
}: {
  message: string;
  getEmail: () => string;
}) {
  const wait = useDeadlineCountdown();
  const resend = useMutation({
    mutationFn: () => api.resendVerification(getEmail()),
    onSuccess: () => wait.start(60),
    onError: (error) => {
      if (
        error instanceof ApiError &&
        error.status === 429 &&
        error.retryAfter
      ) {
        wait.start(error.retryAfter);
      }
    },
  });

  if (resend.isSuccess) return <>{resend.data.detail}</>;
  return (
    <>
      {message}{" "}
      <button
        type="button"
        className="hp-inline-action"
        disabled={resend.isPending || wait.active}
        onClick={() => resend.mutate()}
      >
        {resend.isPending
          ? "Sending…"
          : wait.active
            ? `Send again in ${formatCountdown(wait.seconds)}`
            : "Send a new link"}
      </button>
      {resend.error && <AuthMessage error={resend.error} />}
    </>
  );
}
