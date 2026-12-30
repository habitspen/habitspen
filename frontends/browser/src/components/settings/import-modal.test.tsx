// @vitest-environment happy-dom

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, useState } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { HpToaster } from "@/components/hp";
import { ImportWatcher } from "@/components/import-watcher";
import type { ImportState } from "@/lib/api";
import { ASK_CLOSED_MS, ASK_MS, resetImportRun } from "@/lib/import-run";
import { HABITS_CSV_TEMPLATE } from "@/lib/importers";
import { ImportModal } from "./import-modal";

(globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;

/** A server with one account's newest import. */
const server = {
  job: null as ImportState | null,
  sent: [] as string[],
  down: false,
};

const COUNTS = {
  categories: 0,
  habits: 1,
  entries: 0,
  day_notes: 0,
  journals: 0,
  journal_entries: 0,
  journal_prompts: 0,
};

function job(parts: Partial<ImportState>): ImportState {
  return {
    id: "elsewhere",
    state: "running",
    mode: "merge",
    size: 10,
    created_at: Date.now(),
    started_at: null,
    finished_at: null,
    counts: null,
    message: null,
    ...parts,
  };
}

function installServer() {
  vi.stubGlobal("fetch", async (url: string, init: RequestInit) => {
    const what = `${init.method} ${url}`;
    server.sent.push(what);
    if (server.down) throw new TypeError("Failed to fetch");
    const json = (body: unknown, status = 200) =>
      new Response(JSON.stringify(body), { status });
    if (what === "POST /api/import") {
      const id = (init.headers as Record<string, string>)["X-Import-Id"];
      const { mode } = JSON.parse(init.body as string);
      server.job = job({ id, state: "waiting", mode });
      return json(server.job, 202);
    }
    if (url.endsWith("/cancel")) {
      if (server.job!.state !== "saving") {
        server.job = { ...server.job!, state: "cancelled" };
      }
      return json(server.job);
    }
    if (url === "/api/imports/current") return json(server.job);
    if (url.startsWith("/api/imports/")) {
      return server.job && url.endsWith(server.job.id)
        ? json(server.job)
        : json({ detail: "Import not found" }, 404);
    }
    return json([]);
  });
}

let root: Root;
let client: QueryClient;
let container: HTMLElement;

function Page() {
  const [open, setOpen] = useState(false);
  return (
    <>
      <button type="button" onClick={() => setOpen(true)}>
        Open import
      </button>
      <ImportModal open={open} onClose={() => setOpen(false)} />
    </>
  );
}

beforeEach(() => {
  vi.useFakeTimers();
  resetImportRun();
  Object.assign(server, { job: null, sent: [], down: false });
  installServer();
  client = new QueryClient();
  container = document.createElement("div");
  document.body.appendChild(container);
  act(() => {
    root = createRoot(container);
    root.render(
      <QueryClientProvider client={client}>
        <Page />
        <ImportWatcher />
        <HpToaster />
      </QueryClientProvider>,
    );
  });
});

afterEach(() => {
  act(() => root.unmount());
  client.clear();
  container.remove();
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

const wait = (ms: number) =>
  act(async () => {
    await vi.advanceTimersByTimeAsync(ms);
  });
const dialog = () => document.querySelector<HTMLElement>('[role="dialog"]')!;
const isOpen = () =>
  document.querySelector(".hp-modal")!.classList.contains("is-open");
const button = (name: string) =>
  [...document.querySelectorAll("button")].find(
    (b) => b.textContent?.trim() === name,
  );
async function press(name: string) {
  const found = button(name);
  expect(found, `button ${name}`).toBeTruthy();
  act(() => found!.click());
  await wait(50);
}
async function chooseFile(text = HABITS_CSV_TEMPLATE, name = "habits.csv") {
  const input = dialog().querySelector<HTMLInputElement>('input[type="file"]')!;
  const file = new File([text], name);
  Object.defineProperty(input, "files", { value: [file], configurable: true });
  act(() => {
    input.dispatchEvent(new Event("change", { bubbles: true }));
  });
  await wait(50);
  expect(dialog().querySelector('[role="alert"]')?.textContent).toBeUndefined();
}
const toast = () => document.querySelector(".hp-toast")?.textContent ?? "";

describe("the import dialog", () => {
  it("shows each state, and Cancel only while nothing is saved", async () => {
    await press("Open import");
    await chooseFile();
    await press("Import");
    expect(dialog().textContent).toContain("waiting for its turn");
    expect(button("Cancel import")).toBeTruthy();

    server.job!.state = "running";
    await wait(ASK_MS);
    expect(dialog().textContent).toContain(
      "You can close this page and keep using Habits Pen.",
    );
    expect(button("Cancel import")).toBeTruthy();

    server.job!.state = "saving";
    await wait(ASK_MS);
    expect(dialog().textContent).toContain("Almost done…");
    expect(button("Cancel import")).toBeUndefined();

    Object.assign(server.job!, { state: "done", counts: COUNTS });
    await wait(ASK_MS);
    expect(dialog().textContent).toContain(
      "Imported 1 habit, 0 entries, and 0 journal entries.",
    );
    expect(toast()).toBe(""); // the dialog says it
    const asked = server.sent.length;
    await wait(5 * ASK_CLOSED_MS);
    expect(server.sent.length).toBe(asked); // over: nothing more to ask

    // The next one starts from the beginning, not with the old file.
    await press("Import another file");
    expect(button("Choose file")).toBeTruthy();
    expect(button("Import")).toBeUndefined();
    expect(dialog().textContent).toContain("Last import,");
  });

  it("says what is in the file, and what it can't bring along", async () => {
    await press("Open import");
    await chooseFile(
      "day,habit,kind,value,note,routines,weight,color,icon,tile_size,group\n" +
        "2026-12-01,Read,check,100,,Morning;Evening,2,blue,book,wide,Health\n" +
        "2026-02-31,Read,check,100,,Morning;Evening,2,blue,book,wide,Health\n",
    );
    expect(dialog().textContent).toContain(
      "2 routines · 1 groups · 1 habits · 1 check-ins · 0 journals · 0 journal entries",
    );
    expect(dialog().textContent).toContain("1 row(s) skipped");
    await chooseFile(
      "day,journal,entry_at,mood,tags,linked_type,linked_name,prompt,source,title,body\n" +
        "2026-12-01,Journal,1764590400000,good,,habit,Read,,,,Fine\n",
    );
    expect(dialog().textContent).toContain(
      "1 entry loses its link to a habit or routine. Only a JSON backup brings links back.",
    );
  });

  it("closed halfway, says how it went where it was started", async () => {
    client.setQueryData(["habits"], []);
    await press("Open import");
    await chooseFile();
    await press("Import");
    await press("Close");
    expect(isOpen()).toBe(false);
    Object.assign(server.job!, { state: "done", counts: COUNTS });
    await wait(ASK_CLOSED_MS + 50);
    expect(toast()).toContain("Imported 1 habit");
    // Everything on screen is read again.
    expect(client.getQueryState(["habits"])?.isInvalidated).toBe(true);
    // The file is gone, so it can't be imported twice by accident.
    await press("Open import");
    expect(button("Import")).toBeUndefined();
  });

  it("opened again, or on another device, shows the import under way", async () => {
    server.job = job({ state: "running", mode: "replace" });
    await press("Open import");
    expect(dialog().textContent).toContain("Importing…");
    expect(dialog().textContent).toContain("are replaced too");
    expect(button("Choose file")).toBeUndefined();
    await press("Close");
    const asked = server.sent.length;
    Object.assign(server.job, { state: "done", counts: COUNTS });
    await wait(3 * ASK_CLOSED_MS);
    expect(server.sent.length).toBe(asked); // not started here
    expect(toast()).toBe("");
    await press("Open import");
    await wait(ASK_MS);
    expect(dialog().textContent).toContain("Imported 1 habit");
  });

  it("cancels, and the same file can be imported afterwards", async () => {
    await press("Open import");
    await chooseFile();
    await press("Import");
    const first = server.job!.id;
    await press("Cancel import");
    expect(dialog().textContent).toContain(
      "Import cancelled. Nothing changed.",
    );
    await press("Import");
    expect(server.job!.id).not.toBe(first);
    expect(dialog().textContent).toContain("waiting for its turn");
  });

  it("says when it is too late to cancel", async () => {
    server.job = job({ state: "running" });
    await press("Open import");
    server.job.state = "saving";
    await press("Cancel import");
    expect(dialog().textContent).toContain("Too late to cancel");
    expect(dialog().textContent).toContain("Almost done…");
  });

  it("shows why a file was refused, with the file still there", async () => {
    await press("Open import");
    await chooseFile();
    await press("Import");
    Object.assign(server.job!, {
      state: "failed",
      message: "Read: too many days. Nothing changed.",
    });
    await wait(ASK_MS);
    expect(dialog().querySelector('[role="alert"]')?.textContent).toBe(
      "Read: too many days. Nothing changed.",
    );
    expect(button("Import")).toBeTruthy();
  });

  it("warns that changes made meanwhile are replaced", async () => {
    await press("Open import");
    await chooseFile();
    act(() =>
      dialog()
        .querySelectorAll<HTMLInputElement>('input[type="radio"]')[1]
        .click(),
    );
    await press("Import");
    expect(server.sent).not.toContain("POST /api/import");
    expect(dialog().textContent).toContain(
      "Changes you make until it’s done are replaced too.",
    );
    await press("Confirm replace & import");
    expect(server.job!.mode).toBe("replace");
  });

  it("goes on through a lost connection", async () => {
    await press("Open import");
    await chooseFile();
    await press("Import");
    server.down = true;
    await wait(ASK_MS);
    expect(dialog().textContent).toContain("The import goes on without");
    server.down = false;
    Object.assign(server.job!, { state: "done", counts: COUNTS });
    await wait(ASK_MS);
    expect(dialog().textContent).toContain("Imported 1 habit");
  });
});
