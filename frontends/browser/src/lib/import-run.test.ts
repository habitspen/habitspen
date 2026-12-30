import { QueryClient } from "@tanstack/react-query";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { ImportState } from "./api";
import {
  cancelImport,
  CHECK_MS,
  followImport,
  forgetImport,
  importedWords,
  importQueries,
  importRun,
  leaveImport,
  newImportId,
  outcomeWords,
  resetImportRun,
  sendImport,
  unchanged,
} from "./import-run";

const FILE = {
  mode: "merge" as const,
  categories: [],
  groups: [],
  habits: [{ name: "Read" }],
  entries: [],
  day_notes: [],
  journals: [],
  journal_entries: [],
  journal_prompts: [],
};
const COUNTS = {
  categories: 2,
  habits: 14,
  entries: 3906,
  day_notes: 0,
  journals: 1,
  journal_entries: 303,
  journal_prompts: 0,
};

function job(parts: Partial<ImportState> = {}): ImportState {
  return {
    id: "other",
    state: "running",
    mode: "merge",
    size: 10,
    created_at: 1,
    started_at: null,
    finished_at: null,
    counts: null,
    message: null,
    ...parts,
  };
}

type Reply = { status: number; body: unknown } | "lost";
const LOST = "lost" as const;
const UNKNOWN: Reply = { status: 404, body: { detail: "Import not found" } };

/** Answers each request with what [reply] says, and keeps what was sent. */
function server(reply: (sent: Sent, sentBefore: Sent[]) => Reply) {
  const sent: Sent[] = [];
  vi.stubGlobal("fetch", async (url: string, init: RequestInit) => {
    const headers = init.headers as Record<string, string>;
    const one = { what: `${init.method} ${url}`, id: headers["X-Import-Id"] };
    const answer = reply(one, [...sent]);
    sent.push(one);
    if (answer === LOST) throw new TypeError("Failed to fetch");
    return new Response(JSON.stringify(answer.body), { status: answer.status });
  });
  return sent;
}
interface Sent {
  what: string;
  id?: string;
}
const files = (sent: Sent[]) =>
  sent.filter((s) => s.what.startsWith("POST /api/import"));

