// The start-up check the login page runs when it opens: the page warns if
// the server is not answering.

let server: Promise<boolean> | null = null;

/**
 * Whether the server answers, asked once per page load (shared by everyone
 * who asks). Gives up after 6 seconds.
 */
export function checkServer(): Promise<boolean> {
  server ??= fetch("/api/health", {
    cache: "no-store",
    signal: AbortSignal.timeout(6000),
  }).then(
    (response) => response.ok,
    () => false,
  );
  return server;
}

/** Asks the server again, e.g. after the person presses "Try again". */
export function recheckServer(): Promise<boolean> {
  server = null;
  return checkServer();
}
