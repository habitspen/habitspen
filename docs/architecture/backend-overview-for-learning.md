# The Habits Pen Backend, for Learning

Written 22 Dec 2026 from the code, for **an AI tutor** and the **owner of this project**, who wants to understand it. The playground in §7 was tried out on that day. The exact reference for people who work on it is [backend-data-and-sync.md](backend-data-and-sync.md) and [backend-security-and-ops.md](backend-security-and-ops.md); this page is the way in.

---

## 1. For the Tutor

- **Who you teach:** the owner of Habits Pen. They know very well what the app does and have a high-level idea of servers and databases. They have not learned Python, SQL or any framework, and they say so. They want to get up to speed quickly.
- **How:** one small idea at a time, always tied to something they know from the app ("when you tick *Read*, this function runs"). Explain each new word the first time. Show real code from this repository, at most 15 lines at once, and ask them to say in their own words what it does before you go on. Prefer running something over reading about it (§7).
- **Language first, framework second.** Most confusion here comes from meeting Python, FastAPI, SQLAlchemy and Pydantic in the same line. Say which of the four a piece of code belongs to.
- **Order:** §9. Don't start with sync, row-level security or the deploy; they are the hardest parts and make sense only later.
- **Limits:** read and run, don't change. Use only the throwaway database of §7, never the database called `habits` (the owner's own data), never the folder `backend/data/`, never the live server. Never commit or push. If you find what looks like a bug, tell the owner; don't fix it during a lesson.

---

## 2. The Backend in One Minute

The website and the Android app are two faces. The **backend** is the one program on the server they both talk to. It does three things:

1. **Checks who is asking.** Are you signed in, and is this your habit?
2. **Applies the rules.** A check habit is 0 or 100, never 50. At most 512 active habits. How a score is counted.
3. **Remembers.** It stores everything in a database and gives it back when asked.

```text
 Website ─┐
 Android ─┼──►  nginx  ──►  the API (Python, FastAPI)  ──►  PostgreSQL
 AI apps ─┘   front door     checks, rules, answers         the memory
```

The two sides talk over **HTTP**, the same thing a browser uses to open a page: a **request** goes in ("PUT this value for this habit on this day"), a **response** comes back. The data inside is **JSON**, plain text such as `{"value": 100}`. A program that offers such requests is called an **API**.

The Android app also keeps its own copy of everything on the phone, so it works without the internet; it exchanges changes with the backend through one special request, *sync* (§6).

---

## 3. The Tools, and What Each One Is For

| Tool | What it is | Its job here |
|---|---|---|
| **Python** 3.14 | the language everything is written in | — |
| **FastAPI** | a framework: a ready-made skeleton for APIs | connects an address such as `PUT /api/entries/…` to a Python function |
| **uvicorn** | the program that listens on the network and hands each request to FastAPI | `python -m uvicorn app.main:app` starts the backend |
| **Pydantic** | checks the shape of data | turns incoming JSON into Python objects, or refuses it with a clear message |
| **PostgreSQL** 18 | the database: tables with rows, on disk, safe when many people write at once | users, habits, ticks, journals |
| **SQL** | the language databases understand | `SELECT … FROM habits WHERE …` |
| **SQLAlchemy** | lets Python code talk to the database with Python classes instead of SQL text | `Habit`, `Entry` in `models.py` |
| **psycopg** | the cable between Python and PostgreSQL | used by SQLAlchemy; you rarely see it |
| **Alembic** | keeps a numbered history of changes to the tables ("migrations") | 24 so far, `0001` to `0024` |
| **uv** | installs the exact versions of all packages | `uv sync --locked`; versions are in `uv.lock` |
| **pytest** | runs the tests | 643 tests |
| **Docker** | runs programs in sealed boxes ("containers") | PostgreSQL on this PC; everything on the server |

---

## 4. The Folders

About 14,700 lines of Python in `backend/app/`. The parts you need first are in bold.

