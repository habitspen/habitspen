# Open-source limits, leftover cleanup, CI flake fix & test-account seeder (Android 4.0.5)

## 1. Branch, date and status
16 December 2026. Full stack (backend, web, Android, docs, scripts), started on `chore/open-source-limits` and currently sitting uncommitted in the working tree on `smooth-calendars-headers` (both branches and `main` point to the same commit, `ccf95b6`). The same working tree also carries a separate, earlier session's uncommitted persona-screenshots work (`frontends/mobile/tool/persona_screenshots_test.dart`, `docs/product/app-overview-for-agents.md`, `docs/logs/work/2026-12/2026-12-16-persona-screenshots-and-app-overview.md`, and 1-line entries in `docs/README.md`, `docs/architecture/testing.md`, and `frontends/mobile/AGENTS.md`); those files and additions were left intact. Not committed or pushed.

## 2. Owner decisions (16 Dec 2026)
- Habits Pen is free and open source (AGPL-3.0) with **no paid tiers, prices, trials, or purchases**. Remove all remaining tier/billing leftovers from the active project (keeping only what stays in git history or Alembic's migration chain for safe rollback).
- Every account and every Android guest gets every feature (all 4 themes, AI & MCP, journals, routines) and the same limits: **512 active habits + 512 archived (1,024 in all), 128 routines, 32 journals, 128 journal entries a day, 16 signed-in devices**, and **journal entries up to 50,000 characters** (was 10,000).
- Keep **logged habit-days (ticks)** at **365,000** (not 2,000,000): a 2,000,000-entry JSON export reached 373 MB, which the API builds in memory under a 768 MB limit.
- Build a script to populate verified manual test accounts with realistic sample data via normal sync; do not create or seed the 5 live accounts until CI/CD is clean and all branches are merged.

## 3. What the app does now
- **Server & database:**
  - Enforces the updated single set of limits in `backend/app/config.py` and `backend/app/services/store.py` (512 active / 1,024 total habits, 128 routines, 32 journals, 128 journal entries/day, 50,000 journal entries, 365,000 logged habit-days, 100 custom prompts, 16 signed-in devices, 50,000-character journal bodies).
  - Migration `0022_retire_unused_tables` deletes legacy `plan_changed` and `purchase` rows from `activity`, drops both kinds from `ck_activity_kind`, and drops `gate.play_purchase_account(text)`, `play_purchases`, and `billing_secret` (13 account tables remain under forced RLS; 9 `gate` functions remain). Three retired `users` columns (`pro_lifetime`, `pro_granted_until`, `pro_note`) stay one more release in `backend/alembic/env.py` `RETIRED_COLUMNS` so rollback to the previous release stays safe.
  - Updated `models.py`, `activity.py`, `logs.py`, `sqlite_import.py`, `errors.py`, `housekeeping.py`, `schemas.py`, `routers/auth.py`, `routers/stats.py`, `scripts/test_production_stack.py`, `backend/tests/scoring_cases.py`, and `shared/scoring-cases.json` (105 cases, including 1,024-habit cases; scoring rules unchanged).
- **Web app & site:**
  - Raised `JOURNAL_BODY_MAX` to 50,000 (shared with the CSV importer) and the default `devicesHeading` limit to 16 (`Signed-in devices · N of 16`).
  - Removed retired `purchase` / `plan_changed` activity kinds and unused plan/limit/pricing/gem CSS and comments across `app.css`, `globals.css`, `site.css`, `today.css`, `providers.tsx`, `appearance.ts`, `week-header.tsx`, `icons.tsx`, and `settings-screen.tsx`.
  - Updated `/help` (16 devices, removed stale "free plan" backup sentence) and `/terms` ("Last updated 16 December 2026", removed "plan's limits" wording).
- **Android app (`4.0.5+24`):**
  - Updated local limits to match the server in `lib/data/repository.dart`, `lib/data/backup.dart` (stored-row ceilings `3×` for habits/routines so just-over-limit backups show the clear over-limit sentence; 365,000 entries), `lib/data/guest_merge.dart`, and `lib/data/importers/csv_importer.dart`.
  - Added `groupDigits()` so limit messages format large numbers with commas (e.g. `1,024`, `50,000`), matching the server.
  - Removed unused `HpThemeId.isPro`, renamed `upgradeCtaBg`/`Fg` to `ctaBg`/`Fg`, dropped retired `plan_changed`/`purchase` icons in `lib/ui/activity.dart`, and removed stale tier/billing comments and unused screenshot/test stubs.
  - Bumped version to `4.0.5+24` in `pubspec.yaml` and `lib/core/version.dart`, and installed the release build (phone-test key) onto the connected Galaxy A15 (`RF8WC04AAZY`).
- **Documentation:**
  - Updated `AGENTS.md`, `backend/AGENTS.md`, `frontends/browser/AGENTS.md`, `frontends/mobile/AGENTS.md`, `deploy/README.md`, `docs/README.md`, `docs/architecture/{backend-data-and-sync,backend-security-and-ops,mobile-architecture,mobile-gotchas,testing,web-architecture,web-verification-and-gotchas}.md`, and `docs/product/{accounts-and-limits,behaviour,play-store-listing,roadmap-after-launch,ui-ux-brief}.md` to match the single set of limits, `4.0.0`/`2.0.0` minimum client versions, `4.0.5+24` Android version, migration `0022`, updated test counts, and Play listing (`32 journals`, 2,307 chars). Every markdown file stays under 400 lines.
- **CI flake fix:**
  - Inspected failed `main` CI run `49736735674` (`Web app in a real browser` timed out at `frontends/browser/e2e/web.mjs:3695` waiting for `.hp-cel__ring.is-live`). The prerequisite `No phone after 11 pm` click and the final `Read 20 pages` crossing fired 8 ms apart, before the optimistic `dayView` updated. Updated `frontends/browser/e2e/web.mjs` to wait for each prerequisite `PUT /api/entries/` and rendered checked/pressed state before triggering the 100% crossing.
- **Test-account seeding script:**
  - Added `scripts/seed_test_account.py` (Python stdlib only; no addresses, passwords, or tokens stored). Fills an existing, verified account via `POST /api/sync` in dependency order and chunks of ≤ 400 rows / 512 KB with 5 tier-free presets (`fresh`, `starter`, `year`, `heavy`, `sync`), deterministic per-account UUID5 keys (preventing cross-account collisions), `--dry-run`, chunk progress output, 60 s request timeout, `429`/`503` retries, refusal of non-local URLs without `https://` and `--allow-remote`, refusal of non-empty accounts without `--force`, refusal on any rejected row, and automatic `POST /api/auth/logout` on exit.

## 4. What was checked
- **Backend (affected suites after `365,000` limit & `schemas.py` comment edits):** `pytest tests/test_limits.py tests/test_retention.py tests/test_import.py tests/test_db_security.py -q` — **107 passed** (earlier in the same session, full `pytest` passed 496 + migration `0020`/`0022` tests = 497 total).
- **Migration check:** `devdb.py check-migrations` — **No new upgrade operations detected.**
- **Web lint & formatting:** `pnpm lint` — **passed**; `pnpm dlx prettier@3 --write e2e/web.mjs src/components/journal/journal-screen.test.tsx` — clean.
- **Web unit tests:** `pnpm test src/components/journal/journal-screen.test.tsx` — **8/8 passed** (earlier in the same session, full `pnpm test` passed 465/465 across 50 files).
- **Web browser E2E (production build):** `scripts/test_web_e2e.py --built` — **210 passed, 0 failed**, no console errors (including the 100% celebration crossing check and `'Signed-in devices · 1 of 16'`).
- **Android:** `flutter analyze` — **No issues found**; `flutter test` — **487 passed, 15 live sync skipped**; `flutter test tool/screenshots_test.dart` — **17 passed**.
- **Phone install:** `frontends/mobile/tool/install_phone_build.ps1 -Serial RF8WC04AAZY` — built 23.0 MB release APK and installed `4.0.5+24` (phone-test key, keeping existing data).
- **Seeding script:** `--dry-run` on all 5 presets passed. Live smoke test against a throwaway PostgreSQL DB + `uvicorn` seeded all 5 presets plus a second `year` account with 0 rejected rows (verifying `14,000`- and `18,000`-char entries on `heavy` and disjoint cross-account UUIDs), verified CLI safety guards (remote `http://`, missing `--allow-remote`, future `--today`), verified non-empty refusal without `--force`, verified 0 open sessions left after logout, and verified `GET /api/auth/me`, `/api/habits`, `/api/journals`, `/api/stats/habits?today=...`, and `/api/export`.
- **Docs checks:** `git grep` confirmed no remaining active paid-tier/Pro/billing references or old limit/test counts in docs (only third-party vendor plans, "no paid tiers" statements, migration filenames, and the historical Prompt 8 RLS benchmark). Play full description measured at 2,307 characters; zero markdown files over 400 lines.
- **Not run in this continuation:** the remaining ~390 backend tests outside the 4 suites above, full 50-file `pnpm test` (only the 1 touched file was re-run after editing its title), `scripts/test_live_sync.py`, and `scripts/test_production_stack.py`.

## 5. Owner actions
- Check which branch you want to commit on (currently `smooth-calendars-headers`; `chore/open-source-limits` and `main` point to the same commit `ccf95b6`), and separate or stage carefully alongside the other session's persona-screenshots files.
- Commit, push/merge to `main`, and confirm the CI/CD run goes green (note: no root-owned deploy scripts in `deploy/` were changed, so `deploy-install.sh` does not need reinstalling).
- When uploading Android `4.0.5+24` to Google Play, update the store listing's journal bullet (`Up to 32 journals`) if desired, and paste these release notes (449 characters):

```
<en-US>
Much bigger limits for everyone, including offline use without an account: up to 512 active habits plus 512 archived (1,024 in all), 128 routines, 32 journals, 128 journal entries a day, longer entries up to 50,000 characters, and up to 16 signed-in devices. Backup files and moving offline data into an account follow the same limits. Limit messages now format large numbers with commas, and leftover plan and purchase references have been removed.
</en-US>
```

- After CI/CD is green and branches are merged, create and verify the 5 Purelymail test accounts in the app, then run `scripts/seed_test_account.py` with `--url https://web.habitspen.com --allow-remote` for each account's preset (`fresh`, `starter`, `year`, `heavy`, `sync`).
- Optional follow-up: decide how to handle `.github/workflows/release-android.yml` (it runs `flutter build apk --release --split-per-abi` without `android/key.properties`, so pushing a `v*` tag will fail `preReleaseBuild` unless signing secrets or a debug/test-key choice are added) and Dependabot PR #1 (`dependabot/monthly-188e558148`, run `49299525468`, failed `Server tests`).

## 6. Scope
No scoring rules changed. No root-owned `deploy/` scripts changed. No `.github/workflows/` files modified (only the `e2e/web.mjs` race was fixed; `release-android.yml` and Dependabot PR #1 are flagged for the owner). No live server, production database, or GitHub secrets touched. The other session's persona-screenshots files were preserved.

## 7. Follow-up
- Drop the three retired `users` columns (`pro_lifetime`, `pro_granted_until`, `pro_note`) and `RETIRED_COLUMNS` in `backend/alembic/env.py` in a later migration (`0023`) once `0022` has deployed and rollback no longer targets the pre-`0022` image.
- Run `scripts/test_production_stack.py` (with `PREVIOUS_RELEASE` set to the live SHA) if a full local deploy/rollback rehearsal of migration `0022` is wanted before merging, and run `scripts/test_live_sync.py` (or let CI's `sync` job run it).
- Clean up the 3 unused-symbol lint warnings reported on `frontends/browser/e2e/web.mjs` (`execFileSync`, `E2E_PYTHON`, `E2E_BACKEND_DIR`) in a small follow-up if desired.
- Fix or remove the Android release-tag workflow's missing signing config in `.github/workflows/release-android.yml` before pushing a `v*` tag.
- Create/verify the 5 Purelymail test accounts and seed them with `scripts/seed_test_account.py`.

## 8. Files changed
- **Backend:** `backend/alembic/versions/0022_retire_unused_tables.py` (new), `backend/alembic/env.py`, `backend/alembic/versions/0019_play_purchases.py`, `backend/app/{activity,config,errors,housekeeping,logs,models,schemas,sqlite_import}.py`, `backend/app/routers/{auth,stats}.py`, `backend/app/services/store.py`, `backend/tests/{conftest,scoring_cases,test_auth,test_db_security,test_import,test_journals,test_limits,test_logs,test_retention,test_sync_rules,test_two_accounts}.py`
- **Shared:** `shared/scoring-cases.json`
- **Web:** `frontends/browser/e2e/web.mjs`, `frontends/browser/src/app/(info)/{help,terms}/page.tsx`, `frontends/browser/src/app/{app,globals,site,today}.css`, `frontends/browser/src/components/providers.tsx`, `frontends/browser/src/components/journal/journal-screen.test.tsx`, `frontends/browser/src/components/settings/{settings-a11y.test,settings-screen.test,settings-screen}.tsx`, `frontends/browser/src/components/today/week-header.tsx`, `frontends/browser/src/lib/{activity.test,activity,api.test,appearance,journal-view,settings-view.test,settings-view}.ts`, `frontends/browser/src/lib/icons.tsx`, `frontends/browser/src/lib/importers/csv.ts`
- **Android:** `frontends/mobile/pubspec.yaml`, `frontends/mobile/lib/app_controller.dart`, `frontends/mobile/lib/core/version.dart`, `frontends/mobile/lib/data/{backup,guest_merge,local_db,repository}.dart`, `frontends/mobile/lib/data/importers/csv_importer.dart`, `frontends/mobile/lib/ui/{activity,hp_controls,hp_icons,hp_theme,journal_composer_sheet,settings_cards,settings_screen,today_screen}.dart`, `frontends/mobile/test/{ai_mcp_settings_test,app_test,backup_test,guest_sync_test,hp_foundation_test,local_db_test,repository_cache_test,repository_test,stats_settings_auth_test,sync_test,tiles_editors_detail_test}.dart`, `frontends/mobile/tool/screenshots_test.dart`
- **Scripts:** `scripts/seed_test_account.py` (new), `scripts/test_production_stack.py`, `scripts/test_web_e2e.py`
- **Docs & guides:** `AGENTS.md`, `backend/AGENTS.md`, `frontends/browser/AGENTS.md`, `frontends/mobile/AGENTS.md`, `deploy/README.md`, `docs/README.md`, `docs/architecture/{backend-data-and-sync,backend-security-and-ops,mobile-architecture,mobile-gotchas,testing,web-architecture,web-verification-and-gotchas}.md`, `docs/product/{accounts-and-limits,behaviour,play-store-listing,roadmap-after-launch,ui-ux-brief}.md`, `docs/logs/work/2026-12/2026-12-16-open-source-limits.md` (new)
- **Other session's uncommitted files present in the same working tree (untouched):** `frontends/mobile/tool/persona_screenshots_test.dart`, `docs/product/app-overview-for-agents.md`, `docs/logs/work/2026-12/2026-12-16-persona-screenshots-and-app-overview.md` (plus its 1-line additions already inside `docs/README.md`, `docs/architecture/testing.md`, and `frontends/mobile/AGENTS.md`)
