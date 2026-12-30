"""Rate limits, quotas and limits on heavy work (app/limits.py, app/services/store.py).

The review's attacks, each made here against the app directly; the same ones
through nginx and two API processes are in scripts/test_flood.py.
"""

import json
import os
import subprocess
import sys
import threading
import time
import uuid
from datetime import date, timedelta
from pathlib import Path

import devdb
import psycopg
import pytest
from fastapi.testclient import TestClient
from pydantic import TypeAdapter, ValidationError
from sqlalchemy import event, func, select, text

from app import limits, models, schemas, security
from app.config import get_settings
from app.db import engine
from app.routers import stats
from app.services import scoring, store
from app.services.store import now_ms

from .conftest import EMAIL, PASSWORD, WEB_APP, OwnerSession, add_account, client_for, user_id, without_id

DAY_MS = 24 * 3600 * 1000


class Clock:
    """The limits' clock, frozen and moved forward by hand so slow CPUs never
    cause Retry-After countdowns to tick down mid-test (tracker P26)."""

    def __init__(self, monkeypatch) -> None:
        self.now = now_ms()
        monkeypatch.setattr(limits, "now_ms", lambda: self.now)

    def wait(self, seconds: float) -> None:
        self.now += int(seconds * 1000)


@pytest.fixture
def clock(monkeypatch) -> Clock:
    return Clock(monkeypatch)


@pytest.fixture
def setting(monkeypatch):
    def change(name: str, value) -> None:
        monkeypatch.setattr(get_settings(), name, value)

    return change


def browser(app, address: str) -> TestClient:
    """A signed-out browser at ``address``."""
    return TestClient(app, client=(address, 50000), headers=WEB_APP, raise_server_exceptions=False)


def sign_in(client: TestClient, email: str = EMAIL, password: str = PASSWORD):
    return client.post("/api/auth/login", json={"email": email, "password": password})


# ---------------------------------------------------------------- sign-in


def test_twenty_emails_from_one_address_are_slowed_down(_app, clock):
    """The review: 20 wrong sign-ins from one address, each with another email."""
    attacker = browser(_app, "203.0.113.7")
    codes = [sign_in(attacker, f"guess{i}@example.com", "nope").status_code for i in range(20)]
    assert codes[:8] == [401] * 8  # eight free tries per address
    assert set(codes[8:]) == {429}
    refused = sign_in(attacker, "another@example.com", "nope")
    assert refused.status_code == 429
    assert refused.headers["retry-after"] == "5"
    assert refused.json()["detail"] == "Too many failed sign-ins. Try again in 5 seconds."

    # Growing delays, not a lockout: after the wait, one more try, then a longer wait.
    clock.wait(5)
    assert sign_in(attacker, "another@example.com", "nope").status_code == 401
    assert sign_in(attacker, "another@example.com", "nope").headers["retry-after"] == "10"
    clock.wait(10)
    assert sign_in(attacker, "another@example.com", "nope").status_code == 401
    assert sign_in(attacker, "another@example.com", "nope").headers["retry-after"] == "20"

    # Someone at another address isn't affected.
    assert sign_in(browser(_app, "198.51.100.20")).status_code == 200


def test_ipv6_neighbours_count_as_one_address(_app):
    """One /64 is usually one household or server: rotating within it doesn't help."""
    codes = [
        sign_in(browser(_app, f"2001:db8:1:2::{i:x}"), f"guess{i}@example.com", "nope").status_code
        for i in range(12)
    ]
    assert codes[:8] == [401] * 8 and set(codes[8:]) == {429}
    assert sign_in(browser(_app, "2001:db8:1:3::1")).status_code == 200  # another /64


