import { afterEach, describe, expect, it, vi } from "vitest";
import { api, ApiError } from "./api";
import { CLIENT_NAME, OUTDATED_EVENT } from "./version";

/** Makes fetch answer with [status] and [body], and returns the spy. */
function answer(status: number, body?: unknown, raw?: string) {
  const fetch = vi.fn(async () => {
    const text = raw ?? (body === undefined ? "" : JSON.stringify(body));
    return new Response(status === 204 ? null : text, { status });
  });
  vi.stubGlobal("fetch", fetch);
  return fetch;
}

/** The error a call ends in. */
async function failure(call: Promise<unknown>): Promise<ApiError> {
  const error = await call.then(
    () => null,
    (reason) => reason,
  );
  expect(error).toBeInstanceOf(ApiError);
  return error as ApiError;
}

describe("requests", () => {
  it("go to /api on this site, marked as coming from the app", async () => {
    const fetch = answer(200, []);
    await api.habits();
    const [url, init] = fetch.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toBe("/api/habits");
    expect(init.method).toBe("GET");
    expect(init.credentials).toBe("same-origin");
    expect(init.cache).toBe("no-store");
    // The server refuses cookie-authenticated writes without this.
    expect(init.headers).toMatchObject({ "X-Requested-With": "habits" });
    expect(init.headers).not.toHaveProperty("Content-Type");
    expect(init.body).toBeUndefined();
  });

  it("send a body as JSON", async () => {
    const fetch = answer(200, { user: {} });
    await api.login("a@b.c", "secret");
    const [url, init] = fetch.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toBe("/api/auth/login");
    expect(init.method).toBe("POST");
    expect(init.headers).toMatchObject({ "Content-Type": "application/json" });
    expect(JSON.parse(init.body as string)).toEqual({
      email: "a@b.c",
      password: "secret",
      platform: "web",
    });
  });

  it("leave a note out unless one is given", async () => {
    const fetch = answer(200, {});
    await api.setEntry("h1", "2026-11-17", 70);
    await api.setEntry("h1", "2026-11-17", 70, "");
    const bodies = fetch.mock.calls.map((call) =>
      JSON.parse((call as unknown as [string, RequestInit])[1].body as string),
    );
    expect(bodies[0]).toEqual({ value: 70 }); // the saved note is kept
    expect(bodies[1]).toEqual({ value: 70, note: "" }); // the note is cleared
    expect((fetch.mock.calls[0] as unknown as [string])[0]).toBe(
      "/api/entries/h1/2026-11-17",
    );
  });

  it("ask for a range of scores by its two ends", async () => {
    const fetch = answer(200, []);
    await api.scores("2026-11-01", "2026-11-17");
    expect((fetch.mock.calls[0] as unknown as [string])[0]).toBe(
      "/api/stats/scores?start=2026-11-01&end=2026-11-17",
    );
  });
});

describe("waiting for an answer", () => {
  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  /** Makes fetch answer after [seconds], on a clock the test moves. */
  function answerAfter(seconds: number, body: unknown) {
    vi.useFakeTimers();
    vi.spyOn(AbortSignal, "timeout").mockImplementation((ms) => {
      const controller = new AbortController();
      setTimeout(() => controller.abort(), ms);
      return controller.signal;
    });
    vi.stubGlobal("fetch", (_url: string, init: RequestInit) => {
      return new Promise<Response>((resolve, reject) => {
        init.signal?.addEventListener("abort", () => reject(new Error()));
        setTimeout(
          () => resolve(new Response(JSON.stringify(body))),
          seconds * 1000,
        );
      });
    });
  }

  const file = {
    mode: "merge" as const,
    categories: [],
    groups: [],
    habits: [],
    entries: [],
    day_notes: [],
    journals: [],
    journal_entries: [],
    journal_prompts: [],
  };

  it("ends after 20 seconds for an ordinary request", async () => {
    answerAfter(21, []);
    const error = failure(api.habits());
    await vi.advanceTimersByTimeAsync(21_000);
    expect((await error).status).toBe(0);
  });

  // A large file needs time to be sent (16 MB at 1 Mbit/s: about 2 minutes),
  // and a server without background imports then needs up to another minute.
  it.each([25, 60, 190])("goes on for an import of %i seconds", async (n) => {
    const done = { mode: "merge", imported: { habits: 1 } };
    answerAfter(n, done);
    const result = api
      .sendImport("id-1", file)
      .catch((error: ApiError) => error);
    await vi.advanceTimersByTimeAsync(n * 1000);
    expect(await result).toEqual(done);
  });

  it("ends for an import too when nothing ever comes back", async () => {
    answerAfter(3600, {});
    const error = failure(api.sendImport("id-1", file));
    await vi.advanceTimersByTimeAsync(300_000);
    expect((await error).status).toBe(0);
  });
});

