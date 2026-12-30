// Typed client for the FastAPI backend. All calls go to /api on this origin.

import type { ImportPayload } from "./importers/types";
import { CLIENT_NAME, OUTDATED_EVENT } from "./version";

export type Kind = "check" | "percent" | "avoid";
export type TileSize = "compact" | "wide";
export type RoutineSound =
  "sunrise" | "chime" | "soft_bell" | "marimba" | "silent";
/** "none" = no vibration (sound only), added in server migration 0014. */
export type RoutineVibration =
  "none" | "heartbeat" | "pulse" | "long_wave" | "rapid";
/** Routine icon id (backend/app/models.py ROUTINE_ICONS, shared/habit-icons.json), or "" for automatic from start_time. */
export type RoutineIcon =
  | ""
  | "sunrise"
  | "sun"
  | "moon"
  | "clock"
  | "coffee"
  | "utensils"
  | "briefcase"
  | "book"
  | "dumbbell"
  | "run"
  | "calm"
  | "prayer"
  | "house"
  | "broom"
  | "friends"
  | "car"
  | "pill"
  | "bed"
  | "leaf"
  | "heart";
/** The 81 habit icons (backend/app/models.py HABIT_ICONS, shared/habit-icons.json), or "" for automatic. */
export type HabitIcon =
  | ""
  | "heart"
  | "water"
  | "pill"
  | "bed"
  | "alarm"
  | "tooth"
  | "eye"
  | "scale"
  | "bath"
  | "run"
  | "walk"
  | "dumbbell"
  | "bike"
  | "swim"
  | "stretch"
  | "ball"
  | "hike"
  | "timer"
  | "flame"
  | "calm"
  | "prayer"
  | "smile"
  | "journal"
  | "target"
  | "hourglass"
  | "star"
  | "utensils"
  | "coffee"
  | "fruit"
  | "veggies"
  | "salad"
  | "drink"
  | "cooking"
  | "book"
  | "graduation"
  | "pencil"
  | "laptop"
  | "briefcase"
  | "lightbulb"
  | "code"
  | "checklist"
  | "calendar"
  | "mail"
  | "house"
  | "broom"
  | "laundry"
  | "dishes"
  | "plant"
  | "trash"
  | "groceries"
  | "wallet"
  | "savings"
  | "card"
  | "budget"
  | "investing"
  | "shopping"
  | "phone"
  | "friends"
  | "chat"
  | "gift"
  | "pet"
  | "music"
  | "headphones"
  | "mic"
  | "camera"
  | "art"
  | "games"
  | "movies"
  | "sun"
  | "sunrise"
  | "moon"
  | "leaf"
  | "tree"
  | "globe"
  | "car"
  | "shield"
  | "ban"
  | "smoking"
  | "alcohol"
  | "sweets"
  | "tv";

export interface Segment {
  start: string;
  weekdays: number;
}

/** A collection of habits (the server's "category"). */
export interface Category {
  id: string;
  name: string;
  /** One of the nine colour names (blue, orange, aqua, yellow, magenta, green, violet, red, gray). */
  color: string;
  position: number;
  /** When it starts in the day, "HH:MM", or null: Today's timeline. */
  start_time: string | null;
  /** Optional end time in the day, "HH:MM", or null (overnight allowed). */
  end_time?: string | null;
  /** Optional routine icon id ("sunrise" | "sun" | "moon" | "clock"), or "" for auto from start_time. */
  icon?: RoutineIcon;
  /** Bitmask of weekdays the routine rings (bit 0 = Mon .. bit 6 = Sun; 0 = muted). */
  weekdays?: number;
  /** Notification sound id (sunrise, chime, soft_bell, marimba, silent). */
  sound?: RoutineSound;
  /** Notification vibration pattern id (none, heartbeat, pulse, long_wave, rapid). */
  vibration?: RoutineVibration;
}

export interface CategoryInput {
  name: string;
  color: string;
  start_time: string | null;
  end_time?: string | null;
  icon?: RoutineIcon;
  weekdays?: number;
  sound?: RoutineSound;
  vibration?: RoutineVibration;
  habit_ids?: string[];
}

