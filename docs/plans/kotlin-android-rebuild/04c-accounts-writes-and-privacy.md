# Kotlin Android & Wear OS Rebuild — 04c: Accounts, Guest Moves, the Write Gate and Lock Privacy

Step 4 of 12, third part · written 22 Dec 2026 on branch `docs/kotlin-gate-1-audit` · status: **draft**, answers Gate 1 findings C1–C4, H4, H6, H7 and H11 ([audit](gate-1-audit.md), [resolution](gate-1-resolution.md)); builds on [04](04-persistence-and-upgrade.md).

Whose data is on this phone, who may upload it, what happens when a guest's move into an account is cut short, how writes stay apart, and what widgets and the watch may show. Decisions: [ADR 0008](adr/0008-session-bound-to-its-account.md) (sessions and guest moves), [ADR 0009](adr/0009-write-gate.md) (write gate), [ADR 0010](adr/0010-upgrade-support-outlives-flutter.md) (upgrade support). Words follow [GLOSSARY.md](../../../GLOSSARY.md).

---

## 1. Sessions and Whose Data This Is

### 1.1 What is stored

| Where | Holds |
|---|---|
| `habits.db` `meta` | whose data this is: `server_url` + `user_id` (`user_email` only for installs from before Flutter 1.2.0, which have no `user_id`) |
| `KeystoreSessionStore`, entry `session` | one encrypted JSON value `StoredSession(server, userId, token, checked)`; the token is opaque text of any length |
| `KeystoreSessionStore`, entry `device_id` | this phone's own ID, separate: it outlives sign-outs, as in Flutter |