describe("an import", () => {
  const nothing = {
    mode: "merge" as const,
    categories: [],
    groups: [],
    habits: [],
    entries: [],
    day_notes: [],
    journals: [],
    journal_entries: [],
    journal_prompts: [],
  };

  it("goes out under its id", async () => {
    const fetch = answer(202, { id: "id-1", state: "waiting" });
    await api.sendImport("id-1", nothing);
    const [url, init] = fetch.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toBe("/api/import");
    expect(init.headers).toMatchObject({
      "X-Import-Id": "id-1",
      "X-Requested-With": "habits",
      "Content-Type": "application/json",
    });
  });

  /** Changes are refused as busy; the account's newest import is [state]. */
  function busyWhile(state: string | null) {
    const fetch = vi.fn(async (url: string) =>
      url === "/api/imports/current"
        ? new Response(JSON.stringify(state && { id: "id-1", state }))
        : new Response(JSON.stringify({ detail: "The server is busy." }), {
            status: 503,
          }),
    );
    vi.stubGlobal("fetch", fetch);
    return fetch;
  }

  it("being saved is named as the reason a change is refused", async () => {
    busyWhile("saving");
    const error = await failure(api.setEntry("h1", "2026-11-17", 100));
    expect(error.status).toBe(503);
    expect(error.message).toBe(
      "Your import is being saved. Try again in a few seconds.",
    );
  });

  it.each(["running", "done", null])(
    "isn't blamed when it is %s: the server's own words stay",
    async (state) => {
      busyWhile(state);
      const error = await failure(api.setEntry("h1", "2026-11-17", 100));
      expect(error.message).toBe("The server is busy.");
    },
  );

  it("isn't asked about for a refused page or sign-in", async () => {
    const fetch = busyWhile("saving");
    await failure(api.habits());
    await failure(api.login("a@b.c", "secret"));
    expect(fetch).toHaveBeenCalledTimes(2);
  });
});

describe("answers", () => {
  it("are returned as they come", async () => {
    answer(200, [{ id: "h1" }]);
    await expect(api.habits()).resolves.toEqual([{ id: "h1" }]);
  });

  it("may be empty (204)", async () => {
    answer(204);
    await expect(api.deleteHabit("h1")).resolves.toBeUndefined();
  });

  it("that say OK but are not JSON are reported, not thrown raw", async () => {
    answer(200, undefined, "<html>a proxy's page</html>");
    const error = await failure(api.habits());
    expect(error.status).toBe(200);
    expect(error.message).toMatch(/could not read/);
  });
});

