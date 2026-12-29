# Android Builds & Releasing on Google Play

How to build the Android app for testing, sign release builds with the upload key, move your own phone between signatures, and get the app through Google Play Console. Store text, graphics and Data safety answers: [play-store-listing.md](play-store-listing.md). Agent rules and modules of the app: [../../frontends/android/AGENTS.md](../../frontends/android/AGENTS.md). From `5.0.0` on the app is **Kapp**, the Kotlin app in `frontends/android/`; the Flutter app before it (**Fapp**, `4.x`) was removed on 28 Dec 2026.

Habits Pen is free and open source (AGPL-3.0): there are **no in-app purchases** and no Google Play Billing. App ID: **`com.habitspen.app`** (it can never change once a bundle is uploaded).

---

## Trying the App on a Phone

```powershell
powershell -ExecutionPolicy Bypass -File frontends\android\tool\install_phone_build.ps1 -Serial <serial>
```

- This installs **Habits Pen (new)** (`com.habitspen.app.next`) beside the real app: the same shrunk code as the release, with another name and Android's debug key. `-BuildType debug` takes the debug build instead, which is slower.
- **Server:** `https://web.habitspen.com` by default. People running their own server enter it under **Self-hosted server** on the Log in screen. Only the debug build accepts plain `http://`, and only for a server on this PC: `python scripts\test_live_sync.py --serve`, then `adb reverse tcp:<port> tcp:<port>` and `http://localhost:<port>`.
- `-BuildType release` refuses: that build would take the place of the app on the phone and clear its data. What it needs is in the script's head and in [stage-f-release.md §4](../plans/kotlin-android-rebuild/stage-f-release.md#4-the-phone-script).

---

## One-Time Setup: The Upload Key

Google Play needs every bundle signed with **your upload key**. Google then re-signs the app for users with its own key (Play App Signing). If the upload key is ever lost, Play support can reset it, but keep a backup anyway.

1. In a PowerShell terminal of your own (VS Code: **Terminal › New Terminal**, not an agent chat), from the repo root, run this once:
   ```powershell
   powershell -ExecutionPolicy Bypass -File frontends\android\tool\make_upload_key.ps1
   ```
   It asks for a password of at least 12 characters, twice (let your password manager generate one and paste it). Then it:
   - creates `%USERPROFILE%\keys\habits-upload.jks` (RSA 4096, valid about 27 years, name `CN=Habits Pen`);
   - writes the git-ignored `frontends\android\key.properties` for you;
   - prints the key's SHA-256 fingerprint.

   It never shows the password on screen or puts it on a command line, and it refuses to run if a key or `key.properties` already exists.