/** A named, collapsible part of the habit list (Tiles and Today). */
export interface Group {
  id: string;
  name: string;
  position: number;
  updated_at: number;
  deleted?: boolean;
}

/** The longest group name the apps accept. */
export const MAX_GROUP_NAME = 40;
/** Today's heading for done habits: no group can take its name. */
export const RESERVED_GROUP_NAME = "Completed";

export interface Habit {
  id: string;
  category_id: string | null;
  category_ids?: string[];
  /** Its group, or null (none). An old server leaves it out. */
  group_id?: string | null;
  name: string;
  description: string;
  kind: Kind;
  weight: number;
  schedule: Segment[];
  reminder_time: string | null;
  color: string;
  icon?: HabitIcon;
  tile_size?: TileSize;
  position: number;
  start_date: string;
  archived_on: string | null;
}

export interface Entry {
  habit_id: string;
  day: string;
  value: number;
  note: string;
}

export interface DayItem {
  habit: Habit;
  entry: Entry | null;
}

export interface DayView {
  day: string;
  score: number | null;
  due: number;
  /** Successes as streaks count them (a percentage habit: any progress). */
  done: number;
  /** Habits fully completed: at 100%, or stayed clean. Shown as "x of y done". */
  complete: number;
  logged: number;
  /** True only when due > 0 and every due habit achieved 100 (never 99.95% rounded). */
  is_perfect?: boolean;
  note: string;
  items: DayItem[];
}

export interface ScorePoint {
  day: string;
  score: number | null;
  due: number;
  done: number;
  complete: number;
  /** True only when due > 0 and every due habit achieved 100 (never 99.95% rounded). */
  is_perfect?: boolean;
}

export interface HabitStats {
  habit_id: string;
  current_streak: number;
  best_streak: number;
  rate_7: number | null;
  rate_30: number | null;
  rate_90: number | null;
  average_30: number | null;
  total_done: number;
}

export interface Journal {
  id: string;
  name: string;
  color: string;
  is_main: boolean;
  position: number;
  updated_at: number;
  deleted?: boolean;
}

export interface JournalDetail extends Journal {
  entry_count: number;
}

export interface JournalCreateInput {
  id?: string;
  name: string;
  color: string;
  position?: number;
}

export interface JournalPatchInput {
  name?: string;
  color?: string;
  position?: number;
}

export interface JournalDeleteResponse {
  deleted_entries: number;
}

export type JournalMood = "great" | "good" | "okay" | "low" | "rough";

export interface JournalEntry {
  id: string;
  day: string;
  entry_at: number;
  /** Optional entry title (default ""); displayed above body when non-empty. */
  title?: string;
  body: string;
  mood: JournalMood | null;
  tags: string[];
  habit_id: string | null;
  category_id: string | null;
  journal_id?: string | null;
  prompt_text: string;
  source_label: string;
  updated_at: number;
  deleted?: boolean;
}

export interface JournalListResponse {
  items: JournalEntry[];
  total: number;
  has_more: boolean;
  tags: string[];
}

export interface JournalQueryParams {
  q?: string;
  mood?: JournalMood | null;
  tag?: string | null;
  habit_id?: string | null;
  category_id?: string | null;
  journal_id?: string | null;
  start?: string | null;
  end?: string | null;
  offset?: number;
  limit?: number;
}

export interface JournalEntryCreateInput {
  id?: string;
  day: string;
  entry_at?: number;
  title?: string;
  body: string;
  mood?: JournalMood | null;
  /** Omit or pass null to extract inline #tags from body on the server. */
  tags?: string[] | null;
  habit_id?: string | null;
  category_id?: string | null;
  journal_id?: string | null;
  prompt_text?: string;
}

export interface JournalEntryPatchInput {
  day?: string;
  entry_at?: number;
  title?: string;
  body?: string;
  mood?: JournalMood | null;
  /** Pass null (or omit while changing body) to re-extract inline #tags from body. */
  tags?: string[] | null;
  habit_id?: string | null;
  category_id?: string | null;
  journal_id?: string | null;
  prompt_text?: string;
}

