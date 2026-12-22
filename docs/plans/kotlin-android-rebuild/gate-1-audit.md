# Gate 1 architectural audit of the Kotlin Android rebuild

**Verdict — FAIL.** Resolve the six critical findings before Step 5. The review found **6 critical, 12 high-priority and 6 minor issues** across Steps 1–4.

Reviewed 22 December 2026 against `main` at `9823683`, Flutter `4.1.0+42` (`com.habitspen.app`). This is a review of a proposed Kotlin design. The failure scenarios describe what the design permits. The verification section distinguishes reproduced results from risks that still need implementation or device tests.

## Handoff to Claude

Read this review alongside the blueprint before continuing the rebuild. For each finding, check the cited source at the baseline and against the current branch. Record the disposition, the affected specification and how the proposed fix will be tested. Keep the finding IDs stable so a follow-up review can trace the decisions. A proposal here does not constitute owner approval to change product behaviour, scoring, existing ADRs or the glossary.

### Gate 1 exit criteria

- [ ] **C1 — Account isolation.** Conflicting credentials, a server change or a rollback cannot authorize another account's data.
- [ ] **C2 — Guest recovery.** Each interruption point during a guest move preserves recoverable records and prevents an automatic wipe.
- [ ] **C3 — Exclusive writes.** Suspension, cancellation and concurrent entry points cannot interleave database transactions or snapshot publication.
- [ ] **C4 — Privacy.** Lock changes immediately protect every widget and watch surface, including during startup and recovery.
- [ ] **C5 — Restorable backups.** Every supported dataset can be saved and restored without losing records.
- [ ] **C6 — Scoring history.** The owner has resolved the historical consequences of schedule compaction, and tests cover existing long schedules and the server cutoff.

### Reading the references

Line numbers refer to `9823683`. Paths beginning with `lib/` are relative to `frontends/mobile/`. Other source paths start at the repository root. The audit IDs C1–C6 below are separate from the blueprint's numbered product choices.

| Reference | Blueprint file |
|---|---|
| 01 | [Charter and parity](01-charter-and-parity.md) |
| 02 | [System architecture](02-system-architecture.md) |
| 02b | [Coding standards](02b-coding-standards-and-slop-ban.md) |
| 03 | [Domain core](03-domain-core-spec.md) |
| 03b | [Scoring, routines and Groups](03b-domain-rules-spec.md) |
| 04 | [Persistence and upgrade](04-persistence-and-upgrade.md) |
| 04b | [Backup, export and import](04b-backup-export-import.md) |
| Rebuild ADRs | [0001 Cutover](adr/0001-directory-and-cutover.md), [0002 SQLite](adr/0002-sqlite-persistence-engine.md), [0003 Network](adr/0003-networking-and-serialization.md), [0004 Wiring](adr/0004-dependency-injection.md), [0005 Navigation](adr/0005-navigation-and-state.md), [0006 Text](adr/0006-text-follows-flutter.md), [0007 Flutter SQL](adr/0007-sql-ported-from-flutter.md) |

## CRITICAL — Resolve before Step 5

### C1. A Flutter rollback can mix two accounts' private data

**Blueprint** — 04 §6.2 lines 183–190 and §6.3 line 201. ADR 0001 rules 8 and 12, lines 18–22. ADR 0003 rule 6, line 12.

**Evidence** — `lib/app_controller.dart:365–373` accepts a token alongside a stored email. Lines 773–782 distinguish accounts by server and user ID at login. Lines 854–877 store account metadata and credentials separately. Lines 893–900 clear Flutter's own token. `lib/data/sync_service.dart:408–436` sends dirty records with the active session.

1. Alice upgrades to Kotlin. Her token moves into Kotlin's separate secure store.
2. An emergency higher-version Flutter release takes over the same installation.
3. Bob signs into Flutter. His account replaces the local contents. Flutter has no way to clear Alice's Kotlin token.
4. Kotlin ships again. Step 2 of the migration prefers any existing Kotlin token and deletes the Flutter credentials.

The phone can now hold **Bob's database paired with Alice's session**. A change of self-hosted server also risks sending a credential to the wrong destination.

