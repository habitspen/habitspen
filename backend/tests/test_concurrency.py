"""Many requests at once, as PostgreSQL really runs them.

These guard the rules in app/services/store.py: changes to one account happen
one at a time under the account's lock, the sync cursor never passes a change a
device hasn't received, and two identical saves at the same moment never fail.

The tests use real threads against the real database, so each run is a little
different. Each one was checked against the bug it guards (see backend/AGENTS.md).
"""

import threading
import time
import uuid
from collections.abc import Callable
from datetime import date, timedelta

from fastapi.routing import iter_route_contexts

from app.deps import SAFE_METHODS, get_writer
from app.main import app
from app.services.store import now_ms

from .conftest import EMAIL, PASSWORD, add_account, client_for, user_id

FIRST_DAY = date(2026, 1, 1)
ROUNDS = 40  # saves per writing thread


def day(i: int) -> str:
    return (FIRST_DAY + timedelta(days=i)).isoformat()


def run_together(*jobs: Callable[[], None]) -> list[BaseException]:
    """Start the jobs at the same moment, wait for them, return what they raised."""
    start = threading.Barrier(len(jobs))
    errors: list[BaseException] = []

    def wrapped(job):
        try:
            start.wait()
            job()
        except BaseException as error:  # noqa: BLE001  (reported by the test)
            errors.append(error)

    threads = [threading.Thread(target=wrapped, args=(job,)) for job in jobs]
    for thread in threads:
        thread.start()
    for thread in threads:
        thread.join(timeout=120)
    assert not any(thread.is_alive() for thread in threads), "a thread got stuck"
    return errors


def ok(response, *expected: int) -> dict | None:
    assert response.status_code in (expected or (200,)), f"{response.status_code}: {response.text}"
    return response.json() if response.content else None


class Device:
    """A phone that only downloads: it keeps every row the server sends it."""

    def __init__(self, client):
        self.client = client
        self.cursor = 0
        self.rows: dict[tuple, dict] = {}
        self.syncs = 0

    def sync(self) -> None:
        reply = ok(self.client.post("/api/sync", json={"cursor": self.cursor}))
        self.cursor = reply["cursor"]
        self.syncs += 1
        self.rows.update(rows_by_key(reply["changes"]))


def rows_by_key(changes: dict) -> dict[tuple, dict]:
    keyed = {}
    for table, rows in changes.items():
        for row in rows:
            key = (row["habit_id"], row["day"]) if table == "entries" else row.get("id", row.get("day"))
            keyed[(table, key)] = row
    return keyed


# ---------------------------------------------------------------- the account lock


def test_every_write_route_takes_the_account_lock():
    """A route that changes data without the lock could save a change based on stale data."""

    def uses(dependant, function) -> bool:
        return any(d.call is function or uses(d, function) for d in dependant.dependencies)

    # Sign-in has no account yet; sync takes the lock in the store, and only when it saves.
    # The account routes used without a session (sign-up, emailed links) take
    # the account's lock themselves once they know which account it is
    # (routers/account.py: _find_link, the reset code's lookup, and sign-up's
    # lock on the address).
    exempt = {
        ("POST", "/api/auth/login"),
        ("POST", "/api/sync"),
        ("POST", "/api/oauth/register"),
        ("POST", "/api/oauth/token"),
        ("POST", "/api/oauth/revoke"),
        # POST /mcp acquires store.lock_user(db, auth.user_id) for write tools; DELETE /mcp returns 405.
        ("POST", "/mcp"),
        ("DELETE", "/mcp"),
        # They change only the import itself, in single statements that say what
        # it must be like (app/import_jobs.py). While an import's rows are saved
        # the account is locked, and just then its state matters to the app.
        ("POST", "/api/import"),
        ("POST", "/api/imports/{import_id}/cancel"),
        *(
            ("POST", f"/api/auth/{path}")
            for path in (
                "signup",
                "verify",
                "verify/resend",
                "verify/refuse",
                "links/check",
                "password/forgot",
                "password/code",
                "password/reset",
                "email/confirm",
                "delete/request",
                "delete/confirm",
                "not-me",
            )
        ),
    }
    unlocked = [
        (method, route.path)
        for route in iter_route_contexts(app.routes)
        if hasattr(route.original_route, "dependant")
        for method in route.methods
        if method not in SAFE_METHODS
        and (method, route.path) not in exempt
        and not uses(route.original_route.dependant, get_writer)
    ]
    assert not unlocked, f"Use WriteAuthDep (app/deps.py) in: {unlocked}"


# ---------------------------------------------------------------- the sync trap