def test_many_addresses_guessing_one_account_are_slowed_down(_app, clock):
    """The review: guessing one account's password from many addresses."""
    codes = [sign_in(browser(_app, f"192.0.2.{i}"), EMAIL, "nope").status_code for i in range(1, 21)]
    assert codes[:10] == [401] * 10  # ten free tries per account from new addresses
    assert set(codes[10:]) == {429}

    # The owner, from an address this account has signed in from before, isn't held up.
    home = browser(_app, "198.51.100.5")
    with OwnerSession() as db:
        db.add(
            models.AuthSession(
                id=str(uuid.uuid4()), user_id=user_id(EMAIL), token_hash=uuid.uuid4().hex * 2,
                device_name="Old phone", platform="android", ip="198.51.100.5",
                created_at=now_ms() - DAY_MS, last_used_at=now_ms() - DAY_MS, expires_at=now_ms() - 1,
            )
        )
        db.commit()
    assert sign_in(home).status_code == 200

    # From a new address the owner waits like anyone else, but only for the delay.
    travelling = browser(_app, "198.51.100.77")
    refused = sign_in(travelling)
    assert refused.status_code == 429
    clock.wait(int(refused.headers["retry-after"]))
    assert sign_in(travelling).status_code == 200


def test_unknown_emails_are_limited_exactly_like_real_ones(_app, clock):
    def run(email: str, prefix: str) -> list[tuple[int, str]]:
        replies = [sign_in(browser(_app, f"{prefix}.{i}"), email, "nope") for i in range(1, 24)]
        return [(r.status_code, r.headers.get("retry-after", "")) for r in replies]

    assert run(EMAIL, "192.0.2") == run("nobody@example.com", "198.51.100")


def test_the_owners_own_typos_are_forgiven_after_a_success(_app):
    """A success forgets that address+email's failures (7 typos across two runs
    would pass its 5 free ones). The address's own count stays: otherwise an
    attacker could reset it by signing in to an account of their own between
    guesses."""
    home = browser(_app, "198.51.100.5")
    for typos in (4, 3):
        for _ in range(typos):
            assert sign_in(home, EMAIL, "typo").status_code == 401
        assert sign_in(home).status_code == 200


def test_forty_simultaneous_sign_ins_are_counted_before_any_password_check(_app, clock, monkeypatch):
    """The review: 40 sign-ins at once. Counting first means at most the free
    tries get a password check, however they are timed."""
    monkeypatch.setattr(security, "HASH_WAIT_SECONDS", 120)  # a slow PC isn't "busy" here
    attacker = browser(_app, "203.0.113.40")
    codes: list[int] = []
    start = threading.Barrier(40)

    def one() -> None:
        start.wait()
        codes.append(sign_in(attacker, EMAIL, "nope").status_code)

    threads = [threading.Thread(target=one) for _ in range(40)]
    for thread in threads:
        thread.start()
    for thread in threads:
        thread.join()
    assert codes.count(401) == 5  # the address+email allowance
    assert codes.count(429) == 35


def test_too_many_password_checks_waiting_means_busy(_app, monkeypatch):
    monkeypatch.setattr(security, "HASH_WAIT_SECONDS", 0.2)
    assert security._hashing.acquire()
    try:
        reply = sign_in(browser(_app, "198.51.100.5"))
    finally:
        security._hashing.release()
    assert reply.status_code == 503
    assert reply.headers["retry-after"] == "5"
    assert reply.json()["detail"] == "The server is busy. Try again in a moment."


# ---------------------------------------------------------------- change password


def test_wrong_current_passwords_get_growing_delays(web, clock):
    """The review: 8 wrong current passwords in a row were all answered."""
    body = {"current_password": "wrong", "new_password": "a new password"}
    codes = [web.post("/api/auth/password", json=body).status_code for _ in range(8)]
    assert codes == [400, 400, 400] + [429] * 5
    refused = web.post("/api/auth/password", json=body)
    assert refused.headers["retry-after"] == "30"
    assert refused.json()["detail"] == "Too many wrong passwords. Try again in 30 seconds."

    clock.wait(30)
    assert web.post("/api/auth/password", json=body).status_code == 400
    assert web.post("/api/auth/password", json=body).headers["retry-after"] == "60"
    clock.wait(60)
    right = {"current_password": PASSWORD, "new_password": "a new password"}
    assert web.post("/api/auth/password", json=right).status_code == 204
    # A success starts the count over.
    assert web.post("/api/auth/password", json=body).status_code == 400


# ---------------------------------------------------------------- per-account ceilings