**Fix and test** — Bind credentials to the normalized server and stable account ID. Reconcile conflicting stores before cleanup. Block authenticated sync while the identity is uncertain, preserve unsynced rows and require sign-in when necessary. Exercise Flutter → Kotlin → Flutter → Kotlin with distinct accounts, server addresses and dirty records. Verify the destination and account for every upload.

### C2. An interrupted guest move can erase the guest's history

**Blueprint** — 01 §6.5 GU-04/GU-05 lines 217–219. 04 §§3.1, 6.2 and 7 lines 68–72 and 195–209.

**Evidence** — `lib/app_controller.dart:795–818,840–849` starts the move and clears guest mode before lines 854–870 store the destination identity and token. Lines 773–782 wipe when the account cannot be matched. `lib/data/local_db.dart:1274–1287` changes upload flags and sync state during preparation.

Android can stop Flutter after the guest transaction commits but before login finishes. A real v9 file can contain the guest's records and `guest_move=1` with no `mode`, `user_id`, `user_email` or token. Treating that as an ordinary signed-out installation lets a subsequent login fail the same-account check and wipe the records.

**Fix and test** — Recognize the incomplete move before normal login or wipe logic. Persist the intended server and account atomically with preparation for new moves. Provide recovery for old files without that identity, preserving the records until the destination is confirmed. Simulate process death after each commit and credential write, including moves to both new and existing accounts.

### C3. The dispatcher alone cannot guarantee exclusive writes

**Blueprint** — 02 §§5.2–5.3 lines 159–178. ADR 0004 lines 11–19. 04 §6 line 162. 04b §3.3 line 75.

**Evidence** — `lib/data/local_db.dart:451–462,1323–1367` uses synchronous transaction bodies. `lib/data/sync_service.dart:481–494` applies acknowledgements, changes and the cursor in one transaction.

A coroutine using `Dispatchers.IO.limitedParallelism(1)` can suspend and let another operation run on the same writer. Migration hooks, parsing and reader coordination all create opportunities for suspension. A second `BEGIN IMMEDIATE` on an active connection produced a nested-transaction error in a local SQLite check. [Kotlin documents the distinction between parallelism and mutual exclusion](https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines/-coroutine-dispatcher/limited-parallelism.html).

**Fix and test** — Use a store-owned mutex or serialized command loop. Keep SQLite transaction bodies non-suspending, network calls outside the lock and commit plus publication under one owner. Serialize open, wipe, restore and account changes. Document the reader/writer lock order. Pause and cancel competing operations at each boundary and assert that the database, published snapshot and cursor agree.

### C4. App Lock changes can fail to reach widgets and the watch

**Blueprint** — 01 §1 K6 line 22 and §6.7 W-L line 245. 02 §5.6 line 201. 04 §3.1 lines 62–85, §4 line 95 and §8.2 lines 233–246.

**Evidence** — `lib/data/local_db.dart:490–499` treats metadata as bookkeeping. Flutter separately notifies listeners and updates privacy in `lib/app_controller.dart:680–702`. Appearance changes also notify listeners at lines 615–647.

04 §4 excludes all metadata from `ChangeSet`. Section 8.2 includes changed metadata keys and requires a new snapshot. A literal implementation of §4 could enable App Lock in SQLite while a widget still displays the previous habits. The widget/watch privacy opt-in has no defined key in the metadata inventory.

**Fix and test** — Separate observable account, mode, privacy, appearance and fold changes from internal cursor and acknowledgement bookkeeping. Publish observable changes immediately. Define the opt-in key, default it off and clear it across account changes. Hide details and refuse ticks while opening, unavailable, signed out or uncertain about privacy. Verify an already visible widget updates when lock or opt-in changes, even without an Activity.

### C5. The app can save a backup it cannot restore

**Blueprint** — 04b §2 line 30, §3.1 lines 43–48, §3.2 lines 63–64 and §6 lines 159–162.

