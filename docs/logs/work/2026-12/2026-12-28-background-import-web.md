# Imports in the background: the website (step 2)

## Branch, date and status

`feat/background-import-web` (from `main` at `a7b4000`) · 28 Dec 2026 · laptopA · **Done. Not committed.** Step 2 of the [plan for background imports](../../../plans/background-import/README.md). Step 1 (the server) is live since 28 Dec.

**The next push deploys the server** with a new website. No database change; the API's code and the phone apps don't change. CI jobs that meet it: *Web app checks*, *Web app in a real browser* (13 new checks), *Build and scan the server images*, then *Deploy to the server*.

## Owner decisions

`I2`–`I4` of 27 Dec, now for the website ([tracker](../../../trackers/decisions-ui-and-product.md)). Chosen here, for the owner to object to:
- The button says **Cancel import**, not only *Cancel*, because **Close** stands beside it.
- The import window also tells how the **last import** went (up to 7 days back), for somebody who closed the page meanwhile.

## What the app does now

In **Settings › Data & sync › Import data**:
- After the file is sent, **the page can be closed**. The window shows where the import stands: waiting for its turn, importing, almost done, and at the end *"Imported 14 habits, 3,906 entries, and 303 journal entries."* Opening it again, reloading, or another computer shows the same.
- **Cancel import** works until the rows are being saved. Then nothing has changed.
- With the window closed, a short message appears where the import was started, on whichever page, and the new habits are there.
- **A lost connection can't add an import twice.** The website asks the server first and sends the file again only if it never arrived.
- A second import at the same time is told that one is already running, and is shown that one.
- *Replace all* warns beforehand: *"Changes you make until it's done are replaced too."*
- A change refused in the last seconds of a large import says *"Your import is being saved. Try again in a few seconds."*
- A refused file: the reason, and always *"Nothing changed."*

**Found and fixed on the way:** the warning of *Replace all* and the error messages of this window were meant to be red but had the ordinary text colour, because their colour didn't exist.

## What was checked

- **Website:** code check clean, 634 tests passed (599 + 35), production build made.
- **Browser (Edge, the built website, a throwaway server):** 242 of 242 checks (229 + 13). New: reloading halfway, a second device, Cancel from there, the connection cut after sending (found again, sent once), a second tab, closing and going to Today, a refused file, *Replace all*, all four themes and a phone's width, text size and contrast.
- **The largest file** (15.4 MB: 180 habits, 180,000 check-ins, 3,000 journal entries) in the browser: done after 17 seconds on this PC, all states seen.
- The pictures of all states were looked at.

*Not run:* server, phone and deploy tests (nothing of theirs changed), the image scan, Firefox, Safari, a real phone's browser.

*Not proven:* anything on the live site; the words for a change refused during saving were tested with made-up answers, not during a real large import.

## Owner actions

Run the report's block, then `git push origin main`. **That push deploys the server.** Nothing to install.

## Scope

The import window, what it needs around it, its tests and documents. In `next.config.ts` the forwarding limit for local use rose from 10 to 16 MB: larger imports failed with `pnpm dev`, never on the live site, where nginx sends them straight to the server. No release version.

## Follow-up

- **Step 3** of the plan: Kapp, after `5.0.0`.
- Still open: an outdated comment in `deploy/docker-compose.yml`.

## Files changed

- **Website:** `frontends/browser/src/lib/api.ts`, `src/lib/import-run.ts` (new), `src/components/import-watcher.tsx` (new), `src/components/app-shell.tsx`, `src/components/settings/import-modal.tsx`, `src/app/app.css`, `next.config.ts`
- **Tests:** `src/lib/api.test.ts`, `src/lib/import-run.test.ts` (new), `src/components/settings/import-modal.test.tsx` (new), `e2e/imports.mjs` (new), `e2e/web.mjs`, `scripts/test_web_e2e.py`
- **Documents:** `AGENTS.md`, `frontends/browser/AGENTS.md`, `docs/README.md`, `docs/architecture/testing.md`, `docs/architecture/web-architecture.md`, `docs/plans/README.md`, `docs/plans/background-import/README.md`, `docs/trackers/decisions-ui-and-product.md`, this log
