# One skill for repairing a red pipeline

## Branch, date and status

`chore/fixing-ci-skill` (from `main` at `5f62e8f`) · 28 Dec 2026 · laptopA · **Done. Not committed.**

The pipeline isn't touched: no workflow, script, test or app file changes, and this push deploys nothing by itself. **`main` stays red** (run `52323918851`) until the failure below is repaired.

## Owner decisions

`O5` ([tracker](../../../trackers/decisions-ui-and-product.md#pipeline-23-december-2026)): all agents repair a red pipeline with one skill, made for this project, instead of a long prompt each time.

## What the app does now

Nothing changes in the app. For agents there is [`fixing-ci`](../../../../.agents/skills/fixing-ci/SKILL.md): collect evidence, name the kind of failure, make it fail here, prove the cause, repair it, close the gap that let it through, look for threats, report in plain words. It forbids running a job again as an answer, retrying tests and weakening checks. The method has no project facts in it; those are in [habitspen.md](../../../../.agents/skills/fixing-ci/references/habitspen.md), the threat list in [threats.md](../../../../.agents/skills/fixing-ci/references/threats.md).

No published skill was installed: the strongest commits, pushes and may re-run jobs, which is forbidden here. Their ideas are credited in `threats.md`.

## What was checked

| What | Result |
|---|---|
| Three old red runs, each given to a fresh agent with only the skill (without its table of known failures) and the repository as it was then | All three named the right kind and cause: rows read without an order (`52207729245`), nginx asked too early (`52230705046`), a refused download (`52066477323`). None suggested a re-run |
| What those agents found unclear | Repaired in the skill: a step that never passed before, the last green run *before* the red one, chance that is red every time, causes that can't be proven |
| Links and lengths of all changed files | No broken link, all under 400 lines |
| `scripts/lint_pipeline.sh` | the workflows and 14 shell scripts are fine |
| The command for one Kotlin test (`FollowLinkTest`) | works; the test passed here once, on the commit that was red on GitHub |

**Not run:** the test suites; nothing they test changed. The other commands in the job table were compared with `ci.yml` and `testing.md`, not run.

**Not proven:** how Gemini works with the skill (the trials were done by Claude agents), and the skill after its last corrections: the trials were not repeated.

## Owner actions

Run the report's block, then give Gemini the prompt from the report. On laptopB, after `git pull`, Claude needs the link once (Gemini needs nothing), from the repository's root:

```powershell
New-Item -ItemType Junction -Path .claude\skills\fixing-ci -Target (Resolve-Path .agents\skills\fixing-ci).Path
```

## Scope

Only the skill and the documents that name it. The red test was not repaired: that is the next agent's work.

## Follow-up

- **The red run `52323918851`:** `FollowLinkTest > the create menu closes`, line 154, 1 of 106. Likely, not proven: the test looks once after `waitForIdle()`, but the menu closes through `TodayViewModel`'s state. A fault in the app (`TodayTab.kt`, `if (isOpen) close()`) isn't ruled out.
- **Gaps it shows:** the Kotlin log gives no reason for a failed test, the test report isn't kept, and `deep-checks.yml` never repeats the Kotlin tests.
- **Nothing looks for** leaked secrets or for security holes in the workflows.
- **To be looked at, unproven** (from a trial): when a deploy is rolled back, `deploy/remote-deploy.sh` may remove the new version before nginx has let go of it, which could give a few visitors an error for a moment.
- `scripts/test_web_e2e.py` doesn't know `--help` and starts the whole test instead.

## Files changed

- **New:** `.agents/skills/fixing-ci/` (`SKILL.md`, `references/habitspen.md`, `references/threats.md`, `agents/openai.yaml`), this log
- **Changed:** `AGENTS.md`, `docs/trackers/decisions-ui-and-product.md`
- **On this PC only** (git-ignored): the link `.claude/skills/fixing-ci`
