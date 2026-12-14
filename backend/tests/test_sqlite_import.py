"""The one-time copy of the old SQLite database (app/sqlite_import.py).

The SQLite file is built with the old layout (the last SQLite migration on
main), filled the way the old server stored things: dates as text, the
schedule as JSON text, booleans as 0/1.
"""

import hashlib
import json
import sqlite3
import time
import uuid
from pathlib import Path

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import text

from app import sqlite_import
from app.main import app
from app.security import hash_password, new_session_token

from .conftest import PHONE_APP, add_account
from .conftest import owner_engine as engine  # the copy's own login: every account's rows

OLD_LAYOUT = """
CREATE TABLE alembic_version (version_num VARCHAR(32) NOT NULL PRIMARY KEY);
CREATE TABLE users (
    id INTEGER NOT NULL PRIMARY KEY, email VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL, display_name VARCHAR(100) NOT NULL,
    created_at BIGINT NOT NULL, rev BIGINT NOT NULL);
CREATE TABLE categories (
    id VARCHAR(36) NOT NULL PRIMARY KEY, user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    name VARCHAR(60) NOT NULL, color VARCHAR(20) NOT NULL, position INTEGER NOT NULL,
    updated_at BIGINT NOT NULL, rev BIGINT NOT NULL, deleted BOOLEAN NOT NULL);
CREATE TABLE day_notes (
    user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE, day DATE NOT NULL, note TEXT NOT NULL,
    updated_at BIGINT NOT NULL, rev BIGINT NOT NULL, deleted BOOLEAN NOT NULL, PRIMARY KEY (user_id, day));
CREATE TABLE habits (
    id VARCHAR(36) NOT NULL PRIMARY KEY, user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    category_id VARCHAR(36), name VARCHAR(100) NOT NULL, description TEXT NOT NULL, kind VARCHAR(10) NOT NULL,
    weight INTEGER NOT NULL, schedule JSON NOT NULL, reminder_time VARCHAR(5), color VARCHAR(20) NOT NULL,
    position INTEGER NOT NULL, start_date DATE NOT NULL, archived_on DATE, updated_at BIGINT NOT NULL,
    rev BIGINT NOT NULL, deleted BOOLEAN NOT NULL);
CREATE TABLE sessions (
    id VARCHAR(36) NOT NULL PRIMARY KEY, user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE, device_name VARCHAR(100) NOT NULL, platform VARCHAR(20) NOT NULL,
    user_agent VARCHAR(300) NOT NULL, ip VARCHAR(64) NOT NULL, created_at BIGINT NOT NULL,
    last_used_at BIGINT NOT NULL, expires_at BIGINT NOT NULL, revoked_at BIGINT);
CREATE TABLE entries (
    habit_id VARCHAR(36) NOT NULL REFERENCES habits(id) ON DELETE CASCADE, day DATE NOT NULL,
    user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE, value INTEGER NOT NULL, note TEXT NOT NULL,
    updated_at BIGINT NOT NULL, rev BIGINT NOT NULL, deleted BOOLEAN NOT NULL, PRIMARY KEY (habit_id, day));
INSERT INTO alembic_version VALUES ('0001');
"""