def test_each_account_has_a_ceiling_per_minute(phone, setting, clock):
    setting("account_requests_per_minute", 5)
    assert [phone.get("/api/habits").status_code for _ in range(5)] == [200] * 5
    refused = phone.get("/api/habits")
    assert refused.status_code == 429
    assert 0 < int(refused.headers["retry-after"]) <= 60
    assert refused.json()["detail"].startswith("Too many requests. Try again in ")

    # Another account isn't affected.
    other = client_for(add_account("other@example.com", "other password"), browser=False)
    assert other.get("/api/habits").status_code == 200
    # The next minute starts over.
    clock.wait(60)
    assert phone.get("/api/habits").status_code == 200


def test_heavy_requests_have_a_lower_ceiling(phone, setting):
    setting("account_heavy_requests_per_minute", 3)
    today = date.today().isoformat()
    codes = [phone.get(f"/api/stats/habits?today={today}").status_code for _ in range(4)]
    assert codes == [200, 200, 200, 429]
    assert phone.get(f"/api/days/{today}").status_code == 200  # light requests still work


def test_statistics_time_per_account_is_capped_but_cached_answers_are_free(phone, setting, clock):
    setting("account_stats_seconds_per_minute", 0)  # any computing uses it up
    today = date.today()
    first = phone.get(f"/api/stats/habits?today={today}")
    assert first.status_code == 200
    # The same question again comes from the cache: no computing, no refusal.
    assert phone.get(f"/api/stats/habits?today={today}").json() == first.json()
    refused = phone.get(f"/api/stats/habits?today={today - timedelta(days=1)}")
    assert refused.status_code == 429
    assert refused.json()["detail"].startswith("Too many statistics requests. Try again in ")
    clock.wait(60)
    assert phone.get(f"/api/stats/habits?today={today - timedelta(days=1)}").status_code == 200


def test_counters_live_in_the_database(phone, setting):
    """Shared by every API process and kept across restarts."""
    setting("account_requests_per_minute", 3)
    for _ in range(3):
        phone.get("/api/habits")
    with OwnerSession() as db:
        counts = db.scalars(select(models.RateLimit.count)).all()
    assert 3 in counts
    assert phone.get("/api/habits").status_code == 429


def test_forgotten_counters_are_removed(phone):
    with OwnerSession() as db:
        db.add(models.RateLimit(key="old", count=9, window_start=0, blocked_until=0, expires_at=now_ms() - 1))
        db.commit()
    limits.reset_clean_up_timer()
    phone.get("/api/habits")
    with OwnerSession() as db:
        assert db.get(models.RateLimit, "old") is None
        assert db.scalar(select(models.RateLimit.key).limit(1)) is not None  # this request's counter


# ---------------------------------------------------------------- quotas


def habit(i: int = 0, **fields) -> dict:
    return {
        "id": str(uuid.uuid4()), "name": f"Habit {i}", "kind": "check",
        "schedule": [{"start": "2026-01-01", "weekdays": 127}], "start_date": "2026-01-01",
        "updated_at": now_ms() - 1000, **fields,
    }


def upload(phone, **changes):
    reply = phone.post("/api/sync", json={"cursor": 0, "changes": changes})
    assert reply.status_code == 200, reply.text
    return reply.json()


def test_habit_quota(phone, web):
    """Total habits (1,024 incl. archived) and active habits (512) limits."""
    archived = [habit(i, archived_on="2026-02-01") for i in range(512)]
    active = [habit(i) for i in range(512, 1024)]
    for rows in (active[:500], active[500:], archived[:500], archived[500:]):  # at most 500 rows an upload
        upload(phone, habits=rows)
    # As many as may be active can be put in another order at once.
    reversed_ids = [row["id"] for row in reversed(active)]
    assert web.post("/api/habits/reorder", json={"ids": reversed_ids}).status_code == 204
    in_order = [h["id"] for h in web.get("/api/habits").json() if h["archived_on"] is None]
    assert in_order == reversed_ids
    message = "You can have up to 1,024 habits, archived ones included. Delete a habit to add a new one."

    rejected = upload(phone, habits=[habit(4999, archived_on="2026-02-01")])["rejected"]
    assert [(r["reason"], r["message"]) for r in rejected] == [("quota", message)]
    # A new active habit meets the active habits ceiling first.
    body = {"name": "One more", "kind": "check", "start_date": "2026-01-01"}
    refused = web.post("/api/habits", json=body)
    assert refused.status_code == 422
    assert "512 active habits" in refused.json()["detail"]

    # Changing an existing habit is still fine; deleting one makes room.
    assert web.patch(f"/api/habits/{archived[0]['id']}", json={"name": "Renamed"}).status_code == 200
    assert web.delete(f"/api/habits/{archived[0]['id']}").status_code == 204
    assert upload(phone, habits=[habit(5000, archived_on="2026-02-01")])["rejected"] == []
    # Bringing a deleted habit back counts as adding one.
    restore = {**archived[0], "deleted": False, "updated_at": now_ms()}
    assert upload(phone, habits=[restore])["rejected"][0]["reason"] == "quota"


