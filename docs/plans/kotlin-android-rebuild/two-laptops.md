# Kotlin Android Rebuild: Two Laptops at Once

Written 23 Dec 2026 · owner decisions **K16** (two laptops at the same time) and **K17** (the owner picks the model) · in force from Stage B, BUILD chat 3.

Two laptops build this app at the same time. This file says who does what, how the two meet, and what keeps the work good whichever model does it. The owner needs §1 to §3 and §5, and §8 once. Agents need all of it. How a stage runs and the texts to paste stay in the [README](README.md).

| | laptopA | laptopB |
|---|---|---|
| Phone | Galaxy A15, `RF8WC04AAZY` | Galaxy A01, `R9PN108PDGJ` |
| Does | most screens, and every CHECK + FIX | the plans, what lies under the screens, Settings and Stats |

**Which laptop am I on?** Every chat belongs to one laptop (README §3, column *Laptop*), so the text you paste already says it. If a chat has to run on the other one, add the sentence *"This is laptopA."* or *"This is laptopB."*

---

## 1. The Idea in Five Lines

1. **Each laptop has its own parts of the app** (§4). Nobody writes in a part the other one is working on.
2. **They meet in one place only:** `main` on GitHub. Fetch it before a chat, push to it after a chat.
3. **One chat at a time on each laptop,** each on its own branch. Never both laptops on one branch.
4. **After the two have met, everything is checked again** before it goes on (§5).
5. **The plan, the tests and the log carry the work, not the chat.** So another model can go on at any point (§7).

---

## 2. Who Does What, and When

laptopB is always one step ahead: while laptopA builds or checks a stage, laptopB plans the next one or builds what lies under its screens.

| Round | laptopA | laptopB |
|---|---|---|
| **1** | **Stage B · BUILD chat 3**<br>Today, Welcome | set-up (§8), then **Stage C · PLAN** |
| **2** | *goes on: it is the biggest chat of all* | **Stage C · BUILD chat 1**<br>under the screens: journal storage, backup, restore, export, import; the doors between the screens of chats 2 and 3<br>*needs: C PLAN* |
| **3** | **Stage B · CHECK + FIX**<br>*needs: B BUILD 3* | **Stage D · PLAN** |
| **4** | **Stage C · BUILD chat 2**<br>the Journal<br>*needs: B CHECK + FIX, C BUILD 1* | **Stage C · BUILD chat 3**<br>Settings with its backup and import pages, Stats, the Habit page<br>*needs: B CHECK + FIX, C BUILD 1* |
| **5** | **Stage C · CHECK + FIX**<br>*needs: C BUILD 2 and 3* | **Stage E · PLAN** |
| **6** | **Stage D · BUILD chat 2**<br>App Lock, the lock screen, what a tap on a notification opens<br>*needs: D PLAN, C BUILD 2 and 3* | **Stage D · BUILD chat 1**<br>reminders, sounds, vibrations, the Notifications page<br>*needs: D PLAN, C BUILD 3* |
| **7** | **Stage D · CHECK + FIX**<br>*needs: D BUILD 1 and 2, C CHECK + FIX* | **Stage E · BUILD chat 1**<br>under the screens: requests to the server, sync, moving a guest<br>*needs: E PLAN, D BUILD 1, C CHECK + FIX* |
| **8** | **Stage E · BUILD chat 2**<br>log in, sign up, reset code, Welcome back<br>*needs: E BUILD 1, D CHECK + FIX* | **Stage E · BUILD chat 3**<br>account pages, devices, activity, AI & MCP<br>*needs: E BUILD 1, D CHECK + FIX* |
| **9** | **Stage E · CHECK + FIX**<br>*needs: E BUILD 2 and 3* | **Stage F · PLAN** |
| **10** | **Stage F · BUILD chat 1**<br>both apps measured and compared on the A15, repairs<br>*needs: F PLAN, E CHECK + FIX* | **Stage F · BUILD chat 2**<br>the release build, the clean start over the old app, pipeline, Google Play papers<br>*needs: the same* |
| **11** | — | **Stage F · BUILD chat 3**<br>both apps measured and compared on the A01, repairs<br>*needs: F BUILD 1 and 2* |
| **12** | **Stage F · CHECK + FIX**<br>*needs: F BUILD 3, and the owner's answer to question 1 of [stage-f.md §6](stage-f.md#6-what-the-owner-decides)* | — |

