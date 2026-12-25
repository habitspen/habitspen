# Kotlin Android Rebuild — 04: Local Database and Memory

Written 21 Dec 2026 · status: **ready to build**, rewritten 22 Dec 2026 for owner decision K11 (start fresh, [ADR 0014](adr/0014-start-fresh.md)) after the [Gate 1 audit](gate-1-resolution.md); builds on [02](02-system-architecture.md), [03](03-domain-core-spec.md) and [03b](03b-domain-rules-spec.md).

How the Kotlin app keeps data on the phone: its own `habits.db`, where the sign-in is stored, what a wipe removes, and the in-memory copy that makes a tick cheap. Backup files, CSV export and imports are in [04b](04b-backup-export-import.md); accounts, guest moves and the write gate in [04c](04c-accounts-writes-and-privacy.md). The SQL is Flutter's, ported; why not Room: [ADR 0007](adr/0007-sql-ported-from-flutter.md) and [ADR 0014](adr/0014-start-fresh.md) rule 4. The file keeps its old name so that links go on working. Words follow [GLOSSARY.md](../../../GLOSSARY.md).

---

## 1. Decisions in Brief

1. **An own file.** The app makes its own `habits.db` and takes nothing over from the Flutter app (K11). The tables, columns and stored forms are Flutter's version 9, so its SQL can be ported and the two apps compared.
2. **An existing file is never replaced by an empty one.** If `habits.db` can't be opened, the app says so and leaves it alone (§5).
3. **The sign-in is encrypted with a key held by the Android Keystore**, apart from the database (§6).
4. **A tick changes one habit's figures, not the app's.** The store knows exactly what each write changed, patches the snapshot like `repository.dart`'s `_entryChanged`, and publishes nothing when nothing changed (§8).
5. **Memory pressure drops figures, never data** (§9).

---

## 2. The File and Its Connections

