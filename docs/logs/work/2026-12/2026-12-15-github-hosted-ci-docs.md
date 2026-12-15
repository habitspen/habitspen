# GitHub Actions runner documentation

## 1. Branch, date and status
15 December 2026. Documentation only, prepared on `codex/github-hosted-ci-docs` from `main` at `93fb187`.

## 2. Owner decisions
The owner confirmed that GitHub hosts the project’s build and test jobs. Keep the current guidance and roadmap consistent with the workflows.

## 3. What the app does now
App behaviour is unchanged. Both workflows already use `ubuntu-latest`.

## 4. What was checked
Verified the seven CI/CD jobs and the Android release job against their workflow files. Checked Markdown for outdated runner references, local links and whitespace.

## 5. Owner actions
No server, account or deployment steps are needed for this documentation update.

## 6. Scope
Workflow settings, lint configuration, Compose files and existing work in other checkouts remain unchanged.

## 7. Follow-up
When changing runner selection, update the testing guide and agent instructions together.

## 8. Files changed
- `AGENTS.md`
- `docs/architecture/testing.md`
- `docs/product/roadmap-after-launch.md`
- `docs/logs/work/2026-12/2026-12-15-github-hosted-ci-docs.md`
