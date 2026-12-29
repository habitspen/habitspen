# Stage 1: The Server Program and Its Database

**Question:** can anyone get at someone else's data, stay in an account they should be out of, or make the server lose, leak or miscount something?

Rules, commands and the shape of your files: [README.md](README.md). **Read first:** [backend/AGENTS.md](../../../backend/AGENTS.md), [backend-security-and-ops.md](../../architecture/backend-security-and-ops.md), [backend-data-and-sync.md](../../architecture/backend-data-and-sync.md), [accounts-and-limits.md](../../product/accounts-and-limits.md), [privacy-and-retention.md](../../product/privacy-and-retention.md).

**Your proofs** are ordinary pytest files in `full-check.local/stage-1/` that use the project's own fixtures (`from tests.conftest import …`):

```powershell
python docs\plans\full-check\check.py run --stage 1 --in backend -- python -m pytest -q -p tests.conftest -p no:cacheprovider ../full-check.local/stage-1/test_mine.py
```

**What needs two server processes, nginx or real waiting** needs the copy of the production server. Look with `docker ps` that nobody has it up, and take it down as soon as you are done:

```powershell
python docs\plans\full-check\check.py run --stage 1 --heavy -- python scripts/launch_stack.py up --accounts 50
python docs\plans\full-check\check.py run --stage 1 -- python scripts/launch_stack.py down
```

Its accounts are in `%TEMP%\habits-launch\accounts.json`; visitors go out from the container `launch-loadgen` to `https://web.habitspen.com`, which there is the copy. **Typed anywhere else, the same address is the live site.**

---

## Step 1: Start Line and Map

1. All server tests (`python -m pytest -n 3 --dist worksteal`) and `python devdb.py check-migrations`, both in `backend`, both heavy. Note how many tests ran.
2. **Every address,** read from the running program (`app.routes`), not from a document, into `stage-1/routes.md`: method, who may call it (anyone, signed in, an AI connection and with which permission, the holder of an emailed link), whose data it touches, what limits it, which test covers it.
3. **Every table,** read from a migrated database, into `stage-1/tables.md`: its row rules, what each database login may do, whether it is in the JSON export, what deletes it and when.
4. Compare both with the documents. An empty cell or a contradiction is where you look first.

**Done when** no address and no table is missing, and you know which have no test.

## Step 2: Nobody Reaches Anybody Else's Things

What exists: `test_two_accounts.py`, `test_db_security.py`, `test_mcp_guardrails.py`, `test_mcp_permissions.py`. They cover the plain cases; look for the others.

- **Every place that takes an ID,** B using A's: address, body, list inside a list, filter, sort order, page cursor, import file, sync upload, AI tool. For each kind of thing: habit, routine, group, journal, journal entry, prompt, import, device, AI connection, emailed link.
- **Links between things:** B's habit in A's routine, B's entry in A's journal, B's journal entry about A's habit; by sync and by import too.
- **What an answer gives away:** does "not yours" look exactly like "doesn't exist", in status, words and time? Same for email addresses on every signed-out route.
- **AI connections:** each tool with each permission on and off. Does each answer hold only what that permission allows?
- **The database by itself:** as `habits_app` with no account set, and with another one set: every table, view, function and sequence, and every way to change who one is.
- **Work in the background:** housekeeping, imports, the watchdog. Can one run ever act for the wrong account, or leave an account set on a connection that the next request gets?

**Done when** `stage-1/two-people.md` shows every address × every kind of foreign ID with its answer.

## Step 3: Every Way Into an Account, After Everything That Can Happen

1. **List the ways in:** password, website session, phone session, AI key, AI app's access token, its refresh token, its one-time code, and each emailed link and code (confirm, reset, change email, *This wasn't me*, delete account).
2. **List the events:** password changed, password reset, signed out here, signed out from another device, signed out everywhere, email changed, *This wasn't me*, account deleted, AI permission lowered, connection removed, AI switched off, 14 days unused, the seventeenth device, confirmation of a sign-up.
3. **Fill the whole table by trying it.** For each cell: what the documents promise, what a person expects who does this because they fear someone is in their account, and what happens.
4. **Order games:** the same address signing up twice with different passwords; two resets; a link used twice, late, or after another event; both at the same moment; an address changed to one that waits for confirmation; capitals, dots, plus signs, spaces and look-alike letters in addresses. Who ends up with the account each time?
5. **AI sign-in (OAuth):** a code used twice, by another app, with the wrong verifier; return addresses that are nearly right; an old refresh token used again; more permission than was agreed to; many registrations.
6. **Guessing:** are passwords and codes limited per address and per account, over both server processes, and can that limit be used to lock someone out? Changing requests from another website, on every route including log-in and consent.

