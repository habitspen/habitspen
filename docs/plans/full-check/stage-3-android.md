# Stage 3: The Android App

**Question:** what does the phone give away to someone who holds it, to another app or to a hostile file or server; does anyone's data get lost or mixed up; and does the app keep working the way people use it?

Rules, commands and the shape of your files: [README.md](README.md). **Read first:** [frontends/android/AGENTS.md](../../../frontends/android/AGENTS.md), what the earlier checks found ([D](../kotlin-android-rebuild/stage-d-check.md), [E](../kotlin-android-rebuild/stage-e-check.md), [F](../kotlin-android-rebuild/stage-f-check.md)) with the parts they call *Not proven*, [behaviour.md](../../product/behaviour.md), [privacy-and-retention.md](../../product/privacy-and-retention.md).

**The phone is a real one, never an emulator** (owner, 29 Dec 2026: `V5` in the [decisions](../../trackers/decisions-ui-and-product.md)). `adb devices` shows what is connected. None there? Ask the owner in the chat to plug one in and to allow USB debugging, do the work that needs no phone meanwhile, and end your message with that request if nothing else is left. Don't download an emulator instead.

| Phone | Serial | For |
|---|---|---|
| Galaxy A15 | `RF8WC04AAZY` | everything, and the newest Android (17) |
| Galaxy A01 | `R9PN108PDGJ` | an old Android, 32 bit, a small screen, little memory |

Only ever touch **Habits Pen (new)**, `com.habitspen.app.next`. Leave the real app, `com.habitspen.app`, its data and everything else on the phone alone.

**A proof in Kotlin** goes to `<module>/src/test/kotlin/full-check.local/X.kt` and runs with `--in frontends/android -- gradlew.bat :core:domain:test --tests "*X*" --console=plain` (heavy). Move it to `full-check.local/stage-3/` afterwards.

**The app talks to the live server until you set another one,** and does so as soon as its log-in page opens. So take the phone's name lookup away **before the app is installed or opened**. Note first what these say, to put it back at the end:

```powershell
adb -s <serial> shell 'settings get global private_dns_mode; settings get global private_dns_specifier'
adb -s <serial> shell 'settings put global private_dns_specifier nowhere.invalid; settings put global private_dns_mode hostname; sleep 12; ping -c 1 example.com'
```

The second line must say *unknown host*. If it says anything else, don't open the app; switch on flight mode and Wi-Fi off, and try again. Look once more after every restart of the phone. The phone warns that it has no internet; that is right.

**Install it, and give it a server on this PC.** The phone reaches the PC through the cable, which needs no name lookup:

```powershell
python docs\plans\full-check\check.py run --stage 3 --heavy -- powershell -ExecutionPolicy Bypass -File frontends\android\tool\install_phone_build.ps1 -Serial <serial> -BuildType debug
python docs\plans\full-check\check.py run --stage 3 --minutes 5 --heavy -- python scripts/test_live_sync.py --serve
adb -s <serial> reverse tcp:<port> tcp:<port>
```

The server prints its port, an email address and a password. In the debug build, Welcome › Log in lets you set the server: `http://127.0.0.1:<port>`. Set it before you type anything else, and read the field again before you press *Log in*. Only the debug build accepts such an address, and only there can `adb shell run-as com.habitspen.app.next` read the app's files. After the cable was out, give the `reverse` line again. Look at the screen with `adb exec-out screencap -p`.

**When you stop, also for the day, put the phone back:** remove Habits Pen (new) or set its server again first, because with name lookup it finds the live site. Then the two settings as you noted them (`null` means `settings delete global <name>`), `adb reverse --remove-all`, and everything else you changed: time, language, text size, `wm size reset`, `wm density reset`, the PIN.

---

## Step 1: Start Line and Map

1. `gradlew.bat check`; then the release build without a key and the look into it: `gradlew.bat :app:bundleRelease :app:assembleRelease "-Phabitspen.unsignedRelease=true"` and `python tool\check_release.py --unsigned`. All heavy.
2. **Map into `stage-3/map.md`,** from the finished release file, not from the source: permissions, everything other apps can start or read, backup rules, libraries that talk to the network.
3. Every file, database, setting and cache the app writes; every screen; every way in from outside (links, notifications, chosen files, sharing, other apps).

**Done when** each entry of the map names the step that tries it.

## Step 2: What Lies on the Phone, and Who Can See It

