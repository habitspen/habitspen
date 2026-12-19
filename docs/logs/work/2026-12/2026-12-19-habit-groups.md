# Habit Groups: Server, Android `4.1.0+42` & Web

## 1. Branch, date and status
Branch: `feat/groups` (from `main` after `647628c`), 19 December 2026. Step 2 of the approved [today-polish-and-groups](../../../plans/today-polish-and-groups/README.md) plan (`G5`–`G27`; `G8` stays agreed for its own later session). Release version: **`4.1.0+42`** (Android); server migration **`0024_groups`**; the web ships on push. Status: **Complete**, see section 4. The heavy pre-push runs (section 5) were left to the owner.

## 2. Owner decisions (19 Dec 2026)
All agreed in the design session and approved with *"Approved, committed the docs, start step 1"*, then *"committed, start step 2"*. The rows are in [decisions-ui-and-product.md](../../../trackers/decisions-ui-and-product.md) (`G5`–`G27`, now **Done**), the words in [GLOSSARY.md](../../../../GLOSSARY.md), and [ADR 0001](../../../adr/0001-groups-separate-from-routines.md) explains why Groups sit beside Routines. In short: a Group has only a name; a habit is in at most one; ungrouped habits come first with no heading; Today shows groups only for not-done habits and keeps one Completed part; folds are remembered per device, separately on Tiles and Today; deleting a group keeps its habits; 128 groups per account; names up to 40 characters, unique ignoring capitals, never *Completed*; AI connections see a habit's group but can't change groups.

## 3. What the app does now
- **Tiles, both apps:** a **Group** button sits left of **Reorder**. In Group mode, tapping habits selects them and a sticky **Move N to a group** button opens *Move N habits to* (**New group…**, each group, **No group**). A new group is named in a small sheet that refuses empty, duplicate (ignoring capitals), over-40-character and *Completed* names with a plain message. Each group heading has a pencil (in Group mode) to rename it or delete it (*"Delete the group Health? Its 3 habits stay, without a group."*). Headings look like Today's **Completed** heading: no count, an arrow at the right end that folds the group; folds are remembered. An empty group says *No habits*. **Reorder** lists group headings among the habits: a heading moves its whole group, and a habit moved past a heading joins that group (or leaves it when moved above the first heading).
- **Today, both apps:** ungrouped not-done habits first, then each group with something left to do under its heading (its own fold, remembered apart from Tiles), then **Completed** with every done habit in group order. Future days show the groups and no Completed part. Edit layout keeps every part apart: a drag or ‹ › move stays inside its own group and complete-state.
- **Habit editor, both apps:** **More options** has a **Group** row between Importance and Routines (*No group*, each group, *New group*); the folded summary names the group after the importance. A new group chosen there is created when the habit is saved.
- **Sync & older apps:** groups sync like routines. An older app that doesn't know groups never erases a habit's group when it uploads that habit, so `min_android_version` stays `4.0.0`.
- **Android data:** SQLite v9 (new `groups` table, `habits.group_id`; the first sync after the update downloads everything again). Backup files list the groups (still version 2; older files restore) and the over-limit message names 128 groups. The CSV export has a `group` column. A guest moving into an account brings its groups; a group with the same name (ignoring capitals) joins the account's group, and a phone with more groups than the account has room for moves nothing and says so.
- **Server:** `GET/POST /api/groups`, `PATCH/DELETE /api/groups/{id}`, `POST /api/groups/reorder`, `POST /api/groups/move`; habits carry `group_id`; the JSON export lists groups and the daily-log CSV has a `group` column; housekeeping purges deleted groups like other rows; importing (replace) clears the groups and imported habits arrive ungrouped; AI & MCP tools show `group_id` and `group_name`.
- **Bug fixed on the way:** restoring an Android backup file refused any habit or routine using the newer icons added in `4.0.20` (migration `0023`) as *"This file isn't a Habits Pen backup this app can read."* It now accepts every icon the server takes.
- Scoring is unchanged.