def test_a_device_that_keeps_syncing_receives_every_change(web):
    """Two phones and two browser tabs save for one account while a third phone
    syncs over and over. In the end the third phone must hold exactly what the
    server holds: a change it skipped once is skipped for good."""
    account = user_id(EMAIL)
    habits = [
        ok(web.post("/api/habits", json={"name": f"Habit {i}", "kind": "check", "start_date": day(0)}), 201)
        for i in range(5)
    ]
    shared = habits[4]  # everyone renames this one, to collide on the same row

    watcher = Device(client_for(account, browser=False))
    writers_done = threading.Event()

    def let_the_watcher_keep_up(i: int) -> None:
        """Normally it is far ahead. On a machine that hardly lets it run, the
        writers wait: otherwise there would be nothing to see."""
        while watcher.syncs < i and not writers_done.is_set():
            time.sleep(0.001)

    def phone_saves(k: int) -> Callable[[], None]:
        client = client_for(account, browser=False)

        def job():
            for i in range(ROUNDS):
                let_the_watcher_keep_up(i)
                now = now_ms()
                changes = {
                    "entries": [
                        {"habit_id": habits[k]["id"], "day": day(i), "value": 100, "note": f"p{k}-{i}", "updated_at": now}
                    ],
                    "day_notes": [{"day": day(i), "note": f"phone {k} on day {i}", "updated_at": now}],
                }
                if i % 5 == 0:
                    changes["habits"] = [{**shared, "name": f"phone {k}, round {i}", "updated_at": now}]
                ok(client.post("/api/sync", json={"cursor": 0, "changes": changes}))

        return job

    def browser_saves(k: int) -> Callable[[], None]:
        client = client_for(account, browser=True)

        def job():
            for i in range(ROUNDS):
                let_the_watcher_keep_up(i)
                ok(client.put(f"/api/entries/{habits[k]['id']}/{day(i)}", json={"value": 100, "note": f"w{k}-{i}"}))
                if i % 5 == 0:
                    ok(client.patch(f"/api/habits/{shared['id']}", json={"name": f"browser {k}, round {i}"}))
                if i % 3 == 0:
                    ok(client.put(f"/api/days/{day(i)}/note", json={"note": f"browser {k} on day {i}"}))

        return job

    def keep_syncing():
        try:
            while not writers_done.is_set():
                watcher.sync()
        finally:
            writers_done.set()  # whatever stopped it, nobody waits for it any more

    def writers():
        try:
            assert not run_together(phone_saves(0), phone_saves(1), browser_saves(2), browser_saves(3))
        finally:
            writers_done.set()

    errors = run_together(writers, keep_syncing)
    assert not errors, errors
    watcher.sync()  # one last time, after everything was saved

    everything = Device(client_for(account, browser=False))
    everything.sync()
    print(f"[watcher synced {watcher.syncs} times; final cursor {watcher.cursor}]")
    assert watcher.syncs > 20, "the watcher should have synced many times while the others saved"
    assert len(everything.rows) == 1 + 5 + 4 * ROUNDS + ROUNDS  # main journal, habits, entries, day notes
    missing = sorted(key for key in everything.rows if watcher.rows.get(key) != everything.rows[key])
    assert not missing, f"the watcher never received {len(missing)} change(s), e.g. {missing[:3]}"


# ---------------------------------------------------------------- identical requests at once


def test_identical_requests_at_the_same_moment_never_fail(web):
    me = user_id(EMAIL)
    other = add_account("other@example.com", PASSWORD)
    same_category, same_habit = str(uuid.uuid4()), str(uuid.uuid4())

    # The same create, eight times at once: one is created, the rest hear it exists.
    replies = []
    category = {"id": same_category, "name": "Mind"}
    habit = {"id": same_habit, "name": "Read", "kind": "check", "start_date": day(0)}
    for path, body in (("/api/categories", category), ("/api/habits", habit)):
        clients = [client_for(me, browser=True) for _ in range(8)]
        replies = []
        assert not run_together(*(lambda c=c: replies.append(c.post(path, json=body)) for c in clients))
        assert sorted(r.status_code for r in replies) == [201] + [409] * 7, [r.text for r in replies]

    # Two accounts creating the same new id at once: one gets it. The winner's
    # other tabs hear it exists; the other account hears "not found", as for
    # any id it can't have, so nothing is revealed about the other account.
    contested = {**habit, "id": str(uuid.uuid4())}
    clients = [client_for(account, browser=True) for account in (me, other) for _ in range(3)]
    replies = []
    assert not run_together(*(lambda c=c: replies.append(c.post("/api/habits", json=contested)) for c in clients))
    assert sorted(r.status_code for r in replies) == [201, 404, 404, 404, 409, 409], [r.text for r in replies]

    # The same sync upload from one phone, sent six times at once (a retry storm).
    upload = {
        "cursor": 0,
        "changes": {
            "habits": [
                {
                    "id": str(uuid.uuid4()),
                    "name": "Walk",
                    "kind": "check",
                    "schedule": [{"start": day(0), "weekdays": 127}],
                    "start_date": day(0),
                    "updated_at": now_ms(),
                }
            ],
            "day_notes": [{"day": day(1), "note": "same", "updated_at": now_ms()}],
        },
    }
    upload["changes"]["entries"] = [
        {"habit_id": upload["changes"]["habits"][0]["id"], "day": day(1), "value": 100, "updated_at": now_ms()}
    ]
    phones = [client_for(me, browser=False) for _ in range(6)]
    replies = []
    assert not run_together(*(lambda c=c: replies.append(c.post("/api/sync", json=upload)) for c in phones))
    assert [r.status_code for r in replies] == [200] * 6, [r.text for r in replies]

    # Two accounts uploading rows with the same new ids at once: no failure, one owner.
    race = {"cursor": 0, "changes": {"habits": [{**upload["changes"]["habits"][0], "id": str(uuid.uuid4())}]}}
    phones = [client_for(account, browser=False) for account in (me, other) for _ in range(3)]
    replies = []
    assert not run_together(*(lambda c=c: replies.append(c.post("/api/sync", json=race)) for c in phones))
    assert [r.status_code for r in replies] == [200] * 6, [r.text for r in replies]
    owners = {
        account
        for account in (me, other)
        if any(h["id"] == race["changes"]["habits"][0]["id"] for h in client_for(account, True).get("/api/habits").json())
    }
    assert len(owners) == 1

    # The same tick from several browser tabs at once.
    habit_id = upload["changes"]["habits"][0]["id"]
    tabs = [client_for(me, browser=True) for _ in range(6)]
    replies = []
    assert not run_together(
        *(lambda c=c: replies.append(c.put(f"/api/entries/{habit_id}/{day(2)}", json={"value": 100})) for c in tabs)
    )
    assert [r.status_code for r in replies] == [200] * 6, [r.text for r in replies]
