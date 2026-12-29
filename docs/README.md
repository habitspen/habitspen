# Habits Pen Documentation Hub

Structured documentation for the **Habits Pen** monorepo (`habitspen.com`, `web.habitspen.com`, Android app). Every document is kept under ~400 lines and organized by subject so human maintainers and coding agents can load only the context they need.

## Quick Routing for Agents

| Working on… | Read first | Deep-dive docs |
|---|---|---|
| **Any task** | [AGENTS.md](../AGENTS.md), [trackers/decisions-ui-and-product.md](trackers/decisions-ui-and-product.md) | the newest logs in [logs/work/](logs/work/) |
| **Product specs & copy** | [README.md](../README.md) | [product/behaviour.md](product/behaviour.md), [product/accounts-and-limits.md](product/accounts-and-limits.md), [product/privacy-and-retention.md](product/privacy-and-retention.md) |
| **Backend & database** | [backend/AGENTS.md](../backend/AGENTS.md) | [architecture/backend-data-and-sync.md](architecture/backend-data-and-sync.md), [architecture/backend-security-and-ops.md](architecture/backend-security-and-ops.md) |
| **Web app (`Next.js`)** | [frontends/browser/AGENTS.md](../frontends/browser/AGENTS.md) | [architecture/web-architecture.md](architecture/web-architecture.md), [architecture/web-verification-and-gotchas.md](architecture/web-verification-and-gotchas.md) |
| **Android app (Kotlin)** | [frontends/android/AGENTS.md](../frontends/android/AGENTS.md) | [architecture/mobile-architecture.md](architecture/mobile-architecture.md), [architecture/mobile-gotchas.md](architecture/mobile-gotchas.md), [product/play-store-release.md](product/play-store-release.md), [plans/kotlin-android-rebuild/README.md](plans/kotlin-android-rebuild/README.md), [plans/kotlin-android-rebuild/two-laptops.md](plans/kotlin-android-rebuild/two-laptops.md), [stages.md](plans/kotlin-android-rebuild/stages.md), [stage-f.md](plans/kotlin-android-rebuild/stage-f.md), [stage-e.md](plans/kotlin-android-rebuild/stage-e.md), [stage-d.md](plans/kotlin-android-rebuild/stage-d.md), [stage-c.md](plans/kotlin-android-rebuild/stage-c.md), [stage-b.md](plans/kotlin-android-rebuild/stage-b.md), [stage-b-screens.md](plans/kotlin-android-rebuild/stage-b-screens.md), [stage-b-check.md](plans/kotlin-android-rebuild/stage-b-check.md), [stage-a.md](plans/kotlin-android-rebuild/stage-a.md) |
| **Deploy, VPS, nginx, backups** | [deploy/README.md](../deploy/README.md) | [operations/](operations/) (focused runbooks) |
| **Testing, CI & benchmarks** | [AGENTS.md](../AGENTS.md) | [architecture/testing.md](architecture/testing.md) |

---

## Directory Map

### 1. Product Reference (`docs/product/`)
- [behaviour.md](product/behaviour.md) — Habits, scoring, schedules, routines, Today/Habits/Stats/Settings/Auth/landing page behaviour
- [accounts-and-limits.md](product/accounts-and-limits.md) — Account lifecycle, 6-digit reset codes, security emails, rate limits, quotas, server environment variables
- [privacy-and-retention.md](product/privacy-and-retention.md) — Deletion blanking, 90-day offline sync, JSON/CSV exports, privacy-policy retention table
- [play-store-release.md](product/play-store-release.md) — Android upload key, `.aab` releases, profile builds, phone signatures, Play Console steps from internal test to production (14-day closed test)
- [play-store-listing.md](product/play-store-listing.md) — Ready-to-paste Play listing for the free, open-source app (title, descriptions), screenshots & feature graphic, App content and Data safety answers
- [play-closed-test.md](product/play-closed-test.md) — Eleven setup tasks, reviewer instructions, closed-test invitation, two-week plan and feedback record
- [app-overview-for-agents.md](product/app-overview-for-agents.md) — Current app (16 Dec 2026) for redesign agents: every Android screen as rendered, three user personas with screenshots, web/backend/tests summary, and which older docs still describe the private repo's paid plans
- [ui-ux-brief.md](product/ui-ux-brief.md) — Plain-language brief of every feature, screen, flow and state, for designers or design agents (no code)
- [roadmap-after-launch.md](product/roadmap-after-launch.md) — Unbuilt ideas (widgets, desktop pop-outs, watch, iOS) & suggestions; never advertised until shipped

