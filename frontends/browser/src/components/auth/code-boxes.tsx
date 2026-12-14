"use client";

// The 6-digit code from an email (a password reset; the owner's choice, 24
// November 2026), in the Habits Pen design: six grey boxes over one native
// input (inputMode numeric, autocomplete one-time-code, so phones offer the
// code from the email and a pasted code fills every box). Each digit drops
// into its box with motion blur; the right code rolls up into A C C E P T on
// black boxes, a wrong one down into F A I L E D in red, then clears.
//
// useCodeEntry (use-code-entry.ts) holds the state and talks to the service
// (lib/otp.ts); CodeBoxes draws it. The step around them (heading, buttons) is
// reset-code-steps.tsx, whose main button shows the spinner while checking.

import { CODE_LENGTH as LENGTH, type CodeEntry } from "./use-code-entry";

const ACCEPT_WORD = "ACCEPT";
const FAILED_WORD = "FAILED";

/** The six boxes and the input under them. */
export function CodeBoxes({
  entry,
  describedBy,
}: {
  entry: CodeEntry;
  describedBy?: string;
}) {
  const { code, phase, waveIndex, focused, slotKeys } = entry;
  const active = Math.min(code.length, LENGTH - 1);

  const announcement =
    phase === "verifying"
      ? "Checking the code."
      : phase === "accepted"
        ? "Code accepted."
        : phase === "failed"
          ? "Wrong code. The boxes are cleared."
          : "";

  return (
    <>
      <label htmlFor="code" className="hp-sr">
        6-digit verification code
      </label>
      <div
        className={`hp-code${phase === "failed" ? " hp-fail-shake" : ""}`}
        onClick={entry.focus}
      >
        <input
          {...entry.inputProps}
          id="code"
          name="code"
          type="text"
          inputMode="numeric"
          autoComplete="one-time-code"
          pattern="[0-9]*"
          maxLength={LENGTH}
          value={code}
          disabled={phase !== "idle"}
          aria-invalid={phase === "failed" || Boolean(entry.error) || undefined}
          aria-describedby={describedBy}
          onFocus={() => entry.setFocused(true)}
          onBlur={() => entry.setFocused(false)}
          onChange={(event) => entry.onChange(event.target.value)}
        />
        {Array.from({ length: LENGTH }, (_, i) => {
          const accepted = phase === "accepted" && waveIndex >= i;
          const failed = phase === "failed" && waveIndex >= i;
          const digit = code[i] ?? "";
          const current =
            phase === "idle" && focused && i === active && code.length < LENGTH;
          const shown = accepted
            ? ACCEPT_WORD[i]
            : failed
              ? FAILED_WORD[i]
              : digit;
          const glyph = accepted
            ? "hp-accept-morph"
            : failed
              ? "hp-fail-morph"
              : digit
                ? "hp-glyph-in"
                : "";
          const box = accepted
            ? "hp-accept-pop"
            : failed
              ? "hp-fail-dip"
              : phase === "verifying"
                ? "hp-verify-wave"
                : "";
          return (
            <div
              key={i}
              aria-hidden="true"
              className={`hp-code-box ${box}`}
              data-current={current}
              data-state={accepted ? "accepted" : failed ? "failed" : undefined}
              style={
                phase === "verifying"
                  ? { animationDelay: `${i * 70}ms` }
                  : undefined
              }
            >
              {shown ? (
                <span
                  key={
                    accepted
                      ? `acc-${i}`
                      : failed
                        ? `fail-${i}`
                        : `dig-${i}-${slotKeys[i]}`
                  }
                  className={`hp-code-glyph ${glyph}`}
                >
                  {shown}
                </span>
              ) : current ? (
                <span className="hp-caret" />
              ) : null}
            </div>
          );
        })}
      </div>
      <span className="hp-sr" aria-live="polite" aria-atomic="true">
        {announcement}
      </span>
    </>
  );
}