def test_category_quota(phone, web, setting):
    """The routine ceiling holds on both sync and REST."""
    setting("max_categories", 3)
    routines = [{"id": str(uuid.uuid4()), "name": f"C{i}", "updated_at": now_ms()} for i in range(4)]
    reply = phone.post("/api/sync", json={"cursor": 0, "changes": {"categories": routines}}).json()
    assert [(r["index"], r["reason"], r["message"]) for r in reply["rejected"]] == [
        (3, "quota", "You can have up to 3 routines. Delete a routine to add a new one.")
    ]
    refused = web.post("/api/categories", json={"name": "One more"})
    assert refused.status_code == 422
    assert refused.json()["detail"] == "You can have up to 3 routines. Delete a routine to add a new one."


def test_a_habit_can_be_in_every_routine_an_account_may_have(phone, web):
    """All 128 of them, on every way in: the database allows what the rules allow."""
    ids = [str(uuid.uuid4()) for _ in range(get_settings().max_categories)]
    routines = [{"id": one, "name": f"R{i}", "updated_at": now_ms()} for i, one in enumerate(ids)]
    everywhere = habit(1, category_ids=ids)
    assert upload(phone, categories=routines, habits=[everywhere])["rejected"] == []
    body = {"name": "Typed", "kind": "check", "start_date": "2026-01-01"}
    made = web.post("/api/habits", json={**body, "category_ids": ids})
    assert made.status_code == 201, made.text
    changed = web.patch(f"/api/habits/{made.json()['id']}", json={"category_ids": ids[::-1]})
    assert changed.status_code == 200 and changed.json()["category_ids"] == ids[::-1]
    file = {**web.get("/api/export").json(), "mode": "replace"}
    assert web.post("/api/import", json=file).status_code == 200
    assert [len(h["category_ids"]) for h in web.get("/api/habits").json()] == [128, 128]
    # One more than there can be: told so by the rules, not by the database.
    assert web.post("/api/habits", json={**body, "category_ids": [*ids, str(uuid.uuid4())]}).status_code == 422


def test_migration_0027_allows_all_routines_and_downgrades():
    """Going back, a habit in more than 100 routines keeps the first 100."""
    with devdb.temporary_database("mig0027") as target:

        def alembic(*args):
            result = subprocess.run(
                [sys.executable, "-m", "alembic", *args],
                cwd=Path(__file__).parent.parent,
                env={**os.environ, **target.env},
                capture_output=True,
                text=True,
            )
            assert result.returncode == 0, result.stderr

        def add(name, routines):
            conn.execute(
                "INSERT INTO habits (id, user_id, name, description, kind, weight, schedule, color, category_ids,"
                " position, start_date, updated_at, rev, deleted) VALUES (%s, 1, %s, '', 'check', 2,"
                " '[{\"start\": \"2026-03-02\", \"weekdays\": 127}]', 'blue', %s, 0, '2026-03-02', 1, 1, false)",
                (str(uuid.uuid4()), name, json.dumps(routines)),
            )
            conn.commit()

        ids = [str(uuid.uuid4()) for _ in range(128)]
        alembic("upgrade", "0026")
        with psycopg.connect(target.owner_url.replace("postgresql+psycopg://", "postgresql://")) as conn:
            conn.execute(
                "INSERT INTO users (email, password_hash, display_name, created_at, rev) VALUES"
                " ('u1@example.com', 'x', 'U1', 0, 1)"
            )
            add("three", ids[:3])
            with pytest.raises(psycopg.errors.CheckViolation):
                add("all", ids)
            conn.rollback()
            alembic("upgrade", "head")
            add("all", ids)
            with pytest.raises(psycopg.errors.CheckViolation):
                add("too many", [*ids, str(uuid.uuid4())])
            conn.rollback()
            alembic("downgrade", "0026")
            stored = dict(conn.execute("SELECT name, category_ids FROM habits").fetchall())
            assert stored == {"three": ids[:3], "all": ids[:100]}
            conn.commit()
            alembic("upgrade", "head")


