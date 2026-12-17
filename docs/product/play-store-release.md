# Android Builds & Releasing on Google Play

How to build the Android app for testing, sign release builds with the upload key, move your own phone between signatures, and get the app through Google Play Console. Store text, graphics and Data safety answers: [play-store-listing.md](play-store-listing.md). Flutter architecture and agent rules: [../../frontends/mobile/AGENTS.md](../../frontends/mobile/AGENTS.md).

Habits Pen is free and open source (AGPL-3.0): there are **no in-app purchases** and no Google Play Billing. App ID: **`com.habitspen.app`** (it can never change once a bundle is uploaded).

---

## Debug & Local Testing Builds

```powershell
cd frontends\mobile
flutter build apk --debug
adb install -r build\app\outputs\flutter-apk\app-debug.apk
```

- Or run straight from the PC with `flutter run`.
- **Server:** `https://web.habitspen.com` by default. People running their own server enter it under **Self-hosted server** on the Log in screen. To point a **debug** build at a server on this PC:
  1. Start the backend with `--host 0.0.0.0` and allow port `8000` in Windows Firewall.
  2. Build with `--dart-define=API_URL=http://<PC-IP>:8000` (`http://10.0.2.2:8000` on the Android emulator).
  3. Only debug builds accept plain `http://`; release builds refuse it.
- Debug builds are slow and show no real-world smoothness. For near-release speed over a debug install (keeps data, same debug key):
  ```powershell
  flutter build apk --profile --target-platform android-arm64
  adb install -r build\app\outputs\flutter-apk\app-profile.apk
  ```

---

## One-Time Setup: The Upload Key

Google Play needs every bundle signed with **your upload key**. Google then re-signs the app for users with its own key (Play App Signing). If the upload key is ever lost, Play support can reset it, but keep a backup anyway.

1. In a PowerShell terminal of your own (VS Code: **Terminal › New Terminal**, not an agent chat), from the repo root, run this once:
   ```powershell
   powershell -ExecutionPolicy Bypass -File frontends\mobile\tool\make_upload_key.ps1
   ```
   It asks for a password of at least 12 characters, twice (let your password manager generate one and paste it). Then it:
   - creates `%USERPROFILE%\keys\habits-upload.jks` (RSA 4096, valid about 27 years, name `CN=Habits Pen`);
   - writes the git-ignored `frontends\mobile\android\key.properties` for you;
   - prints the key's SHA-256 fingerprint.

   It never shows the password on screen or puts it on a command line, and it refuses to run if a key or `key.properties` already exists.
2. Save **both** the password and a copy of `habits-upload.jks` in your password manager. Never commit them, never paste them into a chat or give them to an agent.
3. On a new PC, restore `habits-upload.jks` from the backup and write `key.properties` by hand (forward slashes; a `\` in the password must be written `\\`):
   ```properties
   storeFile=C:/Users/YOU/keys/habits-upload.jks
   storePassword=the password
   keyAlias=upload
   keyPassword=the password
   ```

Without a complete `key.properties`, a release build stops at its first step (`preReleaseBuild`) with a message; it never falls back to Android's debug key.

**The first upload decides the key for good.** Google records the key of the first bundle you upload as your upload key, and every later upload must match it. Only ever upload a bundle built with *your* `habits-upload.jks`.

**Agents:** never read `key.properties` or ask for the password. To test release builds, use a throwaway key (see [../architecture/mobile-gotchas.md](../architecture/mobile-gotchas.md)), delete the temporary `key.properties` afterwards, and delete any `.aab` built with it (`build\app\outputs\bundle\release\app-release.aab`) so it can't be uploaded by mistake.

---

## Each Google Play Upload

1. Raise the version in **both** files. Play needs a strictly higher build number (after the `+`) on every upload, and `flutter test` checks the two match:
   - `frontends\mobile\pubspec.yaml` (e.g. `version: 4.0.2+21`)
   - `frontends\mobile\lib\core\version.dart` (`appVersion`)
   The first upload can use the current `4.0.0+19`.
2. Run the checks, then build the signed bundle (for Google Play internal/closed/production testing) and, if you also want a direct-install APK:
   ```powershell
   cd frontends\mobile
   flutter analyze
   flutter test
   flutter build appbundle --release   # -> build\app\outputs\bundle\release\app-release.aab (Google Play)
   flutter build apk --release         # -> build\app\outputs\flutter-apk\app-release.apk (direct install)
   ```
3. Upload `frontends\mobile\build\app\outputs\bundle\release\app-release.aab` in Play Console (**Test and release › Testing**, or **Production** once allowed).

If an update must reach every phone (an incompatible server change), raise `min_android_version` in `backend/app/config.py` in the same change ([../architecture/backend-data-and-sync.md](../architecture/backend-data-and-sync.md)).

---

## Your Own Phone: Three Signatures

Android refuses to install an app over a copy signed with a different key. There are three:

1. **Debug key** (`~/.android/debug.keystore`): `flutter run`, `--debug` and `--profile` builds from this PC.
2. **Upload key** (`habits-upload.jks`), or an agent's throwaway key: local `--release` builds.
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

## GitHub Release APKs (Not Set Up)

`.github/workflows/release-android.yml` builds release APKs when a `v*` tag is pushed. CI has no upload key, so that job stops at `preReleaseBuild` today. Also, APKs signed by anything other than Google Play can't update a Play install (and the reverse). Decide whether to sign GitHub APKs (with a separate key stored as repository secrets) before pushing a version tag.
