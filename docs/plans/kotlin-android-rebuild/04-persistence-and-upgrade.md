# Kotlin Android & Wear OS Rebuild — 04: Local Database, Memory and the Flutter Upgrade

Step 4 of 12 · written 21 Dec 2026 on branch `docs/kotlin-persistence-upgrade` · status: **draft**, builds on [02](02-system-architecture.md), [03](03-domain-core-spec.md) and [03b](03b-domain-rules-spec.md).

How the Kotlin app keeps data on the phone: the `habits.db` file Flutter `4.1.0+42` left behind, opened in place; the one-time move of the sign-in from Flutter's secure storage; what a wipe removes; and the in-memory copy that makes a tick cheap. Backup files, CSV export and imports are in [04b](04b-backup-export-import.md). Why the database code is SQL ported from Flutter rather than Room: [ADR 0007](adr/0007-sql-ported-from-flutter.md). Words follow [GLOSSARY.md](../../../GLOSSARY.md).

---

## 1. Decisions in Brief

1. **One file, Flutter's.** `filesDir/habits.db` (with `-wal` and `-shm`) is opened where it is, read and written with the SQL `local_db.dart` uses, on `androidx.sqlite`'s bundled SQLite ([ADR 0001](adr/0001-directory-and-cutover.md) rules 4–6, [ADR 0007](adr/0007-sql-ported-from-flutter.md)).
2. **Nothing is ever lost on the way in.** Old files go through Flutter's own steps 2–9, each in one transaction, after a copy of the file is made; a file that can't be opened is never replaced, emptied or deleted (§5).
3. **The sign-in moves once, by exact decryption** of `flutter_secure_storage` `11.2.0`'s format; anything else signs the phone out with all data kept (§6).
4. **A tick changes one habit's figures, not the app's.** The store knows exactly what each write changed, patches the snapshot like `repository.dart`'s `_entryChanged`, and publishes nothing when nothing changed (§8).
5. **Memory pressure drops figures, never data** (§9).

---

## 2. The File and Its Connections

