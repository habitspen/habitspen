# Two laptops at once: audit and plan

## 1. Branch, date and status

Branch `docs/two-laptop-plan` (from `main`, `75ed744`), 23 December 2026. **Done.** Only documents changed. Nothing is committed.

The work was done in a folder of its own (`.claude/worktrees/two-laptops`), because the main folder still holds the finished but uncommitted work of `chore/remove-sqlite-import`.

## 2. Owner decisions

- **K16:** two laptops at the same time, with as little clash as possible and *"without reducing the quality of code"*. laptopA has the Galaxy A15, laptopB the Galaxy A01.
- **K17:** the owner picks the model and its depth for each chat (Claude Opus 5.6, Claude Sonnet 5.6, Gemini 4 Neon). It eases K14, which stays as the recommendation.
- Told, not asked: C24 to C27 in [two-laptops.md §9](../../../plans/kotlin-android-rebuild/two-laptops.md#9-choices-told-object-if-you-disagree).

## 3. What the app does now

The apps, the website and the server are unchanged. New is how the work runs from here on:

- **[two-laptops.md](../../../plans/kotlin-android-rebuild/two-laptops.md)** says which laptop does which chat and what each has to wait for (11 rounds), which parts of the app each one writes, how the two are joined, which model fits which work, and how laptopB is set up.
- **The [README](../../../plans/kotlin-android-rebuild/README.md#3-how-one-stage-runs) has two texts to paste,** one for each laptop. Each laptop writes only its own.
- **Every BUILD chat now ends with a list to go through by hand** (README §5, BUILD, step 4): what `check` can't see, taken from the faults of chat 1.

### What the audit found

| Looked at | Result |
|---|---|
| Where the Kotlin app is stored | **Only on laptopA's disk.** `main` is 26 commits ahead of GitHub, and GitHub has nothing of `frontends/android/`. The first push is also the first backup, and laptopB can't start without it |
| Does it build anywhere else? | Yes. A fresh copy of `main`, with no saved results: `check` green in 8 min 48 s, 499 tests, 0 failed |
| Secrets in those 26 commits | none found: no keys, passwords, private addresses, or files over 1 MB |
| GitHub's checks | last run 19 Dec, green. *Kotlin app checks* and *Older phone app* have **never run there** |
| What two laptops would fight over | The last three Kotlin chats all changed the same few files: both `AGENTS.md`, the README, the test counts and the app shell with its pictures. That is why the README has two blocks, the test numbers left the `AGENTS.md` files, and §6 of the guide has a rule for each of the others |
| Quality by model | Chat 1 (Gemini): nine faults found afterwards while `check` was green, six of them in things that move. Chat 2 (Sonnet): compared itself with today's app and repaired the differences. One chat each, so a hint and not a proof |
| Size of what is left | Chat 3 is the biggest of all, about twice chat 2. The table is in the guide, §2 |
| Old statements in the documents | `testing.md` said 348 Kotlin tests, `docs/plans/README.md` said that chat 1 was next. Both repaired |
| The SQLite clean-up in the main folder | finished; its own log reports 532 server tests and 106 of 106 rehearsal checks. Not repeated here |

## 4. What was checked

- **The fresh copy** (above) plays laptopB's first `check`. Without `ANDROID_HOME` it stops with *SDK location not found*, so the set-up list asks for it.
- **The rule for joined test counts:** with one test more recorded than there is, `check` fails and names the module. `check -PupdateTestCounts` writes the real numbers back.
- **Every git step of the guide,** played with a made-up GitHub and two made-up laptops, using the real shared files: 16 of 16 right. Finish, join without a clash, join with a clash, a rejected push, a half-done chat that moves to the other laptop, and the first push as a side branch. Both laptops changed the README at the same time without a clash; of the shared files tried, only the test counts clashed.
- **Both open pieces of work** (this one and the SQLite clean-up) change the root `AGENTS.md` and `testing.md`. They join without a clash.
- **Links:** all of them, with their anchors, in every changed document. All files are under 400 lines.
- Names of the programs in the set-up list looked up in `winget`; both test keys are where the guide says.

**Not run:** the set-up on laptopB itself, because it can't be reached from here. No app tests beyond the fresh copy, because no code changed. Nothing was pushed.

**Not proven:**

- that pictures come out the same on laptopB and on GitHub's Linux ([stage-b.md §8](../../../plans/kotlin-android-rebuild/stage-b.md) says what to do if they don't);
- that the Android build fetches platform 37.1 by itself on laptopB;
- that later pushes with only Kotlin or documents leave the server alone (read in `scripts/deploy_gate.py`, not yet seen on GitHub);
- the sizes, which are counted lines of the old app, not hours.

## 5. Owner actions

1. Commit and merge the SQLite clean-up with the commands from its own chat.
2. Commit and merge this plan:

   ```powershell
   git -C .claude/worktrees/two-laptops add -A
   git -C .claude/worktrees/two-laptops commit -m "docs(mobile): plan the kotlin rebuild for two laptops"
   git switch main
   git merge --no-edit docs/two-laptop-plan
   git worktree remove .claude/worktrees/two-laptops
   git branch -d docs/two-laptop-plan
   ```

3. **The first push, once, in two steps.** First as a side branch: GitHub runs every check, and nothing goes live.

   ```powershell
   git push origin main:refs/heads/check/first-push
   ```

4. When all checks are green: reinstall the deploy scripts on the server **before** the next line. The commands are in the log of the SQLite clean-up (`2026-12-23-remove-sqlite-import.md`). Then the real push, which puts the waiting server changes live, and the side branch goes away:

   ```powershell
   git push origin main
   git push origin --delete check/first-push
   ```

5. laptopB: [set-up](../../../plans/kotlin-android-rebuild/two-laptops.md#8-setting-up-laptopb), then its text from the README. laptopA doesn't have to wait for steps 3 and 4: chat 3 can start after step 2.

## 6. Scope

Documents only. Outside `docs/`, only the two notes for agents changed (root `AGENTS.md`, `frontends/android/AGENTS.md`). Nothing in `backend/`, `frontends/browser/`, `frontends/mobile/`, `shared/`, `scripts/`, `deploy/` or `.github/` (K15), so no pipeline job is affected.

## 7. Follow-up

- **The push line in reports.** `AGENTS.md` says that a report never contains `git push`. With two laptops every chat needs one. The guide describes it as the owner's own step; whether reports may include it is the owner's decision.
- GitHub's monthly update proposal is open ([habitspen/habitspen#1](https://github.com/habitspen/habitspen/pull/1)). It waits for a moment when neither laptop has an open chat.
- laptopA's disk is 89 % full.

## 8. Files changed

- New: `docs/plans/kotlin-android-rebuild/two-laptops.md`, this log.
- The plan: its `README.md`, `CLAUDE.md`, `01-charter-and-parity.md`, `stages.md`, `stage-b.md`, `stage-a-setup.md`.
- Indexes and trackers: `docs/README.md`, `docs/plans/README.md`, `docs/architecture/testing.md`, `docs/trackers/decisions-ui-and-product.md`.
- Notes for agents: `AGENTS.md`, `frontends/android/AGENTS.md`.
