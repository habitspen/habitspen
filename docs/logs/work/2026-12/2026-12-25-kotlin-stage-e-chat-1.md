# Kotlin Stage E, chat 1: accounts and sync, under the screens

## Branch, date and status

`feat/kotlin-e1-sync` · 25 Dec 2026 · laptopB · **Slices E1, E2 and E3 are done**, joined with laptopA's Stage D chat 2. App: Kapp `5.0.0` (`frontends/android`); Fapp `4.1.2` (`frontends/mobile`) was only read.

## Owner decisions

None new. C10, C13, C14, C16 and C17, told earlier, are built as written.

## What the app does now

**On the screens: nothing new.** Log in and the account pages are chats 2 and 3. Underneath, Kapp can now:

- **log in and out.** Signing out empties the phone, but keeps its settings. If the server ends the sign-in, the phone keeps every row and says so.
- **sync like Fapp:** 0.8 s after a change, every 60 s while open, on coming back, and at the start. A lost answer, a full account, a restored server or 90 days without contact lose nothing.
- **move a guest into an account.** It first looks whether everything fits. Stopped anywhere, it goes on. A day note on both sides keeps both texts.
- **keep what the server has no room for** on the phone, and say so (C17). Fapp `4.1.2` deletes it.
- **import a file into an account,** with an honest *don't know* when the answer got lost.
- **answer everything Settings will ask:** name, password, email, devices, activity, AI keys, delete account.

A guest still makes no request at all. Only the debug build has the test log-in, and it takes only a server on the PC.

## What was checked

