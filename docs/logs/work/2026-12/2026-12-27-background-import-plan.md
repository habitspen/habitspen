# Plan for imports in the background

## Branch, date and status

`docs/background-import-plan` (from `main` at `92c6523`) · 27 Dec 2026 · laptopB · **Done: the plan is written. Not committed. Nothing of it is built.** It follows [2026-12-26-import-blocks-statistics.md](2026-12-26-import-blocks-statistics.md).

**The next push deploys nothing:** only `docs/` changed.

## Owner decisions

The owner asked for the plan (*"Write the plan"*). Its three questions (`I2`–`I4`, [§3](../../../plans/background-import/README.md#3-what-the-owner-decides)) are open; they go into the decision tracker once answered.

## What the app does now

Nothing changed. The plan: [plans/background-import/README.md](../../../plans/background-import/README.md).

**Found while planning:** the website stops waiting for an import after 20 seconds, not a minute as the last log said, and then says *"Can't reach the server"* while the server finishes. Pressing **Import** again with *Merge* then adds everything twice. The last log has a correction.

## What was checked

- **How long the account would stay locked,** on throwaway databases on this PC, three runs with a 15.8 MB file: today 27–32 s (*Merge*) and 38–40 s (*Replace all*); planned about 10 s and about 20 s. All numbers and their limits: [plan §4](../../../plans/background-import/README.md#4-what-was-measured).
- Read, not run: how the website, Fapp and Kapp wait for an import, nginx's limits for it, and how a deploy stops the old version.
- Links and length of the changed documents.

*Not run:* any test suite, because no code changed. The website's 20 seconds were read in its code, not tried in a browser.

*Not proven:* that every rule of an import can be checked outside the account's lock (step 1 has to show it), and the speed of the live server.

## Owner actions

Answer `I2`–`I4` (*"as recommended"* is enough) and say which step comes first. Then run the report's block.

## Scope

Documents only. No code, table, setting, workflow or deploy file. No release version. The throwaway databases were removed.

## Follow-up

- **Step 0 of the plan** (the website waits 65 seconds) is small and helps without the rest.
- Still open from the last log: the date test that fails at night on this PC, and the two outdated lines in the root `AGENTS.md` and `deploy/docker-compose.yml`.

## Files changed

- `docs/plans/background-import/README.md` (new), `docs/plans/README.md`, `docs/README.md`
- `docs/logs/work/2026-12/2026-12-26-import-blocks-statistics.md` (correction), this log (new)
