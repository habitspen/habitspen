# Android App (Kotlin): Notes for Agents

The Android app of **Habits Pen** (**Kapp**), in Kotlin and Jetpack Compose. The Flutter app it replaced (**Fapp**, `4.x`) was removed on 28 Dec 2026; its last source is commit `9482218`, and what tests still compare with it is saved in `core/testing/src/main/resources/flutter-answers/`. The `debug` and `preview` builds install as **Habits Pen (new)** (`com.habitspen.app.next`) and never touch the released app or its data. The `release` build is `com.habitspen.app` itself: it replaces the Flutter app, so the phone script refuses it without `-ReplaceFapp` (only Stage F's CHECK + FIX uses that, after the owner's yes).

## Where the Rules Live

- **Playbook & stages:** [../../docs/plans/kotlin-android-rebuild/README.md](../../docs/plans/kotlin-android-rebuild/README.md)
- **Two laptops at once: whose module is whose, how to join, which model fits:** [../../docs/plans/kotlin-android-rebuild/two-laptops.md](../../docs/plans/kotlin-android-rebuild/two-laptops.md)
- **System architecture & module allowlist:** [../../docs/plans/kotlin-android-rebuild/02-system-architecture.md](../../docs/plans/kotlin-android-rebuild/02-system-architecture.md)
- **Coding standards & automated gates:** [../../docs/plans/kotlin-android-rebuild/02b-coding-standards-and-slop-ban.md](../../docs/plans/kotlin-android-rebuild/02b-coding-standards-and-slop-ban.md)
- **Stage C's plan:** [stage-c.md](../../docs/plans/kotlin-android-rebuild/stage-c.md) (who builds what, shared names, slices), [stage-c-journal.md](../../docs/plans/kotlin-android-rebuild/stage-c-journal.md) and [stage-c-screens.md](../../docs/plans/kotlin-android-rebuild/stage-c-screens.md) (each screen)
- **Stage F:** [stage-f.md](../../docs/plans/kotlin-android-rebuild/stage-f.md) (split, slices), [stage-f-compare.md](../../docs/plans/kotlin-android-rebuild/stage-f-compare.md) (the walk, speed) and [stage-f-release.md](../../docs/plans/kotlin-android-rebuild/stage-f-release.md) (release build, clean start, pipeline), [what its check found](../../docs/plans/kotlin-android-rebuild/stage-f-check.md). Building for Google Play: [play-store-release.md](../../docs/product/play-store-release.md)
- **Stage E's plan and [check](../../docs/plans/kotlin-android-rebuild/stage-e-check.md):** [stage-e.md](../../docs/plans/kotlin-android-rebuild/stage-e.md) (the names screens call, slices), [stage-e-sync.md](../../docs/plans/kotlin-android-rebuild/stage-e-sync.md) (requests, one sync round, a guest's move) and [stage-e-screens.md](../../docs/plans/kotlin-android-rebuild/stage-e-screens.md)
- **Stage D:** [stage-d.md](../../docs/plans/kotlin-android-rebuild/stage-d.md) (App Lock, slices), [stage-d-reminders.md](../../docs/plans/kotlin-android-rebuild/stage-d-reminders.md) and [the check on both phones](../../docs/plans/kotlin-android-rebuild/stage-d-check.md)
- **Stage B's plan, whose rules for look, movement and speed still hold:** [stage-b.md](../../docs/plans/kotlin-android-rebuild/stage-b.md) (look, frame, slices) and [stage-b-screens.md](../../docs/plans/kotlin-android-rebuild/stage-b-screens.md) (each screen)
- **Stage A's plan and the project's setup:** [stage-a.md](../../docs/plans/kotlin-android-rebuild/stage-a.md), [stage-a-setup.md](../../docs/plans/kotlin-android-rebuild/stage-a-setup.md)
- **What the checks of Stages A, B and C found:** [stage-a-check.md](../../docs/plans/kotlin-android-rebuild/stage-a-check.md), [stage-b-check.md](../../docs/plans/kotlin-android-rebuild/stage-b-check.md), [stage-c-check.md](../../docs/plans/kotlin-android-rebuild/stage-c-check.md)