## 4. What was checked
- Server: `pytest` **528 passed** (new `tests/test_groups.py`, 20 tests: limits, names, reorder, move, delete keeps habits, sync round trip, older-app upload keeps the group, row-level security between two accounts, export and retention); `devdb.py check-migrations` clean (upgrade, downgrade, upgrade of `0024`).
- Android: `flutter analyze` no issues. `flutter test -j 1`: **601 passed**, 15 live-sync skipped, 0 failed. New `test/groups_test.dart` (14: database v9 upgrade, name rules, parts order, sync, backup, CSV, guest move incl. same-name join and too-many refusal) and `test/groups_ui_test.dart` (8: Group mode, Move sheet, naming errors, rename and delete, Reorder across headings, Today parts and folds, editor Group row). `backup_test.dart` expects the `groups` list; two 2×-text overflow failures in the new Tiles bar fixed (buttons now wrap).
- Android screenshots (`tool/screenshots_test.dart`, new test *groups on Tiles, Today & the editor*): `70`–`76` in all 4 themes and `77`–`79` in Light and Black, inspected: Today with Health and Mind headings and Completed below, Tiles with an empty *Later* group, Group mode with picked rows and the Move button, the Move sheet, the name sheet refusing *Completed*, the delete question, Reorder with headings, the editor Group row, folded groups on Today, and Edit layout with groups.
- Web: `tsc` and `pnpm lint` clean; `pnpm test` **488 passed** (new `src/lib/groups.test.ts`, 7 tests; editor tests updated); `pnpm build` succeeded.
- Web E2E (`scripts/test_web_e2e.py --built`): **221 passed**, no console errors. New section *17b. Groups* (6 checks: create a group from Group mode, rename and delete from the pencil, Today parts with Completed, separate remembered folds on Tiles and Today, Reorder moving a habit out of its group, deleting keeps the habits) with screenshots `10e`–`10h`. Two test fixes on the way: an old check whose `/Habit/` match now also found the Routine item (*Habits for a time of day*) now matches the start of the name; and the fold check measured visibility with Playwright's `isVisible()`, which still says *visible* for a folded part (it is squeezed to no height and faded, not removed), so it now checks that the part is marked folded, inert and has no height. Screenshots `10e`–`10h` inspected: the Move sheet, the new group with its arrow and pencil, Today with the group above Completed, and Reorder after a habit left the group.
- Phone: release build `4.1.0+42` (32-bit, phone-test key) installed on the Samsung Galaxy A01 (`R9PN108PDGJ`) with `tool/install_phone_build.ps1`; it launched cleanly and reports `versionName=4.1.0`, `versionCode=42`. Its copy has no habits, so groups weren't tried on it. No phone settings were changed.

## 5. Owner actions
- Before pushing (the server migration goes live with the push), run the heavy checks, one at a time, Docker Desktop running:
  ```powershell
  backend\.venv\Scripts\python scripts\test_production_stack.py   # deploy, migration 0024 + rollback, backups (10-20 min)
  backend\.venv\Scripts\python scripts\test_flood.py              # rate limits incl. the new /api/groups routes (~15 min)
  backend\.venv\Scripts\python scripts\test_live_sync.py          # optional: Android sync against a real server
  ```
- Commit, merge and clean up (never run by the agent; no push):
  ```powershell
  git add -A
  git commit -m "feat(backend,web,mobile): add habit groups"
  git switch main
  git merge --no-edit feat/groups
  git branch -d feat/groups
  ```
- Build Android **`4.1.0+42`**, signed with the upload key in `frontends/mobile/android/key.properties`:
  ```powershell
  cd frontends\mobile
  flutter analyze
  flutter test -j 1
  flutter build appbundle --release   # build\app\outputs\bundle\release\app-release.aab (Google Play internal testing)
  flutter build apk --release         # build\app\outputs\flutter-apk\app-release.apk (direct install)
  ```