2. Save **both** the password and a copy of `habits-upload.jks` in your password manager. Never commit them, never paste them into a chat or give them to an agent.
3. On a new PC, restore `habits-upload.jks` from the backup and write `frontends\android\key.properties` by hand (forward slashes; a `\` in the password must be written `\\`):
   ```properties
   storeFile=C:/Users/YOU/keys/habits-upload.jks
   storePassword=the password
   keyAlias=upload
   keyPassword=the password
   ```

Without a complete `key.properties`, a release build stops with a message; it never falls back to Android's debug key. Anyone can build one without a key: `-Phabitspen.unsignedRelease=true` (GitHub and F-Droid do).

**The first upload decides the key for good.** Google records the key of the first bundle you upload as your upload key, and every later upload must match it. Only ever upload a bundle built with *your* `habits-upload.jks`.

**Agents:** never open `key.properties` or the key, and never ask for the password. Release builds are tried unsigned, or signed with the throwaway phone-test key by the phone script. Delete an `.aab` signed with any other key, so that it can't be uploaded by mistake; `check_release.py --signed` refuses it too.

---

## Each Google Play Upload

1. **Raise the version** in the one place it stands, `habitspen.versionName` in `frontends\android\gradle.properties` (`5.0.1`, then `5.0.2`). Play takes each version code once, and the code is computed from the name (`5.0.1` is 5000100), so every upload needs a new name.
2. **Check, build, look inside:**
   ```powershell
   cd frontends\android
   .\gradlew.bat check
   .\gradlew.bat :app:bundleRelease :app:assembleRelease
   python tool\check_release.py --signed
   ```
   The last line has to end with *Nothing found that doesn't belong there*, and shows whose certificate the files carry: the fingerprint `make_upload_key.ps1` printed.
   Once a version is out, the next change adds its commit to the job `android-sync` in `ci.yml`, so that every new server is tried with it.
3. **Upload** `frontends\android\app\build\outputs\bundle\release\app-release.aab` in Play Console (**Test and release › Testing**, or **Production** once allowed), with the release notes below. `app\build\outputs\apk\release\app-release.apk` is the same app for installing by cable.

### Release notes of `5.0.1`

```text
<en-US>
Scrolling is much smoother on phones with a fast screen (90 or 120 Hz): the app now uses the screen's full speed while you scroll. A phone that can't keep up is noticed by itself and scrolls at a calmer, even speed.
</en-US>
```

### Release notes of `5.0.0`

At most 500 characters. The owner sends the [message to testers](play-closed-test.md#before-500-reaches-a-phone) some days **before** this version goes out, because Google Play often updates before anyone reads these notes.

```text
<en-US>
Habits Pen has been rebuilt. It looks and works as before and is a much smaller download.

IMPORTANT: this update starts empty on your phone.
• With an account: tap Sync now before you update, then log in again.
• Without one: before you update, save a backup file in Settings › Data & sync, and restore it there afterwards.

Please set your theme, reminder permission and fingerprint lock again.
</en-US>
```

If an update must reach every phone (an incompatible server change), raise `min_android_version` in `backend/app/config.py` in the same change ([../architecture/backend-data-and-sync.md](../architecture/backend-data-and-sync.md)).

---

## Your Own Phone: Three Signatures

Android refuses to install an app over a copy signed with a different key. There are three:

1. **Debug key** (`~/.android/debug.keystore`): **Habits Pen (new)**, which has an app ID of its own and so never gets in the way.
2. **Upload key** (`habits-upload.jks`), or the throwaway phone-test key: release builds from this PC.
3. **Google Play's key:** anything installed from Google Play, including test tracks.

To move between them (for example, from a PC build to the Play version):

1. If you're signed in, open **Settings › Data & sync** and check everything has synced. As a guest, save a backup file there first.
2. Uninstall the app (this erases what's stored on the phone).
3. Install the new copy (from Play, or `adb install`), then log in, or restore the backup file. Synced data comes back by itself; anything not synced is lost.

---

## Play Console: From Nothing to Production

The developer account is a **personal** account, so Google requires a closed test with **at least 12 testers opted in for 14 days in a row** before you can apply for production.

1. **Create the app** (Home › Create app): name `Habits Pen: Habit Tracker`, default language **English (United Kingdom) – en-GB** (the listing uses British spelling, such as "colour"), **App** (not game), **Free**, leave **automatic protection** on, accept the declarations. A free app can never be made paid later. That's fine, because Habits Pen is free with no paid version and no in-app purchases.
2. **Internal testing first** (Test and release › Testing › Internal testing): create a release, keep **Play App Signing** (Google-managed key) on, upload the `.aab`, add your Google account to the testers list, roll out. Open the opt-in link on the Pixel, uninstall any PC-built copy, and install from Play. Check it works end to end.
3. **Fill in App content** (Policy › App content), using the answers in [play-store-listing.md](play-store-listing.md#app-content-answers):
   - Privacy policy `https://habitspen.com/privacy`
   - App access: guest mode works with no log-in; also give a reviewer test account
   - Ads: none
   - Content rating questionnaire
   - Target audience 13+
   - Data safety
   - Account deletion URL `https://web.habitspen.com/delete-account`
   - Exact alarm permission (`SCHEDULE_EXACT_ALARM`)
   - Government and financial declarations: none. Check the mood feature against the Health form and Data safety together.
4. **Store listing** (Grow › Store presence › Main store listing): paste the text, upload the icon, feature graphic and 8 screenshots from [play-store-listing.md](play-store-listing.md).
5. **Closed test** (Testing › Closed testing): follow the [closed-test checklist](play-closed-test.md). Use all available countries and the existing Habits Pen Testers list. Internal testers must leave that test before joining the closed test. At application time at least 12 testers must each have been continuously opted in for the preceding 14 days.
6. **Apply for production** (Dashboard › Apply for production) after the 14 days. Google asks how the test went; answer plainly. The review usually takes a few days.
7. **Once live:** ask an agent to link the Play page from `habitspen.com/android` and the website.

---

## GitHub: Checked, Not Published

`.github/workflows/release-android.yml` runs when a `v*` tag is pushed. It stops if the tag isn't `v` + the app's version, runs every check, builds the release **without a key** and looks inside. It uploads nothing and makes no GitHub release. CI does the same build on every push (*Kotlin release build*).

Whether an app file is offered on GitHub too is [question 6 of Stage F](../plans/kotlin-android-rebuild/stage-f.md#6-what-the-owner-decides), still open. It would need a second key as a repository secret, and an app installed from there can't change to the Play version without uninstalling.
