# Kotlin rebuild: Stage D, CHECK + FIX

## 1. Branch, date and status

Branch `fix/kotlin-stage-d-check` (from `main`, `c9477c6`), 25 December 2026, laptopA. **Done.** Nothing is committed.

Two models did this. GPT-6.3 Astra looked for the faults, repaired them and tried the repairs on both phones, then ran out of credits during the last full check. Claude Opus 5.6 read its changes, fixed the last formatting mistake, did the interrupted App Lock test, ran everything again and wrote this log. What only Astra saw is marked **(Astra)**; it comes from its saved chat.

The findings, with their outcomes: [stage-d-check.md](../../../plans/kotlin-android-rebuild/stage-d-check.md).

***Next:*** the owner runs the block of commands and pushes. Then laptopA: Stage E, BUILD chat 2.

## 2. Owner decisions

- The check is finished by Claude Opus 5.6 instead of waiting for Astra.

## 3. What the app does now

In **Kapp 5.0.0**:

- App Lock also protects someone who is signed in. Before, only a guest was protected.
- A reminder that is changed while it is just going off keeps its new time and shows its new name.
- Android's own log no longer holds the IDs of habits and Routines.
- Tapping quickly through the sounds plays only the last one.
- The on/off switch has the size, colours and movement of Fapp 4.1.2.

## 4. What was checked

- **`./gradlew check :app:assemblePreview`:** *BUILD SUCCESSFUL in 3m 23s*. 1,323 tests, 8 new. `config/test-counts.properties` holds the new numbers.
- **App Lock from a cold start, A15:** the cases are in the [check](../../../plans/kotlin-android-rebuild/stage-d-check.md#after-the-repairs). A first try showed Home open. The app was still running while its data was swapped, so that try proved nothing. It was repeated with the app stopped.
- **The switch in code against Fapp's `HpSwitch`:** same sizes, colours, shadow and times.
- **(Astra) Both phones:** 450 alarms set from 65 daily habits, all kept through a change to Dubai and back, and untouched by a tick. On the A01 setting them took 540 to 559 ms. After the repairs a reminder arrived 26 ms after the minute on the A15 and 21 ms on the A01, and the tap opened the right habit. Without the permission for exact times one came about 43 seconds late, as planned.
- **The 20 changed pictures** in four themes and at 2× text: 15 were looked at by Astra, the five of the Routine sounds by Opus. Only the switch differs.
- **Joined with laptopB's Stage F plan** (`6207144`, documents only): the one file both changed, the playbook's `README.md`, joins without a clash. The app's code is the same with and without it, so `check` was not run a second time.

### Not run

- **A restart of a phone** with a reminder waiting: both have a screen lock that only the owner can open. Tests cover setting the alarms again.
- Unlocking to the end with a real finger, pattern or PIN in this check.
- Battery saver, sleep mode, a second window (split screen).
- The final build on the A01. It isn't connected here any more. Astra tried the same app code there; only tests changed since.
- Backend, web and Fapp suites: none of their code changed.

### Not proven

- Reminders over several days, and whether Samsung puts the app to sleep after days without use.
- The lock of a signed-in person on a phone: a test covers it, the log-in screens come with Stage E.
- The pictures on GitHub's Linux machines, until the push.

## 5. Owner actions

- Run the block of commands from the report, then push.
- **A15:** the repaired Kapp is installed. Astra's test copy and its three sample files are gone.
- **A01:** Astra's test copy (`com.habitspen.app.stagecheck`) and the files `HPD25-*.json` in *Downloads* are probably still there, and Kapp there is the build from before the repairs.

## 6. Scope

`frontends/android/` and `docs/` only. No scoring, ADR, `GLOSSARY.md`, version or lint rule changed.

**For the other laptop** (files in laptopB's modules, repaired as [two-laptops.md §4](../../../plans/kotlin-android-rebuild/two-laptops.md#4-whose-module-is-whose) allows):

- `:core:reminders`: `AlarmBook`, `ReminderReceivers`, `Reminders`, `RingNotice`, `RingPreview` and their tests.
- `:feature:settings`: only `LockSectionTest` and the five `d4_privacy_lock` pictures.
- **`HpSwitch` is bigger now:** a touch area of 60 × 48 with a track of 50 × 30. New pictures with a switch (Stage E, E7 and E8) are recorded after this is in `main`.

## 7. Follow-up

- Stage E's CHECK + FIX: try the lock with a real signed-in account, and a reminder after a restart, with the owner there to unlock.

## 8. Files changed

Under `frontends/android/` unless said.

- **`app/`:** `LockedStartTest`.
- **`core/designsystem/`:** `HpSelectionControls`, five pictures.
- **`core/reminders/`:** the five files above; `AlarmBookTest`, `ReceiversTest`, `ReminderWorld`, `RingPreviewTest`.
- **`core/security/`:** `AppLock`.
- **`feature/settings/`:** `LockSectionTest`, five pictures. **`feature/tiles/`:** ten pictures.
- `config/test-counts.properties`, `AGENTS.md`.
- **Docs:** `docs/plans/kotlin-android-rebuild/{README.md,stage-d.md,stage-d-reminders.md,stage-d-check.md}` (the last one new), this log.