export interface JournalPrompt {
  id: string;
  text: string;
  position: number;
  updated_at: number;
  deleted?: boolean;
}

export interface MoodBucket {
  mood: JournalMood;
  entry_count: number;
  days_count: number;
  average_score: number | null;
}

export interface MoodStats {
  days: number;
  total_entries: number;
  mood_counts: Record<string, number>;
  by_mood: MoodBucket[];
}

export interface McpPermissions {
  can_log_habits: boolean;
  can_write_habits: boolean;
  can_read_journal: boolean;
  can_write_journal: boolean;
  can_archive_habits: boolean;
}

export interface McpConnection {
  id: string;
  kind: "oauth" | "key";
  name: string;
  client_id: string | null;
  token_prefix: string;
  permissions: McpPermissions;
  created_at: number;
  last_used_at: number | null;
  last_ip: string;
  expires_at: number | null;
}

export interface McpConnectionsResponse {
  server_url: string;
  max_connections: number;
  connections: McpConnection[];
}

export interface McpKeyCreateInput {
  name: string;
  permissions: McpPermissions;
}

export interface McpKeyCreateResponse {
  connection: McpConnection;
  secret: string;
}

export type McpConnectionPatchInput = Partial<McpPermissions> & {
  name?: string;
};

export interface OAuthClientLookup {
  client_id: string;
  client_name: string;
  redirect_uri_valid: boolean;
}

export interface OAuthAuthorizeInput {
  client_id: string;
  redirect_uri: string;
  code_challenge: string;
  code_challenge_method: "S256";
  state?: string | null;
  connection_name?: string | null;
  permissions: McpPermissions;
}

export interface OAuthAuthorizeResponse {
  redirect_to: string;
}

export interface User {
  id: number;
  email: string;
  display_name: string;
  /** A sign-in from a new device emails the account (Settings; off by default). */
  sign_in_emails?: boolean;
}

/** The right password reset code, swapped for a reset secret. */
export interface ResetCodeResult {
  /** Sent back with the new password (`resetPassword`). */
  token: string;
  email: string;
}

/** What this server offers on the sign-in screens. */
export interface Features {
  /** People can create accounts here. */
  signup: boolean;
  /** Emailed links work (password reset, email change, the deletion page). */
  email: boolean;
}

/** What an emailed link is for, before it is used. */
export interface LinkInfo {
  purpose: "verify" | "reset" | "email_change" | "delete" | "not_me";
  email: string;
  /** An email change: the new address. "This wasn't me": the address it was
   * sent to, which it puts back if the account has another one by now. */
  new_email: string | null;
}

/** A reply that only says what happens next, e.g. "Check your email". */
export interface Notice {
  detail: string;
}

export interface DeviceSession {
  id: string;
  device_name: string;
  platform: string;
  ip: string;
  created_at: number;
  last_used_at: number;
  current: boolean;
}

/** One event of Recent activity (backend/app/activity.py). */
export interface ActivityItem {
  id: number;
  /** Milliseconds since 1970. */
  at: number;
  kind: string;
  /** What happened, in words: the same on the phone. */
  title: string;
  device: string;
  platform: string;
  /** The network address it came from. */
  ip: string;
  count: number;
  /** Done by this browser. */
  current: boolean;
}

export interface ActivityPage {
  items: ActivityItem[];
  /** Older ones exist: ask again with offset + items.length. */
  more: boolean;
}

/** After "I didn't sign up". */
export interface RefusedSignUp {
  email: string;
  /** Until when (ms) the address gets no sign-up emails. */
  blocked_until: number;
}

/** After "This wasn't me". */
export interface NotMeResult {
  /** Where the code to choose a new password went. */
  email: string;
  /** The account's old address was put back. */
  restored_email: boolean;
  /** False when the server can't send email right now. */
  reset_sent: boolean;
}

/** How many rows of each kind an import saved. */
export interface ImportCounts {
  categories: number;
  /** Not from a server before 30 December 2026. */
  groups?: number;
  habits: number;
  entries: number;
  day_notes: number;
  journals: number;
  journal_entries: number;
  journal_prompts: number;
}

