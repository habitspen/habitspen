// How Recent activity reads (Settings). The words of each event come from the
// server (backend/app/activity.py, "title"), so the phone and the web always
// say the same; this decides the time, the place and the picture, and the
// phone's lib/ui/settings_screen.dart does the same.

import type { ActivityItem } from "./api";

const formatters = new Map<string, Intl.DateTimeFormat>();

function formatter(withYear: boolean): Intl.DateTimeFormat {
  const key = String(withYear);
  let found = formatters.get(key);
  if (!found) {
    found = new Intl.DateTimeFormat(undefined, {
      day: "numeric",
      month: "short",
      ...(withYear ? { year: "numeric" } : {}),
      hour: "2-digit",
      minute: "2-digit",
    });
    formatters.set(key, found);
  }
  return found;
}

/** "19 Nov, 14:05" (with the year when it isn't this year): always the month. */
export function activityWhen(at: number, now: number = Date.now()): string {
  const when = new Date(at);
  return formatter(when.getFullYear() !== new Date(now).getFullYear()).format(
    when,
  );
}

/** "Pixel 7 · 203.0.113.9": the device and its address, whatever is known. */
export function activityPlace(
  item: Pick<ActivityItem, "device" | "ip">,
): string {
  return [item.device, item.ip].filter(Boolean).join(" · ");
}

export type ActivityLook =
  | "sign-in"
  | "failed"
  | "password"
  | "email"
  | "sign-out"
  | "export"
  | "delete"
  | "mcp-connect"
  | "mcp-key"
  | "mcp-perms"
  | "mcp-revoke"
  | "purchase"
  | "plan"
  | "other";

/** Which picture an event gets. Unknown kinds (a newer server) get "other". */
export function activityLook(kind: string): ActivityLook {
  switch (kind) {
    case "sign_in":
      return "sign-in";
    case "sign_in_failed":
      return "failed";
    case "password_changed":
    case "reset_requested":
      return "password";
    case "email_change_requested":
    case "email_changed":
      return "email";
    case "signed_out":
    case "signed_out_others":
    case "signed_out_everywhere":
      return "sign-out";
    case "export":
    case "import":
      return "export";
    case "deletion_requested":
      return "delete";
    case "mcp_connected":
      return "mcp-connect";
    case "mcp_key_created":
      return "mcp-key";
    case "mcp_permissions_changed":
      return "mcp-perms";
    case "mcp_revoked":
      return "mcp-revoke";
    case "purchase":
      return "purchase";
    case "plan_changed":
      return "plan";
    default:
      return "other";
  }
}

/** Shown in the warning colour: someone else may be trying to get in. */
export function activityAlarming(kind: string): boolean {
  return kind === "sign_in_failed" || kind === "deletion_requested";
}
