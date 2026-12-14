import { describe, expect, it } from "vitest";
import {
  credentialProblem,
  type FlowState,
  flowAnnouncement,
  MODE_PAGES,
} from "./auth-flow";

describe("credentialProblem", () => {
  it("asks for a real-looking email address first", () => {
    for (const email of [
      "",
      "name",
      "name@",
      "@example.com",
      "a@b",
      "a b@c.de",
    ]) {
      expect(credentialProblem("login", email, "secret")?.field).toBe("email");
    }
    expect(credentialProblem("login", "name@example.com", "x")).toBeNull();
  });

  it("needs a password to log in, of any length", () => {
    expect(credentialProblem("login", "a@b.co", "")).toEqual({
      field: "password",
      message: "Enter your password.",
    });
    expect(credentialProblem("login", "a@b.co", "1")).toBeNull();
  });

  it("needs at least 8 characters for a new account", () => {
    expect(credentialProblem("signup", "a@b.co", "1234567")).toEqual({
      field: "password",
      message: "Password must be at least 8 characters.",
    });
    expect(credentialProblem("signup", "a@b.co", "12345678")).toBeNull();
  });
});

describe("flowAnnouncement", () => {
  const form: FlowState = {
    view: { kind: "form" },
    signingIn: false,
    signingUp: false,
  };

  it("says nothing on a quiet form", () => {
    expect(flowAnnouncement(form)).toBe("");
  });

  it("says what is happening while the server is asked", () => {
    expect(flowAnnouncement({ ...form, signingIn: true })).toBe("Logging in.");
    expect(flowAnnouncement({ ...form, signingUp: true })).toBe(
      "Creating your account.",
    );
  });

  it("names the address the confirmation link went to", () => {
    expect(
      flowAnnouncement({
        ...form,
        view: { kind: "verify-link", email: "a@b.co" },
      }),
    ).toBe("Confirmation link sent to a@b.co.");
  });

  it("says when the app opens", () => {
    expect(
      flowAnnouncement({ ...form, view: { kind: "ready", email: "a@b.co" } }),
    ).toBe("Logged in. Opening Habits Pen.");
  });
});

describe("MODE_PAGES", () => {
  it("names each mode's page and tab title", () => {
    expect(MODE_PAGES.login).toEqual({
      path: "/login",
      title: "Log in · Habits Pen",
    });
    expect(MODE_PAGES.signup).toEqual({
      path: "/signup",
      title: "Sign up · Habits Pen",
    });
  });
});
