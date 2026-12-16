// The app's main destinations, shared by the side rail and the bottom bar
// (components/hp-frame.tsx).

export interface Destination {
  href: string;
  label: string;
}

export const DESTINATIONS: readonly Destination[] = [
  { href: "/", label: "Today" },
  { href: "/habits", label: "Tiles" },
  { href: "/journal", label: "Journal" },
  { href: "/stats", label: "Stats" },
  { href: "/settings", label: "Settings" },
];

/** Whether the page at [pathname] belongs to the destination at [href]. */
export function isActive(pathname: string, href: string): boolean {
  // Tolerate a trailing slash: "/habits/" is still Habits.
  const path = pathname.length > 1 ? pathname.replace(/\/+$/, "") : pathname;
  if (href === "/") return path === "/" || path === "/today";
  return path === href || path.startsWith(href + "/");
}

/**
 * Which destination is selected: the one just pressed (shown at once, before
 * its page has arrived), otherwise the one the current page belongs to.
 * -1 when the page belongs to none of them.
 */
export function activeIndex(
  pathname: string,
  pressedHref: string | null = null,
): number {
  return DESTINATIONS.findIndex((destination) =>
    pressedHref
      ? destination.href === pressedHref
      : isActive(pathname, destination.href),
  );
}

// ---------------------------------------------------------------- signed out

/** Pages for visitors who aren't signed in (src/proxy.ts lets them through). */
export const PUBLIC_PAGES = [
  "/login",
  "/signup",
  "/forgot-password",
  // Opened from emailed links, signed in or not.
  "/verify-email",
  "/reset-password",
  "/confirm-email",
  // Google Play's account-deletion page: must work without the app.
  "/delete-account",
  // "This wasn't me", from a security email.
  "/not-me",
  // "I didn't sign up", from a confirmation email.
  "/not-signed-up",
  // The privacy policy: Google Play links to it, and so do both apps.
  "/privacy",
  // The other information pages, linked from the account pages.
  "/terms",
  "/help",
  "/android",
  // The main public website (served at habitspen.com/ via src/proxy.ts).
  "/site",
] as const;

export const SITE_ORIGIN = "https://habitspen.com";
export const APP_ORIGIN = "https://web.habitspen.com";

export function isMarketingHost(host: string | null | undefined): boolean {
  if (!host) return false;
  const hostname = host.split(":")[0].toLowerCase();
  return hostname === "habitspen.com" || hostname === "www.habitspen.com";
}

const APP_REDIRECT_PATHS = new Set<string>([
  "/login",
  "/signup",
  "/forgot-password",
  "/verify-email",
  "/reset-password",
  "/confirm-email",
  "/delete-account",
  "/not-me",
  "/not-signed-up",
  "/today",
  "/habits",
  "/journal",
  "/stats",
  "/settings",
  "/oauth/authorize",
]);

/** Served on both hosts: habitspen.com and web.habitspen.com. */
const INFO_PAGES = new Set<string>(["/privacy", "/terms", "/help", "/android"]);

function tidy(pathname: string): string {
  return pathname.length > 1 ? pathname.replace(/\/+$/, "") : pathname;
}

/** Whether a visitor without a session may open this page. */
export function isPublicPath(pathname: string): boolean {
  return (PUBLIC_PAGES as readonly string[]).includes(tidy(pathname));
}

/** Pages a signed-in visitor is sent past, to the app: plain /login (unless ?switch=1). */
export function skipsWhenSignedIn(pathname: string, search = ""): boolean {
  const path = tidy(pathname);
  if (path !== "/login") return false;
  return !new URLSearchParams(search).has("switch");
}

export type SiteHostAction =
  | { type: "rewrite"; pathname: string }
  | { type: "redirect"; destination: string }
  | { type: "allow" };

/**
 * Host-based routing for habitspen.com (the main website) vs web.habitspen.com
 * (the app). Returns null for web.habitspen.com and local dev hosts so the
 * normal app session routing applies.
 */
export function siteHostAction(
  host: string | null,
  pathname: string,
  search = "",
): SiteHostAction | null {
  if (!host) return null;
  const hostname = host.split(":")[0].toLowerCase();
  if (hostname === "www.habitspen.com") {
    return {
      type: "redirect",
      destination: `${SITE_ORIGIN}${pathname}${search}`,
    };
  }
  if (hostname !== "habitspen.com") return null;

  const path = tidy(pathname);
  if (path === "/") return { type: "rewrite", pathname: "/site" };
  if (INFO_PAGES.has(path) || path === "/site") return { type: "allow" };
  if (
    APP_REDIRECT_PATHS.has(path) ||
    path.startsWith("/habits/") ||
    path.startsWith("/settings/")
  ) {
    return {
      type: "redirect",
      destination: `${APP_ORIGIN}${pathname}${search}`,
    };
  }
  // Let unknown paths on the marketing domain show a clean 404 instead of
  // redirecting visitors to the app's sign-in screen.
  return { type: "allow" };
}
