# The attack test brought up to date; the load and attack runners start on 8 CPUs

## Branch, date and status

26 Dec 2026 · laptopB. `test/attack-load-runners` (from `main` at `a6909bc`): **done, committed as `90dfa30`.** `test/attack-fails-on-findings` (from `main` at `90dfa30`): **done, not committed**; it sits in the worktree `.claude/worktrees/attack-findings`, because another session was working in the main folder. It repairs the first, second and last-but-one points of the [rehearsal log](2026-12-26-import-rehearsals.md)'s *Follow-up*.

**The next push does not deploy the server.** Only `scripts/`, `docs/` and the root `AGENTS.md` changed; no CI job runs these three scripts.

## Owner decisions

The task: bring `scripts/test_attacks.py` up to date from the corrected copy, make a section that stops early fail the run, make `test_load.py` and `test_attacks.py` start on 8 CPUs without changing larger PCs, prove both. No server code; a real security problem is reported first. No product decisions.

Then, asked whether a serious finding should fail the attack test as well: **yes** (high and medium).

## What the app does now

The app is as before. The two tools changed:

- **The attack test checks everything again.** One account is turned against another's habits, routines, groups, journals, journal entries, prompts, AI connections and import. The log search reads the server's log under its present name. The public addresses and the account fields match today's server.
- **A part that stops early now fails the run** (exit code 1), is marked *STOPPED* and named on the last line. The other parts still run. Before, it was a line of *info* and the run ended successfully.
- **A serious finding fails the run too** (severity high or medium), with a *FAILED* line saying how many. Low and info findings are only listed.
- **The flood check accepts the server's own *busy* reply.** Without this a slow or busy PC would fail the run although the server did what it is built to do.
- **A log that can't be read stops that part**, instead of counting as holding no secret.
- **Both runners start on a PC with 8 CPUs:** the made-up visitors take cores 2–7. With 12 or more CPUs they take 2–11, as before. Fewer than 3 is refused with a sentence.
- Beyond the corrected copy: account B now also tries to reorder A's groups, move A's habit into A's group, rename A's AI connection (a real one now, before it was a made-up id) and revoke it.

**No security problem found.**

## What was checked

- **Full attack test** (images built from this tree): **122 of 123, exit 0, 5.3 min.** The one is the standing *info* note that nginx's access log keeps query strings.
- **Account B's answers** were read from the saved replies: everything naming A's ids got *not found*, except a journal entry into A's journal (*That journal was deleted*, the same answer as for any journal the account doesn't have) and the import (saved as B's own rows).
- **A part stopping early:** a wrapper in the scratch folder broke three parts on purpose (a route with an unknown id, a renamed log service, an error of a kind the old script didn't catch), with `--only isolation,csrf,logs,errors`. All three were *STOPPED*, the fourth still ran, **exit 1**.
- **Short load test** (`--levels 1 --sign-in-levels 1 --seconds 30`, 1,050 accounts): started and finished, exit 0, 6.4 min, no errors.
- **Core ranges** for 2, 3, 8, 11, 12, 16 and 64 CPUs, with Docker's answer faked.
- **Backend test count:** 549 collected.
- No test containers or network left afterwards.
- **Second branch, exit codes** (the server copy left out, one planted finding at a time): ok, info and low end with 0; medium, high and a stopped part with 1.
- **Second branch, full attack test, first run:** **121 of 123, exit 1**, 10.5 min, with another session working on the PC. In the flood of 150 requests, 4 were answered `503` *The server is busy* (with a retry time) after about 1.3 s: the server's designed answer, which the check counted as breaking. It now accepts exactly that reply; a `500`, a `502` or a `503` without the server's words and retry time still fails (checked against the 4 saved replies and near misses).
- **Second branch, full attack test, second run:** **122 of 123, exit 0**, 8.5 min; no busy reply that time.

*Not run:* the full load test (its figures were not measured again); a real PC with 12 or more CPUs; app, web and backend tests (nothing of theirs changed).

*Not proven:* anything on the live server.

## Owner actions

Run the report's block, then `git push origin main` when you like. It commits in the worktree, merges into `main` there and removes the worktree. Nothing to do on the server.

## Scope

Three scripts, the testing guide, the test count in the root `AGENTS.md`, this log. No server, app or website code, no workflow or deploy file.

## Follow-up

- **Three of the serious checks time a reply** (under 0.5 s, 2 s and 4 s), so a busy PC can now fail the run by itself: run it again with the PC idle.
- **A new route that takes a body is not noticed by itself:** without a line in `section_isolation` it gets an empty request, which proves nothing. A new id in an address is noticed (the part stops).
- The root `AGENTS.md` still calls the attack test about 20 minutes; it took 5 to 11 minutes here.

## Files changed

- `scripts/test_attacks.py`, `scripts/launch_stack.py`, `scripts/test_load.py`
- `docs/architecture/testing.md`, this log
- `AGENTS.md` (test count)
