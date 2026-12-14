# Habits Pen Documentation Hub

Structured documentation for the **Habits Pen** monorepo (`habitspen.com`, `web.habitspen.com`, Android app). Every document is kept under ~400 lines and organized by subject so human maintainers and coding agents can load only the context they need.

## Quick Routing for Agents

| Working on… | Read first | Deep-dive docs |
|---|---|---|
| **Any task** | [AGENTS.md](../AGENTS.md), [trackers/decisions-active.md](trackers/decisions-active.md), [trackers/problems-open.md](trackers/problems-open.md) | [logs/README.md](logs/README.md) |
| **Product specs & copy** | [README.md](../README.md) | [product/behaviour.md](product/behaviour.md), [product/accounts-and-limits.md](product/accounts-and-limits.md), [product/privacy-and-retention.md](product/privacy-and-retention.md) |
| **Backend & database** | [backend/AGENTS.md](../backend/AGENTS.md) | [architecture/backend-data-and-sync.md](architecture/backend-data-and-sync.md), [architecture/backend-security-and-ops.md](architecture/backend-security-and-ops.md) |
| **Web app (`Next.js`)** | [frontends/browser/AGENTS.md](../frontends/browser/AGENTS.md) | [architecture/web-architecture.md](architecture/web-architecture.md), [architecture/web-verification-and-gotchas.md](architecture/web-verification-and-gotchas.md) |
| **Android app (`Flutter`)** | [frontends/mobile/AGENTS.md](../frontends/mobile/AGENTS.md) | [architecture/mobile-architecture.md](architecture/mobile-architecture.md), [architecture/mobile-gotchas.md](architecture/mobile-gotchas.md), [product/play-store-release.md](product/play-store-release.md) |
| **Deploy, VPS, nginx, backups** | [deploy/README.md](../deploy/README.md) | [operations/](operations/) (6 focused runbooks) |
| **Google Play purchases (server)** | [backend/AGENTS.md](../backend/AGENTS.md) | [operations/google-play-billing.md](operations/google-play-billing.md) |
| **Testing, CI & benchmarks** | [AGENTS.md](../AGENTS.md) | [architecture/testing.md](architecture/testing.md) |

---

## Directory Map

### 1. Product Reference (`docs/product/`)
- [behaviour.md](product/behaviour.md) — Habits, scoring, schedules, routines, Today/Habits/Stats/Settings/Auth/landing page behaviour
- [accounts-and-limits.md](product/accounts-and-limits.md) — Account lifecycle, 6-digit reset codes, security emails, rate limits, quotas, server environment variables
- [privacy-and-retention.md](product/privacy-and-retention.md) — Deletion blanking, 90-day offline sync, JSON/CSV exports, privacy-policy retention table
- [play-store-release.md](product/play-store-release.md) — Android upload key, `.aab` releases, profile builds, Play Console checklist & closed test
- [play-store-listing.md](product/play-store-listing.md) — Ready-to-paste Play listing (title, descriptions), screenshot list, feature graphic brief, Data safety answers & the owner's launch order
- [ui-ux-brief.md](product/ui-ux-brief.md) — Plain-language brief of every feature, screen, flow and state, for designers or design agents (no code)
- [roadmap-after-launch.md](product/roadmap-after-launch.md) — Unbuilt ideas (widgets, desktop pop-outs, watch, iOS, web payments) & suggestions; never advertised until shipped

