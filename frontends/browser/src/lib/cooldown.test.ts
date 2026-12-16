import { describe, expect, it } from "vitest";
import {
  formatCountdown,
  formatCountdownWords,
  formatRateLimitMessage,
  isPerIpCooldown,
} from "./cooldown";

describe("formatCountdown", () => {
  it("formats seconds, minutes, and hours cleanly", () => {
    expect(formatCountdown(0)).toBe("0s");
    expect(formatCountdown(7)).toBe("7s");
    expect(formatCountdown(60)).toBe("1m 00s");
    expect(formatCountdown(119)).toBe("1m 59s");
    expect(formatCountdown(3665)).toBe("1h 01m 05s");
  });
});

describe("formatCountdownWords", () => {
  it("uses singular/plural seconds under a minute and compact units above", () => {
    expect(formatCountdownWords(1)).toBe("1 second");
    expect(formatCountdownWords(45)).toBe("45 seconds");
    expect(formatCountdownWords(90)).toBe("1m 30s");
  });
});

describe("formatRateLimitMessage", () => {
  it("replaces static server wait durations with a live countdown", () => {
    expect(
      formatRateLimitMessage("Too many sign-ups. Try again in 1 minute.", 58),
    ).toBe("Too many sign-ups. Try again in 58 seconds.");
    expect(
      formatRateLimitMessage(
        "Habits Pen can't send more sign-up emails today. Try again in about 3 hours.",
        7205,
      ),
    ).toBe(
      "Habits Pen can't send more sign-up emails today. Try again in 2h 00m 05s.",
    );
    expect(
      formatRateLimitMessage(
        "Too many requests. Wait a moment and try again.",
        9,
      ),
    ).toBe("Too many requests. Try again in 9 seconds.");
  });

  it("preserves calendar-date refusals and announces completion at 0", () => {
    const dateMsg =
      "Emails can't be requested from your internet address until 18 Dec 2026: people reported sign-ups from it that they didn't make.";
    expect(formatRateLimitMessage(dateMsg, 120)).toBe(dateMsg);
    expect(
      formatRateLimitMessage("Too many sign-ups. Try again in 1 minute.", 0),
    ).toBe("You can try again now.");
  });
});

describe("isPerIpCooldown", () => {
  it("distinguishes per-IP limits from per-email limits", () => {
    expect(isPerIpCooldown("Too many sign-ups. Try again in 1 minute.")).toBe(
      true,
    );
    expect(
      isPerIpCooldown("Too many failed sign-ins. Try again in 5 seconds."),
    ).toBe(true);
    expect(
      isPerIpCooldown(
        "Too many emails to that address. Try again in 1 minute.",
      ),
    ).toBe(false);
  });
});