**Evidence** — `lib/data/backup.dart:35,120–184,245–248` writes indented JSON and rejects input above 50 MiB. `lib/core/models.dart:582–589` defines the entry fields. `lib/ui/settings_guest.dart:290–294` reports success when writing finishes. `backend/app/config.py:54–57` allows 365,000 logged habit-days.

| Size calculation using a UUID, ten-character day, zero value, empty note, 13-digit timestamp and deleted=false | Bytes |
|---|---:|
| Approximate indented row including separation | 192 |
| 365,000 rows, before journals and other tables | 70,080,000 |
| Maximum readable backup | 52,428,800 |
| Excess | **17,651,200** |

A guest can see “Backup file saved”, delete local data and later learn that the file cannot be read. The calculation uses the specified representation. A maximum-size device round trip remains outstanding.

**Fix and test** — Design a bounded-memory writer and reader that round-trip the maximum supported dataset. Preserve readers for v1 and v2 files. Until then, detect an unreadable output before claiming success. Save a maximum dataset, restore it on an empty phone and compare every record, including long notes and journals.

### C6. Schedule compaction can rewrite historical scores

**Blueprint** — 03 §9 choice C8 line 314. 03b §2.2 rule 1 line 76 and §2.3 lines 92–101.

**Evidence** — `backend/app/services/scoring.py:42–52,173–217` uses the first remaining mask for earlier dates and eventually drops old segments. `backend/app/routers/habits.py:306–310` passes `store.latest_day()`, defined as UTC tomorrow in `backend/app/services/store.py:129–132`. `backend/app/schemas.py:576` caps schedules at 60. `backend/app/routers/sync.py:169–174` validates before applying. `lib/ui/habit_form_screen.dart:375–389` saves weekday edits without compaction.

**Reproduced with the backend functions.** For 61 weekly segments starting 6 January 2025 with masks alternating 1 and 2, the first Monday changes from due to unscheduled. An unlogged habit can disappear from that day's score denominator. A separate 61-segment case changed 12 December 2016 from due to unscheduled when the cutoff reference advanced from 22 to 23 December 2026.

To reproduce the cutoff case, set the first four starts to 6, 15, 22 and 23 December 2016 with masks 1, 2, 3 and 127. Continue weekly from 30 December with masks 1 and 127 alternating until there are 61 segments. Use 6 December as the habit start. Compare both reference dates.

A Flutter guest can already have more than 60 segments. Compacting only on the next edit leaves the first upload or restore exposed to rejection. The backup reader also rejects those schedules in `lib/data/backup.dart:512–517`.

**Fix and test** — Obtain an owner decision on historical changes. Preserve original schedules during recovery, cover existing overlength installations and specify the exact cutoff when claiming REST parity. Add generated fixtures comparing due days and scores before and after compaction, including a UTC boundary. Preserve the existing scoring implementations and never hand-edit shared scoring fixtures.

## HIGH — Tighten before implementation

### H1. A migration safety copy can block same-day retries

**Blueprint** — 04 §§5.1–5.3 lines 111–125 and §5.5 line 155. **Evidence** — `lib/data/local_db.dart:240–257,451–462` rolls back a failed migration, leaving the starting version unchanged.

