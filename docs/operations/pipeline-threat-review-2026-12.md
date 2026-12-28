# CI/CD Workflow & Pipeline Threat Review (28 Dec 2026)

Security review of every GitHub Actions workflow, pipeline helper script, container build file, deploy gate, and live GitHub repository setting for **Habits Pen**, using [.agents/skills/fixing-ci/references/threats.md](../../.agents/skills/fixing-ci/references/threats.md).

**Scope reviewed:**
- Workflows: [.github/workflows/ci.yml](../../.github/workflows/ci.yml), [.github/workflows/deep-checks.yml](../../.github/workflows/deep-checks.yml), [.github/workflows/release-android.yml](../../.github/workflows/release-android.yml), [.github/dependabot.yml](../../.github/dependabot.yml), [.github/actionlint.yaml](../../.github/actionlint.yaml)
- Pipeline scripts & tool pins: `scripts/lint_pipeline.sh`, `scripts/scan_secrets.sh`, `scripts/scan_vulnerabilities.sh`, `scripts/deploy_gate.py`, `scripts/retry.sh`, `scripts/ci_database.sh`, `scripts/wait_past_midnight.sh`, `scripts/build_web.py`, `scripts/images/Dockerfile`
- Server deploy gate & images: `deploy/habits-deploy`, `deploy/remote-deploy.sh`, `deploy/compose-policy.py`, `backend/Dockerfile`, `frontends/browser/Dockerfile`, `deploy/postgres/Dockerfile`, `backend/compose.dev.yml`, `backend/compose.ci.yml`
- Live GitHub settings inspected (read-only via `gh api`): `environments/production`, `rulesets`, `actions/permissions`, `actions/secrets` (names only, never values)

---

## 1. Findings With a Complete Attack Path

**1 finding found — in GitHub repository settings (not in the workflow files).** No workflow code vulnerability was found.

### Finding 1: Deploy secrets live at repository scope and the `production` environment allows any branch