describe("failures", () => {
  it("carry the server's own words", async () => {
    answer(401, { detail: "Incorrect email or password" });
    const error = await failure(api.login("a@b.c", "nope"));
    expect(error.status).toBe(401);
    expect(error.message).toBe("Incorrect email or password");
  });

  it("name the field for a rejected value", async () => {
    answer(422, {
      detail: [
        {
          loc: ["body", "name"],
          msg: "String should have at least 1 character",
        },
        { loc: ["body", "weight"], msg: "Input should be less than 4" },
      ],
    });
    const error = await failure(api.updateHabit("h1", {}));
    expect(error.status).toBe(422);
    expect(error.message).toBe(
      "name: String should have at least 1 character; weight: Input should be less than 4",
    );
  });

  it("fall back to plain words when the server gives none", async () => {
    answer(500, undefined, "Internal Server Error");
    expect((await failure(api.habits())).message).toBe(
      "The server had a problem. Try again.",
    );
    answer(404, {});
    expect((await failure(api.habits())).message).toBe("Something went wrong.");
  });

  it("say how long to wait when the server's limits refuse a request", async () => {
    // The API's own limits, and nginx's (deploy/nginx-habits-api.conf).
    answer(429, {
      detail: "Too many failed sign-ins. Try again in 2 minutes.",
    });
    const error = await failure(api.login("a@b.c", "nope"));
    expect(error.status).toBe(429);
    expect(error.message).toBe(
      "Too many failed sign-ins. Try again in 2 minutes.",
    );
    answer(429, {
      detail: "Too many requests. Wait a moment and try again.",
    });
    expect((await failure(api.habits())).message).toBe(
      "Too many requests. Wait a moment and try again.",
    );
    // A quota: the server's sentence is shown as it is.
    answer(422, {
      detail:
        "You can have up to 1,024 habits, archived ones included. Delete a habit to add a new one.",
    });
    expect((await failure(api.habits())).message).toMatch(/up to 1,024 habits/);
  });

  it("explain a refusal that comes without words", async () => {
    answer(429, undefined, "<html>429</html>");
    expect((await failure(api.habits())).message).toBe(
      "Too many requests. Wait a moment and try again.",
    );
    answer(413, undefined, "<html>413</html>");
    expect((await failure(api.habits())).message).toBe(
      "That request is too large.",
    );
  });

  it("say so when the server cannot be reached at all", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => {
        throw new TypeError("Failed to fetch");
      }),
    );
    const error = await failure(api.habits());
    expect(error.status).toBe(0);
    expect(error.message).toMatch(/Can't reach the server/);
  });

  it("parses numeric Retry-After header onto ApiError.retryAfter and passes AbortSignal", async () => {
    const fetch = vi.fn(
      async () =>
        new Response(JSON.stringify({ detail: "Slow down" }), {
          status: 429,
          headers: { "Retry-After": "45" },
        }),
    );
    vi.stubGlobal("fetch", fetch);
    const error = await failure(api.forgotPassword("a@b.c"));
    expect(error.status).toBe(429);
    expect(error.retryAfter).toBe(45);
    const [, init] = fetch.mock.calls[0] as unknown as [string, RequestInit];
    expect(init.signal).toBeInstanceOf(AbortSignal);
  });
});

describe("the app version check", () => {
  it("every request says which app and version it is", async () => {
    const fetch = answer(200, []);
    await api.habits();
    const [, init] = fetch.mock.calls[0] as unknown as [string, RequestInit];
    expect(init.headers).toMatchObject({ "X-Habits-Client": CLIENT_NAME });
  });

  it("an out-of-date page is told so, and the app is asked to cover itself", async () => {
    const page = new EventTarget();
    const shown = vi.fn();
    page.addEventListener(OUTDATED_EVENT, shown);
    vi.stubGlobal("window", page);
    answer(426, {
      detail:
        "Update required. Reload the page to get the latest version of Habits Pen.",
      code: "app_outdated",
    });
    const error = await failure(api.habits());
    expect(error.outdated).toBe(true);
    expect(error.message).toMatch(/^Update required/);
    expect(shown).toHaveBeenCalledOnce();

    answer(404, { detail: "Habit not found" });
    expect((await failure(api.habits())).outdated).toBe(false);
    expect(shown).toHaveBeenCalledOnce();
  });
});

describe("journals API", () => {
  it("calls /api/journals CRUD endpoints", async () => {
    const fetch = answer(200, []);
    await api.journals();
    await api.journal("j1");
    await api.createJournal({ name: "Work", color: "blue" });
    await api.updateJournal("j1", { name: "Office" });
    await api.deleteJournal("j1");
    const calls = (fetch.mock.calls as unknown as [string, RequestInit][]).map(
      (c) => `${c[1].method ?? "GET"} ${c[0]}`,
    );
    expect(calls).toEqual([
      "GET /api/journals",
      "GET /api/journals/j1",
      "POST /api/journals",
      "PATCH /api/journals/j1",
      "DELETE /api/journals/j1",
    ]);
  });
});
