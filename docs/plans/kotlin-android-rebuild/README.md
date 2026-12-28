# Kotlin Android Rebuild: The Playbook

This replaces the "12-Step Opus Playbook" (written before 20 Dec 2026). Rewritten 22 Dec 2026 for three owner decisions: the first Kotlin app does **only what today's app does** (K10), it **starts fresh** with no upgrade from the old app (K11), and the owner wants to see things run and learn from them. Changed 23 Dec 2026: **fewer, longer chats** from Stage B on (K13), **two laptops at the same time** (K16, [two-laptops.md](two-laptops.md)), and **the model is your choice** for each chat (K17).

## 1. What Changed From the 12 Steps

The old playbook planned everything first (12 documents, 3 audits) and only then wrote the first line of Kotlin. Steps 1–4 are done and stay. The other eight are regrouped into **six stages, and every stage ends with an app you can open on your phone**.

| Old playbook | Now |
|---|---|
| Steps 1–4: charter, architecture, rules, database | done: files `01` to `04c`, without the upgrade parts |
| Audit Gate 1 | done and answered ([audit](gate-1-audit.md), [answers](gate-1-resolution.md)). No second review of the paper; Astra checks the real code in Stage A |
| Step 5 sync and accounts | Stage E |
| Step 6 security | split over the stages that need it: App Lock in D, sign-in in E, release build in F |
| Step 7 design | Stage B, today's look only. **Dropped:** 90/120 Hz, phone performance tiers, live blur, new animations. Today's app has none of them |
| Step 8 all screens | Stages B, C, D and E, each with the screens it needs |
| Step 9 reminders **and widgets** | reminders in Stage D. **Widgets dropped** for now |
| Step 10 Wear OS watch | **dropped** for now |
| Step 11 testing | tests are written with each piece; phone speed tests in Stage F |
| Step 12 release | Stage F. **Dropped:** the upgrade test from Flutter, the rollback plan |
| Audit Gates 2 and 3 | one check by Astra at the end of every stage, of code that runs |
| The long text pasted into every session | §4 below; you paste one line |

What was dropped is kept in [after-the-first-version.md](after-the-first-version.md), not lost.

## 2. The Stages

| Stage | What gets built | What you can try at the end | Status |
|---|---|---|---|
| **A** | the project itself, the scoring rules, the database | a plain test screen: add a habit, tick it, watch the score, close the app, open it again | **done** · [A1–A7](stage-a.md) · [check and repairs on both phones](stage-a-check.md) |
| **B** | the look, the tab bar, Welcome, Today, Tiles, both editors | use it every day without an account | **done** · [look, frame, slices](stage-b.md) · [screens](stage-b-screens.md) · [check and repairs on both phones](stage-b-check.md) |
| **C** | Journal, Stats, Habit page, Settings, backup and import | load a backup of today's app and compare the two apps side by side | **done** · [split, seams, slices](stage-c.md) · [Journal](stage-c-journal.md) · [Settings, Stats, Habit page](stage-c-screens.md) · [check and repairs on both phones](stage-c-check.md) |
| **D** | reminders, sounds, App Lock | it rings on time; it locks | **done** · [split, lock, slices](stage-d.md) · [reminders](stage-d-reminders.md) · [check and repairs](stage-d-check.md) |
| **E** | log in, sign up, sync, moving a guest's habits into an account | the same habits on the phone and on the website | **done** · [split, shared names, slices](stage-e.md) · [requests and sync](stage-e-sync.md) · [screens](stage-e-screens.md) · [check and repairs](stage-e-check.md) |
| **F** | comparing every screen, speed on both phones, fixing, the release build | the finished app | **done** · [split, slices, your decisions](stage-f.md) · [the walk and the speed](stage-f-compare.md) · [release, clean start, Google Play](stage-f-release.md) · [check and repairs](stage-f-check.md) |

The full brief of each stage is in [stages.md](stages.md). Until Stage F the app is called **Habits Pen (new)** on the phone and sits beside today's app; neither can touch the other's data.

## 3. How One Stage Runs

This holds for **Stages B to F** (K13). Stage A was built one slice per chat.

```text
PLAN  →  BUILD chat 1  →  BUILD chat 2  →  BUILD chat 3  →  CHECK + FIX  →  you use it
```

