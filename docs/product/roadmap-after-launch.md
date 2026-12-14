# Roadmap After Launch (Not Built — Don't Advertise)

Ideas and promises that come **after** the Google Play launch (target: mid-January 2027). Nothing here exists in the apps yet. Under Google Play's Misleading Claims policy, none of it may appear on the paywall, the store listing, screenshots or `habitspen.com` until it ships ([pricing-and-guest DECISIONS `T10`](../plans/pricing-and-guest/DECISIONS.md)). When something ships, announce it as a **free upgrade for Pro and Lifetime**.

Written on 7 December 2026 from the owner's pricing notes, with suggestions from the planning session marked *(suggestion)*.

---

## 1. Owner's Planned Pro Features

| Feature | Owner's intent | Notes before building |
|---|---|---|
| **One-off Tasks** | Deferred on 11 Dec 2026 (`U1`) until after closed testing | Simple title, optional due date, optional routine, check-off, synced (`tasks` table with forced RLS, guest backup, plan limits), appearing as a 3rd `Tasks` segment on Tiles and a `Task` row in Today's Create menu. Does not alter habit daily score. |
| **Home-screen widgets (Android)** | Pro only; free and guest get none | Start with two: *Today's score ring* and *tick a habit*. Use Android's `AppWidgetProvider` + Glance, reading the local SQLite copy, so widgets work offline. A guest with Pro is impossible (`T3`), so widgets read the signed-in plan from `meta`. |
| **Desktop app with pop-outs** | Pro feature; small floating windows (like the owner's reference image) | Likely a wrapper around `web.habitspen.com` (e.g. Tauri) with always-on-top mini windows for Today or a routine. Needs its own installer, updates and code signing. Payments still happen on Android until web payments exist. |
| **Watch apps** | "Possible" | Wear OS first (shares the Android account). A tile with today's score plus a tick list. Needs the phone app's data layer or direct API calls. |
| **iOS app** | Same prices as Android | Needs Apple's App Store billing (its own products, its own server verification like Prompt `03`), Sign in with Apple rules if third-party logins are ever added, and an iOS version of reminders. Flutter makes the UI mostly reusable. |

## 2. Business & Payments

- **Web payments** *(owner may want later)*: Stripe doesn't support merchants based in Pakistan. A merchant-of-record service such as Paddle or Lemon Squeezy handles tax and payouts, but check its Pakistan payout support first. Prices on the web can match Play's. Pro already belongs to the account, so the apps need no changes.
- **Beta tester reward** *(open)*: decide before the closed test starts. One option is free Lifetime for the 12+ testers who stay the full 14 days; the server command `cli.py grant-pro` (Prompt `02`) already supports it.
- *(suggestion)* **Promo codes:** Google Play promo codes for reviewers and giveaways cost nothing to set up.
- *(suggestion)* **Student or regional discount:** a cheaper yearly offer through a Play offer code, if Pakistan conversion is low.
- *(suggestion)* **Resend email plan:** move off the free plan before marketing. 60 sign-up confirmations a day is the ceiling on launch day.

## 3. Product Suggestions *(suggestion — not decided)*

Roughly in the order users of habit apps ask for them:

1. **Tick from the notification** and **Snooze**, both Android-only. These were promised once and removed as unbuilt (bug-fix `D6`).
2. **Import** from other habit apps (CSV from Loop Habit Tracker and similar) to make switching easy.
3. **Urdu translation** (right-to-left layout) for the Pakistani audience.
4. ~~**Dark mode:**~~ **Promoted to active build (`final-ui-rebuild/`, 11 Dec 2026, `U4`):** Dark (*Graphite*, Free) plus Black (*OLED*, Pro) and Liquid Glass (Pro) are now planned for both web and Android.
5. **Health Connect** (steps, sleep) feeding percentage habits automatically.
6. **Weekly email or notification summary** ("Your week: 82%, best streak 12 days").
7. **Shared or accountability habits** with a friend. A large privacy and design change; only if users ask.

## 4. Maintenance: Dependency Refresh *(owner asked, 7 Dec 2026)*

One focused plan to update every dependency, drop the unneeded ones, and prove nothing broke. This is internal work with nothing to advertise, so the store rule above doesn't apply. *(suggestion)* Timing: after the pricing-and-guest plan and before the Play closed test, so testers get the final versions. Dependabot's monthly PR keeps small updates flowing afterwards.

**Background:** Dependabot PR #5 (3 Dec 2026) was built on the old `ci/self-hosted-runner` branch and conflicts with `main`. Comment `@dependabot recreate` on it, or close it and let this plan take its updates. It held no security fixes.

| Area | Update | Why it matters | Care needed |
|---|---|---|---|
| **Sentry (server error reports)** | `sentry-sdk` 2.75 → 3.x | 2.x stops getting fixes eventually; error reports are how the owner hears about crashes | **Major version with breaking changes.** Follow Sentry's 2→3 migration guide for `backend/app/errortracking.py` (`init` options, `set_tag`, `capture_exception`, request-id scrubbing). Prove that a test error still reaches Sentry and that no personal data is sent (`scripts/test_alerts.py`, `tests/test_monitoring.py`). Raise the floor in `pyproject.toml` to `>=3`. |
| **Server framework** | FastAPI 0.163 → latest; uvicorn, SQLAlchemy, psycopg, Alembic, Pydantic | Bug fixes; FastAPI 0.164 adds request-body size limits (a second guard behind nginx's) | Full backend suite + migration check + `scripts/test_production_stack.py` |
| **Python installer (uv)** | 0.13.9 → latest | Matches CI and the Docker image | Change it everywhere at once: `.github/workflows/ci.yml` `UV_VERSION`, `backend/Dockerfile` (tag **and** digest), `AGENTS.md`, `README.md` |
| **Web app** | Next.js 16.4.6 → latest 16.x, React, TanStack Query, Tailwind, ESLint, Vitest, TypeScript | Next.js security releases are frequent | `pnpm lint && pnpm test && pnpm build` + the 182-check E2E run |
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
| **Nightly deep security & fuzz run** | Schedules the heavier suites that are too slow for every commit — deeper random-input fuzzing (`HABITS_FUZZ_EXAMPLES=200`), `scripts/test_alerts.py`, and periodic `scripts/test_attacks.py` — to run automatically overnight on the self-hosted runner and alert on Discord if anything regresses. | Scheduled cron (nightly / weekly) | Small |

## 6. How to Turn an Item into Work

1. Ask the owner the product questions first, and record the answers in `docs/trackers/decisions-ui-and-product.md`.
2. Write a numbered prompt plan in `docs/plans/<name>/` like [pricing-and-guest/](../plans/pricing-and-guest/README.md).
3. Update the store listing kit (`docs/product/play-store-listing.md`, created in Prompt `08`) and the website **only after** the feature is live.
4. Move the item from this file to the plan's log when it ships.
