# Stage F: The Release Build, the Clean Start, Google Play

Belongs to [stage-f.md](stage-f.md). *Kapp* and *Fapp* as defined there. Built by chat 2 on laptopB, which **never gets the upload key**: everything here is made and tried with no key or with the throwaway phone-test key.

---

## 1. Signing

| Key | Who has it | Used for |
|---|---|---|
| **Upload key**, `habits-upload.jks` | the owner, on laptopA. Agents never open it, its `key.properties` or its password | the `.aab` for Google Play |
| **Phone-test key**, `%USERPROFILE%\.android\habitspen-phone-test.jks` | both laptops ([two-laptops.md §8](two-laptops.md#8-setting-up-laptopb)); a throwaway key, its password stands in Fapp's phone script | trying the release build on our two phones |
| **no key** | everybody, GitHub, F-Droid | `-Phabitspen.unsignedRelease=true` |

Stage A built the rule already: without one of the three the build stops with a message, and it never takes Android's debug key instead. Kapp reads `frontends/android/key.properties` (git-ignored), with the same four lines as Fapp's.

**The owner, once, on laptopA,** in a terminal of their own. It copies the file that tells Gradle where the key is; the key itself stays where it is:

```powershell
Copy-Item frontends\mobile\android\key.properties frontends\android\key.properties
```

**The owner, for each release,** in `frontends\android`:

```powershell
.\gradlew.bat check
.\gradlew.bat :app:bundleRelease :app:assembleRelease
python tool\check_release.py --signed
```

| File | For |
|---|---|
| `app\build\outputs\bundle\release\app-release.aab` | Google Play |
| `app\build\outputs\apk\release\app-release.apk` | installing by cable, all three chip types in one file |

`--signed` prints whose certificate the files carry. It has to be `CN=Habits Pen` with the fingerprint that `make_upload_key.ps1` printed; the phone-test key and Android's debug key are refused by name. A certificate is public, so an agent may read this output.

## 2. The Release Settings

- **Version:** `habitspen.versionName=5.0.0` gives version code 5,000,000 ([ADR 0001](adr/0001-directory-and-cutover.md) rule 3). Google Play takes each number once, so **every upload needs a new name:** `5.0.1`, `5.0.2`. `habitspen.minVersionCode` goes from 42 to **44**, the highest number Fapp ever had.
- **R8** shrinks code and resources as in `preview` since Stage A. `proguard-rules.pro` stays empty until something breaks; then it gets one rule for one class with the reason above it. Never `-keep class com.habitspen.** { *; }`, never `-dontwarn` for everything.
- **What is found by name at run time** needs a look: the four sounds in `res/raw` (`keep.xml` of `:core:reminders`), `ic_stat_habit`, the generated shapes of requests, Navigation's saved keys, `SavedStateHandle` drafts. The icon is the very thing Fapp lost in its release build.
- **`dependenciesInfo { includeInApk = false; includeInBundle = true }`** (choice C57).
- **Left out of the file:** `kotlin-tooling-metadata.json`, `DebugProbesKt.bin`, `META-INF/*.version`.
- **Crash reports stay readable:** the bundle carries `mapping.txt` by itself, and Play Console uses it. `check_release.py` proves that it is in there.
- `preview` stays the release build with another name (`.next`, *Habits Pen (new)*) and Android's debug key. **Every setting above goes into `release`, from which `preview` is made,** or the walk would look at another app than the one people get.

## 3. What May Be in the File: `check_release.py`

Gate G9, in one Python script without extra packages, for the PC and GitHub alike. It reads the finished `.aab`, the `.apk` and `mapping.txt`, prints every finding, and ends red if there is one. It replaces `ReleaseContentsTest`, which [stage-e.md §3.4](stage-e.md#34-the-test-door-of-the-debug-build) names: a test inside `check` would have to build the release each time.

| Looks at | Must be |
|---|---|
| name, version | `com.habitspen.app`, *Habits Pen* without *(new)*, the version of `gradle.properties` and its computed code, minimum 26, target 36 (`aapt2 dump badging`) |
| debuggable, test-only, `profileable` | none of them |
| manifest | `allowBackup="false"`, launcher `com.habitspen.app.MainActivity`, no `android:process` |
| chip types | exactly `arm64-v8a`, `armeabi-v7a`, `x86_64`, each with the same libraries |
| 64-bit libraries | every `LOAD` part aligned to 16,384 bytes, and in the `.apk` stored uncompressed at a multiple of 16,384. Google Play [asks for this](https://developer.android.com/guide/practices/page-sizes) of apps for Android 15 and newer; 32-bit ones are exempt |
| never in it | `TestLogInActivity`, `MemorySessionStore`, `com.habitspen.core.testing`, `10.0.2.2`, `libflutter.so`, `flutter_assets`, any `.db`, `.jks`, `.properties` with a password, and the text *"Comes in a later stage of the new app."* Classes are searched in `mapping.txt`, because R8 renames them |
| always in it | `raw/hp_sunrise`, `hp_chime`, `hp_soft_bell`, `hp_marimba`, `drawable/ic_stat_habit`, both fonts, `assets/dexopt/baseline.prof` |
| size per phone type | at most 2 % above `config/size-budget.properties` |
| the bundle | holds the mapping |

**Permissions and open doors** stay in `MergedManifestTest`, which gets `release` beside `debug` and `preview` (one word in `app/build.gradle.kts` and one in the test; reading the manifest needs no key). It also learns the receivers and providers that are open **with** a permission, by name. So `config/lint/manifest-allowlist.txt` of [02b §1](02b-coding-standards-and-slop-ban.md#1-the-gate) isn't needed, and a new permission stops every `check`, not only GitHub.

**Size** is calculated, without Google's `bundletool`: for each chip type all entries of the `.apk` but the other types' libraries, each compressed as Google Play sends it (deflate, level 9). That is not Play's number to the byte, but the same rule every time, and growth is what counts. `--update-budget` writes the file; the log says why it grew. Before the first budget, the size of the `.aab` and the three numbers go into the log beside Fapp's 21.3 MB for the A01.

## 4. The Phone Script

`install_phone_build.ps1` learns `-BuildType release`. It builds `assembleRelease` for the phone's chip, signed with the phone-test key through `android.injected.signing.*`, exactly as Fapp's script does, and looks for the key with the same message.

**It would replace Fapp, so it refuses,** unless `-ReplaceFapp` is written too. With it, in this order:

1. checks the backup's JSON, format, version and main lists. A `4.x` install requires `-BackupFile <path>` or `-SignedInAndSynced`. For this trial the owner requires a tested backup on each phone (§6).
2. pulls every installed APK and checks each certificate against the phone-test key. Copies the backup and checks its hash. Keeps any previous recovery folder alongside the new `%TEMP%\habitspen-fapp\<serial>\` copy.
3. `adb install -r`, **without opening the app**.

`-PutFappBack` uninstalls the release Kapp, installs the saved app file, and says which backup to restore. It stops if there is no saved app file.

**Only CHECK + FIX uses these two switches,** after the owner's yes. Chat 2 tries the refusals, not the replacement.

## 5. The Clean Start Over the Old App: `OldAppCleanup`

Decided in [ADR 0014](adr/0014-start-fresh.md) rule 6 and choice C19: installed over Fapp, Kapp first clears everything Fapp kept, as *Clear storage* in Android's settings does.

### 5.1 What it does

A class in `:app` with three things handed in, so that a test can play Android: the app's data folder, `clearUserData: () -> Boolean` (really `ActivityManager.clearApplicationUserData()`), and `waitForTheEnd: () -> Unit`. `HabitsApplication.onCreate()` calls it **right after `super.onCreate()`: before StrictMode** (it looks at the disk on the main thread, once, on purpose) **and before `graph` is touched.**

| `files/habits.db` (Fapp's) | `databases/habits.db` (Kapp's own) | Then |
|---|---|---|
| no | no or yes | nothing: every ordinary start |
| **yes** | **no** | `clearUserData()` |
| yes | yes | **nothing, ever** (choice C51). Kapp's own habits are worth more than a tidy phone |

| Android's answer to `clearUserData()` | Then |
|---|---|
| `true` | Android ends the app in a moment. Nothing else may run meanwhile, or it would write into a folder that is being emptied: wait up to 3 s on this thread. If the app still lives, go on as an ordinary start |
| `false`, or an exception | go on as an ordinary start. Kapp makes its own database, so no later start ever tries again |

- **Why the middle row is needed:** as first written ([04 §6.1](04-persistence-and-upgrade.md#61-what-the-old-app-left-oldappcleanup-app-choice-c19)), only Fapp's file counted. Had Android refused once, the person would have used Kapp, and the next start would have deleted *their new habits*.
- Fapp's file is only asked whether it exists. Nothing opens, copies or deletes it.
- **Every start passes here:** a tap, the message that the app was updated, a restart of the phone, an alarm. After an update Android sends that message by itself, so usually the phone is clean before anyone opens the app.
- No text on the screen: the person sees the app close once at most, or nothing.

`OldAppCleanupTest` (Robolectric): each row of both tables; the store isn't opened before the answer; a second start after `false` doesn't ask again.

### 5.2 Tried without touching Fapp (slice F5)

Kapp's **debug** build on the A01 has its own app ID, and its folder can be written from the PC. A server from `scripts/test_live_sync.py --serve` runs beside it.

1. Log in to the throwaway account; a habit with a reminder; allow notifications. `adb shell dumpsys alarm` names alarms of `com.habitspen.app.next`: write down how many.
2. **Must not clear:** `adb shell run-as com.habitspen.app.next sh -c 'mkdir -p files; : > files/habits.db'`, force stop, start. Everything is still there.
3. **Must clear:** end the app, delete `databases/habits.db*` the same way, start. The app closes. Then: 0 alarms, notifications not allowed, no `files/habits.db`, no `shared_prefs`; the next start shows Welcome and isn't logged in.
4. **By the update:** the state of 3 again, then `adb install -r` of the same build, not opened. Android's log shows *clear data* for the app within 10 s.
5. **By an alarm:** the state of 3 again with an alarm one minute ahead, the app ended with `adb shell am kill` (a force stop would cancel the alarm). At the minute the app is cleared and nothing rings.

## 6. Installed Over Fapp, in CHECK + FIX

The last step of the stage, on each phone, **only with the owner's yes** ([stage-f.md §6](stage-f.md#6-what-the-owner-decides), question 1). [two-laptops.md §3](two-laptops.md#3-the-phones) forbids it everywhere else.

1. **Before:** a guest's Fapp: **Settings › Data & sync › Save a backup file**, pulled to the laptop and read once with Kapp *(new)*, so that it is known to be good. A signed-in one: **Sync now**, *0 changes waiting*. Theme and accent written down.
2. **The state of a tester:** signed in where possible, some habits with reminders. Fapp's release build never sets an alarm (its icon was shrunk away), so *"alarms are gone"* is proven by §5.2, not here. The log says so.
3. `install_phone_build.ps1 -BuildType release -ReplaceFapp …`. **Not opened for a minute.** Android's log shows the clearing.
4. Open: Welcome. No name, email or habit of before. Notifications not allowed yet.
5. As a guest: a habit, a reminder in two minutes, close, it rings. **Install the same release again, restart the app, force stop, restart the phone: the habit is still there each time.**
6. Restore Fapp's backup: the same habits, scores of ten past days compared with pictures from step 1. Then log in with a test account.
7. Every tab, both editors, a CSV export, an import, App Lock, the licence list: once, in this build.
8. `-PutFappBack`, restore its backup or let the owner log in, theme and accent. The log names what could not be put back.

## 7. The Pipeline

**`ci.yml`:**

| Job | Now | Then |
|---|---|---|
| `android` *Kotlin app checks* | `check :app:assemblePreview`, then the scan; 16 minutes | `check` alone |
| `android-release` *Kotlin release build* | — | `:app:bundleRelease :app:assembleRelease -Phabitspen.unsignedRelease=true`, `python3 tool/check_release.py --unsigned`, the tests of the Python tools, `scan_vulnerabilities.sh --android`. Beside `android`, not after it |
| `android-sync` *Kotlin app against a real server* | — | needs `backend`. Built like `sync`, with Java 21 instead of Flutter: `scripts/test_live_sync.py --kotlin` |
| `images` | needs six jobs | needs these three too (C20, choice C53) |

- `preview` isn't built there any more: `android-release` builds the same code.
- **What it costs:** the last run took 14 minutes to the deploy, and the Kotlin job 16 beside it. So a deploy waits about 5 minutes longer. If `android` takes more than 20 minutes after this change, split it by modules into two jobs that run side by side; no test is left out for speed.
- **A slow machine at GitHub can turn `android-sync` red by chance,** as already seen with `sync`. Since 28 December 2026 that is not accepted any more (`O4`): the waiting times were repaired ([testing-without-chance.md](../../architecture/testing-without-chance.md)).
- On GitHub `gradlew` has no right to be run (its mode in git is 644), so `scripts/test_live_sync.py` starts it with `sh` on Linux.
- Action pins, database steps and the tidy-up at the end are copied from `sync`, never newer or older ones.
- **`old-apps`** stays as it is. It gets Kapp when `5.0.1` comes out: from then on phones with `5.0.0` have to work with a newer server, and `--app-at` has to learn to run a Kotlin version. Kept in [after-the-first-version.md §5](after-the-first-version.md#5-smooth-upgrades-once-there-are-real-users-k11).

**`release-android.yml`** (choice C55), at a tag `v*`: it stops if the tag isn't `v` + `habitspen.versionName`; then `check`, the unsigned release build, `check_release.py --unsigned`. `permissions: contents: read` instead of `write`; nothing is uploaded, no release is made. Pins as in `ci.yml`. Name: *Check Android release*.

**`ParityRowsCheck`** (root `check`, [02b §3.8](02b-coding-standards-and-slop-ban.md#38-tests) rule 6): reads the IDs from the tables of [01 §6](01-charter-and-parity.md#6-parity-inventory) and searches `src/test` and `src/androidTest` for them, ranges included. An ID without a test has to stand in `config/parity-without-test.properties` with a reason, `SH-14=only the phone can show it; stage-f-walk.md`; one that has a test by now may not. On 25 Dec 2026, 25 of the 104 IDs were named in no test. **Most have tests that only don't say so:** first look for the test and add the ID to its KDoc, also in laptopA's modules (a comment only). A row that really has none goes into the list and is named in the log for F3.

**Added when it was built:** an ID that looks like a row but isn't one (`TL-09`, `SY-08`) is a finding too. A dozen tests named rows that don't exist or belong to something else, and nobody had noticed.

## 8. Google Play

**The guides switch to Kapp in F6,** and say *Kapp* only where both are meant; for the public it is *Habits Pen*.

- **`play-store-release.md`:** building and uploading from §1 above; the key's one-time set-up stays, with the extra `Copy-Item` line; *Three Signatures* stays true; the GitHub part says what the workflow does now and that question 6 of stage-f.md is open.
- **`play-closed-test.md`:** `5.0.0` instead of `4.0.9` and `4.0.10`; still on hold until the owner lifts K12; the invitation says that `5.0.0` starts empty.
- **`play-store-listing.md`:** compared line by line with Kapp. Expected: no change. Kapp does what Fapp does, asks for the same permissions, sends the same data to the same server. **Exact alarms:** the same `SCHEDULE_EXACT_ALARM`, so the prepared answer stays word for word. **Data safety:** the same answers; checked against the libraries in `app/gradle.lockfile`. **Pictures:** the eight stay if F3 finds no difference on their screens; otherwise the changed ones are taken from Kapp with sample data. The command that makes them still belongs to Fapp and is marked so.
- **`AGENTS.md`:** the release rule names `frontends/android/gradle.properties` as the only place of the version, the commands of §1 and the notes in `<en-US>`; Fapp's version and build commands go, because Fapp isn't released any more (K22). The phone-script line of the Kotlin slices goes into the same rule.

**The release notes,** 500 characters at most. F4 measured the download (4.2 MB on the A01, Fapp 11.1 MB by the same rule). *"…, starts faster and…"* comes in only if F1 and F7 measured that:

```text
<en-US>
Habits Pen has been rebuilt. It looks and works as before, and is a much smaller download.

IMPORTANT: this update starts empty on your phone.
• With an account: tap Sync now before you update, then log in again.
• Without one: before you update, save a backup file in Settings › Data & sync, and restore it there afterwards.

Please set your theme, reminder permission and fingerprint lock again.
</en-US>
```

**Google Play often updates before anyone reads the notes.** So everybody on the tester list gets the same words as a message some days before; F6 writes it into `play-closed-test.md`, the owner sends it. Someone without an account whose phone updated first has lost what was there: that is K11's decision, and the message is what makes it fair.

## 9. Before Fapp's Code Can Go

Not in this stage (C4). F6 writes this list into [after-the-first-version.md](after-the-first-version.md), so that the later change finds it:

| Still in `frontends/mobile/` or using it | What it needs |
|---|---|
| `tool/make_upload_key.ps1`, and the owner's `android/key.properties` | move the script; the owner moves the file |
| `tool/generate_sounds.py`, `tool/icons_test.dart`, `tool/screenshots_test.dart` | sounds: move. Icons and Play pictures: a Kotlin way to make them |
| `frontends/android/tool/icons_from_flutter.py`, `frontends/android/tooling/flutter-answers/` | their results are committed; the scripts go with Fapp |
| CI jobs `mobile` and `sync` | go; `android` and `android-sync` replace them |
| CI job `old-apps` | stays while `min_android_version` is `4.x`: it takes Fapp from git's history, not from the folder |
| the shared scoring cases' third copy, `AGENTS.md`, `docs/architecture/mobile-*.md` | rewritten for Kapp |
