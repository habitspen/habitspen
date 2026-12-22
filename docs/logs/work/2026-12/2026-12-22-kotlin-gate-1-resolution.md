# Kotlin Android rebuild — Gate 1 findings resolved

## 1. Branch, date and status

Branch `docs/kotlin-gate-1-audit`, 22 December 2026, continuing the [audit handoff](2026-12-22-kotlin-gate-1-audit.md). All 24 findings of the [Gate 1 audit](../../../plans/kotlin-android-rebuild/gate-1-audit.md) are answered in the rebuild's specifications. The outcome per finding is in the [Gate 1 resolution](../../../plans/kotlin-android-rebuild/gate-1-resolution.md). A follow-up review decides whether the gate is passed.

## 2. Owner decisions

- **K7, never change the past:** the new Android app declines a change of days rather than alter old scores. The website is fixed separately.
- **K8, restore it all:** a backup restores completely, even above the limits.
- **K9:** one pointer line on the rebuild's ADRs 0001–0004.
- Told, object if you disagree: C8 (rewritten) and C13–C18, listed at the end of [04c](../../../plans/kotlin-android-rebuild/04c-accounts-writes-and-privacy.md#7-choices-told), [03](../../../plans/kotlin-android-rebuild/03-domain-core-spec.md#9-choices-told--questions) and [04b](../../../plans/kotlin-android-rebuild/04b-backup-export-import.md#choices-told).

## 3. What the app does now

Nothing changed in the Android app, the website or the server, and no scoring rule changed. The plan for the Kotlin app changed: one person's sign-in can never upload another's habits; an interrupted move from guest to account loses nothing; two changes can't collide; widgets hide when in doubt; every backup can be restored; old days stay as they were. The shared scoring examples grew from 105 to 112: 7 habits with very long histories of day changes.

## 4. What was checked

- Full suites: backend 536 passed and no missing migration, web unit tests 488 passed, Android 601 passed with the 15 live-sync tests skipped as usual. Not run: web lint, build and browser tests, and live sync, because no app code changed.
- C6: both of the audit's historical changes reproduced with the server's own functions; the steps Kotlin keeps changed no day in 1,500 random schedules.
- SQLite experiments for C3, C5, H1, H2, H10 and M1; Dart's answers for the BOM and extreme numbers; Google's published package files for H12. Results are marked ✔ in the resolution.
- Documents: every link and heading link in the rebuild folder resolves, every file is under 400 lines, all 24 finding IDs are present, `git diff --check` is clean.
- Nothing was run on a phone, and no Kotlin was compiled: there is no Kotlin app yet.

## 5. Owner actions

Commit and merge with the commands in the report. Then have the resolution reviewed before Step 5.

## 6. Scope

Specifications, decision records, and backend test fixtures. No app or server code, no glossary entry, no text of an existing ADR apart from the approved lines.

## 7. Follow-up

- **Website, server imports and AI edits still shorten a long history in a way that can change old days** (`backend/app/routers/habits.py`, `services/store.py`, `mcp/tools.py`). Needs its own piece of work under K7.
- Flutter `4.1.0` can save a backup too big to restore, drops rows when an account is full, and its CSV import can store impossible dates and too many tags. Whether it gets fixes before `5.0.0` is question Q1.
- The website counts 30 December 2011 in the Samoa time zone as a Saturday; the server and Android as a Friday. Reported, not changed.
- ADR 0007 has no pointer to ADR 0012; K9 doesn't cover it.
- Only provable once Kotlin code exists: every test named in the resolution, and on the A15 and A01 the sign-in move, reminders after an unattended update, memory, download size and cold start.
- `docs/README.md` and `AGENTS.md` link to trackers and guides that aren't in this repository (noticed while checking links; there before this work).

## 8. Files changed

- New: `docs/plans/kotlin-android-rebuild/04c-accounts-writes-and-privacy.md`, `gate-1-resolution.md`, `adr/0008`–`0013`; this log.
- Revised: `01`, `02`, `02b`, `03`, `03b`, `04`, `04b` and `CLAUDE.md` in the same folder; one line each in `adr/0001`–`0004`.
- `backend/tests/scoring_cases.py`, `backend/tests/test_scoring_cases.py`, `shared/scoring-cases.json` (generated).
- `AGENTS.md` (numbers of shared cases and backend tests), `backend/AGENTS.md` and `docs/architecture/testing.md` (backend test count), `docs/README.md`, `docs/plans/README.md`, `docs/trackers/decisions-ui-and-product.md`.