## Habits That Keep Screens Right

Each of these was wrong once and is now covered by a test:

- **Writes of a tab run one after the other,** each on what is stored when its turn comes (`TodayWrites`, `TilesWrites`). Name a row by its key, never by its number.
- **An editor or sheet that has its answer takes no more taps** while it slides away.
- **A tab in a mode** (Edit layout, Reorder, Group mode) tells the shell what ends it through `onMode`; Back and swiping follow from that.
- **Names people typed** get `.forName(name)` on their text style, or Arabic and Urdu lose letters where a line is cut.
- **Anything at the screen's edge** gets `hpSideInsets()`, for phones turned sideways.
- **Taller than 48 dp after `hpPress`** takes `heightIn(min = …)`: the press has set the least 48 dp by then, so `defaultMinSize` does nothing.
- **Swipes go through `detectHpSlide`:** a slow phone delivers a quick flick in one piece, and it reads that too. It also reads right on a row that its own drag moves. A row in a tab that runs out of its own pages hands the rest of the drag to the tabs through `LocalHpTabSwipe`.
- **12 or 24 hours** comes from `HpTheme.is24Hour`, never from `DateFormat` directly: it follows the phone's setting while the app is open.
- **A list that can hold hundreds of rows** inside a page that scrolls as a whole is a `NearColumn` (`:feature:tiles`). Never compose all rows in one frame. Rows that could fill the memory (a full phone has 512 habits in 128 Routines) keep only what is near the screen: `keepsFarRows = false`. In such lists make one object a habit, not one for each place it shows.
- **Every write from the server compares session and `epoch` first** (`RoundTurns`): a late answer never lands in another account's data.
- **A restored copy may have an ID that another account holds.** On a definite collision, change that ID and all links together. Never change IDs after a lost answer.
- **A deletion keeps the row's kind:** the server refuses a habit whose kind changes, deleted or not.
- **What someone opened or picked** outlives a turned phone: `rememberSaveable`, not `remember`.
- **A window of its own** (`Dialog`, `Popup`, a menu) lies over App Lock: it draws nothing while `LocalHpCovered` is true. A test searches for any that doesn't ask.
- **Android logs notification tags and intent addresses.** Use `reminderLabel` there and keep record IDs in extras. A delivery already on its way must respect a later edit.
- **A secret on the screen** (a new access key) keeps the window secure the whole time: an Android 12 phone takes the recent-apps picture before `onPause` can protect it.
- **Password fields hand accessibility services dots** (`editableText` in `:feature:auth` and `PasswordField` in `:feature:settings`): Compose's `BasicSecureTextField` hands them the text.
- **A request that may arrive only once** (log-in, sign-up, new key, import) gets a new connection (`ApiCalls`): OkHttp repeats a request lost on a closed one, but not these.
- **A test that starts the real `HabitsApplication`** hands it a phone that isn't debuggable, or StrictMode stays on for every test after it.
- **What the app asks a screen to do** (today again, close your sheets) is a number that grows, met once with `OnNewNumber`; a plain `LaunchedEffect` would run again after every page.

## Modules

