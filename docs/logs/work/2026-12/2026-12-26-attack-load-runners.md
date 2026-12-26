# The attack test brought up to date; the load and attack runners start on 8 CPUs

## Branch, date and status

`test/attack-load-runners` (from `main` at `a6909bc`) · 26 Dec 2026 · laptopB · **Done. Not committed.** It repairs the first, second and last-but-one points of the [rehearsal log](2026-12-26-import-rehearsals.md)'s *Follow-up*.

**The next push does not deploy the server.** Only `scripts/`, `docs/` and the root `AGENTS.md` changed; no CI job runs these three scripts.

## Owner decisions

The task: bring `scripts/test_attacks.py` up to date from the corrected copy, make a section that stops early fail the run, make `test_load.py` and `test_attacks.py` start on 8 CPUs without changing larger PCs, prove both. No server code; a real security problem is reported first. No product decisions.

## What the app does now

The app is as before. The two tools changed:

- **The attack test checks everything again.** One account is turned against another's habits, routines, groups, journals, journal entries, prompts, AI connections and import. The log search reads the server's log under its present name. The public addresses and the account fields match today's server.
- **A part that stops early now fails the run** (exit code 1), is marked *STOPPED* and named on the last line. The other parts still run. Before, it was a line of *info* and the run ended successfully.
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

*Not run:* the full load test (its figures were not measured again); a real PC with 12 or more CPUs; app, web and backend tests (nothing of theirs changed).

*Not proven:* anything on the live server.

## Owner actions

Run the report's block, then `git push origin main` when you like. Nothing to do on the server.

## Scope

Three scripts, the testing guide, the test count in the root `AGENTS.md`, this log. No server, app or website code, no workflow or deploy file.

## Follow-up

- **A finding, even a serious one, still ends the attack test with exit code 0.** Only a stopped part fails it, so the list at the end has to be read.
- **A new route that takes a body is not noticed by itself:** without a line in `section_isolation` it gets an empty request, which proves nothing. A new id in an address is noticed (the part stops).
- The root `AGENTS.md` still calls the attack test about 20 minutes; it took 5.3.

## Files changed

- `scripts/test_attacks.py`, `scripts/launch_stack.py`, `scripts/test_load.py`
- `docs/architecture/testing.md`, this log
- `AGENTS.md` (test count)
