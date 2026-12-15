# 2026-12-15 — Smooth on a Galaxy A15, Guest Log-in to Any Account, Smaller Password Dots, No Common-Password Rule

## 1. Branch, Date & Status
- Branch `smooth-a15-guest-login` (from `main` at `9de66e3`), 15 December 2026. Not committed.
- Status: **done**. Android version raised to `4.0.3+22`. The password rule change is on the server and the web app, so it takes effect when the branch is merged and deployed.

## 2. Owner's Decisions (15 Dec)
| Question | Answer |
|---|---|
| A guest logs in to an account that already has data | **Ask each time**: *Add them to my account* or *Use only my account's data* (with *Save a backup file*), or *Cancel*. If adding would pass the account's limits, nothing moves and the card says what doesn't fit |
| Where guests find it | **Log in** and **Create account** buttons in Settings (top card, Account page, Data & sync, AI & MCP), replacing "Turn on cloud sync". Nothing on Today |
| Password check | Drop the common-password list; keep "at least 8 characters" and "not your email address" |

## 3. What the App Does Now
- **Smoother on weaker phones.** The strip above the tab bar blurs with **one band** instead of four stepped ones: its edge sits behind the bar, and the colour fade above it is unchanged. The only visible difference is that the ~28 dp of page just above the bar is crisp rather than faintly soft. **Liquid Glass's background glows are drawn once** and reused (same pixels, checked on the phone). Pages being covered or closed are frozen as a picture while they slide, the Journal tab builds only the days on screen, and Today's Create menu fades its blur without an extra layer.
- **Guests:** Settings shows **Log in** and **Create account**. Logging in to an account that already has data asks first (*"Bring this phone's data?"*). *Add* checks the account's limits first (read only), then moves everything in: the phone's journal entries go into the account's main journal, and a day note written on both sides keeps both texts (account text, blank line, phone text). *Use only my account's data* empties the phone (backup offered first). *Cancel* ends that log-in on the server and leaves the guest untouched. A guest phone with nothing on it logs in without asking. Creating an account moves the data as before.
- **Password dots** on every password box are 20 px Outfit (were 30 px), about as tall as lowercase letters, like the web's.
- **Passwords:** any password of 8+ characters that isn't the email address is accepted (web, phone, server). The 46,528-word list is gone.

## 4. What Was Run
- **Galaxy A15** (SM-A155F, Mali-G57 MC2, Android 16, 90 Hz = 11.1 ms a frame), profile builds, new walk-through (`integration_test/walkthrough_test.dart`) over every guest and signed-out screen in all 4 themes, before and after. Median time to draw a frame (share of frames late):

| Screen | Before | After |
|---|---|---|
| Light Today scrolling | 41.9 ms (100%) | 9.4 ms (4%) |
| Light Journal, a year of entries | 39.6 ms (100%) | 6.7 ms (1%) |
| Light Stats scrolling | 40.7 ms (100%) | 6.9 ms (1%) |
| Light tab switches | 40.9 ms (100%) | 7.5 ms (3%) |
| Dark Today scrolling | 41.9 ms (100%) | 9.5 ms (2%) |
| Black Today scrolling | 8.7 ms (3%) | 8.5 ms (2%) |
| Glass Today scrolling | 55.1 ms (100%) | 15.5 ms (100%) |
| Glass Journal / Stats / Tiles | 51–53 ms (100%) | 11.2–12.0 ms (53–89%) |
| Glass log-in screen open | 4.9 ms, p90 13.5 (17%) | 4.5 ms, p90 5.6 (1%) |

- **Blur experiments on the A15 (Light Today):** 4 bands 41.8 ms; 4 unshared 45.8; 2 bands 25.8; **1 band 9.5**; 1 band faded by a `ShaderMask` 9.6 (but no blur shows, as the gotchas doc warned); no blur 8.8. **Glass Today:** 1 band + frosted bar 19.8; glows as a picture 15.5; plus no bar frost 12.4; no blur at all (glows redrawn) 13.3.
- `flutter analyze` clean; `flutter test` **471 passed, 15 skipped** (live sync). New/changed tests: one strip blur behind the bar; Glass glows from one picture (checked to fail with the old drawing); page snapshots during transitions; guest log-in choice (add, use only the account's, cancel, too many habits, too many entries on one day, empty phone, joined day notes); dot sizes.
- `scripts/test_live_sync.py`: **15/15 passed**, including the new *a guest's data added to an account it already had* (real server: Cancel ends the session with a 401 after, Add keeps both sides, joins the day note, puts all entries in the account's main journal).
- Backend: `pytest` **511 passed**; `devdb.py check-migrations`: no new operations.
- Web: `pnpm lint` clean, `pnpm test` **464 passed**, `pnpm build` passed; `test_web_e2e.py --built` **210 PASS, 0 FAIL**, no console errors (a first run timed out once at `web.mjs:714` while the laptop was busy; the rerun passed).
- `tool/screenshots_test.dart`: guest screens checked by eye (18a, 18n–18p). Four older tests still fail looking for the removed **Plan** row/sheet (as noted on 15 Dec); their earlier images are written.