def test_lists_of_ids_hold_as_many_as_an_account_may_have():
    """The rules (schemas.py) can't be tighter than the limits (config.py)."""
    settings = get_settings()
    for schema, field, limit in (
        (schemas.ReorderIn, "ids", settings.max_habits),
        (schemas.GroupReorderIn, "ids", settings.max_groups),
        (schemas.GroupMoveIn, "habit_ids", settings.max_habits),
        (schemas.GroupCreate, "habit_ids", settings.max_habits),
        (schemas.HabitCreate, "category_ids", settings.max_categories),
        (schemas.HabitUpdate, "category_ids", settings.max_categories),
        (schemas.HabitIn, "category_ids", settings.max_categories),
    ):
        info = schema.model_fields[field]
        rules = TypeAdapter(schema.__annotations__[field])
        ids = [str(uuid.uuid4()) for _ in range(limit)]
        assert rules.validate_python(ids) == ids, (schema.__name__, field, info)
        with pytest.raises(ValidationError):
            rules.validate_python([*ids, str(uuid.uuid4())])


def test_records_created_already_deleted_count_towards_a_stored_ceiling(phone, setting):
    """A script can't fill the disk with rows that are born deleted."""
    setting("max_habits", 2)
    rejected = upload(phone, habits=[habit(i, deleted=True) for i in range(8)])["rejected"]
    assert [r["index"] for r in rejected] == [6, 7]  # 3 x 2 stored at most
    assert rejected[0]["message"] == "This account holds 6 habits, deleted ones included, which is the most it can store."


def test_entry_quota(phone, setting):
    setting("max_entries", 5)
    h = habit()
    upload(phone, habits=[h])
    today = date.today()
    entries = [
        {"habit_id": h["id"], "day": (today - timedelta(days=d)).isoformat(), "value": 100, "updated_at": now_ms()}
        for d in range(7)
    ]
    rejected = upload(phone, entries=entries)["rejected"]
    assert [r["index"] for r in rejected] == [5, 6]
    assert rejected[0]["message"] == "You can log up to 5 habit-days in total, and this account has reached that."
    # Changing an entry that exists is fine.
    change = {**entries[0], "value": 0, "updated_at": now_ms()}
    assert upload(phone, entries=[change])["rejected"] == []


DAY = date(2026, 3, 20)


def ticks(h: dict, *days_before: int, **fields) -> list[dict]:
    """Entries of the habit, so many days before DAY."""
    return [
        {"habit_id": h["id"], "day": (DAY - timedelta(days=d)).isoformat(), "value": 100,
         "updated_at": now_ms(), **fields}
        for d in days_before
    ]


def test_a_cleared_day_makes_room_for_another(phone, web, setting):
    """Its deletion marker stays for the other devices, but only what is logged counts."""
    setting("max_entries", 3)
    read, run = habit(1), habit(2)
    assert upload(phone, habits=[read, run], entries=ticks(read, 0, 1, 2))["rejected"] == []
    full = web.put(f"/api/entries/{run['id']}/{DAY}", json={"value": 100})
    assert full.status_code == 422 and full.json()["detail"].startswith("You can log up to 3 habit-days")
    assert web.delete(f"/api/entries/{read['id']}/{DAY}").status_code in (200, 204)
    assert web.put(f"/api/entries/{run['id']}/{DAY}", json={"value": 100}).status_code == 200
    # Ticking the cleared day again would be one too many.
    [again] = upload(phone, entries=ticks(read, 0, updated_at=now_ms() + 1000, deleted=False))["rejected"]
    assert again["reason"] == "quota"
    # A deleted habit's days make room within the same upload.
    gone = {"id": read["id"], "deleted": True, "updated_at": now_ms() + 2000}
    assert upload(phone, habits=[gone], entries=ticks(run, 1, 2))["rejected"] == []
    assert len(upload(phone, entries=ticks(run, 3))["rejected"]) == 1


