# Roadmap After Launch (Not Built — Don't Advertise)

Ideas and future work that come **after** the Google Play launch (target: mid-January 2027). Nothing here exists in the apps yet. Under Google Play's Misleading Claims policy, none of it may appear on the store listing, screenshots or `habitspen.com` until it ships. Habits Pen is 100% free and open source (AGPL-3.0) with no paid tiers; when a feature ships, it ships to every user.

Written on 7 December 2026 and updated on 16 December 2026 for the open-source release, with suggestions from planning marked *(suggestion)*.

---

## 1. Owner's Planned Features

| Feature | Owner's intent | Notes before building |
|---|---|---|
| **One-off Tasks** | Deferred on 11 Dec 2026 (`U1`) until after closed testing | Simple title, optional due date, optional routine, check-off, synced (`tasks` table with forced RLS, guest backup, account limits), appearing as a 3rd `Tasks` segment on Tiles and a `Task` row in Today's Create menu. Does not alter habit daily score. |
| **Routines redesigned as timed actions** | Owner, 19 Dec 2026 (`G7`, `G8`): today routines only collect habits and have no timer, which the owner doesn't like. When creating a routine, a person picks **specific actions**, puts them **in the order they want**, and completes them **one after another, each timed**. Actions are different from habits | Its own design session after Groups. To decide there: what happens to the habits routines hold today (Groups already organise habits), how an action and its timer work, whether a run of a routine is logged, and how ringing and Today's carousel change. |
| **Stats by group** | Deferred on 19 Dec 2026 (`G18`) | Needs its own rules: how a group's score is weighed and which days count. |
| **AI connections manage groups** | Deferred on 19 Dec 2026 (`G17`): AI can only see groups at first | Creating groups and moving habits between them through the AI connection, with its own permission check. |
| **Home-screen widgets (Android)** | Planned | Start with two: *Today's score ring* and *tick a habit*. Use Android's `AppWidgetProvider` + Glance, reading the local SQLite copy, so widgets work offline for signed-in accounts and guests alike. To be discussed after the Kotlin app has been tested (owner, 22 Dec 2026); earlier notes: [after-the-first-version.md](../plans/kotlin-android-rebuild/after-the-first-version.md). |
| **Desktop app with pop-outs** | Small floating windows (like the owner's reference image) | Likely a wrapper around `web.habitspen.com` (e.g. Tauri) with always-on-top mini windows for Today or a routine. Needs its own installer, updates and code signing. |
| **Watch apps** | "Possible" | Wear OS first (shares the Android account). A tile with today's score plus a tick list. Needs the phone app's data layer or direct API calls. |
| **iOS app** | Future platform | Needs Apple's App Store distribution, Sign in with Apple rules if third-party logins are ever added, and an iOS version of reminders. Flutter makes the UI mostly reusable. |

## 2. Launch Operations & Capacity

- **Closed-test community:** coordinate 12+ testers for the 14-day Google Play closed test before requesting production access.
- *(suggestion)* **Resend email volume:** move off Resend's 100/day free quota before marketing. 60 sign-up confirmations a day is the ceiling on launch day.

## 3. Product Suggestions *(suggestion — not decided)*

Roughly in the order users of habit apps ask for them:

1. **Tick from the notification** and **Snooze**, both Android-only. These were promised once and removed as unbuilt (bug-fix `D6`).
2. ~~**Import** from other habit apps (CSV from Loop Habit Tracker and similar)~~ — **Shipped** (Dec 2026: Habits Pen backups, CSV spreadsheets, and Loop Habit Tracker `.csv`/`.zip` on web and Android).
3. **Urdu translation** (right-to-left layout) for the Pakistani audience.
4. ~~**Dark mode:**~~ **Shipped** (Dec 2026, `U4`): Light (*Grey mist*), Dark (*Graphite*), Black (*OLED*), and Liquid Glass are all live on web and Android for everyone.
5. **Health Connect** (steps, sleep) feeding percentage habits automatically.
6. **Weekly email or notification summary** ("Your week: 82%, best streak 12 days").
7. **Shared or accountability habits** with a friend. A large privacy and design change; only if users ask.

## 4. Maintenance: Dependency Refresh *(owner asked, 7 Dec 2026)*

One focused plan to update every dependency, drop the unneeded ones, and prove nothing broke. This is internal work with nothing to advertise, so the store rule above doesn't apply. *(suggestion)* Timing: before the Play closed test, so testers get the final versions. Dependabot's monthly PR keeps small updates flowing afterwards.

**Background:** Dependabot PR #5 (3 Dec 2026) was based on an outdated branch and conflicted with `main`. If it is still open, request a fresh PR with `@dependabot recreate` or include its updates in this plan. It held no security fixes.

| Area | Update | Why it matters | Care needed |
|---|---|---|---|
| **Sentry (server error reports)** | `sentry-sdk` 2.75 → 3.x | 2.x stops getting fixes eventually; error reports are how the owner hears about crashes | **Major version with breaking changes.** Follow Sentry's 2→3 migration guide for `backend/app/errortracking.py` (`init` options, `set_tag`, `capture_exception`, request-id scrubbing). Prove that a test error still reaches Sentry and that no personal data is sent (`scripts/test_alerts.py`, `tests/test_monitoring.py`). Raise the floor in `pyproject.toml` to `>=3`. |
| **Server framework** | FastAPI 0.163 → latest; uvicorn, SQLAlchemy, psycopg, Alembic, Pydantic | Bug fixes; FastAPI 0.164 adds request-body size limits (a second guard behind nginx's) | Full backend suite + migration check + `scripts/test_production_stack.py` |
| **Python installer (uv)** | 0.13.9 → latest | Matches CI and the Docker image | Change it everywhere at once: `.github/workflows/ci.yml` `UV_VERSION`, `backend/Dockerfile` (tag **and** digest), `AGENTS.md`, `README.md` |
| **Web app** | Next.js 16.4.6 → latest 16.x, React, TanStack Query, Tailwind, ESLint, Vitest, TypeScript | Next.js security releases are frequent | `pnpm lint && pnpm test && pnpm build` + the 210-check E2E run |
| **Phone app** | Flutter SDK + all `pubspec.yaml` packages (notifications, SQLite, secure storage, fingerprint lock) | Google Play requires apps to target a recent Android version (`targetSdk` comes from Flutter), so an old Flutter blocks store updates | `flutter analyze && flutter test`, live sync tests, and a real-phone check of reminders and the fingerprint lock |
| **Base images** | Python, Node, Postgres 18.x, Go (WAL-G) digests | Operating-system security patches | Trivy scan (`scripts/scan_vulnerabilities.sh`); drop any `.trivyignore.yaml` exceptions that are no longer needed |
| **GitHub Actions** | Each pinned action SHA | Supply-chain safety | Keep SHA pins with version comments; run `actionlint` |

**Removing unneeded dependencies.** A 7 Dec 2026 check found every listed package in use. The shadcn/Radix/Recharts set was already removed, and `httpx2` stays because the test client needs it. The plan should still:

- re-check each package for imports and remove anything no longer used (for example with `pnpm dlx knip` for the web app);
- remove leftovers such as stale `.trivyignore.yaml` entries and pins that no longer apply;
- run `/cleanup` (milestone) afterwards to free old images and caches on this PC.

**Done means:** every suite in `AGENTS.md`'s test table passes. The plan also notes whether the change touches a root-owned deploy script, which would need `deploy-install.sh` reinstalled. It records the old → new versions in its log.

## 5. Quality & Bug-Catching Safeguards *(owner asked, 8 Dec 2026)*

Internal engineering gates to catch subtle bugs and "AI slop" (shortcuts, silent regressions, mismatched fields, dead code, or weakened tests) automatically — without reducing test coverage. Nothing here is user-facing or advertised.

| Safeguard | What it catches | Where it runs | Effort |
|---|---|---|---|
| **Backend linter & type checker (`ruff` + `pyright` or `mypy`)** | Right now the web app has ESLint + TypeScript and Android has `flutter analyze`, but the Python server has **no** linter or static type checker. Catches `None` crashes, wrong types, unused code, broad silent `except` blocks, and common Python bugs in ~2 seconds. | Every push / PR (`Server tests`) | Small |
| **Stricter Flutter analyzer rules (`analysis_options.yaml`)** | Turns on `strict-casts`, `strict-raw-types`, and `unawaited_futures`. AI agents frequently forget `await` on async Dart calls (causing silent race conditions or swallowed errors) or slip in `dynamic` casts. | Every push / PR (`Android app checks`) | Small |
| **Guard against silently weakened tests & lint bypasses** | A common AI shortcut when a check fails is adding `skip`, deleting assertions, or slapping `eslint-disable` / `// ignore_for_file` / `# type: ignore` onto broken code. Add a fast CI check that fails on unexpected skipped tests, flags new lint-ignore comments without an explanation, and tracks changed-line test coverage (diff coverage). | Every push / PR | Small |
| **Run `actionlint`, `shellcheck`, and `test_nginx.py` in CI** | Today these three checks are run only by hand on the laptop. Running them automatically in CI (~1 minute) catches broken deploy scripts, workflow mistakes, and nginx header/rate-limit regressions before they ever reach `main`. | Every push / PR (when `deploy/` or `.github/` changes, or always) | Small |
| **Backend ↔ Web ↔ Android API contract check** | FastAPI generates an OpenAPI schema, while web (TypeScript) and Android (Dart) hand-maintain matching models. Generating TypeScript types (or checking a committed OpenAPI snapshot + shared response fixtures) catches an agent renaming or dropping a field on one side and breaking the other app at runtime. | Every push / PR | Medium |
| **Upgrade-migration test on populated data** | `devdb.py check-migrations` checks an empty database, which can miss a migration that crashes when real user rows already exist (for example, adding a required column without a default or backfill). Running `alembic upgrade head` against a realistic populated snapshot catches broken migrations before deploy. | Every push / PR (`Server tests`) | Small |
| **Dead-code & secret scanning (`knip`, `gitleaks`)** | `knip` catches orphaned web files, unused exports, and leftover packages after refactors; `gitleaks` catches accidentally committed keys, tokens, or `.env` snippets before they enter git history. | Every push / PR | Small |
| **Automated visual regression checks (closes P42)** | Runs `designShots()` inside the browser E2E run and compares screenshots (or layout bounds) so clipped labels, overlapping buttons, or broken mobile layouts are caught automatically instead of relying on manual PNG review. | Every push / PR or nightly | Medium |
| **Nightly deep security & fuzz run** | *Partly built 28 Dec 2026: random input, imports and the slow browser run every Sunday (`deep-checks.yml`); alerts and attacks remain.* Schedules the heavier suites that are too slow for every commit — deeper random-input fuzzing (`HABITS_FUZZ_EXAMPLES=200`), `scripts/test_alerts.py`, and periodic `scripts/test_attacks.py` — to run automatically overnight on GitHub-hosted runners and alert on Discord if anything regresses. | Scheduled cron (nightly / weekly) | Small |

## 6. How to Turn an Item into Work

1. Ask the owner the product questions first, and record the answers in `docs/trackers/decisions-ui-and-product.md`.
2. Write a numbered prompt plan in `docs/plans/<name>/` (or a concise plan before building).
3. Update the store listing kit (`docs/product/play-store-listing.md`) and the website **only after** the feature is live.
4. Move the item from this file to the plan's log when it ships.
