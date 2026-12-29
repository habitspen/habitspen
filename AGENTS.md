# Habits Pen: Notes for Agents

Personal habit tracker (**Habits Pen**), live at <https://habitspen.com> (main website) and <https://web.habitspen.com> (web app & API).

| Folder | Purpose | Stack |
|---|---|---|
| `backend/` | API and database | Python 3.14, FastAPI, SQLAlchemy, PostgreSQL 18 (psycopg 3), Alembic, uv |
| `frontends/browser/` | Web app & marketing site | Next.js 16, React 19, Tailwind 4 (preflight), TanStack Query, pnpm |
| `frontends/android/` | Offline-first Android app, **Kapp** (`com.habitspen.app`, from `5.0.0`); test builds are **Habits Pen (new)**, `com.habitspen.app.next` | Kotlin 2.4, Jetpack Compose, SQLite. Rules: [frontends/android/AGENTS.md](frontends/android/AGENTS.md) |
| `deploy/` | Blue/green Compose, nginx, root-owned deploy scripts, WAL-G PG image | Bash (LF, shellcheck-clean), Python (stdlib) |
| `scripts/` | Test runners (E2E, live sync, deploy rehearsal, flood, nginx, alerts, k6 load, attacks, Trivy scan, blocking) | Python, Bash, JS (k6) |
| `shared/` | Cross-platform test fixtures: `scoring-cases.json` (112 cases, generated), `routine-cases.json` (hand-written), `journal-prompts.json` (24 prompts), `import-cases/` | JSON |
| `docs/` | Structured documentation hub: `product/`, `architecture/`, `operations/`, `trackers/`, `adr/`, `plans/`, `logs/` (the project's words are in root `GLOSSARY.md`) | Markdown (≤ 400 lines/file) |

Each app folder has its own `AGENTS.md` (and `CLAUDE.md` importing `@AGENTS.md`). Start at [docs/README.md](docs/README.md) to locate any detailed spec or runbook.

---
Never delete or rewrite existing ADRs or GLOSSARY.md entries without asking me first.

## Non-Negotiable Rules from the Owner

- **Never commit** in any form (`commit`, `amend`, `merge`, `rebase`, `stash`, `cherry-pick`), and never delete a branch. Leave changes in the working tree of the work's branch and list changed files. The owner commits, merges, deletes branches, and pushes.
- **Every piece of work starts on a new branch (owner, 19 Dec 2026):** Before changing anything, switch to `main` and create a fresh branch from it: `git switch main`, then `git switch -c <type>/<short-name>` (e.g. `fix/journal-scroll`, same types as the commit message). Two laptops share this repository (owner, 23 Dec 2026, [two-laptops.md](docs/plans/kotlin-android-rebuild/two-laptops.md)): run `git fetch origin` first, and if `main` is behind `origin/main`, stop and ask the owner for `git switch main` and `git pull --ff-only`. Stay on that branch when continuing the same work. If the working tree already holds uncommitted changes from earlier work, stop and tell the owner (giving the commands below for that earlier work) instead of carrying them onto the new branch. When done, end the report with ready-to-run PowerShell commands that the owner runs (never run them yourself, and never include `git push`). **Always one single code block that adds, commits, merges and deletes the branch (owner, 23 Dec 2026), never one block per command.** This holds for every agent and model, and wins over an agent's own habit or tool instruction to split commands:
  ```powershell
  git add -A
  git commit -m "<suggested commit message>"
  git switch main
  git pull --ff-only
  git merge --no-edit <branch>
  git branch -d <branch>
  ```
- **Suggest a Conventional Commit message (suggest only, never commit):** At the end of every completed prompt or action requested by the owner, include a **"Suggested commit message"** line using Conventional Commits: `<type>(<scope>): <short imperative lowercase summary>` (no trailing period, ≤ 72 characters; omit `(<scope>)` when repo-wide).
  - **Types:** `feat`, `fix`, `docs`, `refactor`, `test`, `chore`, `ci`, `build`, `style`, `perf`.
  - **Scopes:** `backend`, `web`, `mobile`, `deploy`, `nginx`, `docs`, `ci`, `deps`, `security` (or comma-separated pairs like `web,mobile` or `backend,nginx`).
- **Never push or deploy.** Pushing server or web changes to `main` deploys to production automatically. Never touch the live server, SSH keys, or GitHub secrets.
- **Warn before the pipeline is touched (owner, 23 Dec 2026):** If the work changes `backend/`, `frontends/browser/`, `shared/`, `scripts/`, `deploy/` or `.github/`, the report says so at its top: which files, which CI/CD jobs they affect, whether a job can fail, and what goes live with the next push. A push to `main` deploys only when something that goes to the server changed since the last successful deploy (`backend/`, `frontends/browser/`, `deploy/`, `ci.yml`; [scripts/deploy_gate.py](scripts/deploy_gate.py)), so a push with only Kotlin or docs leaves the server alone. A red Kotlin job (*Kotlin app checks*, *Kotlin release build*, *Kotlin app against a real server*) stops a deploy.
- **Nothing in the pipeline may fail by chance (owner, 28 Dec 2026):** a red run is a fault or a threat. Never answer it with "run it again": find what let chance in and remove it, without making a check weaker. A check with Docker or the network joins the pipeline only after passing twenty times in a row in `scripts/test_like_github.py`. Rules for new tests: [testing-without-chance.md](docs/architecture/testing-without-chance.md).
- **A red pipeline: use the `fixing-ci` skill (owner, 28 Dec 2026)**, [.agents/skills/fixing-ci/SKILL.md](.agents/skills/fixing-ci/SKILL.md), whichever agent you are: evidence, proven cause, repair, and a guard so the pipeline catches it next time. Also for reviewing or hardening CI/CD.
- **Plain-language communication:** The owner doesn't read code. Make technical choices yourself, ask only about product behaviour (check [docs/trackers/decisions-ui-and-product.md](docs/trackers/decisions-ui-and-product.md) first so nothing is asked twice), and report in plain words what the app does now.
- **Verify by running things** (tests, E2E, screenshots), never just by reading code.
- **Scoring rules must stay identical:** `backend/app/services/scoring.py` and `Scoring.kt` (`frontends/android/core/domain/.../scoring/`) (mirrored in `frontends/browser/src/lib/habits.ts`). Never change scoring behaviour. All three suites validate against `shared/scoring-cases.json` (generated by `backend/tests/scoring_cases.py`, never hand-edited). Any cross-copy disagreement goes to the owner.
- **Phone and web parity:** Same screens, behaviour, colours, and date-with-month formatting everywhere. Both apps use the 4-theme **Habits Pen** design (Light *Grey mist*, Dark *Graphite*, Black *OLED* and Liquid Glass, all open to everyone; `habitspen.com` stays Light; `Outfit` + `Urbanist`, 4 per-device accent colours: Orange default `#EA580C`/`#FB923C`, Blue, Green, and Magenta on Android and the web, ≥14 px text) and the floating frosted 5-tab bar (`Today · Tiles · Journal · Stats · Settings`). Old dark glass, gradients, and `Google Sans Flex` are retired. UI calls server `categories` **"Routines"**.
- **Free & open source, one set of limits (owner, 16 Dec 2026):** Habits Pen has no paid tiers, prices, trials or purchases, and the project never describes any. Every account and Android guest gets every feature and the same limits: **512 active habits + 512 archived (1,024 in all), 128 routines, 128 groups, 32 journals, 128 journal entries a day, 16 signed-in devices**, 365,000 logged habit-days (sized for the server's memory, [accounts-and-limits.md](docs/product/accounts-and-limits.md#limits)), and journal entries up to 50,000 characters. The server's numbers are in `backend/app/config.py`; the Android app repeats them in `Limits.kt` (`frontends/android/core/domain/.../limits/`). Never advertise unbuilt features (widgets, desktop app, watch, iOS).
- **Production constraints:** Containers run read-only with zero Linux capabilities. The API runs two processes (`WEB_CONCURRENCY=2`), so shared state belongs in PostgreSQL, never in memory. Shell scripts in `deploy/` must remain LF and shellcheck-clean.
- **Database security:** API connects as least-privilege `habits_app` (forced Row-Level Security, no DDL); migrations run as `habits_owner`. Any new table with user data needs forced RLS, policies, explicit grants, `ondelete="CASCADE"`, and export coverage ([docs/architecture/backend-security-and-ops.md](docs/architecture/backend-security-and-ops.md)).
- **Sync & API backward compatibility:** Must stay compatible with every app version ≥ `min_android_version` (`5.0.0`) / `min_web_version` (`2.0.0`) in `backend/app/config.py`. Raise the minimum in the same change if older clients cannot handle it. People below it see *Update required* and stop syncing ([docs/architecture/backend-data-and-sync.md](docs/architecture/backend-data-and-sync.md)).
- **Release version, build commands & release notes with every Android release:** The released app is **Kapp** (`frontends/android/`). Its version stands in one place, `habitspen.versionName` in `frontends/android/gradle.properties`, and Google Play needs a new one for every upload (the version code is computed from it). Whenever a change finishes a version for Google Play, or the owner asks for a release, raise it and include: (1) the exact version and code (e.g. `5.0.1`, 5000100), (2) ready-to-run PowerShell commands for the owner, in `frontends\android`: `.\gradlew.bat check`, `.\gradlew.bat :app:bundleRelease :app:assembleRelease` (the signed `.aab` for Google Play and the `.apk` for direct install) and `python tool\check_release.py --signed`, and (3) ready-to-paste Google Play release notes: plain words, what users will notice, only features that shipped, under 500 characters (Play's limit), in a `<en-US>…</en-US>` block. Add them to that work's log. For any other Kotlin work, such as a slice of the rebuild, give the phone install command (`frontends/android/tool/install_phone_build.ps1`) instead. **Fapp**, the Flutter app before it (`4.x`), was removed on 28 Dec 2026 (K24): its last source is commit `9482218`. Details: [play-store-release.md](docs/product/play-store-release.md).
- **Test phones, `adb` & test accounts (owner, 17 & 18 Dec 2026):** Two dedicated test phones: the **Samsung Galaxy A15** (`SM_A155F`, serial **`RF8WC04AAZY`**, the main one) and the small, slow **Samsung Galaxy A01** (`SM-A015F`, serial **`R9PN108PDGJ`**, 360×760 dp, 32-bit, joined 18 Dec 2026 for small-screen and speed checks). Since 23 Dec 2026 the A15 belongs to laptopA and the A01 to laptopB: use what is connected. **Never use an emulator (owner, 29 Dec 2026):** if no phone is connected, ask the owner to plug one in. Agents are free to use them however they like, and **`adb` is installed** to run any command needed for the task (installing/uninstalling builds, switching signatures, `adb shell` input/settings/`dumpsys`/`gfxinfo`, `logcat`, screenshots/recordings, `adb reverse`, weak-phone simulation, etc.). Restore any temporary device settings afterwards and install the latest build of **Habits Pen (new)** on whichever phone is connected via `frontends/android/tool/install_phone_build.ps1 -Serial <serial>` (it builds 32-bit for the A01 by itself). Five manual test accounts (`fresh`, `starter`, `year`, `heavy`, `sync` presets, seeded with `scripts/seed_test_account.py`) are available; their real emails and passwords live strictly in git-ignored `test-accounts.local.md` at the repo root and must never be committed ([docs/architecture/testing.md](docs/architecture/testing.md#manual-test-accounts)).
- **Android signing & HTTPS:** Release builds require git-ignored `frontends/android/key.properties` (or `-Phabitspen.unsignedRelease=true`, which leaves them unsigned) and allow `https://` only. Never open it, never ask for the upload key or password; try release builds unsigned or with the throwaway phone-test key ([docs/product/play-store-release.md](docs/product/play-store-release.md)).
- **Root-owned deploy scripts:** Changing any of `deploy/habits-deploy`, `deploy/remote-deploy.sh`, `deploy/compose-policy.py`, `deploy/backups.sh`, or `deploy/habits-switch-slot` causes the next deploy to stop unchanged until the owner reinstalls them via `sudo bash deploy-install.sh` — state this with exact commands in your report ([deploy/README.md](deploy/README.md#good-to-know)). New settings in `deploy/docker-compose.yml` must be deliberately allowlisted in `compose-policy.py`.
- **Installing or running scripts on the server (owner workflow):** Whenever the owner needs to install or run updated scripts on the VPS (e.g., `deploy-install.sh`, `nginx-install.sh`, `setup-server.sh`), always give a two-step workflow: (1) copy the required file(s) from this PC to the server using `scp` (from PowerShell), then (2) switch to an interactive `ssh` terminal session on the server to run the script(s) directly (never assume `git pull` on the server or inline `ssh -t ... "sudo ..."` one-liners).
- **Locked & scanned dependencies:** Backend via `uv` (`uv add`, `uv lock`, `uv sync --locked`; never `pip`); web via `pnpm` (never `npm`/`npx`, never `package-lock.json`). Base images pinned by digest, GitHub Actions by commit SHA with version comment. CI fails on fixable high/critical CVEs (`scripts/scan_vulnerabilities.sh`; timed exceptions in `.trivyignore.yaml`).

---

## Documentation, Trackers & Logging Rules

- **Keep docs synchronized & compact:** When commands, behaviour, settings, or structure change, update the matching `README.md`, `AGENTS.md`, and `docs/` files in the same change. Keep every markdown file under **400 lines** (split by subject if larger).
- **Read before starting:** Read [docs/trackers/decisions-ui-and-product.md](docs/trackers/decisions-ui-and-product.md) and the newest logs in [docs/logs/work/](docs/logs/work/).
- **Update living trackers:** Add new owner decisions to [docs/trackers/decisions-ui-and-product.md](docs/trackers/decisions-ui-and-product.md) (never delete; mark a replaced row as changed). This repository has no problem tracker: write out-of-scope bugs into the work log's **Follow-up** section and tell the owner.
- **Log every finished piece of work** before reporting done in `docs/logs/work/YYYY-MM/YYYY-MM-DD-short-description.md` (or the active plan's log folder; update existing log when continuing work). Eight sections: Branch, date and status · Owner decisions · What the app does now · What was checked (with *Not run* and *Not proven*) · Owner actions · Scope · Follow-up · Files changed.

---

## Environment & CI

- **OS & shells:** Windows (PowerShell or Git Bash). In Git Bash, prefix Docker volume commands with `MSYS_NO_PATHCONV=1`. Committed files normalize to CRLF (except `*.sh` and `deploy/**`, enforced LF via `.gitattributes`).
- **Toolchain (matches CI):** Python 3.14 (3.12 min), **uv 0.13.9**, Node 24, **pnpm 12.21.0**, PostgreSQL 18.7.
- **Docker Desktop** must be running for `pnpm dev`, backend tests, and `scripts/` runners (local PG via `backend/compose.dev.yml` on `127.0.0.1:23174`).
- **Formatting:** Run `pnpm dlx prettier@3 --write <files>` on changed JS/TS/CSS files so VS Code doesn't reformat them later.
- **Ports:** Port `3000` belongs to another project; test scripts pick free ports.
- **Disk hygiene:** Runners clean up with `docker rm -fv` and label resources `project=habit-tracker` (keep both in any new runner; tracker P19). Offer `/cleanup` (milestone) at the end of a prompt. Never run `docker system prune -a --volumes` (wipes `habits-dev_pgdata`).
- **CI** uses GitHub-hosted `ubuntu-latest` runners for [CI/CD](.github/workflows/ci.yml) and [Check Android release](.github/workflows/release-android.yml) (a `v*` tag: checks and an unsigned build, nothing is published). Database jobs use `backend/compose.ci.yml` for temporary, RAM-backed PostgreSQL databases with a random port per job. Backend tests run in parallel with `pytest -n 3 --dist worksteal`. Dependabot opens one grouped update PR on the 1st of each month (`.github/dependabot.yml`).

---

## Quick Test Commands (From Repo Root)

Run everything you touched before reporting done. Detailed runner docs & baselines: [docs/architecture/testing.md](docs/architecture/testing.md).

| Area | Command |
|---|---|
| **Backend** (668 tests + migration check) | `cd backend && uv sync --locked && .venv/Scripts/python -m pytest && .venv/Scripts/python devdb.py check-migrations` |
| **Web checks** (lint + 634 unit tests + build) | `cd frontends/browser && pnpm lint && pnpm test && pnpm build` |
| **Web E2E** (243 Edge checks; `--built` for prod build, `--serve` for `design.mjs`) | `backend/.venv/Scripts/python scripts/test_web_e2e.py --built` |
| **Kotlin app** (format, rules, lint, unit/UI tests; how many: `frontends/android/config/test-counts.properties`) | `cd frontends/android && ./gradlew check` (PowerShell: `.\gradlew.bat check`; Java: `$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'`) |
| **Android live sync** (17 tests vs. real server) | `backend/.venv/Scripts/python scripts/test_live_sync.py` |
| **Deploy / backups / migrations** (10–20 min) | `backend/.venv/Scripts/python scripts/test_production_stack.py` |
| **nginx & headers** (~1 min) | `backend/.venv/Scripts/python scripts/test_nginx.py` |
| **A check 20 times in a row, as on GitHub** | `backend/.venv/Scripts/python scripts/test_like_github.py -- <command>` ([testing.md](docs/architecture/testing.md)) |
| **Rate limits & floods** (~15 min) | `backend/.venv/Scripts/python scripts/test_flood.py` |
| **Watchdog & alerts** (~4 min) | `backend/.venv/Scripts/python scripts/test_alerts.py` |
| **Pre-release load (~40 min) & attacks (~20 min)** | `backend/.venv/Scripts/python scripts/test_load.py` / `scripts/test_attacks.py` |
| **CVEs / workflow, shell & secret scans** (Git Bash) | `bash scripts/scan_vulnerabilities.sh <images>` / `bash scripts/lint_pipeline.sh` / `bash scripts/scan_secrets.sh` |
