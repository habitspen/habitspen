"""Imports in the background (app/import_jobs.py): exactly once or not at all,
whatever happens meanwhile, and always a true answer.

What an import saves is tested in test_import.py and test_import_same.py.
"""

import json
import os
import subprocess
import sys
import threading
import time
import uuid
from contextlib import contextmanager
from datetime import date, timedelta

import pytest
from psycopg import errors as pg_errors
from sqlalchemy import event, func, select, text
from sqlalchemy.exc import OperationalError

from app import housekeeping, import_jobs, limits
from app.config import get_settings
from app.db import engine
from app.models import (
    Activity, Category, DayNote, Entry, Habit, Import, ImportFile, Journal, JournalEntry, User,
)
from app.services import importer, store

from .conftest import DATABASE, EMAIL, PASSWORD, OwnerSession, add_account, client_for, imports_idle, user_id
from .test_import import DAY, _backup, _measured, _owner

FILE = {"mode": "merge", **_backup(6)}
INTERRUPTED = "The import was interrupted. Nothing changed."
BUSY = "The server is busy. Try again in a moment."


# ---------------------------------------------------------------- helpers


def send(client, file=FILE, key=None):
    return client.post("/api/import", json=file, headers={"X-Import-Id": key or str(uuid.uuid4())})


def sent_id(client, file=FILE) -> str:
    reply = send(client, file)
    assert reply.status_code == 202, reply.text
    return reply.json()["id"]


def state(client, key) -> dict:
    reply = client.get(f"/api/imports/{key}")
    assert reply.status_code == 200, reply.text
    return reply.json()


def ended(client, key, within=60) -> dict:
    give_up = time.monotonic() + within
    while (now := state(client, key))["state"] in import_jobs.UNFINISHED:
        assert time.monotonic() < give_up, now
        time.sleep(0.02)
    return now


def held(account=None) -> dict[str, int]:
    """What the account holds that an import could have brought, and what is
    left of the imports themselves."""
    account = account or user_id(EMAIL)
    with OwnerSession() as db:
        counts = {
            model.__tablename__: db.scalar(select(func.count()).select_from(model).where(model.user_id == account))
            for model in (Habit, Entry, DayNote, JournalEntry, ImportFile)
        }
        counts["activity"] = db.scalar(
            select(func.count()).select_from(Activity).where(Activity.user_id == account, Activity.kind == "import")
        )
    return counts


NOTHING = {"habits": 0, "entries": 0, "day_notes": 0, "journal_entries": 0, "import_files": 0, "activity": 0}
ONCE = {"habits": 2, "entries": 12, "day_notes": 6, "journal_entries": 6, "import_files": 0, "activity": 1}


def change(key, **values):
    with OwnerSession() as db:
        db.query(Import).filter(Import.id == key).update(values)
        db.commit()


@pytest.fixture
def by_hand(monkeypatch):
    """The import thread doesn't notice what arrives: the test calls
    ``import_jobs.work()`` itself, as another process would."""
    imports_idle()
    monkeypatch.setattr(import_jobs, "_wake", threading.Event())


@contextmanager
def stopped_at(monkeypatch, owner, name):
    """The import thread (or whoever works) pauses when it calls ``name``,
    until the block ends. Yields once it is there."""
    there, go_on = threading.Event(), threading.Event()
    real = getattr(owner, name)

    def pause(*args, **kwargs):
        there.set()
        assert go_on.wait(60)
        return real(*args, **kwargs)

    monkeypatch.setattr(owner, name, pause)

    class Point:
        @staticmethod
        def reached():
            assert there.wait(30), "never got there"
            monkeypatch.setattr(owner, name, real)

    try:
        yield Point
    finally:
        go_on.set()
        monkeypatch.setattr(owner, name, real)


class HandClock:
    """The clock of ``import_jobs.wait_for``, moved by hand: how soon a busy
    machine gets anywhere then doesn't decide what an app that waits is told."""

    def __init__(self, monkeypatch) -> None:
        self.now, self.looks = 0.0, 0
        monkeypatch.setattr(import_jobs, "time", self)

    def monotonic(self) -> float:
        self.looks += 1
        return self.now


PREPARING = (store, "new_day_note")
SAVING = (store, "save_day_notes")


# ---------------------------------------------------------------- the requests


