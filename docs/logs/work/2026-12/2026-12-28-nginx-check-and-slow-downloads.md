# The nginx check that came too early, and downloads that crawl

## Branch, date and status

`fix/nginx-switch-race` (from `main` at `e070de6`) · 28 Dec 2026 · laptopA · **Done. Not committed.** Began with two red runs, both stopped by *Build and scan the server images*: `52228065125` (the merge of [yesterday's work](2026-12-28-pipeline-without-chance.md)) and `52230705046` (laptopB's `feat/kotlin-f3-a01`). Every other job was green in both, so laptopB's work is fine.

**The next push deploys the server:** nothing for it changed on this branch, but the server's fixed reading order and the website's import window still wait since the two red runs, and `ci.yml` counts as a change for the server. No database change.

## Owner decisions

None new. `O4` ("nothing should fail by chance") is what this carries on. Open, asked in the report: whether the deploy script on the server gets the repair under *Follow-up*.

## What the app does now

Nothing changed for people. The pipeline:

**Why both runs were red.** Yesterday the nginx check became part of the pipeline, after passing on this PC only. It switches nginx to the other version of the site and back, then asks for a page at once. `nginx -s reload` returns before the change: for about a tenth of a second nginx's old processes still answer, here with a version that doesn't run in this test (`502`, six times). On the PC every connection takes a detour through Windows, slow enough to hide it. GitHub's computers have no such detour, so there it failed both times. The site itself was never in danger: on the server both versions run during a switch.

**Repaired at its cause:**

- The check waits until nginx's old processes are gone, after every change.
- It is stricter than before (64 checks instead of 58): visitors now keep coming during both switches, with both versions running as in a deploy, and none may see an error.
- It also no longer reads nginx's log a moment too early, starts the API only once the database is up, and stops with a clear message when something never answers.

**A second way to fail by chance, seen in laptopB's run before it struck:** one job got Flutter's 1.5 GB at a fortieth of the usual speed, 13½ minutes instead of 25 seconds. A bit slower, or a connection that stops for good, and the job's time would have run out. Yesterday's repair only covered downloads that are *refused*. Now every download our own steps start has a time limit, a longer one with each try, and is tried again (Gradle's and GitHub's own steps already did both). Flutter's drops a slow connection and goes on where it stopped, and its file is checked against Flutter's published checksum, which didn't happen before. A silent checkout is given up after five minutes. The jobs' own limits leave room for downloads that take forty times as long.

**So that it doesn't happen again:** `scripts/test_like_github.py` runs a check many times in a row on a computer like GitHub's. A check with Docker or the network has to pass there twenty times before it joins the pipeline ([rule 7](../../../architecture/testing-without-chance.md#rules-for-new-tests)). On Sundays GitHub itself runs the nginx check 20 times and all server tests 10 times.

## What was checked

| What | Result |
|---|---|
| The old nginx check on a computer like GitHub's | red 5 times out of 5, with GitHub's `502` |
| The new one there, 20 times in a row | 20 of 20, 64 of 64 checks each |
| The new one there with one processor | 5 of 5 |
| The new one on this PC | 64 of 64 |
| `scripts/test_downloads.py` (a site that refuses, hangs, crawls, hangs up, is down, or sends another file) | 20 of 20, 13 checks each, five runs at a time |
| `scripts/install_flutter.sh` with the real Flutter, on Ubuntu 24.04 | this line is slower than the limit, so it was dropped and resumed 23 times: 1.5 GB in 9 minutes, the right checksum, and Flutter 3.50.4 starts |
| Web build with a font site that never answers, on Linux and on this PC | given up at the limit (25 s for the trial), the next try built the site; nothing of the first one stays behind |
| All server tests twice in a row on the pipeline's database in memory (Sundays: ten times) | 2 of 2, 643 tests each; nothing piles up (112 MB of 2 GB after either run) |
| git's limit: a silent server, and a slow one that only says "still here" | given up; waited for |
| `scripts/run_many_times.sh` with one bad run in five | red, and shows what that run said |
| Version 4.1.0 of the phone app against this server (its download helper changed) | 15 of 15 |
| `scripts/test_deploy_gate.py`; workflows and shell scripts (`scripts/lint_pipeline.sh`) | clean |

**The steps GitHub has not reached since yesterday,** taken word for word out of `ci.yml` and run against made-up counterparts:

| Step | Result |
|---|---|
| Getting the scanner ready in the background, then scanning | the scan waits for the scanner; clean images pass; red for an old image with 35 known faults; red, with the reason, when the scanner could not be downloaded |
| Publishing | waits for a registry that is away for a few seconds; all six names arrive; signs out; a wrong token is red |
| Deploying over SSH | sends the right request, token and compose file; waits for a server that comes 3 seconds late; red, and not repeated, when the deploy fails; red for an unknown server or a missing secret; leaves no key behind |

**Not run:** the rehearsal of a whole deploy (`scripts/test_production_stack.py`): nothing on the server's side changed.

**Not proven:** the new steps themselves on GitHub, and `deep-checks.yml`, which has never run there. Starting *Deep checks* by hand after the push would show both.

## Owner actions

Run the report's block, then `git push origin main`. **That push deploys the server.** Nothing to install.

## Scope

The pipeline and its scripts. No app, no server code, no script on the server.

## Follow-up

- **A small fault of the live server, found on the way:** a deploy stops the old version 3 seconds after the switch (`sleep 3` in `deploy/remote-deploy.sh`). Whoever is still sending something then, such as a large import over a slow line, gets one error. Measured with a slow upload: `502`. Waiting until nginx's old processes are gone would end it. The same script signs in to GitHub's registry only once, so a deploy can still fail there by chance. Both need the owner to install the script on the server.
- Start *Deep checks* by hand once (GitHub, *Actions*, *Deep checks*, *Run workflow*).

## Files changed

- **Workflows:** `.github/workflows/ci.yml`, `deep-checks.yml`, `release-android.yml`
- **Scripts:** `scripts/test_nginx.py`, `retry.sh`, `tool_images.py`, `test_live_sync.py`, `build_web.py`; new: `install_flutter.sh`, `test_downloads.py`, `run_many_times.sh`, `test_like_github.py`
- **Documents:** `AGENTS.md`, `docs/architecture/testing-without-chance.md`, `testing.md`, `docs/product/roadmap-after-launch.md`, `docs/trackers/decisions-ui-and-product.md`, yesterday's log, this log