### 2. Technical Architecture (`docs/architecture/`)
- [testing.md](architecture/testing.md) — All test suites, Docker test runners, CI pipeline, locked dependencies, performance & load baselines
- [testing-without-chance.md](architecture/testing-without-chance.md) — Why no check may fail by chance, what guards against it, rules for new tests
- [kotlin-ui-test-timing-findings.md](architecture/kotlin-ui-test-timing-findings.md) — Proven root cause of run `52323918851` (`FollowLinkTest`), other Kotlin UI test races fixed, and future UI test rules
- [pipeline-gaps-and-tradeoffs.md](architecture/pipeline-gaps-and-tradeoffs.md) — Remaining unbuilt CI/CD gaps with plain-language benefit, cost, and priority
- [backend-overview-for-learning.md](architecture/backend-overview-for-learning.md) — The backend explained for a beginner and for an agent that teaches one: parts, language, one request followed end to end, learning order, exercises
- [backend-data-and-sync.md](architecture/backend-data-and-sync.md) — PostgreSQL locking/concurrency, `store.py` rules, sync protocol & app versions, migrations `0001`–`0024`
- [backend-security-and-ops.md](architecture/backend-security-and-ops.md) — Database roles & RLS, accounts/email guard, limits, housekeeping, monitoring & watchdog, pytest suite guide
- [web-architecture.md](architecture/web-architecture.md) — Habits Pen stylesheets, frame, screens, WCAG AA tokens, sign-in check, motion & prefetching
- [web-verification-and-gotchas.md](architecture/web-verification-and-gotchas.md) — Vitest/E2E/design verification and known Next.js/Playwright/React Compiler pitfalls
- [mobile-architecture.md](architecture/mobile-architecture.md) — How the Android app keeps, sends and rings: guest mode, sync, reminders, limits, and where each part is
- [mobile-gotchas.md](architecture/mobile-gotchas.md) — Android traps: channels and sounds, weak-phone simulation, test phones, release builds

### 3. Production Operations (`docs/operations/`)
- [backups-and-restore.md](operations/backups-and-restore.md) — WAL-G continuous encrypted backups, Backblaze B2 setup/limits, PITR & lost-server restore
- [email-and-monitoring.md](operations/email-and-monitoring.md) — Resend SMTP setup/limits, structured logs, Sentry, watchdog alerts, Discord & UptimeRobot
- [git-branches.md](operations/git-branches.md) — For the owner: what the branches in `git branch -a` are, and how to clear them away
- [vps-hardening.md](operations/vps-hardening.md) — Ubuntu VPS host firewall (`ufw`), SSH hardening, `fail2ban`, `sysctl`, swap, and DDoS/Cloudflare notes
- [pipeline-threat-review-2026-12.md](operations/pipeline-threat-review-2026-12.md) — Full workflow, script, Dockerfile, and GitHub Settings threat review (`threats.md`, `zizmor`, `gitleaks`)

### 4. Living Trackers (`docs/trackers/`), Glossary & ADRs
- [decisions-ui-and-product.md](trackers/decisions-ui-and-product.md) — Product & UX decisions made in this repository (from 19 Dec 2026: Today polish & Groups, `G1`–`G27`)
- [../GLOSSARY.md](../GLOSSARY.md) — The project's words (Habit, Routine, Group, Completed section, Edit layout…) and the ones to avoid
- [adr/](adr/) — Architecture decision records (`0001`: Groups are separate from Routines)
- **Not in this repository:** the older decision and problem trackers, the log index, and the runbooks for server setup, nginx and rate limits, and the pre-launch checklist. They stayed in the old private repo when this one was made on 16 Dec 2026. Their decisions still apply unless a newer row replaces them; a label such as *tracker P24* means an entry there.

### 5. Plans & Work Logs (`docs/plans/`, `docs/logs/`)

- [Full check](plans/full-check/README.md) — five stages in which agents test the whole project for leaks, security holes and bugs, in a second copy of it: what to paste, the shared rules, and how findings are written down and later repaired
- [Kotlin Android rebuild](plans/kotlin-android-rebuild/README.md) — the playbook: six stages, the text to paste for each chat, the rules, and where every specification is. Two laptops build it at the same time ([who does what](plans/kotlin-android-rebuild/two-laptops.md)). The first version does only what today's app does and starts fresh, without an upgrade from the Flutter app
- [Imports in the background](plans/background-import/README.md) — plan agreed on 27 Dec 2026, all but Kapp's part built (the server imports in the background; the website shows how it stands and can cancel): a large import no longer looks failed when it worked, and the account stays usable for most of it
- [plans/README.md](plans/README.md) — Active wave `android-smoothness-v4/` (5 prompts, run one at a time) and completed wave `mobile-smoothness/` (3 prompts)
- [logs/work/](logs/work/) — One log per finished piece of work, by month; the required sections are in [AGENTS.md](../AGENTS.md)

---

## Documentation Standards

1. **Keep files under 400 lines.** When a document grows past ~350–400 lines, split it cleanly by subject and link from its index.
2. **Single source of truth.** Put detailed specs in one canonical file and link to it from `README.md` or `AGENTS.md` instead of copying tables or numbers across multiple files.
3. **Update docs with code.** Any change to commands, behaviour, settings, schema, or architecture updates the matching `README.md`, `AGENTS.md`, `docs/`, and living trackers in the same change.
4. **Never lose history.** Mark superseded decisions as **Changed** (never delete them).