| Where | What it holds |
|---|---|
| **`app/main.py`** | the start: creates the FastAPI app, plugs in the routers, decides how errors are answered |
| **`app/routers/`** | one file per subject, holding the addresses: `habits.py`, `groups.py`, `journal.py`, `stats.py`, `auth.py` (log in and out), `account.py` (sign up, passwords, deletion), `sync.py`, `imports.py`, `mcp_settings.py`, `oauth.py` |
| **`app/schemas.py`** | the shapes of what may come in and what goes out (Pydantic) |
| **`app/models.py`** | the tables of the database as Python classes (SQLAlchemy) |
| **`app/services/store.py`** | the only place that saves people's data. All rules about saving are here |
| `app/import_jobs.py`, `app/services/importer.py` | importing a file: one import after the other in the background; what a file may hold |
| **`app/services/scoring.py`** | how scores and streaks are counted. 217 lines, no database: the best file to read first |
| `app/deps.py` | "who is asking?", run before almost every request |
| `app/db.py`, `app/config.py` | the connection to the database; the settings and limits |
| `app/security.py`, `limits.py`, `gate.py`, `email_guard.py` | passwords and tokens; "too many tries, wait"; looking up a sign-in; stopping email abuse |
| `app/housekeeping.py` | an hourly clean-up of old deleted things |
| `app/mail.py`, `emails.py` | sending emails and their texts |
| `app/mcp/` | the door for AI apps (Claude, ChatGPT) |
| `app/logs.py`, `observe.py`, `monitor.py`, `watchdog.py` | notes on what happened, counting, and raising an alarm when something breaks |
| `alembic/versions/` | the numbered table changes |
| `tests/` | the tests |
| `devdb.py` | helper for the database on this PC |

**The chain to remember:** `router` (the address) → `schema` (is the shape right?) → `store` (is it allowed? save it) → `model` (the table).

---

## 5. One Tick, From Thumb to Database

You tick *Read* on the website. The browser sends:

```text
PUT /api/entries/320f3a23-…/2026-12-22
{"value": 100}
```

**Step 1 · nginx** receives it from the internet over an encrypted connection and passes it to the API.

**Step 2 · The right function is found.** In `app/routers/habits.py`:

```python
@router.put("/entries/{habit_id}/{day}", response_model=EntryRow)
def put_entry(habit_id: str, day: Day, body: EntryPut, auth: WriteAuthDep, db: DbDep):
    habit = _get_habit(db, auth.user.id, habit_id)
```

- `@router.put(...)` (a *decorator*) is FastAPI: "when this address is asked for with PUT, call the function below".
- `habit_id` and `day` are cut out of the address. `day: Day` means FastAPI checks that it is a real date between 2000 and 2100 before the function even starts.
- `auth` and `db` are *dependencies*: FastAPI runs other functions first and hands in the results.

**Step 3 · Is the shape right?** `body: EntryPut` is Pydantic, in `app/schemas.py`:

```python
class EntryPut(BaseModel):
    value: Percent
    note: Note | None = None  # None keeps the existing note
```

`Percent` is a whole number from 0 to 100. Send `"value": "lots"` and the answer is `422`; your function never runs.

**Step 4 · Who is asking?** `WriteAuthDep` runs `get_auth` in `app/deps.py`. The browser sent a cookie, the phone would send a *token*: a long random text it was given at log-in. The server keeps only a scrambled form of it (a *hash*) and looks for that. Not found, or not used for 14 days: `401 Not signed in`. Then `get_writer` **locks the account**, so two changes to the same account happen one after the other, never mixed.

**Step 5 · Is it your habit?** `_get_habit` looks it up. If it belongs to someone else, the answer is the same as if it didn't exist: `404 Habit not found`.

**Step 6 · The rules.** `store.apply_entry` in `app/services/store.py`:

```python
if habit.kind != KIND_PERCENT and row["value"] not in (0, 100):
    raise Rejected("invalid_value", "This habit only accepts 0 or 100")
```

It also refuses days in the future, checks the limits, and keeps the newest change when two devices disagree.

**Step 7 · Save.** One SQL statement either adds the row or updates it. The account's change counter goes up by one; that number is how phones later find out what is new. `db.commit()` makes it final: before it nothing is saved, after it everything is, even if the power fails.

**Step 8 · Answer.** The saved row goes back as JSON, in the shape `EntryRow`, with the number `200`, "it worked".

**The numbers you will meet:** `200` worked · `204` worked, nothing to say · `401` not signed in · `403` not allowed · `404` not found · `409` already exists · `422` understood, but the content isn't allowed · `426` your app is too old · `429` too many tries, wait · `500` the server made a mistake · `503` busy, try again.

---

## 6. The Ideas Behind It

