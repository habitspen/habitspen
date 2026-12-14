import { describe, expect, it } from "vitest";
import { safeRedirect } from "./redirect";

describe("safeRedirect", () => {
  it("allows safe same-origin relative paths", () => {
    expect(safeRedirect("/")).toBe("/");
    expect(safeRedirect("/habits")).toBe("/habits");
    expect(safeRedirect("/habits/abc-123?tab=notes#top")).toBe(
      "/habits/abc-123?tab=notes#top",
    );
    expect(safeRedirect("/?day=2026-11-20")).toBe("/?day=2026-11-20");
  });

  it("rejects empty, external, protocol-relative, and malformed targets", () => {
    expect(safeRedirect(null)).toBe("/");
    expect(safeRedirect(undefined)).toBe("/");
    expect(safeRedirect("")).toBe("/");
    expect(safeRedirect("https://evil.example/steal")).toBe("/");
    expect(safeRedirect("http://localhost:3000/habits")).toBe("/");
    expect(safeRedirect("//evil.example/path")).toBe("/");
    expect(safeRedirect("/\\evil.example")).toBe("/");
    expect(safeRedirect("javascript:alert(1)")).toBe("/");
    expect(safeRedirect("/habits\r\nSet-Cookie: a=b")).toBe("/");
  });

  it("avoids redirecting back into /login or /signup loops", () => {
    expect(safeRedirect("/login")).toBe("/");
    expect(safeRedirect("/login/")).toBe("/");
    expect(safeRedirect("/login?next=/stats")).toBe("/");
    expect(safeRedirect("/signup")).toBe("/");
  });
});
