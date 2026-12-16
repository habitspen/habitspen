"use client";

// The pieces every account page is built from, in the Habits Pen design
// (app/habits-pen.css): a step (heading, body, buttons pinned low on
// phones), fields with their label inside on top, the black main button,
// the secondary button (grey on phones, orange outline on wide screens), and
// the line under the fields that carries errors (red) and notes.

import Link from "next/link";
import { useState } from "react";
import { useRateLimitCooldown } from "@/lib/cooldown";
import { ArrowIcon, EyeIcon, InfoIcon, Spinner } from "./icons";

// ---------------------------------------------------------------- the step

type StepProps = {
  /** "Check your email." The last . ? or ! is drawn in the accent orange. */
  title: string;
  /** The line under the heading. */
  subtitle?: React.ReactNode;
  children?: React.ReactNode;
};

/**
 * One step of an account page: the heading, then the body and the buttons
 * (an <AuthBottom>). On phones the heading block sits between the logo and
 * the buttons, which are pinned low (.hp-form in habits-pen.css).
 */
export function AuthStep({ title, subtitle, children }: StepProps) {
  return (
    <div className="hp-form hp-step-enter">
      <StepHeading title={title} subtitle={subtitle} />
      {children}
    </div>
  );
}

/** The same, as a form: Enter in any field presses the main button. */
export function AuthStepForm({
  title,
  subtitle,
  children,
  onSubmit,
  onChange,
}: StepProps & {
  onSubmit: (event: React.FormEvent<HTMLFormElement>) => void;
  onChange?: (event: React.FormEvent<HTMLFormElement>) => void;
}) {
  return (
    <form
      className="hp-form hp-step-enter"
      noValidate
      onSubmit={onSubmit}
      onChange={onChange}
    >
      <StepHeading title={title} subtitle={subtitle} />
      {children}
    </form>
  );
}

export function StepHeading({
  title,
  subtitle,
}: {
  title: string;
  subtitle?: React.ReactNode;
}) {
  return (
    <div>
      <h1 className="hp-title">
        <Punctuated text={title} />
      </h1>
      {subtitle && <p className="hp-sub">{subtitle}</p>}
    </div>
  );
}

/** "Welcome back." with the full stop (or ? or !) in orange; adds a "." if none. */
export function Punctuated({ text }: { text: string }) {
  const last = text.at(-1);
  const ends = last === "." || last === "?" || last === "!";
  return (
    <>
      {ends ? text.slice(0, -1) : text}
      <span className="hp-dot">{ends ? last : "."}</span>
    </>
  );
}

/** The buttons at the foot of a step: pinned low on phones. */
export function AuthBottom({ children }: { children: React.ReactNode }) {
  return <div className="hp-bottom">{children}</div>;
}

/** Body text of a step. */
export function AuthText({ children }: { children: React.ReactNode }) {
  return <p className="hp-text">{children}</p>;
}

/** An email address inside a sentence. */
export function Email({ children }: { children: string }) {
  return <strong>{children}</strong>;
}

/** A centred line of quiet text and links, under the main button. */
export function AuthRow({ children }: { children: React.ReactNode }) {
  return <p className="hp-row">{children}</p>;
}

/** A link inside text. */
export function AuthLink({
  href,
  children,
}: {
  href: string;
  children: React.ReactNode;
}) {
  return (
    <Link href={href} className="hp-link">
      {children}
    </Link>
  );
}

// ---------------------------------------------------------------- fields

type InputProps = Omit<
  React.InputHTMLAttributes<HTMLInputElement>,
  "id" | "type"
> & {
  id: string;
  label: string;
  /** For the field's line under the boxes: marks the box red. */
  invalid?: boolean;
  inputRef?: React.Ref<HTMLInputElement>;
};

/**
 * A box with its label inside on top (64px, filled grey, orange ring on
 * focus). Uncontrolled: read it on submit (`formValues`, or a ref), so
 * anything typed or autofilled before the page's code loaded is kept.
 */
export function AuthField({
  id,
  label,
  invalid,
  inputRef,
  type = "text",
  ...input
}: InputProps & { type?: "text" | "email" }) {
  return (
    <div className="hp-field">
      <label htmlFor={id}>{label}</label>
      <input
        ref={inputRef}
        id={id}
        name={input.name ?? id}
        type={type}
        aria-invalid={invalid || undefined}
        {...input}
      />
    </div>
  );
}

/** A password box with the eye button (its label says what a press does). */
export function PasswordField({
  id,
  label,
  invalid,
  inputRef,
  ...input
}: InputProps) {
  const [shown, setShown] = useState(false);
  return (
    <div className="hp-field hp-field--pw">
      <div>
        <label htmlFor={id}>{label}</label>
        <input
          ref={inputRef}
          id={id}
          name={input.name ?? id}
          type={shown ? "text" : "password"}
          placeholder="••••••••"
          aria-invalid={invalid || undefined}
          {...input}
        />
      </div>
      <button
        type="button"
        className="hp-eye"
        aria-label={shown ? "Hide password" : "Show password"}
        aria-pressed={shown}
        onClick={() => setShown((v) => !v)}
      >
        <EyeIcon off={!shown} />
      </button>
    </div>
  );
}