**This is an order, not a timetable.** A chat may start as soon as everything it *needs* is in `main` on GitHub.

- **A laptop that is done early goes on with its own next chat** if that chat's *needs* are met. If they aren't: laptopB takes its next PLAN, laptopA its next BUILD chat that can start. A chat from the other column only when the owner says so, because the other laptop may be doing it.
- **Only one laptop can work** (the other is away, or the model's limit is used up): take the table from top to bottom, both columns. Nothing else changes.

**Which rows go where** (IDs from [01 §6](01-charter-and-parity.md#6-parity-inventory)). The PLAN chat of a stage may move a row, and then corrects this table. *Size* compares with Stage B's chat 2, counted in lines of the Flutter code to be rebuilt.

| Chat | Laptop | Rows | Size |
|---|---|---|---|
| C BUILD 1 | B | SY-07, GU-01, the storage of J-01 to J-06, everything of GU-06, GU-07 and ST-06 that isn't a screen; the *seams* ([stage-c.md §3](stage-c.md#3-the-seams-named-exactly)), also in laptopA's modules while no chat is open there | about the same: little code, many tests |
| C BUILD 2 | A | J-01 to J-06, T-15 | the same |
| C BUILD 3 | B | ST-01, ST-03, ST-08, ST-06 for guests, GU-02, GU-06, GU-07, then S-01 to S-05, H-01 to H-05, T-13 | a third more |
| D BUILD 1 | B | R-01 to R-05, ST-04, the previews of E-05; for these also named files of `:feature:tiles` ([stage-d.md §3.2](stage-d.md#32-who-writes-where)) | a third |
| D BUILD 2 | A | AC-06, SH-15, the lock in ST-05 and GU-02 | small |
| E BUILD 1 | B | SY-02 to SY-06, the data side of GU-03 to GU-05 | half, and the riskiest of all |
| E BUILD 2 | A | AC-02 to AC-05, AC-07, T-19, the screens of GU-03 to GU-05 | three quarters |
| E BUILD 3 | B | ST-02, ST-07, the rest of ST-05 and ST-06 | two thirds |
| F BUILD 1 | A | every row once more on the A15; may repair in laptopB's modules ([stage-f.md §3](stage-f.md#3-who-writes-where)) | little code, many hours on the phone |
| F BUILD 2 | B | no row; named files of `:app` | a third |
| F BUILD 3 | B | every row once more on the A01; may repair in laptopA's modules | as F BUILD 1, smaller |

---

## 3. The Phones

- **A BUILD chat uses the phones that are connected,** and one is enough. What only the other phone can show is written into the log under *Not run*, and CHECK + FIX starts with it.
- **For each CHECK + FIX the A01 comes to laptopA** for that one chat, because a repair has to be seen on the phone that showed the fault. laptopB's work in those rounds (3, 5, 7, 9) needs no phone, and in round 12 it has none.
- **A tip for the start:** laptopB needs no phone before round 4. If the A01 stays on laptopA until Stage B is checked, chat 3 can look at both phones as its plan asks, and nothing has to be caught up.
- **Both laptops sign the test app with the same test key** (§8), so either can update it on either phone without deleting anything. *"Signed with a different key"* means that the key wasn't copied.
- The first time a phone meets a laptop, unlock it and tap **Allow USB debugging**, with *Always allow*. The A01 has a PIN: unlock it before the chat starts.
- Never uninstall or clear today's app on either phone, nor Habits Pen (new) on the A15. Fresh starts are tried on the A01. **One exception, only with the owner's yes:** the last step of Stage F's CHECK + FIX installs the release over it on both phones, and puts it back afterwards ([stage-f-release.md §6](stage-f-release.md#6-installed-over-fapp-in-check--fix)).

---

## 4. Whose Module Is Whose

**One writer for each module.** The list covers every module of [02 §2](02-system-architecture.md#2-module-tree) except `:tooling:lint-rules`, which is open to both, like `build-logic` (§6).

| laptopA writes | laptopB writes |
|---|---|
| `:core:designsystem`, `:core:ui`, `:core:testing-android` | `:core:model`, `:core:domain`, `:core:database`, `:core:data`, `:core:testing` |
| `:feature:today`, `:feature:tiles`, `:feature:auth`, `:feature:journal` | `:feature:settings`, `:feature:stats` |
| `:core:security` | `:core:importer`, `:core:sync-protocol`, `:core:network`, `:core:reminders` |
| `:app`, `:benchmark` | |

1. **Something small is missing in the other laptop's module** (a control, a text, one more way to read data): add it yourself, in a **new file**, and leave what is there as it is. The log names it under *For the other laptop*.
2. **Something that is there would have to change:** don't. Work around it inside your own module and write the wish under *For the other laptop*. If it can't wait, stop and tell the owner in one plain sentence.
3. **Never rename, move or re-format** a file, class or function of the other laptop's modules.
4. **Hooking in is open to both:** `:app`, `settings.gradle.kts` and the other files of §6, but only the lines that connect your own module.
5. **CHECK + FIX repairs anywhere in the stage it checks,** and its report names each file of laptopB's it changed. In those rounds laptopB writes plans, or (round 7) modules that aren't part of the stage being checked.
6. **At the start of a chat,** read *For the other laptop* in the newest log of the other laptop, and do what fits this chat.

**Not changed by anybody during a round:** library versions that are already there, the Gradle version, `gradle.properties`, the app's version number (`5.0.0` until Stage F), existing rules of detekt and Lint. New libraries, checks and rows may be added. The monthly update that GitHub proposes waits for a moment when neither laptop has an open chat, and is a chat of its own on laptopA.

---

## 5. Start, Finish, Join

### Start

**You**, on the laptop where the chat will run:

```powershell
git switch main
git pull --ff-only
```

**The agent**, before it changes anything:

1. `git status --short` is empty, and after `git fetch origin` nothing in `origin/main` is missing in `main` (`git rev-list --count main..origin/main` says 0). *Something is missing:* ask the owner for the two lines above. *`main` has more than GitHub:* go on, and remind the owner once that the other laptop can't see that work before it is pushed.
2. Everything the chat *needs* (§2) is in `main`: each of those chats has a log that says *Done*.
3. The last *Kotlin app checks* on GitHub for `main` is green (`gh run list --branch main --limit 1`, then `gh run view <id>`). If it is red, find out why before building on it. A fault in this laptop's modules is repaired first, on the chat's own branch; any other goes to the owner.
4. Now the chat's branch, from `main`.

### Finish

The agent's last step before the report is `git fetch origin`. Two cases:

**Nothing new in `origin/main`** (the usual case). The report ends with the commands you know, plus the line that fetches:

```powershell
git add -A
git commit -m "<suggested commit message>"
git switch main
git pull --ff-only
git merge --no-edit <branch>
git branch -d <branch>
```

**Then you push.** This is your step, and the other laptop can't go on without it:

```powershell
git push origin main
```

GitHub runs every check after each push. The live server is only touched when something that runs there has changed ([deploy_gate.py](../../../scripts/deploy_gate.py)); Kotlin work and documents leave it alone. If the first lines of a report warn about the server or the pipeline, read them before you push.

**The other laptop has pushed in the meantime.** The agent tests the joined state **before** the report, so that you still get one block (K18):

1. It copies the working tree into a temporary folder outside the repository, puts the other laptop's changes from `origin/main` in, and joins files both changed with `git merge-file` (§6). No commit, merge or stash in the repository.
2. It runs `./gradlew check :app:assemblePreview` on that copy. If the other laptop changed anything that goes into the app, it also installs the joined app and looks at each place both worked on. The log gets a line *Joined with …*.
3. **Nothing clashed and everything is green:** you get the same single block as above. `git pull --ff-only` brings the other laptop's work into `main`, and the merge after it makes exactly the state that was tested. Then you push.
4. **The same lines clash:** the two are joined on the chat's branch, never on `main`. You get one block that ends with `git merge --no-edit origin/main` and write **joined** in the same chat, whatever git answered. The agent settles the clash, checks the result, and gives you one last block that adds, commits, merges into `main` and deletes the branch.

### When Something Is in the Way

| What you see | What it means | What to do |
|---|---|---|
| the push is *rejected* | the other laptop pushed a moment ago | write *"push rejected"* in the chat. The agent gives you `git pull --no-rebase --no-edit`, checks the joined state as above, and you push again |
| `git pull --ff-only` says *not possible to fast-forward* | this laptop has finished work that was never pushed, and so has the other | the same |
| a chat has to move to the other laptop half-way | its laptop or its model is used up | commit on its branch with *"chore(mobile): half-way, moves to laptopB"* and `git push -u origin <branch>`. On the other laptop: `git fetch`, `git switch <branch>`, then paste the text with the *"stopped before the end"* sentence of README §3. The first laptop leaves this branch alone from then on |

Never `--force`.

---

## 6. Files Both Laptops Touch

Every finished chat so far changed some of these, so most joins meet here. After the join `check` decides, not the eye.

| File | How to join |
|---|---|
| `settings.gradle.kts`, `app/build.gradle.kts`, `gradle/libs.versions.toml`, `CoverageFloors.kt`, the owner lists in `:tooling:lint-rules` | keep the lines of both sides. The same library in two versions: the one that is already in `main` |
| in `:app`: `AppRoot.kt`, `AppViewModel.kt`, `MainActivity.kt`, `AppGraph.kt`, the manifest, `strings.xml`, `notyet/` | keep the lines of both sides. Each tab is one entry of the same `when`, and a laptop replaces only its own tabs |
| `config/test-counts.properties` | the higher number on every line, and every new line. `check` must be green like that: red means that the join lost tests. Then `.\gradlew.bat check -PupdateTestCounts` writes the real numbers |
| `gradle.lockfile` of a module, `gradle/verification-metadata.xml` | keep the entries of both sides, then the refresh command of [stage-a-setup.md §5](stage-a-setup.md#5-locking-and-checksums). It has to end green |
| pictures in `src/test/screenshots/` | take either side, then `.\gradlew.bat recordRoborazziDebug`, and look at every picture that changed |
| `sampleSnapshot` in `:core:testing-android` | keep both; a value that a picture shows isn't changed |
| [README §3](README.md#3-how-one-stage-runs) | each laptop writes only its own *Next* block. In the table of §2 the PLAN chat and the CHECK + FIX chat write their stage's row, a BUILD chat nothing |
| `frontends/android/AGENTS.md` | the module table: keep the rows of both sides |
| new numbers for decisions (K), told choices (C) and ADRs | **laptopA takes the next even number, laptopB the next odd one.** So the same number never stands for two things |

**No test numbers in any `AGENTS.md`.** They stand in `config/test-counts.properties`, in one place, where a join can be checked.

---

## 7. Any Model, the Same Result

Each chat can be done by **Claude Opus 5.6, Claude Sonnet 5.6 or Gemini 4 Neon**, at the depth the owner picks (K17). An agent doesn't discuss the choice.

**What makes that possible.** *What* to build stands in the stage's plan and in the Flutter source. *Whether it is right* is decided by tests and `check`. *Where it stands* is in the log. If one of these isn't true, a new model has to guess, so it is repaired first.

### What fits best

Advice, from what has happened so far. Chat 1 was built by Gemini: `check` was green, and then nine faults turned up, six of them in things that move (a sheet, the tabs, two swipes, the start animation, the toast). Chat 2 was built by Sonnet, which compared each screen with today's app and repaired the differences itself. That is one chat each, not a proof.

| Work | First choice | Also fine | Better not |
|---|---|---|---|
| PLAN | Opus 5.6, high | Sonnet 5.6, high | Gemini: every later chat follows the plan |
| BUILD, screens and everything that moves | Sonnet 5.6, high | Opus 5.6 | Gemini |
| BUILD, work with fixed answers to compare with (import, export, reading a backup, the shapes of requests) | Sonnet 5.6, high | Gemini 4 Neon, high · Opus 5.6 | |
| BUILD, where data can get lost (restore, wipe, sync, moving a guest) | Opus 5.6, high | Sonnet 5.6, high | Gemini |
| CHECK + FIX | GPT-6.3 Astra, high | Opus 5.6, high | a model that built part of this stage |
| set-up, joining, small documents | Sonnet 5.6, medium | any | |

**Two laptops on one Claude plan use up its weekly limit about twice as fast.** To keep both busy, give Gemini the *fixed answers* slices on laptopB, and keep Claude for what moves and for what can lose data.

### Smaller bites for a lower depth

A slice is the smallest piece that ends with a working app. With a lower depth or a smaller model, paste the same text with this sentence behind it:

```text
Do only the next slice, then report.
```

The next chat takes the slice after it. The branch stays the same, and nothing is committed in between unless you want to.

### Changing the model

- **In the same app:** change it in the model menu and go on.
- **In another app** (Claude Code ↔ Antigravity): a fresh chat in the same folder, the same text, with the *"stopped before the end"* sentence of README §3.
- **The new model starts with** the log, `git status`, and one run of `check`. Red: that is repaired before anything new is written.

### What the log must hold

The same for every model, because the next one reads nothing else:

- after each slice: what is done, the last lines of `check`, how many tests before and after, and a line ***Next:*** with the exact next step;
- for each screen: its picture beside today's app, and what still differs;
- for each thing that moves: what was done on the phone and what happened ([README §5](README.md#build-one-chat-several-slices), step 4);
- *Not run* and *Not proven*, without softening. "Should work" isn't a result;
- *For the other laptop* (§4), if there is anything.

---

## 8. Setting Up laptopB

laptopB already has Claude Code Desktop, Antigravity, Docker, and Node 26 with nvm. **Planning needs only Part 1.** Part 2 has to be finished before Stage C, BUILD chat 1.

### Part 1: by you, a few minutes

This works as soon as laptopA's work is on GitHub. In PowerShell; what is already there is at most updated:

```powershell
winget install -e --id Git.Git
winget install -e --id GitHub.cli
```

Open a new PowerShell window. Log in with the same GitHub account as on laptopA, and answer **yes** when it asks about Git:

```powershell
gh auth login
```

Get the project:

```powershell
git clone https://github.com/habitspen/habitspen.git "$HOME\dev\habitspen-public"
```

Give your commits the same name and address as on laptopA (read from the project's own history):

```powershell
cd "$HOME\dev\habitspen-public"
git config user.name "Habits Pen"
git config user.email "$(git log --author='Habits Pen' -1 --format=%ae)"
```

Open this folder in Claude Code Desktop. From here on laptopB can plan: its next text is in [README §3](README.md#next-laptopb). The downloads of Part 2 can run while that chat works.

### Part 2: with the agent

In a chat of its own, before or after the PLAN chat. Any model can do this:

```text
Read docs/plans/kotlin-android-rebuild/two-laptops.md and do §8, Part 2: get laptopB ready.
```

The agent looks at what is missing, gives the owner each command it can't run itself, and ends with the proof.

| What | How | Why |
|---|---|---|
| Java 21 | `winget install -e --id EclipseAdoptium.Temurin.21.JDK` | Gradle runs the build on exactly this version and doesn't fetch it by itself |
| Android Studio | `winget install -e --id Google.AndroidStudio`; open it once, choose **Standard**, accept the licences | brings the Android SDK to `%LOCALAPPDATA%\Android\Sdk`. Platform 37.1 and build tools 36.0.0 come with the first build |
| `ANDROID_HOME`, and `adb` on the path | set `ANDROID_HOME` to that folder and add its `platform-tools` to the user's `Path`; new window | without it `check` doesn't find the SDK in a fresh copy |
| Long file paths | as administrator: `Set-ItemProperty 'HKLM:\SYSTEM\CurrentControlSet\Control\FileSystem' -Name LongPathsEnabled -Value 1` | some build files have paths longer than Windows' old limit of 260 characters. laptopA has it on |
| Python 3.12 or newer | `winget install -e --id Python.Python.3.14` | the sample backup and the icon script |
| The two test keys | from laptopA's `%USERPROFILE%\.android\` copy `debug.keystore` and `habitspen-phone-test.jks` into the same folder on laptopB, on a USB stick. Replace a `debug.keystore` that is already there | both laptops can then update the apps on both phones |
| Your own rules for all projects | copy `%USERPROFILE%\.claude\CLAUDE.md` and the folder `%USERPROFILE%\.claude\skills\cleanup` the same way, but not its `state` folder, which describes laptopA's disk | so agents behave the same on both, and `/cleanup` works there too |

**The proof,** in this order:

1. In `frontends\android`: `.\gradlew.bat check` is green, with at least the numbers in `config/test-counts.properties`. The first run downloads a lot.
2. As soon as the A01 is there: `powershell -ExecutionPolicy Bypass -File frontends\android\tool\install_phone_build.ps1 -Serial R9PN108PDGJ` ends with *Launched Habits Pen (new) cleanly*.
3. The result stands in a short work log, with laptopB's memory and free disk space.

**Memory.** laptopA has 16 GB and builds with the project's settings when little else is open. If laptopB has less, put `org.gradle.workers.max=1` into `%USERPROFILE%\.gradle\gradle.properties`: that file wins over the project's and stays on that laptop. Close Docker Desktop until Stage E.

### Later, when a chat needs it

| Before | Also needed |
|---|---|
| Stage C, BUILD chat 1 | Flutter 3.50.4 (the version CI uses), for the small script that saves Flutter's own answers ([04 §10](04-persistence-and-upgrade.md#10-tests-and-checks)) |
| Stage E, BUILD chat 1 | Docker running, `uv` (`winget install -e --id astral-sh.uv --version 0.13.9`), and `test-accounts.local.md` copied from laptopA on the USB stick. It is never committed |
| work on the website, not part of this plan | `nvm install 24`, `nvm use 24`. Kotlin work doesn't use Node, so 26 does no harm |

**Never copied to laptopB:** the upload key for Google Play and its `key.properties`, the SSH keys of the server, anything from GitHub's secrets. laptopB signs no release and doesn't touch the server.

---

## 9. Choices Told (object if you disagree)

| ID | Choice |
|---|---|
| **C24** | The laptops meet in `main`, without pull requests. It is fewer steps for you, and GitHub checks every push anyway. |
| **C25** | The A01 comes to laptopA for each CHECK + FIX. All checking on one laptop means one list of faults, and a repair is seen on both phones at once. |
| **C26** | In Stage C, laptopA builds the Journal, and laptopB builds Settings, Stats and the Habit page. That makes three chats of about the size Sonnet has already managed. |
| **C27** | Test numbers are taken out of the two `AGENTS.md` files. Every chat changed them, so every join would have clashed there. |
