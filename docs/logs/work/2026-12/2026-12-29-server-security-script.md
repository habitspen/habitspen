# One script for every server

## Branch, date and status

Part 1: `chore/server-security-script` (from `main`, `aacbcfa`), merged as `59a4e1b`. Part 2: `chore/one-server-script` (from `main`, `59a4e1b`), merged as `83d5594`. Part 3: `fix/server-key-removal` (from `main`, `83d5594`) · 29 and 30 Dec 2026 · laptopB · **Done. Part 3 not committed.** No deploy: nothing here goes to a server by itself.

## Owner decisions

`DR2` in the [tracker](../../../trackers/decisions-ui-and-product.md): the same security on each server, SSH keys with a passphrase, no GitHub runners of our own. The owner's two audit scripts become one.

## What the app does now

Nothing in the app changed. Part 1 brought a script that secures a server. Part 2 joins it with the two scripts that the owner had, a different one on each server, into `scripts/server/vps.sh`. How to use it: [vps-hardening.md](../../../operations/vps-hardening.md).

- It finds out by itself whether it is on Habits Pen's server or on one with other websites, and checks what is there.
- Every fault that `secure` can repair says so.
- **Securing can't lock the owner out:** the SSH port in use is found and allowed first, SSH's settings go back if they don't take effect, passwords go only while the owner is logged in with a key, and a key goes only while the owner is logged in with another one (part 3).

Better than in the old scripts:

- Old versions of the app are found again. The old script looked for them under the project's former name, so they piled up. Foreign images and the build cache are offered for removal too, always after a question.
- A restart is suggested with `habits-reboot` where that exists.
- Every website with a certificate is checked, not only Habits Pen's: does it answer, is its certificate good, does it give away a secrets file?
- PM2 is updated only after a question, and the script says when that failed.
- A key, `fail2ban`'s longer ban, a GitHub runner and `.env` files that others can read are checked on both servers.

## What was checked

| What | Result |
|---|---|
| `scripts/test_vps.py` (was `test_vps_secure.py`): a neglected Ubuntu 24.04 with systemd, an attacker at another address, a website that gives away its secrets, PM2, both kinds of server | 75 of 75 |
| `shellcheck` on the script, workflow linters | clean |

Faults found on the way and repaired: `secure` could say that the owner had no key; the week-long ban for repeat offenders was on but never acted; after a restart the audit couldn't read SSH's settings.

**Part 3, found by the owner's first use:** `remove-key` was content when any other key had logged in within 30 days. That can be the key of a pipeline, which the owner can't log in with. It now asks which key the running login uses, and `secure` asks the same before it turns passwords off. Names of keys whose line came from Windows were garbled in the list; repaired too.

`retire-runner` ended every program with the runner's user number, also one inside a container that happens to have the same number. It now leaves containers alone. (On the owner's second server a container restarted at about that time; that this was the cause is likely, not proven.)

The first real audit gave 34 warnings, many of them the same. Each website is now named once, and what holds for all of them takes one line. A certificate that no site uses any more is said to be just that.

**Not run:** server, web and Kotlin tests (nothing of theirs changed).

**Not proven:** the whole script on the real servers: so far the owner ran `keys`, `remove-key`, `retire-runner`, `secure` and `audit` on the second one, before part 3. In the rehearsal Docker and PM2 are stand-ins, and the checks of the running Habits Pen app (its health, backups, deploy scripts) come from the old script and ran only without the app.

## Owner actions

Copy the script to each server and run it. The commands are in the report.

## Scope

The servers' own settings only. Deploys, nginx's files and the app are untouched.

## Follow-up

- GitHub's deploy key gets renewed next, and its secrets move into the environment `production`.
- `scripts/lint_pipeline.sh` fails on a laptop while a deleted shell script isn't committed yet. On GitHub this can't happen.

## Files changed

Part 1: `.github/actionlint.yaml` (labels of the old runners removed), `docs/operations/vps-hardening.md`, `docs/operations/pipeline-threat-review-2026-12.md`, `docs/architecture/testing.md`, `docs/architecture/pipeline-gaps-and-tradeoffs.md`, `docs/trackers/decisions-ui-and-product.md`, this log.

Part 3: `scripts/server/vps.sh`, `scripts/test_vps.py`, `docs/operations/vps-hardening.md`, `docs/architecture/testing.md`, this log.

Part 2: `scripts/server/vps.sh` (new, replaces `vps-secure.sh`), `scripts/test_vps.py` (replaces `test_vps_secure.py`), `docs/operations/vps-hardening.md`, `docs/architecture/testing.md`, `docs/trackers/decisions-ui-and-product.md`, this log.