| Item | Value |
|---|---|
| Path | `context.getDatabasePath("habits.db")`, handed to `:core:database` by `AppGraph` |
| Engine | `androidx.sqlite:sqlite-bundled` `BundledSQLiteDriver` on Android and on the PC, so tests run the phone's engine |
| Open flags | existing file: `SQLITE_OPEN_READWRITE` only, so a file that vanishes is never silently recreated; no file: `READWRITE \| CREATE` |
| `journal_mode` | `WAL`, set on every open; an answer other than `wal` is `CannotOpen(Io)` |
| `synchronous` | `NORMAL` on every connection |
| `foreign_keys` | `OFF`, set explicitly. No table declares a foreign key; links (entry → habit, journal entry → journal) are kept by the store, as Flutter does (deleting a habit marks its entries deleted) |
| `busy_timeout` | 5000 ms |
| `user_version` | 1 (`LATEST`); later versions add steps (§5.2) |
| Connections | **writer**: every write, every snapshot load, on the `writer` dispatcher, only while the write gate is held ([04c §4](04c-accounts-writes-and-privacy.md#4-the-write-gate)). **reader**: `SQLITE_OPEN_READONLY`, opened after the open finished, used on `io` behind a `Mutex` for long reads (backup, export, journal pages, day notes), each inside one `BEGIN … COMMIT` so a backup is one moment in time. **Only the writer ever writes or checkpoints,** and on closing the reader goes first: the bundled SQLite 3.50.1 has the [WAL-reset bug](https://sqlite.org/wal.html#walresetbug), which can damage a file when two connections do either at the same instant |
| Transactions | writer: `BEGIN IMMEDIATE` (takes the write lock first, so it never waits half-way); reader: `BEGIN` |
| Statements | every SQL text is a `const val` in its table's `*Sql` object, one file per table ([ADR 0013](adr/0013-fewer-modules-cohesive-classes.md); HP14); each connection prepares a statement once and reuses it (`reset()`, `clearBindings()`), so a tick runs one prepared upsert |

`HabitsDb` (`:core:database`) owns both connections and offers typed functions only: no SQL, cursor or `SQLiteStatement` leaves the module (HP10, [02b §4](02b-coding-standards-and-slop-ban.md#4-project-lint-checks-toolinglint-rules)).

**Failures are classified by checks, not by parsing error text.** After any exception while opening or writing: (1) the first 16 bytes aren't `SQLite format 3\0` → `Corrupt`; (2) free space in the file's folder (`freeBytes()`, a constructor lambda so tests can shrink it) is below max(4 MB, the file's size) → `StorageFull`; (3) a fresh read-only connection answers `PRAGMA quick_check(1)` with anything but `ok` → `Corrupt`; (4) otherwise `Io`. At open the result is `CannotOpen(problem)` (§5.3); during a write the transaction has rolled back, the snapshot is unchanged and the write returns `WriteResult.Failed(problem)`.

---

## 3. The Schema

The tables of Flutter `4.1.0`'s database (version 9 there), made in one step. `NN` = `NOT NULL`; `= x` = default. Every key column is `NOT NULL`, which Flutter's weren't; apart from that and the order of the columns, nothing differs.

| Table (holds) | Columns | Key |
|---|---|---|
| `categories` (Routines) | `id TEXT NN`, `name TEXT NN`, `color TEXT NN`, `position INTEGER NN`, `start_time TEXT`, `end_time TEXT`, `icon TEXT NN = ''`, `weekdays INTEGER NN = 127`, `sound TEXT NN = 'chime'`, `vibration TEXT NN = 'pulse'` + sync columns | `id` |
| `groups` | `id TEXT NN`, `name TEXT NN`, `position INTEGER NN = 0` + sync columns | `id` |
| `habits` | `id TEXT NN`, `category_id TEXT`, `category_ids TEXT NN = '[]'`, `group_id TEXT`, `name TEXT NN`, `description TEXT NN`, `kind TEXT NN`, `weight INTEGER NN`, `schedule TEXT NN`, `reminder_time TEXT`, `color TEXT NN`, `icon TEXT NN = ''`, `tile_size TEXT NN = 'compact'`, `position INTEGER NN`, `start_date TEXT NN`, `archived_on TEXT` + sync columns | `id` |
| `entries` (logged values) | `habit_id TEXT NN`, `day TEXT NN`, `value INTEGER NN`, `note TEXT NN` + sync columns | `(habit_id, day)` |
| `day_notes` | `day TEXT NN`, `note TEXT NN` + sync columns | `day` |
| `journals` | `id TEXT NN`, `name TEXT NN`, `color TEXT NN = 'orange'`, `is_main INTEGER NN = 0`, `position INTEGER NN = 0` + sync columns | `id` |
| `journal_entries` | `id TEXT NN`, `journal_id TEXT`, `day TEXT NN`, `entry_at INTEGER NN`, `title TEXT NN = ''`, `body TEXT NN`, `mood TEXT`, `tags TEXT NN = '[]'`, `habit_id TEXT`, `category_id TEXT`, `prompt_text TEXT NN = ''`, `source_label TEXT NN = ''` + sync columns | `id` |
| `journal_prompts` | `id TEXT NN`, `text TEXT NN`, `position INTEGER NN` + sync columns | `id` |
| `meta` | `key TEXT NN`, `value TEXT NN` | `key` |

- **Sync columns**, the same four on each: `updated_at INTEGER NN`, `deleted INTEGER NN`, `dirty INTEGER NN`, `known INTEGER NN = 0`.
- **Indexes:** `entries_by_day (day)`; `journal_entries_by_day (day, entry_at)`; `journal_entries_by_habit (habit_id)`; `journal_entries_by_journal (journal_id, day, entry_at)`; plus SQLite's automatic key indexes.
- **Stored forms:** days `YYYY-MM-DD`; times `HH:MM`; `updated_at` and `entry_at` milliseconds since 1970 UTC; `schedule` JSON `[{"start":"…","weekdays":n}]`; `category_ids` and `tags` JSON string lists; booleans `0`/`1`. `dirty = 1`: changed here, not uploaded. `known`: `0` the server never had it, `1` it has, `2` fresh start not yet confirmed. Deleted rows keep only key, `updated_at`, `deleted = 1` and blanked text (Flutter `_blankDeleted`, the server's shape).

### 3.1 `meta` keys

Small settings and bookkeeping, one text value each, with Flutter's names and values. A value the app doesn't know reads as the default and stays stored as it is until the person changes it; a key it doesn't know is never touched.

| Key | Values | Kept across a wipe (§7) |
|---|---|---|
| `mode` | `guest`, or absent (an account, or signed out) | no |
| `user_id`, `user_email`, `user_name` | the account whose data this is | no |
| `server_url` | the server the data belongs to | **yes** |
| `cursor`, `database_id`, `fresh_start` (`1`), `initial_sync` (`1`) | sync bookkeeping ([stage-e-sync.md](stage-e-sync.md)) | no |
| `guest_move` (`1`), `guest_pending_email` | a guest's move into an account in progress | no |
| `sign_in_emails` | `on` / `off` | no |
| `theme` | `light` (default), `dark`, `black`, `glass` | **yes** |
| `hp_accent` | `orange` (default), `blue`, `green`, `magenta` | **yes** |
| `celebrations` · `reduce_motion` · `haptics` | `off` / absent · `on` / absent · `off` / absent | **yes** |
| `app_lock` | `on` / absent | no (as Flutter) |
| `welcome_seen` | `1` | **yes** |
| `today_completed_folded` | `on` / absent | **yes** |
| `today_folded_groups`, `tiles_folded_groups` | sorted JSON list of Group IDs | **yes** |
| `last_journal_id` | a journal ID | no |
| `wipe_pending`, `vacuum_after_wipe` *(new)* | unfinished work: §7, [04c §3](04c-accounts-writes-and-privacy.md#3-when-data-may-be-deleted) | no |

Flutter's retired keys (`plan`, `accent`, `backdrop`, `high_refresh`, `lighter_effects`) don't exist here. Which keys publish a new snapshot and which are bookkeeping: [04c §5](04c-accounts-writes-and-privacy.md#5-two-kinds-of-meta-keys).

---

## 4. Reading and Writing Rows

- **Snapshot loads** use Flutter's queries, with the ID added where Flutter left ties to SQLite ([03b §4](03b-domain-rules-spec.md#4-groups-coredomain-package-groups) rule 5): routines `WHERE deleted = 0 ORDER BY position, name, id`; Groups and habits the same; journals `ORDER BY is_main DESC, position, name, id`; prompts `ORDER BY position, text, id`; values `SELECT habit_id, day, value FROM entries WHERE deleted = 0`. `name` sorts with SQLite's `BINARY` order, which `compareCodePoints` equals ([ADR 0006](adr/0006-text-follows-flutter.md)).
- **On-demand reads** (reader connection): journal entries `ORDER BY day DESC, entry_at DESC, id DESC` (by journal, by habit, by routine, by day), day notes, an entry's note, counts for limit checks. Counts that guard a write (journal entries on a day, Groups and journals stored) run inside that write's transaction, as Flutter's checks do.
- **Rows become records** through `RoutineRow`, `GroupRow`, `HabitRow`, `EntryRow`, `DayNoteRow`, `JournalRow`, `JournalEntryRow`, `PromptRow` and the field functions of [03 §2.3](03-domain-core-spec.md#23-from-the-wire-and-the-database). Mappers never throw: a row whose day isn't a real date is left out of the snapshot, counted in `StoreDiagnostics.skippedRows`, and left in the file untouched. One exception, because its text would be hidden: a journal entry with an impossible day (a backup or the server may hold one that Flutter's CSV import made, such as `2026-02-30`) reads as the UTC day of its `entry_at`. Deleted rows are never records ([03 §1](03-domain-core-spec.md#1-scope-and-ground-rules) rule 3).
- **Writes are Flutter's upserts.** Each of the eight `_put` statements (`INSERT … ON CONFLICT(key) DO UPDATE SET …, known = CASE WHEN excluded.known = 1 THEN 1 ELSE t.known END WHERE <any column IS NOT excluded.column> OR (excluded.known = 1 AND t.known IS NOT 1)`) is a `const val`; so are the deletes, `markUploaded`'s `UPDATE … SET dirty = 0, known = 1 WHERE <key> AND updated_at = ?`, `startFresh` and the guest-move statements.
- **Every data statement is followed by `SELECT changes()`** on the same connection (the driver has no row count). More than 0 adds the row to the write's `ChangeSet` (§8.2); 0 means the stored row was already the same (the server sending an upload back) and adds nothing. An entry's upsert also says whether its value or only its note changed (the old row is read first, in the same transaction). `markUploaded`, `startFresh` and the bookkeeping `meta` keys never enter the `ChangeSet`; observable `meta` keys do when their value changed ([04c §5](04c-accounts-writes-and-privacy.md#5-two-kinds-of-meta-keys)).

---

## 5. Opening and Upgrading

### 5.1 What `HabitsDb.open` does with what it finds

**Looking comes before writing.** An existing file is first opened `SQLITE_OPEN_READONLY`, and the row below is chosen from what that connection reads: it sees the changes still in the `-wal`, where the header's own version bytes can be out of date. A refused file is closed without ever having been opened for writing.

| Found | Action | Result |
|---|---|---|
| no `habits.db` (or 0 bytes), and no `habits.db-wal` with content | create: all of §3 and `user_version = 1` in one transaction | `Ready`, empty |
| no or empty `habits.db`, but a `-wal` with content | nothing touched | `CannotOpen(Corrupt)` |
| `user_version = 0` and no tables: a first start that stopped half-way | create, as above | `Ready`, empty |
| `user_version = 0` with tables | nothing touched | `CannotOpen(Corrupt)` |
| `user_version = LATEST` | nothing written | `Ready` |
| 1 … `LATEST − 1` (once later versions exist) | the missing steps (§5.2) | `Ready` |
| above `LATEST` (an older build over a newer file) | nothing touched | `CannotOpen(NewerVersion(found))` |
| any failure while doing the above | the transaction rolls back | `CannotOpen(problem)` (§2) |

The store then finishes a wipe that was cut short (§7), decides whose data this is ([04c §1](04c-accounts-writes-and-privacy.md#1-sessions-and-whose-data-this-is)) and loads the snapshot (§8), all in one `exclusive` turn of the write gate.

### 5.2 Later versions

Each later version of the schema is one hand-written step: one `BEGIN IMMEDIATE` transaction ending with `PRAGMA user_version = n`, so a crash leaves the version before it and the next start resumes. Every released version keeps opening the files of the versions before it. None is planned for `5.0.0`; whether a copy of the file is made first is decided with the first one.

### 5.3 The "can't open" screen (choice C9)

The store stays `CannotOpen`; `:app` shows this screen instead of the welcome screen or Today, and never offers to start empty ([02 §5.2](02-system-architecture.md#52-the-single-writer-contract) item 7). `meta` can't be read, so it uses Light, Orange and the phone's text size.

| Problem | Text under the title **"Habits Pen can't open your data"** | Buttons | Code |
|---|---|---|---|
| `StorageFull` | "Your phone is out of space. Free up some space, then tap Try again. Nothing has been deleted." | Try again | `DB-FULL` |
| `NewerVersion(n)` | "Your data was saved by a newer version of Habits Pen. Update the app from Google Play. Nothing has been deleted." | Try again | `DB-NEWER-<n>` |
| `Corrupt`, `Io` | "Something in the saved data can't be read. Nothing has been deleted. Tap Try again." | Try again | `DB-CORRUPT`, `DB-IO` |

- The code shows in small text as "Problem code: DB-…", so a screenshot is enough to diagnose.
- **Try again** runs `open()` again, from the top.

---

## 6. Where the Sign-in Is Kept (`KeystoreSessionStore : SessionStore`)

SharedPreferences `habitspen_session` (private; `allowBackup="false"` keeps it off backups), entries `session` ([04c §1.1](04c-accounts-writes-and-privacy.md#11-what-is-stored)) and `device_id` (24 random bytes, base64url without `=`, made at the first log-in, as Flutter).

- **Value:** Base64 (`NO_WRAP`) of IV ‖ ciphertext ‖ tag, `AES/GCM/NoPadding` with a 256-bit Android Keystore key `habitspen.session.v1` (no user authentication, so sync works while the phone is locked; no StrongBox, too slow on the A-series), the entry name as associated data so values can't be swapped.
- **Every save** checks that `commit()` returned true and reads the value back.
- **A value that can't be decrypted is not deleted.** It reads as "no session for now": the app opens signed out with all data kept, says *"You were signed out. Log in again to keep syncing."* (choice C10), and the next log-in replaces it. A new key is made only when the alias doesn't exist, or by a log-in after the old key refused to encrypt.

### 6.1 What the old app left (`OldAppCleanup`, `:app`, choice C19)

Only for a phone where the new app was installed over the Flutter one. `HabitsApplication.onCreate()` looks for `filesDir/habits.db` before anything opens the store. If it is there **and the new app has no database of its own yet** (corrected 25 Dec 2026, choice C51: otherwise a clearing that Android refused once would delete the person's new habits at a later start), the app calls `ActivityManager.clearApplicationUserData()` and waits; Android closes it, and the next start finds nothing old. Every case, and how it is tried: [stage-f-release.md §5](stage-f-release.md#5-the-clean-start-over-the-old-app-oldappcleanup). Every kind of start runs this check, also the one Android makes to tell the app it was updated, so after an automatic update it usually happens before anyone opens the app ([ADR 0014](adr/0014-start-fresh.md) rule 6).

---

## 7. Wipe and Account Switch

`HabitStore.wipe(reason)` replaces Flutter's `_wipePhone` at all its callers; which reasons exist and when each must ask is in [04c §3](04c-accounts-writes-and-privacy.md#3-when-data-may-be-deleted). The whole wipe is one `exclusive` turn. `meta.wipe_pending` is set first; an open that finds it checks the reason against the stored mode before deleting. In Stage A a signed-out phone may resume Start without an account and a guest phone may resume Delete guest data. An unknown mode, unknown reason or mismatch stops opening with `DB-CORRUPT` and keeps the records.

1. Read the kept keys (§3.1 "yes" column); in one `BEGIN IMMEDIATE` transaction `DELETE FROM` the 9 tables in Flutter's order and write the kept keys back (`wipe_pending` is not among them). `app_lock` is not kept, as in Flutter.
2. With the reader's `Mutex` held (no open read): `PRAGMA wal_checkpoint(TRUNCATE)`, `VACUUM`, `PRAGMA wal_checkpoint(TRUNCATE)`. The old account's rows leave the free pages of `habits.db` and the `-wal` shrinks to 0 bytes. If this fails (including a busy checkpoint or a full phone), `meta.vacuum_after_wipe = 1` and the next open does it first.
3. Delete the stage file and `cacheDir/import/` (04b).
4. Publish the empty snapshot (a `reload`, §8.2).

The files themselves are never deleted while a connection is open: removing `-wal` or `-shm` under an open database corrupts it. `-shm` holds only SQLite's index of the `-wal`, no rows.

---

## 8. The In-Memory Copy

### 8.1 What a snapshot holds

| In the snapshot (always loaded) | Read on demand (reader connection) |
|---|---|
| live habits, routines, Groups, journals, prompts (lists in their order, §4) | journal entries (pages), the journal's mood and tag summaries |
| one `HabitLog` per habit: values only ([03b §1](03b-domain-rules-spec.md#1-day-numbers-inside-the-rules)); 365,000 values ≈ 1.8 MB | day notes and entry notes |
| `meta` as typed values (`Appearance`, mode, account, folds), sync status | counts for limit checks; `dirtyCount` for Settings |
| `revision` (+1 per publish), `notesRevision`, `journalRevision` | |

This is Flutter's split: `repository.dart` keeps habits, routines, Groups and values in memory and reads journals, notes and prompts from the file. Screens that show on-demand data re-read when the matching revision changes.

**Derived figures** live in one `Figures` object per process (`:core:data`), not in the snapshot: score ranges (at most 16), perfect-day runs (4), habit stats (4 "today"s), earliest day (4), mood stats, day views (64), and one `StreakTable` per habit ([03b §2.4](03b-domain-rules-spec.md#24-streaktable-o1-streaks-for-any-picked-day)), all Flutter's caps, oldest dropped first.

- **No text in a cache.** A day view holds each habit's value and whether it has a note (`hasNote`), never the note: 64 views of 512 habits with 5,000-character notes would be over 150 MB. Screens read the note of the row they show.
- **A budget in bytes** as well as counts: each figure states its size (arrays and lists: elements × width), and the oldest are dropped above the budget. The budget is 1/16 of `ActivityManager.memoryClass`, at most 16 MB; Stage F may lower it from measurements ([stage-f-compare.md §3](stage-f-compare.md#3-what-else-is-measured)).
- **Every figure is stored with a stamp** (`revision`, `generation`). `revision` belongs to the snapshot it was computed from, `generation` rises at each `trimMemory()`. A figure is computed on first use from any thread, outside a lock, and stored only if both are still current; otherwise the caller gets its result and the cache doesn't. When a write publishes, any affected stats first cached after preparation began and missing from the prepared updates are discarded. Only the newest snapshot reads the cache; a screen still holding an older one computes for itself, and keeps that snapshot's logs alive but no figures.

### 8.2 What a write changes (`ChangeSet`) and how the next snapshot is made

Flutter's `writeCount` told `Repository` when something outside it had written. In Kotlin the store is the only writer ([02 §5.2](02-system-architecture.md#52-the-single-writer-contract) item 3), so each write transaction returns a `ChangeSet` built from `changes()` (§4): the `(habit, day)` pairs whose **value** changed, the pairs of which only the **note** changed, flags for habits, routines, Groups, journals, prompts, day notes and journal entries, the observable `meta` keys whose value changed, and `reload`.

**Every row that matches applies, together.** A change to entry note text advances `notesRevision` once even if the value changed too. The index of which days have notes stays shared across habit-only writes. Deleting a habit, for example, changes the habit list, its entries and its linked journal entries in one transaction, and the next snapshot shows all of it at once. What is dropped is the union; `reload` includes everything.

| `ChangeSet` holds | Next snapshot | `Figures`: what is dropped |
|---|---|---|
| empty (every upsert changed 0 rows, bookkeeping only) | **none published**: a quiet sync round costs nothing | kept |
| 1–64 values | each changed habit's `HabitLog.with(day, value)`; every list and other log is the same object | per `(H, D)`, `_entryChanged`: H's habit stats recomputed for each kept "today" ≥ D; score ranges containing D dropped; perfect-day runs for a "today" after D dropped; day view D dropped; H's `StreakTable` dropped; earliest day dropped where D ≤ that day and ≤ today; mood stats dropped |
| entry notes only | same lists and logs; `notesRevision` + 1 | day view D dropped (`hasNote`); streaks, scores and stats kept |
| more than 64 values (a sync page, an import) | changed habits' logs re-read | all dropped (`_changed`) |
| habits, routines or Groups | that list re-read | all dropped |
| journals, prompts or journal entries | lists re-read; `journalRevision` + 1 | day views and mood stats dropped (`_sideChanged`) |
| day notes | `notesRevision` + 1 | day views dropped (`_sideChanged`) |
| observable `meta` keys | new typed `meta` | kept |
| `reload` (wipe, restore, fresh start, guest move, account switch) | everything re-read | all dropped |

**Unchanged parts keep their identity**, and consumers compare by identity (`===`): `Reminders` re-plans only when the habit or routine list object changes, so a tick never re-plans reminders. Downloaded sync pages go through the same table, so a round that only brings values patches logs and never reloads.

---

## 9. Memory Pressure

`HabitsApplication.onTrimMemory(level)` calls `HabitStore.trimMemory()` at `TRIM_MEMORY_RUNNING_LOW`, `RUNNING_CRITICAL`, `BACKGROUND` and above, and so does `onLowMemory()` (Flutter's `didHaveMemoryPressure`). Since Android 14 only `UI_HIDDEN` and `BACKGROUND` arrive, so `BACKGROUND` is the usual trigger; `UI_HIDDEN` and `RUNNING_MODERATE` are ignored, or every app switch would throw away figures the person returns to.

`trimMemory()` raises `generation` and empties `Figures` (every memo and `StreakTable`), runs `PRAGMA shrink_memory` on both connections, and publishes nothing: lists, logs and `meta` stay, so the next screen recomputes only what it shows (SH-16). A computation that was running when the trim came can't put its result back (§8.1). ViewModels keep only their `UiState`, never a snapshot or a figure across a trim ([02 §5.2](02-system-architecture.md#52-the-single-writer-contract) item 5).

Worst cases, by arithmetic: `StreakTable`s of 1,024 habits (archived ones count too) 1,024 × 3,661 × 2 × 2 bytes ≈ 15 MB, so the byte budget, not the table count, is what holds on the 2 GB A01. A sync answer of 1,000 journal entries can carry 50 million characters: an answer above 1 MB goes to `cacheDir/sync/` as it arrives, and is decoded and applied row by row from there in the round's one transaction ([ADR 0011](adr/0011-large-files-staged-on-disk.md)). Measured heap, peak and after five trims with an old snapshot still collected, is measured in Stage F ([stage-f-compare.md §3](stage-f-compare.md#3-what-else-is-measured)).

---

## 10. Tests and Checks

| Invariant | Check |
|---|---|
| A new file is exactly §3 | `SchemaTest`: `table_info`, `index_list` and `user_version` of a fresh file equal the tables above |
| Every open outcome of §5.1 | `OpenDecisionTest`: one case per row, including a `-wal` without its database |
| A refused file keeps its bytes | `OpenProblemTest`: random bytes, a truncated file, a damaged header, a newer version (also when the version is still in the `-wal`) each give the expected `CannotOpen` with byte-identical `habits.db` and `-wal` |
| A crash loses nothing that was committed | `CrashRecoveryTest`: copies of a file whose last changes are only in the `-wal` (with and without `-shm`) open with every committed row, dirty flag, `cursor` and `meta` value. A full disk (`freeBytes = { 0 }`, `PRAGMA max_page_count`) while creating the file leaves nothing half-made |
| Upserts are Flutter's | `UpsertSqlTest`: each `const` equals the text a Kotlin port of `_put` (test sources) builds from the column lists; `QuietWriteTest`: an identical row gives `changes() = 0` and no snapshot |
| SQL only in the `*Sql` objects and valid | HP14 `HpSqlConstant` ([02b §4](02b-coding-standards-and-slop-ban.md#4-project-lint-checks-toolinglint-rules)); `EveryStatementPreparesTest` prepares every one of their constants against a fresh file |
| The sign-in store | device tests (`:core:security` `androidTest`, A15 and A01): save and read back; `commit()` returning false; a Keystore that fails, then recovers; swapped entries refused. Which session is used: `IdentityMatrixTest` ([04c §1.2](04c-accounts-writes-and-privacy.md#12-what-each-open-does-identitymatrixtest-one-case-per-row)) |
| The old app's leftovers | `OldAppCleanupTest` (Robolectric, a fake `clearUserData`): called only when `filesDir/habits.db` exists and `databases/habits.db` doesn't, and before the store opens; a trial and a phone run in Stage F ([stage-f-release.md §5 and §6](stage-f-release.md#5-the-clean-start-over-the-old-app-oldappcleanup)) |
| Wipe | `WipeTest`: stopped at each step and reopened; kept keys equal, 9 tables empty, `-wal` 0 bytes, a marker string from a deleted journal entry no longer in the file's bytes |
| Patching equals reloading | `PatchingTest` (seeded): after random ticks, sync pages and edits, note-only edits, deleting a habit with entries and linked journal entries, deleting a Group, and pages mixing all kinds, every figure of the patched snapshot equals a freshly loaded one; a tick keeps list identity and doesn't re-plan reminders; a page of identical rows publishes nothing |
| Trim drops figures only | `TrimMemoryTest`: same snapshot object, figures recomputed equal; a figure still being computed at the trim isn't stored; the byte budget holds with 1,024 habits of ten years; heap after trim on the A01 (Stage F, G10) |
| The bundled engine only | HP10: `android.database.sqlite`, `AndroidSQLiteDriver` in test sources only; G5 bans `androidx.room3`, `app.cash.sqldelight`, `io.requery` and `androidx.room` |
| Two connections are tested as they run | tests that need the reader, WAL or a reopen use a temporary file (`TempHabitsDb`); an in-memory database has no WAL and a second connection can't see it |

**Results compared with Flutter's.** Imports, backups and CSV exports must give what Flutter gives. A small Dart script, `frontends/android/tooling/flutter-answers/` (it uses `frontends/mobile` by path and never edits it), runs Flutter's own code once on made-up data and saves the answers in `:core:testing` ([stage-c.md §5](stage-c.md#5-flutters-own-answers); not in `shared/`, where a change starts the server's and the website's tests). The Kotlin tests read those saved files, so no Kotlin build ever needs Flutter. The script is run again only when a case is added.

Coverage floors and test counts follow [02b §3.8](02b-coding-standards-and-slop-ban.md#38-tests). Each test names its parity row from [01 §6](01-charter-and-parity.md#6-parity-inventory) in its KDoc.

---

## 11. Choices Told & Questions

| ID | Choice (object if you disagree) |
|---|---|
| **C9** | If the saved data can't be opened, the app shows "Habits Pen can't open your data", says nothing has been deleted, and offers **Try again**, with a short problem code. It never offers to start over (§5.3). A **Save a copy** button is on hold (K10, [after-the-first-version.md](after-the-first-version.md)). |
| **C10** | If the stored sign-in can't be read, the app opens on the log-in screen with all data kept and says "You were signed out. Log in again to keep syncing." Logging in to the same account keeps every unsynced change (§6). |
| **C19** (22 Dec 2026) | When the new app is installed over the old one, it first clears everything the old app kept on that phone, the same as *Clear storage* in Android's settings. The app closes once and then starts empty (§6.1). People with an account get their data back by logging in; people without one need to save a backup in the old app first. |

No questions for the owner: everything else follows `4.1.0+42`. Choices C13, C14 and C16 are in [04c §7](04c-accounts-writes-and-privacy.md#7-choices-told).