def test_replace_all_has_room_for_whatever_an_account_may_hold(web, setting):
    """What it deletes leaves markers for 90 days. They have a ceiling of their
    own, three times as high, and don't count as logged days."""
    setting("max_entries", 4)
    read = habit(1)
    file = {"mode": "replace", "habits": [read], "entries": ticks(read, 0, 1, 2, 3)}
    for _ in range(3):
        reply = web.post("/api/import", json=file)
        assert reply.status_code == 200, reply.text
    more = web.post("/api/import", json={**file, "mode": "merge", "entries": ticks(read, 0)})
    assert more.status_code == 422
    assert more.json()["detail"].startswith("You can log up to 4 habit-days in total")
    fourth = web.post("/api/import", json=file)
    assert fourth.status_code == 422
    assert fourth.json()["detail"].startswith(
        "This account holds 12 logged habit-days, deleted ones included, which is the most it can store."
    )
    with OwnerSession() as db:  # nothing changed
        live = func.count().filter(models.Entry.deleted.is_(False))
        assert tuple(db.execute(select(live, func.count()).select_from(models.Entry)).one()) == (4, 12)


def test_entries_born_deleted_count_towards_the_stored_ceiling(phone, setting):
    setting("max_entries", 2)
    read = habit(1)
    rejected = upload(phone, habits=[read], entries=ticks(read, *range(8), deleted=True))["rejected"]
    assert [(r["index"], r["reason"]) for r in rejected] == [(6, "quota"), (7, "quota")]


def test_a_tick_counts_the_live_entries_only_when_that_matters(phone, web, setting):
    """How many are stored an index alone can tell; how many of them are live means
    reading them all, which a large account would wait for at every tick."""
    read, run = habit(1), habit(2)
    assert upload(phone, habits=[read, run], entries=ticks(read, *range(5)))["rejected"] == []
    asked = []

    def note(_conn, _cursor, statement, *_):
        if "count(*)" in statement and "FROM entries" in statement:
            asked.append("live" if "FILTER" in statement else "stored")

    event.listen(engine, "before_cursor_execute", note)
    try:
        assert web.put(f"/api/entries/{run['id']}/{DAY}", json={"value": 100}).status_code == 200
        assert asked == ["stored"]
        asked.clear()
        setting("max_entries", 6)  # six are stored now
        assert web.put(f"/api/entries/{run['id']}/2026-01-02", json={"value": 100}).status_code == 422
        assert asked == ["stored", "live"]
    finally:
        event.remove(engine, "before_cursor_execute", note)


# ---------------------------------------------------------------- devices


# How many devices may be signed in at once (max_devices, 16):
# tests/test_auth.py, "beyond max_devices".


def test_a_device_is_signed_out_14_days_after_it_was_last_used(phone, web):
    me = user_id(EMAIL)
    with OwnerSession() as db:
        # A session from when they lasted 90 days: still "valid" by its old expiry.
        db.execute(
            text("UPDATE sessions SET last_used_at = :t, expires_at = :e WHERE user_id = :u AND platform = 'android'"),
            {"t": now_ms() - 14 * DAY_MS - 1000, "e": now_ms() + 76 * DAY_MS, "u": me},
        )
        db.commit()
    assert phone.get("/api/auth/me").status_code == 401
    assert web.get("/api/auth/me").status_code == 200
    with OwnerSession() as db:
        expires = db.scalar(select(models.AuthSession.expires_at).where(models.AuthSession.platform == "web"))
    assert expires <= now_ms() + 14 * DAY_MS


# ---------------------------------------------------------------- heavy work


def test_every_statement_has_a_time_limit():
    with engine.connect() as connection:
        assert connection.exec_driver_sql("SHOW statement_timeout").scalar() == "10s"
        assert connection.exec_driver_sql("SHOW idle_in_transaction_session_timeout").scalar() == "30s"