- Google Play release notes (486 characters):
  ```
  <en-US>
  New: Groups. Sort your habits into named groups you can fold away.
  • On Tiles, tap Group, pick habits and move them into a new or existing group.
  • A group's pencil renames or deletes it; its habits stay.
  • Reorder moves whole groups too.
  • Today shows each group under its own heading; done habits still go to Completed.
  • Pick a habit's group in its editor, under More options.
  • Groups sync with the web app and are kept in backup files.
  • Backups with the newer icons restore again.
  </en-US>
  ```
- Ship order: push (server `0024` + web) before releasing `4.1.0+42` on Play, so the app's first sync finds `/api/groups`. `4.1.0` doesn't break against today's server (it ignores the new fields), but groups made before the push could stay only on that phone.

## 6. Scope
Server (new table, routes, sync, export, import, housekeeping, MCP), Android (database v9, repository, sync, backup, CSV, guest move, Tiles, Today, editor), web (API client, queries, Tiles, Today, editor, styles), tests and docs. No change to scoring, routines, journals, auth or deploy scripts; `min_android_version` and `min_web_version` unchanged; the web version stays `2.0.0`.

## 7. Follow-up
- `G8` (agreed, its own later session).
- Try groups on a phone with habits (the A15 wasn't connected; the A01's copy is empty).
- The Black theme's selected group chip in the editor is subtle (same as the existing icon-group chips); worth a look in the next design pass.

## 8. Files changed
- Server: `backend/alembic/versions/0024_groups.py` (new), `app/routers/groups.py` (new), `app/models.py`, `config.py`, `schemas.py`, `main.py`, `services/store.py`, `services/importer.py`, `routers/sync.py`, `routers/habits.py`, `routers/stats.py`, `housekeeping.py`, `sqlite_import.py`, `mcp/tools.py`; tests `tests/test_groups.py` (new), `test_db_security.py`, `test_habits.py`, `test_limits.py`, `test_retention.py`, `test_sync.py`, `test_two_accounts.py`.
- Android: `frontends/mobile/lib/core/groups.dart` (new), `lib/ui/group_ui.dart` (new), `lib/core/models.dart`, `lib/core/version.dart` and `pubspec.yaml` (`4.1.0+42`), `lib/app_controller.dart`, `lib/data/local_db.dart`, `repository.dart`, `sync_service.dart`, `api_client.dart`, `backup.dart`, `csv_export.dart`, `guest_merge.dart`, `lib/ui/habits_screen.dart`, `habit_form_screen.dart`, `today_screen.dart`, `today_habit_grid.dart`; tests `test/groups_test.dart` (new), `test/groups_ui_test.dart` (new), `backup_test.dart`, `today_view_test.dart`, `test/support/guest_server.dart`, `tool/screenshots_test.dart`.
- Web: `frontends/browser/src/lib/groups.ts` (new), `groups.test.ts` (new), `src/components/habits/group-ui.tsx` (new), `editor-parts.tsx`, `editors.tsx`, `habits-screen.tsx`, `src/components/today/habit-grid.tsx`, `today-screen.tsx`, `src/lib/api.ts`, `queries.ts`, `habits-editor.ts`, `habits-editor.test.ts`, `hp-days.test.ts`, `src/app/app.css`, `today.css`, `e2e/web.mjs`, `AGENTS.md`.
- Docs: `AGENTS.md`, `backend/AGENTS.md`, `frontends/mobile/AGENTS.md`, `docs/architecture/backend-data-and-sync.md`, `mobile-architecture.md`, `testing.md`, `web-verification-and-gotchas.md`, `docs/product/behaviour.md`, `accounts-and-limits.md`, `app-overview-for-agents.md`, `docs/trackers/decisions-ui-and-product.md`, `docs/plans/today-polish-and-groups/README.md`, `docs/plans/README.md`, and this log.
