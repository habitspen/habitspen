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
| **The next step comes before the last one is saved** | The app shows a change before the server has it, so a quick test asked the server too early | `e2e/steady.mjs`: leaving a page or asking the server directly waits until the page's changes are answered |
| **A phone syncs by itself in the middle of a test** | 0.8 seconds after a change, so between any two steps on a slow computer | The phones of Kapp's live tests sync only when told (`LiveWorld.phone`); one test of its own lets a phone do it by itself |
| **A new minute or day begins** | A screen refreshed in the middle of a test; "today" changed halfway | Fapp's tests: a clock that stands still (`test/flutter_test_config.dart`). The pipeline: `scripts/wait_past_midnight.sh` |
| **A download is refused** | "429 Too Many Requests" and the like | `scripts/retry.sh`, five tries; Gradle's own seven; `scripts/build_web.py` for the two fonts the web build fetches |
| **The test database fills up** | It lives in memory, and its log could outgrow it | `backend/compose.ci.yml`: a small log, ten times the space used |
| **A port is taken** | Another program got the "free" port first | `devdb.free_port()`: ports the system never gives out itself |

## Rules for new tests

1. **Never try a test again.** `scripts/retry.sh` is for downloads only. A test that passes the second time has a fault, in itself or in the app.
2. **Never wait a fixed time.** Wait for what should happen, with a limit so long (a minute) that only "never" reaches it. A limit is for a test that hangs, not a measure of speed.
3. **Never compare times** ("under 2 seconds") unless the wrong behaviour takes many times longer, and say so beside it.
4. **Give the clock.** Where the code asks for the time or the day, the test says which it is.
5. **Say the order.** Every query that can return several rows ends its order with the id. The server tests insist on it.
6. **Prove it on a bad day:** `scripts/test_web_e2e.py --built --slow 4` gives the browser a quarter of the computer. Whatever works only by being quick fails there every time.

## What may still turn it red without a change of ours

These are threats or outages, and stopping is right:

- **A newly published vulnerability** in something we ship.
- **A site that stays down** longer than five tries.
- **A new Chrome** on GitHub's computers that treats a page differently: people have that Chrome too.