def test_a_file_is_answered_at_once_and_its_import_can_be_followed(web, phone, monkeypatch):
    assert web.get("/api/imports/current").json() is None
    key = str(uuid.uuid4())
    with stopped_at(monkeypatch, *PREPARING) as point:
        reply = send(web, key=key)
        assert reply.status_code == 202
        first = reply.json()
        assert first["id"] == key and first["state"] in ("waiting", "running")
        assert first["size"] > 100 and first["counts"] is first["message"] is first["finished_at"] is None
        point.reached()
        running = state(web, key)
        assert (running["state"], running["mode"]) == ("running", "merge") and running["started_at"] >= first["created_at"]
        # Any device of the account sees it, not only the one that sent it.
        assert phone.get("/api/imports/current").json() == running
    done = ended(web, key)
    assert done["state"] == "done" and done["message"] is None and done["finished_at"] >= done["started_at"]
    assert done["counts"] == {"categories": 0, "groups": 0, "habits": 2, "entries": 12, "day_notes": 6, "journals": 0,
                              "journal_entries": 6, "journal_prompts": 0}
    assert set(done) == {"id", "state", "mode", "size", "created_at", "started_at", "finished_at", "counts", "message"}
    assert held() == ONCE
    [seen] = [one for one in web.get("/api/auth/activity").json()["items"] if one["kind"] == "import"]
    assert "merge" in seen["title"] and "Web browser" in json.dumps(seen)


def test_the_newest_import_is_shown_for_seven_days(web):
    old = sent_id(web)
    ended(web, old)
    new = sent_id(web)
    ended(web, new)
    assert web.get("/api/imports/current").json()["id"] == new
    week = 7 * 24 * 3600 * 1000
    change(new, created_at=store.now_ms() - week - 1000)
    change(old, created_at=store.now_ms() - week - 2000)
    assert web.get("/api/imports/current").json() is None


def test_a_refused_file_says_why_and_that_nothing_changed(web):
    file = {**FILE, "entries": [{"habit_id": FILE["habits"][0]["id"], "day": DAY.isoformat(), "value": 50}]}
    failed = ended(web, sent_id(web, file))
    assert (failed["state"], failed["counts"]) == ("failed", None)
    assert failed["message"] == "This habit only accepts 0 or 100. Nothing changed."
    assert held() == NOTHING


@pytest.mark.parametrize(
    ("body", "message"),
    [
        (b'{"mode": ', "This file can't be read. Nothing changed."),
        (b"\xff\xfe", "This file can't be read. Nothing changed."),
        (b"[" * 100_000, "This file can't be read. Nothing changed."),
        (b'{"habits": 5}', "This file can't be read: habits: Input should be a valid list. Nothing changed."),
        # A name that no text can hold, in the reason for a refusal.
        (json.dumps({"habits": [{"id": "a", "name": "Gym \ud800\x00", "kind": "check", "start_date": "2025-01-06",
                     "schedule": [{"start": (date(2025, 1, 6) + timedelta(weeks=i)).isoformat(), "weekdays": 1 + i % 2}
                                  for i in range(61)]}]}).encode(),
         "The days of Gym ? have changed too many times to save the habit without changing its past. Nothing changed."),
    ],
)
def test_what_is_no_file_fails_with_a_sentence(web, body, message):
    key = str(uuid.uuid4())
    reply = web.post("/api/import", content=body, headers={"content-type": "application/json", "X-Import-Id": key})
    assert reply.status_code == 202
    failed = ended(web, key)
    assert (failed["state"], failed["message"]) == ("failed", message)


def test_what_can_be_refused_at_once_is_never_stored(web, monkeypatch):
    key = {"X-Import-Id": str(uuid.uuid4())}
    assert web.post("/api/import", content=b"", headers=key).status_code == 422
    assert web.post("/api/import", content=b"{}", headers={**key, "content-type": "text/plain"}).status_code == 422
    for bad in ("nonsense", str(uuid.uuid4()).upper(), "x" * 5000):
        assert web.post("/api/import", json=FILE, headers={"X-Import-Id": bad}).status_code == 422
    monkeypatch.setattr(get_settings(), "max_import_bytes", 1000)
    assert web.post("/api/import", content=b" " * 1001, headers={**key, "content-type": "application/json"}).status_code == 413
    # Sent in pieces, without saying how long it is.
    pieces = web.post("/api/import", content=iter([b" " * 600] * 2), headers={**key, "content-type": "application/json"})
    assert pieces.status_code == 413
    assert web.get("/api/imports/current").json() is None and held() == NOTHING