**Tables and rows.** A table is like a sheet: columns with fixed types, one row per thing. The five to know:

| Table | One row is | Points to |
|---|---|---|
| `users` | an account | — |
| `habits` | a habit: name, kind, weight, schedule, colour | its user |
| `entries` | what was logged for one habit on one day (0–100, a note) | its habit |
| `categories` | a **Routine** (the old name stayed in the code) | its user |
| `journal_entries` | a journal entry | its user, its journal |

A row is found by its *primary key*: for a habit its ID, for an entry the pair (habit, day). That pair is why one habit can't have two values on one day.

**Nothing is stored that can be counted.** There is no "score" column. The score is worked out from the entries each time. In `scoring.py` (simplified): `earned = sum(weight × value)`, divided by the sum of the weights. Two habits of equal weight, one done: 50.

**Deleting leaves a marker.** If a habit's row simply vanished, a phone that was offline would never hear about it. So the text is wiped at once, and an empty row saying "deleted" stays for 90 days.

**Sync in four sentences.** Each account has a counter that goes up with every change, and every row remembers the number of its last change. The phone says "here is what I changed, and the last number I saw was 512". The server saves the phone's changes row by row, then sends every row with a number above 512. If the same thing was changed in two places, the newer change wins.

**One account can't see another, twice over.** The code asks only for the signed-in account's rows. In case somebody ever forgets that, PostgreSQL has its own rule on every table with personal data: this connection sees only account 17. That is *row-level security*.

**Passwords aren't stored.** Only a one-way scramble (Argon2) is. At log-in the typed password is scrambled the same way and compared. Nobody, the owner included, can read a password.

**The same rules in three languages.** Scoring exists in Python (server), TypeScript (website) and Kotlin (Android), because the apps must work it out on the spot. All three are tested against the same file of 112 examples, `shared/scoring-cases.json`, so they can't drift apart.

---

## 7. A Playground

A real copy of the backend with an empty database that disappears afterwards. Docker Desktop must be running. In PowerShell, window 1:

```powershell
cd backend
uv sync --locked                                          # once: installs the packages
.venv\Scripts\python devdb.py temp -- powershell          # starts PostgreSQL if needed; from here on: a throwaway database
.venv\Scripts\python -m alembic upgrade head              # creates the tables, step 0001 to 0024
.venv\Scripts\python -m app.cli create-user --email learner@example.com --password learning-1234
.venv\Scripts\python -m uvicorn app.main:app --host 127.0.0.1 --port 8765
```

Now open <http://127.0.0.1:8765/api/docs> in a browser: every address of the API, with its shapes, made by FastAPI from the code. (It exists on this PC only, not on the live server.)

Window 2, talking to it:

```powershell
$api = 'http://127.0.0.1:8765/api'
$login = Invoke-RestMethod "$api/auth/login" -Method Post -ContentType 'application/json' -Body '{"email":"learner@example.com","password":"learning-1234","platform":"other"}'
$me = @{ Authorization = "Bearer $($login.token)" }        # the proof of who you are
$today = (Get-Date).ToString('yyyy-MM-dd')

# make two habits
$read = Invoke-RestMethod "$api/habits" -Method Post -Headers $me -ContentType 'application/json' -Body (@{name='Read'; kind='check'; start_date=$today} | ConvertTo-Json)
$walk = Invoke-RestMethod "$api/habits" -Method Post -Headers $me -ContentType 'application/json' -Body (@{name='Walk'; kind='check'; start_date=$today} | ConvertTo-Json)

# tick one, then look at the day: score 50, due 2, done 1
Invoke-RestMethod "$api/entries/$($read.id)/$today" -Method Put -Headers $me -ContentType 'application/json' -Body '{"value":100}'
Invoke-RestMethod "$api/days/$today" -Headers $me
```

Two mistakes worth making on purpose:

- send `{"value":50}` for *Read* → `422`, *"This habit only accepts 0 or 100"* (step 6 of §5);
- leave out `-Headers $me` → `401`, *"Not signed in"* (step 4).

In window 1, `Ctrl+C` stops the server and `exit` removes the database.

**Tests** (they make their own throwaway database):

```powershell
.venv\Scripts\python -m pytest tests/test_scoring_cases.py     # 19 tests, under a minute
.venv\Scripts\python -m pytest                                 # all 643
```

---

