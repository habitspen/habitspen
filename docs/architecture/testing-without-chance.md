# Tests That Never Fail by Chance

The owner's rule (`O4`, 28 December 2026): **a red pipeline means a fault or a threat, never bad luck.** So "run it again" is never the answer to a red job. Find what let chance in, and remove it. [testing.md](testing.md) lists the tests themselves.

## What let chance in, and what holds it off now

| What | How it failed | What prevents it |
|---|---|---|
| **Rows read without an order** | PostgreSQL hands them out in any order; revisions given in that order differed between two equal accounts | `backend/tests/ordered_reads.py` watches every server test: a read of several rows without a complete order fails the test, every time |
| **A shared limit** | 40 connections for all test databases together, 45 possible | Test databases have no such limit (`devdb.py`); `test_db_security.py` checks production's own |
| **New random input in every run** | Red for something older than the change | The pipeline's 50 requests per route are always the same ones; new ones every week in `deep-checks.yml` |
| **A stopwatch, a fixed pause or a snapshot** | Too short, or a moment too late, on a busy computer | Tests wait for the thing itself, turn the clock by hand (`HandClock` in `test_import_background.py`), or note animations as they begin (`recordMotion` in `e2e/steady.mjs`) |
| **The browser looks too early** | A check a fixed time after a click | `e2e/steady.mjs`: `eventually` looks until it is true, `steady` waits until the page stands still |
| **A Kotlin UI test looks before a background state lands** | `compose.waitForIdle()` only waits for the main thread, not for a ViewModel computing on `Dispatchers.Default` (`FollowLinkTest`, 28 December 2026); waiting longer also lets `HomeShell` pre-compose hidden tabs offscreen (`LockCoversTest`) | `AppPhone.kt`: `waitUntilNoDescription` / `waitUntilNoWords` wait up to a minute for the UI change; hidden tabs are checked with `assertIsNotDisplayed()` + tab selection. Sunday `deep-checks.yml` runs all Kotlin tests 10 times in a row |
| **The next step comes before the last one is saved** | The app shows a change before the server has it, so a quick test asked the server too early | `e2e/steady.mjs`: leaving a page or asking the server directly waits until the page's changes are answered |
| **A phone syncs by itself in the middle of a test** | 0.8 seconds after a change, so between any two steps on a slow computer | The phones of Kapp's live tests sync only when told (`LiveWorld.phone`); one test of its own lets a phone do it by itself |
| **A new minute or day begins** | A screen refreshed in the middle of a test; "today" changed halfway | Kapp's tests: a clock they set themselves (`MutableClock`). The pipeline: `scripts/wait_past_midnight.sh` |
| **A download is refused, hangs or crawls** | "429 Too Many Requests"; Flutter's 1.5 GB (no longer downloaded) at a fortieth of the usual speed (28 December 2026); a connection that says nothing more | Five tries, each with a time limit, a longer one each time: `scripts/retry.sh`, `tool_images.download()`. `scripts/build_web.py` for the two fonts the web build fetches. Gradle's own seven tries. A limit for silent checkouts in the workflows. Every run tries them out on a made-up bad site (`scripts/test_downloads.py`) |
| **A command only asks for a change** | `nginx -s reload` returns at once, but for a tenth of a second the old processes still answer. The nginx check asked right away and met them: two red runs out of two | `changeover()` in `scripts/test_nginx.py` waits until the old processes are gone. nginx can also refuse without a word: `reload_nginx` in the deploy scripts waits for the new processes |
| **This PC is slower than GitHub** | That check passed here every time: connections to a container take a detour through Windows, which hid the fault | `scripts/test_like_github.py` (rule 7). On Sundays GitHub itself runs the nginx check 20 times and all server and Kotlin tests 10 times in a row (`deep-checks.yml`) |
| **The test database fills up** | It lives in memory, and its log could outgrow it | `backend/compose.ci.yml`: a small log, ten times the space used |
| **A port is taken** | Another program got the "free" port first | `devdb.free_port()`: ports the system never gives out itself |

## Rules for new tests

1. **Never try a test again.** `scripts/retry.sh` is for downloads only. A test that passes the second time has a fault, in itself or in the app.
2. **Never wait a fixed time, and never not at all.** After something that only asks for a change (a reload, a click, a start in the background), wait for what should happen, with a limit so long (a minute) that only "never" reaches it. A limit is for a test that hangs, not a measure of speed.
3. **Never compare times** ("under 2 seconds") unless the wrong behaviour takes many times longer, and say so beside it.
4. **Give the clock.** Where the code asks for the time or the day, the test says which it is.
5. **Say the order.** Every query that can return several rows ends its order with the id. The server tests insist on it.
6. **Prove it on a bad day:** `scripts/test_web_e2e.py --built --slow 4` gives the browser a quarter of the computer. Whatever works only by being quick fails there every time.
7. **Prove it where it will run.** Before a check that uses Docker or the network becomes part of the pipeline, and after a change to its runner, it passes twenty times in a row on a computer like GitHub's: `scripts/test_like_github.py`. One good run on this PC says next to nothing.
8. **Every download has a time limit and a second try.** Through `scripts/retry.sh` or `tool_images.download()`, never bare. The limit must leave room for a connection forty times slower than usual.

## What may still turn it red without a change of ours

These are threats or outages, and stopping is right:

- **A newly published vulnerability** in something we ship.
- **A site that stays down** longer than five tries.
- **A new Chrome** on GitHub's computers that treats a page differently: people have that Chrome too.