def test_asking_for_the_state_is_not_heavy_work_but_a_file_is():
    assert limits.is_heavy("/api/import") and limits.is_heavy("/api/export")
    assert not limits.is_heavy("/api/imports/current")


def test_files_are_limited_per_minute_but_the_same_one_again_is_not_counted(web, monkeypatch):
    monkeypatch.setattr(get_settings(), "imports_per_account_per_minute", 1)
    key = sent_id(web)
    ended(web, key)
    assert send(web, key=key).json()["state"] == "done"
    assert send(web).status_code == 429


# ---------------------------------------------------------------- the same one twice, two at once


def _together(*jobs):
    barrier, results = threading.Barrier(len(jobs)), [None] * len(jobs)

    def run(i, job):
        barrier.wait()
        results[i] = job()

    threads = [threading.Thread(target=run, args=(i, job)) for i, job in enumerate(jobs)]
    for thread in threads:
        thread.start()
    for thread in threads:
        thread.join(60)
    return results


def test_the_same_import_sent_twice_at_the_same_moment_is_one(web):
    account = user_id(EMAIL)
    clients = [client_for(account, browser=browser) for browser in (True, False)]
    for _ in range(3):
        before = held()
        key = str(uuid.uuid4())
        replies = _together(*(lambda c=c: send(c, key=key) for c in clients))
        assert [r.status_code for r in replies] == [202, 202], [r.text for r in replies]
        assert ended(web, key)["state"] == "done"
        after = held()
        assert {name: after[name] - before[name] for name in after if name != "day_notes"} == {
            name: n for name, n in ONCE.items() if name != "day_notes"}
    # Much later, with another file: it is still the same import, and stays as it is.
    assert send(web, {"mode": "replace"}, key=key).json()["state"] == "done"
    imports_idle()
    assert held() == after


def test_two_imports_of_one_account_at_once(web, by_hand):
    account = user_id(EMAIL)
    clients = [client_for(account, browser=browser) for browser in (True, False)]
    replies = _together(*(lambda c=c: send(c) for c in clients))
    assert sorted(r.status_code for r in replies) == [202, 409]
    [refused] = [r.json() for r in replies if r.status_code == 409]
    assert (refused["detail"], refused["code"]) == ("An import is already running.", "import_running")
    # An app that waits is told the same, instead of importing its file twice.
    assert web.post("/api/import", json=FILE).status_code == 409
    import_jobs.work()
    assert held() == ONCE
    assert send(web).status_code == 202


def test_an_import_of_another_account_is_as_unknown_as_any(web, by_hand):
    other = client_for(add_account("other@example.com", "another long password"), browser=True)
    key = sent_id(web)
    unknown = str(uuid.uuid4())
    for ask in (lambda c, k: c.get(f"/api/imports/{k}"), lambda c, k: c.post(f"/api/imports/{k}/cancel")):
        replies = [ask(other, k) for k in (key, unknown, "nonsense")]
        assert {(r.status_code, r.json()["detail"]) for r in replies} == {(404, "Import not found")}
    assert other.get("/api/imports/current").json() is None
    # The same id is an import of its own there: nothing tells that it is taken.
    reply = send(other, {"mode": "merge", "categories": [{"name": "Mine"}]}, key=key)
    assert reply.status_code == 202 and reply.json()["state"] == "waiting"
    import_jobs.work()
    assert state(web, key)["counts"]["habits"] == 2 and state(other, key)["counts"]["habits"] == 0
    assert held() == ONCE and [c["name"] for c in other.get("/api/categories").json()] == ["Mine"]


def test_only_so_many_wait_on_the_whole_server_and_the_first_comes_first(web, by_hand, monkeypatch):
    monkeypatch.setattr(import_jobs, "WAITING_AT_MOST", 2)
    clients = [web, *(client_for(add_account(f"{i}@example.com", "another long password"), browser=False) for i in "ab")]
    keys = [sent_id(client) for client in clients[:2]]
    full = send(clients[2])
    assert (full.status_code, full.json()["detail"], full.headers["retry-after"]) == (503, BUSY, "5")
    assert send(web, key=keys[0]).status_code == 202  # sent again: it waits already
    order = []
    real = import_jobs._import
    monkeypatch.setattr(import_jobs, "_import", lambda account, key: (order.append(key), real(account, key)))
    import_jobs.work()
    assert order == keys
    assert send(clients[2]).status_code == 202


