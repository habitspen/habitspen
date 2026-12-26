# Stage E: Requests, Sync and Sessions

Written 25 Dec 2026. The split, the shared names and the slices are in [stage-e.md](stage-e.md). Sources: `data/api_client.dart`, `data/sync_service.dart`, `data/local_db.dart` (lines 1009 to 1510), `data/guest_merge.dart`, `app_controller.dart`; the server's side in [backend-data-and-sync.md](../../architecture/backend-data-and-sync.md) and `backend/app/routers/sync.py`.

---

## 1. Every Request

Address: `<server>/api<path>`. `<server>` is `normalizeUrl`'s: trimmed, every `/` at the end removed, then one `/api` at the end removed, then `https://` put in front if there is no `://`. An empty one: *"Enter the server address."* The first value is `https://web.habitspen.com`.

**Headers of every request:** `Accept: application/json`, `X-Habits-Client: android/<version>`; with a body `Content-Type: application/json`; for those marked 🔑 `Authorization: Bearer <token>` from the `StoredSession` passed in. No redirect is followed. Time allowed: **20 s**, for `/sync` and `/import` **60 s**, for `/auth/logout` **4 s**.

| Function | Request | Sent | Comes back | Used by |
|---|---|---|---|---|
| **AuthApi** `features` | `GET /auth/features` | — | `signup`, `email` | Log in |
| `logIn` | `POST /auth/login` | `email`, `password`, `device_name` = *"Android phone"*, `platform` = `android`, `device_id` (left out if empty) | `token`, `session_id`, `user {id, email, display_name, sign_in_emails, …}` | Log in |
| `logOut` 🔑 | `POST /auth/logout` | — | — | sign out, a cancelled choice |
| `signUp` | `POST /auth/signup` | `email`, `password`, `display_name`, for a guest `main_journal_id` | `202`, `detail` | Create account |
| `resend` | `POST /auth/verify/resend` | `email` | `detail` | Log in, *Check your email* |
| `forgot` | `POST /auth/password/forgot` | `email` | `detail` | Forgot password, *Resend code* |
| `checkCode` | `POST /auth/password/code` | `email`, `code` | `token` (a ticket for the next row, no session) | code boxes |
| `reset` | `POST /auth/password/reset` | `token`, `new_password` | — | new password |
| **AccountApi** `me` 🔑 | `GET /auth/me` | — | `user` | on returning to Settings › Account |
| `rename`, `signInEmails` 🔑 | `PATCH /auth/me` | `display_name` or `sign_in_emails` | `user` | Account, Privacy |
| `changePassword` 🔑 | `POST /auth/password` | `current_password`, `new_password` | — | Account |
| `changeEmail` 🔑 | `POST /auth/email` | `new_email`, `password` | `detail` | Account |
| `delete` 🔑 | `POST /auth/delete` | `password` | — | Account |
| `devices` 🔑 | `GET /auth/sessions` | — | list of `id`, `device_name`, `platform`, `last_used_at`, `current` | Privacy |
| `signOutDevice` 🔑 | `DELETE /auth/sessions/{id}` | — | — | Privacy |
| `signOutOthers` 🔑 | `POST /auth/sessions/revoke-others` | — | — | Privacy |
| `activity` 🔑 | `GET /auth/activity?offset=&limit=` | — | `items` (`id`, `at`, `kind`, `title`, `device`, `ip`, `current`), `more` | Privacy |
| **AiApi** `connections` 🔑 | `GET /mcp/connections` | — | `server_url`, `max_connections`, `connections` | AI & MCP |
| `createKey` 🔑 | `POST /mcp/keys` | `name`, `permissions` | `connection`, `secret` | AI & MCP |
| `setPermission` 🔑 | `PATCH /mcp/connections/{id}` | the one permission that changed | `connection` | AI & MCP |
| `revoke` 🔑 | `DELETE /mcp/connections/{id}` | — | — | AI & MCP |
| **SyncApi** `sync` 🔑 | `POST /sync` | `cursor`, `changes`, `today` | §4 | sync |
| `habits`, `routines`, `groups`, `journals`, `prompts` 🔑 | `GET /habits`, `/categories`, `/groups`, `/journals`, `/journal/prompts` | — | lists | the room check |
| `journalPage` 🔑 | `GET /journal?start=&end=&offset=&limit=` | — | `items`, `total`, `has_more` | the room check |
| **ImportApi** `import` 🔑 | `POST /import` | `mode` and the eight lists | — | import into an account |

