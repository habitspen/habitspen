# Kotlin Android Rebuild — 04b: Backup Files, CSV Export and Imports

Written 21 Dec 2026 · status: **ready to build**, revised 22 Dec 2026 for the [Gate 1 audit](gate-1-resolution.md); builds on [04](04-persistence-and-upgrade.md). Since the Kotlin app starts fresh (K11), restoring a backup made by the Flutter app is how someone without an account brings their habits along, so its files (versions 1 and 2) must be read completely.

Everything that turns the phone's data into a file or a file into data: the guest backup file (save and restore), the two CSV exports, and imports of Habits Pen JSON and CSV and Loop Habit Tracker `.csv` and `.zip`. The reference is Flutter `4.1.0+42` (`backup.dart`, `backup_files.dart`, `csv_export.dart`, `importers/`, the `restoreBackup` and `applyImport` parts of `app_controller.dart`); the differences are listed in [§8](#8-differences-from-flutter). Words follow [GLOSSARY.md](../../../GLOSSARY.md).

---

## 1. Who Does What

| Part | Module | Holds |
|---|---|---|
| Formats | `:core:importer` (pure JVM) | backup writer and reader, CSV writer, CSV parser, the three importers, ID remapping, `JsonPull`, `DartJsonWriter`, `DartNum`; takes `InputStream`/`OutputStream` and hands out one checked row at a time, never a `Uri` |
| Staging | `:core:database` | `StageDb`: the throw-away file every restore and import passes through ([ADR 0011](adr/0011-large-files-staged-on-disk.md)) |
| Doing it | `:core:data` | `store.backups` with `save`, `stageBackup`, `restore`, `exportHabits`, `exportJournal`, `stageImport`, `apply` ([stage-c.md §3.3](stage-c.md#33-files)): rows through `HabitsDb`'s reader connection, one transaction per change ([04 §2](04-persistence-and-upgrade.md#2-the-file-and-its-connections)) |
| Files | `:feature:settings` | the system pickers and the busy, error and success texts (§2, §7) |

Threads: reading, checking and staging on `io`; the copy into `habits.db` on `writer`, inside the write gate ([04c §4](04c-accounts-writes-and-privacy.md#4-the-write-gate)). Nothing on the main thread touches a file. **Memory holds one row at a time plus the small tables' IDs, whatever the file's size;** cancelling stops at the next row and deletes the stage file.

---

## 2. Files In and Out (Storage Access Framework)

No storage permission is ever declared (the merged-manifest check G9 rejects `READ_`/`WRITE_EXTERNAL_STORAGE` and `MANAGE_EXTERNAL_STORAGE`).

| Step | Kotlin | Flutter (`MainActivity` "habits/backup") |
|---|---|---|
| Save | `ActivityResultContracts.CreateDocument(mime)` with the suggested name; then `contentResolver.openOutputStream(uri, "wt")`, written as a stream | `ACTION_CREATE_DOCUMENT` + `EXTRA_TITLE`, all bytes written with `"wt"` |
| Names and types | backup `habits-pen-backup-YYYY-MM-DD.json` (`application/json`); `habits-pen-entries-YYYY-MM-DD.csv` and `habits-pen-journal-YYYY-MM-DD.csv` (`text/csv`); the day is the phone's today | same |
| Pick | `ActivityResultContracts.OpenDocument` with `application/json`, `text/csv`, `text/comma-separated-values`, `application/zip`, `text/*`, `application/octet-stream` | same list |
| Reading a pick | JSON (first character `{`, after one BOM and white space): read once, straight from the picker's stream into the stage file, **no byte limit**. Anything else: copied to `cacheDir/import/picked` while counting; past 50 MB (`MAX_IMPORT_FILE_BYTES` = 52,428,800) the copy stops → "Could not read that file." Both files are deleted when the sheet closes, the work ends, a wipe runs, and at every process start | read into memory, refused past `maxBytes` (`too_large`), backups included |
| Not enough room | before staging, free space must be at least twice the file's size + 20 MB (unknown size: checked every 1,000 rows) → *"Your phone needs about N MB of free space to open this file."* | — |
| A second tap while a picker is open | ignored | `busy` → ignored |
| No app can pick or save (`ActivityNotFoundException`) | "No app on this phone can pick files." | same |
| The provider fails while reading | "Couldn't read that file. Try again, or save it to the phone first." | same |
| After writing | flushed and closed, then the document is opened again and its length and SHA-256 compared with what was written; only then *"Backup file saved."* (Flutter's text). Not equal → the save failed. The provider won't let it be read → *"Backup file saved, but this app couldn't check it. Open it once with Restore before you delete anything."* | success when writing finished |
| Writing fails | the half-written document is deleted (`DocumentsContract.deleteDocument`, best effort) and the save's failure text shows (§7) | the error showed; the partial file stayed |
| The person closes the picker | nothing happens | same |

---

## 3. The Backup File

### 3.1 Writing (`Backups.save`)

One read transaction on the reader connection, streamed row by row through `DartJsonWriter` into a buffered output: memory holds one row plus the small tables' live IDs, whatever the size.

1. **Top level, in this key order:** `format` `"habits-pen-backup"`, `version` `2`, `exported_at` (UTC to the second, `YYYY-MM-DDTHH:MM:SS+00:00`), `user` `{"email": null, "display_name": "", "created_at": null, "email_confirmed": false, "new_sign_in_emails": false}`, `categories`, `groups`, `habits`, `entries`, `day_notes`, `journals`, `journal_entries`, `journal_prompts`, then `devices`, `emailed_links`, `activity`, `mcp_connections` as `[]`.
2. **Rows:** live rows only, in [04 §4](04-persistence-and-upgrade.md#4-reading-and-writing-rows)'s order (entries `ORDER BY day, habit_id`, day notes `ORDER BY day`); each row's keys and values exactly as Flutter's `toJson` (the server's export shape; the names stand in the importer's `BackupFields`).
3. **Clean-ups on the way out (Flutter's `buildBackup`):** a habit's routine IDs keep only live routines; a Group that isn't live is cleared; entries of habits that aren't live are left out; a journal entry whose journal isn't live moves to the main journal (no journal if there is no main); its link to a habit or routine that isn't live is cleared.
4. **Layout:** Dart's `JsonEncoder.withIndent('  ')`, which `DartJsonWriter` reproduces: two-space indent, `"key": value`, `[]` and `{}` when empty, escapes only `"`, `\` and U+0000–001F (`\b \t \n \f \r`, else `\u00xx` lowercase), no trailing newline, UTF-8 without BOM, a lone surrogate written as U+FFFD (Dart's `utf8.encode`). The same data and clock give Flutter's bytes exactly (§6).
5. **Nothing unreadable is written.** Each row passes §3.2's rules on its way out. What Flutter may have stored outside them is put right in the file only: `updated_at` and `entry_at` moved to the nearest allowed moment, tags through `normalizeTags`, a journal entry's impossible day as [04 §4](04-persistence-and-upgrade.md#4-reading-and-writing-rows) reads it. A logged value on a day that doesn't exist, which no screen ever shows, is left out. If any other row breaks a rule, the save fails and names the habit or entry; no record is ever left out silently.

The screen keeps Flutter's warning next to the buttons: "Anyone with this file can read your habits and journal."

### 3.2 Reading and checking (`BackupReader`)

The rules are Flutter's `readBackup`, which are the server's (`backend/app/schemas.py`, `services/store.py`), except where a full phone needs more room (marked ▲). The first broken rule makes the whole file "unreadable".

- **One pass into the stage file.** `JsonPull`, our own reader, walks the file token by token; each row is checked by JSON type (`"5"` is not a number, `5.0` is not a whole number, as in Dart), written to `StageDb` and forgotten. Tables may come in any order, so links are checked at the end, in SQL.
- **SQLite does the checks that need the whole file:** a repeated key fails on the stage's primary key; joins find an entry without its habit, a routine or journal that isn't in the file, and a second main journal. The preview's counts are `COUNT(*)`s on the stage.
- **Text and syntax first:** strict UTF-8 (`CodingErrorAction.REPORT`; a malformed byte is unreadable, as Dart's `utf8.decode`); **one leading BOM is skipped**, as Dart's decoder does, a second one is unreadable; every unquoted value anywhere must be `true`, `false`, `null` or an RFC 8259 number (Dart refuses the whole file otherwise); a repeated key keeps its last value (Dart's maps). Then: the top level is an object, `format` equals `"habits-pen-backup"`, `version` is the whole number 1 or 2.

| Table (most rows ▲) | Rules for each live row (`"deleted": true` rows are skipped; `deleted` other than `true`/`false`/missing → unreadable; a missing table is empty) |
|---|---|
| `categories` (1,280) | `id` UUID (lowercase `8-4-4-4-12` hex); `name` trimmed, 1–60; `color` one of the 24 (missing → `gray`); `position` 0–100,000 (missing → 0); `start_time`, `end_time` `HH:MM` or null, end dropped without start; `icon` one of the 20 routine icons or `""`; `weekdays` 0–127 (missing → 127); `sound`, `vibration` from their lists (missing → `chime`, `pulse`); `updated_at` (below) |
| `groups` (1,280) | `id`; `name` trimmed, 1–60; `position`; `updated_at` |
| `habits` (10,240) | `id`; `category_ids` a list of ≤ 128 UUIDs, order kept (missing → `[]`; Flutter's reader stopped at 100 though a habit may have 128), joined with `category_id` by `normalizeRoutineIds`, every one a routine in the file; `schedule` a list of 1–4,000 ▲ `{start: day, weekdays: 1–127}`, one part per start (the last listed wins), sorted; `start_date` a past day; `archived_on` a day ≥ `start_date` or null; `group_id` a UUID or null, **a Group not in the file leaves the habit ungrouped**; `name` trimmed 1–100; `description` ≤ 2,000 (missing → `""`); `kind` `check`/`percent`/`avoid`; `weight` 1–3 (missing → 2); `reminder_time` `HH:MM` or null; `color` one of the 24 (missing → `blue`); `icon` one of the 81 or `""`; `tile_size` `compact`/`wide`; `position`; `updated_at` |
| `entries` (3,650,000) | `habit_id` a habit in the file; `value` 0–100, only 0 or 100 unless the habit is `percent`; `day` a past day; `note` ≤ 5,000; `updated_at` |
| `day_notes` (36,890, one per day) | `day` a past day; `note` ≤ 5,000; `updated_at` |
| `journals` (320) | `id`; `name` trimmed 1–40; `color` one of the 9 journal colours (missing → `orange`); `is_main` boolean (missing → false); `position`; `updated_at`. If there are journals, exactly one is main |
| `journal_entries` (500,000) | `id`; `journal_id` null or a journal in the file; `habit_id` and `category_id` each null or in the file, not both; `title` trimmed ≤ 120; `body` ≤ 50,000 and not blank; `tags` ≤ 50 strings, each trimmed, lowercased, one leading `#` removed, must match `^[a-z0-9][a-z0-9_-]{0,29}$`, repeats dropped, at most 10 left; `mood` null or one of the 5; `entry_at` 946,684,800,000 (2000-01-01) – 2^53−1 and ≤ now + 366 days; `day` a past day; `prompt_text` ≤ 300; `source_label` ≤ 60; `updated_at` |
| `journal_prompts` (1,000) | `id`; `text` trimmed 1–300; `position`; `updated_at` |

- **Shared field rules:** text has no U+0000; lengths are code points; "trimmed" is `trimWhiteSpace()` and "lowercased" is `foldCase()` ([03 §5](03-domain-core-spec.md#5-text)); a **day** is `YYYY-MM-DD`, a real date, 2000-01-01 to 2100-12-31; a **past day** is also ≤ the later of tomorrow in UTC and tomorrow on this phone; `updated_at` is a whole number from 1,577,836,800,000 (2020-01-01) to 2^53−1 and ≤ now + 366 days; keys are unique per table (`habit_id:day` for entries, `day` for notes); "now" is read once at the start (`clock.millis()`).
- **Over the limits is not a refusal (owner's decision K8, 22 Dec 2026).** More than 512 active habits, 1,024 habits, 128 routines or Groups, 32 journals, 128 journal entries on a day or 365,000 logged habit-days all restore. The preview adds *"This backup holds more than the app's limits. Everything will be restored; you can add new items again once you're below them."* Flutter refused such a file.

### 3.3 Restoring (guests only)

`restore` is refused unless the phone is a guest, as in Flutter. One `exclusive` turn of the write gate; `ATTACH` the stage file (only ever read), then in one `BEGIN IMMEDIATE` transaction: delete every table but `meta`; `INSERT INTO main.<table> SELECT … FROM stage.<table>`, all `dirty = 1`, `known = 0`; make the main journal if the file had none (Flutter's `ensureMainJournal`, which ran after its transaction); delete `meta` `cursor`, `database_id`, `fresh_start`; compare each table's count with the stage's. `DETACH`, then delete the stage. Any failure rolls everything back: "Couldn't restore the backup. Nothing on this phone changed." The `ChangeSet` is a `reload` ([04 §8.2](04-persistence-and-upgrade.md#82-what-a-write-changes-changeset-and-how-the-next-snapshot-is-made)), so `Reminders` re-plans from the new lists.

### 3.4 Ceilings while reading

A file's size says little about the memory it can cost, so every reader has these limits, each applied **before** the memory is taken. Past one: the file is unreadable, unless the row says otherwise.

| Input | Ceiling |
|---|---|
| JSON | nesting 16 deep; a text value of a known field 1 MiB; a number 64 characters; a field name 128 characters; tags 50, routine IDs 128, schedule parts 4,000 per row; rows per table as in §3.2. Unknown fields are walked over without being stored |
| CSV | 50 MB; 64 columns, for Loop 1,100; a cell keeps its first 200,000 characters and drops the rest (every field is cut far below that anyway); warnings: a count and the first 20 |
| CSV, Loop and JSON imports | stop at the first row above 365,000 check-ins, 50,000 journal entries, 1,024 habits, 128 routines or 32 journals: *"This file holds more than <number> <things>, so it can't be imported."* IDs are made only for rows that are kept |
| ZIP | 50 MB; before `ZipFile` opens it, the end record must state at most 1,024 entries and a directory of at most 1 MiB; encrypted, ZIP64 and methods other than stored and deflate are refused; the two CSV files together may give at most 50 MB, **counted from the bytes that come out**, not from what the ZIP claims |
| Numbers in CSV | a cell over 400 characters is not a number; then one `toDouble()`, no `BigDecimal` (`1e999999999` would take all memory) |

---

## 4. CSV Exports

Flutter's two exports, signed in and guest alike, built from the reader connection and streamed.

| | Habits log | Journal |
|---|---|---|
| Header | `date,habit,routine,kind,value,note,group` (7 columns) | `date,journal,title,body,mood,tags` (6 columns) |
| Rows | every live entry whose habit is live (archived included), sorted by day, then habit ID | every live journal entry, sorted by day (newest first), then `entry_at` (newest first), then ID (newest-first order of the query, which fixes ties Dart's unstable sort left open) |
| Cells | day; habit name; its routines' names in its order joined with `"; "` (routines not live skipped); `check`/`percent`/`avoid`; value; entry note; Group name or empty | day; the journal's name, `Journal` if it isn't live; title; body; mood or empty; tags joined with `", "` |

- **Escaping (Flutter's `_escapeCell`):** a non-empty cell starting with `=`, `+`, `-`, `@`, tab, CR or LF gets a leading `'` (spreadsheet formula guard); then a cell containing `,`, `"`, LF or CR is wrapped in `"…"` with each `"` doubled. Newlines inside a note or body stay as they are, inside the quotes.
- **Bytes:** UTF-8 BOM, lines joined with CRLF, a final CRLF; a lone surrogate becomes U+FFFD.
- **Not ten columns.** The step brief asked for a "10-column CSV export"; no export in the repository has 10 (Flutter 7 and 6, the server's 11 and 11). Kotlin follows Flutter.
- Success toasts: "Habits CSV saved." · "Journal CSV saved."; failure: "Could not save the file." (§7).

---

## 5. Imports

### 5.1 Deciding what a file is (Flutter's order)

1. At least 4 bytes, `P` `K` and a third byte of 3 or 5 → **ZIP** (Loop, §5.6).
2. Strict UTF-8 decoding (a failure → "Could not read that file.").
3. The text, with Dart's whitespace trimmed from the start, begins with `{` → **Habits Pen JSON**: the backup reader of §3.2 on the bytes, then §5.3.
4. The first line (to `\r\n` or `\n`) of that trimmed text, lowercased, starts with `date,` and contains neither `habit,` nor `body` → **Loop CSV** (§5.6).
5. Otherwise **Habits Pen CSV** (§5.4–5.5): headers trimmed and lowercased; with `body` and `date` → journal CSV; with `habit` and `date` → habits CSV; otherwise "Unrecognized CSV columns. Expected habits CSV (date,habit,routine,kind,value,note) or journal CSV (date,journal,title,body,mood,tags)."

All importers write to the stage file row by row, under the ceilings of §3.4. A name's ID (routine, habit, journal) is kept in a map whose size those ceilings limit; everything else is looked up in the stage.

### 5.2 The CSV parser (`parseCsvRows`)

Flutter's, run over a `Reader` instead of one string: RFC 4180 over UTF-16 units; one leading U+FEFF dropped; `"` opens a quoted field, `""` inside it is one `"`; `,` ends a field; CR, LF or CRLF ends a row outside quotes; a row whose cells are all blank after trimming is dropped. Fewer than 2 rows → "This CSV file has no data rows."

### 5.3 Habits Pen JSON

After §3.2 has accepted the file (imports keep the limits of §3.4 and of the merge check, §5.7; only Restore goes above them), every ID is replaced with a new random one, links kept: routines, habits (routine IDs mapped, missing ones dropped), entries of mapped habits, day notes, journals (`is_main` kept), journal entries (journal, habit and routine links mapped or cleared), prompts; every `updated_at` is now. **Groups are not imported** (a habit arrives ungrouped), as in Flutter (choice C5, [01 §8](01-charter-and-parity.md#8-agents-choices-told-object-if-you-disagree)); only Restore brings Groups. Label: "Habits Pen JSON".

### 5.4 Habits CSV (label "Habits CSV")

- A row needs a `date` matching `YYYY-MM-DD` and a non-empty `habit` (trimmed); otherwise warning "Skipped row N: invalid date or habit name." (N counts the header as row 1).
- `routine` (trimmed, non-empty): one routine per distinct name, created in order of first appearance (`position` = how many came before; colour `gray`), the name cut to 60. `habit`: one habit per distinct name, cut to 100, `kind` (trimmed, lowercased) and routine from its first row (`check` when missing or unknown), colour `blue`, `position` in order of appearance; its `start_date` and single schedule part (all 7 days) move to the earliest day seen.
- `value`: `yes`/`true`/`done`/`clean` → 100, `no`/`false`/`skip`/`slip` → 0 (after trimming and lowercasing); otherwise `DartNum.tryParse` (below), null or not finite → 0, rounded half away from zero (`DartNum.round`: the whole part, plus one when the rest is 0.5 or more; the `Double` decides, as in Dart, so `0.49999999999999999999` is 1), clamped to 0–100, then any value above 0 is 100 unless the habit is `percent`. No `value` column → 100.
- `note` trimmed, cut to 5,000. The first row for a habit and day wins; later ones are skipped silently. The `group` column of Kotlin's own export is ignored (imports bring no Groups).
- No habit at all → "No valid habit rows found in this CSV file."

**`DartNum.tryParse`** reproduces Dart's `num.tryParse`, checked by running Dart on 21 Dec 2026: whitespace trimmed (Dart's set); `[+-]?` ASCII digits, or `[+-]?0x` hex digits, as a whole number when it fits 64 bits; else a decimal number `[+-]?(digits[.digits?]|.digits)([eE][+-]?digits)?`, or `Infinity`, `-Infinity`, `NaN`. So `0x10` = 16, `1e2` = 100, `+5`, `5.`, `.5`, ` 5`, `00012` parse; `1_000`, `1,5`, `1.5f`, `0x1p3` and non-ASCII digits don't.

### 5.5 Journal CSV (label "Journal CSV")

- A row needs a `date` that is a real day (§8 item 2) and a non-empty trimmed `body`; otherwise "Skipped row N: invalid date or empty body."
- `journal`: empty or `journal` (any capitals) → the main journal; any other name → one new journal per distinct name (cut to 40, not main, `position` = journals made so far + 1, colour `orange`).
- `title` trimmed and cut to 120; the trimmed `body` cut to 50,000; `mood` trimmed and lowercased, kept if one of the 5; `tags` split on commas and Dart's `\s` set (U+0085 is not in it), then `normalizeTags` ([03 §6](03-domain-core-spec.md#6-journal-tags)); `entry_at` = 12:00 UTC on the day.
- No entry at all → "No valid journal rows found in this CSV file."

### 5.6 Loop Habit Tracker (label "Loop Habit Tracker")

- **ZIP:** read through `java.util.zip.ZipFile` on the cached copy (the central directory, as Flutter's reader does; names as ISO-8859-1; stored and deflate only, anything else → "Could not read that file."). Names are compared ignoring capitals: the last entry ending in `checkmarks.csv` and the last ending in `habits.csv` win (Loop writes the top-level files last). No checkmarks → "This ZIP archive does not contain Loop Checkmarks.csv." Entries decode as UTF-8 with U+FFFD for bad bytes (Dart's `allowMalformed`).
- **`Habits.csv`** (optional): per name, the description (else the question), cut to 2,000, and the kind: type `1` or `numerical` → `percent`, else `check`.
- **`Checkmarks.csv`:** fewer than 2 rows → "Loop Checkmarks.csv has no rows."; a first header other than `date` → "This does not look like a Loop Checkmarks.csv file."; the other non-empty headers are the habit names (cut to 100; none → "No habits found in Loop export."). In each row with a `YYYY-MM-DD` date, a cell that parses (`DartNum`) as a finite number ≥ 0 becomes an entry: `percent` → rounded and clamped 0–100, else above 0 → 100, 0 → 0. Each habit starts on its earliest logged day (today if none), all 7 days, `position` = its column order, `kind` from `Habits.csv` or `check`.

### 5.7 Preview and applying

The preview sheet is Flutter's (`import_sheet.dart`, texts word for word): the label; "N routines · N habits · N check-ins · N journals · N journal entries"; "N row(s) skipped due to missing or invalid fields." when there are warnings; **Merge** (the default: "Keeps your existing habits, logs, and journal entries and adds the imported items.") or **Replace all** ("Erases your current habits, logs, and journal entries and replaces them with this file.", then "Tap "Confirm replace" to permanently overwrite your current data.").

| Phone | Merge | Replace all |
|---|---|---|
| Signed in | the checks, the single request and its three outcomes are in [04c §6](04c-accounts-writes-and-privacy.md#6-imports-into-an-account-three-outcomes): the records in the server's shape written from the stage to a private file, measured (≤ 16 MB), sent once; then a manual sync round | same with `"replace"` |
| Guest | first the limit check (choice C11, [03 §7.5](03-domain-core-spec.md#75-limits-by-operation)); then one transaction, copied from the stage: the main journal made if missing; routines, habits, entries, day notes, prompts written `dirty`; the file's main journal maps to the phone's main and is not written; other journals written; journal entries point to their mapped journal or the main one. A day note for a day that already has one replaces it (Flutter) | as Restore (§3.3) without Groups |

Success: "Import complete." Failure while saving on the phone: "Couldn't import the file. Nothing on this phone changed." (choice C12). For an account, that text is used only when the server refused or was never reached; a lost answer has its own (choice C16).

---

## 6. Tests and Checks

| Invariant | Check |
|---|---|
| The shared import cases | `ImportCasesTest` (`:core:importer`, reads `shared/import-cases/` in place): `habits-pen-v2.json` → "Habits Pen JSON", 1 routine, 1 habit, 1 entry, 1 journal entry, every ID new; `habits-sample.csv` → "Habits CSV", 1 routine, 2 habits, 3 entries; `journal-sample.csv` → "Journal CSV", 1 journal, 2 entries (Flutter `import_export_test.dart`) |
| Same results as Flutter on every file | `FlutterAnswersTest`, imports, against the saved answers of [04 §10](04-persistence-and-upgrade.md#10-tests-and-checks): the shared cases plus Loop `.csv` and `.zip` exports and edge files (BOM, CRLF, quotes, value words, Dart number forms, duplicate rows, empty headers, each refusal) parsed by Kotlin; records equal those Flutter's `parseImportBytes` gave, apart from §8's listed differences, which have their own expected outputs. The Loop files stand beside the saved answers in `:core:testing` |
| Backup bytes equal Flutter's | `FlutterAnswersTest`, exports: the same made-up data and a pinned clock give byte-identical backup, habits CSV and journal CSV files (journal ties excepted, §4) |
| A real backup from today's app comes back whole | `FlutterBackupRestoreTest`: backup files written by Flutter's code (version 2, and a version 1 file) restore with every record equal |
| Round trip | `BackupRoundTripTest`: a heavy guest (every table, every field form) → backup → restore on an empty phone → every record equal; a second backup is byte-identical |
| A full phone comes back whole (C5, K8) | `MaximumBackupTest`: 1,024 habits with 128 routines each, 365,000 logged days with notes, 50,000 journal entries of up to 50,000 characters, 60-part and 200-part schedules → save → delete → restore → every record equal; again at 1,100 habits, 400,000 logs and 130 routines (over the limits). On the PC with a 64 MB heap; on the A01 with its real one. The logs alone make 70,080,000 bytes, which Flutter's reader refuses |
| Every rule refuses | `BackupRulesTest`: one file per rule in §3.2 breaking exactly that rule → unreadable; 100, 101 and 128 routine IDs keep their order, 129 are refused; v1 and v2 files; the same file with no BOM and one is equal, with two unreadable |
| Ceilings hold before memory is taken | `HostileFileTest`: one file per line of §3.4 at the ceiling and past it (17 levels, a 2 MiB text, `1e999999999`, 50,001 short journal rows, 2,000 Loop columns, a ZIP that unpacks to 1 GB, one that lies about its sizes, an encrypted one), each with a 64 MB heap; cancelled at a random row |
| "Saved" is only said when true | `BackupSaveTest`: a provider that drops the last bytes, one that can't be read back, a full disk |
| Nothing stays behind | `StageCleanupTest`: closed, finished, failed, stopped, wiped |
| All or nothing | `RestoreFailureTest`, `ImportFailureTest`: a failure forced on the last row leaves the dump unchanged |
| Big files stay small in memory | on the A01: `MaximumBackupTest`'s file, a broken copy of it and a cancelled restore finish without Android closing the app and without a pause above 100 ms ([stage-f-compare.md §3](stage-f-compare.md#3-what-else-is-measured)) |
| Exports | `CsvExportTest`: Flutter's escaping cases (`'=cmd`, `'+note`, `'@title`, `'-body`, quotes, newlines), BOM, CRLF, sort orders, names of routines and journals that aren't live |
| Numbers like Dart | `DartNumTest`: every form in §5.4 with Dart's answer; rounding of 0.5, 2.5, 99.5, 100.5, −0.4, 0.49999999999999994 and 0.49999999999999999999; `1e999999999` and `1e-999999999` are 0; 200 zeros and a 5 are 5 |
| No storage permission | G9 merged-manifest allowlist |

---

## 7. Texts

All from Flutter, word for word, except C12, C18 and the ceilings of §3.4 (C11).

| When | Text |
|---|---|
| A file that isn't a readable backup | "This file isn't a Habits Pen backup this app can read." |
| A backup over the limits (information, not a refusal) | §3.2 |
| Saved, or saved but not checked; not enough free space | §2 |
| No picker · provider failure | "No app on this phone can pick files." · "Couldn't read that file. Try again, or save it to the phone first." |
| Restore failed | "Couldn't restore the backup. Nothing on this phone changed." |
| Backup save failed (guest Settings) | "Couldn't save the backup file. Try again." |
| CSV save failed | "Could not save the file." |
| Import: file can't be read | "Could not read that file." |
| Import refusals | §3.4, §5.1–5.6; for an account also [04c §6](04c-accounts-writes-and-privacy.md#6-imports-into-an-account-three-outcomes) |
| Import done · import failed (C12) | "Import complete." · "Couldn't import the file. Nothing on this phone changed." |

---

## 8. Differences from Flutter

Told choices first; every other difference only stops something Flutter would have stored incorrectly.

1. **C11, limits on a guest's Merge:** Flutter added a file to a guest phone without checking the limits, so a guest could pass 512 active habits and then couldn't move into an account (`guest_merge.dart` checks 1,024 and 512 there). Kotlin checks the merged result with the `limits` rules inside the transaction and shows the first refusal's text ([03 §7.3](03-domain-core-spec.md#73-refusal-texts)); nothing changes.
2. **Impossible dates are skipped.** Both CSV importers accepted any `YYYY-MM-DD` (`2026-02-30` was stored as a day that doesn't exist, with Dart moving its `entry_at` to 2 March). Kotlin skips such a row with the row's usual warning; a day must be real and within 2000–2100, as everywhere else ([03 §4](03-domain-core-spec.md#4-days-times-and-the-clock)). A row dated after tomorrow is skipped the same way, CSV and Loop alike: the backup format refuses such a day, so a phone that stored it could not restore its own backup. A U+0000 in a CSV cell is dropped.
3. **Cuts count characters.** Flutter cut names, notes and bodies at UTF-16 units, which could split an emoji in two; Kotlin cuts at code points (`takeCodePoints`), the server's measure.
4. **Journal CSV tags** go through `normalizeTags`: at most 10 (Flutter kept any number, which the server refuses) and every leading `#` removed (Flutter removed one, so `##tag` was lost).
5. **Loop columns keep their own position.** Flutter dropped empty header names before matching cells to habits, so an empty name in the middle would shift every later column; real Loop files only end with one empty header, which both read the same.
6. **Ceilings Flutter lacked** (§3.4); a failed save deletes its half-written file.
7. **C12:** an import that fails while saving shows a plain sentence instead of the raw error text.
8. **K8, C18:** a backup restores at any size and above the limits; Flutter refused more than 50 MB, more than 100 routine IDs on a habit, more than 60 schedule parts and anything over the limits. A Kotlin backup past one of these can't be restored by Flutter.

**Kept as Flutter, on purpose:** Habits Pen JSON imports drop Groups; an imported day note replaces the phone's note for that day; the backup file isn't encrypted (the warning says so).

### Choices told

| ID | Choice (object if you disagree) |
|---|---|
| **C11** | **Merge** from a file on a guest phone obeys the same limits as everything else; a file that would go over is refused and nothing changes (§8 item 1). A file with more check-ins, journal entries or habits than an account may hold is refused while it is read (§3.4). |
| **C12** | An import that fails while saving says "Couldn't import the file. Nothing on this phone changed." instead of showing the program's error text. |
| **C18** | After saving a backup the app opens the file again and compares it before it says "Backup file saved." If the storage app doesn't allow that, it says the file wasn't checked (§2). |

No questions for the owner. Restoring above the limits is the owner's decision K8.