# ---------------------------------------------------------------- a process that stops

CHILD = """
import sys, threading
from app import import_jobs
from app.services import importer, store

def hang(*_, **__):
    print("here", flush=True)
    threading.Event().wait()

def after(real, when=lambda *a: True):
    def run(*args, **kwargs):
        result = real(*args, **kwargs)
        if when(*args):
            hang()
        return result
    return run

point = sys.argv[1]
if point == "before":
    import_jobs._begin = hang
elif point == "begun":
    import_jobs.read_payload = hang
elif point == "preparing":
    store.new_day_note = hang
elif point == "ready to save":
    import_jobs._save = hang
elif point == "rows saved":
    store.save_day_notes = hang
elif point == "about to commit":
    import_jobs._end = after(import_jobs._end, lambda *a: a[4] == "done")
elif point == "just after":
    import_jobs._save = after(import_jobs._save)
import_jobs.work()
"""


@contextmanager
def _other_process(point):
    """Another API process that begins the import that waits, and hangs at ``point``."""
    process = subprocess.Popen(
        [sys.executable, "-c", CHILD, point], stdout=subprocess.PIPE, text=True, env={**os.environ, **DATABASE.env}
    )
    try:
        assert process.stdout.readline().strip() == "here"
        yield process
    finally:
        process.kill()
        process.wait(30)
        process.stdout.close()


@pytest.mark.parametrize(
    ("point", "shows", "attempts"),
    [
        ("before", "waiting", 1),
        ("begun", "running", 2),
        ("preparing", "running", 2),
        ("ready to save", "saving", 2),
        ("rows saved", "saving", 2),
        ("about to commit", "saving", 2),
        ("just after", "done", 1),
    ],
)
def test_a_process_killed_halfway_is_taken_over_and_the_file_is_imported_once(web, by_hand, point, shows, attempts):
    key = sent_id(web)
    with _other_process(point) as process:
        assert state(web, key)["state"] == shows
        import_jobs.work()  # this process looks: the import is not its business while the other one lives
        assert state(web, key)["state"] == shows
        assert held() == (ONCE if shows == "done" else NOTHING | {"import_files": 1})
        process.kill()
        process.wait(30)
    give_up = time.monotonic() + 30
    while state(web, key)["state"] != "done":  # as soon as PostgreSQL notices that the process is gone
        assert time.monotonic() < give_up
        import_jobs.work()
    import_jobs.work()
    assert held() == ONCE
    with OwnerSession() as db:
        assert db.scalar(select(Import.attempts).where(Import.id == key)) == attempts


def test_another_process_finds_what_was_left_behind_by_itself(web, by_hand, monkeypatch):
    key = sent_id(web)
    monkeypatch.setattr(import_jobs, "LOOK_EVERY_S", 0.05)
    import_jobs.stop()
    try:
        import_jobs.start()
        assert ended(web, key)["state"] == "done"
        imports_idle()
        # Nothing to do: it only asks.
        asked = []
        note = lambda _c, _cu, statement, *_: asked.append(statement)  # noqa: E731
        event.listen(engine, "before_cursor_execute", note)
        give_up = time.monotonic() + 30
        while len(asked) < 5 and time.monotonic() < give_up:
            time.sleep(0.02)
        event.remove(engine, "before_cursor_execute", note)
        assert len(asked) >= 5 and all(statement.startswith("SELECT") for statement in asked)
    finally:
        import_jobs.stop()
        monkeypatch.setattr(import_jobs, "LOOK_EVERY_S", 3600)
        import_jobs.start()
    assert held() == ONCE


def test_a_server_that_is_told_to_stop_gives_the_import_up(web, by_hand, monkeypatch):
    key = sent_id(web)
    thread = threading.Thread(target=import_jobs.work)
    with stopped_at(monkeypatch, *PREPARING) as point:
        thread.start()
        point.reached()
        monkeypatch.setattr(import_jobs, "_stop", threading.Event())
        import_jobs._stop.set()
    thread.join(30)
    assert not thread.is_alive() and held() == NOTHING | {"import_files": 1}
    import_jobs._stop.clear()  # the next version
    import_jobs.work()
    assert state(web, key)["state"] == "done" and held() == ONCE


