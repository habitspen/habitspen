# Gate 1 resolution: what was decided for each of the 24 findings

Written 22 Dec 2026 on branch `docs/kotlin-gate-1-audit`, answering the [Gate 1 audit](gate-1-audit.md) (verdict FAIL). The audit is left as written; this file holds the outcome under the same IDs, so a follow-up review can compare them one by one.

**Status: all 24 findings are answered in the specifications. None was rejected.** No Kotlin code exists yet, so this resolves the *design*. What was checked today is marked ✔; every other check named here is a test the implementation must pass before its step is done. Whether Gate 1 is passed is for the follow-up review to say.

Owner decisions taken for it (22 Dec 2026): **K7** never change the past, **K8** restore it all, **K9** pointer lines on ADRs 0001–0004 ([01 §1](01-charter-and-parity.md#1-charter)).

**Scope narrowed the same day (K10):** the first Kotlin version holds only what Flutter `4.1.0+42` has. Findings about widgets or the watch (C4's widget half, H12) can't occur in it; their answers wait in [after-the-first-version.md](after-the-first-version.md). The import answer (H7) was made simpler. Everything else stands.

---

## 1. Exit Criteria

| Criterion | How the design meets it | Proven by |
|---|---|---|
| **C1** Account isolation | a token is stored with its server and account and used only when both match the data; an unproven token may only ask whose it is | `IdentityMatrixTest`; A15 run Flutter → Kotlin → Flutter → Kotlin |
| **C2** Guest recovery | an unfinished move is recognised before any log-in or wipe; every wipe needs a named reason | `GuestMoveCrashTest` |
| **C3** Exclusive writes | one lock held from `BEGIN` to publication; transaction bodies can't suspend | the compiler; `WriteGateTest` |
| **C4** Privacy | the first version has no widgets or watch; reminders show what they show today; lock settings always publish | `MetaKeyTest`, App Lock tests |
| **C5** Restorable backups | no size limit; rows go through a file on disk; "saved" only after comparing | `MaximumBackupTest`, `BackupSaveTest` |
| **C6** Scoring history | owner's decision K7; only shortening that changes no day | ✔ `long_schedules` fixtures pass in the backend; `ShortenScheduleTest` |

---

## 2. Critical

| ID | Checked today | Decision | Where |
|---|---|---|---|
| **C1** | ✔ in the cited code: `start()` accepts any token beside any stored email; Flutter can't clear Kotlin's store | `StoredSession(server, userId, token, checked)`; Flutter's token is a candidate until `GET /api/auth/me` names the account in `meta`; requests take the session as a parameter; no redirects; mismatch → signed out, rows kept | [ADR 0008](adr/0008-session-bound-to-its-account.md), [04c §1](04c-accounts-writes-and-privacy.md#1-sessions-and-whose-data-this-is) |
| **C2** | ✔ `_startGuestMove` commits before `_finishLogin` writes the identity key by key and the token last | Kotlin saves the session, then one transaction with preparation and identity. Files Flutter left: back to guest when the account is unknown or nothing of it arrived, else tied to that account. `account_deleted` during a move keeps the guest's rows | [04c §2–§3](04c-accounts-writes-and-privacy.md#2-a-guests-move-into-an-account) |
| **C3** | ✔ a nested `BEGIN IMMEDIATE` fails; Kotlin's documentation promises order only between suspensions | `WriteGate`: `turn` (can't suspend) and `exclusive` (open, upgrade, restore, wipe, account change); network outside; gate before reader; `epoch` stops late answers | [ADR 0009](adr/0009-write-gate.md), [04c §4](04c-accounts-writes-and-privacy.md#4-the-write-gate) |
| **C4** | ✔ 04 §4 and §8.2 contradicted each other | every `meta` key is observable or bookkeeping, and lock settings are observable. What widgets may show is on hold with them (K10) | [04c §5](04c-accounts-writes-and-privacy.md#5-two-kinds-of-meta-keys), [later §2](after-the-first-version.md#2-home-screen-widgets) |
| **C5** | ✔ 192.0 bytes per entry, 70,080,000 for a full account. ✔ on the PC: 365,000 rows staged in 4.4 s and copied in 0.5 s, a failed copy left the old rows | the 50 MB limit is gone for backups; `StageDb`; v1 and v2 still read; bytes still equal Flutter's; saved file compared before success is claimed. K8: over the limits restores too | [ADR 0011](adr/0011-large-files-staged-on-disk.md), [04b §2–§3](04b-backup-export-import.md#3-the-backup-file) |
| **C6** | ✔ both historical changes reproduced with the server's functions. ✔ the steps kept: 1,500 random schedules, no day changed | K7. The two steps that change days are not ported, so there is no cutoff date to agree on and no claim of equality with the website. Habits already over 60 parts are kept, backed up, shortened before upload or held back and listed. Fixtures: 7 generated cases, no scoring code changed | [03b §2.3](03b-domain-rules-spec.md#23-schedules-normalize-change-shorten) |

---

## 3. High

| ID | Checked today | Decision | Where · test |
|---|---|---|---|
| **H1** | ✔ `VACUUM INTO` an existing file: "output file already exists" | random temporary name, check, sync, rename; reuse only a checked copy of the same content; the last good one stays | [04 §5.2](04-persistence-and-upgrade.md#52-the-upgrade-copy) · `UpgradeCopyTest` |
| **H2** | ✔ recovery changed the file's bytes and lost no row. ✔ a read-only open saw the true version and left `habits.db` and `-wal` unchanged | decide on a read-only connection; bytes compared only for refused files, content for recovered ones | [04 §5.1, §10](04-persistence-and-upgrade.md#51-what-habitsdbopen-does-with-what-it-finds) · `OpenProblemTest`, `CrashRecoveryTest` |
| **H3** | — | upgrade support has no end date; removing it needs an owner decision and an ADR; Flutter's outputs are frozen before its source goes | [ADR 0010](adr/0010-upgrade-support-outlives-flutter.md) · `SkippedVersionTest` |
| **H4** | ✔ the token is the server's 32 random bytes, only the device ID is 24 | no counter; nothing deleted for a failure; device ID moved on its own; `commit()` and read-back; one alias and four files by exact name | [04 §6.2–6.3](04-persistence-and-upgrade.md#62-the-move-fluttersessionmove-coresecurity) · device tests |
| **H5** | ✔ `CategoryIds` allows 128 | 128 | [04b §3.2](04b-backup-export-import.md#32-reading-and-checking-backupreader) · `BackupRulesTest` |
| **H6** | ✔ `config.py`, `importer.py`, `store.py`, nginx 16 MB | one table of limits by operation, live and stored counts apart; import request measured; 16 devices listed; what an account has no room for stays on the phone (C17, approved by the owner) | [03 §7.5](03-domain-core-spec.md#75-limits-by-operation) · `LimitsByOperationTest` |
| **H7** | ✔ the server writes a *Data imported* row in **Recent activity** in the import's own transaction | `Imported`, `Refused`, `Unknown`; after an unknown outcome the app syncs and asks the person to check before importing again; sent once, never repeated. Looking it up in Recent activity is on hold (K10). A guarantee would need a server change, left out of `5.0.0` | [04c §6](04c-accounts-writes-and-privacy.md#6-imports-into-an-account-three-outcomes) · `ImportOutcomeTest` |
| **H8** | ✔ Dart's answers for extreme numbers | own JSON reader; ceilings applied before memory is taken; warnings counted and sampled; staging on disk | [04b §3.4](04b-backup-export-import.md#34-ceilings-while-reading) · `HostileFileTest` |
| **H9** | ✔ the arithmetic: ≈ 15 MB, not 7.5 | no note text in caches; one cache with a byte budget and stamps that refuse late results; answers over 1 MB go through a file | [04 §8.1, §9](04-persistence-and-upgrade.md#81-what-a-snapshot-holds) · `TrimMemoryTest`, A01 |
| **H10** | ✔ a note-only upsert gives `changes()` = 1 | value and note changes apart; every matching row applies; `reload` wins | [04 §8.2](04-persistence-and-upgrade.md#82-what-a-write-changes-changeset-and-how-the-next-snapshot-is-made) · `PatchingTest` |
| **H11** | — | marker first, exchange one by one after the snapshot, list and marker last; a persisted job finishes it; skipped and repeated hours defined | [04 §6.4](04-persistence-and-upgrade.md#64-flutters-reminders-remindermove-corereminders) · `ReminderMoveTest`, phones |
| **H12** | ✔ confirmed from the published packages: Glance 1.2.0 → WorkManager 2.7.1 → Room 2.2.5 | the first version has no Glance, so WorkManager and Room stay banned outright. The exception of [ADR 0012](adr/0012-room-only-inside-workmanager.md) waits with widgets (K10) | [02 §6](02-system-architecture.md#6-tech-stack) · G5 |

---

## 4. Minor

| ID | Checked today | Decision | Where |
|---|---|---|---|
| **M1** | ✔ an in-memory database answers `memory` to WAL | temporary files wherever two connections, WAL or reopening matter | [02b §3.8](02b-coding-standards-and-slop-ban.md#38-tests) |
| **M2** | — | five API classes by subject, one file per table, private functions not counted | [ADR 0013](adr/0013-fewer-modules-cohesive-classes.md) |
| **M3** | — | 27 → 23 modules, 22 without `:widget` (K10); no table parser; each lint check arrives with the module it covers | [ADR 0013](adr/0013-fewer-modules-cohesive-classes.md), [02 §2](02-system-architecture.md#2-module-tree) |
| **M4** | ✔ Dart accepts one BOM and refuses two | the same | [04b §3.2](04b-backup-export-import.md#32-reading-and-checking-backupreader) |
| **M5** | ✔ 24 + 12 cases without a name | group and index when there is no name | [03b §5](03b-domain-rules-spec.md#5-tests-and-checks) |
| **M6** | ✔ the web's one-day difference in Samoa reproduced | Kotlin follows Flutter; tied Groups, skipped dates and zone changes tested; the web's differences reported, not changed | [03b §4–§5](03b-domain-rules-spec.md#5-tests-and-checks) |

---

## 5. Found on the Way

The "Proposed" answers were put to the owner on 22 Dec 2026. None is approved yet, and nothing was changed for them.

| What | State |
|---|---|
| The server also shortens schedules in a way that can change old days when it applies an **import** (`services/store.py`) and an **AI edit** (`mcp/tools.py`), besides the website's edits (`routers/habits.py`) | open. **Proposed:** a small server fix before `5.0.0` is released. The website and AI edits decline a change of days that can't be shortened harmlessly, with the Android app's message; an import names the habit and imports nothing. Uploads from Flutter `4.x` phones stay as they are, because such a phone drops a change the server refuses. Scoring results don't change, but `compact_schedule` sits in `scoring.py`, so it needs the owner's yes |
| Flutter `4.1.0`: a very full phone can save a backup it can't restore; a refused row is deleted when an account is full; its CSV import can store impossible dates and more than 10 tags, which then make its own backup unreadable | **Proposed:** no fix in Flutter; `5.0.0` answers all of them (K8, C17, [04b §8](04b-backup-export-import.md)), and it reads a backup Flutter saved too big. Reaching the 50 MB takes about 273,000 logged days, fewer with very long journals |
| The website counts 30 Dec 2011 in the Samoa time zone as a Saturday, the server and Flutter as a Friday | **Proposed:** leave it. It needs a phone in Samoa and a habit that started in 2011 or earlier |
| ADR 0007 rule 1 says "no Room" without the exception of ADR 0012 | nothing to do now: without widgets ADR 0007 is right as it stands (K10). Comes back with widgets |

---

## 6. Can Only Be Proven Later

On the PC once the Kotlin code exists: every test named above. On the A15 and the 32-bit A01: decrypting Flutter's sign-in, reminders after an update nobody opened, peak memory for a full backup, download size and cold start. These are gates G5–G10, and the step that builds each part isn't finished without them.
