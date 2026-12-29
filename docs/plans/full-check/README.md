# Full Check: Five Stages

*Planned 29 Dec 2026.* Five agents look for data leaks, security holes, bugs and broken promises in everything Habits Pen has. They **prove** what they find and write it down; they repair nothing ([decisions](../../trackers/decisions-ui-and-product.md), `V1`–`V4`). Speed is left out, unless one person can slow down everybody else.

## 1. For the Owner: How to Run It

| Stage | What it tests | Model | Paste this into a new chat |
|---|---|---|---|
| [1](stage-1-server.md) | The server program and its database | Astra, high | `Read docs/plans/full-check/README.md and do Stage 1.` |
| [2](stage-2-website.md) | The website | Gemini Neon, high | `Read docs/plans/full-check/README.md and do Stage 2.` |
| [3](stage-3-android.md) | The Android app | Astra, high | `Read docs/plans/full-check/README.md and do Stage 3.` |
| [4](stage-4-vps.md) | The VPS, deploys, backups and GitHub | Gemini Neon, high | `Read docs/plans/full-check/README.md and do Stage 4.` |
| [5](stage-5-everything.md) | Everything together, and every finding of 1–4 once more | Astra, high | `Read docs/plans/full-check/README.md and do Stage 5.` |

**Once, before the first stage,** on the laptop where the plan was made, because its private start notes are only there (Docker Desktop running, the plan on `main`):

```powershell
cd C:\Users\ammar\dev\habitspen
python docs\plans\full-check\check.py prepare
```

This makes a second copy of the project, `C:\Users\ammar\dev\habitspen-check`, with a database of its own. **Open that folder** in Astra and Gemini. Your own work goes on in `habitspen` and neither disturbs the other. The copy stays at today's version, so all five test the same thing.

- **Order:** Stages 1 and 2 at the same time, then 3 and 4, then 5 alone. All four at once works too, but this PC (16 GB) carries only one heavy test at a time, so they would mostly wait for each other. Keep it plugged in.
- **They need Docker, the internet and Gradle's folder.** Allow that when asked, or they stand still.
- **Your own work meanwhile** can be anything but the tests that start whole servers in Docker (`test_nginx.py`, `test_production_stack.py`, `test_flood.py`, `test_attacks.py`): theirs use the same names, and one would end the other.
- **A chat reached its limit?** Open a new one and paste the same line, with either model. It goes on where the report stops.
- **Your part in Stage 4:** the agent asks you to run one look-only script on the server.
- **Stages 3 and 5 need a real phone,** plugged in with USB debugging allowed: the A15 for most of it, the A01 as well if you can. They ask for it, keep it off the live site, use only **Habits Pen (new)**, and put the settings back. While they use it the phone has no internet.
- **At the end** read `full-check.local\RESULT.md` in the copy: one ranked list in plain words. Then bring everything over and remove the copy:

```powershell
cd C:\Users\ammar\dev\habitspen
python docs\plans\full-check\check.py finish
```