class Killed(BaseException):
    """Ends the work like a process that dies: nothing after it runs."""


def test_a_file_that_brings_the_server_down_three_times_is_given_up(web, by_hand, monkeypatch):
    key = sent_id(web)
    real = store.new_day_note
    monkeypatch.setattr(store, "new_day_note", lambda *_: (_ for _ in ()).throw(Killed()))
    for attempt in (1, 2, 3):
        with pytest.raises(Killed):
            import_jobs.work()
        assert state(web, key)["state"] == "running"
    monkeypatch.setattr(store, "new_day_note", real)
    import_jobs.work()
    given_up = state(web, key)
    assert (given_up["state"], given_up["message"]) == ("failed", INTERRUPTED)
    assert held() == NOTHING
    assert send(web).status_code == 202  # the account isn't stuck


def test_an_import_whose_file_is_gone_says_so(web, by_hand):
    """PostgreSQL empties the files' table when it starts again after a crash."""
    key = sent_id(web)
    _owner("TRUNCATE import_files")
    import_jobs.work()
    gone = state(web, key)
    assert (gone["state"], gone["message"]) == ("failed", INTERRUPTED)
    assert held() == NOTHING


def test_an_import_that_waited_an_hour_is_not_begun_any_more(web, by_hand):
    key = sent_id(web)
    change(key, created_at=store.now_ms() - 61 * 60_000)
    import_jobs.work()
    late = state(web, key)
    assert (late["state"], late["message"]) == ("failed", "The import waited too long for its turn. Nothing changed.")
    assert held() == NOTHING


def test_two_processes_that_both_believe_it_is_theirs_save_it_once(web, by_hand, monkeypatch):
    """If the first one's connection with the lock breaks, a second begins
    while the first still works: the first finds out before it saves anything."""
    key = sent_id(web)
    account = user_id(EMAIL)
    for point in ((import_jobs, "_start_saving"), (import_jobs, "_save")):
        with stopped_at(monkeypatch, *point) as paused:
            first = threading.Thread(target=import_jobs._import, args=(account, key))
            first.start()
            paused.reached()
            import_jobs._import(account, key)  # the second one, without asking for the turn
            assert state(web, key)["state"] == "done"
        first.join(30)
        assert held() == ONCE and state(web, key)["state"] == "done"
        with OwnerSession() as db:
            for model in (JournalEntry, DayNote, Entry, Habit, Activity):
                db.query(model).delete()
            db.commit()
        key = sent_id(web)


# ---------------------------------------------------------------- cancelling


def cancelled(client, key):
    reply = client.post(f"/api/imports/{key}/cancel")
    assert reply.status_code == 200, reply.text
    return reply.json()


def test_cancelling_one_that_waits(web, by_hand):
    key = sent_id(web)
    after = cancelled(web, key)
    assert after["state"] == "cancelled" and after["finished_at"] and after["message"] is after["counts"] is None
    assert held() == NOTHING  # the file is gone at once
    import_jobs.work()
    assert state(web, key) == after and held() == NOTHING
    assert cancelled(web, key) == after  # twice is once
    assert send(web).status_code == 202


@pytest.mark.parametrize("point", [(import_jobs, "read_payload"), PREPARING, (import_jobs, "_start_saving")])
def test_cancelling_one_that_is_being_prepared(web, monkeypatch, point):
    with stopped_at(monkeypatch, *point) as paused:
        key = sent_id(web)
        paused.reached()
        assert cancelled(web, key)["state"] == "cancelled"
        assert held() == NOTHING
    imports_idle()
    assert state(web, key)["state"] == "cancelled" and held() == NOTHING


def test_a_cancelled_import_stops_soon(web, monkeypatch):
    """It looks now and then, not only at the end: the next one needn't wait."""
    monkeypatch.setattr(importer, "LOOK_EVERY_ROWS", 1)
    checked = []
    real = store.new_journal_entry
    monkeypatch.setattr(store, "new_journal_entry", lambda fields: checked.append(1) or real(fields))
    with stopped_at(monkeypatch, *PREPARING) as paused:
        key = sent_id(web)
        paused.reached()
        cancelled(web, key)
    imports_idle()
    assert checked == []


