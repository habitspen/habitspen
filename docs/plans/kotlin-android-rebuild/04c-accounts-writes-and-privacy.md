# Kotlin Android Rebuild — 04c: Accounts, Guest Moves, the Write Gate and Imports

Written 22 Dec 2026 · status: **ready to build**, answers Gate 1 findings C1–C4, H4, H6 and H7 ([audit](gate-1-audit.md), [resolution](gate-1-resolution.md)), shortened the same day for owner decision K11 (start fresh, [ADR 0014](adr/0014-start-fresh.md)); builds on [04](04-persistence-and-upgrade.md). The write gate (§4), the `meta` keys (§5) and the wipe (§3) are built in Stage A, the rest in Stage E ([README](README.md)).

Whose data is on this phone, who may upload it, what happens when a guest's move into an account is cut short, how writes stay apart, and what an import into an account may claim. Decisions: [ADR 0008](adr/0008-session-bound-to-its-account.md) (sessions and guest moves), [ADR 0009](adr/0009-write-gate.md) (write gate). Words follow [GLOSSARY.md](../../../GLOSSARY.md).

---

## 1. Sessions and Whose Data This Is

### 1.1 What is stored

| Where | Holds |
|---|---|
| `habits.db` `meta` | whose data this is: `server_url` + `user_id` |
| `KeystoreSessionStore`, entry `session` | one encrypted JSON value `StoredSession(server, userId, token)`; the token is opaque text of any length |
| `KeystoreSessionStore`, entry `device_id` | this phone's own ID, separate: it outlives sign-outs, as in Flutter |

