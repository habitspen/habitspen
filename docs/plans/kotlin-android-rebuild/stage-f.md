# Stage F: Compare, Speed Up, Release, in eight slices

Written 25 Dec 2026 from the [brief](stages.md#stage-f--compare-speed-up-release). This file holds the split, who writes where, the slices, what proves them, and what the owner decides. How the two apps are compared and measured is in [stage-f-compare.md](stage-f-compare.md); the release build, the clean start over the old app, the pipeline and Google Play are in [stage-f-release.md](stage-f-release.md).

**Kapp** is the Kotlin app (`frontends/android/`, `5.0.0`), **Fapp** the Flutter app (`frontends/mobile/`) as it is installed on the phones: `4.1.2` on the A15, `4.1.0` on the A01. Fapp is measured and looked at, never changed, built or released (K22).

**At the end of the stage** Kapp has been compared with Fapp row by row, is at least as smooth, and one command of the owner makes the file for Google Play. Nothing is published by this stage: that is the owner's step (§6).

**Written ahead.** When this was planned, Stage D's CHECK + FIX and Stage E's chats 2 and 3 were not built yet. Each chat first compares the names used here with the code. Something technical that changed is corrected in this plan, noted in the log, and the chat goes on.

---

## 1. Three Build Chats

| Chat | Laptop | Branch | Slices | What the owner sees at the end |
|---|---|---|---|---|
| **1 · Speed, and the walk on the A15** | A | `feat/kotlin-f1-speed` | F1 the measuring tool, both apps on the A15 · F2 faster start, and repairs of what is slower · F3 the walk on the A15 | a table with both apps' numbers; a list of every difference, repaired or explained |
| **2 · The release build** | B | `feat/kotlin-f2-release` | F4 the release build and its checks · F5 the clean start over the old app · F6 pipeline, release workflow, Google Play papers | the command that makes the `.aab`; the papers for Google Play |
| **3 · The small phone** | B | `feat/kotlin-f3-a01` | F7 speed and memory on the A01 · F8 the walk on the A01 | the same two lists for the A01 |

**Before them:** Stage E's CHECK + FIX has to be in `main`. Then chats 1 and 2 **run at the same time**; neither needs a line of the other's. Chat 3 needs both: the tool and repairs of chat 1, and the finished release settings of chat 2.

**Changed from the first table** ([two-laptops.md §2](two-laptops.md#2-who-does-what-and-when)): three chats instead of two. The A01 is on laptopB and the A15 on laptopA, and the A01 can only be measured usefully after chat 1's repairs. The two rows there are corrected with this plan.

**Good places to stop:** after any slice.

---

## 2. What Arrives

| What | Slice | Made by | Holds |
|---|---|---|---|
| `tool/measure_speed.py`, `tool/speed-actions.json` | F1 | A | the same actions in both apps, late frames, start time, memory ([stage-f-compare.md §2](stage-f-compare.md#2-speed-measured-the-same-way-in-both-apps)) |
| `:benchmark` | F2 | A | makes the start-up profile. No part of the app |
| `tool/check_release.py`, `config/size-budget.properties` | F4 | B | looks into the finished files ([stage-f-release.md §3](stage-f-release.md#3-what-may-be-in-the-file-check_releasepy)) |
| `OldAppCleanup` in `:app` | F5 | B | the clean start (choice C19) |
| `ParityRowsCheck` in `build-logic` | F6 | B | every parity row is named by a test, or stands in a short list with its reason |

**New libraries,** only for `:benchmark`, versions looked up on the day: `androidx.benchmark:benchmark-macro-junit4` and the plugin `androidx.baselineprofile`, both from the same release. On 25 Dec 2026 the newest stable one was 1.5.0, the first line whose plugin works with version 9 of the Android build plugin [without a switch back to the old settings](https://developer.android.com/jetpack/androidx/releases/benchmark). It isn't said anywhere that it works with our 9.3.1, so F2 tries this first and has a second way if it doesn't. `profileinstaller` is already in the app through another library. Nothing new reaches the phone.

---

## 3. Who Writes Where

| Files | Chat 1 (A) | Chat 2 (B) | Chat 3 (B) |
|---|---|---|---|
| `tool/measure_speed.py`, `tool/speed-actions.json` | all | — | the A01's places and repairs |
| `tool/install_phone_build.ps1`, `tool/check_release.py` | — | all | — |
| `:benchmark`, `settings.gradle.kts` (one line) | all | — | — |
| `build-logic` | `ApplicationPlugin`: the benchmark builds' app ID | `ApplicationPlugin`: what is packed; `ParityRowsCheck` | — |
| `:app` | `src/main/baseline-prof.txt` or the generated folder; the plugin's lines in `app/build.gradle.kts`; `src/preview/AndroidManifest.xml` (one line, so that `perfetto` may look in) | see below | repairs, as below |
| laptopA's modules | repairs | — | **repairs of what only the A01 shows** |
| laptopB's modules | **repairs of what F1 and F3 find** | — | repairs |
| `.github/workflows/`, `AGENTS.md`, `docs/product/`, `docs/architecture/testing.md` | — | all | — |

**Three exceptions told in advance,** because a stage of repairs can't stop at a module's fence:

1. **Chat 2 writes in `:app`,** laptopA's: `OldAppCleanup.kt` and its test (new); in `HabitsApplication.kt` the three lines of [stage-f-release.md §5](stage-f-release.md#5-the-clean-start-over-the-old-app-oldappcleanup); `proguard-rules.pro`; in `app/build.gradle.kts` the word `release` beside `preview`; `MergedManifestTest.kt`; and, if Stage E left any of it, *"Comes in a later stage of the new app."* with everything that shows it (`AppToastKind.NotYet`, `AppEvent.ShowNotYetToast`, `R.string.app_not_yet_body`, `onNotYet`).
2. **Chat 1 repairs in laptopB's modules** (`:core:data`, `:feature:stats`, `:feature:settings` …) what is slower or looks different. Chat 2 writes in none of them, so nobody is in the way.
3. **Chat 3 repairs in laptopA's modules** what only the A01 shows. laptopA has no open chat then.

Each log names every file of the other laptop's under *For the other laptop*.

**Files both chats 1 and 2 touch:** `app/build.gradle.kts`, `HabitspenAndroidApplicationPlugin.kt`, `gradle/libs.versions.toml`, locks and checksums. They are joined as in [two-laptops.md §6](two-laptops.md#6-files-both-laptops-touch).

---

## 4. The Slices

Every slice ends with `./gradlew check` green, its tests in place and the app started on a phone. **Chats 1 and 3 change no behaviour, text, colour or time to become faster:** what a person sees stays Fapp's (K10).

### Chat 1, laptopA

**F1 · Measure both apps.** *Read:* [stage-f-compare.md](stage-f-compare.md) §2 and §3.
- *Owns:* `tool/measure_speed.py`, `tool/speed-actions.json` with the A15's places for both apps.
- *Tests:* `tool/test_measure_speed.py` (Python's own `unittest`): reading a saved trace of each app, an answer with fewer than ten pictures, one with a gap while nothing moved, another window's picture left out, the middle of three runs, what passes, every action having places for both apps. It runs with `python -m unittest discover -s frontends/android/tool`, and F6 puts it into the pipeline. How it measures: [stage-f-compare.md §2.1](stage-f-compare.md#21-how).
- *On the phone:* the full table for Kapp and Fapp on the A15, before anything is repaired. It goes into the log first.

**F2 · Faster, where it is slower.** *Read:* [stage-f-compare.md](stage-f-compare.md) §4, [stage-b.md §6.2](stage-b.md#62-speed-rules-each-with-a-check).
- *Owns:* `:benchmark` with `StartUpProfile` and `ColdStartBenchmark`; the profile in the app; the repairs, worst first.
- *Tests:* for each repair the kind of test of stage-b §6.2 that would have caught it (what is composed again, how many rows are built), which failed before. `check` stays green without a phone: `:benchmark` is built by `check`, never run by it.
- *On the phone:* the table again, after the repairs. Every line passes [§2.4 there](stage-f-compare.md#24-what-passes), or stands in the log as *not reached* with its number and the reason.

**F3 · The walk on the A15.** *Read:* [stage-f-compare.md](stage-f-compare.md) §1, [01 §6](01-charter-and-parity.md#6-parity-inventory).
- *Owns:* `docs/plans/kotlin-android-rebuild/stage-f-walk.md` with all 104 rows, column *A15* filled; repairs of what differs.
- *Tests:* each repair with one that failed before; pictures that changed are looked at.
- *On the phone:* every row of the parity list in Kapp beside Fapp.

### Chat 2, laptopB

**F4 · The release build.** *Read:* [stage-f-release.md](stage-f-release.md) §1 to §4.
- *Owns:* the files of §2 above, the release settings, `-BuildType release` of the phone script.
- *Tests:* `MergedManifestTest` reads the release manifest too and compares every open door and permission; `tool/test_check_release.py`: a small made-up file for each finding (a forbidden name, a wrong chip, a library not aligned, too big, no version, a debuggable build), and one good file. `check_release.py` passes for the real `.aab` and `.apk`.
- *On the phone (A01):* nothing new to see: `preview` is the same build with another name and key. It is walked through all five tabs, both editors, a backup, an import and a log-in, because shrinking shows only when it runs.

**F5 · The clean start over the old app.** *Read:* [stage-f-release.md](stage-f-release.md) §5, [ADR 0014](adr/0014-start-fresh.md).
- *Owns:* `OldAppCleanup`, its place in `HabitsApplication`.
- *Tests:* `OldAppCleanupTest`: each row of the table there.
- *On the phone (A01):* the trial with the debug build of [§5.2 there](stage-f-release.md#52-tried-without-touching-fapp-slice-f5). It empties *Habits Pen (new)* on the A01, which is allowed there and only there ([two-laptops.md §3](two-laptops.md#3-the-phones)). **Fapp isn't touched.**

**F6 · Pipeline and papers.** *Read:* [stage-f-release.md](stage-f-release.md) §7 and §8.
- *Owns:* `ci.yml`, `release-android.yml`, `ParityRowsCheck`, `docs/product/play-store-release.md`, `play-store-listing.md`, `play-closed-test.md`, the release rule in `AGENTS.md`, `docs/architecture/testing.md`, `frontends/android/AGENTS.md`.
- *Tests:* `ParityRowsCheckTest` in `build-logic` (a row with a test, one without, one in the list, one in the list that has a test by now, a range such as *T-01 to T-04*); the YAML files pass `actionlint` in Docker; `scripts/test_live_sync.py --kotlin` once with the exact command of the pipeline.
- *On the phone:* nothing.
- **The report begins with the warning of README §4 rule 11:** `.github/` changed, a red Kotlin check now stops a deploy.

### Chat 3, laptopB

**F7 · Speed and memory on the A01.** *Read:* [stage-f-compare.md](stage-f-compare.md) §2 to §4.
- *Owns:* the A01's places in `speed-actions.json`; repairs of what is slower there; the numbers that older documents left open ([§3 there](stage-f-compare.md#3-what-else-is-measured)).
- *Tests:* as in F2.
- *On the phone:* the table for both apps, before and after.

**F8 · The walk on the A01.** *Read:* [stage-f-compare.md](stage-f-compare.md) §1, `stage-f-walk.md`.
- *Owns:* the column *A01* of `stage-f-walk.md`; repairs.
- *Tests:* as in F3.
- *On the phone:* every row again, with the `preview` build that has chat 1's repairs and chat 2's settings.

### CHECK + FIX, laptopA, both phones

As in [README §5](README.md#check--fix-one-chat), with the *Look hardest at* of §5 below. **Its last step, after everything else, is the release build installed over Fapp on both phones** ([stage-f-release.md §6](stage-f-release.md#6-installed-over-fapp-in-check--fix)). That needs the owner's yes (§6, question 1).

---

## 5. What Proves It

| What the brief asks | Slice | Proof |
|---|---|---|
| all parity rows, both phones, 4 themes | F3, F8 | `stage-f-walk.md`: no empty field; `ParityRowsCheck` |
| Kapp at least as smooth as Fapp | F1, F2, F7 | the tables in the logs, made by one tool |
| signing without the agent seeing the key | F4 | the build stops without a key; signed only with the throwaway key |
| shrinking broke nothing | F4, F8 | the walk is made with a shrunk build |
| permissions and open doors | F4 | `MergedManifestTest`, `check_release.py` |
| size per phone type | F4 | `size-budget.properties`, at most 2 % more |
| clean start over Fapp | F5, CHECK | `OldAppCleanupTest`, the trial, then the real thing |
| a server change can't break Kapp unseen | F6 | the jobs *Kotlin app* hold back the images |

**For CHECK + FIX, look hardest at** the list in the [brief](stages.md#stage-f--compare-speed-up-release), and at: a second start and a second update of the release build, which must **never** clear anything (§5 of the release file) · the release build started for the first time by a reboot, by an alarm, and by the update itself instead of by a tap · a year's backup restored, then every tab, a CSV export and a new backup in the release build · everything that finds something by its name at run time and so could be shrunk away: sounds, the notification icon, the licence list, the shapes of requests · rows of `stage-f-walk.md` that say *the same* without a word on how it was seen · an action where Kapp and Fapp were measured with different data.

---

## 6. What the Owner Decides

Nothing here is needed to start. Question 1 is needed before CHECK + FIX, the others at the end of the stage.

| # | Question | Recommendation |
|---|---|---|
| **1** | May CHECK + FIX replace Fapp on both phones once, to try the real update? Kapp then clears what Fapp kept there. Before that the agent saves Fapp's backup file and its app file to the laptop, and puts both back afterwards. What Fapp hasn't synced and a backup doesn't hold (theme, accent colour, sign-in) is set again by hand. | **Yes.** It is the only way to see what a tester's phone will do. Until you say yes, the step is left out and stands under *Not run* |
| **2** | When do testers get `5.0.0`? | After you have used it yourself for a week. First the internal test track with only you on it, then the closed test, which K12 holds until then |
| **3** | Shall the server tell Fapp to update (`min_android_version = "5.0.0"`)? | **Not at the release; some weeks after it,** once Play Console shows nobody on `4.x`. From that moment Fapp can't send anything more, so ticks that weren't synced yet are lost with the clean start. Raising it is a server change with a deploy of its own |
| **4** | When is Fapp's code removed (C4)? | After the closed test's 14 days, in a change of its own. Until then it is the example for repairs. Some things still live in its folder and have to move first ([stage-f-release.md §9](stage-f-release.md#9-before-fapps-code-can-go)) |
| **5** | What comes first after `5.0.0`? | **The small safety nets** of [after-the-first-version.md §1](after-the-first-version.md#1-small-extras-on-the-phone) (coming back to unsaved text, *Save a copy*), then widgets. Independent of your choice: from the first real user on, every version has to open the data of the one before (§5 there) |
| **6** | Shall there be an app file on GitHub too? | **Not yet.** It would need a second signing key as a GitHub secret, and people who install it can't change to the Play version without uninstalling. Google Play alone is enough for the test |

---

## 7. Choices Told (object if you disagree)

| ID | Choice |
|---|---|
| **C47** | **The two apps are compared as they are installed.** No test version of Fapp is built, because K22 forbids it. The tool watches from outside which pictures reach the screen, the same way for both. |
| **C49** | **"At least as smooth" means:** in every action Kapp has at most one percentage point more late pictures than Fapp on the same phone, and on the A15 under 5 %. One point is about what two runs of the same app differ by. |
| **C51** | **The clean start can happen only once.** If Kapp already has data of its own, it clears nothing, even if a file of Fapp is still there. The first plan would have wiped Kapp's own habits if Android had refused the first time. |
| **C53** | **A red Kotlin check stops a deploy from now on** (announced in C20). Going by the last run, a deploy then takes about 5 minutes longer. |
| **C55** | **A version tag on GitHub builds and checks Kapp, and publishes nothing** until question 6 is decided. Today's workflow would build Fapp. |
| **C57** | **The app file names no list of its libraries in Google's secret form.** Google adds one to every app file by itself, readable only by Google; F-Droid refuses such files. The bundle for Google Play keeps it. |
