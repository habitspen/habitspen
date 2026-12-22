# Kotlin Android & Wear OS Rebuild — 04: Local Database, Memory and the Flutter Upgrade

Step 4 of 12 · written 21 Dec 2026 on branch `docs/kotlin-persistence-upgrade` · status: **draft**, revised 22 Dec 2026 for the [Gate 1 audit](gate-1-resolution.md); builds on [02](02-system-architecture.md), [03](03-domain-core-spec.md) and [03b](03b-domain-rules-spec.md).

How the Kotlin app keeps data on the phone: the `habits.db` file Flutter `4.1.0+42` left behind, opened in place; the one-time move of the sign-in from Flutter's secure storage; what a wipe removes; and the in-memory copy that makes a tick cheap. Backup files, CSV export and imports are in [04b](04b-backup-export-import.md); accounts, guest moves, the write gate and lock privacy in [04c](04c-accounts-writes-and-privacy.md). Why the database code is SQL ported from Flutter rather than Room: [ADR 0007](adr/0007-sql-ported-from-flutter.md). Words follow [GLOSSARY.md](../../../GLOSSARY.md).

---

## 1. Decisions in Brief

1. **One file, Flutter's.** `filesDir/habits.db` (with `-wal` and `-shm`) is opened where it is, read and written with the SQL `local_db.dart` uses, on `androidx.sqlite`'s bundled SQLite ([ADR 0001](adr/0001-directory-and-cutover.md) rules 4–6, [ADR 0007](adr/0007-sql-ported-from-flutter.md)).
2. **Nothing is ever lost on the way in.** Old files go through Flutter's own steps 2–9, each in one transaction, after a copy of the file is made; a file that can't be opened is never replaced, emptied or deleted (§5).
3. **The sign-in moves by exact decryption** of `flutter_secure_storage` `11.2.0`'s format, and is used only once the server has said it belongs to this data ([04c §1](04c-accounts-writes-and-privacy.md#1-sessions-and-whose-data-this-is)); anything else signs the phone out with all data kept (§6).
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
| Connections | **writer**: every write, every snapshot load, on the `writer` dispatcher, only while the write gate is held ([04c §4](04c-accounts-writes-and-privacy.md#4-the-write-gate)). **reader**: `SQLITE_OPEN_READONLY`, opened after the open finished, used on `io` behind a `Mutex` for long reads (backup, export, journal pages, day notes), each inside one `BEGIN … COMMIT` so a backup is one moment in time | one connection on the UI thread |
| Transactions | writer: `BEGIN IMMEDIATE` (takes the write lock first, so it never waits half-way); reader: `BEGIN` | `BEGIN` |
| Statements | every SQL text is a `const val` in its table's `*Sql` object, one file per table ([ADR 0013](adr/0013-fewer-modules-cohesive-classes.md); HP14); each connection prepares a statement once and reuses it (`reset()`, `clearBindings()`), so a tick runs one prepared upsert | built strings, prepared per call |

`HabitsDb` (`:core:database`) owns both connections and offers typed functions only: no SQL, cursor or `SQLiteStatement` leaves the module (HP10, [02b §4](02b-coding-standards-and-slop-ban.md#4-project-lint-checks-toolinglint-rules)).

**Failures are classified by checks, not by parsing error text.** After any exception while opening or writing: (1) the first 16 bytes aren't `SQLite format 3\0` → `Corrupt`; (2) free space in `filesDir` (`freeBytes()`, a constructor lambda so tests can shrink it) is below max(4 MB, the file's size) → `StorageFull`; (3) a fresh read-only connection answers `PRAGMA quick_check(1)` with anything but `ok` → `Corrupt`; (4) otherwise `Io`. Check 3 is skipped when the header is wrong or the open was refused before any write. At open the result is `CannotOpen(problem)` (§5.5); during a write the transaction has rolled back, the snapshot is unchanged and the write returns `WriteResult.Failed(problem)`.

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
| `show_when_locked` *(new)* | `on` / absent: the W-L switch ([04c §5](04c-accounts-writes-and-privacy.md#5-lock-privacy-k6-c2)); removed when App Lock is turned off | no |
| `kotlin_upgraded` *(new)* | the first Kotlin version that finished the Flutter upgrade (§6) | **yes** |
| `reminder_move`, `wipe_pending`, `vacuum_after_wipe`, `import_pending` *(new)* | unfinished work: §6.4, §7, [04c §3, §6](04c-accounts-writes-and-privacy.md#3-when-data-may-be-deleted) | no |

Which keys publish a new snapshot and which are bookkeeping: [04c §5.2](04c-accounts-writes-and-privacy.md#52-meta-has-two-kinds-of-keys).

---

## 4. Reading and Writing Rows

- **Snapshot loads** use Flutter's queries, with the ID added where Flutter left ties to SQLite ([03b §4](03b-domain-rules-spec.md#4-groups-coredomain-package-groups) rule 5): routines `WHERE deleted = 0 ORDER BY position, name, id`; Groups and habits the same; journals `ORDER BY is_main DESC, position, name, id`; prompts `ORDER BY position, text, id`; values `SELECT habit_id, day, value FROM entries WHERE deleted = 0`. `name` sorts with SQLite's `BINARY` order, which `compareCodePoints` equals ([ADR 0006](adr/0006-text-follows-flutter.md)).
- **On-demand reads** (reader connection): journal entries `ORDER BY day DESC, entry_at DESC, id DESC` (by journal, by habit, by routine, by day), day notes, an entry's note, counts for limit checks. Counts that guard a write (journal entries on a day, Groups and journals stored) run inside that write's transaction, as Flutter's checks do.
- **Rows become records** through `RoutineRow`, `GroupRow`, `HabitRow`, `EntryRow`, `DayNoteRow`, `JournalRow`, `JournalEntryRow`, `PromptRow` and the field functions of [03 §2.3](03-domain-core-spec.md#23-from-the-wire-and-the-database). Mappers never throw: a row with a `NULL` key or a day that isn't a real date is left out of the snapshot, counted in `StoreDiagnostics.skippedRows`, and left in the file untouched. One exception, because its text would be hidden: a journal entry with an impossible day (Flutter's CSV import could store `2026-02-30`) reads as the UTC day of its `entry_at`. Deleted rows are never records ([03 §1](03-domain-core-spec.md#1-scope-and-ground-rules) rule 3).
- **Writes are Flutter's upserts, verbatim.** Each of the eight `_put` statements (`INSERT … ON CONFLICT(key) DO UPDATE SET …, known = CASE WHEN excluded.known = 1 THEN 1 ELSE t.known END WHERE <any column IS NOT excluded.column> OR (excluded.known = 1 AND t.known IS NOT 1)`, same column lists) is a `const val`; so are the deletes, `markUploaded`'s `UPDATE … SET dirty = 0, known = 1 WHERE <key> AND updated_at = ?`, `startFresh` and the guest-move statements.
- **Every data statement is followed by `SELECT changes()`** on the same connection (the driver has no row count). More than 0 adds the row to the write's `ChangeSet` (§8.2); 0 means the stored row was already the same (the server sending an upload back) and adds nothing. An entry's upsert also says whether its value or only its note changed (the old row is read first, in the same transaction). `markUploaded`, `startFresh` and the bookkeeping `meta` keys never enter the `ChangeSet`; observable `meta` keys do when their value changed ([04c §5.2](04c-accounts-writes-and-privacy.md#52-meta-has-two-kinds-of-keys)).

---

## 5. Opening and Upgrading

### 5.1 What `HabitsDb.open` does with what it finds

**Looking comes before writing.** The file is first opened `SQLITE_OPEN_READONLY`, and the row below is chosen from what that connection reads: it sees the changes still in the `-wal`, where the header's own version bytes can be out of date. A refused file is closed without ever having been opened for writing, so `habits.db` and `-wal` keep every byte (`-shm` is only an index and may be rebuilt). Only an accepted file gets the writer connection; from then on SQLite may move `-wal` content into `habits.db`, which changes bytes but no data.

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

Before the first step that changes an existing file:

1. If `files/upgrade-copy/habits-v<from>.db` exists, passes the check of step 3 **and** holds the same rows as the file now, it is reused.
2. Otherwise `VACUUM INTO` writes a consistent copy (the `-wal` included) to a new name, `habits-v<from>-<random>.tmp`. SQLite refuses a name that already has content, so names are never reused; `.tmp` files left by a stopped try are deleted first.
3. The copy is checked on a read-only connection: `PRAGMA quick_check` answers `ok`, `user_version` equals `<from>`, and each table's row count and dirty-row count equal the file's.
4. It is synced to disk, then renamed to `habits-v<from>.db` in one step, replacing the older one only now.

It needs about the file's size in free space; if any step fails, the file is unchanged and the result is `CannotOpen(StorageFull)` or the failure's class. **Try again** starts at step 1, as often as needed and on the same day. Copies aren't shown anywhere: they go into **Save a copy** (§5.5) and give a later `5.0.x` fix something to recover from. A copy is deleted 30 days after an upgrade that ended in `Ready` (its last-changed time), and by a wipe (§7).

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

`HabitStore.open()` calls it after `HabitsDb.open` is `Ready`, inside the gate's `exclusive` turn ([04c §4](04c-accounts-writes-and-privacy.md#4-the-write-gate)); the `MY_PACKAGE_REPLACED` receiver opens the store the same way, so it also runs after an automatic update that nobody opens. The hooks are two `HabitStore` constructor parameters that `AppGraph` sets: `beforeFirstSnapshot` (steps 1–3; it gets `MetaAccess`, a class that reads and writes `meta` in the open turn, its only way into the database) and `afterFirstSnapshot` (step 4; it gets the snapshot). Each step checks for its own leftovers instead of trusting a marker, so it is safe to repeat and also covers a phone that went back to Flutter and forward again (ADR 0001 rule 12). The code has no end date ([ADR 0010](adr/0010-upgrade-support-outlives-flutter.md)):

1. **A wipe that was cut short** is finished (§7), then **retired keys:** delete `accent`, `backdrop`, `high_refresh`, `lighter_effects` from `meta` (Flutter does this at every start; so does Kotlin).
2. **Session move** (§6.2) while the plugin's `FlutterSecureStorage` preferences file exists.
3. **An unfinished guest move recognised** ([04c §2.3](04c-accounts-writes-and-privacy.md#23-recovery-guest_move--1-and-no-usable-session)).
4. **Flutter's alarms replaced** while the notifications plugin's saved list or `meta.reminder_move` exists (§6.4).
5. When nothing is left to do, `meta.kotlin_upgraded` is set once to the running version (ADR 0001 rule 10's marker); the phone upgrade tests (G10) check it.

### 6.1 What `flutter_secure_storage` `11.2.0` left (read from the plugin's source)

| Part | Exact form |
|---|---|
| Data file | SharedPreferences `FlutterSecureStorage` |
| Entry names | `VGhpcyBpcyB0aGUgcHJlZml4IGZvciBhIHNlY3VyZSBzdG9yYWdlCg_session_token` and `…_device_id` (prefix + `_` + Flutter's key) |
| Entry value | `android.util.Base64` (`DEFAULT`) of IV (12 bytes) ‖ ciphertext ‖ 16-byte tag; `AES/GCM/NoPadding`, 128-bit tag; plaintext UTF-8 |
| AES key | 16 bytes, wrapped with `RSA/ECB/OAEPPadding` (provider `AndroidKeyStoreBCWorkaround`, `OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT)`), stored Base64 in SharedPreferences `FlutterSecureKeyStorage` under `AESVGhpcyBpcyB0aGUga2V5IGZvciBhIHNlY3VyZSBzdG9yYWdlIEFFUyBLZXkK` |
| RSA key | Android Keystore alias `com.habitspen.app.FlutterSecureStoragePluginKeyOAEP` |
| Format markers | `FlutterSecureSAlgorithmKey = RSA_ECB_OAEPwithSHA_256andMGF1Padding`, `FlutterSecureSAlgorithmStorage = AES_GCM_NoPadding` in `FlutterSecureStorageConfiguration:FlutterSecureStorage`, else in `FlutterSecureStorageConfiguration` |
| Session token | the server's text, opaque: never parsed, no length assumed |
| Device ID | 24 random bytes, base64url without `=` (Flutter `TokenStore`); present without a token after a sign-out |

Version 11 itself can't read data without these markers (plugin 9 or older), with its removed ciphers (`RSA_ECB_PKCS1Padding`, `AES_CBC_PKCS7Padding`), a Tink keyset (`__androidx_security_crypto_encrypted_prefs_key_keyset__`), or a missing key; with its default `resetOnError` it then erased the data, and Flutter opened signed out. The repository's history starts at 11.2.0, so older formats can't be checked; Kotlin treats them as v11 does, as unreadable.

### 6.2 The move (`FlutterSessionMove`, `:core:security`)

1. **Check without creating anything:** both markers equal the values above, the alias exists (`KeyStore.containsAlias`), the wrapped key is present. The plugin's own classes create missing keys, so they are never called.
2. Unwrap the AES key with exactly the transformation, provider and `OAEPParameterSpec` above; decrypt each entry on its own (`GCMParameterSpec(128, iv)`).
3. **Device ID**, whether or not there is a token: save it in Kotlin's store unless one is there.
4. **Token:** a candidate, never a session yet. [04c §1.2](04c-accounts-writes-and-privacy.md#12-what-each-open-does-identitymatrixtest-one-case-per-row) decides whether it is used, with `GET /api/auth/me`, and whether it replaces a session Kotlin already has.
5. **Save, then prove:** `commit()` must return true, and a fresh read must decrypt to the same value.
6. **Clean up only what is done.** An entry is removed from `FlutterSecureStorage` once step 5 holds for it, or once 04c §1.2 says it is of no use. When neither entry is left, delete the four plugin preference files by name and the one alias `com.habitspen.app.FlutterSecureStoragePluginKeyOAEP`. No other alias or file is touched, whatever its prefix.

| Outcome | What happens |
|---|---|
| Read and confirmed | nothing to see: still signed in |
| Read, but another account's, or refused by the server | Kotlin's own session if it matches, else signed out with all data kept (choice C13) |
| Not readable: markers missing or different, no alias or wrapped key, bad Base64, any exception from the Keystore or the cipher | the app opens signed out with every habit, entry and unsynced change kept, and says *"You were signed out. Log in again to keep syncing."* (Flutter's words when a session ends; choice C10). **The plugin's files stay as they are**, and every later start tries again, silently, until a log-in is saved: some Keystore failures pass after a restart, and nothing tells the two kinds apart for certain |
| A log-in is saved (step 5 holds for it) | the leftovers are removed as in step 6, readable or not |
| Device ID missing or unreadable | a new one is made at the next log-in, not before (Flutter's rule when it has none) |

Trying costs one Keystore call per process start, at most one try per start, and there is no count: a widget or an alarm waking the app ten times changes nothing.

### 6.3 Kotlin's own store (`KeystoreSessionStore : SessionStore`)

SharedPreferences `habitspen_session` (private; `allowBackup="false"` already keeps it off backups), entries `session` ([04c §1.1](04c-accounts-writes-and-privacy.md#11-what-is-stored)) and `device_id`. Value: Base64 (`NO_WRAP`) of IV ‖ ciphertext ‖ tag, `AES/GCM/NoPadding` with a 256-bit Android Keystore key `habitspen.session.v1` (no user authentication, so sync and widgets work while the phone is locked; no StrongBox, too slow on the A-series), the entry name as associated data so values can't be swapped. Every save checks `commit()` and reads back. **A value that can't be decrypted is not deleted:** it reads as "no session for now" (signed out, data kept) and is replaced by the next log-in. A new key is made only when the alias doesn't exist, or by a log-in after the old key refused to encrypt.

### 6.4 Flutter's reminders (`ReminderMove`, `:core:reminders`)

Android allows an app 500 alarms and both apps plan up to 450, so old and new can't all stand together. They are exchanged one by one, and the plugin's saved list is the proof of what is left:

1. `meta.reminder_move = 1`, committed, before the first cancel.
2. After the first snapshot: plan from its habits and routines (`planReminders`). No planning needs a screen.
3. For each ID in the plugin's list, in time order: set Kotlin's alarm for the same moment when the plan has one, then cancel the plugin's. Then the rest of the plan.
4. Check: every planned alarm has its `PendingIntent` (`FLAG_NO_CREATE`), and none of the plugin's is left.
5. Delete the plugin's list, then the marker.

- **When the time runs out.** The update broadcast has about 10 seconds. The receiver starts with a persisted `JobScheduler` job (`setOverrideDeadline`, survives a restart), then does the work itself; the job finds nothing to do or finishes it. Boot, an alarm, a widget or opening the app also resume it, because each opens the store.
- **Signed out:** nothing is planned (Flutter clears reminders there); steps 3–5 only cancel.
- **Clock changes:** an alarm's moment is `ZonedDateTime.of(day, time, zone)`: a time that a clock change skips rings after the gap (02:30 → 03:30), a time that happens twice rings the first time only. `ReminderMoveTest` and the reminders document's tests cover both, in Europe/Berlin and America/New_York.

---

## 7. Wipe and Account Switch

`HabitStore.wipe(reason)` replaces Flutter's `_wipePhone` at all its callers; which reasons exist and when each must ask is in [04c §3](04c-accounts-writes-and-privacy.md#3-when-data-may-be-deleted). The whole wipe is one `exclusive` turn. `meta.wipe_pending` is set first; an open that finds it does the wipe before anything else.

1. Read the kept keys (§3.1 "yes" column plus `kotlin_upgraded`); in one `BEGIN IMMEDIATE` transaction `DELETE FROM` the 9 tables in Flutter's order and write the kept keys back (`wipe_pending` is not among them). `app_lock` is not kept, as in Flutter.
2. With the reader's `Mutex` held (no open read): `PRAGMA wal_checkpoint(TRUNCATE)`, `VACUUM`, `PRAGMA wal_checkpoint(TRUNCATE)`. The old account's rows leave the free pages of `habits.db` and the `-wal` shrinks to 0 bytes. If this fails (a full phone), `meta.vacuum_after_wipe = 1` and the next open does it first.
3. Delete `files/upgrade-copy/`, the stage file and `cacheDir/import/` (04b).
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
- **A budget in bytes** as well as counts: each figure states its size (arrays and lists: elements × width), and the oldest are dropped above the budget. The budget is 1/16 of `ActivityManager.memoryClass`, at most 16 MB; the performance document may lower it from measurements.
- **Every figure is stored with a stamp** (`revision`, `generation`). `revision` belongs to the snapshot it was computed from, `generation` rises at each `trimMemory()`. A figure is computed on first use from any thread, outside a lock, and stored only if both are still current; otherwise the caller gets its result and the cache doesn't. Only the newest snapshot reads the cache; a screen still holding an older one computes for itself, and keeps that snapshot's logs alive but no figures.

### 8.2 What a write changes (`ChangeSet`) and how the next snapshot is made

Flutter's `writeCount` told `Repository` when something outside it had written. In Kotlin the store is the only writer ([02 §5.2](02-system-architecture.md#52-the-single-writer-contract) item 3), so each write transaction returns a `ChangeSet` built from `changes()` (§4): the `(habit, day)` pairs whose **value** changed, the pairs of which only the **note** changed, flags for habits, routines, Groups, journals, prompts, day notes and journal entries, the observable `meta` keys whose value changed, and `reload`.

**Every row that matches applies, together.** Deleting a habit, for example, changes the habit list, its entries and its linked journal entries in one transaction, and the next snapshot shows all of it at once. What is dropped is the union; `reload` includes everything.

| `ChangeSet` holds | Next snapshot | `Figures`: what is dropped |
|---|---|---|
| empty (every upsert changed 0 rows, bookkeeping only) | **none published**: a quiet sync round costs nothing | kept |
| 1–64 values | each changed habit's `HabitLog.with(day, value)`; every list and other log is the same object | per `(H, D)`, `_entryChanged`: H's habit stats recomputed for each kept "today" ≥ D; score ranges containing D dropped; perfect-day runs for a "today" after D dropped; day view D dropped; H's `StreakTable` dropped; earliest day dropped where D ≤ that day and ≤ today; mood stats dropped |
| entry notes only | same lists and logs; `notesRevision` + 1 | day view D dropped (`hasNote`); streaks, scores and stats kept |
| more than 64 values (a sync page, an import) | changed habits' logs re-read | all dropped (`_changed`) |
| habits, routines or Groups | that list re-read | all dropped |
| journals, prompts or journal entries | lists re-read; `journalRevision` + 1 | day views and mood stats dropped (`_sideChanged`) |
| day notes | `notesRevision` + 1 | day views dropped (`_sideChanged`) |
| observable `meta` keys | new typed `meta`; widgets and the watch follow [04c §5.3](04c-accounts-writes-and-privacy.md#53-hide-first-show-last) | kept |
| `reload` (wipe, restore, fresh start, guest move, account switch) | everything re-read | all dropped |

**Unchanged parts keep their identity**, and consumers compare by identity (`===`): `Reminders` re-plans only when the habit or routine list object changes, so a tick never re-plans reminders; widgets redraw only the habits whose log object changed. Downloaded sync pages go through the same table, so a round that only brings values patches logs and never reloads.

---

## 9. Memory Pressure

`HabitsApplication.onTrimMemory(level)` calls `HabitStore.trimMemory()` at `TRIM_MEMORY_RUNNING_LOW`, `RUNNING_CRITICAL`, `BACKGROUND` and above, and so does `onLowMemory()` (Flutter's `didHaveMemoryPressure`). Since Android 14 only `UI_HIDDEN` and `BACKGROUND` arrive, so `BACKGROUND` is the usual trigger; `UI_HIDDEN` and `RUNNING_MODERATE` are ignored, or every app switch would throw away figures the person returns to.

`trimMemory()` raises `generation` and empties `Figures` (every memo and `StreakTable`), runs `PRAGMA shrink_memory` on both connections, and publishes nothing: lists, logs and `meta` stay, so the next screen recomputes only what it shows (SH-16). A computation that was running when the trim came can't put its result back (§8.1). ViewModels keep only their `UiState`, never a snapshot or a figure across a trim ([02 §5.2](02-system-architecture.md#52-the-single-writer-contract) item 5).

Worst cases, by arithmetic: `StreakTable`s of 1,024 habits (archived ones count too) 1,024 × 3,661 × 2 × 2 bytes ≈ 15 MB, so the byte budget, not the table count, is what holds on the 2 GB A01. A sync answer of 1,000 journal entries can carry 50 million characters: an answer above 1 MB goes to `cacheDir/sync/` as it arrives, and is decoded and applied row by row from there in the round's one transaction ([ADR 0011](adr/0011-large-files-staged-on-disk.md)). Measured heap, peak and after five trims with an old snapshot still collected, belongs to the performance document (G10).

---

## 10. Tests and Checks

| Invariant | Check |
|---|---|
| A fresh file equals Flutter's | `FlutterDiffTest` (`:core:database` `jvmTest` + `frontends/android/tooling/flutter-diff/`, a Flutter test package that depends on `frontends/mobile` by path and never edits it; CI job `flutter-parity`): Flutter's real `LocalDb.open` and Kotlin each make a fresh file; `sqlite_master` text, every `table_info`, `index_list` and `user_version` equal |
| Kotlin's steps equal Flutter's | `FlutterDiffTest`: for each version 1–8, an input file with rows of every kind (deleted, dirty, `known` 0/1/2, NULLs, odd text, a habit with a routine for step 4) is upgraded by Flutter's code and by Kotlin's; full dumps equal. Version 1's text is compared with Flutter's `LocalDb.version1Schema` |
| A v9 file opens with nothing changed | `OpenV9Test`: v9 files written by Flutter's own `Repository` (guest; signed in with unsynced rows; fresh start; every table filled; produced by `flutter-diff`) dump identically before and after open, snapshot load and close |
| Every open outcome of §5.1 | `OpenDecisionTest`: one case per row, including a `-wal` without its database and the empty version-1 tables |
| A refused file keeps its bytes | `OpenProblemTest`: random bytes, a truncated file, a damaged header, a newer version (also when the version is still in the `-wal`), a missing column each give the expected `CannotOpen` with byte-identical `habits.db` and `-wal` |
| A crash loses nothing that was committed | `CrashRecoveryTest`: copies of a file whose last changes are only in the `-wal` (with and without `-shm`) open with every committed row, dirty flag, `cursor` and `meta` value; the bytes may differ. A full disk (`freeBytes = { 0 }`, `PRAGMA max_page_count`) during a step gives `CannotOpen` and the same content |
| A safety copy never blocks a retry | `UpgradeCopyTest`: stopped during `VACUUM INTO`, before the rename, after it, and in the step that follows, twice on one day; a damaged or older copy is never reused; the last good one survives until its replacement is checked |
| Every older version opens with the current code | `SkippedVersionTest`, every release ([ADR 0010](adr/0010-upgrade-support-outlives-flutter.md)) |
| Steps are all-or-nothing | `StepCrashTest`: a failure forced inside each step leaves the previous version and the same dump; the next open finishes |
| Upserts are Flutter's | `UpsertSqlTest`: each `const` equals the text a Kotlin port of `_put` (test sources) builds from Flutter's column lists; `QuietWriteTest`: an identical row gives `changes() = 0` and no snapshot |
| SQL only in the `*Sql` objects and valid | HP14 `HpSqlConstant` ([02b §4](02b-coding-standards-and-slop-ban.md#4-project-lint-checks-toolinglint-rules)); `EveryStatementPreparesTest` prepares every one of their constants against a v9 file |
| Flutter can still read an upgraded file | `FlutterDiffTest` "reads it" mode runs Flutter's `Repository` reads on every Kotlin-upgraded fixture (ADR 0001 rule 12) |
| The session move | device tests (`:core:security` `androidTest`, A15 and A01): data written with the plugin's exact algorithms for each row of §6.2; device ID only; `commit()` returning false; 20 background starts while the Keystore fails, then a good one; a foreign alias with the same prefix that must survive. `KeystoreSessionStoreTest`. Which session is used: `IdentityMatrixTest` ([04c §1.2](04c-accounts-writes-and-privacy.md#12-what-each-open-does-identitymatrixtest-one-case-per-row)). End to end: the G10 cutover cases of ADR 0001 rule 11 |
| Reminders survive the exchange | `ReminderMoveTest` (Robolectric): stopped after every set and cancel, 450 old and 450 new alarms never above 500 together; update installed and the app never opened (A15 and A01, G10) |
| Wipe | `WipeTest`: stopped at each step and reopened; kept keys equal, 9 tables empty, `-wal` 0 bytes, a marker string from a deleted journal entry no longer in the file's bytes |
| Patching equals reloading | `PatchingTest` (seeded): after random ticks, sync pages and edits, note-only edits, deleting a habit with entries and linked journal entries, deleting a Group, and pages mixing all kinds, every figure of the patched snapshot equals a freshly loaded one; a tick keeps list identity and doesn't re-plan reminders; a page of identical rows publishes nothing |
| Trim drops figures only | `TrimMemoryTest`: same snapshot object, figures recomputed equal; a figure still being computed at the trim isn't stored; the byte budget holds with 1,024 habits of ten years; heap after trim on the A01 (performance document, G10) |
| The bundled engine only | HP10: `android.database.sqlite`, `AndroidSQLiteDriver` in test sources only; G5 bans `androidx.room3`, `app.cash.sqldelight`, `io.requery`, and `androidx.room` except inside WorkManager ([ADR 0012](adr/0012-room-only-inside-workmanager.md)) |
| Two connections are tested as they run | tests that need the reader, WAL or a reopen use a temporary file (`TempHabitsDb`); an in-memory database has no WAL and a second connection can't see it |

Coverage floors and test counts follow [02b §3.8](02b-coding-standards-and-slop-ban.md#38-tests). Each test names its parity row from [01 §6](01-charter-and-parity.md#6-parity-inventory) in its KDoc.

---

## 11. Choices Told & Questions

| ID | Choice (object if you disagree) |
|---|---|
| **C9** | If the saved data can't be opened, the app shows "Habits Pen can't open your data", says nothing has been deleted, and offers **Try again** and **Save a copy** (a zip of the data for getting help, behind the phone's screen lock when it has one), with a short problem code. It never offers to start over (§5.5). |
| **C10** | If the sign-in can't be read after the update, the app opens on the log-in screen with all data kept and says "You were signed out. Log in again to keep syncing." Logging in to the same account keeps every unsynced change (§6.2). |

No questions for the owner: everything else follows `4.1.0+42`. Choices C13–C16 are in [04c §7](04c-accounts-writes-and-privacy.md#7-choices-told).
