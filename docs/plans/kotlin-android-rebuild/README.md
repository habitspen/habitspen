# Kotlin Android Rebuild: The Playbook

This replaces the "12-Step Opus Playbook" (written before 20 Dec 2026). Rewritten 22 Dec 2026 for three owner decisions: the first Kotlin app does **only what today's app does** (K10), it **starts fresh** with no upgrade from the old app (K11), and the owner wants to see things run and learn from them.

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
| **B** | the look, the tab bar, Welcome, Today, Tiles, both editors | use it every day without an account | **next, part PLAN** |
| **C** | Journal, Stats, Habit page, Settings, backup and import | load a backup of today's app and compare the two apps side by side | — |
| **D** | reminders, sounds, App Lock | it rings on time; it locks | — |
| **E** | log in, sign up, sync, moving a guest's habits into an account | the same habits on the phone and on the website | — |
| **F** | comparing every screen, speed on both phones, fixing, the release build | the finished app | — |

The full brief of each stage is in [stages.md](stages.md). Until Stage F the app is called **Habits Pen (new)** on the phone and sits beside today's app; neither can touch the other's data.

## 3. How One Stage Runs

```text
PLAN  (Opus)  →  BUILD  (Gemini, one slice at a time)  →  CHECK  (Astra)  →  FIX  →  you try it
```

Open a **fresh session** for every part, in this repository, and paste one line. Replace the letter and the number.

