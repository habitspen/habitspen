# Stage E · accounts and sync, check and repairs

## Branch, date and status

`fix/kotlin-stage-e-check` · 26 Dec 2026 · laptopA. Finished, ready for Stage F. Uncommitted.
Kapp 5.0.0. Fapp 4.1.2 on the A15 and Fapp 4.1.0 on the A01 were read-only references.
The two screen branches were already joined at `a94aa36`. Kotlin app checks on that revision passed.

## Owner decisions

None new. The owner asked for the unfinished join first and the backup loss checked especially closely. K22 keeps Fapp unchanged.

## What the app does now

- The guest's Settings card names the address waiting for confirmation. The card, Account, Data & sync and AI & MCP offer **Log in to finish**. The temporary login activity is gone. The normal form uses Android’s protected sign-in storage. The manifest test also checks that the temporary login is gone. A search for `notyet` in the app found no placeholders.
- If someone restores a guest backup from account A and chooses **Add them to my account** in B, the server may already know the record numbers in A. Kapp gives those copies fresh IDs and updates every link to them in the same step. Nothing in A is changed. An ordinary lost reply keeps the same IDs.
- Finishing a guest sign-up returns to the server used to create the account. The same email elsewhere needs a decision before any guest records move.
- The AI setup guides use the address the account supplies. The debug build recognizes three Android disk reads that stopped the walkthrough.

## What was checked

[Findings and parity by feature](../../../plans/kotlin-android-rebuild/stage-e-check.md). Join completed first. The findings list preceded the sync and screen repairs. The extra system traces in E3 were found while repeating the walkthrough.

- **Before repairs** — `backend\.venv\Scripts\python scripts\test_live_sync.py --kotlin` ran 16 tests. Only the new GuestLiveTest failed, when Read was present after Restore and missing after Add. `.\gradlew.bat :core:data:test --tests "*GuestMoveTest"` reproduced the same loss in memory and exposed the two server/address failures. AiPageTest failed on the local setup address.
- **After repairs** — all 16 real-server tests passed, including the expanded backup round trip with a Routine, Group, habit, log, journal, linked entry and prompt. The source account kept its ID and the destination kept its new one after a restart. The other live cases include server restore, purge, lost connectivity, two phones and rejected rows.
- **Both physical phones** — isolated debug installs under a temporary application ID, with no access to the existing databases. Android's three secure session tests passed on each phone, including a repeat with both phones locked. Only a loopback server and disposable local accounts were used. Mail went to a temporary folder. Looked at Fapp's guest Settings, Log in, Sign up and Forgot password on both.
- **A15** — created a guest account, checked the confirmation text and all four buttons, confirmed by local email and logged in. Opened Data & sync, AI & MCP, Privacy & security, About and Account. Signed out to Log in, logged back in, saw both devices and recent activity. Killed and reopened to the habit imported on the A01.
- **A01** — picked a CSV, cut the USB connection to the server and tried Import. The sheet stayed with the error. Restored the connection and imported it. Saved the result to a JSON file.
- **The reported loss on the phones** — restored that file with Android's picker on both phones. On the A15 signed up to another account, restarted, used **Log in to finish** and checked the address was still local. On the A01 chose an existing account. Cut the connection at **Add**, verified the question stayed open and tried again. Android's debug guard tripped during keyboard restoration after the transfer. Reopening kept the result. Checked the source and both destination exports directly. All three held exactly one habit, one Routine and one linked check-in. Three different habit IDs. Both phones showed the habit after a restart, with the original streak. **Sync now** showed nothing waiting and AI & MCP used the local address.
- **Access key screen** — created disposable access keys on the local accounts. While the one-time key was visible the A15 captured only a black area and system bars, and the A01 returned no image. The local server and its temporary database have since stopped. The personal apps remained installed. Removed the disposable copies, USB port forwards and test files from both phones. Restored Wi-Fi and mobile data on both.
- **Retry tests** — the phone kept one habit with its log when the first reply with the new ID was lost. After two refusals the copy stayed on the phone and uploaded on the next successful sync. Both targeted test classes passed (11 tests).
- **Final checks** — the first full run flagged argument names. Fixed the calls and reran `.\gradlew.bat check -PupdateTestCounts :app:assemblePreview --continue`. Passed, 1,514 recorded tests across 21 modules. The changed modules passed 91 app, 216 data, 63 database and 182 Settings tests with no skips. The final repeat of `backend\.venv\Scripts\python scripts\test_live_sync.py --kotlin` passed all 16 again. Local document links and `git diff --check` passed.
- **Installed** — ran `powershell -ExecutionPolicy Bypass -File frontends\android\tool\install_phone_build.ps1 -Serial RF8WC04AAZY` and repeated with `-Serial R9PN108PDGJ`. The 64-bit A15 and 32-bit A01 previews both launched cleanly. Both were locked at this point. Checked the version, running processes and restoration of connectivity settings over USB.
- **Not run** — production, external email, a real HTTPS sign-in, the website UI, saving credentials into password managers, spoken TalkBack, reboot behind a PIN, changing the system clock, and opening a real reminder during the greeting. No biometric or PIN was supplied. Signing both apps into the same account on one phone was skipped. Fapp's signed-in pages were compared by source because it cannot sign in to the local HTTP server.
- **Not proven** — App Lock's Android 12 recent-apps picture with a real unlock, file-picker process death, repeating the A01 keyboard restoration on the final debug build after the screen locked, and the final release performance on a year of data. The login password managers offered to save credentials. No test password was saved into either service.

