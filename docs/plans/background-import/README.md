# Imports in the Background: Plan

Written 27 Dec 2026 on laptopB · status: **the owner agreed to its recommendations on 27 Dec 2026; step 0 is built** ([log](../../logs/work/2026-12/2026-12-27-web-import-wait.md)), **step 1 is built** ([log](../../logs/work/2026-12/2026-12-27-background-import-server.md)), **step 2 is built** ([log](../../logs/work/2026-12/2026-12-28-background-import-web.md)), **step 3 is not** · follows the work of [26–27 Dec](../../logs/work/2026-12/2026-12-26-import-blocks-statistics.md).

The owner needs §1 to §3. The rest is for whoever builds it.

---

## 1. Why

Today the website or the phone sends a file and waits until every row is saved. Three things go wrong with large files:

1. **An import can look failed although it worked.** The website stopped waiting after **20 seconds** (until step 0) and said *"Can't reach the server. Check your connection."* The server carries on and finishes. The **Import** button was still there, and pressing it again with *Merge* added everything twice. Since step 0 this can happen only when the server needs over a minute or the connection is lost. Fapp waits 60 seconds. Kapp waits 60 seconds too, and then says it isn't sure.
2. **The person's own changes are refused meanwhile.** Their account is locked for the whole import; a tick or a note gets *"The server is busy"* after 10 seconds.
3. **Uploading counts too.** On a slow connection, sending a 16 MB file alone can take two minutes, and the page must stay open for all of it.

Small files are fine: a year of 14 habits (about 3,900 check-ins) takes a second or two.

## 2. What People Will See

**Website (Settings › Data & sync › Import data)**, the same choices as now, then:

| State | Words (draft) |
|---|---|
| Sending the file | *"Sending your file… Keep this page open."* |
| Waiting for its turn | *"Your import is waiting for its turn. You can close this page."* · **Cancel** |
| Being prepared | *"Importing… You can close this page and keep using Habits Pen."* · **Cancel** |
| Being saved | *"Almost done…"* (Cancel is gone) |
| Done | *"Imported 14 habits, 3,906 entries, and 303 journal entries."* |
| Not done | The reason, and always *"Nothing changed."* |

- Closing the page, reloading it or losing the connection after sending changes nothing: the import goes on, and the import page shows where it stands, also on another computer.
- Pressing Import twice, or sending again after a lost connection, **can't add the same import twice**.
- One import at a time per account. A second one is told *"An import is already running."*
- The account shows its old contents until everything is saved, then all of it at once. An import is still all or nothing.
- No email and no notification when it is done: even the largest takes a minute or two. **Recent activity** lists it, as now.