/** Where an import stands (backend/app/routers/imports.py). */
export interface ImportState {
  id: string;
  /** Waiting for its turn, being prepared, being saved; the others are over. */
  state: "waiting" | "running" | "saving" | "done" | "failed" | "cancelled";
  mode: "merge" | "replace" | null;
  size: number;
  /** Milliseconds since 1970, like the two below. */
  created_at: number;
  started_at: number | null;
  finished_at: number | null;
  counts: ImportCounts | null;
  /** Why it failed, ending in "Nothing changed." */
  message: string | null;
}

/** What a server without background imports answers once all is saved. */
export interface ImportAnswer {
  mode: "merge" | "replace";
  imported: ImportCounts;
}

export interface HabitInput {
  name: string;
  description?: string;
  kind: Kind;
  weight: number;
  weekdays: number;
  reminder_time: string | null;
  color: string;
  icon?: HabitIcon;
  tile_size?: TileSize;
  category_id?: string | null;
  category_ids?: string[];
  group_id?: string | null;
  start_date: string;
}

export class ApiError extends Error {
  constructor(
    public status: number,
    message: string,
    /** Set on refusals the app reacts to, e.g. "email_unverified",
     * "link_gone", "weak_password" (backend/app/errors.py). */
    public code?: string,
    /** Parsed numeric Retry-After header (seconds), when present. */
    public retryAfter?: number,
  ) {
    super(message);
  }

  /** The server no longer serves this version of the page. */
  get outdated(): boolean {
    return this.status === 426;
  }
}

/** Parses a numeric Retry-After header (in seconds) if present and positive. */
export function parseRetryAfter(response: Response): number | undefined {
  const raw = response.headers?.get("Retry-After");
  if (!raw) return undefined;
  const trimmed = raw.trim();
  if (!/^\d+$/.test(trimmed)) return undefined;
  const seconds = Number.parseInt(trimmed, 10);
  return seconds > 0 ? seconds : undefined;
}

function describe(detail: unknown, fallback: string): string {
  if (typeof detail === "string") return detail;
  if (Array.isArray(detail)) {
    // FastAPI validation errors: [{ loc: [...], msg: "..." }]
    return detail
      .map((d) => {
        const field = Array.isArray(d?.loc) ? d.loc[d.loc.length - 1] : "";
        return field ? `${field}: ${d?.msg}` : String(d?.msg);
      })
      .join("; ");
  }
  return fallback;
}

/** How long a request may take, sending it included. */
const WAIT_MS = 20_000;
/**
 * An import may be 16 MB to send: about two minutes at 1 Mbit/s. (A server
 * without background imports then needs up to another minute to answer.)
 */
const IMPORT_WAIT_MS = 5 * 60_000;