| Module | Kind | Purpose |
|---|---|---|
| `build-logic/` | Included build | Convention plugins (`habitspen.*`), `ModuleRules`, `BannedDependencies`, `CoverageFloors`, `VersionCode`, `ParityRowsCheck` (every parity row is named by a test, or stands in `config/parity-without-test.properties` with a reason), Compose stability gate G6, offline Robolectric + Roborazzi setup, root G7/G8 checks |
| `:tooling:lint-rules` | JVM | Custom Android Lint checks (HP01, HP02, HP03, HP04, HP05, HP06, HP07, HP08, HP09, HP10, HP11, HP12, HP13, HP14) and their unit tests |
| `:core:model` | JVM | Pure records, IDs, colour/icon keys, `WeekdayMask`, days & `SystemZoneClock`, `DateText`, Dart-compatible text rules (`clampTypedText`), journal tags, 24 built-in prompts |
| `:core:domain` | JVM | Pure scoring engine (`Plan`, `HabitLog`, `StreakTable`, scores, streaks, rates, perfect runs, schedule shortening), routine timeline & Current rules, Groups rules/reorder/joins, and server-matched limits, checks, stamps, positions & typing caps |
| `:core:database` | JVM | Bundled SQLite `HabitsDb` (writer + reader connections, WAL, open inspection & `OpenProblem`), schema v1 & Flutter's SQL (`*Sql`, `*Row`, mappers), `WriteGate`, `WriteTx`, `ChangeSet`, `MetaKey` |
| `:core:data` | JVM | Single-writer `HabitStore`, `DeviceSettings` (`store.settings`), `StoreState`, immutable `Snapshot` with copy-on-write patching, writes by subject (`store.habits`, `store.routines`, `store.groups`), bounded LRU `Figures` cache (`trimMemory`), `WriteResult`, `NewHabit`, `WipeReason`, guest start & wipe maintenance, backup save and restore, imports and CSV exports (`store.backups`); accounts (`store.account`: log in, a guest's move, sign out, `actions` for Settings), sync (`store.sync`, one `SyncEngine` in the store's scope), `SessionStore` |
| `:core:importer` | JVM | Reads and writes the files a person picks or saves: the backup format, checked row by row, with Flutter's exact bytes, the two CSV exports, and imports (Habits Pen JSON, habits and journal CSV, Loop CSV and ZIP). Sees `model` and `domain` only, never the database |
| `:core:designsystem` | Android library | 4 themes, 4 accents, 9 habit colours, Outfit/Urbanist typography, spacing/shadows, the phone's 12/24-hour setting (`HpTheme.is24Hour`), Liquid Glass backdrop, motion/haptics, `HpIcon` + 144 icons + brand marks, all shared controls, `HpSheet`, `HpToastHost`, `HpSlidePager`, `LocalHpCovered` |
| `:core:ui` | Android library | Words shared by screens (refusals, days, log types, weights, sounds, vibrations, a Routine's times), `SheetGuard`, the habit Tile (`tile/`), the week strip and month calendar (`week/`), the first download's banner and grey rows, and what the tabs hear of the sync (`download/`), the counting number (`count/`), `ScaleDown`, `OnNewNumber` |
| `:core:sync-protocol` | JVM | The shapes of the server's requests and answers, `UploadChunks` (500 rows, 512 KB), `SyncRules` (what an answer means). Tested against answers recorded from the real server |
| `:core:network` | JVM | `HabitsApi` with its five parts (OkHttp), `ApiResult`, `ApiFailure`. HTTPS only, no redirects, nothing logged. Only `:core:data` calls it |
| `:core:reminders` | Android library | Everything that rings: `Reminders` (follows the store, sets only the alarms that differ), its two receivers, notification channels, the Routine sounds, the permission question, `RingPreview` (trying a sound or vibration). Works in one worker, without the store when an alarm comes |
| `:core:security` | Android library | App Lock: `AppLock` (locked = on, in the app and not opened since it was last hidden) and `DeviceAuthenticator`, Android's own fingerprint or PIN window. The only module that may import `androidx.biometric`. `KeystoreSessionStore` keeps the sign-in, locked with the phone's own key |
| `:feature:tiles` | Android library | The Tiles tab (habits, Groups, Reorder, Archived, Routines, Today's timeline), both editors (they ask for the notification permission after saving), their keys, `TilesTab` and `tilesEntries` |
| `:feature:today` | Android library | The Today tab: header, week strip and month calendar, Routine cards, the grid of Tiles with Groups and Completed, Edit layout, the + menu, the celebration; `TodayTab` |
| `:feature:auth` | Android library | Welcome with its playing preview, the lock page `LockScreen`, and the account pages: log in and sign up (`login/`), Welcome back (`welcomeback/`), password reset by code (`reset/`), with the guest's question cards |
| `:feature:journal` | Android library | The Journal tab (list, search, filters, scroll button, Journals sheet, journal editor), an entry's sheet with its day picker, and the writer: rich text field, toolbar, panels, prompts; `JournalTab`, `JournalOverlay`, `journalEntries` |
| `:feature:stats` | Android library | The Stats tab (tiles, month calendar, trend chart, completion and mood cards) and the Habit page (`habitPageEntries`) |
| `:feature:settings` | Android library | The Settings tab and its pages: Appearance, About and licences, Notifications, the guest pages, backup files, CSV exports, the import sheet, **Delete guest data**, the **Fingerprint lock** switch; for an account: `account/` (name, email, password, sign out, delete), the sync card and import into the account, `privacy/` (sign-in emails, devices, Recent activity), `ai/` (AI & MCP, access keys) |
| `:core:testing` | JVM (test-only) | `SharedFiles` (`shared/` & `backend/app/` reader), `MutableClock`, `TempHabitsDb`, `TempHabitStore`, `FakeServer` (accounts, rows and cursors, answers like the real one, can lose any answer; devices, Recent activity and AI keys through `FakeAccount` and `FakeSettingsRoutes`), `NoServer`, `SessionStoreContract` |
| `:core:testing-android` | Android library (test-only) | `ScreenshotRule` (Roborazzi 4-theme + 2× text matrix), `CompositionProbe`, `sampleSnapshot` and `FakeAuthenticator` |
| `:benchmark` | Android test (never packed) | `StartUpProfile` and `ColdStartBenchmark`: walk a copy of the app (`com.habitspen.app.bench`) and write the start-up profile the app packs |
| `:app` | Android app | `HabitsApplication`, `OldAppCleanup` (clears what the Flutter app left, before anything else runs), `AppGraph`, `MainActivity` (edge-to-edge, `ScrollRefreshRate`: the screen's full speed while a page scrolls, 60 Hz otherwise, a step slower on a phone that can't keep up, `core-splashscreen`), `AppViewModel`, `AppRoot`, Navigation 3 (`HomeKey`, `SheetSceneStrategy`), `HpLaunchIntro`, `ThemeCrossDissolve`, `HomeShell` + floating 5-tab `HpBottomBar`, `CannotOpenScreen`, Welcome while signed out, the lock's layer in `AppRoot`, `RecentsPrivacy`, `AppLink` (a tapped reminder) |

## Commands (From `frontends/android/`)

Set Java in PowerShell first if needed: `$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'`.

```powershell
# 1. Full quality gate (format, type-aware detekt, Lint, Compose stability, all tests (how many: config/test-counts.properties), Roborazzi, ratchet, locks, checksums)
.\gradlew.bat check

# 2. Record updated Roborazzi screenshot baselines after intentional UI changes
.\gradlew.bat recordRoborazziDebug

# 3. Auto-fix Kotlin formatting (ktlint via detekt)
.\gradlew.bat detekt --auto-correct

# 4. A new or changed icon: core/designsystem/.../icons/, and the same shape in core/testing/.../flutter-answers/icons.json
#    (IconShapesTest and the website's icons.test.tsx compare with that file)

# 5. Refresh dependency locks and SHA-256 checksums after changing gradle/libs.versions.toml (with an empty Gradle folder: stage-a-setup.md §5)
.\gradlew.bat resolveAllDependencies check :app:assemblePreview --write-locks --write-verification-metadata sha256 --no-configuration-cache

# 6. Make the sample backup both apps load (small or heavy)
python tool\make_sample_backup.py --size small --today 2026-12-23

# 7. The live tests of sync against the real server (Docker Desktop running; from the repository's root, not part of check)
backend\.venv\Scripts\python scripts\test_live_sync.py

# 8. Build and install Habits Pen (new) on a connected test phone
powershell -ExecutionPolicy Bypass -File tool\install_phone_build.ps1 -Serial <serial>

# 9. The release build without a key, and the look into its files (G9: size against config/size-budget.properties; --update-budget rewrites it, the log says why it grew)
.\gradlew.bat :app:bundleRelease :app:assembleRelease "-Phabitspen.unsignedRelease=true"
python tool\check_release.py --unsigned
python -m unittest discover -s tool
powershell -ExecutionPolicy Bypass -File tool\test_phone_backup.ps1 # mock adb, no phone needed

# 10. Make the start-up profile again (a phone with Android 13 or later, about 25 minutes; after screens were added or moved)
$env:ANDROID_SERIAL='RF8WC04AAZY'; .\gradlew.bat :app:generateBaselineProfile --no-configuration-cache
```
