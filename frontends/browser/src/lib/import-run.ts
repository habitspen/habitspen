// The import this tab is sending or following. It is kept here and not in the
// import dialog, so closing the dialog or going to another page changes
// nothing (docs/plans/background-import). The server does the work; this only
// sends the file and remembers which import to ask about.
//
// Rule: one import is never sent under two ids while it isn't certain what
// became of the first. After a lost connection the server is asked, and only
// its "I don't know this import" (twice) makes the file sendable again, with
// the same id.

import { queryOptions, type QueryClient } from "@tanstack/react-query";
import { useSyncExternalStore } from "react";
import {
  api,
  ApiError,
  type ImportAnswer,
  type ImportCounts,
  type ImportState,
} from "./api";
import type { ImportPayload } from "./importers/types";

export interface ImportRun {
  /**
   * idle: nothing under way that this tab knows of.
   * sending: the file is going up; the page has to stay open.
   * checking: the connection was lost; asking whether the file arrived.
   * following: the server has it (or it is over).
   */
  phase: "idle" | "sending" | "checking" | "following";
  /** The import being sent, checked or followed. */
  id: string | null;
  /** This tab sent it, so this tab says when it is done. */
  started: boolean;
  /** Why the last try didn't start an import, or how it was refused. */
  problem: string | null;
  /** The file never arrived: it may go out again, but only under this id. */
  resendId: string | null;
}

const IDLE: ImportRun = {
  phase: "idle",
  id: null,
  started: false,
  problem: null,
  resendId: null,
};

let run = IDLE;
const listeners = new Set<() => void>();

function set(next: ImportRun): void {
  run = next;
  for (const listener of listeners) listener();
}