## 5. What the Owner Must Do by Hand
- Commit, push and merge (deploys the server and web password change).
- Build the `.aab` from `main` (`flutter build appbundle --release`) and upload **`4.0.3+22`** to Play with a staged rollout.
- Nothing is left on the A15: `flutter drive` removed its test copy, and *Stay awake while charging* is back to off.

## 6. Left Out, and Why
- **Liquid Glass is still over budget on the A15** (Today 15.5 ms). Removing the bar's own frost would give 12.4 ms but changes the theme's look; without any blur Glass is still 13.3 ms (its see-through layers). Not done without the owner's say.
- **Dark page and sheet openings** (habit editor, journal entry, composer) still have ~35% late frames (p90 ~13 ms) where Light has ~3%; same shadows and code. Was 48 ms p90 before.
- **Signed-in-only pages** were not walked on the A15 (they need a server); their page animations are the same code as the measured guest pages. The guest-into-existing-account flow was verified by the live sync test against a real local server and by widget tests, not by hand on the phone.
- **The phone's own routine limit is 64**, the server's 100 (`maxCategories` vs `max_categories`); the new fit check uses the server's. Out of scope; worth aligning.

## 7. Next Steps & Gotchas
- Before adding any blur that stays on screen, measure on a weak phone: on the A15 each extra `BackdropFilter` band cost 8–16 ms a frame (see [mobile-gotchas.md](../../../architecture/mobile-gotchas.md#frame-times-on-a-real-phone)).
- The walk-through needs the phone awake (`stay_on_while_plugged_in 3`, then back to `0`) and no system dialog on top.
- Option for Glass on weak phones: a plain bar (12.4 ms), the owner's call.

## 8. Files Changed
- Mobile: `lib/app_controller.dart`, `lib/core/version.dart`, `lib/data/api_client.dart`, `lib/data/guest_merge.dart` (new), `lib/data/local_db.dart`, `lib/data/sync_service.dart`, `lib/ui/account_screens.dart`, `lib/ui/guest_login_sheet.dart` (new), `lib/ui/home_shell.dart`, `lib/ui/hp_theme.dart`, `lib/ui/journal_screen.dart`, `lib/ui/login_screen.dart`, `lib/ui/settings_guest.dart`, `lib/ui/settings_screen.dart`, `lib/ui/today_screen.dart`, `pubspec.yaml`, `pubspec.lock` (`integration_test`, `flutter_driver` dev only), `integration_test/` (new), `test_driver/perf_driver.dart` (new), `test/app_test.dart`, `test/guest_sync_test.dart`, `test/hp_screens_test.dart`, `test/smoothness_test.dart`, `test/support/guest_server.dart`, `test/sync_live_test.dart`, `tool/screenshots_test.dart`, `AGENTS.md`.
- Backend: `app/passwords.py`, `app/wordlists/common-passwords.txt` (deleted), `tests/test_accounts.py`, `AGENTS.md`.
- Web: `src/app/(info)/help/page.tsx`, `src/components/auth/new-password-form.tsx`, `src/components/auth/reset-code-steps.tsx`, `src/components/settings/settings-screen.tsx`, `src/lib/auth-flow.ts`, `e2e/web.mjs`.
- Docs: `AGENTS.md`, `docs/architecture/{backend-security-and-ops,mobile-architecture,mobile-gotchas,testing}.md`, `docs/product/{accounts-and-limits,behaviour,privacy-and-retention,ui-ux-brief}.md`, this log.

## Release Notes (Google Play, 4.0.3)
```
<en-US>
• Smoother scrolling and switching tabs, especially on budget phones
• Using the app without an account? Log in or create one right from Settings, and choose whether your habits on this phone join your existing account
• Smaller, neater password dots
• Passwords only need 8 or more characters
</en-US>
```
