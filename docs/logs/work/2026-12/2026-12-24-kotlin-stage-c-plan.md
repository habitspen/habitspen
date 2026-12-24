# Kotlin rebuild: Stage C planned

## 1. Branch, date and status

Branch `docs/kotlin-stage-c-plan`, 24 December 2026, laptopB's part, after [Stage B's check and repairs](2026-12-24-kotlin-stage-b-check-fix.md). **Done:** Stage C, part PLAN. No Kotlin code was written.

***Next:*** laptopB's set-up, Part 2 with Flutter 3.47.9 ([two-laptops.md §8](../../../plans/kotlin-android-rebuild/two-laptops.md#8-setting-up-laptopb)), then Stage C, BUILD chat 1, slice C1.

## 2. Owner decisions

None new. **Told, to object to** ([stage-c.md §9](../../../plans/kotlin-android-rebuild/stage-c.md#9-choices-told-object-if-you-disagree)): **C29** a journal entry's day is picked in the app's own month calendar, **C31** the licences page is a short list of our own, **C33** a backup that can't be written completely stops and says why.

## 3. What the app does now

Nothing changed in any app, the website or the server. What can be done now: paste the text for Stage C, BUILD chat 1.

- **[stage-c.md](../../../plans/kotlin-android-rebuild/stage-c.md):** eight slices in three chats, every name the chats share, how Flutter's own answers are saved, the sample data, speed and memory, what proves each row.
- **[stage-c-journal.md](../../../plans/kotlin-android-rebuild/stage-c-journal.md):** the text marks, the tab, the entry sheet, the writer, the prompts.
- **[stage-c-screens.md](../../../plans/kotlin-android-rebuild/stage-c-screens.md):** Settings with backup and import, Stats, the Habit page.
- **The split between the laptops stays.** BUILD chat 1 also makes the doors between the Journal and the Habit page, with empty rooms behind them, so chats 2 and 3 can run at the same time without waiting for each other.
- **Corrected against the Flutter source:** the Journal filters by one mood and one tag at a time and has no control for a day; own prompts can be added and deleted, not edited; the scroll button comes after 10 entries, not 20; an entry can't be dated later than today; the toolbar is **B** *I* U and **…**; a garbled sentence about Loop files in 04b. Flutter's saved answers go to `:core:testing` instead of `shared/`, so the server's and the website's checks don't start for them.

## 4. What was checked

- **Start:** `main` was level with `origin/main`; the last *Kotlin app checks* there was green; Stage B's check log says *Done*.
- **The texts quoted in the two screen files** were searched for in the Dart source by a script. Those it couldn't match are put together from parts there; the parts were then read in the source.
- **Links, headings and lengths** of the changed plan files: by script; every file is under 400 lines. `git diff --check` is clean.
- **Not run:** the test suites, because only documents changed. No phone was used.
- **Not proven:** the names in stage-c.md §3 haven't been compiled. A nested sheet over a sheet (writer over entry sheet) and a page opened in place of a sheet are new for `SheetSceneStrategy`; C1's tests try them first. The times and the memory in stage-c.md §7 are targets, not measurements.

## 5. Owner actions

Run the commands of the report, then push. Get laptopB ready (Part 2), then paste the text for BUILD chat 1.

## 6. Scope

Documents only, and the links in `frontends/android/AGENTS.md`. No ADR, glossary entry, scoring rule, Flutter file or shared file changed.

**For the other laptop:** chat 1 changes files in `:app`, `:feature:today` and `:feature:tiles`, and adds new ones to `:core:ui` ([stage-c.md §3.5](../../../plans/kotlin-android-rebuild/stage-c.md#35-doors-and-rooms)). It must be in `main` before laptopA begins chat 2.

## 7. Follow-up

None.

## 8. Files changed

- New in `docs/plans/kotlin-android-rebuild/`: `stage-c.md`, `stage-c-journal.md`, `stage-c-screens.md`; this log.
- Revised there: `README.md`, `stages.md`, `two-laptops.md`, `01`, `02`, `04`, `04b`.
- `docs/README.md`, `docs/plans/README.md`, `frontends/android/AGENTS.md`.
