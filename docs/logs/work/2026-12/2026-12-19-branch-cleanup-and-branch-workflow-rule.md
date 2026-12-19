# Branch Cleanup and New-Branch Workflow Rule

## 1. Branch, date and status

`docs/branch-workflow-rule` (from `main`), 19 Dec 2026. Done; not committed.

## 2. Owner request

Show which git branches are fully merged into `main`, remove unused ones, and add a rule that agents always start work on a new branch and finish by giving (never running) the commands to stage, commit, merge and delete the branch, with no push.

## 3. Branch audit (19 Dec 2026, after `git fetch --prune`)

| Branch | State | Action |
|---|---|---|
| `main` | 1 local commit not yet pushed (`3276b61`) | Kept |
| `perf/smoothness-v4-wave` | Fully merged into `main` | Deleted locally (`git branch -d`) |
| `feat/icons-week-fade-small-screens` | 1 commit not in `main` (`3b1e7ca`, A01 week/day polish) | Kept; owner to merge |
| `origin/dependabot/monthly-188e558148` | Open Dependabot PR (14 Dec 2026 dependency bumps) | Kept; closes itself when the PR is merged or closed |

## 4. Rule added

`AGENTS.md` (Non-Negotiable Rules): every piece of work starts on a fresh branch from `main`; agents stop and tell the owner if uncommitted earlier work is in the tree; reports end with PowerShell commands (`git add -A`, `git commit`, `git switch main`, `git merge`, `git branch -d`) that only the owner runs. No push command. The "Never commit" rule now also forbids agents deleting branches.

## 5. Owner actions

Merge `feat/icons-week-fade-small-screens` and this branch into `main` with the commands in the report.

## 6. Scope

Git housekeeping and `AGENTS.md` only; no app code changed.

## 7. Follow-up

None.

## 8. Files changed

- `AGENTS.md`
- `docs/logs/work/2026-12/2026-12-19-branch-cleanup-and-branch-workflow-rule.md`