function subscribe(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

export const importRun = (): ImportRun => run;
export const useImportRun = (): ImportRun =>
  useSyncExternalStore(subscribe, importRun, () => IDLE);

/** Forget the last import and its problem, unless one is still being sent. */
export function forgetImport(): void {
  if (run.phase === "sending" || run.phase === "checking") return;
  if (run !== IDLE) set(IDLE);
}

// Whether the import dialog is on screen: it then shows the result itself.
let dialogOpen = false;
export const isImportDialogOpen = (): boolean => dialogOpen;
export function setImportDialogOpen(open: boolean): void {
  dialogOpen = open;
}

/**
 * The dialog closes. An import this tab started is still followed, for the
 * message when it is done; anything else is forgotten.
 */
export function leaveImport(client: QueryClient): void {
  const goesOn =
    run.phase === "following" &&
    run.started &&
    isUnfinished(client.getQueryData(importQueries.one(run.id!).queryKey));
  if (!goesOn) forgetImport();
}

const NOT_SURE =
  "We're not sure the import went through. Look at your habits before you import this file again.";

/** The server knows nothing of an import it had accepted (it was restored
 * from a backup, or went back to a version without background imports). */
export function loseImport(): void {
  if (run.phase === "following") set({ ...IDLE, problem: NOT_SURE });
}

/** Follow an import another tab or device started, while the dialog shows it. */
export function followImport(client: QueryClient, job: ImportState): void {
  if (run.phase !== "idle") return;
  follow(client, job, false);
}

/** What is known of the account's newest import, wherever it is asked for: an
 * older "running" left in the cache would bring a finished import back. */
export function remember(client: QueryClient, job: ImportState): void {
  client.setQueryData(importQueries.one(job.id).queryKey, job);
  client.setQueryData(importQueries.current().queryKey, job);
}

function follow(client: QueryClient, job: ImportState, started: boolean): void {
  remember(client, job);
  set({ ...IDLE, phase: "following", id: job.id, started });
}

export const isUnfinished = (job: ImportState | null | undefined): boolean =>
  job?.state === "waiting" ||
  job?.state === "running" ||
  job?.state === "saving";

/** How often the state is asked for: with the dialog open, and without it. */
export const ASK_MS = 2_000;
export const ASK_CLOSED_MS = 5_000;

// Intervals rest by themselves while the tab is hidden (TanStack Query).
// No retries: the next question comes anyway.
export const importQueries = {
  one: (id: string) =>
    queryOptions({
      queryKey: ["import", id],
      queryFn: () => api.importState(id),
      staleTime: (query) =>
        query.state.data && !isUnfinished(query.state.data) ? Infinity : 0,
      retry: false,
    }),
  current: () =>
    queryOptions({
      queryKey: ["import", "current"],
      queryFn: () =>
        api.currentImport().catch((error: unknown) => {
          // A server without background imports.
          if (error instanceof ApiError && error.status === 404) return null;
          throw error;
        }),
      staleTime: 0,
      retry: false,
    }),
};

/** An id for one import (also where the page isn't served over HTTPS). */
export function newImportId(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  bytes[6] = (bytes[6] & 0x0f) | 0x40;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  const hex = [...bytes].map((b) => b.toString(16).padStart(2, "0")).join("");
  return [
    hex.slice(0, 8),
    hex.slice(8, 12),
    hex.slice(12, 16),
    hex.slice(16, 20),
    hex.slice(20),
  ].join("-");
}

/** How long to wait before asking again whether the file arrived. */
export const CHECK_MS = 3_000;
const pause = (ms: number) => new Promise((done) => setTimeout(done, ms));

const NOTHING_CHANGED = "Nothing changed.";
/** A reason, always ending in "Nothing changed." */
export function unchanged(reason: string): string {
  const text = reason.trim();
  if (text.endsWith(NOTHING_CHANGED)) return text;
  return `${text}${/[.!?]$/.test(text) ? "" : "."} ${NOTHING_CHANGED}`;
}

/** Sends the file. Does nothing while this tab has an import under way. */
export async function sendImport(
  client: QueryClient,
  payload: ImportPayload,
): Promise<void> {
  if (run.phase === "sending" || run.phase === "checking") return;
  if (
    run.phase === "following" &&
    isUnfinished(client.getQueryData(importQueries.one(run.id!).queryKey))
  ) {
    return;
  }
  const id = run.resendId ?? newImportId();
  set({ ...IDLE, phase: "sending", id, started: true });
  try {
    const answer = await api.sendImport(id, payload);
    follow(client, "state" in answer ? answer : finished(id, answer), true);
  } catch (error) {
    const reason =
      error instanceof ApiError
        ? error
        : new ApiError(0, "The import didn't work.");
    // No answer, or one from somewhere on the way: the file may have arrived.
    if (reason.status === 0 || reason.status >= 500) {
      await findOut(client, id, reason);
    } else {
      set({
        ...IDLE,
        problem:
          reason.code === "import_running"
            ? reason.message
            : unchanged(reason.message),
      });
    }
  }
  // Another import may be the reason, and a lost sign-in shows here too.
  if (run.phase === "idle") {
    void client.invalidateQueries({
      queryKey: importQueries.current().queryKey,
    });
  }
}

/** Asks until it is certain whether the import [id] reached the server. */
async function findOut(
  client: QueryClient,
  id: string,
  reason: ApiError,
): Promise<void> {
  set({ ...run, phase: "checking" });
  let unknown = 0;
  for (;;) {
    try {
      follow(client, await api.importState(id), true);
      return;
    } catch (error) {
      const status = error instanceof ApiError ? error.status : 0;
      if (status === 404) {
        if ((error as ApiError).message !== "Import not found") {
          // A server without background imports: it may have finished unseen.
          set({ ...IDLE, problem: NOT_SURE });
          return;
        }
        // Asked twice: the last of the file may just be arriving.
        unknown += 1;
        if (unknown === 2) {
          set({
            ...IDLE,
            problem:
              reason.status === 0
                ? "Your file didn't arrive. Nothing changed. Check your connection and try again."
                : unchanged(reason.message),
            resendId: id,
          });
          return;
        }
      } else if (status === 401 || status === 426) {
        set({ ...IDLE, problem: (error as ApiError).message });
        return;
      }
    }
    await pause(CHECK_MS);
  }
}

/** The answer of a server without background imports, as a finished import. */
function finished(id: string, answer: ImportAnswer): ImportState {
  const now = Date.now();
  return {
    id,
    state: "done",
    mode: answer.mode,
    size: 0,
    created_at: now,
    started_at: now,
    finished_at: now,
    counts: answer.imported,
    message: null,
  };
}

/** Cancels the import, or finds out that it is too late. */
export async function cancelImport(
  client: QueryClient,
  id: string,
): Promise<ImportState> {
  const { queryKey } = importQueries.one(id);
  const job = await api.cancelImport(id);
  // An answer from just before must not bring the old state back.
  await client.cancelQueries({ queryKey });
  remember(client, job);
  return job;
}

const count = (n: number, one: string, many: string) =>
  `${n.toLocaleString("en-US")} ${n === 1 ? one : many}`;

/** "Imported 14 habits, 3,906 entries, and 303 journal entries." */
export function importedWords(counts: ImportCounts | null): string {
  if (!counts) return "Import done.";
  return `Imported ${count(counts.habits, "habit", "habits")}, ${count(
    counts.entries,
    "entry",
    "entries",
  )}, and ${count(counts.journal_entries, "journal entry", "journal entries")}.`;
}

/** How a finished import went, in one sentence or two. */
export function outcomeWords(job: ImportState): string {
  if (job.state === "done") return importedWords(job.counts);
  if (job.state === "cancelled") return "Import cancelled. Nothing changed.";
  return job.message ?? "The import didn't work. Nothing changed.";
}

/** For the tests. */
export function resetImportRun(): void {
  dialogOpen = false;
  set(IDLE);
}