**A stage has at most five chats.** The plan cuts the work into slices and puts them into **at most 3 BUILD chats**. In a BUILD chat the agent builds its slices one after the other, gets every check green after each one, and comes back to you **once, at the end**, with one report and one set of git commands. CHECK and FIX are one chat too: it looks for mistakes, writes them down, repairs them and reports once.

**Two laptops do this at the same time** (K16). While laptopA builds or checks a stage, laptopB plans the next one or builds what lies under its screens. [two-laptops.md §2](two-laptops.md#2-who-does-what-and-when) has the order, and what each chat has to wait for.

**What you do for each chat, on either laptop:**

1. Get the newest state: `git switch main`, then `git pull --ff-only`.
2. Connect the laptop's phone and unlock it. PLAN needs none. For CHECK + FIX both phones are on laptopA.
3. Open a **fresh chat** in this repository and paste this laptop's next text, exactly as it is.
4. At the end, run the git commands from the report. Then push with `git push origin main`: the other laptop gets the work from there.

### Next: laptopA

Nothing to start: [Stage F's CHECK + FIX](../../logs/work/2026-12/2026-12-28-kotlin-stage-f-check-fix.md) is done, and with it the rebuild. Use Kapp 5.0.0 yourself for a week, then answer questions 2 to 6 of [stage-f.md §6](stage-f.md#6-what-the-owner-decides). The files for Google Play: [play-store-release.md](../../product/play-store-release.md#each-google-play-upload).

### Next: laptopB

Nothing to start: [Stage F's BUILD chat 3](../../logs/work/2026-12/2026-12-28-kotlin-stage-f-chat-3.md) is done, and so is the CHECK + FIX on laptopA. The A01 can go back to laptopB.

### Every text to paste

*Laptop* says where a chat runs (**B** is laptopB). *Model* is a recommendation: you may take Claude Opus 5.6, Claude Sonnet 5.6 or Gemini 4 Neon for any chat, at any depth ([what fits best](two-laptops.md#what-fits-best)). A PLAN chat may add or remove a BUILD chat, at most 3 in a stage, and then changes these lines.

**Stage B: the look, Today and Tiles**

| Chat | Laptop | Model, effort | Paste this |
|---|---|---|---|
| BUILD chat 1 | A | done (Gemini 4 Neon), [repaired](../../logs/work/2026-12/2026-12-23-kotlin-b1-repairs.md) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage B, part BUILD, chat 1.` |
| BUILD chat 2 | A | [done](../../logs/work/2026-12/2026-12-23-kotlin-stage-b-chat-2.md) (Claude Sonnet 5.6) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage B, part BUILD, chat 2.` |
| BUILD chat 3 | A | [done](../../logs/work/2026-12/2026-12-23-kotlin-stage-b-chat-3.md) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage B, part BUILD, chat 3.` |
| CHECK + FIX | A | [done](../../logs/work/2026-12/2026-12-24-kotlin-stage-b-check-fix.md) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage B, part CHECK + FIX.` |
| K7–K10 of the check | A | [done](../../logs/work/2026-12/2026-12-24-kotlin-stage-b-follow-ups.md) | `Read docs/plans/kotlin-android-rebuild/stage-b-check.md and repair K7, K8, K9 and K10. This is laptopA.` |
| The last leftovers | A | [done](../../logs/work/2026-12/2026-12-24-kotlin-stage-b-leftovers.md) | none, nothing to start |

**Stage C: Journal, Stats, Habit page, Settings, backups**

| Chat | Laptop | Model, effort | Paste this |
|---|---|---|---|
| PLAN | **B** | [done](../../logs/work/2026-12/2026-12-24-kotlin-stage-c-plan.md) (Claude Opus 5.6) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage C, part PLAN.` |
| BUILD chat 1 | **B** | [done](../../logs/work/2026-12/2026-12-24-kotlin-stage-c-chat-1.md) (Claude Sonnet 5.6) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage C, part BUILD, chat 1.` |
| BUILD chat 2 | A | [done](../../logs/work/2026-12/2026-12-24-kotlin-stage-c-chat-2.md) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage C, part BUILD, chat 2.` |
| BUILD chat 3 | **B** | [done](../../logs/work/2026-12/2026-12-24-kotlin-stage-c-chat-3.md) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage C, part BUILD, chat 3.` |
| CHECK + FIX | A | [done](../../logs/work/2026-12/2026-12-25-kotlin-stage-c-check-fix.md) (Claude Opus 5.6) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage C, part CHECK + FIX.` |

**Stage D: reminders and App Lock**

| Chat | Laptop | Model, effort | Paste this |
|---|---|---|---|
| PLAN | **B** | [done](../../logs/work/2026-12/2026-12-24-kotlin-stage-d-plan.md) (Claude Opus 5.6) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage D, part PLAN.` |
| BUILD chat 1 | **B**, done on A | [done](../../logs/work/2026-12/2026-12-25-kotlin-stage-d-chat-1.md) (Claude Opus 5.6) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage D, part BUILD, chat 1.` |
| BUILD chat 2 | A | [done](../../logs/work/2026-12/2026-12-25-kotlin-stage-d-chat-2.md) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage D, part BUILD, chat 2.` |
| CHECK + FIX | A | [done](../../logs/work/2026-12/2026-12-25-kotlin-stage-d-check-fix.md) (GPT-6.3 Astra, finished by Claude Opus 5.6) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage D, part CHECK + FIX.` |

**Stage E: accounts and sync**

| Chat | Laptop | Model, effort | Paste this |
|---|---|---|---|
| PLAN | **B**, done on A | [done](../../logs/work/2026-12/2026-12-25-kotlin-stage-e-plan.md) (Claude Opus 5.6) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage E, part PLAN.` |
| BUILD chat 1 | **B** | [done](../../logs/work/2026-12/2026-12-25-kotlin-stage-e-chat-1.md) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage E, part BUILD, chat 1.` |
| BUILD chat 2 | A | [done](../../logs/work/2026-12/2026-12-25-kotlin-stage-e-chat-2.md) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage E, part BUILD, chat 2.` |
| BUILD chat 3 | **B** | [done](../../logs/work/2026-12/2026-12-25-kotlin-stage-e-chat-3.md) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage E, part BUILD, chat 3.` |
| CHECK + FIX | A | [done](../../logs/work/2026-12/2026-12-26-kotlin-stage-e-check-fix.md) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage E, part CHECK + FIX.` |

**Stage F: compare, speed up, release**

| Chat | Laptop | Model, effort | Paste this |
|---|---|---|---|
| PLAN | **B** | [done](../../logs/work/2026-12/2026-12-25-kotlin-stage-f-plan.md) (Claude Opus 5.6) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage F, part PLAN.` |
| BUILD chat 1 | A | [done](../../logs/work/2026-12/2026-12-26-kotlin-stage-f-chat-1.md) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage F, part BUILD, chat 1.` |
| BUILD chat 2 | **B** | [done](../../logs/work/2026-12/2026-12-26-kotlin-stage-f-chat-2.md) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage F, part BUILD, chat 2.` |
| BUILD chat 3 | **B** | [done](../../logs/work/2026-12/2026-12-28-kotlin-stage-f-chat-3.md) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage F, part BUILD, chat 3.` |
| CHECK + FIX | A | [done](../../logs/work/2026-12/2026-12-28-kotlin-stage-f-check-fix.md) (GPT-6.3 Astra, finished by Claude Opus 5.6) | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage F, part CHECK + FIX.` |

**If a chat stops before its end** (out of room, the PC restarted, or you change the model), don't commit. Open a fresh chat on the same laptop and paste its text again with this sentence behind it:

```text
The last chat stopped before the end. Look at the work log and the changed files, and go on from there.
```

**If something looks wrong while you use the app,** say it in your own words in the CHECK + FIX chat, or in a chat of its own; you don't need the technical name.

---

## 4. Rules for Every Session

For the model that reads this. They come on top of the repository's [AGENTS.md](../../../AGENTS.md), which always applies.

1. **Never commit, merge, push, deploy or delete a branch.** Start from `main` on **one new branch per chat** (`docs/kotlin-stage-c-plan`, `feat/kotlin-b1-look-and-frame`, `fix/kotlin-stage-b-check`), which holds all its slices; leave the changes in the working tree, and end with one suggested commit message and the owner's PowerShell commands in **one single code block** (add, commit, merge, delete the branch; K18). Before the branch and before the report comes the look at GitHub of [two-laptops.md §5](two-laptops.md#5-start-finish-join).
2. **Only what Flutter `4.1.0+42` does** (K10). Not on the parity list ([01 §6](01-charter-and-parity.md#6-parity-inventory)) means not built, not planned, not asked about. Widgets, the watch, new animations and other ideas go nowhere near this work.
3. **Start fresh** (K11, [ADR 0014](adr/0014-start-fresh.md)). No code that reads the Flutter app's files on the phone, except its backup files.
4. **Read the source before writing.** The Flutter code in `frontends/mobile/lib/` is the reference for behaviour, texts, sizes and timings; the server code in `backend/app/` for limits and answers. Never guess, never invent a text. `frontends/mobile/` is read, never edited.
5. **Decisions already made are not asked again:** the K-table in [01 §1](01-charter-and-parity.md#1-charter), the C-choices at the end of each document, and [decisions-ui-and-product.md](../../trackers/decisions-ui-and-product.md). A real product question that none of them answers goes to the owner in plain words, with a recommendation. Technical choices are yours.
6. **The code rules are [02b](02b-coding-standards-and-slop-ban.md).** Every rule there has an automatic check. No skipped tests, no silenced warnings without a reason, no layers that only pass calls on.
7. **Words come from [GLOSSARY.md](../../../GLOSSARY.md)**: Habit, Routine, Group, Tile, Completed section, Edit layout. ADRs and glossary entries are never rewritten; a changed decision gets a new ADR.
8. **Scoring never changes.** `shared/scoring-cases.json` is generated, never edited by hand.
9. **Documents stay under 400 lines** and say each thing once, linking instead of copying.
10. **Light on the PC** (16 GB): one heavy job at a time; Robolectric tests one fork at a time.
11. **Stay in the Kotlin folder, or say so (K15).** The new app lives in `frontends/android/` of this same repository; its documents in `docs/`. If the work changes anything in `backend/`, `frontends/browser/`, `frontends/mobile/`, `shared/`, `scripts/`, `deploy/` or `.github/`, the report starts with a warning: which files, which pipeline jobs they touch, whether one can fail, and what goes live with the next push. Nothing outside changed: say that in one line.
12. **Finish properly:** the work log (`docs/logs/work/YYYY-MM/`), your laptop's *Next* block in §3, and any document the work made wrong. The stage's row in §2, and *done* in its table in §3, are written by its PLAN chat and its CHECK + FIX chat only.
13. **Write in your own laptop's modules** (K16). The chat's row in §3 says which laptop this is, and [two-laptops.md §4](two-laptops.md#4-whose-module-is-whose) which modules it writes. Something small that is missing in the other's goes into a new file; what is there isn't changed, renamed or moved.

14. **Say Kapp and Fapp, and work only on Kapp** (K22, 25 Dec 2026). Kapp is the Kotlin app (`frontends/android/`, `5.0.0`), Fapp the Flutter app (`frontends/mobile/`). Everything told to the owner uses these names with the version, never *"today's app"* or *"the new app"*; older documents that say so mean Fapp and Kapp. Fapp is only read as the reference: never changed, built or released, also not for a repair.

**The owner is learning.** They know how an app should behave but not the languages and frameworks. So every report, one per chat, ends with a short part called **"What this was"**: what was built in plain words, one or two new terms explained with an example from this app, and the one file worth opening first. No lecture, at most ten lines.

---

## 5. What Each Chat Must Do

### PLAN

1. Read the stage's brief in [stages.md](stages.md) and every document and source file it names.
2. Write `stage-<letter>.md` (two files if it passes 400 lines). It holds:
   - what the brief asks to be decided, with exact behaviour, texts, sizes and states taken from the Flutter source;
   - the **slices**: 3 to 8 pieces, each leaving an app that starts, grouped into **at most 3 BUILD chats**, in an order that needs nothing from a later chat, with the branch name of each chat. Which chat builds what, and on which laptop, is in [two-laptops.md §2](two-laptops.md#2-who-does-what-and-when); if the source shows that it should be cut differently, correct it there and say so. For each slice: what to read (at most three documents), which modules and files it owns (one laptop's only), each file it must touch in the other laptop's modules, which tests must pass, and what the owner can see on the phone afterwards. What a later chat on the other laptop needs from it is named exactly: functions, types, texts. **Any of the three models must be able to build it from the plan** without asking what is meant.
3. Where the older documents are wrong or missing something, correct them in the same change.
4. Put this laptop's next text into its block in §3, and the stage's row in §2.
5. No Kotlin code.

### BUILD (one chat, several slices)

1. Read the chat's row and its first slice in `stage-<letter>.md`, and [02b](02b-coding-standards-and-slop-ban.md). Read a slice's documents when its turn comes, not all at the start.
2. **For each slice, in order:**
   1. build only what the slice lists, with its tests;
   2. run `./gradlew check` in `frontends/android/`. **Nothing red is carried into the next slice;**
   3. install the `preview` build on a connected test phone, open it, and use what was built;
   4. add the slice to the chat's one work log, with what was checked, the last lines of `check`, and a line ***Next:*** with the exact next step. This is what a new chat, perhaps with another model, reads if this one stops.
3. **Don't come back to the owner between slices.** A mistake in the plan that is only technical: correct the plan, note it, go on. Stop early only when a question about how the app should behave can't be answered from the source or the decisions, when going on could cost data, or when a slice can't be made green.
4. **After the last slice, by hand on the phone: what `check` can't see.** Most of these were wrong once while `check` was green. Each gets a line in the log: what was done, what happened.
   - every sheet slides in and out, also when it is closed half-way, and with the keyboard open;
   - a swipe let go half-way, one flicked back, one long drag over several pages, a tap on a far tab: each ends where today's app ends;
   - Back closes what is open first, and does nothing before it is pressed;
   - toasts come and go, and their Undo works;
   - the last row can be reached above the tab bar, with Android's gestures and with its three buttons;
   - Reduce motion and *Remove animations*; the app closed by Android and opened again.
5. **Then the whole result on every phone that is connected** (one is enough), with screenshots next to the same screens of today's app, and the measurements the plan asks for. What only the other phone can show is listed under *Not run*. This laptop's next text goes into its block in §3.
6. **One report:** what the owner can try now, what was checked and what wasn't, one commit message, one set of commands.

### CHECK + FIX (one chat)

**First CHECK, without changing the app's code:**

1. Read the stage's plan, its changes in git, and the brief's *Look hardest at* list.
2. Try to break it: run the app on both phones, beginning with what the BUILD logs list under *Not run* and *Not proven*; write the tests that are missing, compare every parity row of the stage with the Flutter app and its source.
3. Write `stage-<letter>-check.md`: findings as **must fix**, **should fix** and **small**, each with the file and line, how to see it happen, and the fix proposed. **The list is complete before the first repair,** so nothing is made smaller because it is hard to fix.

**Then FIX:**

4. Repair every *must fix*, and every *should fix* unless the answer is "no, because…". Each fix comes with a test that failed before. A mistake in the plan is corrected in the plan too.
5. Run every check again and look at the repaired places on both phones. Write the outcome under each finding.
6. End with one sentence: is the stage good enough to go on? If yes, set its status in §2 and laptopA's next text in §3.

---

## 6. Where Things Are Written

| Question | Document |
|---|---|
| What must the app do? The parity list, the owner's decisions | [01](01-charter-and-parity.md) |
| Which laptop does what and when, whose module is whose, how the two are joined, which model fits, setting up laptopB | [two-laptops.md](two-laptops.md) |
| Which modules exist, what runs where, which libraries | [02](02-system-architecture.md) |
| How code must look, and what checks it | [02b](02b-coding-standards-and-slop-ban.md) |
| Habits, days, texts, limits as Kotlin types | [03](03-domain-core-spec.md) |
| Scores, streaks, weekday changes, Routines, Groups | [03b](03b-domain-rules-spec.md) |
| The database, wiping, the copy in memory | [04](04-persistence-and-upgrade.md) |
| Backup, restore, CSV, import | [04b](04b-backup-export-import.md) |
| Accounts, guest moves, one write at a time | [04c](04c-accounts-writes-and-privacy.md) |
| Stage A: its slices, and what each one must prove | [stage-a.md](stage-a.md) |
| Stage B: the look, icons, controls, movement, speed rules, the frame, screenshot tests, slices | [stage-b.md](stage-b.md) |
| Stage B: what Today, Tiles, the editors and Welcome do | [stage-b-screens.md](stage-b-screens.md) |
| Stage B: what the check found and how it was repaired | [stage-b-check.md](stage-b-check.md) |
| Stage C: who builds what, the names shared between its chats, slices | [stage-c.md](stage-c.md) |
| Stage C: what the check found and how it was repaired | [stage-c-check.md](stage-c-check.md) |
| Stage C: what the Journal does | [stage-c-journal.md](stage-c-journal.md) |
| Stage C: what Settings, Stats and the Habit page do | [stage-c-screens.md](stage-c-screens.md) |
| Stage D: who builds what, App Lock, the tap on a notification, slices | [stage-d.md](stage-d.md) |
| Stage D: what rings and when, sounds, permissions, the Notifications page | [stage-d-reminders.md](stage-d-reminders.md) |
| Stage D: what the check found and how it was repaired | [stage-d-check.md](stage-d-check.md) |
| Stage E: who builds what, the names shared between its chats, slices | [stage-e.md](stage-e.md) |
| Stage E: every request, when it syncs, one round, a guest's move, the live test | [stage-e-sync.md](stage-e-sync.md) |
| Stage E: what the log-in and account screens do | [stage-e-screens.md](stage-e-screens.md) |
| Stage E findings, phone checks and repairs | [stage-e-check.md](stage-e-check.md) |
| Stage F: who builds what, slices, what the owner decides | [stage-f.md](stage-f.md) |
| Stage F: how every screen is compared, how speed is measured, what passes | [stage-f-compare.md](stage-f-compare.md) |
| Stage F: signing, what is in the app file, the clean start over the old app, pipeline, Google Play | [stage-f-release.md](stage-f-release.md) |
| Stage F: what the check found and how it was repaired | [stage-f-check.md](stage-f-check.md) |
| Versions, checks, phone script and CI of the Kotlin project | [stage-a-setup.md](stage-a-setup.md) |
| Why something was decided | [adr/](adr/) |
| What waits for later | [after-the-first-version.md](after-the-first-version.md) |
| How the server works, for a beginner | [backend-overview-for-learning.md](../../architecture/backend-overview-for-learning.md) |

The older documents name documents that were never written. Read them as: *design* or *navigation document* → [stage-b.md](stage-b.md); *reminders document* → [stage-d-reminders.md](stage-d-reminders.md); *security document* → [stage-d.md §4](stage-d.md#4-app-lock-ac-06-the-lock-in-st-05-and-gu-02) (sign-in: [04 §6](04-persistence-and-upgrade.md#6-where-the-sign-in-is-kept-keystoresessionstore--sessionstore)); *sync document* → [stage-e-sync.md](stage-e-sync.md); *testing*, *performance* and *build-and-CI document* → [stage-a-setup.md](stage-a-setup.md) for the tools, [stage-b.md §6 and §8](stage-b.md#6-movement-and-speed) for speed rules and screenshots, [stage-f-compare.md](stage-f-compare.md) for speed on the phones, [stage-f-release.md](stage-f-release.md) for the release and its pipeline.

## 7. Words You Will Meet

| Word | What it is here |
|---|---|
| **Kotlin** | the language the new app is written in. The old one is written in Dart |
| **Jetpack Compose** | Google's toolkit for drawing screens in Kotlin. Its counterpart in the old app is Flutter |
| **Gradle** | the program that turns the code into an app file and runs the checks |
| **Module** | a folder of code with a fence around it. `:core:domain` holds the scoring rules and can't even see the screens |
| **SQLite** | the small database inside the app, one file on the phone: `habits.db` |
| **ViewModel** | the part that prepares what a screen shows, so the screen only draws |
| **Test** | a small program that checks another one, for example "3 of 4 habits done gives 75" |
| **ADR** | a one-page note: what was decided, and why |
| **Slice** | a small piece of building that ends with an app that starts and all checks green. A BUILD chat does two or three |
