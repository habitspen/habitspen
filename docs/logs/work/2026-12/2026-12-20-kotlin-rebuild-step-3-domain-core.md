# Kotlin Android Rebuild, Step 3: Domain Core, Domain Rules & ADR 0006 (docs only)

## 1. Branch, date and status

Branch `docs/kotlin-domain-core-spec`, made from `main` at `4a70b8e` (steps 1–2 merged), 20 Dec 2026. Step 3 of 12 written. The owner's questions Q1–Q4 from step 1 are still open; none of them blocks this step.

## 2. Owner decisions

None new. One agent choice is told in [03 §9](../../../plans/kotlin-android-rebuild/03-domain-core-spec.md#9-choices-told--questions) for the owner to object to: **C8**, when a habit's weekdays have been changed so often that its history would pass 60 parts, the phone shortens it the way the server already does for the web. Flutter `4.1.0+42` sends the 61st part instead, the server refuses the habit, and that change is lost.

## 3. What the app does now

Nothing changed in the apps. The plan now has the exact rules the Kotlin app's core will follow, written so a developer can build them without guessing:

- **The records** (habits, routines, Groups, ticks, notes, journals, entries, prompts), what each field may hold, and what happens to odd values coming from the server or an old database (03 §2).
- **Days and the clock:** dates never move with time zones or summer time; the app always asks one injectable clock what "now" is, so tests can set any day and time (03 §4).
- **Text:** names are trimmed, compared ignoring capitals, measured and sorted exactly as the Flutter app does it, so an upgraded phone joins and orders Groups and tags as before (03 §5, ADR 0006).
- **Journal #tags:** the same tags as the server, Flutter and the web for every tested case (03 §6).
- **Limits:** the one set of limits for everyone, checked in Flutter's order, with Flutter's refusal messages word for word (03 §7).
- **Scoring, routines and Groups:** the daily score, perfect days, streaks, the routine timeline and *Current* pill, and the Group rules, each mapped to the shared test files they must pass (03b).

Two coding rules were added and one exception recorded (02b §8 asks for this in plain words):

- **New rule F28 and check HP13:** code may not use Kotlin's own trimming, capital-ignoring or length functions on names and journal text; it must use the app's own versions, which behave like Flutter's.
- **New exception X4:** the 24 built-in journal prompts are written in the Kotlin code, not in the translatable text files, because a prompt's words are saved with each entry and synced, so they must be the same on every phone. A test compares them with `shared/journal-prompts.json`.
- **Module table:** the shared UI module may now use the limits module, so Tiles, the Habit page and the journal can show the limit messages.

## 4. What was checked

- Read the step's inputs: 02, 02b, ADR 0004; Flutter `models.dart`, `scoring.dart`, `dates.dart`, `groups.dart`, `routine.dart`, `repository.dart`, `backup.dart`, `guest_merge.dart`, `local_db.dart`, `hp_theme.dart`, `hp_controls.dart`, `today_view.dart`, `habits_screen.dart`, `journal_markdown.dart` and their tests; the server's `scoring.py`, `config.py`, `schemas.py`, `store.py`, `routers/habits.py`, `sync.py`; the web's `groups.ts`; the shared files; groups ADR 0001 and decisions G1–G27.
- **Counted the shared cases:** `scoring-cases.json` has 105 (one_decimal 24, is_success 12, scheduled 14, change_weekdays 7, day_score 9, days 8, streaks 21, window_stats 10) and no compaction group; `routine-cases.json` has 9 timeline and 11 *Current* cases; `habit-icons.json` has 11 Icon sets with 81 habit icons and 20 routine icons; `journal-prompts.json` has 24 prompts.
- **Ran the text rules in each language:** Dart 3 (trim set; `İstanbul` → `istanbul`; `ΟΔΟΣ` → `οδοσ`; 👍🏽 = 2 characters), Python (its `strip` also removes U+001C–001F and keeps U+FEFF) and Node (its `trim` keeps U+0085; both give `i̇stanbul` and a final `ς`), and Java 25 for Kotlin's rules: `trim()` differs from Dart exactly on U+001C–001F (removed) and U+0085, U+FEFF (kept); `lowercase()` gives `i̇stanbul` and `οδος`, folding one character at a time gives Dart's results; 👍🏽 has length 4; `compareTo` puts emoji before U+E000.
- **Ran the server's tag function** on the six bodies in 03 §6: the same tags as Flutter's pattern every time.
- Every link and `#anchor` in the twelve plan files and `GLOSSARY.md` resolves (a GitHub-style link checker, itself checked against a broken link: 0 problems); every parity row and rule ID cited is defined; line counts: 03 316/400, 03b 233/400, 02 326/400, 02b 244/400, ADR 0006 33.

## 5. Owner actions

- Say if choice C8 in [03 §9](../../../plans/kotlin-android-rebuild/03-domain-core-spec.md#9-choices-told--questions) should change.
- Answer Q1–Q4 in [§9 of the charter](../../../plans/kotlin-android-rebuild/01-charter-and-parity.md#9-questions-for-the-owner) when ready.

## 6. Scope

Docs only: two new plan files, ADR 0006, small matching edits to 02 and 02b, four new glossary words (Importance, Daily score, Perfect day, Streak; no existing entry changed), and this log. No code or tracker changes.

## 7. Follow-up

- **Prerequisite P1 (before `:core:scoring` is built):** add a `compact_schedule` group to `backend/tests/scoring_cases.py` and regenerate `shared/scoring-cases.json` ([03b §2.3](../../../plans/kotlin-android-rebuild/03b-domain-rules-spec.md#23-schedules-normalize-change-compact)); check the web's test still reads only the groups it names.
- **Already different today, not changed by this plan:** Flutter treats `İstanbul` and `istanbul` as the same Group name and `ΟΔΟΣ` and `οδος` as different; the server (`casefold()` in `routers/groups.py`) and the web (`toLowerCase()` in `groups.ts`) do the opposite for both, and the server alone also treats `Straße` and `Strasse` as the same. When two Groups share a position, the web breaks the tie ignoring capitals with a locale-aware compare; Flutter by exact name. Harmless in practice; recorded here because `docs/trackers/problems-open.md` does not exist.
- **Doc fix:** `frontends/mobile/AGENTS.md` invariant 4 says `Repository`, `backup.dart` and `guest_merge.dart` all enforce the 365,000 logged habit-days; only `backup.dart` does (a tick is refused by the server at sync instead). The Kotlin plan keeps Flutter's behaviour (03 §7.1).
- `AGENTS.md` names `docs/logs/README.md`, `docs/trackers/decisions-active.md` and `docs/trackers/problems-open.md`; none of them exists. Still open from steps 1–2: list the plan in `docs/plans/README.md` and `docs/README.md` once Q1–Q4 are answered.

## 8. Files changed

- `docs/plans/kotlin-android-rebuild/03-domain-core-spec.md` (new)
- `docs/plans/kotlin-android-rebuild/03b-domain-rules-spec.md` (new)
- `docs/plans/kotlin-android-rebuild/adr/0006-text-follows-flutter.md` (new)
- `docs/plans/kotlin-android-rebuild/02-system-architecture.md` (what `:core:model`, `:core:scoring`, `:core:limits` and `:core:ui` hold; `:core:ui` may use `limits`; HP13 in the tree)
- `docs/plans/kotlin-android-rebuild/02b-coding-standards-and-slop-ban.md` (F06 wording, new F28, HP13 and X4, §3.6 item 4)
- `GLOSSARY.md` (new section *Scores*: Importance, Daily score, Perfect day, Streak)
- `docs/logs/work/2026-12/2026-12-20-kotlin-rebuild-step-3-domain-core.md` (new, this log)
