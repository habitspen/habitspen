# One script for every server

## Branch, date and status

Part 1: `chore/server-security-script` (from `main`, `aacbcfa`), merged as `59a4e1b`. Part 2: `chore/one-server-script` (from `main`, `59a4e1b`) · 29 Dec 2026 · laptopB · **Done. Part 2 not committed.** No deploy: nothing here goes to a server by itself.

## Owner decisions

`DR2` in the [tracker](../../../trackers/decisions-ui-and-product.md): the same security on each server, SSH keys with a passphrase, no GitHub runners of our own. The owner's two audit scripts become one.

## What the app does now

Nothing in the app changed. Part 1 brought a script that secures a server. Part 2 joins it with the two scripts that the owner had, a different one on each server, into `scripts/server/vps.sh`. How to use it: [vps-hardening.md](../../../operations/vps-hardening.md).

- It finds out by itself whether it is on Habits Pen's server or on one with other websites, and checks what is there.
- Every fault that `secure` can repair says so.
- **Securing can't lock the owner out:** the SSH port in use is found and allowed first, SSH's settings go back if they don't take effect, passwords go only when there is a key, and a key goes only when another one has logged in.

Better than in the old scripts:

- Old versions of the app are found again. The old script looked for them under the project's former name, so they piled up. Foreign images and the build cache are offered for removal too, always after a question.
- A restart is suggested with `habits-reboot` where that exists.
- Every website with a certificate is checked, not only Habits Pen's: does it answer, is its certificate good, does it give away a secrets file?
- PM2 is updated only after a question, and the script says when that failed.
- A key, `fail2ban`'s longer ban, a GitHub runner and `.env` files that others can read are checked on both servers.

## What was checked

| What | Result |
|---|---|
| `scripts/test_vps.py` (was `test_vps_secure.py`): a neglected Ubuntu 24.04 with systemd, an attacker at another address, a website that gives away its secrets, PM2, both kinds of server | 70 of 70 |
| `shellcheck` on the script, workflow linters | clean |

Faults found on the way and repaired: `secure` could say that the owner had no key; the week-long ban for repeat offenders was on but never acted; after a restart the audit couldn't read SSH's settings.

**Not run:** server, web and Kotlin tests (nothing of theirs changed).

**Not proven:** the script on the real servers. In the rehearsal Docker and PM2 are stand-ins, and the checks of the running Habits Pen app (its health, backups, deploy scripts) come from the old script and ran only without the app.

## Owner actions

Copy the script to each server and run it. The commands are in the report.

## Scope

The servers' own settings only. Deploys, nginx's files and the app are untouched.

## Follow-up

- GitHub's deploy key gets renewed next, and its secrets move into the environment `production`.
- `scripts/lint_pipeline.sh` fails on a laptop while a deleted shell script isn't committed yet. On GitHub this can't happen.

## Files changed

Part 1: `.github/actionlint.yaml` (labels of the old runners removed), `docs/operations/vps-hardening.md`, `docs/operations/pipeline-threat-review-2026-12.md`, `docs/architecture/testing.md`, `docs/architecture/pipeline-gaps-and-tradeoffs.md`, `docs/trackers/decisions-ui-and-product.md`, this log.

Part 2: `scripts/server/vps.sh` (new, replaces `vps-secure.sh`), `scripts/test_vps.py` (replaces `test_vps_secure.py`), `docs/operations/vps-hardening.md`, `docs/architecture/testing.md`, `docs/trackers/decisions-ui-and-product.md`, this log.