def test_a_statement_that_runs_too_long_is_answered_busy(phone, monkeypatch):
    def slow(db, user_id):
        db.execute(text("SET LOCAL statement_timeout = 50"))
        db.execute(text("SELECT pg_sleep(1)"))

    monkeypatch.setattr(stats, "_habits", slow)
    reply = phone.get(f"/api/stats/habits?today={date.today().isoformat()}")
    assert reply.status_code == 503
    assert reply.headers["retry-after"] == "5"
    assert without_id(reply.json()) == {"detail": "The server is busy. Try again in a moment."}
    assert phone.get("/api/habits").status_code == 200  # the next request is fine


@pytest.mark.parametrize("route", ["habits", "scores"])
def test_statistics_are_computed_after_the_database_work(phone, monkeypatch, route):
    upload(phone, habits=[habit(i) for i in range(5)])
    held: list[int] = []
    original = scoring.day_score if route == "scores" else scoring.streaks

    def watching(*args, **kwargs):
        held.append(engine.pool.checkedout())
        return original(*args, **kwargs)

    monkeypatch.setattr(scoring, "day_score" if route == "scores" else "streaks", watching)
    today = date.today()
    query = f"today={today}" if route == "habits" else f"start={today - timedelta(days=9)}&end={today}"
    assert phone.get(f"/api/stats/{route}?{query}").status_code == 200
    assert held and set(held) == {0}  # no connection held while computing


def test_statistics_are_reused_until_something_changes(phone, monkeypatch):
    h = habit()
    upload(phone, habits=[h])
    today = date.today().isoformat()
    calls = []
    original = scoring.streaks
    monkeypatch.setattr(scoring, "streaks", lambda *a: calls.append(1) or original(*a))

    first = phone.get(f"/api/stats/habits?today={today}").json()
    assert phone.get(f"/api/stats/habits?today={today}").json() == first
    assert len(calls) == 1
    entry = {"habit_id": h["id"], "day": today, "value": 100, "updated_at": now_ms()}
    upload(phone, entries=[entry])
    after = phone.get(f"/api/stats/habits?today={today}").json()
    assert len(calls) == 2
    assert after[0]["total_done"] == first[0]["total_done"] + 1


def test_heavy_requests_take_turns_and_cached_answers_never_wait(phone, monkeypatch):
    upload(phone, habits=[habit()])
    today = date.today()
    assert phone.get(f"/api/stats/habits?today={today}").status_code == 200
    monkeypatch.setattr(stats, "TURN_WAIT_SECONDS", 0.5)
    assert stats._turn.acquire()  # another heavy request is computing
    try:
        assert phone.get(f"/api/stats/habits?today={today}").status_code == 200  # remembered
        busy = phone.get(f"/api/stats/habits?today={today - timedelta(days=1)}")
        assert busy.status_code == 503 and busy.headers["retry-after"] == "5"
        assert phone.get("/api/export").status_code == 503
        assert phone.get(f"/api/days/{today}").status_code == 200  # light requests don't wait
        monkeypatch.setattr(stats, "WAITING_AT_MOST", 0)  # the waiting line is full
        monkeypatch.setattr(stats, "TURN_WAIT_SECONDS", 60)
        began = time.monotonic()
        assert phone.get(f"/api/stats/scores?start={today}&end={today}").status_code == 503
        assert time.monotonic() - began < 30  # refused at once, not after a minute in line
    finally:
        stats._turn.release()
    monkeypatch.setattr(stats, "WAITING_AT_MOST", 6)
    assert phone.get(f"/api/stats/habits?today={today - timedelta(days=1)}").status_code == 200


