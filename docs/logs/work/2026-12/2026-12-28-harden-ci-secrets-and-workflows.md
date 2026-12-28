# Harden CI: workflow threat review, zizmor and gitleaks (Part 2)

## Branch, date and status

`ci/security-review-and-scanners` (from `main` at `314ce62`) · 28 Dec 2026 · **Done. Not committed.** Part 2 of the red-pipeline repair and hardening plan (Part 1 merged in `314ce62` and deployed).

**Pipeline & deploy impact:** `.github/workflows/ci.yml`, `.github/workflows/deep-checks.yml`, `.github/workflows/release-android.yml`, `scripts/images/Dockerfile`, `scripts/lint_pipeline.sh`, `scripts/scan_secrets.sh`, and `.gitleaks.toml` change. Affected CI jobs: `lint` (renamed *Workflows, scripts and secrets*, now checks `actionlint`, `zizmor`, `shellcheck`, `gitleaks` on files + full git history, and `test_downloads.py`), plus minor concurrency/comment updates in `ci.yml`, `deep-checks.yml`, and `release-android.yml`. Any finding from `zizmor` or `gitleaks` turns `lint` red and blocks `images` and `deploy`. Because `.github/workflows/ci.yml` changed, **the next push to `main` will rebuild and redeploy the server images** (no server code, web code, database table, or root-owned deploy script changed).

## Owner decisions

