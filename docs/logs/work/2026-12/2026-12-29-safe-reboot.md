# A restart that waits for the deploy

## Branch, date and status

`feat/safe-reboot` (from `main`, `8a7016e`) · 29 Dec 2026 · laptopB · **Done. Not committed.** The next push deploys, and stops unchanged until the deploy scripts are installed on the server.

## Owner decisions

`DR1` in the [tracker](../../../trackers/decisions-ui-and-product.md): a command of our own, `sudo habits-reboot`.

## What the app does now

Nothing in the app changed. On the server:

- **`sudo habits-reboot`** waits until a running deploy has ended (at most half an hour), then restarts the server. Ctrl+C calls it off.
- **Meanwhile new deploys are refused** before they change anything. They say that the server is about to restart, and to re-run the job afterwards.
- **It doesn't restart** if nginx's settings have an error, or nginx or Docker don't start with the server: the sites would stay away.
- **Two deploys never run at once** any more, whoever starts them.

`sudo reboot`, Ubuntu's own restarts and Contabo's panel don't wait. A deploy cut off by them does no harm ([earlier log](2026-12-29-nginx-refused-the-switch.md)).

For the owner there is also a short guide to [branches](../../../operations/git-branches.md).

## What was checked

| What | Result |
|---|---|
| `scripts/test_safe_reboot.py`, new: an Ubuntu 24.04 with systemd that really restarts | 13 of 13 |
| Deploy rehearsal from `8a7016e` | 117 of 117 |
| Workflow and shell linters | clean |

**Not run:** server, web and Kotlin tests (nothing of theirs changed).

**Not proven:** the command on the real server.

## Owner actions

Once the pipeline of the last push is green: copy the seven files and run `sudo bash deploy-install.sh` on the server, then push. The commands are in the report.

## Scope

Deploy scripts, a test, documents.

## Follow-up

- Two old pull requests of Dependabot (1 and 2) clash with `main`, fail their tests and still update the removed Flutter app. The owner closes them. GitHub doesn't document whether the same updates are offered again; look on 1 January 2027 whether a new one came.

## Files changed

`deploy/` (`habits-reboot`, `habits-deploy`, `deploy-install.sh`, `README.md`), `scripts/` (`test_safe_reboot.py`, `test_production_stack.py`, `lint_pipeline.sh`), `docs/README.md`, `docs/architecture/testing.md`, `docs/operations/` (`git-branches.md`, `vps-hardening.md`), the tracker, this log
