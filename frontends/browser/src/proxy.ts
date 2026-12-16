import { NextResponse } from "next/server";
import type { NextRequest } from "next/server";
import { isPublicPath, siteHostAction, skipsWhenSignedIn } from "@/lib/nav";
import { safeRedirect } from "@/lib/redirect";

// A quick first check only, based on whether a session cookie is present:
// browsers without one go to the login page, browsers with one skip it (and
// the sign-up page). The account pages that emailed links open work either
// way. The API is what actually enforces access. A stale cookie gets a 401
// there, which also deletes the cookie, and the app then redirects to the
// login page.
//
// Requests for habitspen.com (the main website) are routed to /site and
// /privacy, while app paths on habitspen.com redirect to web.habitspen.com.
export function proxy(request: NextRequest) {
  const hostAction = siteHostAction(
    request.headers.get("host"),
    request.nextUrl.pathname,
    request.nextUrl.search,
  );
  if (hostAction) {
    if (hostAction.type === "rewrite") {
      const target = request.nextUrl.clone();
      target.pathname = hostAction.pathname;
      return NextResponse.rewrite(target);
    }
    if (hostAction.type === "redirect") {
      return NextResponse.redirect(hostAction.destination);
    }
    return NextResponse.next();
  }

  const signedIn = request.cookies.has("habits_session");
  const path = request.nextUrl.pathname;
  if (process.env.NODE_ENV !== "production" && path === "/dev-ui") {
    return NextResponse.next();
  }
  if (!signedIn && !isPublicPath(path)) {
    const next = safeRedirect(`${path}${request.nextUrl.search}`, "/");
    const loginUrl = new URL("/login", request.url);
    if (next !== "/") loginUrl.searchParams.set("next", next);
    const res = NextResponse.redirect(loginUrl);
    res.headers.set("Cache-Control", "private, no-store");
    return res;
  }
  if (signedIn && skipsWhenSignedIn(path, request.nextUrl.search)) {
    const res = NextResponse.redirect(new URL("/", request.url));
    res.headers.set("Cache-Control", "private, no-store");
    return res;
  }
  return NextResponse.next();
}

export const config = {
  matcher: [
    "/((?!api|_next/static|_next/image|favicon.ico|robots\\.txt|sitemap\\.xml|.*\\.(?:svg|png|ico|webmanifest)$).*)",
  ],
};