Follows `O4` (nothing in the pipeline may fail by chance; every Docker/network check passes 20× via `scripts/test_like_github.py` before joining CI) and `O5` (`fixing-ci` skill & threat review) in [decisions-ui-and-product.md](../../../trackers/decisions-ui-and-product.md#pipeline-23-december-2026). Per the owner's request, all findings from this session are documented in separate markdown files.

## What the app does now

The Android app, website, and production server behave identically to before (zero app or backend code changes).

**What the pipeline catches now that it missed before:**
- **Workflow security holes (`zizmor v1.33.1`, pinned by digest):** Runs offline inside `scripts/lint_pipeline.sh` on `.github/` (all workflows and `dependabot.yml`). Catches unpinned actions, missing `persist-credentials: false`, script injection, dangerous triggers, excessive permissions, and cache/artifact pitfalls that `actionlint` alone allows.
- **Leaked secrets (`gitleaks v8.30.1`, pinned by digest):** Runs inside `scripts/scan_secrets.sh` on both tracked/non-ignored working-tree files and the full git commit history (`fetch-depth: 0` in `ci.yml`'s `lint` job). Always runs with `--verbose --redact` so the log names the exact file, line, and rule while redacting the secret value, and never touches git-ignored local files (`key.properties`, `test-accounts.local.md`, `backend/.env`). `.gitleaks.toml` allowlists only five exact, anchored synthetic test markers / Android Keystore algorithm constants verified during the history audit.

**Separate findings documents created for this session:**
- [pipeline-threat-review-2026-12.md](../../../operations/pipeline-threat-review-2026-12.md) — Complete workflow, script, Dockerfile, and live GitHub Settings threat review (1 complete attack path found in GitHub Settings: `DEPLOY_*` secrets are repository-wide and the `production` environment has no branch restriction; 0 workflow code vulnerabilities).
- [pipeline-gaps-and-tradeoffs.md](../../../architecture/pipeline-gaps-and-tradeoffs.md) — Remaining unbuilt CI/CD gaps with plain-language benefit, cost, and priority.
- [kotlin-ui-test-timing-findings.md](../../../architecture/kotlin-ui-test-timing-findings.md) — Part 1 Kotlin CI timing investigation, proven root cause, additional races fixed, and future UI test rules.

## What was checked

| What | Result |
|---|---|
| Manual audit of all 3 workflows, `dependabot.yml`, `scripts/`, `deploy/` gate, Dockerfiles, and live GitHub settings (`gh api`) against `threats.md` | 1 complete attack path found in GitHub Settings (`DEPLOY_*` at repo scope + `production` environment `deployment_branch_policy: null`); 0 workflow code exploits |
| `zizmor v1.33.1` (`--offline` and `--offline --pedantic`) on `.github/` | 0 findings in default and pedantic modes after adding permission comments in `ci.yml` and `concurrency:` in `deep-checks.yml` & `release-android.yml` |
| `gitleaks v8.30.1` across all git-tracked files (27.96 MB) and full 125-commit history (34.80 MB) | 0 real secrets leaked; 6 synthetic test/algorithm strings verified benign and pinned as 5 exact anchored regexes in `.gitleaks.toml` |
| Prove `zizmor` red then green: planted `actions/checkout@v4` (no `persist-credentials: false`) in `release-android.yml` | `actionlint` passed (missed it); `zizmor` failed (`LINT_EXIT=1`) with `error[unpinned-uses]` and `warning[artipacked]`; restored → green (`LINT_EXIT=0`) |
| Prove `gitleaks` red then green: planted a made-up `ghp_...` string in temporary untracked `scripts/_fake_secret_probe.txt` | `gitleaks` failed (`SECRETS_EXIT=1`), printed file/line/rule (`github-pat`) with `Secret: REDACTED` and clear remediation text; deleted → green (`SECRETS_EXIT=0`) |
| `scripts/test_like_github.py --times 20 -- bash -c "bash scripts/lint_pipeline.sh && bash scripts/scan_secrets.sh"` (4-CPU Linux DinD container) | **20 of 20 consecutive passes** (51 s run 1 with image pulls; 10–12 s on runs 2–20). Caught and fixed an `actionlint` no-`.git` invocation issue in `lint_pipeline.sh` on the first try |
| Final `bash scripts/lint_pipeline.sh && bash scripts/scan_secrets.sh` on the real git repo (after writing all markdown docs) | Clean (`actionlint` + `zizmor` + `shellcheck` on 15 scripts + `gitleaks` dir & 125-commit git history) |
| Markdown line-count check on all created/edited docs | All well under 400 lines |

**Not run:**
- Backend pytest, web tests, Kotlin `gradlew check`, live sync, and Docker stack rehearsals: no app, backend, web, or server deploy-script code changed.
- `scripts/test_downloads.py`: unchanged in this branch.

**Not proven:**
- The updated `lint` job (`fetch-depth: 0` + `zizmor` + `gitleaks` full git history) has not yet executed on GitHub Actions `ubuntu-latest` itself (specifically `gitleaks git` under `runner` UID 1001, guarded with `GIT_CONFIG_COUNT=1 safe.directory=/repo`).
- Inside `scripts/test_like_github.py`, `/project` has no `.git` folder, so the 20× Linux DinD proof exercised `gitleaks dir` (working tree) + `actionlint` + `zizmor` + `shellcheck`; `gitleaks git` (history) was verified against the real 125-commit repo on Windows Docker Desktop.

## Owner actions

1. **Close Threat Finding 1 in GitHub Settings** (cannot be changed by an agent):
   - Go to **Settings → Environments → `production`** → under **Deployment branches and tags**, select **Selected branches and tags** and add **`main`** only.
   - Add `DEPLOY_HOST`, `DEPLOY_PORT`, `DEPLOY_USER`, `DEPLOY_SSH_KEY`, and `DEPLOY_KNOWN_HOSTS` as **`production` environment secrets**, then remove the repository-level copies under **Settings → Secrets and variables → Actions → Repository secrets**.
2. *(Optional defense-in-depth)* In **Settings → Actions → General**, set default workflow permissions to **Read repository contents and packages permissions** and enable **Require actions to be pinned to a full-length commit SHA**.
3. Run the report's single PowerShell block to commit, merge into `main`, and delete `ci/security-review-and-scanners`. Pushing `main` afterwards will redeploy the server images because `.github/workflows/ci.yml` changed.

## Scope

Workflow threat review, adding and proving `zizmor` and `gitleaks` pinned by digest, listing unbuilt pipeline gaps with benefit/cost, and writing dedicated findings markdown files. No app, backend, web, or VPS deploy-script changes, and none of the remaining gaps in `pipeline-gaps-and-tradeoffs.md` were built.

## Follow-up

- Pick which unbuilt items from [pipeline-gaps-and-tradeoffs.md](../../../architecture/pipeline-gaps-and-tradeoffs.md) to schedule next (highest value/effort after the GitHub Settings fix: backend `ruff` + type checker, Kapp `5.0.0` compatibility sync check in `5.0.1`, and populated-data migration check).
- Watch the first `main` CI run after pushing to confirm `gitleaks git` on `ubuntu-latest` finishes cleanly with `safe.directory=/repo`.

## Files changed

- **New scripts & config:** `scripts/scan_secrets.sh`, `.gitleaks.toml`
- **Changed scripts & tool pins:** `scripts/lint_pipeline.sh`, `scripts/images/Dockerfile`
- **Changed workflows:** `.github/workflows/ci.yml`, `.github/workflows/deep-checks.yml`, `.github/workflows/release-android.yml`
- **New finding docs & log:** `docs/operations/pipeline-threat-review-2026-12.md`, `docs/architecture/pipeline-gaps-and-tradeoffs.md`, `docs/architecture/kotlin-ui-test-timing-findings.md`, this log
- **Synchronized docs:** `AGENTS.md`, `docs/README.md`, `docs/architecture/testing.md`, `docs/product/roadmap-after-launch.md`, `.agents/skills/fixing-ci/references/habitspen.md`