- **Exact shapes:** the `fromJson` and `toJson` of `core/models.dart` and `data/api_client.dart`. Unknown fields are ignored; a missing one takes the default named there (`permissions`: writing habits and logging allowed, the other three not; see `McpPermissions.fromJson`).
- **Reading:** `WireJson`, that is `Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }`, streamed on `io`.
- **Where *Comes back* says `detail`,** the function returns that sentence, or *"Done."* without one.
- **May be missing on older servers:** `groups` in `changes` and `rejected`. It counts as empty.

---

## 2. When a Request Fails

One table, `FailureMap`; the words are today's. *Where the server sends a `detail`*, that text is shown. A `detail` that is a list becomes its `msg` texts joined by *"; "*.

| What happened | `ApiFailure` | `Problem.message` |
|---|---|---|
| no connection, name not found, connection cut | `Offline` | *"Can't reach the server. Check your connection."* |
| the time ran out | `Timeout` (counts as offline) | *"The server took too long to answer."* |
| no secure connection | `Offline` | *"Couldn't make a secure connection to the server."* |
| `http://` where only `https://` is allowed | `NotHttps` | *"Use a server address that starts with https://."* |
| an address that isn't one | `BadAddress`, new beside ADR 0003's list | *"That server address doesn't look right."* |
| `401` | `Unauthorized(accountDeleted)` | the `detail` |
| `426`, or code `app_outdated` | `UpdateRequired` | the `detail` |
| `429` | `RateLimited(retryAfter)` from `Retry-After` in seconds | the `detail`, else *"Too many requests. Wait a moment and try again."* |
| `413` | `Refused` | *"That request is too large."* |
| `404` without a `detail` of the server, a log-in without `token` | `Refused`, `BadReply` | *"This address doesn't look like a Habits Pen server."* |
| other `4xx` | `Refused(status, code, detail)` | the `detail`, else *"Something went wrong (N)."* |
| `5xx` | `Server(status)` | *"The server had a problem. Try again."* |
| an answer that can't be read | `BadReply` | *"This address doesn't look like a Habits Pen server."* |

**Codes the app looks at:** `account_deleted`, `email_unverified`, `email_taken`, `weak_password`, `code_wrong`, `link_gone`, `app_outdated`. Every other code only carries its text. The order in which Flutter decides is in `_send` and `_failure` of `api_client.dart`; where this table and that code differ, the code wins and the table is corrected. **The server's `detail` wins for every status,** `413` and `5xx` too; the sentences above stand in when there is none.

**A `401` is only the end of a session on 🔑 requests.** On `logIn` it is a wrong password. A wrong password on `changePassword`, `changeEmail` and `delete` is a `400`, so `Refused`, never the end of the session; `AccountActionsTest` holds that.

---

## 3. When It Syncs (SY-02)

`SyncEngine` in `:core:data`, one coroutine for the whole process. It runs in `HabitStore`'s own scope, which ends with the store, and makes none of its own.

| Starts a round | Detail |
|---|---|
| logged in, and at every start of the app while signed in | at once |
| a change on the phone | 0.8 s after the **last** one |
| while the app is open | every 60 s |
| the app comes back to the front | at once, together with `reminders.refresh()` |
| **Sync now** | at once |

- **Only while the app is open.** `appLeft()` ends the 60 seconds; a change made just before still goes out after its 0.8 s if Android lets it. Nothing wakes the app for a sync (K10).
- **One at a time.** Asked for during a round: one more afterwards, 0.8 s later, and only if this one succeeded.
- **After a `429`** nothing goes out before the time the server gave (30 s if it gave none); then a round starts by itself. Meanwhile **Sync now** answers *"The server asked to wait. Syncing again in 40 seconds."* (`_inWords`: *"1 second"*, *"40 seconds"*, *"1 minute"*, *"3 minutes"*, rounded up).
- **After a `426`:** `updateRequired`; no timer, no round after changes. The phone goes on offline. **Sync now** and the next start of the app try again; a success brings the timer back.
- **Every other failure** is shown and tried again at the next occasion. `offline` is true for `Offline` and `Timeout`. Something unforeseen: *"Sync failed unexpectedly."*, and nothing in the log.
- **Signed out or a guest: no engine runs,** and no `StoredSession` exists to ask with.

---

## 4. One Round