**Phones**
- **Fapp** isn't changed any more (`K22`) and goes on as now, with one gain: when the work on the server would take too long, the server **stops it and says so**, instead of finishing unseen. After a very slow upload or a lost connection the doubt remains.
- **Kapp** gets the same gain at once, and the full version after `5.0.0`. That version does only what Fapp does, and leaves import IDs out on purpose ([04c §6](../kotlin-android-rebuild/04c-accounts-writes-and-privacy.md#6-imports-into-an-account-three-outcomes)).

### What stays imperfect

The account must still be locked while the rows are saved, because phones rely on numbers that appear strictly in order. Measured on this PC with the largest file (16 MB, 180,000 check-ins, §4):

| Account locked for | Today | Planned |
|---|---|---|
| *Merge* | 27–32 s | about 10 s |
| *Replace all* | 38–40 s | about 20 s |

So with the very largest files a change made in those last seconds can still be refused. By the same numbers, *Replace all* with up to about 80,000 check-ins should stay under the 10-second limit (an estimate, not measured). The website then says *"Your import is being saved. Try again in a few seconds."* A phone keeps the change and sends it later, as now.

## 3. What the Owner Decided

All three as recommended, 27 Dec 2026 (`I2`–`I4` in [decisions-ui-and-product.md](../../trackers/decisions-ui-and-product.md)).

| ID | Question | Decided | Not chosen |
|---|---|---|---|
| **I2** | *Replace all* is running and the person ticks a habit. What happens to that tick? | **It is replaced with everything else.** They asked for the file's contents, and the confirmation gets the sentence *"Changes you make until it's done are replaced too."* | Block the app until the import is done |
| **I3** | A **Cancel** button while an import waits or is prepared? | **Yes.** Nothing has changed at that point, and the server needs this ability anyway for the older apps | No button |
| **I4** | Where does a running import show? | **On the import page only,** on every device; where it was started, a short message when it is done | A strip on every page |

**Order of work**, each on its own branch and pushed only after the one before it is live:

| Step | What | What the push does |
|---|---|---|
| **0** | **Built 27 Dec 2026.** The website waits up to 5 minutes for an import, sending included, instead of 20 seconds | Deploys the server |
| **1** | **Built 27 Dec 2026.** Server: imports run in the background; older apps go through the same path | Deploys the server, with a database migration |
| **2** | **Built 28 Dec 2026.** Website: the states above | Deploys the server |
| **3** | Kapp: the same states, after `5.0.0` | Nothing on the server; a Google Play release |

Nothing has to be installed on the server by hand: nginx, the deploy scripts and the settings stay as they are.

---

## 4. What Was Measured

27 Dec 2026, laptopB, throwaway databases, nobody else on the server, three runs each. The file: 180 habits, 180,000 check-ins, 1,000 day notes, 3,000 journal entries, 15.8 MB.

| Seconds the account is locked | Run 1 | Run 2 | Run 3 |
|---|---|---|---|
| Today, *Merge* / *Replace all* | 32.0 / 38.3 | 27.4 / 38.0 | 30.7 / 40.4 |
| Rows prepared in tables, then saved: *Merge* / *Replace all* | 8.9 / 20.0 | 8.7 / 18.8 | 8.6 / 18.5 |
| of which deleting the old contents (*Replace all*) | 9.4 | 9.6 | 9.2 |
| 180,000 check-ins only: from a table / from memory | 8.2 / 9.6 | 8.3 / 9.4 | 8.3 / 9.6 |

- The slowest single statement took 1.4 s with 20,000 rows at a time, far from the 10 s limit.
- **From memory is about 1.2 s slower and needs no tables for people's rows,** so the plan uses it. §1's *"about 10 s"* and *"about 20 s"* are the table figures plus that second.
- This PC was about twice as slow as in the runs of 26 Dec (14.6 / 22.0 s for a file of this size). Compare only within this table. The server's own speed isn't known.
- The measuring code only saves rows that are already known to be good. It doesn't show that the rules can be checked outside the lock; that is what step 1 has to prove (§5.4).

## 5. Step 1: Server

### 5.1 Tables (migration `0025`, expand-only)

| Table | Holds | Notes |
|---|---|---|
| `imports` | `user_id`, `id` (made by the app), `mode`, `state` (`waiting`, `running`, `saving`, `done`, `failed`, `cancelled`), `size`, `attempts`, `created_at`, `started_at`, `finished_at`, `counts`, `message`, and the device, platform and address for Recent activity | Key `(user_id, id)`, so another account's ID can't be told apart from an unknown one. At most one unfinished import per account: a partial unique index |
| `import_files` | The file as it arrived | **`UNLOGGED`**, like `rate_limits`. Deleted the moment the import ends, however it ends |

- Both: forced row-level security, policies, explicit grants, `ondelete="CASCADE"`. Both are named exceptions in the export test, like `oauth_codes`: the file is the person's own, and Recent activity (in the export) already lists imports.
- After a database crash PostgreSQL empties `import_files`. An unfinished import without its file becomes `failed`: *"The import was interrupted. Nothing changed."*
- `message` can name a habit, so it is user content: never logged, removed with the row.
- Housekeeping removes finished rows after 7 days, and any file whose import has ended.

### 5.2 Requests (only additions)

| Request | Answer |
|---|---|
| `POST /api/import` with `X-Import-Id: <uuid>` | `202` and the import's state. The same ID again: its present state, the body ignored. Another import unfinished: `409`. More than 10 waiting on the whole server: `503` busy |
| `GET /api/imports/current` | The account's newest import of the last 7 days, or `null` |
| `GET /api/imports/{id}` | One import's state |
| `POST /api/imports/{id}/cancel` | The state afterwards: `cancelled`, or `saving` or `done` when it was too late |
| `POST /api/import` **without** the header | As today: waits, then `200` with the counts, or a refusal |

- **The path stays `/api/import`** because nginx allows 16 MB only there. The new requests are small and use the general rules.
- **Older apps:** the request creates an import and waits up to 50 seconds. If it isn't done, the server cancels it and answers `503` busy, and that is then true: nothing changed. If saving has already begun, it waits for the end. So a finished import looks failed only if saving outlasts nginx's 60 seconds, the upload used up the app's own 60 seconds, or the connection was lost.
- A server without this feature ignores the header and answers `200`. The website must accept both, so a rollback is safe.
- Limits stay: 16 MB, 6 imports a minute, everything in [accounts-and-limits.md](../../product/accounts-and-limits.md#limits).

### 5.3 Who does the work

A thread in each API process, started like housekeeping's; no new container, so the memory rules and `compose-policy.py` stay as they are.

1. It runs when its process receives a file, and looks once a minute for imports left behind (reading only; nothing may write on an idle timer).
2. It takes `imports.LOCK` for the whole import, on a connection of its own. That is today's number, so **during a deploy the old and the new version still run only one import between them**.
3. It asks a new `gate` function for the oldest waiting import. The API's login sees no rows until an account is named, and this must not weaken that.
4. It names that account (`act_as`), sets `running`, reads the file, prepares, saves, and looks for the next.
5. `beside_an_import()` stays around it, so other people's statistics go on as now.

**A deploy or crash halfway:** the unfinished transaction disappears, the lock is released, and another process starts again from the stored file within about a minute. After three attempts it becomes `failed`, so a file that crashes the server can't do so for ever. An import that has waited over an hour isn't started any more (`failed`): after a rollback and a later deploy, nobody's old file may suddenly run.

### 5.4 Prepare, then save

**Prepare, without the account's lock:** read the JSON, make the new IDs, check every row against the rules, and build compact lists. Every ID is new, so check-ins, habits, routines, journals and journal entries can't meet an existing row.

Then `running` becomes `saving`, in a small transaction of its own, so that the pages can show it. Cancel works only on `waiting` and `running`, with one conditional update, so exactly one of the two wins.

**Save, in one transaction with the account's lock:**
1. stop unless the import is still `saving`;
2. check the account limits, **again and only here for real**: the account may have changed since;
3. for *Replace all*, delete the old contents, at the time of this moment (`I2`);
4. save the rows, 20,000 at a time, each with its own sync number in the file's order;
5. write Recent activity and set the import to `done` with its counts.

Step 5 is in the same transaction as the rows. **Either both exist or neither, so no restart can import a file twice.**

Must stay as they are, and are the hard part:
- **The result equals today's**, row for row, sync number for sync number. Rows that today go one by one (a day said twice, a day note on a day that has one, a row over a limit) still do, after the rows before them, inside the save.
- The rules keep living in one place in `store.py`; the prepared way shares that code ([Saving & Business Rules](../../architecture/backend-data-and-sync.md#saving--business-rules-appservicesstorepy)).
- Checks that depend on the clock (no day after tomorrow) use the time of the save.
- PostgreSQL's old statistics right after many rows arrive: every new statement gets a test with the `old_statistics` fixture.

### 5.5 Tests that must exist

- The process is stopped at each point (before, while preparing, while saving, just after): afterwards the file is imported exactly once, or not at all with a true message.
- The same ID sent twice at the same moment; two different IDs at once; another account's ID; the file missing; three failed attempts; an hour-old import.
- Cancel at each point, and Cancel racing the save.
- The account deleted, the password changed and the device signed out during an import. The first ends it; the other two don't.
- Old against new on 150 made-up accounts (as on 26 Dec): rows, numbers, answers and phone downloads the same.
- `test_two_accounts.py`, `test_db_security.py`, `test_retention.py` and `test_logs.py` cover both tables and all requests.
- Older apps: the sync tests of 4.0.0 and 4.1.0, Fapp and Kapp; and an import that outlasts the wait leaves nothing.
- The deploy rehearsal with an import running during the switch, and a restored backup that holds no imported file.
- The large imports of 26 Dec before and after, including five at once: API memory stays under 768 MB, and other people's statistics are not refused at 4 visits a second.

## 6. Step 2: Website

- `import-modal.tsx`: makes the ID once per chosen file and mode, and keeps it until an answer is certain. Sending keeps its limit of 5 minutes (step 0); after a lost connection it asks for the state first, and sends again only with the same ID.
- Asks for the state every 2 seconds while the page shows it, and once when it opens. Stops when the tab is hidden.
- When it is done, all cached data is read again, as now.
- Browser tests: closing and reopening halfway, the connection lost after sending, two tabs, Cancel, a refusal, the largest file, all four themes.
- The privacy text says that an imported file is kept until its import ends, and then deleted: [privacy-and-retention.md](../../product/privacy-and-retention.md) and the website's privacy page, **with step 1**, since that is when it becomes true.

## 7. Step 3: Kapp, After `5.0.0`

- `ImportApi` sends the ID, and `AccountImport` asks for the state instead of answering `Unknown`. The sentence *"We're not sure the import went through…"* remains for a server that doesn't answer at all.
- This replaces the idea on hold in [after-the-first-version.md](../kotlin-android-rebuild/after-the-first-version.md) (looking for a newer *Data imported* row).
- The ID is kept on the phone, so an import started before Android closed the app is found again.
- Which laptop: [two-laptops.md](../kotlin-android-rebuild/two-laptops.md). Imports on a guest's phone never reach the server and don't change.

## 8. Considered and Not Chosen

- **Only longer waiting times** (step 0 alone). It cures most cases on the website, but nginx still ends at 60 seconds, a lost connection still leaves doubt, and the account stays locked for the whole import.
- **Letting own changes wait longer.** Each waiting change holds one of the process's 15 database connections; one person's phone could use them all up for everyone.
- **Saving in several steps, or before the numbers are given.** An import would no longer be all or nothing, or phones could skip rows for good.
- **Preparing the rows in tables of their own.** About a second faster, but four more tables with people's data to protect, clean up and keep equal to the real ones.
- **A separate container for imports.** Safer for memory, but it needs its own memory on the server, changes to the deploy scripts and a manual installation. Worth another look only if imports become frequent.
- **Sending the file in small pieces.** Survives bad connections better; far more to build in three apps, for files that are rarely large.

## 9. Risks

| Risk | Answer |
|---|---|
| The prepared way saves something differently from today | Old-against-new comparison before anything is pushed; same rule code |
| A person's file stays on the server | Deleted when the import ends, checked by housekeeping, unlogged, and a test that counts leftovers |
| Large files fill the disk | 10 waiting × 16 MB = 160 MB at most |
| The server is slower than this PC | Step 1 is measured on the local production copy with 2 cores before the push; the live server can't be measured by an agent |
| A rollback after step 1 | The old version ignores the new tables. Waiting imports don't run, and after an hour never will |