### 2. Technical Architecture (`docs/architecture/`)
- [testing.md](architecture/testing.md) — All test suites, Docker test runners, CI pipeline, locked dependencies, performance & load baselines
- [backend-data-and-sync.md](architecture/backend-data-and-sync.md) — PostgreSQL locking/concurrency, `store.py` rules, sync protocol & app versions, migrations `0001`–`0019`
- [backend-security-and-ops.md](architecture/backend-security-and-ops.md) — Database roles & RLS, accounts/email guard, limits, housekeeping, monitoring & watchdog, pytest suite guide
- [web-architecture.md](architecture/web-architecture.md) — Habits Pen stylesheets, frame, screens, WCAG AA tokens, sign-in check, motion & prefetching
- [web-verification-and-gotchas.md](architecture/web-verification-and-gotchas.md) — Vitest/E2E/design verification and known Next.js/Playwright/React Compiler pitfalls
- [mobile-architecture.md](architecture/mobile-architecture.md) — Flutter Habits Pen UI, routine reminders/WAVs/channels, auth screens, SQLite v1–v7, guest mode, Play Billing & sync
- [mobile-gotchas.md](architecture/mobile-gotchas.md) — Flutter test/clock rules, UI pitfalls, accessibility exceptions, release builds, `pubspec.lock`

### 3. Production Operations (`docs/operations/`)
- [pre-launch-checklist.md](operations/pre-launch-checklist.md) — Ordered 9-item manual launch checklist, key rotation, Play Store data safety answers
- [server-setup-and-migrations.md](operations/server-setup-and-migrations.md) — New VPS setup (steps 1–8), SQLite→PostgreSQL move, DB roles & switch-over
- [backups-and-restore.md](operations/backups-and-restore.md) — WAL-G continuous encrypted backups, Backblaze B2 setup/limits, PITR & lost-server restore
- [email-and-monitoring.md](operations/email-and-monitoring.md) — Resend SMTP setup/limits, structured logs, Sentry, watchdog alerts, Discord & UptimeRobot
- [security-nginx-and-limits.md](operations/security-nginx-and-limits.md) — Measured traffic, nginx/API rate limits, 2 workers, forced-command deploy key, nginx headers
- [google-play-billing.md](operations/google-play-billing.md) — Google Play purchases on the server: Google Cloud service account, Pub/Sub notifications, products & prices, `.env` settings, licence testers, troubleshooting

### 4. Living Trackers (`docs/trackers/`)
- [README.md](trackers/README.md) — Rules for maintaining decisions and problem trackers
- [decisions-active.md](trackers/decisions-active.md) — Pre-launch second-look items and all currently active owner decisions (incl. bug-fix D1–D7)
- [decisions-history.md](trackers/decisions-history.md) — Superseded/changed decisions and all declined options
- [problems-open.md](trackers/problems-open.md) — Master P1–P49 index, full details of open problems, and known caveats/deferred follow-ups
- [problems-resolved-backend-infra.md](trackers/problems-resolved-backend-infra.md) — Resolved backend, sync, backup, deploy & tooling problems (`P1`–`P21`, `P35`) + 18 Nov doc audit
- [problems-resolved-frontend-qa.md](trackers/problems-resolved-frontend-qa.md) — Resolved web, design, mobile & QA problems (`P27`–`P34`, `P36`, `P38`, `P40`)

### 5. Plans & Work Logs (`docs/plans/`, `docs/logs/`)
- [plans/README.md](plans/README.md) — Completed prompt waves (`pricing-and-guest/`, `journal-and-mcp/`, `bug-fixes/`, `frontend-redesign/`, `backend-hardening/`, `2026-11-17-backend-review.md`)
- [logs/README.md](logs/README.md) — Log conventions and full categorized index of all prompt & standalone work logs

---

## Documentation Standards

1. **Keep files under 400 lines.** When a document grows past ~350–400 lines, split it cleanly by subject and link from its index.
2. **Single source of truth.** Put detailed specs in one canonical file and link to it from `README.md` or `AGENTS.md` instead of copying tables or numbers across multiple files.
3. **Update docs with code.** Any change to commands, behaviour, settings, schema, or architecture updates the matching `README.md`, `AGENTS.md`, `docs/`, and living trackers in the same change.
4. **Never lose history.** Mark superseded decisions as **Changed** (never delete them) and move resolved problems to the resolved archive rather than deleting them.