A round remembers `epoch` and `StoredSession` ([04c §4.4](04c-accounts-writes-and-privacy.md#44-the-epoch)). **Each gate turn below compares both first and ends the round without writing when one differs.** The network is never inside the gate.

0. `guest_move` is set → §7 first.
1. **Read** what waits (`dirty = 1`) on the reader connection, one chunk at a time, so that 100,000 rows never stand in memory together. `UploadChunks` cuts: tables in the order Routines (`categories`), Groups, habits, entries, day notes, journals, prompts, journal entries; at most **500 rows** and **512 KB** a chunk; one row bigger than that goes alone. A row with `known > 0` carries `"known": true`. Habits over 60 parts are shortened or held back here ([03b §2.3](03b-domain-rules-spec.md#23-schedules-normalize-change-shorten)). Rows held back for room (§6) are left out.
2. **Request:** `cursor` (0 if none), the next chunk, or an empty one when all are sent, `today` in the phone's time zone.
3. **The answer** `{database {id, after_restore}, restart, rejected[], changes {…}, cursor, more}`:
   1. `database.id` differs from `database_id` → **the server's data was exchanged** (§5), start again at 1. Twice in one round: failed.
   2. `restart = "purged"` → **away too long** (§5), start again at 1. Twice: failed.
   3. otherwise **one turn, all of it or nothing:**
      - `markUploaded`: each row that was sent gets `dirty = 0, known = 1`, **only if its `updated_at` is still what was sent**. A tick during the request stays dirty;
      - each of `rejected`: §6;
      - each row of `changes`: taken if the phone has none, or its own is clean, or the server's `updated_at` is equal or newer. Stored with `dirty = 0, known = 1`;
      - `cursor`;
      - the last page of a fresh start: rows with `known = 2, dirty = 0` are deleted, `fresh_start` removed.
4. Again from 2 until all chunks are sent **and** `more` is not true. After **400** requests the round stops and counts as done; the next one goes on.
5. **Turn:** `initial_sync` removed. `lastSyncedAt` = now, `problem` = null.

**Nothing new → nothing published.** Confirmations and `cursor` are bookkeeping ([04 §8.2](04-persistence-and-upgrade.md#82-what-a-write-changes-changeset-and-how-the-next-snapshot-is-made)); they change `sync.pendingChanges`, a `Flow` of its own, but no screen's list (`QuietRoundTest`, from `test/quiet_sync_test.dart`).

**A page of the first download is one turn:** at most 1,000 rows. On the A01 no turn may hold the gate longer than 200 ms, so that a tick stays instant; so every page is applied in parts of 250 rows, one transaction each, and `cursor` moves only with the last. A stop in between loads the page again, which changes nothing. *Publishing* during `firstDownload` happens at most once a second.

---

## 5. The Special Answers (SY-04, AC-07)

| Answer | On the phone |
|---|---|
| another `database.id`, `after_restore = "discard"` | clean rows are deleted, the rest gets `known = 0`: only what was never sent is kept |
| another `database.id`, anything else | every row gets `dirty = 1, known = 0`: the phone sends all it has |
| both | `database_id` stored, `cursor` and `fresh_start` removed, in the same turn |
| `restart = "purged"` | clean rows get `known = 2`, `cursor` removed, `fresh_start = 1`. All is downloaded again, and what doesn't come back was deleted elsewhere |
| `401` | in a job of its own, because it ends the engine: the engine stops, the session is removed, reminders and lock go quiet, **every row stays**; Log in shows *"You were signed out. Log in again to keep syncing."* |
| `401 account_deleted` | the same, then `wipe(AccountDeleted)`; *"This account was deleted, so its data was removed from this phone."* During a guest's move the guest's rows stay ([04c §2.3](04c-accounts-writes-and-privacy.md#23-recovery-guest_move--1-and-no-usable-session)) |

The first sync of an account has no `database_id` either. It takes the second row of this table, which on an empty phone does nothing, and starts again at 1: **two requests before the first page**, as today.

---

## 6. Refused Rows (SY-03, C17)

`rejected` holds `table`, `index` (in the chunk that was sent), `reason`, `message`, `server` (the server's copy, or null).

- **A row that was changed again since it was sent** is left alone.
- `server` given → it replaces the phone's. With no server copy the row goes unless it is held for space or has an ID collision.
- **A copy with an ID already taken** — `not_found` for a new, live record with its own ID, no server copy. Give the local record a new ID and change all references in one transaction, including logs, journal links, group membership and Routine lists. Children accepted without their links get newer timestamps and go up again. Retry from the first unsent row. If the server refuses even the fresh ID the round stops with the data still on the phone. Known rows, deletion markers and `purged` keep their usual rules.
- **`reason = "quota"`** → the row is kept as [03 §7.5](03-domain-core-spec.md#75-limits-by-operation) says, with what depends on it. Which rows are held back is known in memory only, row by row; a restart tries them again. A deletion on the server's side that makes room lets them go up in the same round.
- **A deletion says which kind of habit it was:** the server refuses a kind that changes, for a deleted habit too. Found by the live test.
- **Told or not:** a deletion refused with `purged` is not told, for it is what the person wanted. Other refusals count unless a copy or its links are retried.
- `refused`: *"N change(s) couldn't be saved on the server: <the first message>."* It stays until dismissed, or until **Sync now** ends without a new one.

---

## 7. A Guest's Move

The order, the crash points and C14 are in [04c §2](04c-accounts-writes-and-privacy.md#2-a-guests-move-into-an-account). What is added here is what each step does.

**Which way a guest's log-in goes** (`login` in `app_controller.dart`):

| The phone | Answer of `logIn` |
|---|---|
| `guest_pending_email` is the address, capitals and spaces aside, **and** `server_url` matches the normalized sign-up server | room check, then the move: `Moving` |
| holds nothing (`GuestPhoneData.isEmpty`; an empty main journal doesn't count) | wiped, `LoggedIn` |
| anything else | `Choose`: the server session exists, the phone is still the guest's, nothing is stored |

**`GuestChoice`** holds server, session, email and the summary *"12 habits, 3 routines and 40 journal entries"* (`GuestPhoneData.summary`, word for word). It lives in the ViewModel's memory only and is never saved: if Android closes the app, the phone is still a guest's, and the server session is an unused device in the list. `cancelGuestLogIn` logs it out, best effort.

**The room check** (`guestDataDoesNotFit`), in this order, reading only: habits 1,024 · active habits 512 · routines 128 · groups 128 (one with a name the account has doesn't count) · journals 32 (the phone's main one only if the account has none) · prompts 100 · journal entries 50,000 in all · 128 on each day, pages of 200. First that doesn't fit: *"Your account has room for N more habits; this phone has M. Nothing was moved."*; for a day the sentence with the date in `guest_merge.dart`. Added by [03 §7.5](03-domain-core-spec.md#75-limits-by-operation): 365,000 logged days, and each habit's schedule.

**`prepareGuestMove(now)`:** deleted rows go; every row gets `dirty = 1, known = 0`; the main journal's `updated_at` becomes `max(itself + 1, now)`; `cursor`, `database_id`, `fresh_start` removed.

**The first round downloads before it sends.** Requests with an empty chunk. The first answer brings `database_id`; it is stored, `cursor` removed, and the request is sent once more. Pages are applied as in §4 with one difference:

- **a day with a note on both sides keeps both** (`joinRemoteDayNote`): the account's text, an empty line, the phone's; cut at 5,000 characters, counted as whole characters; `updated_at = max(server's + 1, now)`, `dirty = 1, known = 1`. Not if one is empty or deleted, or the account's already contains the phone's.

With the last page, in one turn: `adoptAccountMainJournal` (another main journal in the account: the phone's entries move there, the phone's own main journal is deleted), `joinSameNamedGroups` (capitals and outer spaces aside), `guest_move` removed. Then the normal round sends everything.

**A lost answer always retries the same IDs.** Only an explicit collision (§6) changes a copy's ID. The new ID is on disk before retrying. Restoring a guest backup by itself leaves all IDs alone.

The server and pending address are stored together on guest sign-up. If the server is unknown or different, logging in with data on the phone asks first (§7, GU-05).

---

## 8. The Live Test

There are 16 Kapp tests. The extra GuestLiveTest saves a backup in one account and moves it through a guest into a second account, checking both exports and a restart.

`scripts/test_live_sync.py` starts the real server on a free port with a throwaway database and makes the account `live-test@example.com`. Today it then runs `flutter test test/sync_live_test.dart`.

**Added by E2:**

| Option | Does |
|---|---|
| `--kotlin` | runs `./gradlew :core:data:liveSyncTest` in place of Flutter. The same six values go in as environment variables, so that Gradle prints and stores none of them: `HABITS_TEST_API`, `_EMAIL`, `_PASSWORD`, `_PYTHON`, `_SCRIPT`, `_DATABASE` |
| `--kotlin --record` | also writes the server's answers for `ShapesTest`, with IDs and times as they came |
| `--serve` | starts the server, prints port, email and password, and waits for Ctrl+C |

- `liveSyncTest` is a `Test` task of its own over the classes named `*LiveTest`; `test` and `check` leave them out, so `check` needs neither Docker nor Python. The one that moves the server 91 days ahead runs last.
- **The 15 tests of `sync_live_test.dart`** are carried over by name, each against `HabitStore` with a temporary `habits.db`: two phones are two stores. They call the script's `--simulate` for a restore (`resend`, `discard`), housekeeping, a scan of the database, an emailed token and more, as the Dart file does. The one about an older app that leaves fields out belongs to the old app and becomes *"an answer with fields left out wipes nothing"*.
- **In the pipeline** it doesn't run yet: the server's jobs would have to install Android tools. BUILD chat 1 runs it by hand after E2 and E3, CHECK + FIX again; Stage F gives it a job of its own ([stage-f-release.md §7](stage-f-release.md#7-the-pipeline)).
- Docker must be running. laptopB: [two-laptops.md §8](two-laptops.md#8-setting-up-laptopb).
