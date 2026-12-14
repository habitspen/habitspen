// The secret of a link from an email (confirm the address, new password, new
// email, delete the account) comes after "#": browsers never send that part
// to a server, so it can't end up in a log. The page reads it here and sends
// it in a request body (backend/app/routers/account.py).

let kept: { path: string; token: string } | null = null;
const listeners = new Set<() => void>();

type Place = Pick<Location, "hash" | "pathname" | "search">;
type History = Pick<globalThis.History, "replaceState" | "state">;

/**
 * The link's secret, or null when the address has none.
 *
 * It is taken out of the address bar at once (so it isn't in the history or a
 * shared screenshot), and kept for this page, so asking again (React runs
 * effects twice in development) gives the same answer.
 */
export function takeLinkToken(
  place: Place = window.location,
  history: History = window.history,
): string | null {
  let token = place.hash.replace(/^#/, "");
  try {
    token = decodeURIComponent(token);
  } catch {
    /* a stray "%": use it as it is (the server says the link is unknown) */
  }
  token = token.trim();
  if (token) {
    kept = { path: place.pathname, token: token.slice(0, 100) };
    history.replaceState(history.state, "", place.pathname + place.search);
    return kept.token;
  }
  return kept?.path === place.pathname ? kept.token : null;
}

/** Subscribe to explicit token clears (e.g. "Ask for a new link"). */
export function subscribeLinkToken(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

/** Forget the kept secret and notify subscribers so the page can show the request form. */
export function clearLinkToken(): void {
  kept = null;
  for (const listener of listeners) listener();
}

/** For tests: forget the kept secret. */
export const forgetLinkToken = clearLinkToken;

/** The server's minimum (backend/app/passwords.py); the rest it checks itself. */
export const MIN_PASSWORD_LENGTH = 8;