| Item | Value | Flutter `4.1.0+42` |
|---|---|---|
| Path | `File(context.filesDir, "habits.db")`, handed to `:core:database` by `AppGraph` | same file (`MainActivity` "filesDir" channel; `LocalDb.open('$folder/habits.db')`) |
| Engine | `androidx.sqlite:sqlite-bundled` `BundledSQLiteDriver` on Android and on the PC | `package:sqlite3` with its bundled SQLite |
| Open flags | existing file: `SQLITE_OPEN_READWRITE` only, so a file that vanishes is never silently recreated; no file: `READWRITE \| CREATE` | `sqlite3.open(path)` (create if missing) |
| `journal_mode` | `WAL`, set on every open; an answer other than `wal` is `CannotOpen(Io)` | `PRAGMA journal_mode = WAL` |
| `synchronous` | `NORMAL` on every connection | same |
| `foreign_keys` | `OFF`, set explicitly. No table declares a foreign key; links (entry → habit, journal entry → journal) are kept by the store, as Flutter does (deleting a habit marks its entries deleted) | never set (SQLite default off) |
| `busy_timeout` | 5000 ms | not set (one connection) |
| `user_version` | 9 (`LATEST`); Kotlin's own steps start at 10 (§5.4) | 9 |
| Connections | **writer**: every write, every snapshot load, on the `writer` dispatcher ([02 §5.3](02-system-architecture.md#53-threads)). **reader**: `SQLITE_OPEN_READONLY`, opened after the open finished, used on `io` behind a `Mutex` for long reads (backup, export, journal pages, day notes), each inside one `BEGIN … COMMIT` so a backup is one moment in time | one connection on the UI thread |
| Transactions | writer: `BEGIN IMMEDIATE` (takes the write lock first, so it never waits half-way); reader: `BEGIN` | `BEGIN` |
| Statements | every SQL text is a `const val` in `HabitsSql` (split by table if a file passes 400 lines; HP14); each connection prepares a statement once and reuses it (`reset()`, `clearBindings()`), so a tick runs one prepared upsert | built strings, prepared per call |

`HabitsDb` (`:core:database`) owns both connections and offers typed functions only: no SQL, cursor or `SQLiteStatement` leaves the module (HP10, [02b §4](02b-coding-standards-and-slop-ban.md#4-project-lint-checks-toolinglint-rules)).

**Failures are classified by checks, not by parsing error text.** After any exception while opening or writing: (1) the first 16 bytes aren't `SQLite format 3\0` → `Corrupt`; (2) free space in `filesDir` (`freeBytes()`, a constructor lambda so tests can shrink it) is below max(4 MB, the file's size) → `StorageFull`; (3) a fresh read-only connection answers `PRAGMA quick_check(1)` with anything but `ok` → `Corrupt`; (4) otherwise `Io`. At open the result is `CannotOpen(problem)` (§5.5); during a write the transaction has rolled back, the snapshot is unchanged and the write returns `WriteResult.Failed(problem)`.

---

## 3. The v9 Schema (Every Flutter Install Has Exactly This)

Every Flutter install, new or upgraded, ran `version1Schema` and then steps 2–9, so every phone's file has one shape. Verified on 21 Dec 2026 by building it from `local_db.dart`'s SQL and reading `PRAGMA table_info` (SQLite 3.50.4). Columns in file order; `NN` = `NOT NULL`; `= x` = default; the step that added a column in brackets.

| Table (holds) | Columns | Key |
|---|---|---|
| `categories` (Routines) | `id TEXT`, `name TEXT NN`, `color TEXT NN`, `position INTEGER NN`, `updated_at INTEGER NN`, `deleted INTEGER NN`, `dirty INTEGER NN`, `known INTEGER NN = 0` [2], `start_time TEXT` [3], `weekdays INTEGER NN = 127`, `sound TEXT NN = 'chime'`, `vibration TEXT NN = 'pulse'` [5], `end_time TEXT`, `icon TEXT NN = ''` [8] | `id` |
| `habits` | `id TEXT`, `category_id TEXT`, `name TEXT NN`, `description TEXT NN`, `kind TEXT NN`, `weight INTEGER NN`, `schedule TEXT NN`, `reminder_time TEXT`, `color TEXT NN`, `position INTEGER NN`, `start_date TEXT NN`, `archived_on TEXT`, `updated_at`, `deleted`, `dirty` (`INTEGER NN`), `known … = 0` [2], `icon TEXT NN = ''`, `tile_size TEXT NN = 'compact'`, `category_ids TEXT NN = '[]'` [4], `group_id TEXT` [9] | `id` |
| `entries` (logged values) | `habit_id TEXT NN`, `day TEXT NN`, `value INTEGER NN`, `note TEXT NN`, `updated_at`, `deleted`, `dirty`, `known = 0` [2] | `(habit_id, day)` |
| `day_notes` | `day TEXT`, `note TEXT NN`, `updated_at`, `deleted`, `dirty`, `known = 0` [2] | `day` |
| `meta` | `key TEXT`, `value TEXT NN` | `key` |
| `journal_entries` [6] | `id TEXT`, `day TEXT NN`, `entry_at INTEGER NN`, `body TEXT NN`, `mood TEXT`, `tags TEXT NN = '[]'`, `habit_id TEXT`, `category_id TEXT`, `prompt_text TEXT NN = ''`, `source_label TEXT NN = ''`, `updated_at`, `deleted`, `dirty`, `known = 0`, `journal_id TEXT` [7], `title TEXT NN = ''` [8] | `id` |
| `journal_prompts` [6] | `id TEXT`, `text TEXT NN`, `position INTEGER NN`, `updated_at`, `deleted`, `dirty`, `known = 0` | `id` |
| `journals` [7] | `id TEXT`, `name TEXT NN`, `color TEXT NN = 'orange'`, `is_main INTEGER NN = 0`, `position INTEGER NN = 0`, `updated_at`, `deleted`, `dirty`, `known = 0` | `id` |
| `groups` [9] | `id TEXT`, `name TEXT NN`, `position INTEGER NN = 0`, `updated_at`, `deleted`, `dirty`, `known = 0` | `id` |

- **Indexes:** `entries_by_day (day)` [1]; `journal_entries_by_day (day, entry_at)`, `journal_entries_by_habit (habit_id)` [6]; `journal_entries_by_journal (journal_id, day, entry_at)` [7]; plus SQLite's automatic key indexes.
- **Keys declared `TEXT PRIMARY KEY` are nullable.** SQLite keeps this old rule for compatibility (`table_info` reports `notnull = 0`, and a `NULL` key is accepted). The file keeps the declaration; Kotlin never writes a `NULL` key, and a row read with one is skipped (§4). This is why Room can't open the file ([ADR 0007](adr/0007-sql-ported-from-flutter.md)).
- **Stored forms:** days `YYYY-MM-DD`; times `HH:MM`; `updated_at` and `entry_at` milliseconds since 1970 UTC; `schedule` JSON `[{"start":"…","weekdays":n}]`; `category_ids` and `tags` JSON string lists; booleans `0`/`1`. `dirty = 1`: changed here, not uploaded. `known`: `0` the server never had it, `1` it has, `2` fresh start not yet confirmed. Deleted rows keep only key, `updated_at`, `deleted = 1` and blanked text (Flutter `_blankDeleted`, the server's shape).
- **A fresh file is made by the same SQL** (version 1 and steps 2–9, §5.3), never by a v9 `CREATE`, so `sqlite_master` holds Flutter's text byte for byte; SQLite rewrites a table's stored `CREATE` on each `ADD COLUMN`, so only the same steps give the same text.

### 3.1 `meta` keys

All kept with Flutter's names and values ([ADR 0001](adr/0001-directory-and-cutover.md) rule 7). A value Kotlin doesn't know reads as the default and stays stored as it is until the person changes it; a key Kotlin doesn't know is never touched.

| Key | Values | Kept across a wipe (§7) |
|---|---|---|
| `mode` | `guest`, or absent (an account, or signed out) | no |
| `user_id`, `user_email`, `user_name` | the account; signed in = a session token **and** `user_email` (Flutter's test) | no |
| `server_url` | the server the data belongs to | **yes** |
| `cursor`, `database_id`, `fresh_start` (`1`), `initial_sync` (`1`) | sync bookkeeping (sync document) | no |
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
| `plan` | unused since 4.x; left as found | no |
| `accent`, `backdrop`, `high_refresh`, `lighter_effects` | retired; deleted at every open, as Flutter does at every start | — |
| `kotlin_upgraded` *(new)* | the first Kotlin version that finished the Flutter upgrade (§6) | **yes** |
| `session_move_tries`, `vacuum_after_wipe` *(new)* | §6.2, §7 | no |

---

## 4. Reading and Writing Rows

- **Snapshot loads** use Flutter's queries, with the ID added where Flutter left ties to SQLite ([03b §4](03b-domain-rules-spec.md#4-groups-coregroups) rule 5): routines `WHERE deleted = 0 ORDER BY position, name, id`; Groups and habits the same; journals `ORDER BY is_main DESC, position, name, id`; prompts `ORDER BY position, text, id`; values `SELECT habit_id, day, value FROM entries WHERE deleted = 0`. `name` sorts with SQLite's `BINARY` order, which `compareCodePoints` equals ([ADR 0006](adr/0006-text-follows-flutter.md)).
- **On-demand reads** (reader connection): journal entries `ORDER BY day DESC, entry_at DESC, id DESC` (by journal, by habit, by routine, by day), day notes, an entry's note, counts for limit checks. Counts that guard a write (journal entries on a day, Groups and journals stored) run inside that write's transaction, as Flutter's checks do.
- **Rows become records** through `RoutineRow`, `GroupRow`, `HabitRow`, `EntryRow`, `DayNoteRow`, `JournalRow`, `JournalEntryRow`, `PromptRow` and the field functions of [03 §2.3](03-domain-core-spec.md#23-from-the-wire-and-the-database). Mappers never throw: a row with a `NULL` key or a day that isn't a real date is left out of the snapshot, counted in `StoreDiagnostics.skippedRows`, and left in the file untouched. Deleted rows are never records ([03 §1](03-domain-core-spec.md#1-scope-and-ground-rules) rule 3).
- **Writes are Flutter's upserts, verbatim.** Each of the eight `_put` statements (`INSERT … ON CONFLICT(key) DO UPDATE SET …, known = CASE WHEN excluded.known = 1 THEN 1 ELSE t.known END WHERE <any column IS NOT excluded.column> OR (excluded.known = 1 AND t.known IS NOT 1)`, same column lists) is a `const val`; so are the deletes, `markUploaded`'s `UPDATE … SET dirty = 0, known = 1 WHERE <key> AND updated_at = ?`, `startFresh` and the guest-move statements.
- **Every data statement is followed by `SELECT changes()`** on the same connection (the driver has no row count). More than 0 adds the row to the write's `ChangeSet` (§8.2); 0 means the stored row was already the same (the server sending an upload back) and adds nothing. `meta`, `markUploaded` and `startFresh` are bookkeeping and never enter the `ChangeSet`: Flutter's `executeUpsert` / `executeBookkeeping` split.

---

## 5. Opening and Upgrading

### 5.1 What `HabitsDb.open` does with what it finds

| Found in `filesDir` | Action | Result |
|---|---|---|
| no `habits.db`, and no `habits.db-wal` with content | create (§5.3) | `Ready`, empty |
| `habits.db` of 0 bytes, no `-wal` with content | the first start stopped before writing: same as no file | `Ready`, empty |
| no or empty `habits.db`, but a `-wal` with content | nothing touched | `CannotOpen(Corrupt)` |
| `user_version = 0`, no tables | create (§5.3) | `Ready` |
| `user_version = 0`, exactly Flutter's version-1 tables, every one empty | a Flutter first start that stopped between creating the tables and recording the version (Flutter can't open this file either): set version 1, continue | `Ready` |
| `user_version = 0`, anything else | nothing touched | `CannotOpen(UnknownShape)` |
| `user_version` 1–8 (8 = Flutter 3.1.0–4.0.x) | upgrade copy (§5.2), then steps from+1 … 9, then Kotlin's | `Ready` |
| `user_version = 9` (Flutter 4.1.0) | nothing written (Kotlin steps only once they exist) | `Ready` |
| 10 … `LATEST` | Kotlin's remaining steps (§5.4) | `Ready` |
| above `LATEST` (an older Kotlin build over a newer file) | nothing touched | `CannotOpen(NewerVersion(found))` |
| any failure while doing the above | the step's transaction rolls back | `CannotOpen(problem)` (§2) |

After the steps, `SchemaCheck` compares the file with the expected tables of its version: every expected table, column (type, `NOT NULL`, default), key and index must be there; extra tables, columns and indexes are allowed and ignored (a newer build's additions). A missing or different one → `CannotOpen(UnknownShape(detail))`. The store then loads the snapshot (§8).

### 5.2 The upgrade copy

Before the first step that changes an existing file, `VACUUM INTO 'files/upgrade-copy/habits-v<from>-<yyyyMMdd>.db'` writes one consistent copy (the `-wal` included) through the same engine. It needs about the file's size in free space; if the copy fails, nothing has changed and the result is `CannotOpen(StorageFull)` or the failure's class. Copies aren't shown anywhere: they go into **Save a copy** (§5.5) and give a later `5.0.x` fix something to recover from. A copy is deleted at the first start 30 days after its date, and by a wipe (§7).

### 5.3 Flutter's steps, ported

Kotlin runs Flutter's SQL text unchanged (`FlutterSchema` in `:core:database`): `version1Schema` split into its 6 statements (the driver runs one statement per prepare), then steps 2–9. Each step is one `BEGIN IMMEDIATE` transaction ending with `PRAGMA user_version = n`, which SQLite rolls back with the rest; a crash or power cut leaves the file at the previous version and the next start resumes (ADR 0001 rule 10). Unlike Flutter, version 1 and `user_version = 1` are also one transaction, so Kotlin can't leave the half-made file of §5.1 row 5.

| To | Flutter app | What the step does (exactly Flutter's `_migrateTo<n>`) |
|---|---|---|
| 2 | 1.3.0 | add `known INTEGER NOT NULL DEFAULT 0` to `categories`, `habits`, `entries`, `day_notes`, then `known = 1 WHERE dirty = 0` in each; mark deleted the entries of deleted habits; blank deleted rows (`_blankDeleted`: routine name `''`, colour `gray`, position 0; habit text `''`, `category_id` and `reminder_time` and `archived_on` NULL, `weight` 2, colour `blue`, position 0, schedule `[{"start":"<start_date>","weekdays":127}]`; entry note `''` and value 0; day note `''`) |
| 3 | 1.6.0 | `categories.start_time TEXT` |
| 4 | 1.9.0 | `habits.icon`, `tile_size`, `category_ids`; each live habit with a `category_id` gets `category_ids` = a one-item JSON list of it, written with Dart's `jsonEncode` escaping (`DartJson.stringList`) |
| 5 | 2.0.0 | `categories.weekdays` (127), `sound` (`chime`), `vibration` (`pulse`) |
| 6 | 2.1.0 | `journal_entries` with `journal_entries_by_day` and `journal_entries_by_habit`; `journal_prompts`; delete `meta.cursor` |
| 7 | 3.0.0 | `journals`; `journal_entries.journal_id` and `journal_entries_by_journal`; delete `meta.cursor` |
| 8 | 3.1.0 | `categories.end_time`, `categories.icon`, `journal_entries.title`; delete `meta.cursor` |
| 9 | 4.1.0 | `groups`; `habits.group_id`; delete `meta.cursor` |

Deleting `cursor` (keeping `database_id` and every unsynced row) makes the first sync download everything again, as each Flutter release did. Steps 2 and 4 rewrite rows: that is why §5.2 copies the file first, and why `FlutterDiffTest` (§10) runs Flutter's own code on the same inputs.

### 5.4 Kotlin's own steps (10 onwards)

Same frame: one transaction each, `user_version` inside, the upgrade copy first, add-only under [ADR 0001](adr/0001-directory-and-cutover.md) rule 5 (tables, nullable or defaulted columns, indexes; never drop, rename, tighten, or add a constraint or trigger a `4.1.0` write would break). Each step adds its expected shape to `SchemaCheck` and a case to `FlutterDiffTest`'s "Flutter still reads it" mode. None is planned for `5.0.0`.

### 5.5 The "can't open" screen (choice C9)

The store stays `CannotOpen`; `:app` shows this screen instead of the welcome screen or Today, and never offers to start empty ([02 §5.2](02-system-architecture.md#52-the-single-writer-contract) item 7, ADR 0001 rule 6). `meta` can't be read, so it uses Light, Orange and the phone's text size. Widgets and the watch show their "Open Habits Pen" state (widget document).

| Problem | Text under the title **"Habits Pen can't open your data"** | Buttons | Code |
|---|---|---|---|
| `StorageFull` | "Your phone is out of space. Free up some space, then tap Try again. Nothing has been deleted." | Try again | `DB-FULL` |
| `NewerVersion(n)` | "Your data was saved by a newer version of Habits Pen. Update the app from Google Play. Nothing has been deleted." | Try again · Save a copy | `DB-NEWER-<n>` |
| `Corrupt`, `UnknownShape`, `Io` | "Something in the saved data can't be read. Nothing has been deleted. Try again, or save a copy to get help." | Try again · Save a copy | `DB-CORRUPT`, `DB-SHAPE`, `DB-IO` |

- The code shows in small text as "Problem code: DB-…", so a screenshot is enough to diagnose.
- **Try again** runs `open()` again, from the top.
- **Save a copy** writes `habits-pen-data-YYYY-MM-DD.zip` through `ACTION_CREATE_DOCUMENT` (`application/zip`, no storage permission): `habits.db`, `habits.db-wal`, `habits.db-shm` and the upgrade copies, read as bytes from closed files (nothing opens or checkpoints them). Because the zip holds everything and App Lock's setting can't be read, it first asks for the phone's own screen lock (`BiometricPrompt` with device credential) when the phone has one.

---

## 6. The Flutter Upgrade Runner (`FlutterUpgrade`, `:app`)

`HabitStore.open()` calls it after `HabitsDb.open` is `Ready` and before the first snapshot ([02 §5.4](02-system-architecture.md#54-start-up) item 2); the `MY_PACKAGE_REPLACED` receiver opens the store the same way, so it also runs after an automatic update that nobody opens. The hook is a `HabitStore` constructor parameter, `beforeFirstSnapshot: suspend (MetaAccess) -> Unit`, which `AppGraph` sets to `FlutterUpgrade::run`; `MetaAccess` (a class) reads and writes `meta` keys on the writer connection and is the runner's only way into the database. Each step checks for its own leftovers instead of trusting a marker, so it is safe to repeat and also covers a phone that went back to Flutter and forward again (ADR 0001 rule 12):

1. **Retired keys:** delete `accent`, `backdrop`, `high_refresh`, `lighter_effects` from `meta` (Flutter does this at every start; so does Kotlin).
2. **Session move** (§6.2) while the plugin's `FlutterSecureStorage` preferences file exists.
3. **Flutter's alarms replaced** while the notifications plugin's saved list exists (reminders document; ADR 0001 rule 9).
4. When 1–3 have nothing left to do, `meta.kotlin_upgraded` is set once to the running version (ADR 0001 rule 10's marker); the phone upgrade tests (G10) check it.

### 6.1 What `flutter_secure_storage` `11.2.0` left (read from the plugin's source)

| Part | Exact form |
|---|---|
| Data file | SharedPreferences `FlutterSecureStorage` |
| Entry names | `VGhpcyBpcyB0aGUgcHJlZml4IGZvciBhIHNlY3VyZSBzdG9yYWdlCg_session_token` and `…_device_id` (prefix + `_` + Flutter's key) |
| Entry value | `android.util.Base64` (`DEFAULT`) of IV (12 bytes) ‖ ciphertext ‖ 16-byte tag; `AES/GCM/NoPadding`, 128-bit tag; plaintext UTF-8 |
| AES key | 16 bytes, wrapped with `RSA/ECB/OAEPPadding` (provider `AndroidKeyStoreBCWorkaround`, `OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT)`), stored Base64 in SharedPreferences `FlutterSecureKeyStorage` under `AESVGhpcyBpcyB0aGUga2V5IGZvciBhIHNlY3VyZSBzdG9yYWdlIEFFUyBLZXkK` |
| RSA key | Android Keystore alias `com.habitspen.app.FlutterSecureStoragePluginKeyOAEP` |
| Format markers | `FlutterSecureSAlgorithmKey = RSA_ECB_OAEPwithSHA_256andMGF1Padding`, `FlutterSecureSAlgorithmStorage = AES_GCM_NoPadding` in `FlutterSecureStorageConfiguration:FlutterSecureStorage`, else in `FlutterSecureStorageConfiguration` |
| Session token / device ID | the server's token; 24 random bytes, base64url without `=` (Flutter `TokenStore`) |

Version 11 itself can't read data without these markers (plugin 9 or older), with its removed ciphers (`RSA_ECB_PKCS1Padding`, `AES_CBC_PKCS7Padding`), a Tink keyset (`__androidx_security_crypto_encrypted_prefs_key_keyset__`), or a missing key; with its default `resetOnError` it then erased the data, and Flutter opened signed out. The repository's history starts at 11.2.0, so older formats can't be checked; Kotlin treats them as v11 does, as unreadable.

### 6.2 The move (`FlutterSessionMove`, `:core:security`)

1. Neither entry present → nothing to move; delete the leftovers (step 6).
2. Kotlin's `SessionStore` already holds a token (a log-in since the move started) → keep it; delete the leftovers.
3. **Check without creating anything:** both markers equal the values above, the alias exists (`KeyStore.containsAlias`), the wrapped key is present. The plugin's own classes create missing keys, so they are never called.
4. Unwrap the AES key with exactly the transformation, provider and `OAEPParameterSpec` above; decrypt each entry (`GCMParameterSpec(128, iv)`).
5. Save both in `KeystoreSessionStore` with `commit()`, read them back and compare.
6. Delete the four plugin preference files (`Context.deleteSharedPreferences`) and every Keystore alias starting `com.habitspen.app.FlutterSecureStoragePlugin`.

| Outcome | What the person sees |
|---|---|
| Moved | nothing: still signed in (with `meta.user_email`, Flutter's test) |
| Can never be read: markers missing or different, no alias or wrapped key, bad Base64, `AEADBadTagException`, `UnrecoverableKeyException`, `InvalidKeyException` | step 6 runs; the app opens signed out with every habit, entry and unsynced change kept, and says *"You were signed out. Log in again to keep syncing."* (Flutter's words when a session ends; choice C10). Logging in to the same account keeps everything, because `user_id` matches (Flutter's `login()` rule) |
| Failed for now (`KeyStoreException`, `ProviderException`, `IOException`, anything else) | nothing is deleted; `meta.session_move_tries` + 1; this run opens signed out with data kept; the next two starts try again; the third failure counts as "can never be read" |
| Token moved, device ID missing or unreadable | a new device ID is made (Flutter's rule when it has none) |

### 6.3 Kotlin's own store (`KeystoreSessionStore : SessionStore`)

SharedPreferences `habitspen_session` (private; `allowBackup="false"` already keeps it off backups), entries `session_token` and `device_id`. Value: Base64 (`NO_WRAP`) of IV ‖ ciphertext ‖ tag, `AES/GCM/NoPadding` with a 256-bit Android Keystore key `habitspen.session.v1` (no user authentication, so sync and widgets work while the phone is locked; no StrongBox, too slow on the A-series), the entry name as associated data so values can't be swapped. Writes use `commit()`: the token is on disk before the app reports signed in. A value that can't be decrypted is deleted and read as no session (signed out, data kept), as Flutter treats an unreadable store; a new key is made only by the next save.

---

## 7. Wipe and Account Switch

`HabitStore.wipe()` replaces Flutter's `_wipePhone` at all its callers: Start without an account, Delete guest data, Log out and a deleted account (`_forgetAccount`), logging in to another account or server, and a guest choosing "Use only my account's".

1. Read the kept keys (§3.1 "yes" column plus `kotlin_upgraded`); in one `BEGIN IMMEDIATE` transaction `DELETE FROM` the 9 tables in Flutter's order and write the kept keys back. `app_lock` is not kept, as in Flutter.
2. With the reader's `Mutex` held (no open read): `PRAGMA wal_checkpoint(TRUNCATE)`, `VACUUM`, `PRAGMA wal_checkpoint(TRUNCATE)`. The old account's rows leave the free pages of `habits.db` and the `-wal` shrinks to 0 bytes. If this fails (a full phone), `meta.vacuum_after_wipe = 1` and the next open does it first.
3. Delete `files/upgrade-copy/` and `cacheDir/import/` (04b).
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

This is Flutter's split: `repository.dart` keeps habits, routines, Groups and values in memory and reads journals, notes and prompts from the file. Screens that show on-demand data re-read when the matching revision changes. Derived figures live in the snapshot's `Figures` (`:core:data`): score ranges (at most 16), perfect-day runs (4), habit stats (4 "today"s), earliest day (4), mood stats, day views (64), and one `StreakTable` per habit ([03b §2.4](03b-domain-rules-spec.md#24-streaktable-o1-streaks-for-any-picked-day)), all Flutter's caps, oldest dropped first. Each is computed on first use from any thread, outside a lock, and stored if still absent, so two readers never block each other.

### 8.2 What a write changes (`ChangeSet`) and how the next snapshot is made

Flutter's `writeCount` told `Repository` when something outside it had written. In Kotlin the store is the only writer ([02 §5.2](02-system-architecture.md#52-the-single-writer-contract) item 3), so each write transaction returns a `ChangeSet` built from `changes()` (§4): the `(habit, day)` pairs whose value changed, flags for habits, routines, Groups, journals, prompts, notes and journal entries, the `meta` keys written, and `reload`.

| `ChangeSet` | Next snapshot | `Figures` (copied, minus what's dropped) |
|---|---|---|
| empty (every upsert changed 0 rows, bookkeeping only) | **none published**: a quiet sync round costs nothing | kept |
| 1–64 values | each changed habit's `HabitLog.with(day, value)`; every list and other log is the same object | per `(H, D)`, `_entryChanged`: H's habit stats recomputed for each kept "today" ≥ D; score ranges containing D dropped; perfect-day runs for a "today" after D dropped; day view D dropped; H's `StreakTable` dropped; earliest day dropped where D ≤ that day and ≤ today; mood stats dropped |
| more than 64 values (a sync page, an import) | changed habits' logs re-read | all dropped (`_changed`) |
| habits, routines or Groups | that list re-read | all dropped |
| journals, prompts or journal entries | lists re-read; `journalRevision` + 1 | day views and mood stats dropped (`_sideChanged`) |
| day notes | `notesRevision` + 1 | day views dropped (`_sideChanged`) |
| `meta` only | new typed `meta` | kept |
| `reload` (wipe, restore, fresh start, guest move, account switch) | everything re-read | all dropped |

**Unchanged parts keep their identity**, and consumers compare by identity (`===`): `Reminders` re-plans only when the habit or routine list object changes, so a tick never re-plans reminders; widgets redraw only the habits whose log object changed. Downloaded sync pages go through the same table, so a round that only brings values patches logs and never reloads.

---

## 9. Memory Pressure

`HabitsApplication.onTrimMemory(level)` calls `HabitStore.trimMemory()` at `TRIM_MEMORY_RUNNING_LOW`, `RUNNING_CRITICAL`, `BACKGROUND` and above, and so does `onLowMemory()` (Flutter's `didHaveMemoryPressure`). Since Android 14 only `UI_HIDDEN` and `BACKGROUND` arrive, so `BACKGROUND` is the usual trigger; `UI_HIDDEN` and `RUNNING_MODERATE` are ignored, or every app switch would throw away figures the person returns to.

`trimMemory()` clears the current snapshot's `Figures` (every memo and `StreakTable`), runs `PRAGMA shrink_memory` on both connections, and publishes nothing: lists, logs and `meta` stay, so the next screen recomputes only what it shows (SH-16). On the 2 GB A01 the heavy preset's figures are the largest part of the app's heap (worst case `StreakTable`s ≈ 7.5 MB); the performance document sets the measured budget.

---

## 10. Tests and Checks

| Invariant | Check |
|---|---|
| A fresh file equals Flutter's | `FlutterDiffTest` (`:core:database` `jvmTest` + `frontends/android/tooling/flutter-diff/`, a Flutter test package that depends on `frontends/mobile` by path and never edits it; CI job `flutter-parity`): Flutter's real `LocalDb.open` and Kotlin each make a fresh file; `sqlite_master` text, every `table_info`, `index_list` and `user_version` equal |
| Kotlin's steps equal Flutter's | `FlutterDiffTest`: for each version 1–8, an input file with rows of every kind (deleted, dirty, `known` 0/1/2, NULLs, odd text, a habit with a routine for step 4) is upgraded by Flutter's code and by Kotlin's; full dumps equal. Version 1's text is compared with Flutter's `LocalDb.version1Schema` |
| A v9 file opens with nothing changed | `OpenV9Test`: v9 files written by Flutter's own `Repository` (guest; signed in with unsynced rows; fresh start; every table filled; produced by `flutter-diff`) dump identically before and after open, snapshot load and close |
| Every open outcome of §5.1 | `OpenDecisionTest`: one case per row, including a `-wal` without its database and the empty version-1 tables |
| A bad file is never destroyed | `OpenProblemTest`: random bytes, a truncated file, a damaged page, a newer version, a missing column, a full disk (`freeBytes = { 0 }` and `PRAGMA max_page_count`) each give the expected `CannotOpen` with byte-identical `habits.db`, `-wal` and `-shm` |
| Steps are all-or-nothing | `StepCrashTest`: a failure forced inside each step leaves the previous version and the same dump; the next open finishes |
| Upserts are Flutter's | `UpsertSqlTest`: each `const` equals the text a Kotlin port of `_put` (test sources) builds from Flutter's column lists; `QuietWriteTest`: an identical row gives `changes() = 0` and no snapshot |
| SQL only in `HabitsSql` and valid | HP14 `HpSqlConstant` ([02b §4](02b-coding-standards-and-slop-ban.md#4-project-lint-checks-toolinglint-rules)); `EveryStatementPreparesTest` prepares every `HabitsSql` constant against a v9 file |
| Flutter can still read an upgraded file | `FlutterDiffTest` "reads it" mode runs Flutter's `Repository` reads on every Kotlin-upgraded fixture (ADR 0001 rule 12) |
| The session move | device tests (`:core:security` `androidTest`, A15 and A01): data written with the plugin's exact algorithms for each row of §6.2, plus Kotlin-token-present and a repeated run; `KeystoreSessionStoreTest`. End to end: the G10 cutover cases of ADR 0001 rule 11 |
| Wipe | `WipeTest`: kept keys equal, 9 tables empty, `-wal` 0 bytes, a marker string from a deleted journal entry no longer in the file's bytes |
| Patching equals reloading | `PatchingTest` (seeded): after random ticks, sync pages and edits, every figure of the patched snapshot equals a freshly loaded one; a tick keeps list identity and doesn't re-plan reminders; a page of identical rows publishes nothing |
| Trim drops figures only | `TrimMemoryTest`: same snapshot object, figures recomputed equal; heap after trim on the A01 (performance document, G10) |
| The bundled engine only | HP10: `android.database.sqlite`, `AndroidSQLiteDriver` in test sources only; G5 bans `androidx.room`, `androidx.room3`, `app.cash.sqldelight`, `io.requery` |

Coverage floors and test counts follow [02b §3.8](02b-coding-standards-and-slop-ban.md#38-tests). Each test names its parity row from [01 §6](01-charter-and-parity.md#6-parity-inventory) in its KDoc.

---

## 11. Choices Told & Questions

| ID | Choice (object if you disagree) |
|---|---|
| **C9** | If the saved data can't be opened, the app shows "Habits Pen can't open your data", says nothing has been deleted, and offers **Try again** and **Save a copy** (a zip of the data for getting help, behind the phone's screen lock when it has one), with a short problem code. It never offers to start over (§5.5). |
| **C10** | If the sign-in can't be carried over from 4.1.0, the app opens on the log-in screen with all data kept and says "You were signed out. Log in again to keep syncing." Logging in to the same account keeps every unsynced change (§6.2). |

No questions for the owner: everything else follows `4.1.0+42`.
