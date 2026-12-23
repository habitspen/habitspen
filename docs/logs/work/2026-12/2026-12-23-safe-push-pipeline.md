# Safe Pushes: Older Phone Apps Checked, Server Deployed Only When Needed

## 1. Branch, date and status
Branch: `ci/safe-push` (from local `main` at `e02e1f9`), 23 December 2026. Status: **Complete locally**, uncommitted. The workflow has not run on GitHub yet.

## 2. Owner decisions (23 Dec 2026)
- *"Lets fix the pipeline and ensure that pushing the code does some basic checks but does not break the production server or the flutter frontend."* Recorded as `O1`–`O3` in the [decisions tracker](../../../trackers/decisions-ui-and-product.md).

## 3. What the app does now
Nothing changes in the apps or the server. The pipeline changes:
- **All checks still run** on every push.
- **New: older phone apps.** The 4.0.0 and 4.1.0 apps run their own sync tests against the new server. A failure stops the deploy.
- **The server is deployed only when it has something new** (server, web, deploy files or the workflow) since the last successful deploy. Pushes with only docs or Android work leave it alone.
- **Re-running an old run** fails instead of putting the old version back.
- **After a deploy**, the sign-in page and the website are checked too, not only the API.
- **Run workflow** (GitHub > Actions > CI/CD) deploys by hand.

What already protected the server, unchanged: a version that doesn't start is never switched in; a failed migration or deploy goes back to the running version.

## 4. What was checked
- On this PC, for the code the next push ships: server tests **540 passed**, migration check clean, web lint and **488** tests, browser tests (production build) with no failures, `flutter analyze` clean and **601** tests, live sync **15 passed**.
- Older apps against this server: 4.0.0+19 passed, 4.1.0+42 **15 passed**. With `HABITS_MIN_ANDROID_VERSION=4.1.0` the 4.0.0 run **failed**, so the check does catch a lock-out.
- Deploy gate: **6 tests**; against the real GitHub deployment history it deploys the current `main`, and refuses a commit older than the deployed one.
- `actionlint` on `ci.yml`: clean.

**Not run:** the Kotlin checks, the image build and CVE scan, the nginx, flood and alert runners (nothing they test changed). **Not proven:** the new jobs on GitHub's runners (first proof is the next push). The *Kotlin app checks* job has never run on GitHub; it doesn't stop a deploy. The website check was not run from GitHub.

## 5. Owner actions
From the repository root, one at a time:

```powershell
git add -A
git commit -m "ci: test old phone apps and deploy only server changes"
git switch main
git merge --no-edit ci/safe-push
git branch -d ci/safe-push
```

Then push when ready. That push also carries the earlier unpushed commits, including the 22 Dec server change (old scores are never rewritten), so it deploys.

## 6. Scope
CI workflow, two new scripts, one option on the live sync runner, documentation. No app, server, deploy-script or scoring change; no reinstall on the server; no new app version.

## 7. Follow-up
- `release-android.yml` (runs only for `v*` tags, none exist) would fail: release builds need the upload key, which GitHub doesn't have. It also uses older action versions.
- The production deploy rehearsal still can't run in this repository, so a change to `deploy/` or a migration isn't rehearsed before it reaches the server.
- Nothing checks that the previous server version works on the new database tables during the switch.
- Nothing stops a push to `main` whose checks then fail; it just isn't deployed.

## 8. Files changed
`.github/workflows/ci.yml`, `scripts/deploy_gate.py` (new), `scripts/test_deploy_gate.py` (new), `scripts/test_live_sync.py`, `AGENTS.md`, `backend/AGENTS.md`, `deploy/README.md`, `docs/architecture/testing.md`, `docs/trackers/decisions-ui-and-product.md`, this log.
