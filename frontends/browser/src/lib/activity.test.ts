import { describe, expect, it } from "vitest";
import {
  activityAlarming,
  activityLook,
  activityPlace,
  activityWhen,
} from "./activity";

describe("activity", () => {
  it("always shows the month, and the year only when it isn't this year", () => {
    const now = new Date(2026, 10, 20, 9, 0).getTime();
    const thisYear = activityWhen(new Date(2026, 10, 19, 14, 5).getTime(), now);
    expect(thisYear).toMatch(/Nov/);
    expect(thisYear).toMatch(/19/);
    expect(thisYear).toMatch(/14:05|2:05/);
    expect(thisYear).not.toMatch(/2026/);
    const lastYear = activityWhen(
      new Date(2025, 11, 31, 23, 59).getTime(),
      now,
    );
    expect(lastYear).toMatch(/Dec/);
    expect(lastYear).toMatch(/2025/);
  });

  it("names the device and the address, whatever is known", () => {
    expect(activityPlace({ device: "Pixel 7", ip: "203.0.113.9" })).toBe(
      "Pixel 7 · 203.0.113.9",
    );
    expect(activityPlace({ device: "", ip: "203.0.113.9" })).toBe(
      "203.0.113.9",
    );
    expect(activityPlace({ device: "Chrome on Windows", ip: "" })).toBe(
      "Chrome on Windows",
    );
  });

  it("gives every kind the server records a picture, and unknown ones a plain one", () => {
    const kinds = {
      sign_in: "sign-in",
      sign_in_failed: "failed",
      password_changed: "password",
      reset_requested: "password",
      email_change_requested: "email",
      email_changed: "email",
      signed_out: "sign-out",
      signed_out_others: "sign-out",
      signed_out_everywhere: "sign-out",
      export: "export",
      deletion_requested: "delete",
      mcp_connected: "mcp-connect",
      mcp_key_created: "mcp-key",
      mcp_permissions_changed: "mcp-perms",
      mcp_revoked: "mcp-revoke",
      purchase: "purchase",
      plan_changed: "plan",
    };
    for (const [kind, look] of Object.entries(kinds)) {
      expect(activityLook(kind)).toBe(look);
    }
    expect(activityLook("something_new")).toBe("other");
  });

  it("marks failed sign-ins and deletion requests as warnings", () => {
    expect(activityAlarming("sign_in_failed")).toBe(true);
    expect(activityAlarming("deletion_requested")).toBe(true);
    expect(activityAlarming("sign_in")).toBe(false);
    expect(activityAlarming("signed_out_everywhere")).toBe(false);
  });
});
