# The pipeline's two red jobs repaired

## 1. Branch, date and status

`fix/pipeline-sample-files` (from `main` at `f2c539a`), 24 December 2026, laptopA (A15). Status: **Done**, not committed.

## 2. Owner decisions

The owner asked for the pipeline to be repaired before both laptops go on. That covers `:core:testing`, which is laptopB's module. No product decisions.

## 3. What the app does now

The apps, the website and the server are unchanged. Two tests were wrong, not what they test:

- ***Kotlin app checks* was red on every push since Stage C, BUILD chat 1.** The Kotlin app is held to what today's app makes of a set of sample CSV files, and two of those hold a line break inside a quoted text. Git changes line endings when a file is committed, so the files that reached `main` were no longer the ones today's app had read. The test failed everywhere: on GitHub at `journal-shapes.csv`, on Windows at `habits-shapes.csv`. The files have their line endings back, and `.gitattributes` tells Git to keep that folder byte for byte.
- ***Phone sync against a real server* failed once by chance** (run 51575553451), and with it the deploy was skipped. The test looks through the whole database for the word `Qzv`, to prove that deleted text is really gone. It also looked through the scrambled passwords, which are random letters, and one contained it. Password hashes are now left out of the search. The two *Older phone app* jobs use the same script, so they are repaired with it.

## 4. What was checked

- **The red test:** passes, with the rest of `:core:importer`.
- **`check :app:assemblePreview` on this PC:** *BUILD SUCCESSFUL in 4m 43s*, 792 tests, 0 failed (with the results of the run before it, for what hadn't changed).
- **GitHub's command on Linux:** *BUILD SUCCESSFUL in 24m 22s* (Docker, `eclipse-temurin:21-jdk`, empty caches, the files as GitHub checks them out). That covers the steps GitHub hasn't reached since Stage C, BUILD chat 1: the tests of Today, Tiles and sign-in, the pictures, the style checks and the build of the app.
- **`scan_vulnerabilities.sh --android`,** the job's last step: clean.
- **The files survive Git:** in a throwaway repository, a commit from Windows, then a pull on a second Windows copy, a fresh Windows copy and one with Linux's Git setting. All hold the same bytes, and the second Windows copy shows no changes after the pull.
- **Today's app still gives the same answers** for the 23 import files, asked with Flutter **3.47.9**, the project's version. Those of Stage C, BUILD chat 1 came from 3.50.4 (laptopB). Those for backups, numbers and entry text are the same too.
- **The search:** with `Qzv` put into a password hash on purpose it finds nothing; with `Qzv` in a person's name it still fails, as it should.
- **Phone sync against a real server:** today's app 15 passed, 4.1.0+42 15 passed, 4.0.0+19 14 passed.
- **The deploy gate:** none of the changed files goes to the server. Its 6 tests pass.

A first full run had one more red test, `StoreLimitsTest` (365,000 stored days): it passed its limit of one minute while Flutter ran beside it and the PC had 0.6 GB of memory left. Alone it takes 28 seconds.

*Not run:* server and web tests (nothing they test changed; both are green on GitHub for `f2c539a`). No phone was used: the app is the same.

*Not proven:* the jobs on GitHub itself. The first push shows them.

## 5. Owner actions

Run the report's block, then `git push origin main`.

## 6. Scope

One rule in `.gitattributes`, sample files of the Kotlin tests, one line of a test runner, and `docs/`. No app, server, website, workflow or deploy file. No release version: `frontends/mobile/` is unchanged.

## 7. Follow-up

- **The monthly update ([habitspen/habitspen#2](https://github.com/habitspen/habitspen/pull/2)) is still red** for the reasons in [2026-12-23-kotlin-ci-checksums.md §7](2026-12-23-kotlin-ci-checksums.md). It waits for a chat of its own on laptopA, when neither laptop has an open chat.

### For the other laptop

- `StoreLimitsTest`, *ticking succeeds even when 365000 entry values are already stored* (`:core:data`), has the usual limit of one minute, and its neighbour with as many rows has three. A busy laptop can pass one minute. A wish: give it three as well.

## 8. Files changed

- `.gitattributes`
- `frontends/android/core/testing/src/main/resources/flutter-answers/imports/`: 13 CSV files (only line endings)
- `scripts/test_live_sync.py`
- `docs/`: `plans/kotlin-android-rebuild/stage-c.md` (§5), `plans/kotlin-android-rebuild/README.md` (laptopA's next text), the log of the journal repair, this log
