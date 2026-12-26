# Testing, CI, Dependencies & Performance Baselines

Complete test catalog, local Docker runners, CI pipeline, dependency supply-chain rules, and measured performance baselines for **Habits Pen**.

All backend tests and `scripts/` runners create and drop their own temporary PostgreSQL databases (never touching your local `habits` database).

---

## Test Suite & Runner Catalog

| Suite / Runner | Command (from repo root) | Requirements & Notes |
|---|---|---|
| **Backend unit/integration** (543 tests) | `cd backend; .venv\Scripts\python -m pytest` | Docker Desktop running. Runs as `habits_app` / `habits_housekeeping`. |
| **Migration drift check** | `cd backend; .venv\Scripts\python devdb.py check-migrations` | Docker Desktop. Migrates empty DB and fails if `models.py` lacks a migration. |
| **Backend long fuzz run** (~15 min) | `cd backend; $env:HABITS_FUZZ_EXAMPLES=1000; .venv\Scripts\python -m pytest tests\test_random_input.py; Remove-Item Env:HABITS_FUZZ_EXAMPLES` | Docker Desktop. 1,000 Schemathesis random inputs per route (normal run uses 25). |
| **Web static & unit tests** (518 tests / 53 files) | `cd frontends\browser; pnpm lint; pnpm test; pnpm build` | Nothing running. Includes shared scoring, timeline, contrast, a11y, marketing, stats. |
| **Web E2E (dev / built)** (221 Edge checks) | `backend\.venv\Scripts\python scripts\test_web_e2e.py` (add `--built` for prod build; `--serve` for `node e2e/design.mjs`) | Docker Desktop; Edge or Chrome. `--built` works alongside `pnpm dev` and catches prefetch/build-only bugs. |
| **Mobile static & widget tests** (603 tests + 15 skipped) | `cd frontends\mobile; flutter analyze; flutter test` | Nothing running. 15 live sync tests are skipped here. `perf_budget_test.dart` prints the tick cost (`PERF` line). |
| **Kotlin app checks** (unit and picture tests, how many: `frontends/android/config/test-counts.properties`; gates G1–G8) | `cd frontends\android; $env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'; .\gradlew.bat check` | Nothing running. Format (ktlint), type-aware detekt, Android Lint + project HP checks, module & banned-dependency rules, Kover coverage floors, build hygiene, test-count ratchet, lock & SHA-256 verification (~2–3 min cold, ~20–40 s warm). |
| **Kotlin release build** (~5–10 min) | `cd frontends\android; .\gradlew.bat :app:bundleRelease :app:assembleRelease "-Phabitspen.unsignedRelease=true"; python tool\check_release.py --unsigned` | Nothing running, no key. `check_release.py` (gate G9) looks into the finished files: name, version, chip types, 16 KB pages, what may never and must always be in them, size against `config/size-budget.properties`. Its own tests: `python -m unittest discover -s frontends\android\tool`. Signed by the owner: `--signed`. |
| **Kotlin app phone install** | `powershell -ExecutionPolicy Bypass -File frontends\android\tool\install_phone_build.ps1 -Serial <serial>` | Connected test phone over USB (`-BuildType preview` default, or `debug`; `release` would replace the real app and refuses without `-ReplaceFapp`). Builds single-ABI `com.habitspen.app.next` (**Habits Pen (new)**), checks `.so` ABIs, installs beside Flutter, verifies clean launch. |
| **Mobile screenshots** | `cd frontends\mobile; flutter test tool\screenshots_test.dart` | Outputs PNGs of every screen to `frontends\mobile\build\screenshots`. |
| **Persona screenshots** (~40 s) | `cd frontends\mobile; flutter test tool\persona_screenshots_test.dart --dart-define=SHOTS_DIR=<folder>` | A fresh install, two weeks in and a year in, clock pinned to 16 Dec 2026 (default `build\personas`). Index: [app-overview-for-agents.md](../product/app-overview-for-agents.md#4-the-three-personas-and-their-screenshots). |
| **Mobile walk-through on a phone** (~4 min a theme) | `cd frontends\mobile; $env:HP_WALK_NAME='after'; flutter drive --profile -d <serial> --driver=test_driver/perf_driver.dart --target=integration_test/walkthrough_test.dart` (one theme: `--dart-define=HP_THEMES=glass`) | A phone over USB (`adb devices`), screen unlocked. Installs a profile build as `com.habitspen.app` (uninstall it before installing from Play), fills a guest with a year of sample data, walks every screen in each theme and writes frame times per action to `build\perf\<HP_WALK_NAME>.json` (also `HP_WALK` lines). Janky = a frame over one refresh (11.1 ms at 90 Hz). Weak-phone runs: `tool\weak_phone.ps1 -Mode on` first and `-Mode off` after ([mobile-gotchas.md](mobile-gotchas.md#weak-phone-simulation-17-dec-2026)); `HP_PARTS=sync`, `HP_ONLY`, `HP_LIGHTER`, `HP_TRACE` are listed there too. |
| **Mobile live sync** (15 tests) | `backend\.venv\Scripts\python scripts\test_live_sync.py` | Docker Desktop. Spins up throwaway backend and compares server vs. phone state. |
| **Kotlin app live sync** (16 tests, ~2 min) | `backend\.venv\Scripts\python scripts\test_live_sync.py --kotlin` | Docker Desktop, Java. The same throwaway server, with `:core:data:liveSyncTest` of `frontends/android` in place of Flutter. `--kotlin --record` first writes the server's answers anew into `core/sync-protocol/src/test/resources/answers`. In CI: `android-sync`. |
| **A local server to try the Kotlin app with** | `backend\.venv\Scripts\python scripts\test_live_sync.py --serve` | Docker Desktop. Prints port, email and password of a throwaway account, and waits for Ctrl+C. |
| **Older phone app vs. this server** | `backend\.venv\Scripts\python scripts\test_live_sync.py --app-at b30ca54` (4.0.0+19; `edf2f76` is 4.1.0+42) | Docker Desktop. That version's own sync tests against the working tree's server. |
| **Deploy gate** (6 tests) | `python scripts\test_deploy_gate.py` | git. Which pushes reach the server. |
| **Seed a test account** | `backend\.venv\Scripts\python scripts\seed_test_account.py --email <addr> --preset fresh\|starter\|year\|heavy\|sync` | Python stdlib only. Fills an existing, verified account over `POST /api/sync` in chunks (refuses non-empty accounts without `--force`; remote hosts require `--url https://... --allow-remote`). |
| **Production deploy rehearsal** (10–20 min) | `backend\.venv\Scripts\python scripts\test_production_stack.py` (`--live <commit>` starts from another version, `--skip-build` reuses images, `--keep` leaves the containers) | Docker Desktop; internet; `gh` signed in. A new server gets the live version (GitHub's last successful "production" deployment; `origin/main` if `gh` can't say) and is filled through its API, then the working tree deploys over it; the live version must still start, write and read on the migrated tables. If it already has every migration, that last part tests no migration (the run prints which ones it adds): `--live` with an older deployed commit does. |
| **nginx & security headers** (~1 min) | `backend\.venv\Scripts\python scripts\test_nginx.py` (`--skip-build` reuses images) | Docker Desktop. Installs repo nginx files into nginx 1.24, checks `nginx -t`, headers, request IDs, and rollback. |
| **Flood & rate-limit check** (~15 min) | `backend\.venv\Scripts\python scripts\test_flood.py` | Docker Desktop. Runs review attacks against `main` (before) vs. working tree (after) alongside a normal user. |
| **Watchdog alerts check** (~4 min) | `backend\.venv\Scripts\python scripts\test_alerts.py` | Docker Desktop. Triggers every watchdog alert against fake Discord webhook & mail folder; expects 1 open + 1 fixed each. |
| **Blocking measurement** | `backend\.venv\Scripts\python scripts\measure_blocking.py` (`--habits 300 --workers 2`) | Docker Desktop. Measures cross-account wait behind heavy stats queries. |
| **Load test (k6)** (~40 min, pre-release) | `backend\.venv\Scripts\python scripts\test_load.py` | Docker Desktop; PC otherwise idle (mains power!). Runs against 2-core / 8 GB prod copy (`launch_stack.py`). |
| **OWASP attack pass** (~20 min, pre-release) | `backend\.venv\Scripts\python scripts\test_attacks.py` | Docker Desktop. Same prod copy: OWASP API Top 10 + every tested finding from the Nov 2026 backend review. |
| **CVE vulnerability scan** | `bash scripts/scan_vulnerabilities.sh <image>...` (Git Bash) | Docker Desktop; internet. Build images first; matches CI Trivy gate. |
| **Workflow & shellcheck lint** (Git Bash) | `MSYS_NO_PATHCONV=1 docker run --rm -v "$(pwd -W)":/repo -w /repo <actionlint-image> -no-color`<br>`MSYS_NO_PATHCONV=1 docker run --rm -v "$(pwd -W)":/mnt -w /mnt <shellcheck-image> deploy/*.sh deploy/habits-deploy deploy/habits-switch-slot deploy/postgres/*.sh scripts/*.sh` | Pinned tool images live in [scripts/images/Dockerfile](../../scripts/images/Dockerfile). |

### Connected Test Phones (Galaxy A15 & A01)

The connected **Samsung Galaxy A15** (`SM_A155F`, serial **`RF8WC04AAZY`**) is a proper dedicated testing device, and **`adb` is installed**. Since 23 Dec 2026 it belongs to laptopA and the A01 below to laptopB ([two-laptops.md §3](../plans/kotlin-android-rebuild/two-laptops.md#3-the-phones)). Agents are free to use the A15 however they like and run any `adb` command needed for their task — installing or uninstalling builds, switching signatures, running `flutter drive --profile` walk-throughs, driving UI via `adb shell input`, inspecting `dumpsys gfxinfo` / `logcat`, toggling device settings (e.g., `stay_on_while_plugged_in`, `tool/weak_phone.ps1`), taking screenshots/recordings, or forwarding ports with `adb reverse`. Restore any temporary device settings afterwards and reinstall the latest release build via `frontends/mobile/tool/install_phone_build.ps1 -Serial RF8WC04AAZY`.

Since 18 Dec 2026 the owner's small, slow **Samsung Galaxy A01** (`SM-A015F`, serial **`R9PN108PDGJ`**, 360×760 dp, 32-bit, joined 18 Dec 2026 for small-screen and speed checks) is a second test phone with the same freedom. Android 12, Snapdragon 439, 1.9 GB RAM, about 5× slower than the A15 ([baseline log](../logs/work/2026-12/2026-12-18-samsung-a01-low-end-test.md)). `install_phone_build.ps1 -Serial R9PN108PDGJ` reads the phone's chip and builds `android-arm` for it. It has a screen-lock PIN agents don't have. `tool/screenshots_test.dart` has an A01-sized pass (`--plain-name "A01 small phone"`, 360×760 dp, Light and Liquid Glass: Today, month calendar, every tab, both editors).

### Manual Test Accounts

Five verified manual test accounts exist on `https://web.habitspen.com` for live testing, phone/web sync checks, and Google Play reviewer access, matching the five presets in `scripts/seed_test_account.py`:

- **`fresh`**: Empty verified account
- **`starter`**: 14 days (2 routines, 6 active habits, ~10 journal entries)
- **`year`**: 365 days (6 routines, 24 active + 2 archived habits, 4 journals, ~250 entries)
- **`heavy`**: 540 days (12 routines, 40 active + 10 archived habits, 8 journals, ~420 entries)
- **`sync`**: 14 days (small baseline for phone + web sync and guest-merge tests)

Real emails and passwords live strictly in the **git-ignored** `test-accounts.local.md` file at the repo root (never commit credentials to this public repository).

### Manual Mobile Live-Sync Invocation

To run the 15 skipped Flutter live-sync tests manually against a local backend (use a throwaway account — tests create and delete data):

```powershell
cd frontends\mobile
flutter test test/sync_live_test.dart `
  --dart-define=HABITS_TEST_API=http://127.0.0.1:8000 `
  --dart-define=HABITS_TEST_EMAIL=test@example.com `
  --dart-define=HABITS_TEST_PASSWORD=...
```

---

## What Each Major Runner Verifies

- **`scripts/test_production_stack.py`:** Docker-in-Docker fake server with MinIO + an nginx stand-in rejecting conditional `If-None-Match` PUTs with `501` (matching Backblaze B2). Sets a new server up with the live version, then deploys the working tree over it, via restricted SSH `habits-deploy` calls. Verifies: forced-command SSH key refusal (no shell/tunnels), policy rejection of unsafe compose files, script-checksum and missing-env stops, zero-downtime blue/green switches (0 nginx 502s across thousands of live HTTPS probes), the live version still working on the migrated tables after a failed deploy, each database login refused what isn't its job, disabled `/api/docs` + capped logs, idle WAL count (step 5b), backups as `habits_backup`, PITR restore, failed-deploy rollback, server rebuild from bucket (incl. failed-restore recovery), client restore signals, and forged `X-Forwarded-For` rejection.
- **`scripts/test_web_e2e.py` (`frontends/browser/e2e/web.mjs`):** 221 checks across phone, desktop, and ultra-wide layouts: Today (celebration, slider alignment, equal-size routine carousel, 320 px no overflow), Habits & editors (Groups: Group mode, naming, rename/delete, Today parts, separate remembered folds, Reorder across headings; icons, grouped icon picker, More options folds, new habits start wide, multi-routines, Rings on/Sound/Vibration, archive/Undo/restore/delete), Stats (month swipe, 7-column phone calendars, year heatmap/Open day, 7/30/90 chart + tooltip + table), habit page (calendar/notes/Edit), Settings (groups, gliding tabs pill, devices, password form, Notifications › What rings, Appearance Celebrations & pre-paint Reduce motion, absence of dark look), `habitspen.com` landing + SEO (`robots.txt`, `sitemap.xml`, `manifest.webmanifest`, `og-image.png`, JSON-LD), full email-backed account lifecycle (sections 20–21: sign-up, verify, reset code, change email, delete, `"I didn't sign up"`, Recent activity, `"This wasn't me"`), sign-in check with no flash, and the 14 px design scan (section 22).
- **`scripts/test_live_sync.py`:** Covers missing fields from older clients, per-row rejections, paginated large first syncs, `resend` and `discard` server restores, remote account deletion wiping the phone, and a phone >90 days offline (simulated housekeeping 91 days ahead: fresh start, preserves offline edits, prevents resurrection of purged rows, zero deleted text in DB).
- **`scripts/test_alerts.py`:** Starts throwaway stack + real watchdog (2 s interval) + fake Discord webhook (refusing Python default User-Agent) + mail folder; triggers every alert (stale backup, failed restore check, 5xx spike, 40 wrong passwords, 3 restarts, API stopped, disk threshold), holds, resolves, and verifies exactly 1 open + 1 fixed message per channel.
- **`scripts/test_load.py` & `scripts/test_attacks.py` (`scripts/launch_stack.py`):** Provisions a 2-core / 8 GB production copy with real compose + HTTPS nginx + 1,000+ seeded accounts across 500 distinct IPs. `test_load.py` ramps mixed phone syncs, web logging, Settings, first syncs, and sign-ins until p95 > 1 s or errors > 1%, then tests sign-ins alone. `test_attacks.py` runs OWASP API Top 10 checks (cross-account, unauthenticated, injection, mass assignment, rate-limit evasion, CSRF, revoked sessions, malformed bodies, headers, log-secret leak scan) + every tested finding of the Nov 2026 backend review.

---

## CI Pipeline & Locked Dependencies

- [CI/CD](../../.github/workflows/ci.yml) and [Check Android release](../../.github/workflows/release-android.yml) use GitHub-hosted `ubuntu-latest` runners. CI checks pull requests and pushes, skipping direct pushes to `dependabot/**` branches, and can be started by hand (*Run workflow*).
- The backend, web, mobile and Kotlin (`android`, *Kotlin app checks*) checks run first. Backend tests use `pytest -n 3 --dist worksteal`. Database jobs combine `backend/compose.dev.yml` with `backend/compose.ci.yml` for per-job random ports and temporary PostgreSQL storage in RAM. Phone sync and browser tests run after their respective dependencies pass. The browser job keeps available screenshots for seven days.
- **The Kotlin app has three jobs, and each one holds back `images` and so a deploy** (since 26 Dec 2026, choice C53): `android` (*Kotlin app checks*) runs `check`; `android-release` (*Kotlin release build*) runs the tests of the Python tools, the scan of the shipped libraries, builds the unsigned `.aab` and `.apk`, and looks into them with `tool/check_release.py --unsigned`; `android-sync` (*Kotlin app against a real server*) runs `scripts/test_live_sync.py --kotlin` after `backend`. A slow GitHub machine can turn `android-sync` red by chance: run the job again. If it happens twice in the first ten runs, repair the test's waiting times.
- **A `v*` tag** has to be `v` + the app's version; it runs `check` and the same release build, and publishes nothing (choice C55).
- Once every check passes, the image job builds the API, web and PostgreSQL images and scans them with Trivy. Only `main` publishes images to `ghcr.io` and can deploy over restricted SSH.
- **Older phone apps (`old-apps`):** each version listed there (4.0.0+19, the oldest the server serves, and 4.1.0+42) runs its own live sync tests against the new server (`scripts/test_live_sync.py --app-at <commit>`). A failure stops the deploy. Add a version once it reaches Google Play and the app moves on; drop one only by raising `min_android_version`.
- **Deploy gate ([scripts/deploy_gate.py](../../scripts/deploy_gate.py), tests `scripts/test_deploy_gate.py`):** deploys only if `backend/`, `frontends/browser/`, `deploy/` or `ci.yml` differ from the last successful deploy (tests and notes in them don't count), and fails for a commit older than the deployed one. After a deploy: the API, `web.habitspen.com/login` and `habitspen.com` must answer.
- **Locked packages:** `backend/uv.lock` (`uv sync --locked`), `frontends/browser/pnpm-lock.yaml` (`pnpm install --frozen-lockfile`), `frontends/mobile/pubspec.lock`, and `frontends/android/` (`gradle.lockfile` per module + `gradle/verification-metadata.xml` SHA-256 checksums). Add/upgrade server packages with `uv add <pkg>` (`--dev` for test tools) or `uv lock --upgrade-package <pkg>`, committing `pyproject.toml` + `uv.lock` together.
- **Vulnerability gate ([scripts/scan_vulnerabilities.sh](../../scripts/scan_vulnerabilities.sh)):** Fails CI on fixable HIGH/CRITICAL CVEs in lockfiles, built images, or `--android` (`releaseRuntimeClasspath` of `frontends/android/app/gradle.lockfile`); timed exceptions live in [.trivyignore.yaml](../../.trivyignore.yaml) with reason and expiry. Images pull latest Debian security updates via `OS_UPDATES` build arg.
- **Monthly Dependabot ([.github/dependabot.yml](../../.github/dependabot.yml)):** Opens one grouped PR on the 1st of each month (releases ≥7 days old), intentionally skipping major Python, Node, PostgreSQL, TypeScript (`>=7`), `@types/node` (`>=25`), and major/minor Kotlin, AGP, and Gradle bumps.

---

## Measured Performance & Capacity Baselines

Consolidated from completed prompt logs so future regressions have hard numbers to compare against:

- **PostgreSQL move & GIL switch interval (Prompt 1):** Behind a heavy 1,500-habit × 10-year `/api/stats/habits` request, another account's `/api/auth/me` dropped from **2.2 s** (SQLite single lock) → **0.6–0.7 s** (PostgreSQL with Python default 5 ms GIL interval) → **0.03 s** after setting `sys.setswitchinterval(0.0005)` in `backend/app/main.py` (0.013 s idle).
- **Two API workers & flood limits (Prompt 4):** On 2 cores, 8-account light throughput rose from **119 → 152 req/s** (`WEB_CONCURRENCY=2`) while normal users stayed `<0.2 s` during attacks. Peak API memory reached **349 MB** (two concurrent 38 MB full exports) under a 768 MB limit.
- **PostgreSQL Row-Level Security overhead (Prompt 8):** On 2×(300 habits, 270k entries), RLS added ~5% on full stats reads (**523 vs. 499 ms**) and <1.2 ms on routine reads (sync page `3.0 vs. 3.1 ms`, day view `2.7 vs. 2.0 ms`, habit list `5.4 vs. 4.2 ms`).
- **Production capacity (k6 load test, Prompt 10 & 22 Nov readiness check — 2 cores / 8 GB, 1,050 seeded accounts, 17,292 habits, 2.03M entries, 500 IPs):**
  - **Mixed visits:** Comfortable up to **8 app openings/s** (~64–65 req/s, median 40–53 ms, p95 143–161 ms, p99 274 ms, 0 errors, API 242 MB / DB 313 MB). Degrades at **10–13/s** (p95 242–507 ms, 0.5–3.4% `503 busy`, 0 `500`s) — projects comfortably for **~25,000 daily active users**.
  - **Sign-ins alone (Argon2id):** Comfortable up to **8 sign-ins/s** (p95 151 ms); queues at **10/s** (p95 2.2–6.7 s, 0 errors, API 375 MB).
- **Import into an account (26 Dec 2026, laptopB, local PostgreSQL in Docker; 14 habits, 3,906 check-ins, 303 journal entries):** merge into an empty account **33–44 s → 0.8–1.5 s** (21,635 → 157 database statements), *Replace all* on a full one **80–101 s → 1.1–1.9 s** (42,500 → 285). 100,000 check-ins + 2,000 journal entries (10.5 MB; the limit is 16 MB): about 29 s and 32 s with other tests running beside it. The live server wasn't measured; its database is on the same machine, so each statement costs it less.
- **Web bundle reduction (Frontend Prompt 4 — after removing dark look, shadcn/ui, Radix, Lucide, recharts):** Total JS **1,165.5 KB → 957.0 KB** (375.1 → 303.4 KB gz, −19%); `/settings` JS −22%; total CSS **194.4 → 77.5 KB** (−60%); 82 packages removed.
- **Android frame times on a weak phone (15 Dec 2026, Galaxy A15, Mali-G57, 90 Hz = 11.1 ms a frame, walk-through `before`/`after`):** median time to draw a frame on the tab screens went from **~41 ms (Light/Dark) and ~52–55 ms (Liquid Glass), every frame late**, to **6–10 ms in Light/Dark (mostly ≤ 5% late) and 11–15.5 ms in Glass**; Black stayed 5–9 ms. The cost was the 4-band blur strip above the tab bar (each band after the first: 8–16 ms) and Glass's glows redrawn every frame (~4 ms). Glass Today (15.5 ms) is still over budget on this phone: without any blur it would be 12.4 ms. Details: [work log](../logs/work/2026-12/2026-12-15-a15-smoothness-guest-login-passwords.md).
- **Note on local hardware benchmarks:** Running Docker rehearsals/load tests on laptop battery slows them ~3× (67 min vs. 19.4 min on mains power). Always plug in mains power for `test_load.py` and `test_production_stack.py`.
