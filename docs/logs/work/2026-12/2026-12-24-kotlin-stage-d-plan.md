# Kotlin rebuild: Stage D planned, and GitHub's red Kotlin check repaired

## 1. Branch, date and status

Branch `docs/kotlin-stage-d-plan`, 24 December 2026, laptopB's part, after [Stage C, BUILD chat 1](2026-12-24-kotlin-stage-c-chat-1.md). **Done:** Stage D, part PLAN. No Kotlin code was written; test files of the importer were repaired.

***Next:*** Stage C, BUILD chat 3, slice C6, on laptopB with the A01. Stage D's two BUILD chats come after Stage C's.

## 2. Owner decisions

None new. **Told, to object to** ([stage-d.md §8](../../../plans/kotlin-android-rebuild/stage-d.md#8-choices-told-object-if-you-disagree)): **C35** reminders follow a new time zone at once, **C37** every start of the app sets all reminders anew, so they survive Android's *Force stop*, **C39** the message *"Reminders unavailable"* is left out because it can't occur.

## 3. What the app does now

Nothing changed in any app, the website or the server.

- **[stage-d.md](../../../plans/kotlin-android-rebuild/stage-d.md):** five slices in two chats, who writes which file, App Lock, the tap on a notification, what proves each row.
- **[stage-d-reminders.md](../../../plans/kotlin-android-rebuild/stage-d-reminders.md):** what rings and when, how alarms are set and kept, channels, sounds, vibrations, permissions, the Notifications page, tests, commands for the phone.
- **The split between the laptops stays:** laptopB builds the reminders, laptopA the lock. They share one text, the name of a notification's extra, so neither waits for the other. Chat 2 now also needs Stage C's chat 3, because the lock's switch stands on a page made there.
- **Found while reading, and answered in the plan:** questions like *"Discard unsaved changes?"* are windows of their own in the new app and would lie *above* the lock; turning the phone would have locked the app; the fingerprint window gives no answer at all if it is opened too early; opening the app could have swallowed a reminder that Android was bringing late.
- **Corrected against the Flutter source:** a tap on a Routine's reminder opens Today and doesn't pick out the Routine (SH-15 said it did); reminders are named by a text instead of a number made from the ID, which two habits could have shared; alarms and notifications need no library.

**GitHub's *Kotlin app checks* was red on `main`** (runs 51575553451 and 51588865543, `FlutterImportAnswersTest`). The answers saved from today's app came from files with different line endings: `habits-shapes.csv` had Linux ones, `journal-shapes.csv` Windows ones. Git makes them all the same, so the test failed on GitHub because of the one file, and in a fresh copy on Windows because of the other. The files have their first line endings again, and `.gitattributes` tells git to leave this folder alone.

## 4. What was checked

- **Start:** `main` was level with `origin/main`; Stage C's chat 1 is in it and says *Done*; the last *Kotlin app checks* was red, see §3.
- **The repair:** with every file as git gives it on Windows, and with `journal-shapes.csv` in Linux form as well, `FlutterImportAnswersTest` failed both times. After the repair `:core:importer:test`, `:core:data:test` and `:core:testing:test` are green (*BUILD SUCCESSFUL in 3m 33s*). Git now stores the bytes that are in the folder.
- **The plan:** links, headings and lengths by script, every file under 400 lines. Quoted texts were searched for in the Dart source by a script; what it couldn't match are filled-in examples, checked by eye, and *"Verify identity"*, which comes from the Flutter plugin.
- **Flutter's plugins** for notifications and for the fingerprint were read in the versions today's app uses: missed reminders aren't shown later, the time-zone message is ignored, and the plugin's own list decides what counts as set (the reason for C35 and C37).
- **Not run:** the full `check`, because no Kotlin code changed; the phone, except to ask the A01 for its Android version (12).
- **Not proven:** GitHub's own run after the push. The names in stage-d.md haven't been compiled. The fingerprint window on Android 8 and 9 may need another theme (stage-d.md §4.3). That *Force stop* silences today's app is read in the source, not tried. The time for 450 alarms on the A01 is a target.

## 5. Owner actions

Run the commands of the report, then push, and look whether *Kotlin app checks* turns green. Then paste the text for Stage C, BUILD chat 3. Still open from laptopB's set-up: Flutter 3.47.9.

## 6. Scope

Documents, `.gitattributes` and test files of `:core:testing`. No ADR, glossary entry, scoring rule, Flutter file or shared file changed.

**For the other laptop:** nothing to do before Stage C, chat 2. [ADR 0005](../../../plans/kotlin-android-rebuild/adr/0005-navigation-and-state.md) rule 8 still says *"Today on that routine"*; it was left as written, and [stage-d.md §5](../../../plans/kotlin-android-rebuild/stage-d.md#5-a-tap-on-a-notification-sh-15) says how to read it.

## 7. Follow-up

None.

## 8. Files changed

- New in `docs/plans/kotlin-android-rebuild/`: `stage-d.md`, `stage-d-reminders.md`; this log.
- Revised there: `README.md`, `stages.md`, `two-laptops.md`, `01`, `02`, `02b`, `03`, `03b`.
- `docs/README.md`, `docs/plans/README.md`, `frontends/android/AGENTS.md`.
- `.gitattributes`; in `frontends/android/core/testing/src/main/resources/flutter-answers/imports/` the line endings of `journal-shapes.csv` (git may list the other CSV files too; their content is the same as before).