## Owner actions

The report includes the commands for the branch. They exclude an unrelated transcript that appeared while the work was paused. Once the join is on main, laptopA can start Stage F chat 1 with the A15, and laptopB chat 2. No release or server action.

## Scope

Kapp, documentation and the live-test count in the root agent notes. Kotlin app checks cover the application changes. No changes to the backend, website, Fapp, shared fixtures, scripts, deployment or workflows.

## Follow-up

- Fapp 4.1.2 still has the original backup risk. Keep the backup file and the original account. Kapp's fix cannot rebuild a row already removed from the only copy.
- Repeat the A01 keyboard restoration after interrupting Add, with the phone unlocked. Also recheck the jump to Today after a second login following activity recreation. The A15 guest login subtitle in Kapp fits a line where Fapp 4.1.2 takes two. Compare the fonts across screens in Stage F. No repeatable failure after idle time on the local API.
- Open question for the owner only if App Lock exposes the recent-apps picture on Android 12. Should Kapp then block foreground screenshots while App Lock is enabled? Keep the current foreground screenshot behaviour pending verification. Access keys already prevent screenshots while visible.

## Files changed


The 42 files below include the shared count file. The modules marked laptopB are the ones changed on laptopA for this check.

- **Documents and build** — `AGENTS.md`, `docs/architecture/testing.md`, `docs/logs/work/2026-12/2026-12-26-kotlin-stage-e-check-fix.md`, `docs/plans/kotlin-android-rebuild/README.md`, `docs/plans/kotlin-android-rebuild/stage-e-check.md`, `docs/plans/kotlin-android-rebuild/stage-e-screens.md`, `docs/plans/kotlin-android-rebuild/stage-e-sync.md`, `docs/plans/kotlin-android-rebuild/stage-e.md`, `frontends/android/AGENTS.md`, `frontends/android/config/test-counts.properties`.
- **app** — `AndroidManifest.xml`, `TestLogInActivity.kt` (deleted), `debug/res/values/strings.xml`, `HabitsApplication.kt`, `MergedManifestTest.kt`, `SystemReadTest.kt`.
- **core:data (laptopB)** — `AccountDoor.kt`, `GuestPhone.kt`, `HabitStore.kt`, `ModeChanges.kt`, `ReplyWrites.kt`, `RoundTurns.kt`, `SyncRound.kt`, `GuestLiveTest.kt`, `GuestMoveTest.kt`, `LostAnswerTest.kt`, `RefusedRowsTest.kt`.
- **core:database (laptopB)** — `CopyIdSql.kt`, `SyncWrites.kt`, `SyncTablesTest.kt`.
- **feature:settings (laptopB)** — `AiScreen.kt`, `SetupSections.kt`, `DataPage.kt`, `GuestPages.kt`, `IndexViewModel.kt`, `SettingsIndex.kt`, `SettingsNavigation.kt`, `SettingsParts.kt`, `strings.xml`, `strings_ai.xml`, `SettingsIndexTest.kt`, `AiPageTest.kt`.