def test_cancelling_too_late_says_what_became_of_it(web, monkeypatch):
    with stopped_at(monkeypatch, *SAVING) as paused:
        key = sent_id(web)
        paused.reached()
        # It doesn't wait for the account's lock, which is held until this block
        # ends: that wait would run into the statement time limit, a 503.
        assert cancelled(web, key)["state"] == "saving"
    assert ended(web, key)["state"] == "done"
    assert cancelled(web, key)["state"] == "done" and held() == ONCE


def test_cancel_racing_the_save_has_one_winner(web, monkeypatch):
    monkeypatch.setattr(limits, "count_request", lambda *_, **__: None)
    outcomes = set()
    file = {"mode": "merge", "categories": [{"name": "R"}]}
    real = import_jobs._start_saving
    # How much later than the cancelling the saving starts, in seconds (below
    # zero: earlier). It moves towards whichever is losing, in bigger steps
    # until both have won once and then in smaller ones: on a machine of any
    # speed the two end up side by side, which is where a fault would show.
    later, step = 0.0, 0.002
    for i in range(40):
        if i >= 24 and len(outcomes) == 2:
            break
        barrier = threading.Barrier(2)

        def together(job, barrier=barrier, later=later):
            barrier.wait(30)
            time.sleep(max(later, 0))
            real(job)

        monkeypatch.setattr(import_jobs, "_start_saving", together)
        with OwnerSession() as db:
            db.query(Category).delete()
            db.commit()
        key = sent_id(web, file)
        barrier.wait(30)
        time.sleep(max(-later, 0))
        said = cancelled(web, key)["state"]
        last = ended(web, key)["state"]
        imports_idle()
        assert (said, last) in {("cancelled", "cancelled"), ("saving", "done"), ("done", "done")}
        with OwnerSession() as db:
            assert db.scalar(select(func.count()).select_from(Category)) == int(last == "done")
        outcomes.add(last)
        step = step / 2 if len(outcomes) == 2 else step * 2
        later += max(step, 0.0005) * (1 if last == "done" else -1)
    assert outcomes == {"cancelled", "done"}, "the race was never close"


# ---------------------------------------------------------------- the account meanwhile


def test_the_account_deleted_during_an_import_ends_it(web, monkeypatch):
    account = user_id(EMAIL)
    with stopped_at(monkeypatch, *PREPARING) as paused:
        sent_id(web)
        paused.reached()
        assert web.post("/api/auth/delete", json={"password": PASSWORD}).status_code == 204
    imports_idle()
    with OwnerSession() as db:
        for model in (User, Import, ImportFile, Habit, Entry, DayNote, Journal):
            assert db.scalar(select(func.count()).select_from(model)) == 0
    assert held(account) == NOTHING


def test_the_account_deleted_while_its_rows_are_saved_leaves_nothing_either(web, monkeypatch):
    account = user_id(EMAIL)
    replies = []
    with stopped_at(monkeypatch, *SAVING) as paused:
        sent_id(web)
        paused.reached()
        client = client_for(account, browser=True)
        thread = threading.Thread(
            target=lambda: replies.append(client.post("/api/auth/delete", json={"password": PASSWORD}))
        )
        thread.start()
        time.sleep(0.3)
        assert replies == []  # it waits for the rows, like any change to the account
    thread.join(30)
    imports_idle()
    assert replies[0].status_code == 204 and held(account) == NOTHING


@pytest.mark.parametrize("what", ["password", "sign-out"])
def test_the_import_goes_on_after_a_new_password_or_a_sign_out(web, phone, monkeypatch, what):
    with stopped_at(monkeypatch, *PREPARING) as paused:
        key = sent_id(phone)
        paused.reached()
        if what == "password":
            body = {"current_password": PASSWORD, "new_password": "a new long password"}
            assert web.post("/api/auth/password", json=body).status_code == 204
        else:
            assert phone.post("/api/auth/logout").status_code == 204
        assert phone.get(f"/api/imports/{key}").status_code == 401
    assert ended(web, key)["state"] == "done" and held() == ONCE
    [seen] = [one for one in web.get("/api/auth/activity").json()["items"] if one["kind"] == "import"]
    assert "Pixel" in json.dumps(seen)