`server` is the normalized address (Flutter's `normalizeUrl`). The server's answer to a log-in names the account, so a stored session always knows whose it is.

**A session is used only when `server` and `userId` equal `meta.server_url` and `meta.user_id`.** The check runs at every open, at every log-in, and inside the gate before each sync answer is applied (§4). Authenticated API functions take the `StoredSession` as a parameter and build the URL and the header from it; no base URL or token can be set anywhere else, and the HTTP client follows no redirects.

### 1.2 What each open does (`IdentityMatrixTest`: one case per row)

| `meta` identity | Stored session | Result |
|---|---|---|
| guest (`mode = guest`) | any | guest; a leftover session is removed; no request is made |
| account A | A, same server | signed in as A |
| account A | none, or not readable for now | signed out, every row kept ([04 §6](04-persistence-and-upgrade.md#6-where-the-sign-in-is-kept-keystoresessionstore--sessionstore)) |
| account A | **B**, or another server | that session is dropped; signed out, every row kept |
| none, and no `guest_move` | any | signed out; the session is removed |
| any, with `guest_move = 1` and no usable session | | §2.3 decides first |

- **When it doesn't match,** the app shows *"You were signed out. Log in again to keep syncing."* No row was sent, received or deleted (choice C13).
- **The server address never changes by itself.** Another address is another log-in (§1.3 step 3), so a token can't follow the data to a server it wasn't made for.

### 1.3 Logging in and out

1. `POST /api/auth/login`; then compare with `meta` by server and `user_id` (Flutter's rule).
2. **Same account:** save the session (`commit()` true, read back equal), then one transaction refreshes email, name and `sign_in_emails`. Unsent changes stay.
3. **Another account or server:** the wipe rules of §3, then save the session, then one transaction writes the identity and `initial_sync = 1`.
4. **The session can't be saved** (`commit()` returns false, or the read-back differs): the log-in fails with *"Couldn't save your sign-in on this phone. Try again."*, the server session just made is logged out (best effort), and nothing else changes.
5. **Signing out:** the epoch rises (§4.4), the session entry is removed, then the wipe. A stop in between leaves account data without a session, which is "signed out, data kept"; the next open finds `meta.wipe_pending` (§3) and finishes.

---

## 2. A Guest's Move Into an Account

### 2.1 Why the order matters

Moving a guest's habits into an account changes two places: the stored sign-in and the database. Android can stop the app between any two steps, and the guest's records may be the only copy. So the order below is fixed, and each stopping point has one way on. **Every row of the guest's is `dirty = 1` until its upload, and that can't start before `guest_move` is removed**; rows from the account arrive with `dirty = 0`.

### 2.2 The order

1. Log in; `GuestLoginChoice` as in Flutter (GU-04, GU-05).
2. **Room check**, read-only, for every move, new accounts included ([03 §7.5](03-domain-core-spec.md#75-limits-by-operation)). A refusal changes nothing.
3. Save the session (§1.3 step 4 if it can't be).
4. **One transaction:** `prepareGuestMove`, `guest_move = 1`, `server_url`, `user_id`, `user_email`, `user_name`, `initial_sync = 1`, and `mode` and `guest_pending_email` removed.
5. The first round downloads, adopts the main journal and joins same-named Groups; the transaction that finishes this removes `guest_move` (Flutter's order).

Stopped after step 3, the phone is still a guest's, with a leftover session that §1.2 removes. Stopped after step 4, the move goes on at the next start.

### 2.3 Recovery: `guest_move = 1` and no usable session

Decided in `HabitStore.open`, before the snapshot, any log-in and any wipe. Step 4 writes the whole identity with `guest_move`, so it is always known which account the move was for.

| What happens | The person sees |
|---|---|
| signed out, tied to that account; nothing changed in the file | *"Log in to finish moving your phone's data."* with the email filled in. The same account goes on where it stopped |
| the person logs in to another account, or starts without one | asks first (choice C14): *"This phone still holds habits that haven't reached <email>. Log in to <email> to keep them, or delete them from this phone."* · **Log in to <email>** · **Delete from this phone** · **Cancel** |

- **`account_deleted` during a move:** rows with `dirty = 0` (the account's) are deleted, rows with `dirty = 1` stay with `known = 0`, the phone becomes a guest's again, a main journal is made if none is left, and entries whose journal is gone move to it. Flutter wiped both.

### 2.4 Tests

`GuestMoveCrashTest` runs on the PC. It stops the process after each commit and each session write: before the login answer, after it, after the session save, after the preparation, after each downloaded page, after the adoption, after each uploaded chunk. It does so for a new account, an existing empty one and an existing full one, then reopens and checks that every guest record is on the phone or on the fake server, none twice, and that no wipe ran.

---

## 3. When Data May Be Deleted

`HabitStore.wipe(reason: WipeReason)` is the only way, and each reason is something the person confirmed or the server stated:

| `WipeReason` | Asked | Allowed only when |
|---|---|---|
| `DeleteGuestData` | yes (Flutter's sheet) | guest |
| `UseOnlyMyAccount` | yes, twice (GU-05) | guest, session saved |
| `LogOut` | the button itself, as Flutter; **asks when a guest move is unfinished**, with §2.3's sentence and *Log out anyway* | signed in |
| `AccountDeleted` | — | `account_deleted` answered a session that matches `meta` |
| `OtherAccount` | no, as Flutter; **yes when a guest move is unfinished** (§2.3) | the new login's ID or server differs |
| `StartWithoutAccount` | no, as Flutter; yes when a guest move is unfinished | signed out |

"Can't tell whose data this is" is never a reason. `meta.wipe_pending = <reason>` is written before the session is removed and disappears with the wipe's transaction, so a wipe that began is finished at the next open. The steps are in [04 §7](04-persistence-and-upgrade.md#7-wipe-and-account-switch).

---

## 4. The Write Gate

### 4.1 Shape

```kotlin
public class WriteGate(                                                 // :core:database (ADR 0009); made and used only by HabitStore
    private val db: HabitsDb,
    private val writer: CoroutineDispatcher,
    private val prepare: SnapshotReads.(ChangeSet) -> (() -> Unit)?,    // :core:data's part: the next snapshot; null: nothing to publish
) {
    public suspend fun <T> turn(block: WriteTx.() -> T): T                     // one transaction + one publication
    public suspend fun <T> exclusive(block: suspend ExclusiveTurn.() -> T): T  // open, restore, wipe, account change
}
```

The gate and all SQL are in `:core:database`; what a snapshot is stays in `:core:data`, which hands the gate its `prepare` function.

1. **`turn`** takes the lock, moves to `writer`, and under `NonCancellable` runs `BEGIN IMMEDIATE`, the block, `prepare` (reads what changed, on the same connection, and builds the next snapshot), `COMMIT`, then publishes what `prepare` built, then releases. Neither lambda can suspend. An exception before `COMMIT` has succeeded rolls back and publishes nothing; publishing itself only sets a value. So the file and the snapshot can't end up different.
2. **`exclusive`** holds the lock across several transactions (`tx { … }`) and suspending steps such as reading a file or waiting for the reader. It publishes once, at its end: `prepare` runs in one read transaction; if that fails, the store becomes `CannotOpen` and the file keeps everything.
3. `WriteTx` and `ExclusiveTurn` are created only by the gate, and every write function is reached through `WriteTx`, one small object per table (`habits.put(…)`, `entries.put(…)`, `meta.set(…)`), so no class passes the function limit of [02b §6](02b-coding-standards-and-slop-ban.md#6-detekt-thresholds). Code outside the gate has nothing to call.
4. **Inside a turn, no other lock is taken and nothing waits**, apart from the reader's in `exclusive`.

### 4.2 Order of locks

Gate, then reader. Long reads (backup, export, journal pages) take only the reader's `Mutex` and never the gate. A wipe or restore takes the gate, then the reader, so it waits for a running export and new ones wait for it.

### 4.3 What runs where

| Work | Gate | Outside |
|---|---|---|
| tick, edit, `meta` change | one `turn` | — |
| sync upload | `turn` to read the dirty rows; `turn` to apply the answer (acknowledgements, changes and cursor in one transaction, as Flutter) | the request |
| large sync answer, restore, import | one `turn` or `exclusive` for the copy | download, parsing and staging ([04b §3](04b-backup-export-import.md#3-the-backup-file)) |
| open, session check, guest move, wipe | `exclusive` | the log-in request |
| `trimMemory()` | `turn` without a transaction: figures are dropped with the snapshot current | — |

### 4.4 The epoch

`epoch: Long` rises, inside the gate, at every sign-out, log-in, account change, wipe, restore and Replace all. A sync round remembers the epoch and the `StoredSession` it started with; each later turn of the round compares both and ends without writing when either differs. This is Flutter's `_generation`, checked where it can't race. A tick during a request changes no epoch: the row's `updated_at` decides, as in Flutter's `markUploaded`.

### 4.5 Tests

`GateStepsTest` (`:core:database`): a hook at each step (lock taken, begun, each statement, prepared, committed, published) throws or cancels there; the file and what was published always agree. `WriteGateTest` (`:core:data`, virtual time, a real temporary `habits.db`): 1,000 seeded orders of ticks, edits, sync rounds, restore, wipe, sign-out and trim; Stage A has ticks, added habits, incoming rows as a sync will apply them, wipe and trim, Stage C adds restore, Stage E the real sync and sign-out. After each: the published snapshot equals a fresh load; the cursor and dirty flags match the fake server's log; no nested transaction was tried; no job still waits.

---

## 5. Two Kinds of `meta` Keys

`MetaKey` is an enum with `observable: Boolean`. **Observable** keys (`mode`, the account's four, theme, accent, motion, haptics, celebrations, `app_lock`, folds, `last_journal_id`, `sign_in_emails`, `guest_pending_email`, `welcome_seen`) enter the `ChangeSet` when their value really changed, and a new snapshot is published, so turning App Lock on is never missed by a screen. **Bookkeeping** keys (`cursor`, `database_id`, `fresh_start`, `initial_sync`, `guest_move`, `wipe_pending`, `vacuum_after_wipe`) never do. A new key can't be added without choosing. `MetaKeyTest`: every key of [04 §3.1](04-persistence-and-upgrade.md#31-meta-keys) is in the enum once.

What widgets and the watch may show while the app is locked is in [after-the-first-version.md](after-the-first-version.md) (K6 and K10).

---

## 6. Imports Into an Account: Three Outcomes

The server commits an import before its answer arrives, and each import file gets new IDs, so sending it again would add everything twice. `importData` therefore returns `Imported`, `Refused(reason)` or `Unknown`.

1. **Before sending:** the request is written to a private file and measured; above **16 MB** (the server's request limit) → *"This file is too big to import into an account."* The room check of [03 §7.5](03-domain-core-spec.md#75-limits-by-operation) runs.
2. **Sent once.** The request body is one-shot, so OkHttp can't repeat it, and the app never sends an import again by itself.
3. An answer with a status is `Imported` or `Refused`. A `5xx` from the proxy, a timeout or a connection lost after sending began is `Unknown`. When no connection was ever made, nothing was sent: `Refused`.
4. **`Unknown`:** the app syncs, which brings down whatever did arrive, closes the import sheet and says *"We're not sure the import went through. Once your phone has synced, check your habits before importing this file again."* Flutter `4.1.0+42` shows *"Can't reach the server. Check your connection."* with the Import button still there, so a second tap can add every habit twice.
5. **`Imported`, then a failed sync:** *"Import complete. Your phone will catch up at the next sync."*

Nothing else is new: no import is remembered or blocked, and nothing is looked up. Finding out by itself whether the file arrived is on hold ([after-the-first-version.md](after-the-first-version.md)). A guarantee against double imports would need the server to accept an import ID; none is added for `5.0.0` ([01 §1](01-charter-and-parity.md#1-charter) rule 3). `ImportOutcomeTest`: no connection at all, the answer lost right after the commit, before it, a `502`, a success followed by a failed sync; the fake server counts imports.

---

## 7. Choices Told

| ID | Choice (object if you disagree) |
|---|---|
| **C13** | If the sign-in stored on the phone doesn't belong to the data on it, the app asks to log in again. Nothing is deleted and nothing is sent (§1.2). |
| **C14** | If moving a guest's habits into an account was cut short, the phone goes back to being a guest's, or asks to log in to finish. Before anything not yet uploaded would be deleted, it asks (§2.3). |
| **C15** | On hold with widgets and the watch (K10, [after-the-first-version.md](after-the-first-version.md)). |
| **C16** (simplified 22 Dec 2026, K10) | If the connection drops during an import into an account, the app doesn't claim it failed. It says it isn't sure and asks the person to look at their habits before importing the file again (§6). |

No questions for the owner.