def make_old_database(path: Path) -> dict:
    """An SQLite file like production's: two accounts, every kind of row,
    deleted and archived ones, a signed-in phone. Returns what a test needs."""
    now = int(time.time() * 1000)
    token, token_hash = new_session_token()
    conn = sqlite3.connect(path)
    conn.execute("PRAGMA journal_mode=WAL")
    conn.executescript(OLD_LAYOUT)
    conn.execute(
        "INSERT INTO users VALUES (?, ?, ?, ?, ?, ?)",
        (3, "owner@example.com", hash_password("owner password"), "Owner", now - 10**9, 41),
    )
    conn.execute(
        "INSERT INTO users VALUES (?, ?, ?, ?, ?, ?)",
        (7, "friend@example.com", hash_password("friend password"), "", now - 10**8, 5),
    )
    conn.execute(
        "INSERT INTO sessions VALUES (?, 3, ?, 'Pixel 7', 'android', 'okhttp', '203.0.113.9', ?, ?, ?, NULL)",
        (str(uuid.uuid4()), token_hash, now - 10**7, now - 1000, now + 10**9),
    )
    conn.execute(
        "INSERT INTO sessions VALUES (?, 3, ?, 'Old laptop', 'web', 'Firefox', '', ?, ?, ?, ?)",
        (str(uuid.uuid4()), hashlib.sha256(b"x").hexdigest(), now - 10**8, now - 10**8, now + 10**9, now - 10**7),
    )
    health = str(uuid.uuid4())
    conn.execute("INSERT INTO categories VALUES (?, 3, 'Health', 'green', 0, ?, 1, 0)", (health, now))
    conn.execute("INSERT INTO categories VALUES (?, 3, 'Gone', 'gray', 1, ?, 2, 1)", (str(uuid.uuid4()), now))
    habits = {
        "Walk": (str(uuid.uuid4()), "check", health, None, 0),
        "Read": (str(uuid.uuid4()), "percent", None, "2026-10-01", 0),
        "No sugar": (str(uuid.uuid4()), "avoid", health, None, 0),
        "Deleted habit": (str(uuid.uuid4()), "check", None, None, 1),
    }
    schedule = json.dumps(
        [{"start": "2026-01-01", "weekdays": 127}, {"start": "2026-06-01", "weekdays": 31}]
    )
    for position, (name, (hid, kind, category, archived, deleted)) in enumerate(habits.items()):
        conn.execute(
            "INSERT INTO habits VALUES (?, 3, ?, ?, 'Über ünïcode — ✓', ?, 3, ?, '07:30', 'teal', ?,"
            " '2026-01-01', ?, ?, ?, ?)",
            (hid, category, name, kind, schedule, 2**40 + position, archived, now, 10 + position, deleted),
        )
    friend_habit = str(uuid.uuid4())
    conn.execute(
        "INSERT INTO habits VALUES (?, 7, NULL, 'Stretch', '', 'check', 2, ?, NULL, 'blue', 0,"
        " '2026-03-01', NULL, ?, 5, 0)",
        (friend_habit, json.dumps([{"start": "2026-03-01", "weekdays": 127}]), now),
    )
    for day in range(1, 29):
        conn.execute(
            "INSERT INTO entries VALUES (?, ?, 3, ?, ?, ?, ?, ?)",
            (habits["Walk"][0], f"2026-02-{day:02d}", 100 if day % 3 else 0, f"note {day}", now, 20 + day, day == 5),
        )
    conn.execute("INSERT INTO entries VALUES (?, '2026-03-02', 7, 100, '', ?, 4, 0)", (friend_habit, now))
    conn.execute("INSERT INTO day_notes VALUES (3, '2026-02-14', 'A good day', ?, 41, 0)", (now,))
    conn.execute("INSERT INTO day_notes VALUES (3, '2026-02-15', '', ?, 40, 1)", (now,))
    conn.commit()
    # Leave the last change in the write-ahead log, as a running server would.
    conn.execute("UPDATE users SET display_name = 'Owner (wal)' WHERE id = 3")
    conn.commit()
    return {"conn": conn, "token": token, "walk": habits["Walk"][0], "archived": habits["Read"][0]}


@pytest.fixture
def old_db(tmp_path):
    path = tmp_path / "habits.db"
    made = make_old_database(path)
    yield path, made
    made["conn"].close()


@pytest.fixture(autouse=True)
def _empty_database():
    """The copy only starts on an empty database (conftest adds an account)."""
    with engine.begin() as conn:
        conn.execute(text("DROP SCHEMA IF EXISTS ops CASCADE"))
        conn.execute(text("TRUNCATE users, sessions, categories, habits, entries, day_notes RESTART IDENTITY CASCADE"))
    yield
    with engine.begin() as conn:
        conn.execute(text("DROP SCHEMA IF EXISTS ops CASCADE"))


def file_hashes(path: Path) -> dict[str, str]:
    return {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in path.parent.glob("habits.db*")}


def run(command: str, path: Path) -> int:
    return sqlite_import.main([command, "--sqlite", str(path)])


def count(table: str) -> int:
    with engine.connect() as conn:
        return conn.execute(text(f"SELECT count(*) FROM {table}")).scalar()


