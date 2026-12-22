# Kotlin Android rebuild — first version cut down to what today's app has

## 1. Branch, date and status

Branch `docs/kotlin-parity-only`, 22 December 2026, after the [Gate 1 resolution](2026-12-22-kotlin-gate-1-resolution.md) was merged. Done; three proposals wait for the owner (section 7).

## 2. Owner decisions

- **K10:** the first Kotlin version holds only what the Flutter app has. No widgets (none exist; discussed when they are about to be built), no watch, no new features. Remaining features and polishing come after the owner has run and tested the Kotlin build. It replaces K4 and puts K6 on hold.
- **C17 approved** ("Good decision"): habits a full account has no room for stay on the phone and are listed.
- Q1 (new features in Flutter meanwhile) is read as answered by K10: only fixes and launch work.

## 3. What the app does now

Nothing changed in the Android app, the website or the server. The plan changed:

- Widgets, the watch and the lock-privacy switch are out of the first version. The build has 22 modules, and WorkManager, Room and Google Play services are banned without exceptions.
- After Android closed the app in the background it starts on Today, as today's app does (C6 on hold).
- The "can't open your data" screen keeps **Try again** and loses **Save a copy**.
- An import whose answer was lost: the app syncs, says it isn't sure and asks the person to check before importing again. It no longer looks the import up in Recent activity or blocks other imports.
- Fixes that stop loss or mix-ups in features the app already has stay: K7, K8, C8–C14, C16–C18.

What was taken out is in [after-the-first-version.md](../../../plans/kotlin-android-rebuild/after-the-first-version.md), as notes to discuss again.

## 4. What was checked

- Flutter's import code (`app_controller.dart`, `api_client.dart`, `import_sheet.dart`): after a lost answer it shows "Can't reach the server. Check your connection." and the Import button stays. Flutter restores no page after Android closed it (no `restorationId`).
- The server's `compact_schedule` and its three callers: uploads from phones go through `store.py` too, so the proposed fix leaves them alone.
- Every link and heading link in the rebuild folder resolves, every file is under 400 lines, `git diff --check` is clean, the module tree counts 22.
- No test suite was run: only documents changed.

## 5. Owner actions

Commit and merge with the commands in the report. Answer the three proposals. The step prompts' shared text (`shared-preamble.md`, git-ignored, not edited) still says to plan widgets and Wear OS from day 1; the plan folder's `CLAUDE.md` now overrides it.

## 6. Scope

Plan documents, tracker, index pages, roadmap note. No code, no ADR text, no glossary entry.

## 7. Follow-up

Proposed to the owner, not approved ([resolution §5](../../../plans/kotlin-android-rebuild/gate-1-resolution.md#5-found-on-the-way)):

- a small server fix before `5.0.0`: the website and AI edits decline a change of days that would alter old days, imports name the habit and import nothing, uploads from Flutter phones stay as they are;
- no Flutter fix for backups too big to restore;
- leave the website's 30 December 2011 weekday in Samoa.

## 8. Files changed

- New: `docs/plans/kotlin-android-rebuild/after-the-first-version.md`; this log.
- Revised in the same folder: `01`, `02`, `02b`, `03`, `03b`, `04`, `04b`, `04c`, `CLAUDE.md`, `gate-1-resolution.md`.
- `docs/README.md`, `docs/plans/README.md`, `docs/product/roadmap-after-launch.md`, `docs/trackers/decisions-ui-and-product.md`.
