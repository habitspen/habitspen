// Validates post-authentication redirect query parameters (e.g. ?next= or ?redirect=)
// to allow strictly same-origin relative paths and prevent open redirects or auth loops.

const AUTH_LOOP_PATHS = new Set(["/login", "/signup"]);

/**
 * Returns a safe same-origin relative path from [raw], or [fallback] ("/") if
 * missing, malformed, external, protocol-relative, or pointing back to /login or /signup.
 */
export function safeRedirect(
  raw: string | null | undefined,
  fallback = "/",
): string {
  if (!raw) return fallback;
  const trimmed = raw.trim();
  if (!trimmed.startsWith("/")) return fallback;
  // Block protocol-relative URLs (//evil.com), backslash tricks (/\evil.com),
  // and ASCII control characters (CR/LF/tabs/NUL).
  if (
    trimmed.startsWith("//") ||
    trimmed.includes("\\") ||
    /[\u0000-\u001f\u007f]/.test(trimmed)
  ) {
    return fallback;
  }
  try {
    const parsed = new URL(trimmed, "https://habits.invalid");
    if (parsed.origin !== "https://habits.invalid") return fallback;
    const cleanPath =
      parsed.pathname.length > 1
        ? parsed.pathname.replace(/\/+$/, "")
        : parsed.pathname;
    if (AUTH_LOOP_PATHS.has(cleanPath)) return fallback;
    return `${parsed.pathname}${parsed.search}${parsed.hash}`;
  } catch {
    return fallback;
  }
}
