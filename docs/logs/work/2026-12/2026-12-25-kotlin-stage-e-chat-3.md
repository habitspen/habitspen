# Kotlin Stage E, chat 3: the account pages of Settings

## Branch, date and status

`feat/kotlin-e3-account-pages` · 25 Dec 2026 · laptopB · **E6, E7 and E8 built and tried on the A01. Not committed.** App: Kapp (`frontends/android`), the Kotlin app. Fapp (`frontends/mobile`), the Flutter app, was only read.

## Owner decisions

- The owner allowed deleting exactly these from the A01: the test app `com.habitspen.app.stagecheck`, and `HPD25-450.json`, `HPD25-fixed.json`, `HPD25-time.json` in Download. Done, see below.

## What the app does now

A signed-in Kapp has every page of Settings:

- **Settings** shows the name and email, and beside *Data & sync* how the sync stands (*Up to date*, *3 pending*, *Offline* in red).
- **Account:** change the name, the email (by a link), the password; sign out; delete the account.
- **Data & sync:** the sync card with *Sync now*, three exports, and import into the account. With no connection nothing is sent and the file stays open. If the answer gets lost, it says it isn't sure.
- **Privacy & security:** under the fingerprint lock, the switch for sign-in emails, **Signed-in devices · n of 16** with *Sign out* per device and for all others, and **Recent activity**, with all of the last 90 days in a sheet.
- **AI & MCP:** the server address with *Copy URL*, the setup steps per app, connected apps and keys with their permissions and *Revoke*, and **New access key**, shown once. While that key sheet is open the phone takes no picture of the app: recent apps shows a blank card, and screenshots are refused.

A guest's pages are as before.

## What was checked

### The A01 before starting

Removed `com.habitspen.app.stagecheck` and the three `HPD25` files (no other `HPD25` file anywhere on the phone). Afterwards Fapp 4.1.0 and Kapp 5.0.0 were both still installed, their install times unchanged. Kapp was then installed again with `install_phone_build.ps1`.

### E6

- **`:feature:settings:check`: green.**
- **On the A01**, a debug build against a throwaway server on the PC: a guest's data moved into the account; *Sync now*; offline with one change waiting; import with the connection cut, then again with it back; name; email link; password; sign-out card; delete account (to Welcome).

Found and repaired on the way:

- **A hidden password was handed to accessibility services in plain text** (Compose's own field does that). Now they get dots.
- *Save* dropped a name typed and saved in the same moment.
- *Name saved* appeared behind the keyboard. Now the keyboard goes, as in Fapp.

### E7

**What Kapp does now:** **Privacy & security** of an account has, under the fingerprint lock, the switch for sign-in emails, **Signed-in devices · n of 16** with *Sign out* per device and for all others, and **Recent activity** with all of the last 90 days in a sheet. A guest's page is as before.

- **`:feature:settings:check` and `:core:testing:check`: green.** New: `DevicesTest`, `SignInEmailsTest`, `ActivityTest`, pictures `e7_*`.
- **On the A01:** switch on; a second session made from the PC appeared, was signed out and was gone, and Recent activity said so; five wrong passwords showed as one red row; *Show all activity* and Back.

### E8

- **`:feature:settings:check`, `:core:testing:check`, `:app:check`: green.** New: `AiPageTest`, `NewKeyTest`, `PermissionsTest`, `RevokeTest`, pictures `e8_*` (parity row ST-07), `SecretRecentsTest`.
- **On the A01:** key made and copied, one permission changed, key revoked; the server's log shows make (201), change (200), revoke (204).

Found and repaired on the way:

- **The new key showed in the recent-apps picture.** Protecting the window on leaving (what App Lock does) is too late on the A01's Android 12. The window is now secure the whole time the sheet is open; checked again, the card is blank.

***Next:*** the hand checks over all three slices.

### By hand on the A01

- **Key sheet:** Back closes the keyboard first and keeps the name, then the sheet; a short drag springs back, a long drag closes it.
- **Last row** reachable on every account page, with three buttons and with gestures.
- **Dark theme at 2× text:** Settings, the five account pages' tops and ends; *Create key* reachable. **Black, Liquid Glass, Light** looked at.
- **Animations off:** sheet and toast still come and go.
- **App killed and reopened:** Welcome (signed out, as expected until chat 2); no crash logged.
- **Labels** read from the accessibility tree: switches, Back.

The A01 afterwards: the morning's data restored from a backup file this chat saved first and then removed from the phone (14 habits, 4 routines, 303 journal entries, as the restore card counted); Light theme, three buttons, text size 1.0, animations on; the current `preview` build installed. Fapp 4.1.0 still installed, its install time unchanged.

### Full check

`gradlew check` over all modules: green (8 min 57 s). Tests, before → after: `:feature:settings` 74 → 180, `:core:model` 42 → 44, `:app` 87 → 90. `git fetch`: `main` had not moved, so nothing to join.

### Not run

- **Side by side with Fapp** on the phone for the account pages: Fapp accepts `https` only, so it can't log in to the test server. Texts and layout were taken from its source.
- **TalkBack** itself (only the labels were read).
- **App Lock** on the A01: it needs the phone's PIN.
- The A15 (laptopA's).

### Not proven

- Against the real server: everything on the phone ran against a throwaway one on the PC.
- Screenshots refused on the key sheet were seen only as failed captures, on this one phone.

## Owner actions

Run the commit commands from the report, then `git push origin main`. Nothing on the server.

## Scope

As Stage E's plan gives chat 3. Nothing of Fapp, the server or the web app was changed. A push leaves the server alone.

## Follow-up

- A sign-in lasts only as long as the app runs (chat 2 adds the real storage). The test door `TestLogInActivity` stays until then.
- **For Stage E's check:** App Lock may not hide the recent-apps card on Android 12 and older, like the A01: it protects the window on leaving, which was too late there for the key sheet. Not tried with the lock itself. Fapp does it the same way (`MainActivity.kt`, `onPause`).
- In Black and Liquid Glass the picked AI setup app is faint. The colours are Fapp's.
- A message about something that failed carries the same tick as a success (`ToastWords` has no error mark). Not compared with Fapp.
- A message can stand behind the keyboard (`HpToastHost`).

## For the other laptop

- **`:app` was changed**, for the key sheet: `Features.kt` and `MainActivity.kt` pass `onSecretShown`; `RecentsPrivacy` has `showsSecret`; new `SecretRecentsTest`.
- New in `:core:model`: `DEFAULT_SERVER` (`DefaultServer.kt`) and `timeAgo` (`TimeAgo.kt`).
- New in `:core:testing`: `FakeAccess.kt`, `FakeSettingsRoutes.kt`, more in `FakeAccount`.
- **Still chat 2's:** the guest index's *Waiting for you to confirm &lt;email&gt;* and *Log in to finish*. `SettingsIndex` now takes an `IndexUiState`.
- **Password fields:** Compose's `BasicSecureTextField` hands accessibility the plain text. `page/Fields.kt` hands it dots (`handOutDots`); the log-in screens likely need the same, and the two sets of fields could become one in `:core:ui`.
- `ConfirmCard` moved from `data/` to `page/`.

## Files changed

In `frontends/android/`:

- `feature/settings`: new `account/`, `ai/`, `privacy/`, `index/IndexViewModel.kt`, `data/SyncCard.kt`, `data/SyncViewModel.kt`, `page/` (`Avatar`, `Fields`, `SheetParts`, `ConfirmCard` from `data/`), `about/AboutLink.kt` (was `Links.kt`), `strings_account.xml`, `strings_security.xml`, `strings_ai.xml`; changed `DataPage`, `DataState`, `DataViewModel`, `FileWords`, `SettingsIndex`, `SettingsNavigation`, `SettingsParts`, `AboutPage`; tests and pictures `e6_*`, `e7_*`, `e8_*`.
- `core/model`: `DefaultServer.kt`, `TimeAgo.kt`, `TimeAgoTest.kt`.
- `core/testing`: `FakeAccess.kt`, `FakeSettingsRoutes.kt`, `FakeAccount.kt`, `FakeRoutes.kt`.
- `app`: `Features.kt`, `MainActivity.kt`, `RecentsPrivacy.kt`, `SecretRecentsTest.kt`.
- `config/test-counts.properties`, `AGENTS.md`.

Also this log and `docs/plans/kotlin-android-rebuild/README.md` (laptopB's next text).