1. **A marker word in every field,** as a guest and signed in. Use every screen, then copy out all files of the app (`run-as`) and search them: database and its side files, settings, caches, half-written backups and imports. Is each word where it should be, and the sign-in readable for nobody?
2. **What Android itself keeps or shows:** `logcat` during all of it, `dumpsys notification`, `alarm`, `activity` and `jobscheduler`, the recent-apps picture, the clipboard, what the keyboard may learn, what accessibility services hear, what goes into a cloud backup or to a new phone.
3. **Take things away:** delete an entry, a habit, a journal; sign out; delete the account here and from the website; *Delete guest data*. After each, search all files again.
4. **App Lock on: try every way around it.** Recents, a tapped reminder, coming back from the file picker or the share sheet, turning the phone, split screen, dialogs and menus, starting parts of the app from outside with odd extras, the app killed and reopened, a changed clock, the fingerprint removed. What do notifications still say?

**Done when** `stage-3/on-the-phone.md` shows marker × place, before and after each way of deleting.

## Step 3: Changing People, and a Server That Behaves Badly

1. **Guest → A → signed out → B → guest again,** with every question answered each way. Nothing of one person in the other's app, uploads, reminders, notifications or backup file.
2. **Cut it off at every moment:** the app killed, the connection gone, the answer lost, in the middle of moving a guest's data, a first download, an upload, a sign-out, an import, a restore. Then open it again: everything there exactly once.
3. **Two phones and the website** changing the same habit, day and entry at the same time, one of them offline for days, one with a wrong clock.
4. **A hostile or broken server** (`FakeServer` in `:core:testing`, or a small one of your own): another person's rows, endless pages, enormous answers, wrong types, HTML, a redirect to another address, `401`, `426`, `503`, a new database identity. The app doesn't crash, loses no change that wasn't uploaded, and sends its sign-in to nobody else.

**Done when** each cut has its result in a table, and at least twenty bad answers were tried.

## Step 4: Hostile Files, Links and Neighbours

- **Every kind of file the app reads** (backup, Habits Pen JSON, both CSV files, Loop CSV and ZIP): cut off, empty, wrongly encoded, 50 MB and more, a small ZIP that becomes huge, thousands of entries, odd paths, deep nesting, the same row twice, values just over each limit, dates out of range. The app says something understandable, and what was there before is still there.
- **The file goes away** while it is read; no space left; the app is killed in the file picker.
- **The writer** with the longest text, thousands of marks, pasted formatted text, emoji built from many parts, Arabic and Urdu; typing stays quick, and what is saved is what was typed.
- **Another app** starts each part that can be started, with missing, huge and foreign extras.
- **What the app writes** (backup, CSV files) holds what the screens show and nothing more, and comes back the same after restoring.

**Done when** each kind of file was tried broken in at least five ways, and what the app said is noted word for word.

## Step 5: A Walk Through the Whole App

1. **[behaviour.md](../../product/behaviour.md) sentence by sentence,** everything about Android: *true*, *not true* or *can't be tried*, with a picture of each fault. Look and taste are the owner's work at the moment and no findings.
2. **What earlier checks could never try:** App Lock opened with a finger (ask the owner to touch the sensor, once, with everything ready) and a PIN (`adb shell locksettings set-pin 1234` only if the phone has none, `locksettings clear --old 1234` afterwards; never change the owner's own), a restart with the PIN not entered yet, TalkBack switched on, reminders over two days and through deep sleep, a new time zone and a changed clock, summer time, notifications or exact alarms refused and allowed later.
3. **Other phones:** 360×640 (`wm size`, `wm density`), twice as large text, sideways, right-to-left, the four themes, 24 and 12 hours, no space left, flight mode.
4. **Everything at its limit** (`python tool\make_sample_backup.py --size heavy --today <date>`, then up to the real limits): every habit, entry and routine can still be reached; no crash, no *isn't responding*.
5. Look at `adb logcat -b crash` at the end of every walk.

**Done when** each sentence about Android has its mark in `stage-3/behaviour.md` and every item of point 2 was tried or has a reason.

## Step 6: The Same Rules as the Server and the Website

- **Scores and streaks:** thousands of made-up habits through the app's own calculation and the server's, day by day. A difference goes to the owner; scoring is never changed.
- **Limits, refusals and sentences** (`Limits.kt` and the texts) against the server's, one by one: can a guest make something offline that an account then refuses?
- **Update without loss:** the released `5.0.0` (commit `9482218`) with a full database, then today's version over it. Everything there, reminders still ring.
- **What the website can and the app can't,** and the other way round, compared with what the documents and the Play listing say.

**Done when** the report says how many cases were compared and lists every difference.

## Step 7: Write It Up

Findings in order, report complete, the phone put back, test files moved out of the modules, last message as in [README §5](README.md#5-when-a-stage-is-finished). For each finding say whether it is in the version people already have: that takes a release to repair, not a deploy.