A completed copy followed by a failed migration leaves the same destination name, such as `habits-v8-20261222.db`, for the next attempt. [SQLite VACUUM INTO](https://www.sqlite.org/lang_vacuum.html) rejects a non-empty destination. An interrupted copy can itself be incomplete.

**Fix and test** — Use unique temporary files, validate the copy, finalize it atomically and reuse only a verified copy of the correct source. Preserve the last good copy. Retry on the same day after interruption both during copying and immediately after copying.

### H2. The WAL preservation test can fail after safe recovery

**Blueprint** — 04 §2 lines 25–37, §5.1 lines 107–117 and §10 line 266. **Evidence** — `lib/data/local_db.dart:166–176` opens Flutter's database in WAL mode with NORMAL synchronization.

The test expects byte-identical database, WAL and shared-memory files after failed opening. Recovery can rebuild the shared-memory index. The last connection closing can checkpoint the WAL and remove both sidecars. [SQLite describes these lifecycle operations](https://www.sqlite.org/wal.html).

**Fix and test** — Verify committed rows, unsynced flags, cursor and metadata after reopening with uncheckpointed changes. If a failure case requires exact original bytes, preserve the closed file set before writable open. Test corrupt, newer-version and mismatched files separately from valid crash recovery.

### H3. Retiring the Flutter reader with the old app abandons late upgrades

**Blueprint** — 01 §8 choice C4 line 263, 02b §7 X3 line 239 and ADR 0001 rule 8 line 18. **Evidence** — `frontends/mobile/pubspec.lock:174–181` and `lib/app_controller.dart:83–129` identify the shipped storage version and entries.

The reader's exception expires when the Flutter source is removed, potentially two weeks after full rollout. A phone offline for a month can jump directly from Flutter to a later Kotlin build. The emergency rollback route also depends on this reader.

**Fix and test** — Give migration support a lifetime independent of the old application's source. Keep the reader, database migrations and sanitized fixtures for every supported direct upgrade. Run skipped-version upgrades against later releases.

### H4. Temporary credential failures can trigger permanent deletion

**Blueprint** — 04 §§6.1–6.3 lines 179–201. **Evidence** — `lib/app_controller.dart:88–95,110–128`, `backend/app/security.py:66–69` and `frontends/mobile/pubspec.lock:174–181`.

Three temporary failures become permanent deletion. Background starts can consume those attempts. Cleanup deletes aliases by prefix. A device ID without a session is legitimate after sign-out and lacks an explicit migration outcome. Only the device ID uses 24 random bytes. The server generates the token from 32 bytes.

The installed 11.2.0 plugin's default algorithms, storage names, wrapped-key identifier and alias agreed with the main format description. The recovery policy is the concern.

**Fix and test** — Keep the session token opaque. Migrate the device ID independently. Require a successful [persistent commit](https://developer.android.com/reference/android/content/SharedPreferences.Editor#commit()) and verified readback before cleanup. Delete only explicitly owned aliases. Retain legacy material during temporary failures. Test device-ID-only, failed commit, repeated background starts and recovery after restart.

### H5. A valid habit in 101–128 routines cannot round-trip

**Blueprint** — 04b §3.2 line 63 and 03 §7.1 line 230. **Evidence** — `backend/app/schemas.py:243`, `backend/app/config.py:51`, `lib/data/repository.dart:749–765` and `lib/data/backup.dart:125–133,506–511`.

Flutter can assign and export all memberships. The backend's actual HabitIn validator accepted 101 and 128 IDs. Flutter's backup reader and the blueprint cap the list at 100.

**Fix and test** — Align the reader with 128. Round-trip 100, 101 and 128 memberships in order and reject 129.

### H6. Restore, Merge and server limits disagree

**Blueprint** — 03 §§7.1–7.2 lines 229–255 and 04b §§5.7, 8 lines 145–146, 191–199.

**Evidence** — `backend/app/config.py:34,47–61,79`, `backend/app/services/importer.py:27–35,113–148`, `backend/app/services/store.py:433–452`, `deploy/nginx-habits-api.conf:199–209`, `lib/app_controller.dart:523–568` and `lib/data/guest_merge.dart:190–207`.

| Operation | Gap |
|---|---|
| Restore | Allows up to 3,072 live habits when active habits stay within 512. The server permits 1,024 total. Flutter guest Merge can already exceed that ceiling. |
| Signed-in import | The picker accepts 50 MiB. The outgoing serialized request has a separate 16 MiB limit. |
| Journal CSV | No early stop at 50,000 entries. |
| Habit logs | The server counts stored rows, including deletion markers, toward 365,000. Local ticks and the guest fit check omit this test. |
| Devices | The inventory omits the server's 16-device limit. |

**Fix and test** — Document limits by operation, including edits, guest moves and Replace all. Check serialized request bytes separately from input bytes. Distinguish live and stored counts. Test each boundary and define non-destructive recovery for existing over-limit Flutter installations.

### H7. Lost import responses make retries unsafe

**Blueprint** — 04b §5.7 lines 141–148 and §8 choice C12 line 206. **Evidence** — `lib/app_controller.dart:504–523`, `lib/data/api_client.dart:659–666`, `backend/app/routers/imports.py:38–51` and `backend/app/services/importer.py:193–215,227–231`.

Import commits on the server before the response arrives. The phone then syncs separately. A lost response can make a committed Merge appear unsuccessful. Retrying generates fresh IDs and can duplicate records. Repeating Replace all can erase intervening changes.

**Fix and test** — Distinguish confirmed success, definite rejection and unknown outcome. Reconcile through sync before suggesting another import. Avoid automatic retries after ambiguous failures. A full deduplication guarantee would require server support. Test response loss immediately after commit and a successful import followed by a failed sync.

### H8. File byte caps leave parser memory unbounded

**Blueprint** — 04b §§3.2, 5.1–5.6 lines 56–57 and 106–137. **Evidence** — `lib/data/importers/csv_importer.dart:9–58,228–298`, `lib/data/importers/loop_importer.dart:26–71`, `lib/data/importers/zip_reader.dart:23–60` and `lib/data/backup.dart:325–349`.

The 50 MiB byte cap and 365,000 check-in ceiling leave several allocation paths uncontrolled. Even 50,001 short journal CSV rows can fit in approximately 700 KB.

| Input | Enforce while reading |
|---|---|
| JSON | Nesting, token sizes, unknown-field skipping and bounded uniqueness tracking |
| CSV | Field length, columns, rows, retained warnings and early journal-entry limits |
| Loop | Habit columns, metadata rows and IDs created before parsing check-ins |
| ZIP | Entry count, central-directory resources, supported methods and actual cumulative bytes decompressed |
| Numbers | Bounded parsing work before decimal conversion |

**Fix and test** — Apply limits before allocating large collections. Retain a warning count and a small sample. Stage large previews on disk. Reject malformed or unsupported archives consistently. Measure peak memory on the A01 during large valid files, invalid files and cancellation.

### H9. The A01 memory estimate omits major allocations

**Blueprint** — 03b §2.4 lines 107–110, 04 §§8.1 and 9 lines 224–229 and 252–254, ADR 0003 rule 4 line 10.

**Evidence** — `lib/data/repository.dart:410–440,587–630`, `lib/core/models.dart:561–576`, `backend/app/config.py:49–60`, `backend/app/schemas.py:321` and `backend/app/routers/sync.py:71,224–251`.

| Potential retained data | Upper-bound calculation |
|---|---|
| Streak arrays including archived habits | 1,024 × 3,661 × 2 arrays × 2 bytes = 14,995,456 bytes, twice the stated estimate |
| Notes in 64 cached day views | 64 × 512 × 5,000 = 163,840,000 code points. Even single-unit text can take roughly 156–313 MiB before object overhead. |
| One 1,000-revision journal-heavy sync page | Up to 50 million body code points before additional stale rows and other fields |

These are capacity calculations, not observed heap use. Clearing only the current snapshot can leave older caches reachable from ViewModels or background work. In-flight computations can repopulate a cache immediately after trim.

**Fix and test** — Keep notes out of scoring caches. Budget by retained bytes. Give caches a bounded owner and reject results from before a trim. Stage or stream large sync records. Measure peak and retained heap through repeated trims with collectors holding old snapshots. No Kotlin memory leak has been confirmed.

### H10. Snapshot patching misses note-only and compound edits

**Blueprint** — 04 §8.2 lines 233–246. **Evidence** — `lib/data/repository.dart:281–313,1034–1048,1073–1092` and `lib/data/local_db.dart:842–847`.

A note edit can leave the numerical value unchanged. SQLite reported one changed row in a local check. Flutter invalidates the day view anyway. The blueprint tracks pairs whose value changed and leaves entry-note invalidation unclear. Habit deletion also changes logs and linked journal entries in the same transaction.

**Fix and test** — Represent entry-note and value changes separately. Combine invalidations for the whole transaction, with full reload taking precedence. Compare patched and freshly loaded snapshots after note-only edits, habit or Group deletion and mixed sync pages.

### H11. An unattended upgrade can lose reminders

**Blueprint** — ADR 0001 rules 9–10 lines 19–20. 02 §§5.3–5.5 lines 178–195. 04 §6 lines 162–167.

**Evidence** — `lib/main.dart:39–49` defers reminder setup. `lib/data/reminders.dart:239–320,917–971,1003–1020` plans from habits and routines, reconciles alarms and computes the next local occurrence.

Upgrade runs before the first snapshot and exposes only metadata through its hook. Planning needs habit and routine records. Clearing the plugin list before replacement succeeds removes the retry signal. An unattended receiver has a short window, even with [Android goAsync](https://developer.android.com/develop/background-work/background-tasks/broadcasts).

**Fix and test** — Persist a pending migration marker before cancellation. Load the minimum planning data, reconcile and verify alarms, then remove the old list and clear the marker. Arrange resumable work if the receiver cannot finish promptly. Kill the process between phases, test automatic updates without launching the Activity and specify behaviour for missing and repeated local hours during daylight-saving changes.

### H12. Glance may violate the blanket transitive Room ban

**Blueprint and repository evidence** — `02-system-architecture.md` §6 lines 219–235 mandates Glance and rejects Room transitively. `02b-coding-standards-and-slop-ban.md` §1 G5 line 17 and `adr/0007-sql-ported-from-flutter.md` checks line 38 enforce the ban.

AndroidX's [Glance build](https://github.com/androidx/androidx/blob/androidx-main/glance/glance-appwidget/build.gradle) uses WorkManager. The [WorkManager build](https://github.com/androidx/androidx/blob/androidx-main/work/work-runtime/build.gradle) uses Room runtime internally. That dependency path may block widget builds. The exact selected versions have yet to be resolved.

**Fix and test** — Ban direct Room persistence and Room access to `habits.db`. Review necessary framework-internal dependencies individually. Resolve the actual release graph, inspect startup initializers and measure per-ABI download size and cold start before finalizing Glance.

## MINOR — Correct during the next documentation pass

### M1. In-memory tests cannot reproduce the production database setup

**Blueprint** — 02b §3.8 line 149, 03b §5 line 223 and 04 §2 lines 26–31. **Evidence** — `lib/data/local_db.dart:172–178`.

SQLite 3.50.4 returned `memory` when asked to enable WAL in memory. An independent reader saw no tables. [SQLite documents separate in-memory databases](https://www.sqlite.org/inmemorydb.html).

**Fix** — Use isolated temporary files for production-style two-connection integration tests. Keep single-connection unit tests in memory.

### M2. Class limits encourage forwarding boilerplate

**Blueprint** — 02b §§2, 4 and 6 lines 38–40, 158–191 and 216–229. ADR 0003 rule 2 line 8 and alternatives line 18. **Evidence** — `lib/data/api_client.dart:373–667` and `lib/data/local_db.dart:613–1505`.

One hand-written API class with a method per endpoint conflicts with the 15-function class limit, which includes private functions. The store and database face similar pressure.

**Fix** — Permit cohesive endpoint groups and table-specific files. Allow a documented exception for simple public entry points when splitting would add forwarding layers. Keep method complexity checks.

### M3. The initial module count adds build work before the first screen

**Blueprint** — 02 §§2–4 lines 22–56 and 99–135. 02b §4 lines 158–177. **Evidence** — `lib/core/groups.dart:1–76` and `lib/data/repository.dart:14–31`.

About 27 modules before Wear, a custom module-table parser and 14 custom lint checks create substantial maintenance work. Groups and Limits are small candidates for packages in a shared pure-domain module. Module count alone cannot establish APK or cold-start regressions.

**Fix** — Start with cohesive boundaries around model, domain, database, network, data and Android features. Split further when dependencies or reuse justify it. Retain constructor injection and measure build time, APK size and cold start independently.

### M4. Flutter accepts a leading UTF-8 BOM in JSON

**Blueprint** — 04b §3.2 line 57. **Evidence** — `lib/data/backup.dart:244–250`.

Flutter decodes UTF-8 before decoding JSON. [Dart's UTF-8 decoder](https://api.dart.dev/dart-convert/Utf8Decoder/convert.html) consumes a leading byte order mark. Rejecting it changes compatibility.

**Fix** — Consume one leading UTF-8 BOM. Add a Flutter/Kotlin comparison for a valid file with and without it, retaining strict handling of malformed UTF-8.

### M5. Thirty-six scoring fixtures have no name

**Blueprint** — 03b §5 lines 220–221. **Evidence** — `shared/scoring-cases.json:10–24` and `backend/tests/test_scoring_cases.py:21–32`.

Programmatic inspection found no `name` in the 24 `one_decimal` or 12 `is_success` cases. A runner requiring a name for each case will fail.

**Fix** — Use the name when present, otherwise a stable group and index with an optional note. Keep the generator authoritative.

### M6. Group ordering and historical timezone parity have exceptions

**Blueprint** — 03b §§1 and 4 lines 11–15 and 210–212. ADR 0006 lines 22–23.

**Evidence** — `lib/data/local_db.dart:615–638` uses SQLite ordering, `frontends/browser/src/lib/groups.ts:45–54` uses locale-aware ordering and `backend/app/routers/groups.py:68,113` orders lowercase names first. `lib/core/dates.dart:21–35,50–55` calculates calendar weekdays in UTC. `frontends/browser/src/lib/habits.ts:30–43` constructs local dates.

Equal-position Groups can sort differently, as the [Step 3 log](../../logs/work/2026-12/2026-12-20-kotlin-rebuild-step-3-domain-core.md) records. With Node set to `Pacific/Apia`, the web function treated 30 December 2011 as Saturday after a skipped local date. The backend calendar considered it Friday. A Friday-only schedule produced different answers.

**Fix** — Test tied Group positions, skipped dates and timezone changes. Preserve current scoring behaviour and refer cross-copy disagreements to the owner.

## What passed review

- Application ID and database path match Flutter. See `frontends/mobile/android/app/build.gradle.kts:68`, `lib/main.dart:39–45` and `frontends/mobile/android/app/src/main/kotlin/com/habitspen/app/MainActivity.kt:245–248`.
- Reconstructing v9 from `lib/data/local_db.dart:194–445` matched all nine tables, column affinities, defaults, nullable text primary keys and four explicit indexes in 04 §3. WAL and NORMAL match lines 166–176. The three meanings of `known` match lines 154–159.
- Existing appearance and fold keys match `lib/app_controller.dart:175–190,279–304,385–397`. The default plugin format matches the installed source, subject to H4's recovery concerns.
- The ordinary scoring formula, rounding, streak and window rules agree with `backend/app/services/scoring.py:42–150` and `lib/core/scoring.dart:40–153`. The timeline and Current rules agree with `lib/data/routine.dart:90–159,194–234`. Groups remain separate from Routines.
- Retain bundled SQLite with Flutter SQL under ADR 0007, which supersedes the Room parts of ADR 0002. Keep constructor injection and the lightweight HTTP approach. H12 concerns the framework's own dependencies.

## Verification and limits of this review

| Read-only check at the audit baseline | Result |
|---|---|
| Local SQLite 3.50.4 reconstruction from Flutter DDL | Matched v9 tables, columns and indexes |
| Backend generator compared with the shared fixture | 105 of 105 matched |
| Applicable web functions against shared scoring examples | 67 of 67 passed |
| Web routine timeline and Current selection | 9 plus 11 passed |
| Backend HabitIn validation | 101 and 128 memberships accepted, 61 segments rejected |
| Compaction and reference-day comparison | Both historical differences reproduced |
| SQLite in-memory WAL, independent reader, nested transaction and note-only change checks | Reproduced the behaviours in M1, C3 and H10 |
| Backup serialization size | Calculated from representative indented entry bytes |
| Installed flutter_secure_storage 11.2.0 | Inspected Android defaults and storage implementation |
| Original audit working tree | Clean |

There was no Kotlin application under `frontends/android/` at the baseline. The review did not measure APK size or heap use, execute Android Keystore migration, run a full phone upgrade or run the Flutter test suite. Verify those on the A15 and the 32-bit A01 when builds exist. Revisit the six exit criteria before continuing with the Step 5 design.
