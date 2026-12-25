# Stage D: Reminders and App Lock, in five slices

Written 24 Dec 2026 from the [brief](stages.md#stage-d--reminders-and-app-lock). This file holds the split, what the two chats share, the lock, the tap on a notification, the slices and their proofs. Everything that rings is in [stage-d-reminders.md](stage-d-reminders.md). Flutter files are under `frontends/mobile/lib/`. **Where a number or text is missing here, the named source file has it; copy it, never invent it.**

**At the end of the stage** a reminder rings at its time with its own sound, also after a restart, and a tap on it opens the right place. With the lock on, the app asks for your fingerprint and its picture is hidden in the list of recent apps.

---

## 1. Two Build Chats

| Chat | Laptop | Branch | Slices | What the owner sees at the end |
|---|---|---|---|---|
| **1 · Reminders** | B | `feat/kotlin-d1-reminders` | D1 what rings, and the alarms · D2 permission and previews in the editors · D3 the Notifications page | reminders ring; sounds and vibrations can be tried in the Routine editor; **Settings › Notifications** is real |
| **2 · App Lock** | A | `feat/kotlin-d2-app-lock` | D4 the lock and its switch in Settings · D5 the tap on a notification | the app locks and unlocks; a tap on a reminder opens Today or the habit |

**Before it:** chat 1 needs Stage C's chat 3 in `main`, chat 2 needs Stage C's chats 2 **and** 3: the lock's switch stands on a page that chat 3 makes. (In [two-laptops.md §2](two-laptops.md#2-who-does-what-and-when) laptopA's turn comes after Stage C's CHECK + FIX anyway.)

**The two can run at the same time,** and neither needs a line of the other's. They meet in one text, the name in §3.1. The chat that finishes second makes the join of §3.3.

**Good places to stop:** after any slice.

---

## 2. Modules, Libraries and Checks That Arrive

| Module | Slice | Made by | Holds |
|---|---|---|---|
| `:core:reminders` | D1 | B | alarms, receivers, channels, sounds, vibrations, previews; Android library, plugin `habitspen.android.library`; floor 80 / 70 |
| `:core:security` | D4 | A | `AppLock`, `Authenticator`, `DeviceAuthenticator`, the lock's words; Android library; floor 80 / 70 without `DeviceAuthenticator`. The session store joins in Stage E |

- **Two new libraries,** both for the lock: `androidx.biometric:biometric` **1.1.0** and `androidx.fragment:fragment` **1.9.1**, the versions in today's app, so Android asks with the same window. 1.1.0 brings `appcompat` with it, which isn't banned; no code of ours uses it. After adding them: locks and checksums as in [stage-a-setup.md §5](stage-a-setup.md#5-locking-and-checksums), and a row in `Licences.kt` if `LicencesTest` asks for one.
- **None for reminders.** From Android 8 on, `AlarmManager`, `NotificationManager` and `Notification.Builder` do everything without `androidx.core`.
- **HP07** (constant log messages) comes with the first `Log` call, in D1. Nothing that is logged names a habit, a Routine, an ID or a time.
- **HP10:** its rows for `AlarmManager` … `Vibrator` and `androidx.biometric` are written with their API, and `AppLock` joins the types no composable takes. `Notification.Builder` belongs to the reminders row.
- **Coroutines:** `AppGraph` gets `val scope = CoroutineScope(SupervisorJob() + default)`, for the reminders and for receivers. `:core:reminders` makes no scope, `Channel` or `Mutex` of its own (HP10); how it stays in order is in [stage-d-reminders.md §3.3](stage-d-reminders.md#33-one-after-the-other).

---

## 3. What the Two Chats Share

### 3.1 The words in a notification's intent

A tap starts `MainActivity` with **one text extra**:

| | |
|---|---|
| Name | `com.habitspen.app.extra.REMINDER` |
| Value | `habit:<id>` or `routine:<id>` |

Chat 1 writes it (`ReminderTap.EXTRA` in `:core:reminders`). Chat 2 reads it (`AppLinks.kt` in `:app`). A reader accepts only these two kinds, split at the first `:`, with an ID that isn't empty; everything else is ignored, without a message.

Until chat 1 is there, chat 2 tries it from the PC:

```powershell
adb shell am start -n com.habitspen.app.next/com.habitspen.app.MainActivity --es com.habitspen.app.extra.REMINDER habit:<id>
```

### 3.2 Who writes where

| Files | Chat 1 (B) | Chat 2 (A) |
|---|---|---|
| `:core:domain` | new `routine/ReminderPlan.kt` | — |
| `:core:data` | — | `DeviceSettings.kt`: the case `AppLock` and its line in `applySetting`; its test |
| `:core:designsystem` | new `controls/HpEqualizer.kt` | `HpDialogs.kt`, `HpTimeStepper.kt`, new `HpCovered.kt` (§4.5) |
| `:feature:tiles` | `routine/`: `RoutineRingOptions.kt`, the editor's ViewModel, state and screen · `habit/`: the editor's ViewModel, state and screen · `navigation/TilesNavigation.kt` | — |
| `:feature:settings` | the Notifications page (new files), its row in the index, its entry | the lock section (new file), the row *Privacy & security* in the index, one line in the guest's Privacy page |
| `:feature:auth` | — | the lock screen |
| `:app` | `AppGraph`, `HabitsApplication`, `MainActivity` (start and refresh), `Features.kt` (hand `reminders` on), `OpenPages`/`HomeNavHost` for the links of the Notifications page | the manifest, `MainActivity` (fragment activity, lock, recents, tap), `AppGraph` (lock), `AppViewModel`, `AppRoot`, `HomeNavHost`, `Features.kt` |

**Chat 1 may change the named files of `:feature:tiles`,** which is laptopA's: chat 2 has nothing to do there. In `:feature:settings`, laptopB's, chat 2 changes the two named lines and adds one file. Both allow it here, so the log only lists it.

### 3.3 What the second one to finish does

[two-laptops.md §5](two-laptops.md#5-start-finish-join) makes it build and test the joined state anyway. Three things are added:

1. `AppLinks.kt` uses `ReminderTap.EXTRA` instead of its own copy of the name.
2. On the phone: a real reminder is tapped with the app open, in the background, closed, and locked.
3. `HomeNavHost.kt`, `Features.kt` and `MainActivity.kt` were touched by both: the lines of both stay.

---

## 4. App Lock (AC-06, the lock in ST-05 and GU-02)

Sources: `data/app_lock.dart`, `app_controller.dart` (*lock*), `ui/lock_screen.dart`, `ui/settings_cards.dart` (`_LockCard`), `main.dart` (Back), `MainActivity.kt` (recents); tests in `test/app_test.dart`, group *fingerprint lock*.

### 4.1 The types

```kotlin
// :core:security
enum class AuthOutcome { SUCCESS, CANCELLED, NOT_SET_UP, LOCKED_OUT, FAILED }
enum class AuthReason(@StringRes val text: Int) { UNLOCK, TURN_ON, TURN_OFF }
enum class LockProblem(@StringRes val text: Int) { NOT_SET_UP, LOCKED_OUT, FAILED }
interface Authenticator { fun isAvailable(): Boolean; suspend fun authenticate(reason: AuthReason): AuthOutcome }
class DeviceAuthenticator : Authenticator { fun attach(activity: FragmentActivity) }

data class LockState(val isLocked: Boolean, val hidesRecents: Boolean, val isAsking: Boolean, val problem: LockProblem?)
class AppLock(store: HabitStore, authenticator: Authenticator) {
    val state: Flow<LockState>
    val hidesRecents: Boolean                       // read at once, for onPause
    fun onHidden()
    suspend fun onShown()                           // asks if it is due
    suspend fun unlock()
    suspend fun setEnabled(on: Boolean): LockProblem?
}
// :core:data
data class AppLock(val enabled: Boolean) : DeviceSetting      // `on`, or the key is removed
```

`FakeAuthenticator` (a list of outcomes, a count of questions) goes into `:core:testing-android`. `AppLock` and `DeviceAuthenticator` live in `AppGraph`, so turning the phone, which makes a new activity, changes nothing about them.

### 4.2 When it is locked

**One remembered fact: `opened`, false when the process starts.** Everything else is worked out:

> locked = the lock is on (`meta.appLockEnabled`) **and** the person is in the app (`Mode.GUEST`, from Stage E also signed in) **and not** `opened`

So the first picture after a start already knows it, and there is no moment in which Home shows and the lock comes after.

| What happens | `opened` | Also |
|---|---|---|
| the process starts, also after Android closed the app | false | the question is due |
| the app is hidden: `onStop`, **not** while `isChangingConfigurations` | false | `problem` cleared, keyboard closed, focus dropped; the question is due if this locks |
| … while our own question is open for `UNLOCK` or `TURN_ON` | stays | on older phones the PIN is a screen of its own and hides the app |
| … while it is open for `TURN_OFF` | false | nobody gets round the lock by leaving in the middle |
| the question for `UNLOCK` succeeds | true | |
| the question for `TURN_ON` succeeds | true, **then** the setting is written | else the app would lock in front of the person |
| the question for `TURN_OFF` succeeds | true, then the setting is removed | |

Only being hidden locks. A question of Android's lying over the app (the notification permission) only pauses it and locks nothing. A file window or Android's own settings pages hide it, so it is locked on the way back, as in today's app; what was picked there still arrives and goes on under the lock.

### 4.3 When it asks

- **Once by itself:** as soon as the app is in front (`RESUMED`) and locked, at a start and at each return. The start animation isn't waited for.
- **Never again by itself** after it was closed or failed. The person taps the button. Turning the phone doesn't ask again either.
- **One question at a time:** while one is open, `unlock` and `setEnabled` do nothing.

`DeviceAuthenticator` is `BiometricPrompt` with title *"Unlock Habits Pen"*, subtitle *"Verify identity"* (the Flutter plugin's own), the reason as description, `setConfirmationRequired(false)`, allowed `BIOMETRIC_WEAK or DEVICE_CREDENTIAL`.

| Reason | Text |
|---|---|
| `UNLOCK` | Unlock to see your habits |
| `TURN_ON` | Confirm to turn on the lock |
| `TURN_OFF` | Confirm to turn off the lock |

| Android answers | Outcome | Said |
|---|---|---|
| success | `SUCCESS` | — |
| `ERROR_USER_CANCELED`, `ERROR_CANCELED`, `ERROR_NEGATIVE_BUTTON`, `ERROR_TIMEOUT` | `CANCELLED` | nothing |
| `ERROR_NO_DEVICE_CREDENTIAL`, or `KeyguardManager.isDeviceSecure` is false (then no window opens) | `NOT_SET_UP` | Set up a screen lock (PIN, pattern or password) in your phone's settings first. |
| `ERROR_LOCKOUT`, `ERROR_LOCKOUT_PERMANENT` | `LOCKED_OUT` | Too many tries. Wait a moment, or use your phone's PIN, pattern or password. |
| anything else | `FAILED` | That didn't work. Try again. |

`onAuthenticationFailed` (one wrong finger) is no answer; Android's window goes on by itself.

**Three traps:**

1. **`BiometricPrompt` says nothing at all** when it is started while the activity isn't in front, and the coroutine would wait for ever. So: not `RESUMED` → `CANCELLED` at once. An activity that ends for good while a question is open → `CANCELLED`.
2. **Turning the phone with the question open:** `attach` in `onCreate` makes a new `BiometricPrompt` with the same callback, and the library hands the open question over. The waiting coroutine lives in `AppLock`, not in the activity.
3. **On Android 8 and 9** the library draws its own window with `appcompat`. Try it once on an Android 8.1 emulator. If it needs an AppCompat theme, `Theme.HabitsPen` gets one. No emulator: *Not proven*.

### 4.4 The lock screen

`LockScreen(problem: LockProblem?, isAsking: Boolean, onUnlock: () -> Unit)`, `:feature:auth`, package `navigation`, stateless.

- `HpBackdrop`, **opaque** in every theme, glass included. Content centred, 32 dp at the sides, free space 3 parts above, 2 between, 2 below; it scrolls when the screen is short or the text large.
- Brand mark 76 dp · 28 · *"Habits Pen is locked."* 34 sp, tracking −1, centred, the full stop in the accent · 10 · *"Use your fingerprint to open it."* 16 / 500 muted. A problem takes this line's place: 16 / 600 in the colour for deleting, read out by itself, faded over 220 ms.
- **The button:** 96 dp round, border 2.5 dp accent, fill the reversed colour (dark themes: raised), finger icon 44 dp in accent, stroke 1.9. In light themes a shadow `0x330A0A0A`, 24 dp, spread −6, 12 dp down. It comes in from 0.72 to full size in 480 ms (spring), gives way to 0.94 under the finger, and is 0.65 see-through while a question is open (180 ms). TalkBack: *"Unlock"*. · 16 · *"Tap to unlock"* 15 / 600 muted.
- **Coming and going:** fade 280 ms and scale 1.03 → 1. Reduce motion: a short fade, no scale. *Remove animations*: at once. **Locking on hiding is always at once,** so that Android can't photograph a half-faded page.

### 4.5 Nothing gets past it

In `AppRoot` the layers are, from below: pages and sheets · toasts · **lock** · start animation. The toast host moves below the lock.

| Way round | What stops it |
|---|---|
| touching what lies below | the lock takes every touch |
| Back, by button or by gesture | does nothing while locked, whatever page, sheet or mode is open below |
| TalkBack, a hardware keyboard's Tab key | only the lock screen can be reached; the pages below are cleared for both |
| **windows of their own:** the questions of `HpConfirmCard`, the exact time in `HpTimeStepper` | Compose puts a `Dialog` **above** the whole app, so also above the lock. A new `LocalHpCovered` in `:core:designsystem`, true while locked, makes both draw nothing; they are back after unlocking, with what was set in them. So `ExactTimeDialog` keeps hour and minute outside the dialog's own content |
| the picture in recent apps | §4.6 |
| a tap on a notification | waits until the app is open (§5) |
| turning the phone, split screen, a second start from the launcher | one `AppLock` for the whole process; `launchMode="singleTop"`, `taskAffinity=""` as in today's app |

**What is below stays as it was:** the page, a half-written entry, an open sheet. A test looks for `Dialog(`, `Popup(` and `ModalBottomSheet(` in the app's sources and fails for each one that doesn't ask `LocalHpCovered`.

### 4.6 The picture in recent apps

`RecentsPrivacy.kt` in `:app` (window flags belong there):

- lock on, Android 13 or newer: `setRecentsScreenshotEnabled(false)`;
- lock on, every version: `FLAG_SECURE` is added in `onPause` and taken away in `onResume`. Screenshots in front stay possible, as today;
- lock off, or no longer in the app: both undone.

`onPause` asks `AppLock.hidesRecents`, which needs no coroutine.

### 4.7 The switch in Settings

A section, first on the guest's **Privacy & security** page, 26 dp above the note that stands there; from Stage E also on the account's page.

- *"Fingerprint lock"* / *"Protect the app with your phone’s biometrics every time it opens."*
- Card, radius 24, padding 12, 10, 6, 10: a circle of 40 dp with the finger icon, 20 dp · *"Lock with fingerprint"* 16 / 700 · *"Your phone’s PIN or pattern works too."* 14 / 500 muted, line height 1.35 · `HpSwitch`, TalkBack *"Lock with fingerprint"*.
- A tap asks first; the switch moves only after success. Dead while a question is open. A problem is a toast with the text of §4.3; closing the window says nothing.
- Index row *Privacy & security*: value *"Locked"* while it is on.
- `LockViewModel(store, lock)` in `:feature:settings`; `settingsEntries` gets the parameter `lock: AppLock`. (HP10: an entries function isn't a composable, so it may.)
- Starting as a guest and **Delete guest data** begin without a lock: the key isn't kept ([04 §3.1](04-persistence-and-upgrade.md#31-meta-keys)), and nothing more is needed.

---

## 5. A Tap on a Notification (SH-15)

Source: `home_shell.dart`, `_openFromNotification`.

1. `MainActivity` reads the extra of §3.1 in `onCreate` **only when Android's own `savedInstanceState` is null** and the intent isn't `FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY`, and in `onNewIntent`. So turning the phone, or coming back through recent apps the next day, doesn't open it a second time.
2. It becomes `AppLink.Reminder.OfHabit(id)` or `OfRoutine(id)`, kept in `AppViewModel` as `AppUiState.link` until it was followed ([ADR 0005](adr/0005-navigation-and-state.md) rule 8). A second tap before that takes the first one's place.
3. It is followed when Home shows **and** the app isn't locked. On Welcome it is dropped.
4. **Following it:** every page and sheet closes, without *"Discard unsaved changes?"*, as in today's app; the tab is Today, without a slide; the day is today.
   - `habit:` and the habit is still there, archived ones too → its page, opened from Home, with the back label *"Today"* (`HabitPageKey(id, BackTo.TODAY)`).
   - `habit:` and it is gone → only Today.
   - `routine:` → only Today. **It doesn't pick or scroll to that Routine:** today's app doesn't either, whatever the parity list said until today; [ADR 0005](adr/0005-navigation-and-state.md) rule 8 (*"Today on that routine"*) is read the same way (K10).

---

## 6. The Slices

Every slice ends with `./gradlew check` green, its tests in place and the `preview` build started on a phone, as in [stage-b.md §9](stage-b.md#9-the-slices).

### Chat 1, laptopB

**D1 · What rings, and the alarms.** *Read:* [stage-d-reminders.md](stage-d-reminders.md) §1 to §4, this file §2 and §3.
- *Owns:* `ReminderPlan.kt`; `:core:reminders` with `Reminders`, `AlarmBook`, `nextRing`, channels, the receivers, its manifest, the WAV files and the small icon.
- *LaptopA's files:* `AppGraph.kt`, `HabitsApplication.kt`, `MainActivity.kt` (start after the start animation, `refresh` in `onResume`), as in §3.2.
- *Tests:* `ReminderPlanTest`, `NextRingTest`, `RemindersTest`, `AlarmBookTest`, `RingChannelsTest`, `ReceiversTest`, `ReminderManifestTest`; which cases: [stage-d-reminders.md §7](stage-d-reminders.md#7-tests).
- *On the phone:* a habit with a time three minutes from now rings with the app closed; also after a restart (the A01 has a PIN: ask the owner to unlock it) and after `install_phone_build.ps1` ran again. The A01 has Android 12, where notifications are allowed from the start; on a phone with Android 13 or newer the permission is given by hand until D2: `adb shell pm grant com.habitspen.app.next android.permission.POST_NOTIFICATIONS`.

**D2 · Permission and previews in the editors.** *Read:* [stage-d-reminders.md](stage-d-reminders.md) §5, [stage-b-screens.md §6](stage-b-screens.md).
- *Owns:* `RingPreview`; `HpEqualizer`; the changes in `:feature:tiles` of §3.2.
- *Tests:* `AskPermissionTest` (every row of the table in §5.1 there), `RingPreviewTest`, additions to both editors' ViewModel tests, new pictures of the sound and vibration rows.
- *On the phone:* every sound and every vibration, also with the phone on vibrate; one sound cut off by another, by leaving the app, by saving; the permission question once, on the first saved reminder. **The A01 can't show that question** (Android 12); without the A15 it goes under *Not run*, and CHECK + FIX begins with it.

**D3 · The Notifications page.** *Read:* [stage-d-reminders.md](stage-d-reminders.md) §6, [stage-c-screens.md §2.1](stage-c-screens.md#21-index-st-01).
- *Owns:* the page, its ViewModel, its row. **`notyet/` keeps its sentence only for Log in and Create account.** Then the comparison of all of chat 1 with today's app: four themes, 2× text, TalkBack.
- *Tests:* `NotificationsViewModelTest`, `WhatRingsTest`, `NotificationsPageTest`, pictures; from `stats_settings_auth_test.dart`.
- *On the phone:* each state of the card, made with the commands of [stage-d-reminders.md §8](stage-d-reminders.md#8-trying-it-on-a-phone); the measurements there.

### Chat 2, laptopA

**D4 · The lock.** *Read:* this file §4, [stage-b.md §6 and §7](stage-b.md#6-movement-and-speed).
- *Owns:* `:core:security`; `LockScreen`; `HpCovered`; the layers in `AppRoot`; `RecentsPrivacy`; `MainActivity` as `FragmentActivity`; `DeviceSetting.AppLock`; the lock section and *"Locked"* in the index.
- *LaptopB's files:* `DeviceSettings.kt` and `DeviceSettingsTest.kt`, and the two lines in `:feature:settings`, as in §3.2.
- *Tests:* `AppLockTest` (every row of §4.2, each outcome, one question at a time, a prompt that never answers), `LockedStartTest` (no frame of Home before the lock), `LockCoversTest` (touch, Back over page, sheet, dialog and Edit layout, TalkBack, Tab key, toasts, the search for `Dialog(`), `RecentsPrivacyTest`, `LockScreenTest`, `LockViewModelTest`, `LockSectionTest`, pictures.
- *On the phone:* on, off; finger, wrong finger, PIN instead, closing the window; leaving and coming back; leaving while turning it off; turning the phone with the window open; recent apps with the lock on and off. On with no screen lock set up: **only with the owner's yes**, because taking away a phone's PIN is their decision; else *Not run*.
- *The person's finger is needed:* the agent asks the owner for these few minutes at the end of the slice, once.

**D5 · The tap on a notification.** *Read:* this file §3.1 and §5, [ADR 0005](adr/0005-navigation-and-state.md).
- *Owns:* `AppLinks.kt`, `AppUiState.link`, `launchMode` and `taskAffinity`. Then the comparison of all of chat 2 with today's app: four themes, 2× text, TalkBack, Reduce motion.
- *Tests:* `AppLinksTest` (texts that aren't a link, turned phone, from recent apps, `onNewIntent`), `FollowLinkTest` (over a page, a sheet, an editor with changes; locked, then opened; habit archived, deleted; on Welcome).
- *On the phone:* the command of §3.1 with the app open, in the background, closed and locked.

---

## 7. What Proves Each Row

| Rows | Slice | Proof |
|---|---|---|
| R-01, R-02 | D1 | `ReminderPlanTest`; a ring on the phone |
| R-03 | D1 | `RingChannelsTest`; `dumpsys notification` |
| R-04, the previews of E-05 | D1, D2 | WAV files equal byte for byte; `RingPreviewTest`; by ear |
| R-05 | D1 | `NextRingTest`, `RemindersTest`, `ReceiversTest`; restart, update, time zone on the phone |
| ST-04 | D3 | Notifications tests |
| AC-06 | D4 | `AppLockTest`, `LockCoversTest`, `LockedStartTest` |
| ST-05 (lock), GU-02 (lock) | D4 | `LockSectionTest` |
| SH-15 | D5, joined (§3.3) | `AppLinksTest`, `FollowLinkTest`; a real reminder tapped |

**The manifest** needs nothing new against cloud backups: `allowBackup="false"`, `fullBackupContent="false"` and `data_extraction_rules.xml`, which leaves out everything for backups and for moving to a new phone, are there since Stage A. `ReminderManifestTest` also checks these three in the finished app, so they can't get lost.

**For CHECK + FIX, look hardest at** the list in the [brief](stages.md#stage-d--reminders-and-app-lock), and at: the permission for exact times taken away while the app is closed (Android stops the app and forgets its alarms, so nothing rings until it is opened again; today's app is the same) · an inexact reminder that is still on its way when the app is opened (§3.4 of the reminders file) · a file window opened from *Data & sync* with the lock on · a restored backup while reminders are set · the lock turned off while leaving the app.

---

## 8. Choices Told (object if you disagree)

| ID | Choice |
|---|---|
| **C35** | When the phone's time zone or clock changes, reminders move to the new local time at once. Today's app moves them only the next time you open it. |
| **C37** | Each start of the app sets all its reminders anew. So they come back after Android's *Force stop* as soon as you open the app; today's app stays silent until you change a reminder. |
| **C39** | The page *"Reminders unavailable"* is left out. Today's app shows it when its reminders can't start, which can't happen here: the Kotlin app has no plugin that could fail. Today's release build does show it, because its notification icon is missing ([log of chat 1](../../logs/work/2026-12/2026-12-25-kotlin-stage-d-chat-1.md#follow-up)). |

No questions for the owner: the source and earlier decisions answer everything else.
