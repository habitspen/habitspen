import { NextRequest } from "next/server";
import { describe, expect, it } from "vitest";
import { authErrorRedirect } from "@/components/providers";
import { ApiError } from "@/lib/api";
import { proxy } from "@/proxy";

describe("authErrorRedirect", () => {
  it("redirects 401 account_deleted to /login?deleted=1", () => {
    const target = authErrorRedirect(
      new ApiError(401, "Account deleted", "account_deleted"),
      { pathname: "/stats", search: "?range=30" },
    );
    expect(target).toBe("/login?deleted=1");
  });

  it("preserves ?next=<pathname+search> on plain 401", () => {
    const target = authErrorRedirect(new ApiError(401, "Unauthorized"), {
      pathname: "/stats",
      search: "?tab=1",
    });
    expect(target).toBe("/login?next=%2Fstats%3Ftab%3D1");
  });

  it("does not redirect when already on /login for a plain 401", () => {
    expect(
      authErrorRedirect(new ApiError(401, "Bad password"), {
        pathname: "/login",
        search: "",
      }),
    ).toBeNull();
  });
});

describe("proxy", () => {
  it("preserves ?next=/stats when redirecting unauthenticated users to /login", () => {
    const req = new NextRequest("https://web.habitspen.com/stats?tab=1");
    const res = proxy(req);
    expect(res.status).toBe(307);
    expect(res.headers.get("location")).toBe(
      "https://web.habitspen.com/login?next=%2Fstats%3Ftab%3D1",
    );
  });
});