async function request<T>(
  method: string,
  path: string,
  body?: unknown,
  waitMs = WAIT_MS,
  headers?: Record<string, string>,
): Promise<T> {
  let response: Response;
  try {
    response = await fetch(`/api${path}`, {
      method,
      headers: {
        // Required by the API on cookie-authenticated writes (CSRF guard).
        "X-Requested-With": "habits",
        // Lets the server tell a page that is out of date to reload.
        "X-Habits-Client": CLIENT_NAME,
        ...(body !== undefined ? { "Content-Type": "application/json" } : {}),
        ...headers,
      },
      body: body !== undefined ? JSON.stringify(body) : undefined,
      credentials: "same-origin",
      cache: "no-store",
      signal:
        typeof AbortSignal !== "undefined" &&
        typeof AbortSignal.timeout === "function"
          ? AbortSignal.timeout(waitMs)
          : undefined,
    });
  } catch {
    throw new ApiError(0, "Can't reach the server. Check your connection.");
  }
  if (response.status === 204) return undefined as T;
  if (!response.ok) {
    let detail: unknown;
    let code: unknown;
    try {
      ({ detail, code } = (await response.json()) ?? {});
    } catch {
      /* not JSON, e.g. the backend is down and the proxy answered */
    }
    // In development, a 5xx with no JSON body almost always means the dev
    // server's /api forwarding found no backend to talk to.
    // The server's limits (429) and nginx's (429, 413) say what happened in
    // "detail", e.g. "Too many failed sign-ins. Try again in 2 minutes.";
    // these words are only for an answer that has none.
    const fallback =
      response.status >= 500
        ? process.env.NODE_ENV === "development" && detail === undefined
          ? "Can't reach the backend. Start the web app with pnpm dev (local backend) or pnpm dev:live (the real server)."
          : "The server had a problem. Try again."
        : response.status === 429
          ? "Too many requests. Wait a moment and try again."
          : response.status === 413
            ? "That request is too large."
            : "Something went wrong.";
    const error = new ApiError(
      response.status,
      (await isImportSaving(response.status, method, path))
        ? IMPORT_SAVING
        : describe(detail, fallback),
      typeof code === "string" ? code : undefined,
      parseRetryAfter(response),
    );
    // <UpdateRequired /> covers the app and offers a reload.
    if (error.outdated && typeof window !== "undefined") {
      window.dispatchEvent(new Event(OUTDATED_EVENT));
    }
    throw error;
  }
  try {
    return (await response.json()) as T;
  } catch {
    // "OK" with something that is not JSON: not the API that answered.
    throw new ApiError(
      response.status,
      "The server sent an answer the app could not read. Try again.",
    );
  }
}

const get = <T>(path: string) => request<T>("GET", path);

const IMPORT_SAVING = "Your import is being saved. Try again in a few seconds.";

/**
 * Is a change refused as "busy" (503) because an import is being saved? Only
 * then is the account locked for longer than a change waits. Whichever device
 * started it, so the server is asked.
 */
async function isImportSaving(
  status: number,
  method: string,
  path: string,
): Promise<boolean> {
  if (status !== 503 || method === "GET") return false;
  if (path.startsWith("/import") || path.startsWith("/auth/")) return false;
  const now = await api.currentImport().catch(() => null);
  return now?.state === "saving";
}

