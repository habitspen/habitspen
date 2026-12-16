# Persona screenshots and an app overview for redesign agents

## 1. Branch, date and status
16 December 2026, on `main` at `ccf95b6`. Not committed. It stayed on `main`, not a new branch, because another piece of work (backend and web files: retiring unused tables, imports, activity) was being changed in the same working tree at the same time. Switching branches would have carried it along. None of those files were touched here.

## 2. Owner decisions (16 Dec 2026)
- Take pictures of the current app as three kinds of people see it: just after a fresh install, after a couple of weeks, and after at least a year. They are input for a redesign, starting with the welcome screen after a fresh install.
- Write a description of the app's screens and features, plus the web app, server and tests, that the owner can hand to other agents.
- Pictures only for now: no app behaviour changes.

## 3. What the app does now
Nothing changed in the app. New:
- **79 screenshots** of the real Android screens (Pixel 7 size), in `screenshots/personas/` (git-ignored, so they stay on this PC), plus one labelled overview sheet per persona:
  - `1-new-user` (19): welcome, log in, sign up, check your email, empty Today, the Create menu, empty habit and routine editors, empty Tiles / Journal / Stats, guest Settings pages, then the same person a few minutes later with 3 habits.
  - `2-two-weeks` (27): an account 15 days in, with 2 routines, 6 habits, 4 journal entries and short streaks. A tour of every tab, a routine card opened, the month calendar, editors, a habit page, the journal switcher and composer, Stats in 4 parts and 6 Settings pages.
  - `3-one-year` (33): an account 400 days in, with 5 routines, 12 active and 4 archived habits, 3 journals, ~265 entries, a 95-day streak and 2 AI connections. The same tour plus the archived list, a journal search and Today in all 4 themes.
- **`frontends/mobile/tool/persona_screenshots_test.dart`** makes them again in about 40 seconds, with the clock pinned to Wednesday 16 December 2026 so the pictures don't change between runs.
- **`docs/product/app-overview-for-agents.md`:** what the app is, every screen as it looks now (with exact wording), what a new user meets today, the web app, the server, the tests and the rules a redesign must keep. It also warns that several older docs still describe the private version's paid plans, which this repo doesn't have.

## 4. What was checked
- `flutter test tool/persona_screenshots_test.dart`: 5 of 5 passed; all 79 images were looked at on the overview sheets, and the fixed ones were looked at full size.
- `flutter analyze` (whole Android project): no issues.
- The overview's claims were checked against the code: endpoints, MCP tool names, server limits, versions, tab names, editor fields, when notification permission is asked, and that the web app has no guest mode and this repo has no plans or billing.
- Not re-run: the backend, web and Android test suites (no app code changed). The test counts in the overview come from `docs/architecture/testing.md`.

## 5. Owner actions
- None needed. To share the pictures with another agent, point it at `screenshots/personas/` and `docs/product/app-overview-for-agents.md`.

## 6. Scope
Android screens only; the web app is described but not photographed. No app, server or test behaviour changed.

## 7. Follow-up
- Root `AGENTS.md`, `frontends/*/AGENTS.md`, `backend/AGENTS.md` and `docs/product/ui-ux-brief.md` still describe Free/Pro plans, Google Play billing and `plan-limits.json`, which the public repo doesn't have. They need a clean-up pass.
- Web screenshots of the same three personas, if the redesign covers the web too.

## 8. Files changed
- `frontends/mobile/tool/persona_screenshots_test.dart` (new)
- `docs/product/app-overview-for-agents.md` (new)
- `docs/logs/work/2026-12/2026-12-16-persona-screenshots-and-app-overview.md` (new)
- `docs/README.md`, `docs/architecture/testing.md`, `frontends/mobile/AGENTS.md` (one line each, linking the above)
- `screenshots/personas/**` (generated, git-ignored)
