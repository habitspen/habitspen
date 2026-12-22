# Kotlin rebuild: start fresh, work in six stages; a backend overview for learning

## 1. Branch, date and status

Branch `docs/kotlin-fresh-start`, 22 December 2026, after the [first version was cut down](2026-12-22-kotlin-first-version-scope.md). Done; three questions wait for the owner (section 7).

## 2. Owner decisions

- **K11, start fresh:** there are no users to protect yet; testers start over; server changes are fine. Smooth upgrades matter once there are real users. It replaces the in-place upgrade of K3; the app ID stays.
- The owner asked to edit their 12-step playbook "as you see fit" and to update the plans folder. The step prompts and `shared-preamble.md` (git-ignored, not edited) are replaced by the rebuild folder's README.
- The owner is learning and wants an overview of the backend to give to a tutor agent.

## 3. What the app does now

Nothing changed in the Android app, the website or the server. The plan changed:

- **The playbook** is now [README.md](../../../plans/kotlin-android-rebuild/README.md) (one line to paste per session, the rules, what each part must do) and [stages.md](../../../plans/kotlin-android-rebuild/stages.md) (six stages, each ending with an app that runs). Dropped from the old one: widgets, the watch, high refresh rates, phone performance tiers, live blur, background sync, the upgrade from Flutter, two paper audits.
- **[ADR 0014](../../../plans/kotlin-android-rebuild/adr/0014-start-fresh.md):** the Kotlin app makes its own database (Flutter's tables, version 1) and takes nothing over. While it is built it is called **Habits Pen (new)** and sits beside today's app. Raw SQL stays instead of Room: the write gate, change counts and staged files were designed on it.
- **Choice C19, told:** installed over the old app, the new one first clears what the old app kept on the phone, like Android's *Clear storage*.
- The specs `01`, `02`, `02b`, `03`, `03b`, `04`, `04b`, `04c` lost their upgrade parts; `04` went from 333 to 245 lines. Audit findings H1, H3 and H11 fall away; C1, C2, H2 and H4 in part.
- **[backend-overview-for-learning.md](../../../architecture/backend-overview-for-learning.md):** the backend for a beginner and their tutor.

## 4. What was checked

- The overview's playground ran on a throwaway database (dropped afterwards): tables made, account made, log-in, two habits, one tick, score 50; `422` for a value of 50 on a check habit; `401` without sign-in. `tests/test_scoring_cases.py`: 19 passed. 536 tests collected. The quoted code was compared with the files.
- Flutter's sync times (0.8 s after a change, every 60 s while open) in `sync_service.dart`.
- Every link and heading link in the rebuild folder and the new overview resolves; every file is under 400 lines; `git diff --check` is clean.
- Not run: the full test suites, because only documents changed.
- Not proven yet: that `clearApplicationUserData()` also removes the old app's alarms on both test phones. Stage F tries it.

## 5. Owner actions

Commit and merge with the commands in the report, answer the three questions, then paste the first line from the README.

## 6. Scope

Plan documents, one new ADR, tracker, index pages, the overview. No code, no change to existing ADRs or the glossary.

## 7. Follow-up

Asked, not decided:

- the server fix under K7: shorten a habit's weekday history only where no day changes, everywhere, else decline that change ([resolution section 5](../../../plans/kotlin-android-rebuild/gate-1-resolution.md#5-found-on-the-way));
- a pointer line to ADR 0014 at the top of the rebuild's ADRs 0001, 0007, 0008 and 0010;
- whether work on the Flutter app, Play's closed test included, pauses until the Kotlin app is ready.

## 8. Files changed

- New: `docs/plans/kotlin-android-rebuild/README.md`, `stages.md`, `adr/0014-start-fresh.md`; `docs/architecture/backend-overview-for-learning.md`; this log.
- Revised in the rebuild folder: `01`, `02`, `02b`, `03`, `03b`, `04`, `04b`, `04c`, `after-the-first-version.md`, `gate-1-resolution.md`, `CLAUDE.md`.
- `docs/README.md`, `docs/plans/README.md`, `docs/trackers/decisions-ui-and-product.md`.
