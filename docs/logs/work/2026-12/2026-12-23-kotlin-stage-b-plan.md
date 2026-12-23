# Kotlin rebuild: Stage B planned, fewer and longer chats

## 1. Branch, date and status

Branch `docs/kotlin-stage-b-plan`, 23 December 2026, after [Stage A's check and repairs](2026-12-23-kotlin-stage-a-check-fix.md). Done: Stage B, part PLAN, and the new way of working for Stages B to F. No Kotlin code was written.

## 2. Owner decisions

- **K13:** at most 3 BUILD chats per stage, each reporting once at its end; CHECK and FIX in one chat. In the [tracker](../../../trackers/decisions-ui-and-product.md) and the [charter](../../../plans/kotlin-android-rebuild/01-charter-and-parity.md#1-charter).
- **Told, to object to:** **C21** a small "For testing" card on the Settings tab until Stage C, **C22** Tiles and the editors before Today, **C23** a sentence when saving fails ([stage-b.md §12](../../../plans/kotlin-android-rebuild/stage-b.md#12-choices-told-object-if-you-disagree)).

## 3. What the app does now

Nothing changed in any app, the website or the server. What can be done now: paste the text for Stage B, BUILD chat 1.

- **[stage-b.md](../../../plans/kotlin-android-rebuild/stage-b.md):** the look, icons, controls, movement, speed rules, the frame, screenshot tests, and eight slices in three chats. Chat 1 begins by putting today's app `4.1.0+42` on both phones.
- **[stage-b-screens.md](../../../plans/kotlin-android-rebuild/stage-b-screens.md):** what Today, Tiles, both editors and Welcome do, with their texts.
- **[README](../../../plans/kotlin-android-rebuild/README.md#3-how-one-stage-runs):** the text to paste for every chat of Stages B to F, and what to add if a chat stops half-way.
- **Corrected against the Flutter source:** the Welcome button says **Log in or sign up**; Today has no error text of its own; the month calendar always has six rows; holding a Tile for 500 ms opens Edit layout and a Tile lifts after 180 ms; the perfect-day flame no longer flickers.

## 4. What was checked

- **The new libraries together,** in a throwaway project outside the repository: Navigation 3, Robolectric and Roborazzi with this project's versions. Four screenshot tests pass, a second run gives the same pictures, and Robolectric runs offline from a copy Gradle fetched. Details in [stage-b.md §10](../../../plans/kotlin-android-rebuild/stage-b.md#10-what-was-tried-on-23-dec-2026).
- **The texts quoted in the screens file** were searched for in the Dart source by a script. Those it couldn't match are put together from parts there, or are new and told (C23, *not built yet*).
- **Links and headings** in the changed plan files resolve; every file is under 400 lines; `git diff --check` is clean.
- **The phones:** both are connected; neither has today's app or Habits Pen (new) installed.
- **Not run:** the test suites, because only documents changed.
- **Not proven:** screenshots on GitHub's Linux, and locks and checksums with the new libraries. Slice B1 does both.

## 5. Owner actions

Commit and merge with the commands in the report. Connect and unlock both phones, then paste the text for BUILD chat 1.

## 6. Scope

Documents only. No existing ADR, glossary entry, scoring rule or Flutter file changed.

## 7. Follow-up

- `AGENTS.md` and `docs/README.md` link to files that aren't in this repository, among them `docs/trackers/decisions-active.md`, `docs/trackers/problems-open.md` and `docs/logs/README.md`. They were missing before this work; nothing was changed about it.

## 8. Files changed

- New: `stage-b.md` and `stage-b-screens.md` in `docs/plans/kotlin-android-rebuild/`; this log.
- Revised there: `README.md`, `CLAUDE.md`, `stages.md`, `stage-a-setup.md`, `01`, `02`, `02b`.
- `docs/README.md`, `docs/plans/README.md`, `docs/trackers/decisions-ui-and-product.md`, `docs/product/behaviour.md`, `docs/architecture/mobile-architecture.md`, `docs/architecture/mobile-gotchas.md`, `frontends/android/AGENTS.md`.