**Done when** `stage-1/ways-in.md` has no empty cell, and each cell that isn't as promised or expected is a finding with a proof.

## Step 4: Private Words Stay Where They Belong

1. **Plant a different marker word in every field a person can fill,** through the website's routes, sync, an import and an AI connection: names, descriptions, notes, day notes, journal titles, texts and tags, prompts, display name, device name; and take the secrets the server makes (keys, codes, tokens).
2. **Search for them** in every log line (server, housekeeping, imports, watchdog, nginx in the production copy), error answers, error reports, emails, alerts, Recent activity, tables they don't belong to, and web addresses: those end up in histories.
3. **Delete one thing after another** and at the end the account. After each, search all tables; then run housekeeping 91 days ahead and search again. Hold the result against each row of *What Is Kept* in the privacy document, in both directions: what is kept longer or more fully than promised, and what is kept that the table doesn't name.
4. **The exports:** everything about this person from your table list in it, and no secret and nobody else's words. Spreadsheet formulas in every text column of both CSV files.

**Done when** each row of *What Is Kept* says *kept as promised* or names a finding.

## Step 5: Hostile and Extreme Input

- The long runs, both heavy, with the variable set first in the same window: `HABITS_FUZZ_EXAMPLES=1000` with `tests/test_random_input.py`, `HABITS_IMPORT_COMPARISONS=150` with `tests/test_import_same.py -n 4`.
- **By hand, what random input doesn't build:** deep nesting, the same key twice, numbers like `1e400`, `NaN` and `-0`, zero bytes, broken emoji halves, right-to-left marks, two spellings of the same letter, 29 February, the years 2000 and 2100, clocks around midnight and at both ends of the world; line breaks in names that go into emails; `%` and `_` in the search; wrong content types and lengths; compressed bodies.
- **Every limit at one less, exactly, and one more,** through the website's routes, sync, import and AI: the same number and the same sentence everywhere. Then twenty requests at once at the limit.
- **Can one account hold up everyone?** Find the most expensive thing one account can ask of each address, alone and many at once. While it runs, measure another account's `/api/auth/me` in the production copy. Up to about 0.3 s is fine; seconds are a finding.
- **Imports:** cancelled, two at once, the server stopped in the middle, the account deleted or its password changed meanwhile. Afterwards all of it is there or none.

**Done when** no input gives a `500`, no limit differs between the ways in, and the slowest wait of another account is in the report.

## Step 6: Old Data, Old Apps, Right Numbers

1. **Migrations on real rows.** The usual check migrates an empty database. Fill one at several older versions, each table with several rows and odd values, upgrade to the newest, and compare every row before and after.
2. **The oldest apps the server still accepts** (`min_android_version`, `min_web_version`): what they don't know stays untouched, what they send is understood. `python scripts/test_live_sync.py --app-at 9482218` (heavy).
3. **Sync under bad conditions:** clocks an hour or years off, two changes in the same moment, lost answers, changes while pages are being read, a phone away for more than 90 days, a restored database (both kinds). Nothing doubled, nothing lost, nothing deleted that comes back.
4. **The numbers:** write your own small calculator for scores and streaks from [behaviour.md](../../product/behaviour.md) alone, without reading the server's. Compare for thousands of made-up habits with changed schedules, archived times, slips and gaps: days, statistics, streaks, exports and AI answers. A difference goes to the owner. Scoring is never changed.

**Done when** each of the four has its result in the report, with how many cases it compared.

## Step 7: Write It Up

Findings in order, report complete, everything stopped, last message as in [README §5](README.md#5-when-a-stage-is-finished). Add to the report which of your proofs would make a good permanent test, and which of the documents' sentences turned out wrong.
