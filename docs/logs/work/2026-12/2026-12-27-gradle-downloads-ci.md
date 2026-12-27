# The pipeline copes with a refused library download

## Branch, date and status

`ci/gradle-download-cache` (from `main` at `ea04373`) · 27 Dec 2026 · laptopA · **Done. Not committed.**

**Touches the pipeline:** `ci.yml` and `release-android.yml`, the three Kotlin jobs. **The next push deploys the server**, because `ci.yml` counts as a server file; the server's own code is the same as what is live.

## Owner decisions

None. The owner reported *"The pipeline failed"* ([run 52066477323](https://github.com/habitspen/habitspen/actions/runs/52066477323)).

## What the app does now

The apps and the server are unchanged. What went wrong: *Kotlin app checks* couldn't download one library (`nativeruntime-dist-compat-1.0.20.jar`, needed by the screen tests), because Maven Central answered `429 Too Many Requests`. No test failed. The other nine checks passed; the image build and the deploy were skipped.

The pipeline made this likely: nothing was kept between runs, so three Kotlin jobs downloaded everything each time, and Gradle gave up on a refused file after 3 seconds. Now:

- **Downloads are kept between runs,** separately for each of the three jobs. Test results are never kept, and Gradle still checks every library against its recorded checksum.
- **A refused download is tried 7 times, for about a minute,** instead of 3 times in 3 seconds. Also in the check for a version tag.

## What was checked

- **Gradle 9.7.0 against a small local server that answers 429:** as before, it gave up after 3 requests (waits of 1 and 2 s). With the new setting, given the same way as in the pipeline, it got the file after 5 refusals (waits of 1, 2, 4, 8, 16 s).
- **Kapp's full `check` on this commit, on this PC:** green in 12 min 41 s. The failed job had stopped before most tests. Only `:feature:settings` ran its tests anew; the other modules had already passed here with exactly the same code, so Gradle didn't repeat them.
- **Workflow lint (`actionlint`):** clean. **Deploy decision:** 6 of 6 tests. The pinned commit of `actions/cache` is that of its tag `v6.1.0`.

*Not run:* server, website, Fapp and browser tests (nothing of theirs changed; all green in the failed run). No phone was used.

*Not proven:* the cache itself, which only runs on GitHub. The first run still downloads everything and fills it; the second shows whether it helps. A refusal that lasts longer than a minute still turns a job red during a run without a filled cache.

## Owner actions

Run the report's block, then `git push origin main`. Nothing to install on the server. If a Kotlin job ends in `429` again: *Re-run failed jobs* on GitHub.

## Scope

Two workflow files and documents. No app, server, website or `gradle.properties` change. No release version.

## Follow-up

None.

## Files changed

- `.github/workflows/ci.yml`, `.github/workflows/release-android.yml`
- `docs/architecture/testing.md`, this log
