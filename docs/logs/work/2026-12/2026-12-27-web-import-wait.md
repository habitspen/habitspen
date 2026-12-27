# The website waits for an import to finish

## Branch, date and status

`fix/web-import-wait` (from `main` at `48e8712`) · 27 Dec 2026 · laptopB · **Done. Not committed.** Step 0 of the [plan for background imports](../../../plans/background-import/README.md).

**The next push deploys the server** (`frontends/browser/` changed): the website gets this version. The API's code, the database and the phone apps don't change.

## Owner decisions

- *"I agree with the recommendations"*: `I2`–`I4`, for steps 1 and 2 of the plan.
- *"You can also fix this 20 seconds problem"*: `I5`, this work.

All four are in the [decision tracker](../../../trackers/decisions-ui-and-product.md).

## What the app does now

- **The website waits up to 5 minutes for an import,** sending the file included, instead of 20 seconds. It shows *"Importing…"* until the server answers.
- Before, a larger import ended in *"Can't reach the server. Check your connection."* although the server finished it, and importing again with *Merge* added everything twice.
- Every other request still gives up after 20 seconds.
- Why 5 minutes and not the 65 seconds first planned: the time includes sending the file. 16 MB take about two minutes on a slow connection (1 Mbit/s), and only then does the server's own minute begin.

## What was checked

- **Failing test first:** imports that take 25, 60 and 190 seconds failed on the old code with exactly that message, and succeed now. Two more tests: an ordinary request still ends after 20 seconds, and an import ends after 5 minutes when nothing ever comes back.
- **Website:** code check clean, 599 tests passed (594 + 5), production build made.
- **Browser (Edge, the built website, a throwaway server):** 229 of 229 checks. Beside them a trial with an import held back for 25 seconds: at 21 seconds *"Importing…"* and no error, then the success message; the file was sent once and its habit is there once.

*Not run:* server tests and phone tests (nothing of theirs changed), the image scan, nginx's tests, a really large file over a slow connection, Firefox, Safari or a phone's browser.

*Not proven:* anything on the live site.

## Owner actions

Run the report's block, then `git push origin main`. **That push deploys the server.** Nothing to install.

## Scope

One waiting time in the website and its tests; documents. Two outdated test counts in the root `AGENTS.md` (562 backend, 599 website). No release version. The throwaway database was removed.

## Follow-up

- **An import can still look failed** when the server needs over a minute after receiving the file (nginx then answers *"The server is not answering right now"*), or when the connection is lost. Steps 1 and 2 of the plan solve that.
- **The import window can't be closed while it imports,** now for up to 5 minutes if a connection hangs; reloading the page ends the waiting, not the import. Step 2 changes this.
- Still open: the date test that fails at night on this PC, and an outdated comment in `deploy/docker-compose.yml`.

## Files changed

- `frontends/browser/src/lib/api.ts`, `api.test.ts`
- `AGENTS.md`, `docs/README.md`, `docs/architecture/testing.md`, `web-architecture.md`, `docs/plans/README.md`, `docs/plans/background-import/README.md`, `docs/trackers/decisions-ui-and-product.md`, this log
