# nginx refused the switch: ten minutes of 502

## Branch, date and status

`fix/nginx-switch` (from `main`) · 29 Dec 2026 · laptopB · **Done. Not committed.** The next push deploys, and stops unchanged until the deploy scripts are installed on the server (below).

## Owner decisions

None yet. What the pipeline should do about reboots is offered in the report.

## What the app does now

Nothing in the app changed; its deploys did. Run [52457441870](https://github.com/habitspen/habitspen/actions/runs/52457441870) failed at *Verify live deployment*.

**What happened** (times in UTC):

| When | What |
|---|---|
| 05:40 | `nginx-install.sh` put the new files in place. They hold a change of 16 December: another key for the rate limits. `nginx -t` passed, but a **running** nginx refuses such a change and goes on with its old settings. The script still said *"nginx reloaded"* |
| 05:57:37 | The deploy switched nginx to the new version. Refused again, unnoticed. It then stopped the old version, where visitors were still sent |
| 05:57:46 to about 06:08 | Both sites answered 502 |
| 06:07 | The owner restarted the server. nginx started afresh with the new files, and the site was back |

**The reboot didn't cause it, it ended it.**

- **`habits-switch-slot` and `nginx-install.sh`** now look whether nginx really took the settings (it then starts new worker processes). If not, they fail with nginx's own reason and what to do.
- **A deploy tries this before it changes anything,** and stops there. If the switch itself is refused, it is taken back and the old version goes on.

## What was checked

| What | Result |
|---|---|
| This morning's scripts in a local nginx | the same fault: all say it worked, visitors stay on the old version, a restart cures it |
| nginx check, 7 new checks | 77 of 77; with the old scripts 5 of the 7 are red |
| The same, 20 times in a row as on GitHub | 20 of 20 |
| Ubuntu 24.04's own nginx with systemd | switches in about 50 ms; a refusal and a stopped nginx are named |
| Deploy rehearsal from `1eff450` | 118 of 118. New: a refusing nginx stops the deploy, no visitor notices; the power is cut before and just after the switch, and the server comes back by itself with its data; the next deploy works |
| Workflow and shell linters | clean |
| `systemd-inhibit` against `sudo reboot` (Ubuntu 24.04) | **doesn't hold it back** |

**Not run:** server, web and Kotlin tests (nothing of theirs changed).

**Not proven:** the new scripts on the real server. The line under *Owner actions* tries them there, before the push.

## Owner actions

Before the push: copy the five deploy scripts and `deploy-install.sh` to the server, run `sudo bash deploy-install.sh`, then `sudo /usr/local/lib/habits-deploy/habits-switch-slot check && echo OK`. The commands are in the report. `nginx-install.sh` needn't be run: its nginx files didn't change.

## Scope

Deploy scripts, their tests and documents.

## Follow-up

- Protection against reboots during a deploy: chosen and built the same day ([log](2026-12-29-safe-reboot.md)).

## Files changed

`deploy/` (`habits-switch-slot`, `nginx-install.sh`, `remote-deploy.sh`, `README.md`), `scripts/test_nginx.py`, `scripts/test_production_stack.py`, `docs/architecture/` (`testing.md`, `testing-without-chance.md`), `.agents/skills/fixing-ci/references/habitspen.md`, the log of the real phones, this log