| Part | Model, effort | Paste this |
|---|---|---|
| **PLAN** | Claude Opus, high | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage A, part PLAN.` |
| **BUILD** | Gemini 4 Neon | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage A, part BUILD, slice A1.` |
| **CHECK** | GPT-6.3 Astra, high | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage A, part CHECK.` |
| **FIX** | the model that built it; Opus when the plan itself was wrong | `Read docs/plans/kotlin-android-rebuild/README.md and do Stage A, part FIX.` |

After each part you commit and merge with the commands from the report, then start the next one. If something looks wrong while you try the app, say it in your own words in the FIX session; you don't need the technical name.

**Next line to paste:** `Read docs/plans/kotlin-android-rebuild/README.md and do Stage B, part PLAN.`

Stage A combined CHECK and FIX in that order on one branch at the owner’s request. For Stage B, plan the slices first. Each build session needs a test phone connected and updates the next line here.

---

## 4. Rules for Every Session

For the model that reads this. They come on top of the repository's [AGENTS.md](../../../AGENTS.md), which always applies.

1. **Never commit, merge, push, deploy or delete a branch.** Start from `main` on a new branch per part or slice (`docs/kotlin-stage-a`, `feat/kotlin-a1-project`), leave the changes in the working tree, and end with the suggested commit message and the owner's PowerShell commands.
2. **Only what Flutter `4.1.0+42` does** (K10). Not on the parity list ([01 §6](01-charter-and-parity.md#6-parity-inventory)) means not built, not planned, not asked about. Widgets, the watch, new animations and other ideas go nowhere near this work.
3. **Start fresh** (K11, [ADR 0014](adr/0014-start-fresh.md)). No code that reads the Flutter app's files on the phone, except its backup files.
4. **Read the source before writing.** The Flutter code in `frontends/mobile/lib/` is the reference for behaviour, texts, sizes and timings; the server code in `backend/app/` for limits and answers. Never guess, never invent a text. `frontends/mobile/` is read, never edited.
5. **Decisions already made are not asked again:** the K-table in [01 §1](01-charter-and-parity.md#1-charter), the C-choices at the end of each document, and [decisions-ui-and-product.md](../../trackers/decisions-ui-and-product.md). A real product question that none of them answers goes to the owner in plain words, with a recommendation. Technical choices are yours.
6. **The code rules are [02b](02b-coding-standards-and-slop-ban.md).** Every rule there has an automatic check. No skipped tests, no silenced warnings without a reason, no layers that only pass calls on.
7. **Words come from [GLOSSARY.md](../../../GLOSSARY.md)**: Habit, Routine, Group, Tile, Completed section, Edit layout. ADRs and glossary entries are never rewritten; a changed decision gets a new ADR.
8. **Scoring never changes.** `shared/scoring-cases.json` is generated, never edited by hand.
9. **Documents stay under 400 lines** and say each thing once, linking instead of copying.
10. **Light on the PC** (16 GB): one heavy job at a time; Robolectric tests one fork at a time.
11. **Finish properly:** the work log (`docs/logs/work/YYYY-MM/`), the stage table in §2, and any document the work made wrong.

**The owner is learning.** They know how an app should behave but not the languages and frameworks. So every report ends with a short part called **"What this was"**: what was built in plain words, one or two new terms explained with an example from this app, and the one file worth opening first. No lecture, at most ten lines.

---

## 5. What Each Part Must Do

### PLAN

1. Read the stage's brief in [stages.md](stages.md) and every document and source file it names.
2. Write `stage-<letter>.md` (two files if it passes 400 lines). It holds:
   - what the brief asks to be decided, with exact behaviour, texts, sizes and states taken from the Flutter source;
   - the **slices**: 3 to 8 pieces, each small enough for one session and each leaving an app that starts. For each slice: what to read (at most three documents), which modules and files it owns, which tests must pass, and what the owner can see on the phone afterwards.
3. Where the older documents are wrong or missing something, correct them in the same change.
4. No Kotlin code.

### BUILD (one slice)

1. Read the slice in `stage-<letter>.md`, the documents it names, and [02b](02b-coding-standards-and-slop-ban.md).
2. Build only what the slice lists, with its tests.
3. Run `./gradlew check` in `frontends/android/`. Nothing is handed over red.
4. Install the `preview` build on the connected test phone (A15 or A01), open it, use what was built, and take a screenshot next to the same screen of today's app when there is one.
5. If the plan turns out wrong, stop and say so. Don't build something else quietly.

### CHECK

1. Read the stage's plan, its slices' changes in git, and the brief's *Look hardest at* list.
2. Try to break it: run the app on both phones, write the tests that are missing, compare every parity row of the stage with the Flutter app and its source.
3. Write `stage-<letter>-check.md`: findings as **must fix**, **should fix** and **small**, each with the file and line, how to see it happen, and the fix proposed. Add tests; don't change the app's code.
4. End with one sentence: is the stage good enough to go on?

### FIX

1. Repair every *must fix*, and every *should fix* unless the answer is "no, because…". Each fix comes with a test that failed before.
2. Write the outcome under each finding in the check file.
3. Set the stage's status in §2 when nothing is left, and put the next line to paste in §3.

---

## 6. Where Things Are Written

| Question | Document |
|---|---|
| What must the app do? The parity list, the owner's decisions | [01](01-charter-and-parity.md) |
| Which modules exist, what runs where, which libraries | [02](02-system-architecture.md) |
| How code must look, and what checks it | [02b](02b-coding-standards-and-slop-ban.md) |
| Habits, days, texts, limits as Kotlin types | [03](03-domain-core-spec.md) |
| Scores, streaks, weekday changes, Routines, Groups | [03b](03b-domain-rules-spec.md) |
| The database, wiping, the copy in memory | [04](04-persistence-and-upgrade.md) |
| Backup, restore, CSV, import | [04b](04b-backup-export-import.md) |
| Accounts, guest moves, one write at a time | [04c](04c-accounts-writes-and-privacy.md) |
| Stage A: its slices, and what each one must prove | [stage-a.md](stage-a.md) |
| Versions, checks, phone script and CI of the Kotlin project | [stage-a-setup.md](stage-a-setup.md) |
| Why something was decided | [adr/](adr/) |
| What waits for later | [after-the-first-version.md](after-the-first-version.md) |
| How the server works, for a beginner | [backend-overview-for-learning.md](../../architecture/backend-overview-for-learning.md) |

The older documents name documents that were never written. Read them as: *design* or *navigation document* → Stage B's plan; *reminders* and *security document* → Stage D's (sign-in: Stage E's); *sync document* → Stage E's; *testing*, *performance* and *build-and-CI document* → [stage-a-setup.md](stage-a-setup.md) for the tools, Stage F's for the phones and the release.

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
| **Slice** | one session's worth of building, ending with an app that starts |