## 8. How It Runs for Real

- **On the server** each part is a Docker container: two copies of the API's process, PostgreSQL, the website, a backup program and a watchdog. nginx stands in front.
- **A new version** goes live when the owner pushes to `main`: GitHub runs all tests, builds the containers, and the server starts the new version beside the old one, checks it, and only then switches over ("blue/green"). If the check fails, the old one stays.
- **The tables change first, separately,** and always in a way the old version can live with, so going back is possible.
- **Settings** come from environment variables beginning with `HABITS_` (`app/config.py`), such as the database's address and the limits. Secrets are only on the server, never in the code.
- **Backups** run all the time to another company's storage, encrypted.
- **When something breaks,** every request has an ID that appears in the log and in the error message, and the watchdog sends an alarm.

---

## 9. A Learning Order

Each step is one or two sessions. "Done when" is the owner's own test.

| # | Learn | With | Done when you can |
|---|---|---|---|
| 1 | Python basics: values, `if`, functions, lists, dictionaries, `for` | `is_success` and `day_score` in `services/scoring.py` | work out by hand what `day_score([(2, 100), (2, 0)])` gives, then run it |
| 2 | Classes, type hints (`value: int`), imports, `None`, exceptions | `Plan` in `scoring.py`; `errors.py` | say what `int \| None` means and why it is there |
| 3 | HTTP and JSON | §7, window 2 | explain 401, 404 and 422 with an example each |
| 4 | FastAPI: routes, parameters, dependencies | `put_entry` and `get_day` in `routers/habits.py` | find the function behind any address in `/api/docs` |
| 5 | Pydantic | `EntryPut`, `HabitCreate` in `schemas.py` | predict which requests get a 422 |
| 6 | SQL and tables: `SELECT`, `WHERE`, keys, `INSERT`, `UPDATE` | `Habit`, `Entry` in `models.py` | write the query for "all ticks of this habit in December" |
| 7 | SQLAlchemy, transactions, commit | `habit_entries` in `routers/habits.py`, then `apply_entry` in `store.py` | say what happens if the program stops just before `db.commit()` |
| 8 | Tests | `tests/test_habits.py` | read a test and say which rule it protects |
| 9 | Log-in, hashes, tokens, cookies | `deps.py`, `security.py`, `login` in `routers/auth.py` | explain why a stolen database doesn't reveal passwords |
| 10 | Migrations | `alembic/versions/0009_*.py` (a small one) | say why the live tables aren't simply edited |
| 11 | Sync | the text at the top of `routers/sync.py` and of `services/store.py` | explain how a phone finds out about a deleted habit |
| 12 | Row-level security, Docker, deploy, backups | [backend-security-and-ops.md](backend-security-and-ops.md), `deploy/README.md` | draw the path from "git push" to the live site |

**Small exercises along the way**

1. In the playground, make a third habit with `weight` 3 and predict the day's score before asking for it.
2. Make a habit of kind `percent`, log 40, and explain why it counts as *done* for the streak but not as complete.
3. Archive a habit and find out from `scoring.py` why old days keep their score.
4. Find the place where 512 active habits is written, and the place that enforces it.
5. Pick any sentence the app shows when it refuses something, and search the code for it.

---

## 10. Words

| Word | Meaning |
|---|---|
| **Endpoint / route** | one address of the API plus GET, POST, PUT, PATCH or DELETE |
| **GET · POST · PUT · PATCH · DELETE** | read · create · set · change a part · remove |
| **Framework** | a skeleton somebody else wrote; you fill in your parts, and it calls them |
| **Library / package** | code somebody else wrote; you call it |
| **Dependency (FastAPI)** | a function FastAPI runs first, handing its result to yours |
| **ORM** | what SQLAlchemy is: rows as objects |
| **Session (database)** | one conversation with the database |
| **Session (log-in)** | one signed-in device |
| **Transaction** | several changes that happen all together or not at all |
| **Lock** | "wait your turn": one change per account at a time |
| **Migration** | a numbered step that changes the tables |
| **Hash** | a one-way scramble: easy to make, impossible to undo |
| **Token** | a long random text that proves a device is signed in |
| **Middleware** | code that runs around every request, for logging for example |
| **Environment variable** | a setting given to a program from outside |
| **UUID** | a random ID so long that two never collide, so a phone can make one while offline |