| Step | Detail |
|---|---|
| **1. Way in** | Anyone who can push a branch to `habitspen/habitspen` (a future collaborator, a compromised write token, or a stolen account with branch-push rights). **An external pull request from a fork cannot use this path**, because GitHub never passes repository or environment secrets to fork pull requests. |
| **2. What they send** | A commit on any non-`main` branch that edits `.github/workflows/ci.yml` (removing the `if: github.ref == 'refs/heads/main'` check and `needs: [images]`) to read the deploy secrets or publish a tampered image and trigger a deploy. |
| **3. How it runs** | `ci.yml` runs on `push` for every branch except `dependabot/**`. Live GitHub API evidence (`gh api`) showed that all five deploy secrets (`DEPLOY_HOST`, `DEPLOY_PORT`, `DEPLOY_USER`, `DEPLOY_SSH_KEY`, `DEPLOY_KNOWN_HOSTS`) are stored as **Repository secrets**, the `production` environment holds **0 secrets**, and `production` has `deployment_branch_policy: null` (any branch or tag may use it). Because the `if: github.ref == 'refs/heads/main'` check only lives inside the branch's own copy of `ci.yml`, GitHub does not stop a non-`main` branch from reading those secrets. |
| **4. What they get** | All five SSH deploy secrets, plus (by requesting `packages: write` in that branch's workflow) the ability to push a tampered `ghcr.io/habitspen/habitspen-api:<sha>` image and deploy it onto the live server through `habits-deploy`. |

**What already limits this today:**
- External strangers opening pull requests from forks **cannot** reach these secrets (no `pull_request_target`, no `workflow_run`, and GitHub withholds secrets from fork `pull_request` runs).
- Today this is a solo-owner repository; only the owner has push access.
- On the server, `deploy/habits-deploy` and `deploy/compose-policy.py` restrict the SSH key to deploying allowed compose configurations with `ghcr.io/habitspen/habitspen-*` images (no shell access, no arbitrary mounts or capabilities).

**Repair (owner action in GitHub Settings — never changed by agents):**
1. Open **Settings → Environments → `production`**.
2. Under **Deployment branches and tags**, choose **Selected branches and tags** and add **`main`** only.
3. Add `DEPLOY_HOST`, `DEPLOY_PORT`, `DEPLOY_USER`, `DEPLOY_SSH_KEY`, and `DEPLOY_KNOWN_HOSTS` inside the **`production`** environment, then delete the repository-level copies under **Settings → Secrets and variables → Actions → Repository secrets**.

---

## 2. Defense-in-Depth Notes (No Complete Attack Path Today)

These do not form a complete exploit on their own today because other controls already block them, so they are listed separately as low-effort hardening items:

1. **GitHub repo default workflow token is `write` (`default_workflow_permissions: "write"`) and `sha_pinning_required` is `false`.**
   - *Protected today by:* All three workflows set top-level `permissions: contents: read`, every action is pinned to a full 40-character commit SHA, and `zizmor` now fails CI if any future edit omits a SHA pin or requests excessive permissions.
   - *Optional owner tightening:* In **Settings → Actions → General**, set default workflow permissions to **Read repository contents and packages permissions** and enable **Require actions to be pinned to a full-length commit SHA**.
2. **`ci.yml` job `images` declares `packages: write` on the whole job while building and scanning images.**
   - *Protected today by:* Every checkout sets `persist-credentials: false`, `GITHUB_TOKEN` is passed only into the final `Publish the images` step's `env:` (gated on `github.event_name != 'pull_request' && github.ref == 'refs/heads/main'`), and GitHub automatically downgrades fork PR tokens to read-only. Splitting build/scan from publish is tracked in [pipeline-gaps-and-tradeoffs.md](../architecture/pipeline-gaps-and-tradeoffs.md).
3. **Stale self-hosted runner labels in `.github/actionlint.yaml`.**
   - `.github/actionlint.yaml` still lists `spot` and `contabo`, which are no longer used (every workflow runs on GitHub-hosted `ubuntu-latest`). Harmless; can be removed when convenient.

---

## 3. Full Checklist Against `threats.md`

| Surface | Status | What protects Habits Pen |
|---|---|---|
| **Triggers** | Safe | Only `push`, `pull_request`, `schedule`, `workflow_dispatch`, and `v*` tag push. No `pull_request_target`, `workflow_run`, or `issue_comment`. |
| **Untrusted text in `run:`** | Safe | Every `${{ ... }}` expression across all three workflows was audited: zero PR titles, branch names, commit messages, or comments are interpolated into shell commands. Only static matrix values, pinned env constants, and a boolean literal (`'--force' \|\| ''`) appear. |
| **Comment commands** | Safe | None exist. |
| **Permissions** | Safe | Top-level `permissions: contents: read` on all three workflows. Elevated permissions exist only on `images` (`packages: write`) and `deploy` (`packages: read`, `deployments: read`), each documented with an inline comment. |
| **Secrets handling** | **1 finding (§1)** | In workflow code, secrets are passed via `env:` only to the single `Deploy over SSH` step, written inside `umask 077` + `mktemp -d` with an `EXIT` trap, piped on stdin (never CLI args), and never printed. **Gap:** stored at repository scope instead of `production` environment (§1). |
| **Checkout credentials** | Safe | All 15 `actions/checkout` calls across all three workflows explicitly set `persist-credentials: false`. |
| **Actions & image pinning** | Safe | Every GitHub Action is pinned to a 40-char commit SHA with version comment. Every Docker `FROM` and compose image (`backend/`, `frontends/browser/`, `deploy/postgres/`, `scripts/images/Dockerfile`, `backend/compose.dev.yml`) is pinned by `@sha256:` digest. |
| **Downloads & scripts** | Safe | No `curl \| bash`. WAL-G source clone in `deploy/postgres/Dockerfile` is verified against exact commit SHA (`WALG_COMMIT`). Gradle wrapper is checked by `gradle/actions/wrapper-validation` and `distributionSha256Sum`. |
| **Packages & lockfiles** | Safe | `uv sync --locked` (hashes), `pnpm install --frozen-lockfile` (pnpm 12 blocks third-party install scripts by default), Gradle strict locking + `verification-metadata.xml` SHA-256 checksums, and 7-day Dependabot cooldown across all ecosystems. |
| **Caches & artifacts** | Safe | Gradle caches store only `~/.gradle/caches/modules-2` and `~/.gradle/wrapper` (re-verified against SHA-256 checksums on every run), scoped per branch by GitHub. Artifacts are diagnostic uploads only and are never read by `images` or `deploy`. |
| **Deploy over SSH** | Safe | `StrictHostKeyChecking=yes`, pinned `DEPLOY_KNOWN_HOSTS`, `IdentitiesOnly=yes`, `BatchMode=yes`, forced command `habits-deploy` on server with script SHA-256 check, `compose-policy.py` allowlist, and a read-only `packages: read` token piped to `docker login` and logged out on `EXIT`. |
| **Runners** | Safe | All workflows run exclusively on throwaway GitHub-hosted `ubuntu-latest` runners. |
| **AI agents in CI** | Safe | None exist. |
| **Check bypasses** | Safe | `images.needs` lists all 7 check jobs (`lint`, `backend`, `web`, `e2e`, `android`, `android-release`, `android-sync`), and `deploy.needs` requires `images`. `continue-on-error: true` appears only on diagnostic artifact uploads. |

---

## 4. Automated Scanner Baseline (Added 28 Dec 2026)

- **Workflow security audit (`zizmor v1.33.1`, pinned by digest in `scripts/images/Dockerfile`):** Runs offline (`--offline`) inside `scripts/lint_pipeline.sh` on every push and PR. Baseline result: **0 findings** (0 high, 0 medium, 0 low, 0 informational — even under `--pedantic`).
- **Secret scan (`gitleaks v8.30.1`, pinned by digest in `scripts/images/Dockerfile`):** Runs inside `scripts/scan_secrets.sh` on every push and PR (`fetch-depth: 0` in `ci.yml` `lint` job), scanning both non-ignored working-tree files and full git history with `--verbose --redact` (never printing any secret value and never touching git-ignored files like `key.properties`, `test-accounts.local.md`, or `backend/.env`).
  - **History audit (all 125 commits, 34.80 MB):** **0 real secrets leaked.** Six synthetic test strings / algorithm constants triggered `generic-api-key` and were individually verified as harmless before adding their exact anchored values to `.gitleaks.toml`:
    - `PRIVATE_JOURNAL_MARKER_9876543210_XYZZY` (`WipeTest.kt:42`, SQLite vacuum test marker)
    - `PRIVATE_JOURNAL_MARKER_987654321` (`MetaKeyTest.kt:105`, SQLite vacuum test marker)
    - `RSA_ECB_OAEPwithSHA_256andMGF1Padding` (`04-persistence-and-upgrade.md:178`, Android Keystore algorithm name)
    - `Second-Planted-Pass-4410` (`backend/tests/test_logs.py:37`, fake log-leak test password)
    - `Plant3d-Passw0rd-launch` and `Wr0ng-Plant3d-launch` (`scripts/test_attacks.py:1027-1028`, fake attack-test passwords)