export const api = {
  // auth
  login: (email: string, password: string) =>
    request<{ user: User }>("POST", "/auth/login", {
      email,
      password,
      platform: "web",
    }),
  logout: () => request<void>("POST", "/auth/logout"),
  me: () => get<User>("/auth/me"),
  updateProfile: (display_name: string) =>
    request<User>("PATCH", "/auth/me", { display_name }),
  setSignInEmails: (sign_in_emails: boolean) =>
    request<User>("PATCH", "/auth/me", { sign_in_emails }),
  changePassword: (current_password: string, new_password: string) =>
    request<void>("POST", "/auth/password", { current_password, new_password }),
  sessions: () => get<DeviceSession[]>("/auth/sessions"),
  revokeSession: (id: string) =>
    request<void>("DELETE", `/auth/sessions/${id}`),
  revokeOtherSessions: () =>
    request<void>("POST", "/auth/sessions/revoke-others"),
  activity: (offset = 0, limit = 20) =>
    get<ActivityPage>(`/auth/activity?offset=${offset}&limit=${limit}`),

  // accounts (backend/app/routers/account.py)
  features: () => get<Features>("/auth/features"),
  signUp: (email: string, password: string, display_name: string) =>
    request<Notice>("POST", "/auth/signup", { email, password, display_name }),
  resendVerification: (email: string) =>
    request<Notice>("POST", "/auth/verify/resend", { email }),
  /** `new_password`: asked for (`password_needed`) when the address was signed up more than once. */
  verifyEmail: (token: string, new_password?: string) =>
    request<{ email: string }>("POST", "/auth/verify", {
      token,
      new_password,
    }),
  checkLink: (token: string) =>
    request<LinkInfo>("POST", "/auth/links/check", { token }),
  forgotPassword: (email: string) =>
    request<Notice>("POST", "/auth/password/forgot", { email }),
  /** The emailed 6-digit code, swapped for the secret `resetPassword` takes. */
  checkResetCode: (email: string, code: string) =>
    request<ResetCodeResult>("POST", "/auth/password/code", { email, code }),
  resetPassword: (token: string, new_password: string) =>
    request<void>("POST", "/auth/password/reset", { token, new_password }),
  changeEmail: (new_email: string, password: string) =>
    request<Notice>("POST", "/auth/email", { new_email, password }),
  confirmEmailChange: (token: string) =>
    request<{ email: string }>("POST", "/auth/email/confirm", { token }),
  deleteAccount: (password: string) =>
    request<void>("POST", "/auth/delete", { password }),
  requestDeletion: (email: string) =>
    request<Notice>("POST", "/auth/delete/request", { email }),
  confirmDeletion: (token: string) =>
    request<{ email: string }>("POST", "/auth/delete/confirm", { token }),
  notMe: (token: string) =>
    request<NotMeResult>("POST", "/auth/not-me", { token }),
  refuseSignUp: (token: string) =>
    request<RefusedSignUp>("POST", "/auth/verify/refuse", { token }),

  // categories
  categories: () => get<Category[]>("/categories"),
  createCategory: (input: CategoryInput) =>
    request<Category>("POST", "/categories", input),
  updateCategory: (
    id: string,
    changes: Partial<
      Pick<
        Category,
        | "name"
        | "color"
        | "position"
        | "start_time"
        | "end_time"
        | "icon"
        | "weekdays"
        | "sound"
        | "vibration"
      > & {
        habit_ids: string[];
      }
    >,
  ) => request<Category>("PATCH", `/categories/${id}`, changes),
  deleteCategory: (id: string) => request<void>("DELETE", `/categories/${id}`),

  // groups (backend/app/routers/groups.py)
  groups: () => get<Group[]>("/groups"),
  createGroup: (input: { name: string; habit_ids?: string[] }) =>
    request<Group>("POST", "/groups", input),
  renameGroup: (id: string, name: string) =>
    request<Group>("PATCH", `/groups/${id}`, { name }),
  deleteGroup: (id: string) => request<void>("DELETE", `/groups/${id}`),
  reorderGroups: (ids: string[]) =>
    request<void>("POST", "/groups/reorder", { ids }),
  /** Put these habits in a group, or in none (null). */
  moveToGroup: (habit_ids: string[], group_id: string | null) =>
    request<void>("POST", "/groups/move", { habit_ids, group_id }),

  // habits
  habits: () => get<Habit[]>("/habits"),
  createHabit: (input: HabitInput) => request<Habit>("POST", "/habits", input),
  updateHabit: (id: string, changes: Record<string, unknown>) =>
    request<Habit>("PATCH", `/habits/${id}`, changes),
  deleteHabit: (id: string) => request<void>("DELETE", `/habits/${id}`),
  reorderHabits: (ids: string[]) =>
    request<void>("POST", "/habits/reorder", { ids }),
  /** Everything logged for one habit, newest first. */
  habitEntries: (id: string) => get<Entry[]>(`/habits/${id}/entries`),

  // logging
  day: (day: string) => get<DayView>(`/days/${day}`),
  setEntry: (habitId: string, day: string, value: number, note?: string) =>
    request<Entry>(
      "PUT",
      `/entries/${habitId}/${day}`,
      note === undefined ? { value } : { value, note },
    ),
  clearEntry: (habitId: string, day: string) =>
    request<void>("DELETE", `/entries/${habitId}/${day}`),
  setDayNote: (day: string, note: string) =>
    request<unknown>("PUT", `/days/${day}/note`, { note }),

  // stats
  scores: (start: string, end: string) =>
    get<ScorePoint[]>(`/stats/scores?start=${start}&end=${end}`),
  habitStats: (today: string) =>
    get<HabitStats[]>(`/stats/habits?today=${today}`),
  moodStats: (days: number, today?: string, journalId?: string | null) => {
    const query = new URLSearchParams({ days: String(days) });
    if (today) query.set("today", today);
    if (journalId) query.set("journal_id", journalId);
    return get<MoodStats>(`/stats/mood?${query.toString()}`);
  },

  // journals
  journals: () => get<Journal[]>("/journals"),
  journal: (id: string) => get<JournalDetail>(`/journals/${id}`),
  createJournal: (input: JournalCreateInput) =>
    request<Journal>("POST", "/journals", input),
  updateJournal: (id: string, changes: JournalPatchInput) =>
    request<Journal>("PATCH", `/journals/${id}`, changes),
  deleteJournal: (id: string) =>
    request<JournalDeleteResponse>("DELETE", `/journals/${id}`),

  // journal
  journalEntries: (params: JournalQueryParams = {}) => {
    const query = new URLSearchParams();
    if (params.q && params.q.trim()) query.set("q", params.q.trim());
    if (params.mood) query.set("mood", params.mood);
    if (params.tag) query.set("tag", params.tag);
    if (params.habit_id) query.set("habit_id", params.habit_id);
    if (params.category_id) query.set("category_id", params.category_id);
    if (params.journal_id) query.set("journal_id", params.journal_id);
    if (params.start) query.set("start", params.start);
    if (params.end) query.set("end", params.end);
    if (params.offset !== undefined) query.set("offset", String(params.offset));
    if (params.limit !== undefined) query.set("limit", String(params.limit));
    const qs = query.toString();
    return get<JournalListResponse>(`/journal${qs ? `?${qs}` : ""}`);
  },
  createJournalEntry: (input: JournalEntryCreateInput) =>
    request<JournalEntry>("POST", "/journal", input),
  updateJournalEntry: (id: string, changes: JournalEntryPatchInput) =>
    request<JournalEntry>("PATCH", `/journal/${id}`, changes),
  deleteJournalEntry: (id: string) => request<void>("DELETE", `/journal/${id}`),

  // journal custom prompts
  journalPrompts: () => get<JournalPrompt[]>("/journal/prompts"),
  createJournalPrompt: (text: string, position?: number) =>
    request<JournalPrompt>(
      "POST",
      "/journal/prompts",
      position === undefined ? { text } : { text, position },
    ),
  updateJournalPrompt: (
    id: string,
    changes: { text?: string; position?: number },
  ) => request<JournalPrompt>("PATCH", `/journal/prompts/${id}`, changes),
  deleteJournalPrompt: (id: string) =>
    request<void>("DELETE", `/journal/prompts/${id}`),

  // mcp & oauth
  mcpConnections: () => get<McpConnectionsResponse>("/mcp/connections"),
  createMcpKey: (input: McpKeyCreateInput) =>
    request<McpKeyCreateResponse>("POST", "/mcp/keys", input),
  updateMcpConnection: (id: string, changes: McpConnectionPatchInput) =>
    request<McpConnection>("PATCH", `/mcp/connections/${id}`, changes),
  revokeMcpConnection: (id: string) =>
    request<void>("DELETE", `/mcp/connections/${id}`),
  oauthClient: (clientId: string, redirectUri: string) =>
    get<OAuthClientLookup>(
      `/oauth/client/${encodeURIComponent(clientId)}?redirect_uri=${encodeURIComponent(redirectUri)}`,
    ),
  oauthAuthorize: (input: OAuthAuthorizeInput) =>
    request<OAuthAuthorizeResponse>("POST", "/oauth/authorize", input),

  // bulk import (in the background: lib/import-run.ts)
  /**
   * Sends a file as the import [id]. The same id sent again is the same
   * import, never a second one. A server without background imports ignores
   * the id and answers only when everything is saved.
   */
  sendImport: (id: string, payload: ImportPayload) =>
    request<ImportState | ImportAnswer>(
      "POST",
      "/import",
      payload,
      IMPORT_WAIT_MS,
      { "X-Import-Id": id },
    ),
  importState: (id: string) => get<ImportState>(`/imports/${id}`),
  /** The account's newest import of the last 7 days, from any device. */
  currentImport: () => get<ImportState | null>("/imports/current"),
  /** What became of it: too late once it is being saved. */
  cancelImport: (id: string) =>
    request<ImportState>("POST", `/imports/${id}/cancel`),
};
