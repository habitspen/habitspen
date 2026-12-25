# Kotlin Stage E, chat 2: log in, sign up, password reset

## Branch, date and status

`feat/kotlin-e2-log-in` · 25 to 26 Dec 2026 · laptopA · **Slices E4 and E5 are done; merge conflicts with chat 3 (`origin/main`) resolved. Not committed.** App: Kapp `5.0.0` (`frontends/android`); Fapp `4.1.2` (`frontends/mobile`) was only read and looked at.

## Owner decisions

None new.

## What the app does now

- **Log in and Sign up,** "Check your email.", and the greeting while the account arrives.
- **Forgot password:** a 6-digit code by email, typed into six boxes, then a new password.
- **A guest is asked** what becomes of the phone's habits: add them to the account, or use only the account's (after a second question, with a backup file offered).
- **A move that never finished is asked about** before anything would delete the unsent data.
- **First download:** Today, Tiles, Journal and Stats say what is arriving and show grey rows meanwhile.
- **Update required:** a card on Today when the server no longer takes this version.
- **The sign-in is kept locked with the phone's own key,** so it lasts after the app is closed.

Settings still says "Guest on this phone" after logging in: its account pages are chat 3 (E6).

## What was checked

**E4** (25 Dec 2026), `./gradlew check` green.

- **On the A15, debug build, against a server on the PC:** an `http://` address that isn't the PC is refused; a wrong password says so; the guest's card, **Cancel**, then **Add them to my account**: 60 habits and 1,946 logged days arrived; sign up to "Check your email."; log in before confirming gives the message and **Send a new link**; after confirming, **Log in to finish** moves the data.
- **The app closed in the middle of a move:** 424 of 1,946 days were up. Opened again, it went on by itself to 1,946. This was *not proven* in chat 1.

**E5** (25 to 26 Dec 2026).

- **`./gradlew check`:** green (26 Dec 2026), 1,393 tests. Its last lines: `check exit 0`.
- **The finished preview build is on the A15** and opens with its own guest data.

- **The stored sign-in on the A15:** its 3 tests passed (built with Gradle, run with `adb`).
- **On the A15, debug build, against a server on the PC:**

| Tried | What happened |
|---|---|
| server answers "too old" | Update required card above Today |
| server ends the sign-in | Log in page: "You were signed out. Log in again to keep syncing." |
| Forgot password, wrong code, right code, two passwords that differ, new password, log in | as planned; the code page opens the number keyboard and counts down to "send again" |
| slow first download | banner and grey rows on all four tabs, gone when the data is there |
| guest logs in: Use only my account's data, Save a backup file, Remove and log in | file written (425 kB), "Backup file saved.", greeting, the account's data |
| Back on the question card | closes it, like Cancel |
| keyboard open on Log in | the button can be scrolled to; Back closes only the keyboard |
| text at double size | Log in, the question card and Forgot password fit; the code boxes were fixed (below) |
| animations off | the code page and the greeting show at once |
| Dark theme | Log in and both question cards |
| gesture navigation | nothing under the gesture bar; the back swipe works |
| Android closes the app in the background | opens on Today, as Fapp does (C6); nothing typed is kept |
| screen built again (text size changed) | the typed email is still there, no password |

- **Beside Fapp `4.1.2` on the A15:** Log in, Sign up and Forgot password. After the fixes, Sign up and Forgot password sit within 2 dp of Fapp's. On a guest's Log in, Kapp's line under the title fits one line where Fapp's takes two, so what follows sits one line higher.

**Joined with chat 3 (`origin/main`)** (26 Dec 2026, conflict resolution only — no new features added):

- Resolved the four merge conflicts (`Features.kt`, `DataPage.kt`, `SettingsIndex.kt`, `SettingsNavigation.kt`), updated two chat-3 Settings tests (`AccountScreenshotTest.kt`, `SettingsIndexSignedInTest.kt`) from `onNotYet` to `onAccount`, merged duplicate `FakeServer.access` helpers (`FakeServerAccess.kt` into `FakeAccess.kt`), deduplicated the password-dots note in `frontends/android/AGENTS.md`, and added `com.habitspen.core.data.AiConnection` to `config/compose/stability.conf` (fixing the red Compose stability check from `main`).
- **`./gradlew check`:** green (1,504 tests; `config/test-counts.properties` updated with `-PupdateTestCounts`), **`./gradlew :app:assemblePreview`:** green.
- **Not run after the join:** on-phone walkthrough of the combined log-in + Settings account pages on the A15, and the remaining `stage-e.md` §3.5 follow-ups (removing `TestLogInActivity` and adding the guest confirmation status lines on Settings).

**Not run**

- **The A01.** Small screen and slow phone: CHECK + FIX.
- **TalkBack with sound.** Only the labels Android gets were read.
- **A password manager.** From Compose's code it saves what was typed, not the dots; not tried.
- **Liquid Glass and Black on the phone;** the screenshot tests draw all four themes.
- **A real email.** The server on the PC writes mail to a folder.
- **The preview build's Log in,** which takes only `https`. No password went to the real site.