def test_the_export_is_written_piece_by_piece_but_reads_the_same(web, phone):
    """Same file as json.dumps(payload, indent=2, ensure_ascii=False) gave before."""
    category = web.post("/api/categories", json={"name": "Santé ☀"}).json()
    h = web.post("/api/habits", json={"name": "Lire \"vite\"", "kind": "percent", "start_date": "2026-01-01",
                                      "category_id": category["id"]}).json()
    today = date.today()
    for d in range(3):
        day = (today - timedelta(days=d)).isoformat()
        web.put(f"/api/entries/{h['id']}/{day}", json={"value": 40 + d, "note": f"note {d}\nline ✓"})
    web.put(f"/api/days/{today}/note", json={"note": "a day note"})
    body = web.get("/api/export").text
    data = json.loads(body)
    assert body == json.dumps(data, indent=2, ensure_ascii=False)
    assert list(data) == [
        "format",
        "version",
        "exported_at",
        "user",
        "categories",
        "groups",
        "habits",
        "entries",
        "day_notes",
        "journals",
        "journal_entries",
        "journal_prompts",
        "devices",
        "emailed_links",
        "activity",
        "mcp_connections",
        "imports",
    ]
    assert [e["value"] for e in data["entries"]] == [42, 41, 40]
    assert data["entries"][0] == {"habit_id": h["id"], "day": (today - timedelta(days=2)).isoformat(), "value": 42,
                                  "note": "note 2\nline ✓", "updated_at": data["entries"][0]["updated_at"],
                                  "deleted": False}
    assert data["habits"][0]["name"] == 'Lire "vite"' and data["categories"][0]["name"] == "Santé ☀"
    assert data["day_notes"][0]["note"] == "a day note"
    # An empty account's lists print as [] like before.
    empty = client_for(add_account("empty@example.com", "empty password"), browser=True).get("/api/export").text
    assert empty == json.dumps(json.loads(empty), indent=2, ensure_ascii=False)
    assert '"entries": []' in empty

    # Defensive stripping of any raw dangling routine UUIDs in JSON export.
    dangling = str(uuid.uuid4())
    with OwnerSession() as db:
        db.execute(
            text("UPDATE habits SET category_id = :du, category_ids = jsonb_build_array(CAST(:dt AS text)) WHERE id = :h"),
            {"du": dangling, "dt": dangling, "h": h["id"]},
        )
        db.commit()
    stripped_body = web.get("/api/export").text
    stripped = json.loads(stripped_body)
    assert stripped_body == json.dumps(stripped, indent=2, ensure_ascii=False)
    assert stripped["habits"][0]["category_id"] is None and stripped["habits"][0]["category_ids"] == []


def test_quota_and_limit_replies_are_plain_json(web):
    """Both apps show "detail" as it is."""
    for _ in range(3):
        web.post("/api/auth/password", json={"current_password": "x", "new_password": "a new password"})
    reply = web.post("/api/auth/password", json={"current_password": "x", "new_password": "a new password"})
    assert reply.status_code == 429
    assert reply.headers["content-type"] == "application/json"
    # (and the request id, for a person reporting it: app/observe.py)
    assert set(reply.json()) == {"detail", "request_id"}


def test_successful_login_after_prior_failures_does_not_leave_cooldown_stuck(_app):
    """If an attempt triggers a cooldown and succeeds, give_back clears its own stamp."""
    home = browser(_app, "198.51.100.77")
    # Use 7 IP attempts with wrong passwords (8th attempt triggers the first 5s delay).
    for n in range(7):
        assert sign_in(home, f"nobody{n}@example.com", "wrong").status_code == 401
    # 8th attempt is the real user: attempt_stamped sets blocked_until for count=8,
    # then give_back(stamps) refunds both the count and that blocked_until stamp.
    assert sign_in(home, EMAIL, PASSWORD).status_code == 200
    assert sign_in(home, EMAIL, PASSWORD).status_code == 200


def test_import_and_oauth_register_have_ceilings(web, anon, setting):
    setting("imports_per_account_per_minute", 1)
    assert web.post("/api/import", json={"mode": "merge"}).status_code == 200
    limited = web.post("/api/import", json={"mode": "merge"})
    assert limited.status_code == 429
    assert "Too many imports" in limited.json()["detail"]

    setting("oauth_registers_per_address_per_day", 1)
    first = anon.post("/api/oauth/register", json={"client_name": "One", "redirect_uris": ["https://claude.ai/cb"]})
    assert first.status_code == 201
    second = anon.post("/api/oauth/register", json={"client_name": "Two", "redirect_uris": ["https://claude.ai/cb"]})
    assert second.status_code == 429
    assert "Too many client registrations today" in second.json()["detail"]

