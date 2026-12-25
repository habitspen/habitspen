# Kotlin Stage F: the plan for comparing, speed and the release

## Branch, date and status

`docs/kotlin-stage-f-plan` · 25 Dec 2026 · laptopB · **Done**, not committed. Kapp is the Kotlin app (`5.0.0`), Fapp the Flutter app (`4.1.2` on the A15, `4.1.0` on the A01).

## Owner decisions

None new. **Six questions wait** in [stage-f.md §6](../../../plans/kotlin-android-rebuild/stage-f.md#6-what-the-owner-decides), each with a recommendation. Only the first is needed before the stage's last chat: may Fapp be replaced on both phones once, to try the real update?

Six choices told, to object to if you disagree ([stage-f.md §7](../../../plans/kotlin-android-rebuild/stage-f.md#7-choices-told-object-if-you-disagree)):

- **C47** Fapp is measured as it is installed; no test version of it is built.
- **C49** *At least as smooth* means at most one percentage point more late pictures than Fapp, and under 5 % on the A15.
- **C51** The clean start over Fapp never runs once Kapp has data of its own.
- **C53** A red Kotlin check stops a deploy once chat 2 is in; a deploy then takes about 5 minutes longer.
- **C55** A version tag on GitHub checks Kapp and publishes nothing.
- **C57** The app file carries no library list that only Google can read.

## What the app does now

Nothing new: this is a plan.

- **[stage-f.md](../../../plans/kotlin-android-rebuild/stage-f.md):** eight slices in three chats, who writes which file, what proves it, the owner's decisions.
- **[stage-f-compare.md](../../../plans/kotlin-android-rebuild/stage-f-compare.md):** how all 104 rows are compared on both phones, how both apps are measured by one tool, what passes, what is repaired first.
- **[stage-f-release.md](../../../plans/kotlin-android-rebuild/stage-f-release.md):** signing, what may be in the app file, the clean start over Fapp, the pipeline, Google Play.

**Three chats instead of two:** the A01 is on laptopB, and measuring it makes sense only after the repairs made on the A15.

**A mistake found in the older plan:** the clean start looked only for Fapp's file. If Android had refused the clearing once, the person would have gone on in Kapp, and the next start would have deleted their new habits. Corrected in `04-persistence-and-upgrade.md` §6.1; no code had been written yet.

## What was checked

- The Kotlin build files, `MergedManifestTest`, `HabitsApplication`, the phone scripts, `ci.yml`, `release-android.yml`, the three Play documents, the logs of Stages B to E with their *Not run* and *Not proven*, and Fapp's own list of measured actions.
- 25 of the 104 parity rows are named in no Kotlin test (counted with a search; rows written as a range may be among them).
- Length of the last pipeline run: 14 minutes to the deploy, the Kotlin job 16.
- On Google's pages: the start-up profile tools have a stable version (1.5.0) whose notes mention version 9 of the Android build plugin, and Google Play asks for 16 KB alignment of 64-bit libraries.
- Links, heading marks and length (under 400 lines) of the changed documents.

**Not run:** no build, no test, no phone; a plan has nothing to run.

**Not proven**

- That the start-up profile tools work with our exact build plugin, 9.3.1. Chat 1 tries it first; the plan has a second way.
- That the measuring tool can hold Kapp and Fapp apart on both phones without trouble. The method was used by hand in Stages B and C; the tool is new.
- That Stage E's last chats keep the names this plan uses. Each chat checks that first.

## Owner actions

Commit with the commands in the report, then push. Answer question 1 any time before Stage F's CHECK + FIX.

## Scope

Documents only.

## Follow-up

- `.github/workflows/release-android.yml` would still try to build Fapp if somebody pushed a `v*` tag now. It stops for lack of a key. **Don't push a version tag before chat 2 is in.**
- Stage F's chat 2 changes `.github/`; its report must begin with that warning.

## Files changed

`docs/plans/kotlin-android-rebuild/`: `stage-f.md`, `stage-f-compare.md`, `stage-f-release.md` (new) · `README.md` (Stage F's row and table, laptopB's *Next*, where things are written) · `two-laptops.md` (rounds 10 to 12, sizes, the one exception for the phones) · `stages.md`, `stage-e.md`, `stage-e-sync.md`, `01`, `02`, `02b`, `04`, `04b`, `after-the-first-version.md` (corrections and links) · `docs/README.md`, `docs/plans/README.md` (status) · this log.