- **`./gradlew check`:** green, 1,246 tests (1,064 before Stage E). Format, rules, Lint, coverage, pictures, locks and checksums included.
- **Kapp against the real server** (`scripts/test_live_sync.py --kotlin`): 15 of 15. The same 15 stories Fapp is tested with.
- **Size:** the preview app went from 6,964,344 to 7,023,398 bytes with the network library and all of this.
- **Joined with laptopA's Stage D chat 2** (`b2e37f2`, which came into `main` meanwhile) in a copy outside the repository: `check :app:assemblePreview` green with 1,315 tests, run with an empty Gradle folder, so the checksums are complete too. The same lines clash in five files (`frontends/android/AGENTS.md`, `ReminderManifestTest`, `test-counts.properties`, `ApiOwnerDetector`, `ApiOwnerRules`), and git joins `MainActivity` without a word but with `onStop` twice, which doesn't compile. The join was done on this branch with the extra step of [two-laptops.md §5](../../../plans/kotlin-android-rebuild/two-laptops.md#5-start-finish-join), case 4. Preview app of both: 7,633,876 bytes.

**On the A01, against a server on the PC** (Android 12, 32-bit, 2 GB; the slow debug build, because only that one has the test log-in):

| Tried | What happened |
|---|---|
| guest uses all five tabs, leaves and returns (preview build) | Android counted **no network use at all** for the app |
| guest with 14 habits, 3,906 days and 303 journal entries moves into an account; app ended by force in the middle | 1,979 days were up, the rest was still marked on the phone. After logging in again everything went up: 4,236 rows, compared with the copy from before: nothing missing, nothing doubled |
| tick on the phone | on the server after 1.1 s |
| change on the "website", app open | on the phone after 43 s (it asks every 60 s) |
| change on the "website", back to the app | there at once |
| flight mode, tick, leave and return, flight mode off | tick kept, sent with the next round (53 s) |
| first download: 40 habits, 10,699 days, 553 journal entries, empty phone | habits to see after about 9 s, everything after 21 s |
| tick during that download | kept and sent |
| memory during that download | 274 MB at most, 124 MB afterwards |

The phone has its own data back (saved before, put back after), flight mode is off, and the joined preview build is installed: it starts, Settings shows the lock's page, and a guest still uses no network.

**Not run**

- **The A15,** which is on laptopA.
- **The website itself.** A small script sent the website's changes to the same server.
- **An import into an account on the phone:** it has no button before chat 3. Tested with the fake and the real server.

**Not proven**

- **Time and memory in the build people get.** All numbers are from the debug build, which is slower and needs more. At the end of the big download the screen stood still for 2 to 3 s there. Measure it again in Stage F with the real log-in.
- **That a move goes on by itself after a restart.** The sign-in is only kept while the app runs until E4 brings `KeystoreSessionStore`; so the phone test had to log in again. In the tests, where the sign-in lasts, it goes on by itself.
- **The move with a bad connection,** instead of an app that is ended.

## Mistakes found and repaired on the way

- **Deleting a percent or avoid habit was refused by the real server.** The phone's mark for a deleted habit always said *check*, and the server refuses a habit whose kind changes. It keeps its kind now; the test server has the same rule.
- A day note joined from two sides was sent although the account already had all of it.
- Rows held back for lack of room waited for a restart, although a deletion had made room. They go up in the same round now.
- `:core:data`'s tests ran out of memory in one run: 12 MB were left by the coverage tool from earlier tests. The backup test, the biggest, runs first now; the memory limit is unchanged.

- **The debug build ended itself at the first request:** its strict guard (`StrictMode`) also ends the app for connections without a label for Android's traffic figures, and OkHttp doesn't label them. No test on the PC could show that. The guard lets this one finding pass now and still stops at every other. Preview and release never had the guard.
- `check` also ran the 15 live tests, which need a server. They run only through the script now.
- `:core:database` had too few tests of its own for the new tables: `SyncTablesTest`.

## Owner actions

Commands are in the report. Nothing to set up.

## Scope

`frontends/android/`, `docs/`, and **`scripts/`: `test_live_sync.py` changed, `live_answers.py` new.** Without the new options the script does what it did. The GitHub jobs *Phone sync against a real server* and *Older phone app* run it.

### For the other laptop (laptopA)

- **Chat 2 calls only the names in [stage-e.md §3.1](../../../plans/kotlin-android-rebuild/stage-e.md#31-what-chat-1-hands-over-coredata),** corrected to what was built. New there: `account.unfinishedMove()`, `startGuest(evenIfMoveUnfinished)`, `features` answers with a reason, a `GuestChoice` stays open after a refusal.
- `AppGraph` uses `MemorySessionStore`: a sign-in lasts until the app closes. `KeystoreSessionStore` (E4) must pass `SessionStoreContract` and replaces that one line.
- `FakeServer` in `:core:testing` answers like the real one; screens' tests can log in against it.
- Nothing of laptopA's modules was changed. In `:app` only the lines the plan names.

***Next:*** laptopA: Stage E, BUILD chat 2 (E4). laptopB: BUILD chat 3 (E6). Both need Stage D's CHECK + FIX in `main`.

## Follow-up

- **Fapp `4.1.2` can send a guest's rows too early (rare; stays as it is, because Fapp is never changed, also not for a repair: K22).** While it looks whether the account has room, the sign-in is already set (`app_controller.dart:802`), and a sync that comes due in those seconds (`sync_service.dart:180`, 0.8 s after a change, or on returning to the app) uploads before the account's data was fetched. The account's day note of a day that both have can then be replaced by the phone's. Found because Fapp's own live test *a guest's data added to an account it already had* failed twice on this PC; on GitHub's faster machines the same test passes. Kapp can't do it: its sync gets the sign-in together with the mark for the move. New test: *nothing goes up while the account is searched for room*.
- **The same reason can turn the GitHub jobs *Phone sync against a real server* and *Older phone app* red** when a machine there is slow; *two phones stay in step* failed once here too, only under load. Running the job again is enough. A red one stops a deploy.
- The live tests and `--serve` need a quiet PC: next to a running `check` the server doesn't answer in time.

## Files changed

- **New modules:** `core/sync-protocol`, `core/network`.
- **New in `core/database`:** `SyncWrites`, `SyncRowSql`, `SyncTableSql`, `UnsentReads`, `GuestMoveWrites`, `GuestReads`.
- **New in `core/data`:** `AccountDoor`, `AccountActions`, `AccountTypes`, `AccountPages`, `AccountImport`, `ImportRequest`, `SyncDoor`, `SyncEngine`, `SyncRound`, `RoundTurns`, `ReplyWrites`, `Upload`, `WireRows`, `HeldBack`, `SessionStore`, `Sessions`, `ModeChanges`, `Publishing`, `RoomCheck`, `GuestPhone`, `GuestDownload`; changed: `HabitStore`, `HabitWrites`, `Backups`, `StoreState`, `StoreMaintenance`, `SnapshotPatcher`, `WriteResult`.
- **`core/model`:** `StoredSession`, the address rule. **`core/testing`:** `FakeServer` and its parts, `NoServer`, `SessionStoreContract`.
- **`app`:** `AppGraph`, `HabitsApplication`, `MainActivity`, manifests, network security config, licences, `src/debug` (test log-in).
- **Tests:** 26 new test classes in `core/data`, 6 of them with the real server; `SyncTablesTest`; `MergedManifestTest`, `ApiOwnerNetworkTest`.
- **Build:** coverage floors for the two modules, `liveSyncTest`, HP10's rows for OkHttp and `Json`, locks and checksums.
- **Documents:** `stage-e.md`, `stage-e-sync.md`, `02b`, `README.md` (laptopB's next text), `testing.md`, both `AGENTS.md`.
