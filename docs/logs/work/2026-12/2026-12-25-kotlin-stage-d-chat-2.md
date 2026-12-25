# Kotlin Stage D, chat 2: App Lock and the tap on a reminder

## Branch, date and status

`feat/kotlin-d2-app-lock` · 25 Dec 2026 · laptopA, phone A15 only. **Slices D4 and D5 are built**, not committed. The checks with the owner's finger are done; they found one fault, now repaired. Kapp is `5.0.0`; Fapp was only read.

While this chat ran, the [A01 check](2026-12-25-kapp-a01-check.md) was committed and merged into `main` (`a786e6a`, 08:41), and the main folder moved to `main` with this chat's changes still uncommitted. The branch had no commits of its own, so it was moved up to that commit and checked out again. Both pieces of work share no file, and every check below ran with the A01 repairs in it.

## Owner decisions

**K22** (25 Dec 2026): the Kotlin app is called **Kapp** and the Flutter app **Fapp**, both with their version; work is on Kapp only, and Fapp is never changed, built or released, not even for repairs. In [decisions](../../../trackers/decisions-ui-and-product.md) and [README §4](../../../plans/kotlin-android-rebuild/README.md#4-rules-for-every-session).

## What the app does now

- **Settings › Privacy & security** has **Fingerprint lock**. Turning it on or off asks for the finger or the phone's PIN first; the row in Settings then says *Locked*.
- **With the lock on** the app opens to *Habits Pen is locked.* and asks once by itself; after that only the button asks. Leaving the app locks it again. The page, sheet or half-written entry below stays as it was.
- **Nothing gets past it:** no touch, Back, keyboard or screen reader reaches what lies under it, and the picture in recent apps is blank.
- **A tap on a reminder** closes whatever is open (without asking about unsaved changes), shows today, and for a habit opens its page. A locked app does this after it is opened. A Routine's reminder, or a habit that was deleted, shows Today.

## What was checked

**`./gradlew check :app:assemblePreview`: green,** the last time from an empty Gradle folder (18 min), which also wrote the lock files and checksums for the new fingerprint library. The recorded minimum number of tests went from 1,053 to 1,148; part of the rise is tests of chat 1 and of the A01 check that were not recorded then. New: `AppLockTest`, `DeviceAuthenticatorTest`, `LockCoversTest`, `LockedStartTest`, `RecentsPrivacyTest`, `AppLinksTest`, `FollowLinkTest`, `LockScreenTest`, `LockViewModelTest`, `LockSectionTest`, `LockOwnerTest`. The 11 new pictures were looked at.

**Found by the tests and repaired before anything reached the phone:** Back on the lock page would have closed Kapp with an error; a screen reader could still reach what lies under the lock.

**On the A15** (Kapp 5.0.0, preview build):

| What was done | What happened |
|---|---|
| *Privacy & security* beside Fapp 4.1.2+44 | same words and layout; the off switch is darker (*Follow-up*) |
| the switch tapped | Android's window: *Unlock Habits Pen · Verify identity · Confirm to turn on the lock · Use pattern* |
| that window closed; the phone turned with it open; Kapp left with it open | the lock stays off, one window only, nothing is said |
| Light, Dark, Black, Liquid Glass; 2× text | readable; at 2× the page scrolls to its last line |
| a reminder's words sent with a page, an editor with changes, the entry writer, the Journals sheet or the + menu open | all closed without asking, keyboard too; the habit's page, or Today for a Routine; no half-written entry was saved |
| the same with Kapp in the background, closed, and for an archived habit | the habit's page, back label *Today* |
| then: the phone turned; Kapp reopened from recent apps, after Back and after Android ended it | Today, the page is not opened a second time |
| **a real reminder** set for 11:03, Kapp closed, then tapped | rang at 11:06 (Android may delay it while exact alarms are not allowed); the tap started Kapp on that habit's page |

The habit made for that last test was deleted again, the notification permission put back to *not allowed*, and theme, text size and rotation restored.

**GitHub:** the last *Kotlin app checks* of `main` passed (run 51708724158).

**With the owner's finger** (seven touches, lock left off at the end):

| What was done | What happened |
|---|---|
| turned on | the switch goes on only after the finger; Settings says *Locked* |
| left by Home, looked at recent apps | Kapp's picture is blank; with the lock off again it shows the page |
| the locked page: Back, turned phone, a reminder tapped | stays locked; after unlocking, the reminder's habit page opens |
| a wrong finger, then the right one | refused, the window stays; opens |
| the pattern instead | opens |
| the phone turned with the window open | one window |
| left while turning the lock off | locked, asked again, and the lock still on |
| turned off | off after the finger; *Locked* gone |

**Fault found and repaired:** coming back from the recent apps, Android's window did not open by itself (only *Tap to unlock* worked), because Kapp asked while Android still counted it as not in front. It now asks once its window has the focus (`MainActivity`). Seen working on the phone from the recent apps, from Home and on a fresh start. No automated test: a laptop test can't make Android refuse. `./gradlew check` was green again with the repair (14 min).

**Not run**

- Turning it on with no screen lock set up: taking away a phone's lock is the owner's decision.
- A phone without a fingerprint (the A01 has no sensor): there the PIN or pattern should be asked.
- Android 8 or 9: no emulator here.
- TalkBack was not switched on; the names were read from the screen's accessibility tree.
- The lock's fade with *Reduce motion*; gesture navigation.
- The vulnerability scan of the three new libraries (`androidx.biometric`, `fragment`, `appcompat`): Docker was off. GitHub runs it after a push.

**Not proven:** that the library's own fingerprint window works on Android 8 and 9; a tap for a deleted habit or on Welcome only by tests. A screen recording of coming back shows no habits, but one dark picture before the window; whether the eye sees it is not known.

## Owner actions

Commands are in the report.

## Scope

`frontends/android/` and `docs/` only.

**For the other laptop** (files in laptopB's modules, as [stage-d.md §3.2](../../../plans/kotlin-android-rebuild/stage-d.md#32-who-writes-where) allows, and one beyond it):

- `core/data/DeviceSettings.kt` and its test: `DeviceSetting.AppLock`.
- `feature/settings`: `lock/` (new), the *Locked* value in the index, the lock's place on the guest's Privacy page, `settingsViewModelFactory`.
- **Beyond the plan:** `feature/settings/data/ConfirmCard.kt` draws nothing while the app is locked. It is a window of its own, so it would otherwise lie over the lock.

## Follow-up

- **Asked by the owner, to decide:** (1) a reminder rang 3 min 37 s late because *Alarms & reminders* is not allowed by default; ask for it when the first reminder is turned on? (2) The lock says *fingerprint* also on a phone that has none; and should there be a separate Habits Pen PIN or pattern? Fapp has neither change.
- **The off switch is darker in Kapp than in Fapp,** where it is pale grey. It is the shared `HpSwitch` of an earlier stage, so every switch in Kapp has it. For the CHECK + FIX chat.
- A change to `config/compose/stability.conf` alone doesn't make Gradle compile again on a laptop, so `check` keeps the old verdict until that module is rebuilt. GitHub builds from nothing and isn't affected.
- *Edit layout* stays on when a tapped reminder closes pages and sheets: it is a mode, not a sheet. The + menu does close.

## Files changed

- **New module `core/security`:** `Authenticator`, `DeviceAuthenticator`, `AppLock`, strings, two tests.
- **`app`:** `AppRoot`, `AppViewModel`, `HomeNavHost`, `MainActivity`, `AppGraph`, `Features`, manifest, themes (also new `values-v29`), build file; new `AppLink`, `RecentsPrivacy`; tests.
- **`core`:** `designsystem` (`HpCovered`, `HpDialogs`, `HpTimeStepper`), `ui` (`OnNewNumber`), `data` (`DeviceSettings` and test), `testing-android` (`FakeAuthenticator`).
- **`feature`:** `auth` (`LockScreen`, lock page, pictures), `settings` (`lock/`, index, Privacy page, `ConfirmCard`, pictures), `today`, `tiles`, `journal` (close their sheets when asked).
- **Build:** `settings.gradle.kts`, `libs.versions.toml`, `CoverageFloors.kt`, `stability.conf`, `test-counts.properties`, lock files, `verification-metadata.xml`, lint rules (only `:core:security` may use `androidx.biometric`).
- **Documents:** this log, `frontends/android/AGENTS.md`, the plan's `README.md`, `decisions-ui-and-product.md`.
