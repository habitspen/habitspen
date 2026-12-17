# 2026-12-14 — Getting the Android App Ready for Google Play

## 1. Branch, Date & Status
- Branch `play-release` (from `main` at `93fb187`), 14 December 2026. Not committed.
- Status: **ready for the owner's Play Console steps.** Everything an agent can do is done; the upload key and Play Console work are the owner's.

## 2. Owner's Decisions (14 Dec)
| Question | Answer |
|---|---|
| Where is Play Console? | Developer account (personal) exists; **no app created yet**, so `com.habitspen.app` is unclaimed and the 14-day closed test hasn't started |
| Uninstall the debug copy from the Pixel to test the release build? | Yes |
| Main copy of the project | **The public `habitspen` repo** (github.com/habitspen/habitspen); the private `habit-tracker` repo is the past |
| What the listing says about money | Free, ad-free, open source with the GitHub link; **no donation links** in the listing or the app (Play's payments policy) |
| Play default language (15 Dec) | **English (United Kingdom), en-GB**, to match the listing's British spelling (was English (United States) in the guide) |
| Upload key strength (asked by the owner) | The owner wants a strong key, so the key script makes **RSA 4096** (Google accepts 2048+) and requires a password of 12+ characters. Play App Signing means a lost upload key can be reset |

The public repo has no `docs/trackers/` yet, so these decisions are recorded here and in [../../../product/play-store-listing.md](../../../product/play-store-listing.md).

## 3. What the App Does Now
- Unchanged app: `4.0.0+19`, `com.habitspen.app`, target Android 16 (API 36), free, no in-app purchases.
- A **release** build works end to end on the Pixel 7. Signed with a throwaway key, it was signed in to the owner's account, synced ("Up to date"), showed version 4.0.0, and all 5 tabs opened with no errors in logcat.
- The privacy policy (`/privacy`, updated date 14 December 2026) no longer says the download "includes your purchases", and now says downloads work in either app.

## 4. What Was Run
| Check | Result |
|---|---|
| `flutter build appbundle --release` (throwaway key) | Built, 61.7 MB; then **deleted** so it can't be uploaded by mistake |
| `flutter build apk --release --target-platform android-arm64` (throwaway key) | Built, 23.0 MB; `apksigner` verifies (v2, `CN=Throwaway Test`); `aapt2`: version 4.0.0/19, targetSdk 36, not debuggable, permissions as expected (internet, notifications, boot, exact alarm, vibrate, biometric) |
| Temporary `android/key.properties` | Deleted after the builds (checked) |
| Release APK on the Pixel 7 | Installed after uninstalling the debug copy; 5 tabs visited, no crash, no Flutter errors |
| Web `pnpm lint && pnpm test && pnpm build` | Lint clean, 463/463 tests, build OK |
| Web E2E `--built` | Passed: "No console errors, no failed checks" |
| Mobile `flutter analyze && flutter test` | No issues; 454 passed, 14 live-sync skipped |
| `flutter test tool/screenshots_test.dart`, `tool/icons_test.dart` | Passed; 160 screenshots + 512 px Play icon |
| Listing character counts (script) | Name 25/30, short 79/80, full 2,306/4,000 |
| `tool/make_upload_key.ps1` (15 Dec), run in a scratch copy with a fake `USERPROFILE` and a fake password containing a space, `\`, `#`, `=`, `!` and non-ASCII | Made an RSA 4096 key; a second run refused to overwrite it; Java loaded the written `key.properties` the way Gradle does and opened the key. Test files deleted; no real key touched |
| Owner ran the script (15 Dec); `flutter build appbundle --release` + `flutter build apk --release --target-platform android-arm64` with the **real upload key** (agent never opened `key.properties`) | `.aab` 61.7 MB, `jarsigner`: verified, `CN=Habits Pen`, RSA 4096. `.apk` 23.0 MB, `apksigner`: verifies (v2), `CN=Habits Pen`, 4096 bit, cert SHA-256 `13b5b6ff…44e6ee`. This `.aab` is the one to upload. Not installed on the Pixel: the phone was locked (sync not confirmable) and Play's own key would force another uninstall anyway |

## 5. What the Owner Must Do by Hand
Full steps: [../../../product/play-store-release.md](../../../product/play-store-release.md).
1. Make the upload key once, in your own VS Code terminal: `powershell -ExecutionPolicy Bypass -File frontends\mobile\tool\make_upload_key.ps1`. It creates the key and `key.properties`. Save the password and the `.jks` file in a password manager.
2. Build: `cd frontends\mobile; flutter build appbundle --release`.
3. Play Console: create the app (free), upload to **Internal testing**, install from Play on the Pixel. First uninstall the throwaway-signed copy; the account's data is synced and comes back.
4. Fill in App content and the store listing from [../../../product/play-store-listing.md](../../../product/play-store-listing.md). Graphics are in `screenshots/play-store/` (git-ignored).
5. Closed test: **12+ testers for 14 days in a row**, then apply for production.

## 6. Left Out, and Why
- **GitHub release APKs** (`.github/workflows/release-android.yml`): fails at `preReleaseBuild` on a `v*` tag because CI has no key, and its APKs couldn't update a Play install. Needs an owner decision; noted in the release guide.
- **Stale docs from the paid era:** root `AGENTS.md` (plans/tiers rule, `PLAN_LIMITS`), `docs/README.md` (trackers, plans, logs and several operations runbooks that aren't in the public repo), `accounts-and-limits.md`, `behaviour.md`, `web-architecture.md` and `mobile-architecture.md` still describe Pro, purchases and Play Billing. This change fixed only what touches the Play release.
- **Old `play_purchases` table and `purchase` activity kind** are still in the server's models, unused since the port. Harmless; remove in a backend cleanup.

## 7. Next Steps & Gotchas
- **17 December 2026 verification follow-up.** Checked Google's [country-specific document requirements](https://support.google.com/googleplay/android-developer/answer/15633622) and [address update process](https://support.google.com/googleplay/android-developer/answer/16260648). Check the legal address on the developer identity profile before publishing. A separate payout profile can hold different details. A change of address may require fresh verification. No account settings or release plans changed.
- **17 December 2026 follow-up on open-source funding.** Reviewed [Patreon bank transfers](https://support.patreon.com/hc/en-us/articles/39694936541965-Payouts-guide-for-creators-outside-of-the-US), [Gumroad payouts](https://gumroad.com/help/article/13-getting-paid), and [Apple's EU trader disclosures](https://developer.apple.com/help/app-store-connect/manage-compliance-information/manage-european-union-digital-services-act-trader-requirements/). Checked the existing self-hosting workflow and Android-specific integrations. Tested illustrative funding calculations with zero sales and both Apple commission rates. Account approval and live payouts remain unverified. No new release or funding decision was made. Only this log changed in the repo.
- **17 December 2026 follow-up on Play disclosures.** Checked Google's [trader declaration](https://support.google.com/googleplay/android-developer/answer/17594752?hl=en) and [merchant address requirements](https://support.google.com/googleplay/android-developer/answer/13634081?hl=en). Existing developers must declare by 1 February 2027. Google publishes the full legal address for merchant accounts regardless of the declaration. The free release plan is unchanged. Only this log was updated. No Play Console settings were accessed or changed.
- **Never upload an `.aab` signed with a test key:** the first upload fixes the upload key for good.
- The Pixel now holds a throwaway-signed release build. Uninstall it before installing from Play.
- Play rejects screenshots longer than 2:1; the test renders 9:20, so they're widened to 1200 × 2400 (method in the listing kit).
- Once live, link the Play page on `habitspen.com/android` (`frontends/browser/src/app/(info)/android/page.tsx`, which still says nothing is on Google Play).
- Test counts in `AGENTS.md` (493 web unit, 488 mobile) are higher than what runs now (463, 454 + 14 skipped) after the port removed paid-plan tests. Update them with the docs cleanup.

## 8. Files Changed
- New: `docs/product/play-store-release.md`, `docs/product/play-store-listing.md`, `frontends/mobile/tool/make_upload_key.ps1`, this log.
- Changed: `frontends/browser/src/app/(info)/privacy/page.tsx`, `docs/product/privacy-and-retention.md`, `docs/README.md`, `AGENTS.md`, `frontends/mobile/AGENTS.md`.
- Not in git (ignored): `screenshots/play-store/` (8 screenshots, feature graphic + source, 512 px icon).