**Not proven**

- **What happens if Android closes the app while the file window of the card's backup button is open.** From the code, an empty file stays behind and the app opens on Today.

## Mistakes found and repaired on the way

- A move that turned out unfinished left the guest's card on screen and did nothing.
- **"Backup file saved." was drawn behind the question card,** so nobody saw it.
- **The debug build ended itself when a backup was saved** on the A15: Samsung's own check reads a file on the app's thread, and the debug build's strict guard counted it. Preview and release have no guard.
- **With large text the keyboard covered the six code boxes.**
- **The big buttons were 48 dp tall instead of 60,** and the card's two buttons 48 instead of 56: the shared press effect sets 48 first, and a later `defaultMinSize` then does nothing.
- **A hidden password was handed to accessibility services as readable text** (Compose's own field does that). Now they get dots; autofill still gets the password. laptopB found and repaired the same in Settings.
- "Forgot password?" and "At least 8 characters" sat higher than in Fapp, and the line under the title was tighter.
- Today's grey rows touched the screen's edges.

## Owner actions

Run the merge-commit and branch-cleanup commands in the report. Still open for the remaining `stage-e.md` §3.5 finish (not done during conflict resolution): removing `TestLogInActivity`, adding the guest confirmation status lines on Settings, and trying the combined log-in + account Settings pages on the A15. Nothing to set up.

## Scope

`frontends/android/` and `docs/` only. The next push deploys nothing from this work, and no GitHub job but *Kotlin app checks* reads it.

### For the other laptop (laptopB)

- **Lines in your modules:** `StatsContent.kt` got the download banner and placeholder; `feature/settings` says `onAccount(signUp)` where it said `onNotYet`, with their tests. `:core:testing` got one new file, `FakeServerAccess.kt`.
- `AppGraph` uses `KeystoreSessionStore` now.
- **`LocalSyncNews`** (`core/ui/download`) tells a tab what is arriving and whether an update is required.
- **After `hpPress`, use `heightIn(min = …)`,** never `defaultMinSize`, for anything taller than 48 dp.
- **The join is this chat's:** chat 3 is in `main`, and four files clash (`Features.kt`, `DataPage.kt`, `SettingsIndex.kt`, `SettingsNavigation.kt`). After it come [stage-e.md §3.5](../../../plans/kotlin-android-rebuild/stage-e.md): delete `TestLogInActivity`, try the real Log in with every page of Settings, no "not yet" left; and the two guest lines on Settings you left for chat 2.
- The password fields of `feature/auth` and `feature/settings` could become one in `:core:ui`.

**GitHub's *Kotlin app checks* were red for `main` since chat 3's push:** `checkComposeStability` of `:feature:settings` found `MadeKey.connection` unstable. Repaired in the join by adding `com.habitspen.core.data.AiConnection` to `config/compose/stability.conf`.

***Next:*** finish the remaining `stage-e.md` §3.5 items (remove `TestLogInActivity`, guest confirmation status lines on Settings, A15 check of the combined screens), then Stage E, CHECK + FIX.

## Follow-up

For CHECK + FIX:

- **A guest's rows can be deleted from the phone when another account holds them.** The server refuses a row whose identity belongs to another account ("not found", `store.py`), and both apps then delete it from the phone. Seen once with a phone's data copied back by hand and moved into a second account. Likely also from a backup file, which keeps each row's identity: save it in account A, restore it as a guest, log in to account B on the same server. Read in the code, not tried. A and the file still hold the data. The same in Fapp.
- **The first request after more than 5 s of rest said "Can't reach the server"** over the cable to the PC. `:core:network` doesn't repeat a request that writes. Whether it happens against the real server is not known.
- **Some lines are up to 3% narrower than in Fapp,** most likely from how Compose rounds letter widths, everywhere in the app. "Your habits on this phone can come with you." fits one line in Kapp and two in Fapp. For Stage F's comparison.
- Gradle's locks don't cover `connectedDebugAndroidTest`, so phone tests are run with `adb`.
- If Android destroys the screen but keeps the app running, the next log-in may not jump to Today.

## Files changed

- **New:** in `feature/auth` the packages `burst`, `login`, `parts`, `reset`, `welcomeback`, `navigation`; `core/security/KeystoreSessionStore`; `core/ui` `count/CountUp` and `download/` (banner, grey rows, `SyncNews`); `feature/today/UpdateRequiredCard`; `app/SignedOutNavHost`; `core/testing/FakeServerAccess`.
- **Changed:** in `app` the graph, root, view model, navigation and `HabitsApplication`; `AppLock`; `HpColors`; Today, Tiles, Journal and Stats for the first download; Settings' two "not yet" doors.
- **Tests:** new ones in `feature/auth`, `core/security`, `core/ui` and the four tabs' modules, with 35 screenshots.
- **Build:** `libs.versions.toml`, two lockfiles, checksums, `stability.conf`.
- **Documents:** `stage-e.md` (tests as built, C43), the playbook's next text for laptopA, `frontends/android/AGENTS.md`.
