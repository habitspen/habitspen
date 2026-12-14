"use client";

import { handleAuthError } from "@/components/providers";
import { ApiError, parseRetryAfter } from "./api";
import { notifyDone, notifyProblem } from "./hp-toast";
import { exportFileName } from "./settings-view";
import { CLIENT_NAME, OUTDATED_EVENT } from "./version";

export type ExportFormat = "json" | "csv" | "journal-csv";

export type ExportResult =
  { ok: true; filename: string } | { ok: false; error: ApiError };

/**
 * Extracts the filename from a Content-Disposition header, falling back to
 * [fallback] when missing or malformed.
 */
export function parseExportFilename(
  contentDisposition: string | null,
  fallback: string,
): string {
  if (!contentDisposition) return fallback;
  const star = /filename\*=UTF-8''([^;\r\n]+)/i.exec(contentDisposition);
  if (star?.[1]) {
    try {
      const decoded = decodeURIComponent(star[1].trim()).replace(/[/\\]/g, "");
      if (decoded) return decoded;
    } catch {
      /* ignore malformed percent-encoding */
    }
  }
  const plain = /filename="([^"]+)"|filename=([^;\r\n]+)/i.exec(
    contentDisposition,
  );
  const raw = (plain?.[1] ?? plain?.[2] ?? "").trim().replace(/[/\\]/g, "");
  return raw || fallback;
}

/**
 * Fetches an account export via authenticated fetch, handling 401/426/429/503
 * errors without saving a corrupt error JSON file, and triggers a blob
 * download only on 200 OK.
 */
export async function downloadExport(
  format: ExportFormat,
): Promise<ExportResult> {
  const endpoint =
    format === "json"
      ? "/api/export"
      : format === "journal-csv"
        ? "/api/export/journal.csv"
        : "/api/export/entries.csv";
  let response: Response;
  try {
    response = await fetch(endpoint, {
      method: "GET",
      credentials: "include",
      cache: "no-store",
      headers: {
        "X-Requested-With": "habits",
        "X-Habits-Client": CLIENT_NAME,
      },
      signal:
        typeof AbortSignal !== "undefined" &&
        typeof AbortSignal.timeout === "function"
          ? AbortSignal.timeout(60_000)
          : undefined,
    });
  } catch {
    const error = new ApiError(
      0,
      "Can't reach the server. Check your connection.",
    );
    notifyProblem("Couldn't download export", error.message);
    return { ok: false, error };
  }

  if (!response.ok) {
    let detail: unknown;
    let code: unknown;
    try {
      ({ detail, code } = (await response.json()) ?? {});
    } catch {
      /* non-JSON error body */
    }
    const fallback =
      response.status >= 500
        ? "The server had a problem. Try again."
        : response.status === 429
          ? "Too many requests. Wait a moment and try again."
          : "Something went wrong.";
    const error = new ApiError(
      response.status,
      typeof detail === "string" && detail ? detail : fallback,
      typeof code === "string" ? code : undefined,
      parseRetryAfter(response),
    );
    if (error.status === 401) {
      handleAuthError(error);
      return { ok: false, error };
    }
    if (error.outdated && typeof window !== "undefined") {
      window.dispatchEvent(new Event(OUTDATED_EVENT));
    }
    notifyProblem("Couldn't download export", error.message);
    return { ok: false, error };
  }

  const blob = await response.blob();
  const filename = parseExportFilename(
    response.headers.get("Content-Disposition"),
    exportFileName(format),
  );
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  a.style.display = "none";
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
  notifyDone(`Downloading ${filename}`);
  return { ok: true, filename };
}