let client: QueryClient;
beforeEach(() => {
  vi.useFakeTimers();
  client = new QueryClient();
  resetImportRun();
});
afterEach(() => {
  client.clear();
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

describe("sending an import", () => {
  it("follows it once the server has it", async () => {
    server((s) => ({ status: 202, body: job({ id: s.id, state: "waiting" }) }));
    const sending = sendImport(client, FILE);
    expect(importRun().phase).toBe("sending");
    await sending;
    const { phase, id, started } = importRun();
    expect({ phase, started }).toEqual({ phase: "following", started: true });
    expect(client.getQueryData(importQueries.one(id!).queryKey)).toMatchObject({
      state: "waiting",
    });
  });

  it("pressed twice sends one file", async () => {
    const sent = server((s) => ({ status: 202, body: job({ id: s.id }) }));
    await Promise.all([sendImport(client, FILE), sendImport(client, FILE)]);
    await sendImport(client, FILE); // still running
    expect(files(sent)).toHaveLength(1);
  });

  it("finds an import whose answer was lost, without sending it again", async () => {
    const sent = server((s, before) => {
      if (s.what === "POST /api/import") return LOST;
      if (before.length < 3) return LOST; // still no connection
      return { status: 200, body: job({ id: before[0].id, state: "saving" }) };
    });
    const sending = sendImport(client, FILE);
    await vi.advanceTimersByTimeAsync(1);
    expect(importRun().phase).toBe("checking");
    await vi.advanceTimersByTimeAsync(3 * CHECK_MS);
    await sending;
    expect(importRun()).toMatchObject({ phase: "following", id: sent[0].id });
    expect(files(sent)).toHaveLength(1);
  });

  it.each([502, 504])(
    "asks too when only the way there answers (%i)",
    async (status) => {
      const sent = server((s, before) =>
        s.what === "POST /api/import"
          ? { status, body: {} }
          : { status: 200, body: job({ id: before[0].id }) },
      );
      await sendImport(client, FILE);
      expect(importRun().phase).toBe("following");
      expect(files(sent)).toHaveLength(1);
    },
  );

  it("that never arrived may go out again, under the same id", async () => {
    let connected = false;
    const sent = server((s) => {
      if (s.what === "POST /api/import") {
        return connected ? { status: 202, body: job({ id: s.id }) } : LOST;
      }
      return UNKNOWN;
    });
    const first = sendImport(client, FILE);
    await vi.advanceTimersByTimeAsync(1);
    // One "unknown" isn't enough: the last of the file may just be arriving.
    expect(importRun().phase).toBe("checking");
    await vi.advanceTimersByTimeAsync(CHECK_MS);
    await first;
    expect(importRun()).toMatchObject({ phase: "idle" });
    expect(importRun().problem).toMatch(/didn't arrive. Nothing changed./);
    connected = true;
    await sendImport(client, FILE);
    const ids = files(sent).map((s) => s.id);
    expect(ids).toHaveLength(2);
    expect(ids[0]).toBe(ids[1]);
  });

  it("another file or mode is another import", async () => {
    const sent = server((s) =>
      s.what === "POST /api/import" ? LOST : UNKNOWN,
    );
    for (let n = 0; n < 2; n++) {
      const sending = sendImport(client, FILE);
      await vi.advanceTimersByTimeAsync(CHECK_MS + 1);
      await sending;
      forgetImport(); // what choosing a file or a mode does
    }
    const ids = files(sent).map((s) => s.id);
    expect(ids[0]).not.toBe(ids[1]);
  });

  it("a server that is busy says so, once it is certain that nothing arrived", async () => {
    server((s) =>
      s.what === "POST /api/import"
        ? {
            status: 503,
            body: { detail: "The server is busy. Try again in a moment." },
          }
        : UNKNOWN,
    );
    const sending = sendImport(client, FILE);
    await vi.advanceTimersByTimeAsync(CHECK_MS + 1);
    await sending;
    expect(importRun().problem).toBe(
      "The server is busy. Try again in a moment. Nothing changed.",
    );
  });

  it("is refused while another import runs, and that isn't 'nothing changed'", async () => {
    server(() => ({
      status: 409,
      body: { detail: "An import is already running.", code: "import_running" },
    }));
    await sendImport(client, FILE);
    expect(importRun()).toMatchObject({
      phase: "idle",
      problem: "An import is already running.",
      resendId: null,
    });
  });

  it("a refused file says why, and that nothing changed", async () => {
    server(() => ({
      status: 413,
      body: { detail: "That request is too large." },
    }));
    await sendImport(client, FILE);
    expect(importRun().problem).toBe(
      "That request is too large. Nothing changed.",
    );
  });

  it("a finished import doesn't stand in the way of the next, which has its own id", async () => {
    const sent = server((s) => ({
      status: 202,
      body: job({ id: s.id, state: "failed", message: "No. Nothing changed." }),
    }));
    await sendImport(client, FILE);
    await sendImport(client, FILE);
    const ids = files(sent).map((s) => s.id);
    expect(ids).toHaveLength(2);
    expect(ids[0]).not.toBe(ids[1]);
  });
});

describe("a server without background imports", () => {
  it("answers when all is saved, and that counts as done", async () => {
    server(() => ({ status: 200, body: { mode: "merge", imported: COUNTS } }));
    await sendImport(client, FILE);
    const { id } = importRun();
    expect(client.getQueryData(importQueries.one(id!).queryKey)).toMatchObject({
      state: "done",
      counts: COUNTS,
    });
  });

  it("can't say what became of a lost import, so the file isn't offered again", async () => {
    server((s) =>
      s.what === "POST /api/import"
        ? LOST
        : { status: 404, body: { detail: "Not Found" } },
    );
    await sendImport(client, FILE);
    expect(importRun()).toMatchObject({ phase: "idle", resendId: null });
    expect(importRun().problem).toMatch(/not sure/);
  });

  it("has no newest import", async () => {
    server(() => ({ status: 404, body: { detail: "Not Found" } }));
    await expect(
      client.fetchQuery(importQueries.current()),
    ).resolves.toBeNull();
  });
});

describe("following", () => {
  it("goes on after the dialog closes only for an import of this tab", async () => {
    followImport(client, job());
    expect(importRun()).toMatchObject({ phase: "following", started: false });
    leaveImport(client);
    expect(importRun().phase).toBe("idle");

    server((s) => ({ status: 202, body: job({ id: s.id }) }));
    await sendImport(client, FILE);
    leaveImport(client);
    expect(importRun().phase).toBe("following");
  });

  it("closing the dialog while the file goes up doesn't stop it", async () => {
    server((s) => ({ status: 202, body: job({ id: s.id }) }));
    const sending = sendImport(client, FILE);
    leaveImport(client);
    await sending;
    expect(importRun().phase).toBe("following");
  });

  it("a cancelled import stays cancelled wherever it is looked at", async () => {
    followImport(client, job());
    server(() => ({ status: 200, body: job({ state: "cancelled" }) }));
    await cancelImport(client, "other");
    for (const { queryKey } of [
      importQueries.one("other"),
      importQueries.current(),
    ]) {
      expect(client.getQueryData(queryKey)).toMatchObject({
        state: "cancelled",
      });
    }
  });
});

describe("the words", () => {
  it("count what was imported", () => {
    expect(importedWords(COUNTS)).toBe(
      "Imported 14 habits, 3,906 entries, and 303 journal entries.",
    );
    expect(
      importedWords({ ...COUNTS, habits: 1, entries: 1, journal_entries: 1 }),
    ).toBe("Imported 1 habit, 1 entry, and 1 journal entry.");
  });

  it("say 'Nothing changed.' once", () => {
    expect(unchanged("Too large")).toBe("Too large. Nothing changed.");
    expect(unchanged("Too large.")).toBe("Too large. Nothing changed.");
    expect(unchanged("No. Nothing changed.")).toBe("No. Nothing changed.");
  });

  it("tell how an import ended", () => {
    expect(outcomeWords(job({ state: "cancelled" }))).toBe(
      "Import cancelled. Nothing changed.",
    );
    expect(
      outcomeWords(job({ state: "failed", message: "Why. Nothing changed." })),
    ).toBe("Why. Nothing changed.");
  });
});

it("ids are what the server takes: random UUIDs", () => {
  const ids = Array.from({ length: 50 }, newImportId);
  expect(new Set(ids).size).toBe(50);
  for (const id of ids) {
    expect(id).toMatch(
      /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/,
    );
  }
});