- **To repair something,** see [§6](#6-repairing).

> [!WARNING]
> This repository is public. What the agents write stays in `full-check.local`, which git ignores. Never commit, upload or paste it anywhere: it describes holes that are still open.

## 2. Rules for Every Stage

1. **Start.** `git rev-parse --show-toplevel` must end in `-check`. If it doesn't, stop and tell the owner to open the copy. Then read [AGENTS.md](../../../AGENTS.md), this file, your stage's file, `full-check.local/start-here.md` (notes for your stage that can't be public) and, if it exists, your own report: go on at its first open step.
2. **Prove, don't repair.** Change no tracked file, make no branch and no commit. Your report is the log. The rules in `AGENTS.md` about branches, commit messages and `docs/logs/` are for work that changes the project; all its other rules hold.
3. **Proof is something you ran.** Write it as what *should* be true, so it fails today and passes once the fault is repaired. **Read the failure:** it must fail for the reason you give, not for a wrong address, a wrong status code or a missing sign-in. Where you can, run the same thing beside it with the cause taken away. What you only read in the code goes under *Not proven*, with what would prove it.
4. **Know what is right.** Name the place that says so: a document, a decision, a promise to users. Before you call something a fault, look in the [decisions](../../trackers/decisions-ui-and-product.md), [known gaps](../../architecture/pipeline-gaps-and-tradeoffs.md) and [ADRs](../../adr/). What was decided on purpose is no fault; if it is dangerous all the same, it is a *Note*. Taste is no fault either: the owner is working on the design.
5. **Go beyond the tests that exist.** Each stage names them. Running them again is only the start line.
6. **A red run is a finding or a fault of the test.** Never run it again until it is green; find out why.
7. **Write as you go,** not at the end: a finding as soon as it is proven, the report after every step. A chat can end at any time.
8. **Something serious? Tell the owner in the chat at once,** in two plain sentences, then go on.
9. **Stay in your stage.** A fault elsewhere gets one line under *For other stages*. Leave other stages' files, containers and programs alone.

**Never:** the live site (only Stage 4 may look at it, within its list) · real accounts, `test-accounts.local.md`, `key.properties`, SSH keys, GitHub secrets · `pnpm dev`, `pnpm dev:live`, `devdb.py start` or `docker volume rm` (the owner's data) · `docker system prune` · `git add`, `commit`, `push`, `stash`, `switch` · an issue, pull request, gist or paste site with a finding in it · `npm`, `npx`, `pip`.

**Two things lead to the live site by themselves:** the Android app until it is given another server ([Stage 3](stage-3-android.md) keeps it away), and `web.habitspen.com` typed anywhere but inside the copy of the production server. Read the address before the first request. If you reached it by mistake, stop, and tell the owner what was sent.

## 3. Commands

Everything that uses the database, builds something or takes longer than a minute goes through the helper, from the top of the copy:

```powershell
python docs\plans\full-check\check.py run --stage 1 --in backend -- python -m pytest tests/test_auth.py
python docs\plans\full-check\check.py run --stage 1 --heavy --in backend -- python -m pytest -n 3 --dist worksteal
```

- It gives tests a database of their own and makes sure nothing reaches the owner's. `python` then means the backend's, `bash` means Git Bash.
- **`--heavy` waits for its turn,** maybe half an hour. Start it in the background or with a long time limit, and do light work meanwhile: read, write proofs, run single tests. Your own stage's next command goes through while you have the turn.
- **Heavy** is: a whole test suite, every Gradle command, `pnpm build`, the browser tests, every runner in `scripts/` that starts containers, building images. When unsure, it is heavy.
- **A server you leave running** is only heavy at its start: add `--minutes 5`.
- **To end a server or a run early:** `python docs\plans\full-check\check.py end --stage 1` ends everything your stage still runs, and lets it tidy up. Don't kill it.
- **If a time limit cut a run off,** look with `docker ps` for containers it left (`launch-*`, `prodtest-*`, `nginxtest-*`, `flood-*`) before the next one, and remove only what your stage started, with `docker rm -fv`.

What each runner covers and how long it takes: [testing.md](../../architecture/testing.md).

**Where proofs go:** `full-check.local/stage-N/`. A test that must sit inside the code to be found (website, Android) goes into a folder called `full-check.local` there; git ignores that name everywhere. Move it to your stage's folder when it has done its work, so the next full test run isn't red because of it.

## 4. The Files

| File in `full-check.local/` | Written by | Holds |
|---|---|---|
| `start-here.md` | the plan's author | what is known or suspected already, for each stage |
| `stage-N-findings.md` | Stage N | every proven fault, **serious ones first** |
| `stage-N-report.md` | Stage N | what the agent did, step by step |
| `stage-N/` | Stage N | proofs, lists, pictures, saved answers |
| `RESULT.md` | Stage 5 | one ranked list for the owner |

**How serious?**

| Level | Means |
|---|---|
| **Serious** | Someone else can read, change or delete a person's data, get into an account or the server; or people lose what they saved |
| **Medium** | A protection can be got around but something else must go wrong too; one person can stop the service for others; private words end up where they don't belong; wrong scores or numbers |
| **Small** | A fault with an easy way round |
| **Note** | Not a fault: a decision for the owner, a promise nobody checks, a missing test |

**A finding:**

```markdown
## 1-03 · Serious · <one plain sentence: what can happen to whom>
- **What it takes:** <what someone needs to do it, step by step>
- **Should be:** <what is right, and where that is written>
- **Proof:** <file, the command, and the line of its output that shows it>
- **Where:** <file:line>
- **Is it live?** <yes, no or unknown: is the same code in the version that runs on the server or in Google Play?>
- **Repair, in one line:** <the smallest change that would do it, and what it might break>
```

Small faults and Notes go as one line each into a list at the end of the file.

**A report:**

```markdown
# Stage N: report
<model>, started <date>, last change <date and time>. **Finished / Step 4 of 7.** Version: <git log -1 --format=%h>

| Step | State | What was done, with numbers | Found |
|---|---|---|---|

## Not run, and why
## Not proven (suspicions, and what would prove them)
## For other stages
## What I looked for and did not find
```

The last part matters as much as the findings: it tells the owner what can be relied on.

## 5. When a Stage Is Finished

- Every step's *Done when* is met, or the report says why not. `git status --short` shows nothing.
- What you started is stopped: servers, containers. A phone you used is put back as [Stage 3](stage-3-android.md) says.
- The last message in the chat, in plain words, for someone who doesn't read code: how many findings of each level, the serious ones in one sentence each, what couldn't be tested, and what the owner has to do. No commands, no commit message.

## 6. Repairing

After Stage 5, in the **main folder**, a new chat for each finding, or for a few that belong together:

`Read docs/plans/full-check/README.md, section 6, and repair 1-03.`

- Now the usual rules of `AGENTS.md` hold in full: new branch from `main`, tests, documents, work log, the report with its PowerShell block.
- The finding and its proof are in `full-check.local/`. Run the proof first: it must still fail. Then turn it into a normal test of the project, repair the cause, and look for the same mistake elsewhere.
- **A pushed repair shows everyone the hole.** So the test, the log and the commit message come with the repair, never before it, and the owner pushes it right away. If the hole is in the server, it closes with that deploy; if it is in the Android app, say that it stays open until people have the new version.
- Add a line *Repaired <date>, <branch>* to the finding.
