# Stage E check · accounts and sync

26 December 2026, laptopA. Kapp 5.0.0 on the A15 and A01, Fapp 4.1.2 source as reference.
The [join](stage-e.md#35-what-the-second-one-of-chats-2-and-3-does) was finished first.
These are the findings before repairs. Paths start in frontends/android. Line numbers refer to the checked version.

## Must fix

### E1 · Adding a restored guest backup to another account deletes habits

- **Where** — core/data, ReplyWrites.kt:67–97 and SyncRound.kt:77–84. The server's store.py:240,377 returns `not_found` without a copy when an ID belongs to somebody else.
- **See it** — make Read in A, sync it, save a backup, restore as a guest, log in to B and choose Add. The real server test GuestLiveTest failed at line 38. The habit was present after Restore and absent after sync. The smaller GuestMoveTest records `not_found` then `unknown_habit` for its log. The phone removed the habit, deleted its logs and broke journal links. The same rule affects other records with their own IDs.
- **Repair** — give only a new, live row refused for this reason a fresh ID. Change all links in the same transaction. Resend the affected rows, including children accepted without links. Keep stable IDs across retries. Respect deletions, existing server copies and quota refusals.

**Outcome** — Repaired in ReplyWrites, SyncRound, SyncWrites and CopyIdSql. The real test that lost Read passed with its linked records and a restart. On both phones a backup exported from a third account was restored and moved. Each of the three server exports had one habit, one Routine, one check-in and the right links. The three habit IDs were distinct. No change to the server or to Fapp.

### E2 · A pending sign-up follows the email to a different server

- **Where** — core/data, AccountDoor.kt:106,171–195 and ModeChanges.kt:108–115.
- **See it** — sign up on a self-hosted server. Back out of Log in, then tap Log in to finish. The A15 offered the default server again. With that email and a valid login elsewhere, the guest move bypassed the question. Both cases failed in GuestMoveTest.
- **Repair** — save the normalized server together with the pending email and require both to match for an automatic move.

**Outcome** — Repaired. After sign-up, closing Kapp and using **Log in to finish** on the A15 restored the local server and address. Logging in moved the restored backup. In the automated two-server test, the second server now gets a choice screen and the guest stays local until they choose.

## Should fix

### E3 · Debug build can close on Android's own disk reads

- **Where** — app, HabitsApplication.kt:76–84. After a fresh installation on Android 12 the debug guard stopped the app. The crash stack ends in Android's ActivityThread.getProfileSizeOfApp reading its own profile, with no app frame. A second launch worked.
- **Repair** — recognize just this system read. Keep checking app disk access. Repeat cold launches on the A01.

**Outcome** — During retesting the same guard caught two more system reads. Opening the A15 file picker woke another package through FreecessController.getAllRunningPackagePids. On the A01, restoring keyboard visibility read a task snapshot in TaskSnapshotLoader.loadTask. The latter happened after an interrupted guest transfer was retried. Reopening kept the moved habit. SystemReadTest checks the three exact class and method pairs. The exception applies to disk reads with no app frame. Cold starts and the file picker worked on the test phones after the first two repairs. The A01 locked before I could repeat the keyboard restoration with the last repair. Preview and release do not run this debug guard.

### E4 · Quick setup directs a self-hosted user to a different server

- **Where** — feature/settings, ai/SetupSections.kt:133–139 and strings_ai.xml:17–45.
- **See it** — sign in to a local server and open AI & MCP. Copy URL gives the server's address. The five guides point to the public service. AiPageTest failed on the first guide. Fapp has the same fixed examples.
- **Repair** — put the address being copied in the steps, preserving their wording.

**Outcome** — Repaired. Both phones displayed the local endpoint in the setup instructions. The custom-address test, the usual address and guide switching passed.

## Small

- **Fapp line wrapping** — feature/auth, login/LogInScreen.kt:98. On the A15 the guest subtitle fits on one line. Keep the original words and type size and compare the fonts across screens in Stage F.
- **No further confirmed faults** from the idle USB connection or a recreated Settings screen. Recheck a second login after Android recreates the activity in Stage F (app/HomeNavHost.kt:100). Check the lock's recent-apps picture with the owner before changing the screenshot behaviour on Android 12.

## Check by feature

| Rows | Fapp 4.1.2 reference and Kapp 5.0.0 checks |
|---|---|
| AC-02, AC-03, AC-05 | login_screen.dart, account_screens.dart, welcome_back_screen.dart. Both phones used the real form with a local address over USB. Password manager prompts declined. Login state, greeting and password privacy tests. |
| AC-04 | reset_code_screen.dart and account_screens.dart. Reset view models, code boxes, retry timing and saved-state tests. The A15 walkthrough with local mail is in the chat 2 log. |
| AC-07 | app_controller.dart. Identity, sign-out, wipe recovery, account deletion and interrupted move tests. Real sign-out and return on A15. One local account listed two devices. |
| GU-03, GU-04, GU-05 | guest_login_sheet.dart, settings_guest.dart, guest_merge.dart, local_db.dart. Sign-up, restore, room, same-name Groups, day notes, lost responses, process restarts and collisions. Guest Settings and all three entry points checked on the A15. |
| SY-02, SY-03 | sync_service.dart and server sync.py. Lost replies, pages, simultaneous changes, quotas and refusals. A01 CSV import reached A15. Both phones showed nothing waiting after a restart and manual sync. |
| SY-04, SY-05, T-19 | sync_service.dart. Local server restores in both modes and a purge. Automated timer, backoff, offline use and update card checks. |
| SY-06 | api_client.dart and the merged manifests. Addresses, redirects, version headers and error handling. No matching account email, token or authorization marker found in the two initial app processes' logs. |
| ST-02 | settings_cards.dart and settings_sheets.dart. A15 Account and sign-out, plus profile, email, password and deletion tests. |
| ST-05 | activity.dart and settings_cards.dart. Sessions and Recent activity on A15. Sign-in emails, devices, App Lock and privacy tests. |
| ST-06 | settings_screen.dart and import_sheet.dart. Real file pickers, export, restore, import, offline retry and Sync now. Unknown import result tested with a lost reply. |
| ST-07 | settings_ai.dart. Both phones opened the account page. Checked server address against setup steps. Created disposable keys on both. Android blocked screen capture of both one-time keys. Permissions, revocation and recent-apps protection tested automatically. |

Fapp was a read-only reference. Its installed builds cannot sign in to the HTTP test server. The [work log](../../logs/work/2026-12/2026-12-26-kotlin-stage-e-check-fix.md) distinguishes the local tests from checks that still need a person or a different environment.

## Result

The full check and preview build passed with 1,514 recorded tests. All 16 sync tests passed against the local API. Both phones launched the installed 5.0.0 previews. The original Flutter app still has the backup risk described in E1.

Stage E is ready for Stage F, with the remaining phone checks listed in the work log.
