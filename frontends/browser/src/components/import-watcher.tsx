"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef } from "react";
import { showHpToast } from "@/lib/hp-toast";
import { ApiError } from "@/lib/api";
import {
  ASK_CLOSED_MS,
  forgetImport,
  importQueries,
  importRun,
  isImportDialogOpen,
  isUnfinished,
  loseImport,
  outcomeWords,
  remember,
  useImportRun,
} from "@/lib/import-run";

/**
 * Follows the import this tab started, on every page, and does what has to
 * happen when it ends: read everything again, and say how it went unless the
 * import dialog is there to show it. Draws nothing.
 */
export function ImportWatcher() {
  const client = useQueryClient();
  const run = useImportRun();
  const { data: job, error } = useQuery({
    ...importQueries.one(run.id ?? "none"),
    // An import of another device is only asked about by the open dialog.
    enabled: run.phase === "following" && run.started,
    refetchInterval: (query) =>
      isUnfinished(query.state.data) ? ASK_CLOSED_MS : false,
  });
  const following = run.phase === "following";
  const over = following && job && !isUnfinished(job) ? job : null;
  const lost = following && error instanceof ApiError && error.status === 404;

  const handled = useRef<string | null>(null);
  useEffect(() => {
    if (!over || handled.current === over.id) return;
    handled.current = over.id;
    const { started } = run;
    remember(client, over);
    void (async () => {
      // Imports themselves are left out: what is known of this one is final.
      if (over.state === "done") {
        await client.invalidateQueries({
          predicate: (query) => query.queryKey[0] !== "import",
        });
      }
      if (isImportDialogOpen() || importRun().id !== over.id) return;
      forgetImport();
      if (started) {
        showHpToast(outcomeWords(over), {
          tone: over.state === "failed" ? "problem" : "done",
        });
      }
    })();
  }, [client, over, run]);

  useEffect(() => {
    if (lost) loseImport();
  }, [lost]);

  // The file didn't go out, and the dialog that would say so is closed.
  const { problem } = run;
  useEffect(() => {
    if (problem && !isImportDialogOpen()) {
      showHpToast(problem, { tone: "problem" });
    }
  }, [problem]);

  return null;
}
