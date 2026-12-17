# Initial sync spinners, loading skeletons & routine dots overlap fix (Android 4.0.11)

## 1. Branch, date and status
17 December 2026, working tree on `main` (not committed). Release version: **`4.0.11+30`** (`frontends/mobile/pubspec.yaml` and `frontends/mobile/lib/core/version.dart`). Android app and docs only (`frontends/browser/` untouched).

## 2. Owner decisions (17 Dec 2026)
- **Loading spinners & skeletons for heavy-account downloads:** Show clear loading spinners and pulsing skeletons when downloading a heavy user's data onto a fresh login / new device, instead of empty-state placeholders or a static sync icon.
- **Routine dots vs. Current button overlap on Today:** Prevent the routine pagination dots under the Today routine carousel from overlapping the **Current** button when a user has many routines or large text.
- **Mobile-only scope:** Leave the web app untouched (another agent working concurrently on `frontends/browser/`).

## 3. What the app does now
- **Initial-download tracking (`sync_service.dart`, `app_controller.dart`):**
  - Tracks `SyncService.isInitialSync`, `SyncService.phase` (`idle`, `downloading`, `uploading`), `SyncService.downloadedRows`, and a dedicated edge-only `initialSyncListenable` (`ValueListenable<bool>`).
  - Persists `meta['initial_sync']` until the first full multi-page download completes, then clears it permanently so normal 60-second background polls and post-tick syncs never rebuild tabs or flash skeletons.
- **Reusable spinners, banner & pulsing skeletons (`hp_skeleton.dart`):**
  - Added `HpSpinner`, `HpSkeletonPulse` (respecting Reduce motion, Lighter effects, and widget-test `hpRunAmbientLoops`), `HpSkeletonBox`, `HpSyncingBanner` (live loaded-item counter updating without parent-screen rebuilds), and per-tab skeletons (`TodaySyncSkeleton`, `TilesHabitsSyncSkeleton`, `TilesRoutinesSyncSkeleton`, `TimelineSyncSkeleton`, `JournalSyncSkeleton`, `StatsSyncSkeleton`) tuned across all 4 themes and 4 accents.
- **Loading states across all screens:**
  - **WelcomeBack (`welcome_back_screen.dart`):** Shows an accent spinner while syncing, live downloaded-item count once rows stream in, and a `"Tap anywhere to open while it finishes"` hint when waiting for a heavy download.
  - **Today (`today_screen.dart`):** Shows `HpSyncingBanner` + `TodaySyncSkeleton` before habits arrive; once habits arrive while historical pages still stream in, keeps `HpSyncingBanner` ("Downloading your history…") above arriving cards.
  - **Tiles (`habits_screen.dart`, `today_timeline.dart`):** Shows `HpSyncingBanner` and habit/routine/timeline skeletons while waiting for the first sync.
  - **Journal (`journal_screen.dart`):** Shows `HpSyncingBanner` + `JournalSyncSkeleton` while waiting for journal entries (which arrive on the final sync pages of heavy accounts) instead of `"Your journal is empty"`.
  - **Stats (`stats_screen.dart`):** Shows `HpSyncingBanner` + `StatsSyncSkeleton` before habits arrive, and keeps the downloading banner visible while historical entries stream in.
  - **Settings (`settings_screen.dart`, `settings_cards.dart`):** Shows `"Downloading…"` on Data & sync during initial download, replaces the static refresh icon with a live `HpSpinner` while syncing, and displays accurate `"Downloading your data…"` / loaded-item progress instead of `"Uploading your changes"`.
- **Zero-overlap routine dots & Current button (`today_carousel.dart`):**
  - Replaced the `Stack` + `SingleChildScrollView(padding: horizontal: 118)` layout (where many dots scrolled straight underneath the `Positioned` **Current** button) with `_RoutineControlsBar` (`MultiChildRenderObjectWidget`).
  - Keeps dots dead-centre when they fit cleanly, constrains and clips horizontally-scrollable dots strictly to the left of **Current** with a 10 dp gap when there are many routines, stacks **Current** onto a second row on extreme narrow widths / 2.0× text scale so neither overflows nor overlaps, and auto-scrolls the active dot into view when swiping.

## 4. What was checked
- `dart format` run on all changed mobile files.
- `flutter analyze`: clean (`No issues found!`).
- `flutter test`: **529 passed**, 15 live sync skipped, 0 failed.
  - Added `test/initial_sync_loading_test.dart` verifying multi-page heavy-account download across `WelcomeBackScreen`, Today, Tiles, Journal, Stats, and Settings (stage 0 pre-data, stage 1 partial habits while journal still loads, stage 2 complete + quiet subsequent poll).
  - Added 16-routine + 360 dp @ 1.6× text scale overlap regression test in `test/today_polish_test.dart`.
- Visual screenshots (`flutter test tool/screenshots_test.dart`, 19/19 passed): inspected `20-today-top-light.png` and `20-today-top-dark.png`.
- Built and installed release APK (`4.0.11+30`) on the connected **Samsung Galaxy A15** (`RF8WC04AAZY`) via `frontends/mobile/tool/install_phone_build.ps1 -Serial RF8WC04AAZY`.
- **Release notes** (397 characters):
  ```
  <en-US>
  Smoother first-time loading and Today tab polish:
  • Added loading spinners, progress banners, and pulsing card skeletons across Today, Tiles, Journal, Stats, and Settings while downloading a large account onto a new device.
  • Settings now shows a live spinner and accurate download progress during sync.
  • Fixed the routine indicator dots overlapping the Current button on the Today tab when you have many routines.
  </en-US>
  ```

## 5. Owner actions
- Review and commit the working tree changes.
- Build and upload `4.0.11+30`:
  ```powershell
  cd frontends\mobile
  flutter analyze
  flutter test
  flutter build appbundle --release   # build\app\outputs\bundle\release\app-release.aab (Google Play internal testing)
  flutter build apk --release         # build\app\outputs\flutter-apk\app-release.apk (direct install)
  ```
  Release notes: end of §4.

## 6. Scope
Android app (`frontends/mobile/`) and documentation only. No changes to `backend/`, `frontends/browser/`, scoring, or sync protocol.

## 7. Follow-up
- Web parity for initial-load skeletons or multi-routine dot clearance can be added separately on `frontends/browser/` if needed.

## 8. Files changed
- `AGENTS.md`
- `frontends/mobile/AGENTS.md`
- `frontends/mobile/pubspec.yaml`
- `frontends/mobile/lib/core/version.dart`
- `frontends/mobile/lib/app_controller.dart`
- `frontends/mobile/lib/data/sync_service.dart`
- `frontends/mobile/lib/ui/hp_skeleton.dart` (new)
- `frontends/mobile/lib/ui/welcome_back_screen.dart`
- `frontends/mobile/lib/ui/today_screen.dart`
- `frontends/mobile/lib/ui/today_carousel.dart`
- `frontends/mobile/lib/ui/today_timeline.dart`
- `frontends/mobile/lib/ui/habits_screen.dart`
- `frontends/mobile/lib/ui/journal_screen.dart`
- `frontends/mobile/lib/ui/stats_screen.dart`
- `frontends/mobile/lib/ui/settings_screen.dart`
- `frontends/mobile/lib/ui/settings_cards.dart`
- `frontends/mobile/test/today_polish_test.dart`
- `frontends/mobile/test/initial_sync_loading_test.dart` (new)
- `docs/logs/work/2026-12/2026-12-17-initial-sync-skeletons-and-routine-dots.md` (new)