def test_the_account_goes_on_saving_while_a_file_is_prepared(web, phone, monkeypatch):
    with stopped_at(monkeypatch, *PREPARING) as paused:
        key = sent_id(web, {**FILE, "mode": "replace"})
        paused.reached()
        # Were the account locked, this would run into the statement time limit, a 503.
        new = phone.post("/api/habits", json={"name": "Meanwhile", "kind": "check", "start_date": DAY.isoformat()})
        assert new.status_code == 201, new.text
    assert ended(web, key)["state"] == "done"
    # "Replace all" replaces what there is when it saves, that habit too.
    assert sorted(h["name"] for h in web.get("/api/habits").json()) == ["Read", "Water"]


@pytest.mark.parametrize("early", [True, False])
def test_a_limit_reached_while_a_file_was_prepared_still_holds(web, phone, monkeypatch, early):
    monkeypatch.setattr(get_settings(), "max_categories", 3)
    file = {**FILE, "categories": [{"name": "A"}, {"name": "B"}]}
    with stopped_at(monkeypatch, *PREPARING) as paused:
        if early:  # refused before any row is looked at
            for name in "XY":
                phone.post("/api/categories", json={"name": name})
        key = sent_id(web, file)
        if not early:
            paused.reached()
            for name in "XY":
                phone.post("/api/categories", json={"name": name})
        else:
            assert ended(web, key)["state"] == "failed"
    failed = ended(web, key)
    assert (failed["state"], failed["message"]) == ("failed", "Import exceeds the maximum of 3 routines. Nothing changed.")
    assert held() == NOTHING


# ---------------------------------------------------------------- when something goes wrong


def _no_time(*_, **__):
    raise OperationalError("statement", {}, pg_errors.QueryCanceled())


def test_a_database_without_time_is_asked_three_times(web, by_hand, monkeypatch):
    real, times = store.save_new, []

    def busy_twice(*args):
        times.append(1)
        _no_time() if len(times) < 3 else real(*args)

    monkeypatch.setattr(store, "save_new", busy_twice)
    key = sent_id(web)
    import_jobs.work()
    assert state(web, key)["state"] == "done" and held() == ONCE
    monkeypatch.setattr(store, "save_new", _no_time)
    key = sent_id(web)
    import_jobs.work()
    failed = state(web, key)
    assert (failed["state"], failed["message"]) == ("failed", f"{BUSY} Nothing changed.")
    assert held() == ONCE


@pytest.mark.parametrize("point", [(store, "new_entry"), (store, "save_new"), (importer, "_wipe_for_replace")])
def test_an_unexpected_error_is_told_apart_from_a_refusal(web, monkeypatch, point):
    def broken(*_, **__):
        raise RuntimeError("Read")

    monkeypatch.setattr(*point, broken)
    file = {**FILE, "mode": "replace"}
    failed = ended(web, sent_id(web, file))
    message = "Something went wrong on the server. Nothing changed."
    assert (failed["state"], failed["message"]) == ("failed", message)
    waited = client_for(user_id(EMAIL), browser=False).post("/api/import", json=file)
    assert (waited.status_code, waited.json()["detail"]) == (500, message)
    assert held() == NOTHING


# ---------------------------------------------------------------- apps that wait for the answer


def test_an_import_that_outlasts_the_wait_leaves_nothing(phone, monkeypatch):
    clock, replies = HandClock(monkeypatch), []
    with stopped_at(monkeypatch, *PREPARING) as paused:
        thread = threading.Thread(target=lambda: replies.append(phone.post("/api/import", json=FILE)))
        thread.start()
        paused.reached()
        clock.now += import_jobs.ANSWER_WITHIN_S
        thread.join(30)
        [reply] = replies
        assert (reply.status_code, reply.json()["detail"], reply.headers["retry-after"]) == (503, BUSY, "5")
        assert held() == NOTHING
    imports_idle()
    assert held() == NOTHING
    assert phone.get("/api/imports/current").json()["state"] == "cancelled"
    assert phone.post("/api/import", json=FILE).status_code == 200  # trying again imports it once
    assert held() == ONCE


