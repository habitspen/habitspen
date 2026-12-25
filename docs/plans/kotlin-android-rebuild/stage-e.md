# Stage E: Accounts and Sync, in eight slices

Written 25 Dec 2026 from the [brief](stages.md#stage-e--accounts-and-sync). This file holds the split, what the three chats share, the slices and their proofs. What goes over the wire and when is in [stage-e-sync.md](stage-e-sync.md); what the screens do is in [stage-e-screens.md](stage-e-screens.md). Whose data is on the phone, the order of a guest's move and the reasons for a wipe stay in [04c](04c-accounts-writes-and-privacy.md). Flutter files are under `frontends/mobile/lib/`. **Where a number or text is missing here, the named source file has it; copy it, never invent it.**

**At the end of the stage** you log in with a test account and see the habits of the website. What you change on one side arrives on the other. A guest can move into an account and loses nothing.

---

## 1. Three Build Chats

| Chat | Laptop | Branch | Slices | What the owner sees at the end |
|---|---|---|---|---|
| **1 · Under the screens** | B | `feat/kotlin-e1-sync` | E1 requests · E2 log in, sync, sign out · E3 a guest's move, imports into an account | nothing new in the app itself. The report shows a test account's habits arriving on the phone, through a test door that only the debug build has (§3.4) |
| **2 · Getting in** | A | `feat/kotlin-e2-log-in` | E4 log in and sign up, Welcome back · E5 password reset, the guest's question, the first download on every tab | log in, sign up, reset a password, move a guest |
| **3 · The account's pages** | B | `feat/kotlin-e3-account-pages` | E6 Account, Data & sync · E7 devices, sign-in emails, Recent activity · E8 AI & MCP | every page of Settings is real |

**Before them:** chat 1 needs Stage C's CHECK + FIX and Stage D's chat 1 in `main`. Chats 2 and 3 need chat 1 and Stage D's CHECK + FIX, and then **run at the same time**; neither needs a line of the other's. The one that finishes second makes the join of §3.5.

**Good places to stop:** after any slice. Chat 1 is the riskiest of the whole rebuild; better two sittings than a hurried E3.

---

## 2. Modules, Libraries and Checks That Arrive

| Module | Slice | Made by | Holds |
|---|---|---|---|
| `:core:sync-protocol` | E1 | B | `@Serializable` shapes, `UploadChunks`, `SyncRules` (what an answer means); JVM; floor 90 / 85 |
| `:core:network` | E1 | B | `HabitsApi` with its five parts, `ApiResult`, `ApiFailure`; JVM; floor 85 / 75. The address rule, `normalizeServerAddress`, is in `:core:model`; shape ↔ row is in `:core:data` (`WireRows.kt`), the only module that sees both |
| `:core:security` | E4 | A | gets `KeystoreSessionStore` ([04 §6](04-persistence-and-upgrade.md#6-where-the-sign-in-is-kept-keystoresessionstore--sessionstore)); the module itself comes from Stage D |

- **Libraries**, versions looked up on the day, all from [ADR 0003](adr/0003-networking-and-serialization.md): OkHttp 5 (`okhttp`, `okhttp-coroutines`), kotlinx.serialization (`json`, `json-okio`) with its compiler plugin; for tests `mockwebserver3`. Locks and checksums as in [stage-a-setup.md §5](stage-a-setup.md#5-locking-and-checksums), rows in `Licences.kt`.
- **The manifest** gets `INTERNET`. The network security config refuses `http://`; the one of the **debug** build allows `localhost`, `127.0.0.1` and `10.0.2.2`. The `preview` build is like the release: HTTPS only. A test reads both merged manifests.
- **`GuestTest`'s sentence** *"no code of the app can reach the network yet"* becomes a stronger test: a guest's whole day (start, ticks, entries, backup, settings, 5 minutes of virtual time) against a client that fails the test at any request (GU-01): `GuestDayTest`.
- **HP10:** `okhttp3.*` only in `:core:network` and `AppGraph.kt`; `Json` of kotlinx.serialization only where [02b §4](02b-coding-standards-and-slop-ban.md#4-project-lint-checks-toolinglint-rules) lists it (the database and a ViewModel's draft used it before).
- **HP07** already guards logs. **Nothing about a request is logged,** not even its path or status, for HP07 lets only constant sentences through; no body, header, email, server name or token, in no build.
- **Size:** note the APK before and after E1 in the log ([size-budget](stage-a-setup.md)); R8 needs no keep rule for generated serializers.

---

## 3. What the Three Chats Share

### 3.1 What chat 1 hands over: `:core:data`

**As built by chat 1;** these names are fixed. Chats 2 and 3 call nothing else, and never `HabitsApi`. The doors are classes, not interfaces (HP05); a test makes a real `HabitStore` against `FakeServer`.

```kotlin
// ports and construction
interface SessionStore { suspend fun read(): StoredSession?; suspend fun save(session: StoredSession): Boolean; suspend fun clear(); suspend fun deviceId(): String }
class MemorySessionStore : SessionStore            // lasts until the app closes; AppGraph uses it until E4

// HabitStore.kt
val account: AccountDoor
val sync: SyncDoor

class AccountDoor {
    suspend fun features(server: String): Answer<ServerFeatures>                // No: couldn't be asked, with the reason
    suspend fun logIn(server: String, email: String, password: String): LogInResult
    suspend fun finishGuestLogIn(choice: GuestChoice, addPhoneData: Boolean): LogInResult
    fun cancelGuestLogIn(choice: GuestChoice)                                   // best effort, in the store's own time
    suspend fun unfinishedMove(): String?                                       // C14: the address, before Start without an account
    suspend fun signUp(server: String, email: String, password: String, name: String): Answer<String>   // a guest's sends its main journal and keeps the address
    suspend fun resendConfirmation(server: String, email: String): Answer<String>
    suspend fun sendResetCode(server: String, email: String): Answer<String>
    suspend fun checkResetCode(server: String, email: String, code: String): Answer<ResetTicket>
    suspend fun resetPassword(server: String, ticket: ResetTicket, password: String): Answer<Unit>
    suspend fun signOut(evenIfMoveUnfinished: Boolean = false): SignOutResult
    suspend fun refresh()                                                       // email, name, sign-in emails
    val actions: AccountActions                                                 // Settings' requests, §3.2
}

sealed interface LogInResult {
    data object LoggedIn; data object Moving
    data class Choose(val choice: GuestChoice)                                  // "Bring this phone's data?"
    data class UnfinishedMove(val email: String)                                // C14: ask before anything is deleted
    data class DoesNotFit(val message: String)
    data class Failed(val problem: Problem)
}

sealed interface Answer<out T> { data class Ok<T>(val value: T); data class No(val problem: Problem) }
data class Problem(val message: String, val code: String?, val retryAfter: Duration?, val offline: Boolean)

class SyncDoor {
    val status: StateFlow<SyncStatus>
    val pendingChanges: Flow<Int>                                               // counted only while somebody looks
    suspend fun syncNow(): Boolean                                              // "Sync now"
    fun appOpened(); fun appLeft()                                              // from MainActivity
    fun dismissRefused()
}
data class SyncStatus(
    val running: Boolean, val firstDownload: Boolean, val downloading: Boolean, val downloadedRows: Int,
    val lastSyncedAt: Long?, val problem: String?, val offline: Boolean, val updateRequired: Boolean,
    val refused: String?, val onlyOnThisPhone: List<String>,                    // C17: ready lines, "3 habits: …"
)
```

- `Problem.message` is ready to show, in today's words ([stage-e-sync.md §2](stage-e-sync.md#2-when-a-request-fails)). Screens look at `code` only for the few cases named in [stage-e-screens.md](stage-e-screens.md).
- **In the snapshot:** `Mode.SIGNED_IN`; `StoreMeta` gets `server`, `userName`, `sessionEnded: SessionEnd?` (`SIGNED_OUT`, `ACCOUNT_DELETED`, `DELETED_HERE`, `FINISH_MOVE`) and `signInEmails: Boolean?` (today `Boolean`; null until the server said it).
- `sessionEnded` lives in memory only. It is what Log in shows as its first note, and is gone after the next log-in or **Start without an account**.
- `Moving` and `LoggedIn` differ only in Welcome back's words.
- **A `GuestChoice` stays open** after `DoesNotFit` or `Failed`: it can be answered again, or cancelled.
- **`store.startGuest(evenIfMoveUnfinished = false)`** answers `WriteResult.Gone`, and changes nothing, while a guest's move is unfinished (C14). Ask with `account.unfinishedMove()`, then call it again with `true`.

### 3.2 `AccountActions`, for chat 3

Each asks the server and changes nothing on the phone but the four values that `meta` holds.

`rename(name)`, `setSignInEmails(on)`, `changePassword(current, new)`, `changeEmail(email, password)`, `deleteAccount(password)`, `devices()`, `signOutDevice(id)`, `signOutOthers()`, `activity(offset, limit)`, `connections()`, `createKey(name, permissions)`, `setPermission(id, right, on)`, `revoke(id)`: all `suspend`, all return `Answer`. Their types (`SignedInDevice`, `AccountEvents`, `AiConnections`, `AiRight`, `NewAiKey`) are in `AccountPages.kt`. A `401` in any of them ends the session exactly as in a sync round. `deleteAccount` wipes afterwards (`AccountDeleted`).

`store.backups.applyToAccount(picked, mode)` is the signed-in half of Stage C's `apply`: `ImportOutcome` has `Imported`, `OverLimit`, `Refused(message)`, `Unknown`, `Gone`. After `OverLimit` and `Refused` the file still waits, so that the other way can be tried ([04c §6](04c-accounts-writes-and-privacy.md#6-imports-into-an-account-three-outcomes)).

### 3.3 Who writes where

| Files | Chat 1 (B) | Chat 2 (A) | Chat 3 (B) |
|---|---|---|---|
| `:core:sync-protocol`, `:core:network` | all | — | a missing field, if any |
| `:core:model` | `StoredSession`, `ServerAddress` text rules | — | — |
| `:core:database` | `known`/`dirty` statements, guest move, purge (new files) | — | — |
| `:core:data` | everything of §3.1 and §3.2 | — | repairs only |
| `:core:security` | — | `KeystoreSessionStore` | — |
| `:core:testing` | `FakeServer`, `SessionStoreContract` | — | — |
| `:core:ui` | — | `DownloadBanner`, the grey placeholders | — |
| `:feature:auth` | — | all of its new screens | — |
| `:feature:today`, `tiles`, `journal` | — | the first download | — |
| `:feature:stats` | — | the banner's one line and the placeholder | — |
| `:feature:settings` | — | — | all |
| `:app` | `AppGraph` (client, session store, doors), `HabitsApplication`, `MainActivity` (`appOpened`, `appLeft`), manifests, `src/debug` | `AppRoot` (signed out, Welcome back), `AppGraph` (one line: the real session store), `Features.kt` (auth), `notyet/` goes | `Features.kt` (settings), `PageStack` links |
| `scripts/test_live_sync.py` | the option `--kotlin` | — | — |

**Two exceptions told in advance.** Chat 2 may put one line and one placeholder into `:feature:stats`, laptopB's: chat 3 has nothing to do there. **Chat 1 changes a file in `scripts/`,** so its report begins with the warning of README §4 rule 11: the jobs *Live sync* and *Older phone app* both run this script, and a red one of these stops a deploy. Without `--kotlin` the script does exactly what it does today, and the chat runs it both ways.

### 3.4 The test door of the debug build

Chats 1 and 3 have no Log in screen. `app/src/debug/` gets `TestLogInActivity`, which exists in no other build:

```powershell
adb reverse tcp:<port> tcp:<port>
adb shell am start -n com.habitspen.app.next/com.habitspen.app.TestLogInActivity --es server http://localhost:<port> --es email live-test@example.com --es password <the script's>
```

It calls `account.logIn`, and shows the result as one line of text. **Only for the throwaway account of a local server,** never for a real or a `test-accounts.local.md` account: what is typed after `am start` can be read in the phone's log. The second one to finish (§3.5) deletes it, and `MergedManifestTest` proves that `preview` never had it; for the release Stage F's `check_release.py` does ([stage-f-release.md §3](stage-f-release.md#3-what-may-be-in-the-file-check_releasepy)).

`python scripts/test_live_sync.py --serve` keeps the throwaway server running and prints port, email and password; it is part of the same change to the script.

### 3.5 What the second one of chats 2 and 3 does

1. Deletes `TestLogInActivity` and `MemorySessionStore`'s use in `AppGraph`.
2. On the phone: log in on the real screen, then every page of chat 3; sign out from Settings and arrive at Log in; log in again to the same account.
3. Searches for `notyet`: nothing may be left.

---

## 4. The Slices

Every slice ends with `./gradlew check` green, its tests in place and the app started on a phone, as in [stage-b.md §9](stage-b.md#9-the-slices).

### Chat 1, laptopB

**E1 · The requests.** *Read:* [stage-e-sync.md](stage-e-sync.md) §1 and §2, [ADR 0003](adr/0003-networking-and-serialization.md).
- *Owns:* `:core:sync-protocol`, `:core:network`, `FakeServer` in `:core:testing` (keeps accounts, rows and cursors, answers like the real one, can lose any answer), manifests, HP10's rows.
- *Tests:* `ShapesTest` (each shape against answers recorded from the real server: a file per request, made once with `scripts/test_live_sync.py --kotlin --record`), `HabitsApiTest` (each function: address, headers, body), `FailureMapTest` (table of [stage-e-sync.md §2](stage-e-sync.md#2-when-a-request-fails)), `HttpsOnlyTest`, `NoRedirectTest`, `ServerAddressTest` (Flutter's cases), `UploadChunksTest` (500 rows, 512 KB, one row bigger than that alone, order of the tables), `SilentLogTest`.
- *On the phone:* nothing to see; the app starts, a guest makes no request (`adb shell dumpsys netstats detail`, before and after).

**E2 · Log in, sync, sign out.** *Read:* [stage-e-sync.md](stage-e-sync.md) §3 to §6, [04c §1, §3 and §4](04c-accounts-writes-and-privacy.md#1-sessions-and-whose-data-this-is).
- *Owns:* `SessionStore`, `AccountDoor` without the guest's half, `SyncDoor`, `SyncEngine`, the new states of `Mode`, `StoreMeta`, `WipeReason`; `hasValidRecoveryState` learns the new reasons; the test door; the live test.
- *Tests:* `IdentityMatrixTest`, `LogInTest`, `SyncTimesTest` (virtual time: 0.8 s, 60 s, on return, wait of a `429`), `SyncRoundTest` (each step, each special answer), `LostAnswerTest` (every request of a round lost before and after the server saved it), `RefusedRowsTest` with C17, `SignOutTest`, `WipeResumeTest`, `QuietRoundTest` (nothing new → nothing published), the real round in `WriteGateTest`; `LongScheduleStoreTest`'s last part; **the 15 live tests** ([stage-e-sync.md §8](stage-e-sync.md#8-the-live-test)).
- *On the phone:* the test door. A habit ticked on the phone is on the local website after about a second, one ticked there arrives within a minute or on returning to the app. Flight mode, ticks, flight mode off.

**E3 · A guest's move, and imports.** *Read:* [04c §2 and §6](04c-accounts-writes-and-privacy.md#2-a-guests-move-into-an-account), [stage-e-sync.md §7](stage-e-sync.md#7-a-guests-move), [03 §7.5](03-domain-core-spec.md#75-limits-by-operation).
- *Owns:* the guest's half of `AccountDoor`, `RoomCheck`, `AccountActions`, the import into an account.
- *Tests:* `RoomCheckTest` (each limit, just fits and one too many), `GuestMoveTest`, `GuestMoveCrashTest` (every stop of 04c §2.4), `JoinDayNotesTest`, `UnfinishedMoveTest` (C14), `AccountDeletedDuringMoveTest`, `ImportOutcomeTest`, `AccountActionsTest`.
- *On the phone:* a guest with a restored sample moves into the throwaway account through the test door; all of it is on the local website. The app closed in the middle of the move and opened again.
- *Measured on the A01, in the log:* the first download of an account with a year of data; ticking while it runs; memory at its highest.

### Chat 2, laptopA

**E4 · Log in, sign up, Welcome back.** *Read:* [stage-e-screens.md](stage-e-screens.md) §1 to §4, [04 §6](04-persistence-and-upgrade.md#6-where-the-sign-in-is-kept-keystoresessionstore--sessionstore).
- *Owns:* `KeystoreSessionStore`; `AuthScaffold` and its fields and buttons; `LogInScreen`, `CheckEmailScreen`, `WelcomeBackScreen` with the burst; `AppRoot`'s signed-out state; **Log in** and **Create account** on Welcome and in the guest's Settings (`onLogIn`, `onCreateAccount` exist as links since Stage C). `notyet/` is deleted.
- *Tests:* `KeystoreSessionStoreTest` (on the phone, `connectedDebugAndroidTest`: `SessionStoreContract`, a key gone, a value damaged), `LogInViewModelTest` (each row of the tables in §2 there), `CooldownTest` (Flutter's `cooldown` cases), `WelcomeBackTest`, `NoSecretsSavedTest` (no password or code in the saved state), pictures in four themes and at 2× text; from `test/stats_settings_auth_test.dart` and `test/app_test.dart`.
- *On the phone:* log in to a **real test account** (`starter`, then `year`; the owner types nothing, the agent uses `test-accounts.local.md` and writes no email or password into any file); wrong password; unconfirmed address; self-hosted address that isn't one; sign up up to *"Check your email."* **only against the local server,** so that no email is sent to anyone; the app closed and opened: still logged in.

**E5 · Password reset, the guest's question, the first download.** *Read:* [stage-e-screens.md](stage-e-screens.md) §5 to §7, [04c §2.3](04c-accounts-writes-and-privacy.md#23-recovery-guest_move--1-and-no-usable-session).
- *Owns:* `ForgotPasswordScreen`, `ResetCodeScreen`, `NewPasswordScreen`, `GuestChoiceCard`, `UnfinishedMoveCard`; `DownloadBanner` and placeholders on Today, Tiles, Journal and Stats; the *Update required* card. Then the comparison of all of chat 2 with today's app: four themes, 2× text, TalkBack, Reduce motion.
- *Tests (as built):* `ResetViewModelsTest`, `CodePageTest`, the guest's card in `LogInViewModelTest`, `UnfinishedMoveCardTest`, `FirstDownloadTest` in each tab's module, `UpdateRequiredCardTest`, pictures.
- *On the phone:* reset with a code from the local server (it writes emails to its log); a guest with habits into an account that has others: added; the other way: only the account's; cancelled; an account that is full.

### Chat 3, laptopB

**E6 · Account, and Data & sync.** *Read:* [stage-e-screens.md](stage-e-screens.md) §8 and §9, [stage-c-screens.md §2](stage-c-screens.md).
- *Owns:* the signed-in index, Account with its three sheets and the sign-out card, the sync card, export and import for an account.
- *Tests:* `SettingsIndexSignedInTest`, `AccountPageTest`, `ChangeEmailTest`, `ChangePasswordTest`, `DeleteAccountTest`, `SignOutCardTest`, `SyncCardTest` (each row of the table in §9 there), `ImportIntoAccountTest`, pictures.
- *On the phone (A01):* through the test door against the local server: name, password, delete account; Sync now; flight mode; import with the connection cut.

**E7 · Devices, sign-in emails, Recent activity.** *Read:* [stage-e-screens.md](stage-e-screens.md) §10.
- *Owns:* the account's Privacy & security page (the lock's section of Stage D stands first on it), the activity sheet.
- *Tests:* `DevicesTest`, `SignInEmailsTest`, `ActivityTest`, `TimeAgoTest` if Stage C has none, pictures.
- *On the phone:* a second session made with `curl` against the local server appears, is signed out, is gone.

**E8 · AI & MCP.** *Read:* [stage-e-screens.md](stage-e-screens.md) §11.
- *Owns:* the page and its two sheets. Then the comparison of all of chat 3 with today's app: four themes, 2× text, TalkBack.
- *Tests:* `AiPageTest`, `NewKeyTest` (shown once, never in the saved state, never in the recent-apps picture while its sheet is open), `PermissionsTest`, `RevokeTest`, pictures.
- *On the phone:* a key made, copied, its permissions changed, revoked, against the local server.

---

## 5. What Proves Each Row

| Rows | Slice | Proof |
|---|---|---|
| SY-02 | E2 | `SyncTimesTest`, `SyncRoundTest`, `LostAnswerTest`, live test |
| SY-03 | E2 | `RefusedRowsTest`; the texts `SyncCardTest` (E6) |
| SY-04 | E2 | `SyncRoundTest`, live test (`restore resend`, `restore discard`, `housekeeping`) |
| SY-05, T-19 | E2, E5 | `SyncTimesTest`; the card's picture |
| SY-06 | E1 | `HabitsApiTest`, `HttpsOnlyTest`; merged manifests |
| GU-03 | E3, E4 | `GuestMoveTest`; `LogInViewModelTest` |
| GU-04 | E3 | `GuestMoveTest`, `GuestMoveCrashTest`, live test |
| GU-05 | E3, E5 | `RoomCheckTest`; `LogInViewModelTest` |
| AC-02, AC-03, AC-05 | E4 | `LogInViewModelTest`, `WelcomeBackTest` |
| AC-04 | E5 | `ResetViewModelsTest`, `CodePageTest` |
| AC-07 | E2, E4 | `IdentityMatrixTest`, `LogInTest`; the note on Log in |
| ST-02, rest of ST-06 | E6 | Account and sync tests |
| rest of ST-05 | E7 | devices, emails, activity |
| ST-07 | E8 | AI tests |

**For CHECK + FIX, look hardest at** the list in the [brief](stages.md#stage-e--accounts-and-sync), and at: the session used while the phone is locked after a restart · the same account on both apps of one phone (today's and the new one: two devices, two device IDs) · a sync round while a backup restore, a wipe or a theme change waits for the gate · the clock of the phone set wrong by a day (`updated_at` decides who wins) · a tap on a reminder while Welcome back is showing · App Lock with the app opened by its first log-in.

---

## 6. Choices Told (object if you disagree)

| ID | Choice |
|---|---|
| **C41** | *Signed-in devices* counts to **16**. Today's app says *"of 8"*, an old number: the server has allowed 16 since 16 December. |
| **C43** | A refused import, sign-up or log-in never keeps what you typed as a password when Android closes the app meanwhile. Email and name are still there while the app's process lives (a turned phone, a screen built again); after Android has closed the app it starts on Today ([C6](02-system-architecture.md)), as Fapp does. |
| **C45** | While the sheet with a new access key is open, the picture in *recent apps* is hidden, because the key is shown only once. |

C10, C13, C14, C16 and C17, told earlier, come true in this stage. **No questions for the owner:** the source and earlier decisions answer everything else.

**Seen on the way, not changed:** today's Flutter app shows *"of 8"* too (`deviceLimit` in `ui/settings_cards.dart`). It is only the text; the server decides.