def test_copies_everything_and_signed_in_devices_stay_signed_in(old_db, capsys):
    path, made = old_db
    assert (path.parent / "habits.db-wal").stat().st_size > 0
    before = file_hashes(path)

    assert run("status", path) == sqlite_import.EXIT_COPY_NEEDED
    assert run("copy", path) == 0
    out = capsys.readouterr().out
    assert "copied and checked" in out
    assert "{3: 41, 7: 5}" in out

    assert file_hashes(path) == before, "the SQLite files must not change"
    assert {t: count(t) for t in ("users", "sessions", "categories", "habits", "entries", "day_notes")} == {
        "users": 2, "sessions": 2, "categories": 2, "habits": 5, "entries": 29, "day_notes": 2,
    }

    phone = TestClient(app, headers={"Authorization": f"Bearer {made['token']}", **PHONE_APP})
    me = phone.get("/api/auth/me")
    assert me.status_code == 200
    assert me.json()["display_name"] == "Owner (wal)", "the change still in the WAL was copied"
    habits = {h["name"]: h for h in phone.get("/api/habits").json()}
    assert set(habits) >= {"Walk", "Read", "No sugar"} and "Stretch" not in habits
    walk = habits["Walk"]
    assert walk["description"] == "Über ünïcode — ✓"
    assert walk["schedule"] == [{"start": "2026-01-01", "weekdays": 127}, {"start": "2026-06-01", "weekdays": 31}]
    assert walk["position"] == 2**40 and walk["reminder_time"] == "07:30" and walk["weight"] == 3
    assert habits["Read"]["archived_on"] == "2026-10-01"
    entries = phone.get(f"/api/habits/{made['walk']}/entries").json()
    assert {e["day"]: e["note"] for e in entries}["2026-02-14"] == "note 14"

    sync = phone.post("/api/sync", json={"cursor": 0, "changes": {}}).json()
    assert sync["cursor"] == 41, "the phone's sync position carries over"

    # New accounts continue after the largest copied id.
    assert add_account("new@example.com", "new password") > 7


def test_second_run_copies_nothing(old_db, capsys):
    path, _ = old_db
    assert run("copy", path) == 0
    assert run("status", path) == 0
    assert run("copy", path) == 0
    assert "hasn't changed since" in capsys.readouterr().out
    assert count("users") == 2


def test_recopies_when_the_old_version_kept_running_after_a_failed_deploy(old_db, capsys):
    path, made = old_db
    assert run("copy", path) == 0
    # The deploy failed and went back to the SQLite version, which kept working:
    made["conn"].execute("UPDATE users SET rev = 42 WHERE id = 3")
    made["conn"].execute("INSERT INTO day_notes VALUES (3, '2026-02-16', 'after the rollback', 1, 42, 0)")
    made["conn"].commit()

    assert run("status", path) == sqlite_import.EXIT_COPY_NEEDED
    assert run("copy", path) == 0
    assert "copying it again" in capsys.readouterr().out
    assert count("day_notes") == 3
    with engine.connect() as conn:
        assert conn.execute(text("SELECT rev FROM users WHERE id = 3")).scalar() == 42


def test_never_copies_again_once_the_new_version_is_live(old_db):
    path, made = old_db
    assert run("copy", path) == 0
    assert run("confirm", path) == 0
    made["conn"].execute("UPDATE users SET rev = 99 WHERE id = 3")
    made["conn"].commit()
    assert run("status", path) == 0
    assert run("copy", path) == 0
    with engine.connect() as conn:
        assert conn.execute(text("SELECT rev FROM users WHERE id = 3")).scalar() == 41


def test_leaves_a_database_that_already_has_data_alone(old_db, capsys):
    path, _ = old_db
    add_account("someone@example.com", "a password")
    assert run("status", path) == 0
    assert run("copy", path) == 0
    assert "already holds data" in capsys.readouterr().out
    assert count("users") == 1 and count("habits") == 0


def test_no_sqlite_file_means_nothing_to_do(tmp_path):
    assert run("status", tmp_path / "habits.db") == 0
    assert run("copy", tmp_path / "habits.db") == 0


def test_bad_data_stops_the_copy_and_keeps_nothing(old_db, capsys):
    path, made = old_db
    made["conn"].execute("UPDATE habits SET id = upper(id) WHERE name = 'Walk'")
    made["conn"].execute("UPDATE entries SET habit_id = upper(habit_id)")
    made["conn"].commit()
    assert run("copy", path) == sqlite_import.EXIT_FAILED
    assert "is not a lowercase UUID" in capsys.readouterr().out
    assert count("users") == 0


def test_unknown_table_stops_the_copy(old_db, capsys):
    path, made = old_db
    made["conn"].execute("CREATE TABLE surprises (id INTEGER)")
    made["conn"].commit()
    assert run("copy", path) == sqlite_import.EXIT_FAILED
    assert "doesn't know: ['surprises']" in capsys.readouterr().out
    assert count("users") == 0
