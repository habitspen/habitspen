# Habits Pen: Pipeline Notes

Project facts for [the skill](../SKILL.md). The rules are in [AGENTS.md](../../../../AGENTS.md); where this file and the workflows disagree, the workflows are right, and this file is repaired in the same change.

**Read first:** [testing-without-chance.md](../../../../docs/architecture/testing-without-chance.md) (what let chance in before, and the rules for new tests), [testing.md](../../../../docs/architecture/testing.md) (every runner), and the newest pipeline logs in [docs/logs/work/](../../../../docs/logs/work/).

## The jobs of `ci.yml`, and how to repeat them here

From the repository's root in PowerShell, unless it says Git Bash. Docker Desktop must run, except for the web and Kotlin checks.

| Job | Repeat it with |
|---|---|
| `lint`, *Workflows, scripts and secrets* | Git Bash: `bash scripts/lint_pipeline.sh` (`actionlint`, `zizmor`, `shellcheck`) and `bash scripts/scan_secrets.sh` (`gitleaks`); the downloads: `backend\.venv\Scripts\python scripts\test_like_github.py --times 1 -- python3 scripts/test_downloads.py` |
| `backend`, *Server tests* | `cd backend; uv sync --locked; .venv\Scripts\python -m pytest -n 3 --dist worksteal`, then `.venv\Scripts\python devdb.py check-migrations` and `.venv\Scripts\python ..\scripts\test_deploy_gate.py` |
| `web`, *Web app checks* | `cd frontends\browser; pnpm install --frozen-lockfile; pnpm lint; pnpm test; pnpm build` |
| `android`, *Kotlin app checks (tests)* and *(code)* | `cd frontends\android; .\gradlew.bat check` (the pipeline does it in two halves) |
| `android-release`, *Kotlin release build* | `cd frontends\android; .\gradlew.bat :app:bundleRelease :app:assembleRelease "-Phabitspen.unsignedRelease=true"; python tool\check_release.py --unsigned` |
| `android-sync`, *Kotlin app against a real server* | `backend\.venv\Scripts\python scripts\test_live_sync.py` |
| `e2e`, *Web app in a real browser* | `backend\.venv\Scripts\python scripts\test_web_e2e.py --built` (`--slow 4` for a bad day) |
| `images`, *Build and scan the server images* | `backend\.venv\Scripts\python scripts\test_nginx.py`; Git Bash: `bash scripts/scan_vulnerabilities.sh <images>` |
| `deploy`, *Deploy to the server* | Never from here. The rehearsal: `backend\.venv\Scripts\python scripts\test_production_stack.py` |

One Kotlin test, run anew each time (first `$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'`):

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests "com.habitspen.app.FollowLinkTest" --rerun
```

## What a red job stops

- `images` needs all other checks, and `deploy` needs `images`. **Any red check stops every deploy**, also one caused by the Android app.
- [deep-checks.yml](../../../../.github/workflows/deep-checks.yml) (Sunday nights) stops nothing, but what it finds is a real fault.
- A push deploys only if something for the server changed ([deploy_gate.py](../../../../scripts/deploy_gate.py)). **`ci.yml` counts as such a change:** say so in the report.

## Traps

- **This PC is not GitHub.** Connections to containers take a detour through Windows, which hides timing faults. Checks with Docker or the network go through [test_like_github.py](../../../../scripts/test_like_github.py), 20 times. That computer has Python, bash, git and curl, but **no Java**: loop Kotlin tests on this PC with the processor under load.
- **Older commits lack some of these tools** (most came on 28 Dec 2026). For an old run, look at the files as they were then: `git show <sha>:<path>`.
- **`bash` started by Python here is WSL's**, not Git Bash.
- **Many at once overload this PC** (16 GB). One heavy job at a time.
- Tools already there, use them and don't build new ones: `scripts/retry.sh` (downloads only), `scripts/run_many_times.sh`, `scripts/ci_database.sh`, `scripts/wait_past_midnight.sh`, `scripts/tool_images.py`. Tool images are pinned in [scripts/images/Dockerfile](../../../../scripts/images/Dockerfile).
- Changing one of the root-owned deploy scripts stops the next deploy until the owner installs it (AGENTS.md).

## Failures already understood

| Sign | Cause | Kind |
|---|---|---|
| Two equal accounts differ, now and then | Rows read without a complete order | Chance |
| nginx check red on GitHub, green here | Asked before the old nginx processes were gone | Chance |
| `429 Too Many Requests` from a library site | Refused download, given up too soon | Download |
| *Verify live deployment*: 502, though the deploy says *Deployed* and healthy | nginx refused every reload since `nginx-install.sh` had changed a rate-limit key (`[emerg] … while previously it used`), so visitors were sent to the stopped version. Both scripts now look whether nginx took the settings | Script fault |
| *"the grid was rebuilt"* | A new minute began during the test | Chance |
| `FollowLinkTest` / `LockCoversTest` red on GitHub, green here | `waitForIdle()` didn't wait for a ViewModel's `Dispatchers.Default` state, or `HomeShell` pre-composed a hidden tab while waiting | Chance |

Add a row when a new cause has been **proven**.

## The owner's prompt for the next failure

```text
The CI/CD pipeline is red: run <number>. Read AGENTS.md, then follow
.agents/skills/fixing-ci/SKILL.md step by step; they win over your own habits.
Find and prove the true cause, repair it, and make the pipeline catch this kind of
fault from now on. Don't commit or push. Report in plain words.
```
