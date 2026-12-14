import { describe, expect, it, vi } from "vitest";
import { ApiError } from "./api";
import {
  classifyOtpError,
  RESEND_COOLDOWN_SECONDS,
  resetCodeService,
} from "./otp";

describe("classifyOtpError", () => {
  it("classifies wrong codes as invalid", () => {
    const res = classifyOtpError(
      new ApiError(400, "Wrong code", "invalid_otp"),
    );
    expect(res.kind).toBe("invalid");
  });

  it("distinguishes expired codes from invalid codes", () => {
    expect(
      classifyOtpError(new ApiError(410, "Tried too often", "code_gone")).kind,
    ).toBe("expired");
    expect(classifyOtpError(new ApiError(410, "Gone", "link_gone")).kind).toBe(
      "expired",
    );
  });

  it("distinguishes rate limits and network/server outages", () => {
    expect(classifyOtpError(new ApiError(429, "Wait 30s")).kind).toBe(
      "rate_limited",
    );
    expect(classifyOtpError(new ApiError(0, "Offline")).kind).toBe("network");
    expect(classifyOtpError(new ApiError(503, "Busy")).kind).toBe("network");
    expect(classifyOtpError(new Error("fetch failed")).kind).toBe("network");
  });

  it("classifies 503 mail_off as mail_off, not network, and 403 as error, not invalid", () => {
    expect(RESEND_COOLDOWN_SECONDS).toBe(60);
    expect(
      classifyOtpError(
        new ApiError(503, "Email is off on this server.", "mail_off"),
      ),
    ).toEqual({
      kind: "mail_off",
      message: "Email is off on this server.",
    });
    expect(
      classifyOtpError(new ApiError(403, "Blocked", "ip_blocked")).kind,
    ).toBe("error");
    expect(
      classifyOtpError(new ApiError(429, "Wait", undefined, 42)),
    ).toMatchObject({
      kind: "rate_limited",
      retryAfterSeconds: 42,
    });
  });
});

/** Makes fetch answer each call with the next [status, body]. */
function answers(...replies: [number, unknown][]) {
  const fetch = vi.fn(async () => {
    const [status, body] = replies.shift()!;
    return new Response(JSON.stringify(body), { status });
  });
  vi.stubGlobal("fetch", fetch);
  return fetch;
}

describe("resetCodeService", () => {
  it("swaps the right code for the reset secret", async () => {
    const fetch = answers([200, { token: "secret", email: "a@b.co" }]);
    expect(await resetCodeService("a@b.co").verifyOtp("", "123456")).toEqual({
      ok: true,
      token: "secret",
    });
    const [url, init] = fetch.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toBe("/api/auth/password/code");
    expect(JSON.parse(init.body as string)).toEqual({
      email: "a@b.co",
      code: "123456",
    });
  });

  it("says why a code didn't work, in the server's words", async () => {
    answers(
      [
        400,
        {
          detail: "That code isn't right, or it ran out. 4 tries left.",
          code: "code_wrong",
        },
      ],
      [
        410,
        {
          detail: "This code was tried too many times. Ask for a new code.",
          code: "code_gone",
        },
      ],
      [
        429,
        { detail: "Too many codes that didn't work. Try again in 2 seconds." },
      ],
    );
    const service = resetCodeService("a@b.co");
    expect(await service.verifyOtp("", "000000")).toEqual({
      ok: false,
      kind: "invalid",
      message: "That code isn't right, or it ran out. 4 tries left.",
    });
    expect(await service.verifyOtp("", "000000")).toMatchObject({
      ok: false,
      kind: "expired",
    });
    expect(await service.verifyOtp("", "000000")).toMatchObject({
      ok: false,
      kind: "rate_limited",
    });
  });

  it("sends a new code with the same request as Forgot password", async () => {
    const fetch = answers(
      [202, { detail: "sent" }],
      [429, { detail: "Wait." }],
    );
    const service = resetCodeService("a@b.co");
    expect(await service.resendOtp("")).toEqual({
      ok: true,
      cooldownSeconds: 60,
    });
    const [url] = fetch.mock.calls[0] as unknown as [string];
    expect(url).toBe("/api/auth/password/forgot");
    expect(await service.resendOtp("")).toEqual({
      ok: false,
      kind: "rate_limited",
      message: "Wait.",
    });
  });
});