/** What a form holds, by the boxes' names. */
export function formValues(form: HTMLFormElement): Record<string, string> {
  const values: Record<string, string> = {};
  new FormData(form).forEach((value, key) => {
    if (typeof value === "string") values[key] = value;
  });
  return values;
}

// ---------------------------------------------------------------- the line under the fields

/** The words to show for a refusal or failure. */
export function errorText(error: unknown): string | null {
  if (!error) return null;
  if (typeof error === "string") return error;
  return error instanceof Error && error.message
    ? error.message
    : "Something went wrong.";
}

/**
 * The line under the fields. It opens smoothly when there is something to
 * say: an error in red (role="alert", announced at once), or a note in ink
 * with the orange "i". Only one at a time: an error wins.
 */
export function AuthMessage({
  error,
  errorAction,
  note,
  onRetry,
  id,
}: {
  error?: unknown;
  /** Inline links or buttons shown right after the error sentence. */
  errorAction?: React.ReactNode;
  note?: React.ReactNode;
  /** Shows "Try again" after the error. */
  onRetry?: () => void;
  id?: string;
}) {
  const cooldown = useRateLimitCooldown(error);
  const text = cooldown.active
    ? cooldown.liveMessage
    : cooldown.expired && !error
      ? null
      : errorText(error);
  const effectiveNote =
    note ?? (cooldown.expired && !text ? "You can try again now." : null);
  const open = Boolean(text || effectiveNote);
  return (
    <div className="hp-message" data-open={open}>
      <div>
        {text ? (
          <p
            className="hp-error"
            role="alert"
            aria-live={cooldown.active ? "off" : undefined}
            id={id}
          >
            {text}
            {errorAction}
            {onRetry && (
              <>
                {" "}
                <button
                  type="button"
                  className="hp-inline-action"
                  onClick={onRetry}
                >
                  Try again
                </button>
              </>
            )}
          </p>
        ) : effectiveNote ? (
          <div className="hp-note" id={id}>
            <InfoIcon />
            <div>{effectiveNote}</div>
          </div>
        ) : null}
      </div>
    </div>
  );
}

// ---------------------------------------------------------------- buttons

type MainButtonProps = Omit<
  React.ButtonHTMLAttributes<HTMLButtonElement>,
  "children"
> & {
  /** Waiting for the server: a small spinner in place of the arrow. */
  busy?: boolean;
  /** The icon after the words (the arrow by default). */
  icon?: React.ReactNode;
  children: React.ReactNode;
};

/**
 * The black main button: Outfit 18px, the orange arrow after the words, a
 * spinner in its place while busy (same width; a second press does nothing).
 */
export function MainButton({
  busy = false,
  icon,
  children,
  type = "submit",
  className = "",
  onClick,
  ...button
}: MainButtonProps) {
  return (
    <button
      type={type}
      className={`hp-cta hp-press ${className}`}
      aria-busy={busy || undefined}
      onClick={(event) => {
        if (busy) {
          event.preventDefault();
          return;
        }
        onClick?.(event);
      }}
      {...button}
    >
      {children}
      <span className="hp-cta__icon">
        {busy ? <Spinner /> : (icon ?? <ArrowIcon />)}
      </span>
    </button>
  );
}

/** A link that looks like the main button. */
export function MainLink({
  href,
  plain = false,
  onClick,
  children,
}: {
  href: string;
  plain?: boolean;
  onClick?: React.MouseEventHandler<HTMLAnchorElement>;
  children: React.ReactNode;
}) {
  const icon = (
    <span className="hp-cta__icon">
      <ArrowIcon />
    </span>
  );
  if (plain) {
    return (
      <a href={href} className="hp-cta hp-press" onClick={onClick}>
        {children}
        {icon}
      </a>
    );
  }
  return (
    <Link href={href} className="hp-cta hp-press" onClick={onClick}>
      {children}
      {icon}
    </Link>
  );
}

/** The secondary button: grey on phones, outlined in orange on wide screens. */
export function SecondaryButton({
  children,
  type = "button",
  className = "",
  ...button
}: React.ButtonHTMLAttributes<HTMLButtonElement>) {
  return (
    <button
      type={type}
      className={`hp-secondary hp-press ${className}`}
      {...button}
    >
      {children}
    </button>
  );
}

/** A link that looks like the secondary button. */
export function SecondaryLink({
  href,
  plain = false,
  onClick,
  children,
}: {
  href: string;
  plain?: boolean;
  onClick?: React.MouseEventHandler<HTMLAnchorElement>;
  children: React.ReactNode;
}) {
  if (plain) {
    return (
      <a href={href} className="hp-secondary hp-press" onClick={onClick}>
        {children}
      </a>
    );
  }
  return (
    <Link href={href} className="hp-secondary hp-press" onClick={onClick}>
      {children}
    </Link>
  );
}

/** Read out by screen readers when it changes; never shown. */
export function Announce({ children }: { children: React.ReactNode }) {
  return (
    <span className="hp-sr" aria-live="polite" aria-atomic="true">
      {children}
    </span>
  );
}
