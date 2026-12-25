# Stage D check · Kapp 5.0.0

25 December 2026 · laptopA · starting point `c9477c6`. Lines below refer to that version, before repairs. Paths start in `frontends/android/`. The [plan](stage-d.md#7-what-proves-each-row) lists the parity rows.

## Must fix

### D1 · A signed-in phone ignores the lock (AC-06, ST-05)

`core/security/AppLock.kt:139`. Log in against the test server, enable App Lock, start Home with a reminder waiting. The switch is saved but Home is uncovered and the recent-apps picture isn't protected. The check accepts only a guest. Stage E's account code has landed, ahead of the sign-in screens. Fapp 4.1.2 protects both modes (`app_controller.dart:197,657`).

**Proposed repair** — protect both in-app modes and leave Welcome alone. Reproduced by `LockedStartTest` with a real store and a local fake account.

**Result** — passed. With a saved lock, the signed-in account starts covered, hides its picture, keeps the tap until unlock and locks again when hidden. The sign-in screens and a persistent session are still Stage E work.

### D2 · An alarm already on the way undoes an edit (R-01, R-02, R-05)

`core/reminders/AlarmBook.kt:79–91`, `Reminders.kt:119–121`. Hold the broadcast Android sends at 14:00. Save 15:00, then let the old broadcast arrive. Today's 15:00 disappears and next week's 14:00 replaces it. Rename instead and the old name appears. A weekday and target alone still match after both edits.

**Proposed repair** — use the current plan for both the notification and next week's alarm. Ignore a delivery for a time that changed. Keep delivery independent of the store before the process has a plan. Two failing cases in `ReceiversTest`.

**Result** — both passed. The saved time stays 15:00 today. A rename shows the new name and books the next week. The date calculation was correct. The receiver used the old broadcast after checking only its key.

### D3 · Android prints habit and Routine IDs (R-03, R-05, SH-15)

`core/reminders/RingNotice.kt:66–68`, `Reminders.kt:172,178`. Let a real reminder arrive, then tap it. Samsung prints the notification tag on both phones. The A01 also prints the alarm and launch addresses. They contain the full record ID. No habit names appeared in the sample.

**Proposed repair** — give Android stable opaque labels for the tag and both addresses, keeping the original target inside the extras. Retire pending alarms with the old address on update. Three failing checks across `AlarmBookTest` and `ReceiversTest`.

**Result** — all passed, including replacing a previous build's alarm. Both phones kept 52 alarms after an update. The 18:56 Routine and 18:57 habit appeared once each and opened the right places, with no matching IDs or titles in the log. Samsung's A01 repeated three older tags from other notifications created before the update. The repair does not erase old records or dismiss previously shown notifications.

## Should fix

### D4 · A quick change starts the second sound twice (E-05, R-04)

`core/reminders/RingPreview.kt:58–75`. Choose Chime then Marimba before the worker runs. Both queued requests start Marimba. `RingPreviewTest` counts two players. A stop while the player prepares can also arrive too late.

**Proposed repair** — discard superseded work and check again before playback.

**Result** — passed with one player. Both editors showed only Marimba playing after rapid taps on Sunrise, Chime, Soft bell and Marimba. Both returned to play buttons afterwards.

### D5 · The lock switch is too dark and small (GU-02, ST-05)

`core/designsystem/controls/HpSelectionControls.kt:57–63,89–125`. Open Privacy & security in Light with the lock off. Both phones show a charcoal track instead of the pale line in Fapp (`hp_controls.dart:1688–1761`). The track, knob, touch area, shadow and timings differ too. The dark themes should also have a white knob.

**Proposed repair** — match the shared switch to the reference and review affected pictures. `LockSectionTest` samples the off colour and checks the touch area.

**Result** — passed. On the A15 and A01 the track and white knob now match Fapp. The switch asks before it changes. Checked all 15 updated pictures of the shared controls, Routine editor and lock section.

## Small

No separate small defect. The fingerprint wording on a PIN-only phone and the separate permission for exact times are the existing product choices in Fapp. Neither changes here.

## Checks before repair

The isolated preview on each phone used a temporary application ID. Restoring 65 daily habits set 450 alarms and reported five skipped. A change to Dubai and back kept all 450 at local times. A second backup replaced them with 52. Both phones showed Silent with no vibration at 18:45, the individual reminder at 18:46 and the Soft bell / Heartbeat Routine at 18:47. A tap reached Today or the correct habit. Timing and the remaining checks are in the work log.

## After the repairs

- **`check` is green:** 1,323 tests in all, 8 of them new.
- **Kapp started already locked, on the A15** (test copy, App Lock switched on in its data, 65 habits). A cold start from a reminder tap shows only Android's prompt. The lock stays after cancelling, after a second reminder tap, after turning the phone, after leaving and coming back, and after Android ended the app. Its card in recent apps is blank. No habit name or ID was in the log.
- **Still open:** a restart of a phone, battery saver, a second window, and the last step of unlocking with a real finger or pattern. They are listed under *Not run* in the [work log](../../logs/work/2026-12/2026-12-25-kotlin-stage-d-check-fix.md).

**Stage D is good enough to go on.**
