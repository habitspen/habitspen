# A plan for testing the whole application

## Branch, date and status

`docs/full-check-plan` (from `main` at `5b571a5`) · 29 Dec 2026 · laptopB · **The plan is finished, no stage has run yet. Not committed.**

## Owner decisions

`V1`–`V4` in the [tracker](../../../trackers/decisions-ui-and-product.md): five stages by Astra and Gemini Neon beside the owner's own work, faults are proven and not repaired, everything goes into MD files, and those files stay off GitHub.

## What the app does now

Nothing in the server, the website or the Android app changed. New is [the plan](../../../plans/full-check/README.md):

- **Five stages:** the server and its database; the website; the Android app; the VPS with deploys, backups and GitHub; everything together. Each has six or seven steps, and each step says when it is done.
- **One line to paste per stage.** A new chat with either model goes on where the last one stopped.
- **A second copy of the project** for the agents, with a database of its own, so that they and the owner don't disturb each other. `check.py` makes it, lets only one heavy test run at a time, ends what an agent leaves running, and at the end brings the results over and removes the copy.
- **`server-look.sh`,** which the owner runs once on the server for Stage 4. It only looks, and hides addresses and anything that looks like a secret.
- **What the agents write** (a file of findings and a report for each stage, and one result for the owner) lies in `full-check.local/`, which git ignores.

## What was checked

In throwaway copies on this laptop, through `check.py`, the way the agents will do it:

| What | Result |
|---|---|
| Stage 1's start line: all server tests, migrations | 643 pass (6 min), none is missing |
| Stage 2's: lint, unit tests, build | 634 pass, builds (3 min) |
| Stage 3's: `gradlew check` | passes (17 min: the laptop had little memory left) |
| Stage 4's scans: workflows and scripts; secrets in all 127 commits | no findings |
| The website with a server behind it: started, an account filled, an email sent, the AI address asked, ended | works, nothing left running. The phone's way in answers; the AI address answers only on the backend's port, as Stage 5 now says |
| The emulator: a new phone, the app installed, logged in to a server on this laptop, PIN and finger, ended | works: ready after 100 s, can't look up names but reaches this laptop, log-in and two syncs arrived at the local server, PIN and finger commands work, nothing left running |
| The copy of the production server | up in 4 min, gone afterwards |
| `check.py`: taking turns, handing on a failure, ending what was left running, killed in the middle, `prepare` and `finish` with a file in use and with changes that don't belong there | as the plan says: nothing left running, nothing lost |
| `server-look.sh` in the copy of the production server | Docker, the app's folder, checksums and the database's rules are filled, no secret shown; the part on nginx stays empty there, because nginx runs in a container |
| Links, headings, file names and line counts of the plan | fine |

**A mistake, and what the plan learned from it:** during the first try of the emulator the test app asked the **live** server whether sign-up is open, and sent it one log-in with a made-up address (29 Dec 2026, 07:31 laptop time). The server refused the log-in, so no account was opened or created; at most it counted one failed try. The Android app points to the live server until it is given another one. So the plan's emulator can't look up names any more, and one line checks that before the app is opened.

**Not run:** the five stages themselves; `server-look.sh` on the real server; the whole browser suite and the flood, attack and load tests through `check.py`; a real phone.

**Not proven:** that Astra and Gemini keep to the rules; how long a stage takes; how several agents and the owner's own programs share this laptop's memory. It once went down to 0.3 GB, which is why heavy tests run one at a time.

## Owner actions

1. Run the report's block. The push changes nothing on the server: only documents and two scripts that no deploy uses.
2. Then follow [section 1 of the plan](../../../plans/full-check/README.md#1-for-the-owner-how-to-run-it).

## Scope

Documents, two helper scripts for the plan, one line in `.gitignore`.

## Follow-up

- Start notes for the agents lie in `full-check.local/` on laptopB, not here: this repository is public.
- After Stage 5, mark the plan as done in [the list of plans](../../../plans/README.md) and `V1` in the tracker.

## Files changed

- **New:** `docs/plans/full-check/` (`README.md`, `stage-1-server.md`, `stage-2-website.md`, `stage-3-android.md`, `stage-4-vps.md`, `stage-5-everything.md`, `check.py`, `server-look.sh`), this log
- **Changed:** `.gitignore`, `docs/README.md`, `docs/plans/README.md`, `docs/trackers/decisions-ui-and-product.md`