`server` is the normalized address (Flutter's `normalizeUrl`). `checked` is true once the server has confirmed the account for this token.

**A session is used only when `server` and `userId` equal `meta.server_url` and `meta.user_id`.** The check runs at every open, at every log-in, and inside the gate before each sync answer is applied (§4). Authenticated API functions take the `StoredSession` as a parameter and build the URL and the header from it; no base URL or token can be set anywhere else, and the HTTP client follows no redirects.

### 1.2 What each open does (`IdentityMatrixTest`: one case per row)

"Flutter's" is a token still in the plugin's store: Flutter was the last app to run on this phone, because Kotlin removes it after a verified move.

| `meta` identity | Kotlin's session | Flutter's token | Result |
|---|---|---|---|
| guest (`mode = guest`) | any | any | guest; both tokens are leftovers and are removed; no request is made |
| account A | A, checked | none | signed in as A |
| account A | A, not checked | none | signed in; sync starts after `GET /api/auth/me` confirms A |
| account A | none | readable | candidate: opens signed in, nothing is sent or received except `GET /api/auth/me` until it answers A; then it is saved as A's session and Flutter's entries are removed |
| account A | **B** or another server | none | B's session is dropped; signed out, every row kept |
| account A | A or B | readable | Flutter's token is tried first; answers A → it replaces Kotlin's. Refused, or not A → it is dropped and Kotlin's session is judged by the rows above |
| account A | any | not readable for now | Kotlin's session if it matches, else signed out with data kept; Flutter's entries stay for the next start ([04 §6.2](04-persistence-and-upgrade.md#62-the-move-fluttersessionmove-coresecurity)) |
| email only (no `user_id`) | — | readable | as "candidate", compared by email; the answer's ID is then stored |
| none, and no `guest_move` | any | any | signed out; tokens removed |
| any, with `guest_move = 1` | | | §2.3 decides first |

- **Offline** at the first start after the upgrade: the app opens as signed in with everything usable, and Settings shows *"Not synced yet."* as after any offline start. Only sync waits.
- **The answer names another account:** the token is dropped and the app shows *"You were signed out. Log in again to keep syncing."* No row was sent, received or deleted.
- **A plain `401` or `account_deleted`** counts only for a checked session. An unchecked candidate that gets either is dropped without a wipe: the answer may concern an account other than the one whose data is here.
- **The server address never changes by itself.** Another address is another log-in (§1.3 step 3), so a token can't follow the data to a server it wasn't made for.

### 1.3 Logging in and out

1. `POST /api/auth/login`; then compare with `meta` by server and `user_id` (Flutter's rule).
2. **Same account:** save the session (`commit()` true, read back equal), then one transaction refreshes email, name and `sign_in_emails`. Unsent changes stay.
3. **Another account or server:** the wipe rules of §3, then save the session, then one transaction writes the identity and `initial_sync = 1`.
4. **The session can't be saved** (`commit()` returns false, or the read-back differs): the log-in fails with *"Couldn't save your sign-in on this phone. Try again."*, the server session just made is logged out (best effort), and nothing else changes.
5. **Signing out:** the epoch rises (§4.4), the session entry is removed, then the wipe. A stop in between leaves account data without a session, which is "signed out, data kept"; the next open finds `meta.wipe_pending` (§3) and finishes.

---

## 2. A Guest's Move Into an Account

### 2.1 What Flutter leaves behind

`_startGuestMove` commits the prepared rows, `guest_move = 1` and no `mode`; the identity follows key by key; the token is written last. Between them Android may stop the app. During the first download Flutter also stores the account's rows page by page. So a real file can hold `guest_move = 1` with no identity, part of one, or all of one, and with or without the account's rows. The rows tell which is which: **every row of the guest's is `dirty = 1` until the first upload, and that upload can't start before `guest_move` is removed**; rows from the account arrive with `dirty = 0` and set `cursor`.

### 2.2 Kotlin's own order

1. Log in; `GuestLoginChoice` as in Flutter (GU-04, GU-05).
2. **Room check**, read-only, for every move, new accounts included ([03 §7.5](03-domain-core-spec.md#75-limits-by-operation)). A refusal changes nothing.
3. Save the session (§1.3 step 4 if it can't be).
4. **One transaction:** `prepareGuestMove`, `guest_move = 1`, `server_url`, `user_id`, `user_email`, `user_name`, `initial_sync = 1`, and `mode` and `guest_pending_email` removed.
5. The first round downloads, adopts the main journal and joins same-named Groups; the transaction that finishes this removes `guest_move` (Flutter's order).

Stopped after step 3, the phone is still a guest's, with a leftover session that §1.2 removes. Stopped after step 4, the move goes on at the next start.

### 2.3 Recovery: `guest_move = 1` and no usable session

Decided in `HabitStore.open`, before the snapshot, any log-in and any wipe.

| Found | Becomes | The person sees |
|---|---|---|
| no complete identity (`server_url`, `user_id` and `user_email` all present) | a guest again: `mode = guest`, `guest_move` and the partial identity removed, every record kept | their habits, as before the log-in |
| complete identity; no row with `dirty = 0`, no `cursor` | a guest again, with `guest_pending_email` = that email | their habits, and **Log in to finish** in Settings (GU-03) |
| complete identity; some of the account's rows arrived | signed out, tied to that account; nothing changed in the file | *"Log in to finish moving your phone's data."* with the email filled in. The same account goes on where it stopped |
| the same, but the person logs in to another account or starts without one | asks first (choice C14) | *"This phone still holds habits that haven't reached <email>. Log in to <email> to keep them, or delete them from this phone."* · **Log in to <email>** · **Delete from this phone** · **Cancel** |

- A Flutter token that can be read makes the session usable: §1.2 confirms it first, then the move goes on.
- **`account_deleted` during a move:** rows with `dirty = 0` (the account's) are deleted, rows with `dirty = 1` stay with `known = 0`, the phone becomes a guest's again, a main journal is made if none is left, and entries whose journal is gone move to it. Flutter wiped both.

### 2.4 Tests

`GuestMoveCrashTest` runs on the PC with files written by Flutter's own code (`flutter-diff`) and by Kotlin. It stops the process after each commit and each session write: before the login answer, after it, after the session save, after the preparation, after each `meta` write of Flutter's `_finishLogin`, after each downloaded page, after the adoption, after each uploaded chunk. It does so for a new account, an existing empty one and an existing full one, then reopens and checks that every guest record is on the phone or on the fake server, none twice, and that no wipe ran.

---

## 3. When Data May Be Deleted

`HabitStore.wipe(reason: WipeReason)` is the only way, and each reason is something the person confirmed or the server stated:

| `WipeReason` | Asked | Allowed only when |
|---|---|---|
| `DeleteGuestData` | yes (Flutter's sheet) | guest |
| `UseOnlyMyAccount` | yes, twice (GU-05) | guest, session saved |
| `LogOut` | the button itself, as Flutter; **asks when a guest move is unfinished**, with §2.3's sentence and *Log out anyway* | signed in |
| `AccountDeleted` | — | `account_deleted` answered a checked session that matches `meta` |
| `OtherAccount` | no, as Flutter; **yes when a guest move is unfinished** (§2.3) | the new login's ID or server differs |
| `StartWithoutAccount` | no, as Flutter; yes when a guest move is unfinished | signed out |

"Can't tell whose data this is" is never a reason. `meta.wipe_pending = <reason>` is written before the session is removed and disappears with the wipe's transaction, so a wipe that began is finished at the next open. The steps are in [04 §7](04-persistence-and-upgrade.md#7-wipe-and-account-switch).

---

## 4. The Write Gate

### 4.1 Shape

```kotlin
internal class WriteGate(private val db: HabitsDb, private val writer: CoroutineDispatcher) {
    suspend fun <T> turn(block: WriteTx.() -> T): T                    // one transaction + one publication
    suspend fun <T> exclusive(block: suspend ExclusiveTurn.() -> T): T  // open, upgrade, restore, wipe, account change
}
```

1. **`turn`** takes the lock, moves to `writer`, and under `NonCancellable` runs `BEGIN IMMEDIATE`, the block, `COMMIT`, then builds and publishes the next snapshot, then releases. The block is an ordinary lambda, so it can't suspend. An exception rolls back and publishes nothing.
2. **`exclusive`** holds the lock across several transactions (`tx { … }`) and suspending steps such as reading a file or waiting for the reader. It publishes once, at its end.
3. `WriteTx` and `ExclusiveTurn` are created only by the gate, and every write function of `HabitsDb` is a member of `WriteTx`. Code outside the gate has nothing to call.
4. **Inside a turn, no other lock is taken and nothing waits**, apart from the reader's in `exclusive`.

### 4.2 Order of locks

Gate, then reader. Long reads (backup, export, journal pages) take only the reader's `Mutex` and never the gate. A wipe or restore takes the gate, then the reader, so it waits for a running export and new ones wait for it.

### 4.3 What runs where

| Work | Gate | Outside |
|---|---|---|
| tick, edit, `meta` change | one `turn` | — |
| sync upload | `turn` to read the dirty rows; `turn` to apply the answer (acknowledgements, changes and cursor in one transaction, as Flutter) | the request |
| large sync answer, restore, import | one `turn` or `exclusive` for the copy | download, parsing and staging ([04b §3](04b-backup-export-import.md#3-the-backup-file)) |
| open, upgrade, session check, guest move, wipe | `exclusive` | `GET /api/auth/me` |
| `trimMemory()` | `turn` without a transaction: figures are dropped with the snapshot current | — |

### 4.4 The epoch

`epoch: Long` rises, inside the gate, at every sign-out, log-in, account change, wipe, restore and Replace all. A sync round remembers the epoch and the `StoredSession` it started with; each later turn of the round compares both and ends without writing when either differs. This is Flutter's `_generation`, checked where it can't race. A tick during a request changes no epoch: the row's `updated_at` decides, as in Flutter's `markUploaded`.

### 4.5 Tests

`WriteGateTest` (`:core:data`, virtual time, a real temporary `habits.db`): a hook at each step (lock taken, begun, each statement, committed, published) pauses or cancels there. 1,000 seeded orders of ticks, edits, sync rounds, restore, wipe, sign-out and trim. After each: the published snapshot equals a fresh load; the cursor and dirty flags match the fake server's log; no nested transaction was tried; no job still waits.

---

## 5. Lock Privacy (K6, C2)

### 5.1 The rule

Widgets and the watch show habits **only when all of these are known to be true**: the store is `Ready`; the phone is a guest's or signed in; and App Lock is off or `show_when_locked` is on. Everything else draws the hidden state: *"Habits Pen · Locked"* when App Lock is on, *"Open Habits Pen"* otherwise.

- `meta.show_when_locked` is the W-L switch: `on` or absent, off by default. It is not kept across a wipe, and turning App Lock off removes it, so the next lock starts hidden.
- **With App Lock on and the switch off, widgets stay hidden even while the app is open** (choice C15). A widget can't follow each unlock reliably, and would show habits for a while after the app locks again.
- `Privacy.of(state): Surface` (`Hidden(locked)` or `Visible(snapshot)`) is a pure function in `:core:data`, the only source for `:widget` and `:wearlink`, tested as a table of every state × lock × switch.

### 5.2 `meta` has two kinds of keys

`MetaKey` is an enum with `observable: Boolean`. **Observable** keys (`mode`, the account's four, theme, accent, motion, haptics, celebrations, `app_lock`, `show_when_locked`, folds, `last_journal_id`, `sign_in_emails`, `guest_pending_email`, `welcome_seen`) enter the `ChangeSet` when their value really changed, and a new snapshot is published. **Bookkeeping** keys (`cursor`, `database_id`, `fresh_start`, `initial_sync`, `guest_move`, `wipe_pending`, `vacuum_after_wipe`, `kotlin_upgraded`, `reminder_move`, `import_pending`) never do. A new key can't be added without choosing.

### 5.3 Hide first, show last

| Change | Order |
|---|---|
| App Lock on, switch off, sign-out, wipe | commit → publish → widgets and watch redrawn hidden → the screen says it is done |
| App Lock off, switch on, sign-in | commit → publish → redraw |

The redraw is awaited (up to 5 s) before the settings switch shows its new position; if Android doesn't confirm it, the switch still changes and a redraw is asked for again at the next process start. **Every process start redraws every widget once from `Opening`**, so a widget left from a stopped process turns hidden before it can turn visible. A tick from a widget or the watch asks `Privacy.of` again inside its turn and is refused when hidden.

### 5.4 Tests

`PrivacyTableTest` (every combination); `WidgetPrivacyTest` (Robolectric, no Activity: a visible widget turns hidden when the lock goes on, visible when the switch goes on, hidden during `Opening`, `CannotOpen` and signed out); `TickWhileHiddenTest`; `MetaKeyTest` (every key of [04 §3.1](04-persistence-and-upgrade.md#31-meta-keys) is in the enum once). On the A15: turn the lock on with the widget in view (G10).

---

## 6. Imports Into an Account: Three Outcomes

The server commits an import before its answer arrives, and each import file gets new IDs, so sending it again would add everything twice. `importData` therefore returns `Imported`, `Refused(reason)` or `Unknown`.

1. **Before sending:** the request is written to a private file and measured; above **16 MB** (the server's request limit) → *"This file is too big to import into an account."* The room check of [03 §7.5](03-domain-core-spec.md#75-limits-by-operation) runs. The ID of the newest row of **Recent activity** (`GET /api/auth/activity`) is stored in `meta.import_pending`.
2. **Sent once.** The request body is one-shot, so OkHttp can't repeat it.
3. An answer with a status is `Imported` or `Refused`. A `5xx` from the proxy, a timeout or a lost connection is `Unknown`.
4. **`Unknown` is looked up:** when the server answers again, a *Data imported* row newer than the stored ID means it went through; no such row, after a request that has certainly ended (60 s), means it didn't. Until then the app shows *"We're not sure the import went through. We'll check when you're back online."* and import stays off. If another device imported meanwhile the app can't tell them apart and says *"Check your habits before importing this file again."*
5. **`Imported`, then a failed sync:** *"Import complete. Your phone will catch up at the next sync."*

The app never sends an import again by itself. A guarantee against double imports would need the server to accept an import ID; none is added for `5.0.0` ([01 §1](01-charter-and-parity.md#1-charter) rule 3). `ImportOutcomeTest`: the answer lost right after the commit, before it, a `502`, a killed app, a success followed by a failed sync; the fake server counts imports.

---

## 7. Choices Told

| ID | Choice (object if you disagree) |
|---|---|
| **C13** | If the sign-in stored on the phone doesn't belong to the data on it, the app asks to log in again. Nothing is deleted and nothing is sent (§1.2). |
| **C14** | If moving a guest's habits into an account was cut short, the phone goes back to being a guest's, or asks to log in to finish. Before anything not yet uploaded would be deleted, it asks (§2.3). |
| **C15** | With App Lock on, widgets and the watch stay hidden even while the app is open, unless the switch is on. Turning App Lock off also turns the switch off (§5). |
| **C16** | If the connection drops during an import, the app says it isn't sure, checks by itself, and never sends the file twice (§6). |

No questions for the owner.