def test_an_app_that_waits_gets_the_counts_even_when_saving_takes_long(phone, monkeypatch):
    clock, replies = HandClock(monkeypatch), []
    asked, find = [], import_jobs.find
    monkeypatch.setattr(import_jobs, "find", lambda *args: asked.append(1) or find(*args))
    with stopped_at(monkeypatch, *SAVING) as paused:
        thread = threading.Thread(target=lambda: replies.append(phone.post("/api/import", json=FILE)))
        thread.start()
        paused.reached()
        clock.now += 2 * import_jobs.ANSWER_WITHIN_S
        asked.clear()
        while len(asked) < 4 and thread.is_alive():  # it looks, and goes on waiting
            time.sleep(0.02)
        assert replies == [] and thread.is_alive()
    thread.join(30)
    assert replies[0].status_code == 200
    assert replies[0].json() == {"mode": "merge", "imported": {
        "categories": 0, "groups": 0, "habits": 2, "entries": 12, "day_notes": 6, "journals": 0, "journal_entries": 6, "journal_prompts": 0}}
    assert held() == ONCE


def test_an_import_nobody_waits_for_any_more_never_appears_later(phone, by_hand, monkeypatch):
    """The process with the waiting app stopped, so nobody cancelled it."""
    monkeypatch.setattr(import_jobs, "ANSWER_WITHIN_S", 0.3)
    monkeypatch.setattr(import_jobs, "cancel", lambda *_: (_ for _ in ()).throw(Killed()))
    with pytest.raises(BaseException):  # noqa: B017  (however the test client passes it on)
        phone.post("/api/import", json=FILE)
    assert held()["import_files"] == 1
    time.sleep(0.05)
    import_jobs.work()
    with OwnerSession() as db:
        assert db.scalars(select(Import.state)).all() == ["cancelled"]
    assert held() == NOTHING


def test_time_that_runs_out_just_before_saving_is_noticed(phone, by_hand, monkeypatch):
    key = sent_id(phone)
    change(key, give_up_at=store.now_ms() + 60_000)
    with stopped_at(monkeypatch, import_jobs, "_start_saving") as paused:
        thread = threading.Thread(target=import_jobs.work)
        thread.start()
        paused.reached()
        change(key, give_up_at=store.now_ms() - 1)
    thread.join(30)
    assert state(phone, key)["state"] == "cancelled" and held() == NOTHING


# ---------------------------------------------------------------- what is asked of the database


def test_the_questions_stay_small_with_many_old_imports(web, by_hand):
    """PostgreSQL's statistics are from before they arrived."""
    account, other = user_id(EMAIL), add_account("other@example.com", "another long password")
    _owner("ALTER TABLE imports SET (autovacuum_enabled = false)", "ANALYZE imports")
    try:
        with OwnerSession() as db:
            now = store.now_ms()
            db.execute(
                text(
                    "INSERT INTO imports (user_id, id, state, size, created_at, finished_at)"
                    " SELECT CASE WHEN n % 100 = 0 THEN :a ELSE :b END, gen_random_uuid(), 'done', 1, :now - n, :now - n"
                    " FROM generate_series(1, 20000) n"
                ),
                {"a": account, "b": other, "now": now},
            )
            db.commit()
        key = sent_id(web)
        with _measured() as handled:
            assert state(web, key)["state"] == "waiting"
            assert web.get("/api/imports/current").json()["id"] == key
        assert handled["a question"] < 1500, handled  # the account's 200, not the server's 20,000
        with OwnerSession() as db:
            for name in ("next_import", "imports_waiting"):
                body = db.scalar(text("SELECT prosrc FROM pg_proc WHERE proname = :n"), {"n": name})
                [[plan]] = db.execute(text(f"EXPLAIN (ANALYZE, FORMAT JSON) {body}"))
                assert _rows(plan[0]["Plan"]) < 10, (name, plan)
            assert db.scalar(text("SELECT gate.imports_waiting()")) == 1
        # Housekeeping removes them, and no file or import that is still needed.
        counts = housekeeping.run(now + 8 * 24 * 3600 * 1000)
        assert (counts["imports"], counts["import_files"]) == (20_000, 0)
        import_jobs.work()
        assert state(web, key)["state"] == "done"
    finally:
        _owner("ALTER TABLE imports RESET (autovacuum_enabled)")


def _rows(plan):
    here = plan["Actual Rows"] + plan.get("Rows Removed by Filter", 0)
    return here * plan["Actual Loops"] + sum(_rows(step) for step in plan.get("Plans", []))
