# One security script for every server

## Branch, date and status

`chore/server-security-script` (from `main`, `aacbcfa`) · 29 Dec 2026 · laptopB · **Done. Not committed.** No deploy: nothing here goes to the server by itself.

## Owner decisions

`DR2` in the [tracker](../../../trackers/decisions-ui-and-product.md): the same security on each server, SSH keys with a passphrase, no GitHub runners of our own.

## What the app does now

Nothing in the app changed. New is `scripts/server/vps-secure.sh`, which the owner copies to a server and runs there. `check` looks, `apply` repairs, `keys` lists who can log in, `remove-key` removes an old key, `retire-runner` stops a GitHub runner. How to use it: [vps-hardening.md](../../../operations/vps-hardening.md).

It finds the SSH port in use by itself, allows it in the firewall before turning that on, and puts SSH's settings back if they don't take effect. It turns passwords off only when the owner has a key, and removes a key only when another one has already logged in.

## What was checked

| What | Result |
|---|---|
| `scripts/test_vps_secure.py`, new: a neglected Ubuntu 24.04 with systemd, SSH on another port, an attacker at another address | 28 of 28 |
| Workflow and shell linters | clean |

The rehearsal found two faults in the first version, both repaired: `apply` could say that the owner had no key, and the week-long ban for repeat offenders was on but never acted, because it read the journal and not `fail2ban`'s own file.

**Not run:** server, web and Kotlin tests (nothing of theirs changed).

**Not proven:** the script on the real servers; servers where `fail2ban` already bans through `iptables` (the rehearsal's bans go through `nftables`).

## Owner actions

Run the script on each server. The commands are in the report.

## Scope

The servers' own settings only. Deploys, nginx and the app are untouched.

## Follow-up

- The owner has two older audit scripts, a different one on each server. They are to become one; the agent hasn't seen the files yet.
- GitHub's deploy key gets renewed next, and its secrets move into the environment `production`.

## Files changed

`scripts/server/vps-secure.sh`, `scripts/test_vps_secure.py` (both new), `.github/actionlint.yaml` (labels of the old runners removed), `docs/operations/vps-hardening.md`, `docs/operations/pipeline-threat-review-2026-12.md`, `docs/architecture/testing.md`, `docs/architecture/pipeline-gaps-and-tradeoffs.md`, `docs/trackers/decisions-ui-and-product.md`, this log.
