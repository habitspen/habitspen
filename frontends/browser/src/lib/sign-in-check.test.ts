import { QueryClient } from "@tanstack/react-query";
import { afterEach, describe, expect, it, vi } from "vitest";
import {
  checkSignIn,
  CONFIRMED,
  GIVE_UP_MS,
  SAFETY_NET,
  SIGNED_IN_EVENT,
} from "./sign-in-check";
import { fakeBrowser } from "./testing/fake-browser";

/** /auth/me answers [status] after [delay] ms; never, with delay Infinity. */
function me(status: number, delay = 0) {
  vi.stubGlobal(
    "fetch",
    vi.fn(
      () =>
        new Promise<Response>((resolve) => {
          if (delay === Infinity) return;
          setTimeout(
            () =>
              resolve(
                new Response(
                  JSON.stringify(
                    status === 200
                      ? { id: 1, email: "a@b.c", display_name: "" }
                      : { detail: "Not signed in" },
                  ),
                  { status },
                ),
              ),
            delay,
          );
        }),
    ),
  );
}

function client() {
  return new QueryClient({ defaultOptions: { queries: { retry: false } } });
}

afterEach(() => {
  vi.useRealTimers();
});

describe("the sign-in check", () => {
  it("shows the app once the server confirms the sign-in", async () => {
    const browser = fakeBrowser();
    me(200);
    checkSignIn(client());
    await vi.waitFor(() =>
      expect(browser.attributes.has(CONFIRMED)).toBe(true),
    );
    expect(browser.events).toContain(SIGNED_IN_EVENT);
  });

  it("keeps the app hidden when the session was ended elsewhere (the 401 goes to the sign-in page)", async () => {
    vi.useFakeTimers();
    const browser = fakeBrowser();
    me(401);
    checkSignIn(client());
    await vi.advanceTimersByTimeAsync(GIVE_UP_MS - 1);
    expect(browser.attributes.has(CONFIRMED)).toBe(false);
  });

  it("shows the app for any other answer, so the app can show it", async () => {
    const browser = fakeBrowser();
    me(503);
    checkSignIn(client());
    await vi.waitFor(() =>
      expect(browser.attributes.has(CONFIRMED)).toBe(true),
    );
  });

  it("never shows a spinner, and never keeps the app hidden for good", async () => {
    vi.useFakeTimers();
    const browser = fakeBrowser();
    me(200, Infinity);
    checkSignIn(client());
    await vi.advanceTimersByTimeAsync(GIVE_UP_MS - 1);
    expect(browser.attributes.has(CONFIRMED)).toBe(false);
    // Nothing marked on <html> meanwhile: no spinner or slow state to show.
    expect([...browser.attributes.keys()]).toEqual([]);
    await vi.advanceTimersByTimeAsync(1);
    expect(browser.attributes.has(CONFIRMED)).toBe(true);
  });

  it("asks nothing once the app is showing", () => {
    const browser = fakeBrowser();
    browser.attributes.set(CONFIRMED, "");
    const fetch = vi.fn();
    vi.stubGlobal("fetch", fetch);
    checkSignIn(client());
    expect(fetch).not.toHaveBeenCalled();
  });

  it("has a safety net for a page whose code never loads", () => {
    const browser = fakeBrowser();
    vi.useFakeTimers();
    new Function("document", "setTimeout", SAFETY_NET)(document, setTimeout);
    vi.advanceTimersByTime(GIVE_UP_MS);
    expect(browser.attributes.has(CONFIRMED)).toBe(true);
  });
});
