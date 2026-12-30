"""Deleted means deleted (prompt 7): blank deletion markers, the housekeeping
job, phones that come back after the markers are gone, and the exports."""

import csv
import hashlib
import io
import json
import os
import subprocess
import sys
import uuid
from pathlib import Path

import devdb
import psycopg
import pytest
from sqlalchemy import text

from app import housekeeping, models
from app.config import get_settings
from app.db import Base, engine
from app.routers.stats import EXPORTED_TABLES
from app.services.store import PURGED, now_ms

from .conftest import EMAIL, PASSWORD, OwnerSession, add_account, client_for

DAY_MS = 24 * 3600 * 1000
MON, TUE, WED = "2026-03-02", "2026-03-03", "2026-03-04"
# The first phone app that can start fresh (routers/sync.py).
NEW_PHONE = {"X-Habits-Client": "android/5.0.0"}
# A word that appears in everything the tests type, so a scan can find any of it.
SECRET = "Zqx"


def habit_row(name=f"{SECRET} habit", kind="check", **extra):
    return {
        "id": str(uuid.uuid4()),
        "name": name,
        "description": f"{SECRET} description",
        "kind": kind,
        "weight": 3,
        "schedule": [{"start": MON, "weekdays": 5}],
        "reminder_time": "07:30",
        "color": "green",
        "position": 4,
        "start_date": MON,
        "updated_at": now_ms() - 1000,
        **extra,
    }


def entry_row(habit, day=MON, value=100, **extra):
    return {"habit_id": habit["id"], "day": day, "value": value, "note": f"{SECRET} note",
            "updated_at": now_ms() - 1000, **extra}


def sync(client, cursor=0, headers=None, **changes):
    response = client.post("/api/sync", json={"cursor": cursor, "changes": changes}, headers=headers)
    assert response.status_code == 200, response.text
    return response.json()


def rows(sql: str, **params) -> list[dict]:
    with OwnerSession() as db:
        return [dict(r._mapping) for r in db.execute(text(sql), params)]


def user_rev(email: str = EMAIL) -> tuple[int, int]:
    [row] = rows("SELECT rev, purged_rev FROM users WHERE email = :e", e=email)
    return row["rev"], row["purged_rev"]


def all_revs() -> list[int]:
    return [r["rev"] for r in rows(
        "SELECT rev FROM categories UNION ALL SELECT rev FROM groups UNION ALL SELECT rev FROM habits"
        " UNION ALL SELECT rev FROM entries UNION ALL SELECT rev FROM day_notes"
        " UNION ALL SELECT rev FROM journals"
        " UNION ALL SELECT rev FROM journal_entries UNION ALL SELECT rev FROM journal_prompts"
    )]


def age_deletions(days: int) -> None:
    """Make every deletion marker ``days`` older (as if time had passed)."""
    with OwnerSession() as db:
        for table in (
            "categories",
            "groups",
            "habits",
            "entries",
            "day_notes",
            "journals",
            "journal_entries",
            "journal_prompts",
        ):
            db.execute(text(f"UPDATE {table} SET updated_at = updated_at - :ms WHERE deleted"), {"ms": days * DAY_MS})
        db.commit()


def make_content(web) -> dict:
    """A category, a habit in it with three days logged (with notes), a day note."""
    category = web.post(
        "/api/categories",
        json={
            "name": f"{SECRET} category",
            "color": "red",
            "start_time": "05:20",
            "end_time": "06:30",
            "icon": "sunrise",
            "weekdays": 0b0011111,
            "sound": "sunrise",
            "vibration": "heartbeat",
        },
    ).json()
    habit = web.post("/api/habits", json={
        "name": f"{SECRET} habit", "description": f"{SECRET} description", "kind": "percent", "weight": 3,
        "start_date": MON, "reminder_time": "07:30", "color": "green", "category_id": category["id"],
    }).json()
    for day in (MON, TUE, WED):
        assert web.put(f"/api/entries/{habit['id']}/{day}", json={"value": 40, "note": f"{SECRET} {day}"}).status_code == 200
    assert web.put(f"/api/days/{MON}/note", json={"note": f"{SECRET} day note"}).status_code == 200
    return {"category": category, "habit": habit}


# ---------------------------------------------------------------- deleting blanks at once


def test_deleting_on_the_web_blanks_everything_at_once(web):
    made = make_content(web)
    habit_id, category_id = made["habit"]["id"], made["category"]["id"]
    assert web.delete(f"/api/entries/{habit_id}/{MON}").status_code == 204
    assert web.put(f"/api/days/{MON}/note", json={"note": ""}).status_code == 200
    assert web.delete(f"/api/habits/{habit_id}").status_code == 204
    assert web.delete(f"/api/categories/{category_id}").status_code == 204

    [habit] = rows("SELECT * FROM habits WHERE id = :i", i=habit_id)
    assert habit["deleted"] and habit["kind"] == "percent" and str(habit["start_date"]) == MON
    assert (habit["name"], habit["description"], habit["reminder_time"], habit["category_id"]) == ("", "", None, None)
    assert (habit["weight"], habit["color"], habit["position"], habit["archived_on"]) == (2, "blue", 0, None)
    assert habit["schedule"] == [{"start": MON, "weekdays": 127}]
    # The whole log went with the habit, not only the entry deleted by hand.
    entries = rows("SELECT * FROM entries WHERE habit_id = :i", i=habit_id)
    assert len(entries) == 3 and all(e["deleted"] and e["note"] == "" and e["value"] == 0 for e in entries)
    [category] = rows("SELECT * FROM categories WHERE id = :i", i=category_id)
    assert category["deleted"] and (category["name"], category["color"], category["position"]) == ("", "gray", 0)
    assert (
        category["start_time"],
        category["end_time"],
        category["icon"],
        category["weekdays"],
        category["sound"],
        category["vibration"],
    ) == (
        None,
        None,
        "",
        127,
        "chime",
        "pulse",
    )
    [note] = rows("SELECT * FROM day_notes")
    assert note["deleted"] and note["note"] == ""

    # Every change has a revision of its own, and the counter is at the newest.
    revs = all_revs()
    assert len(revs) == len(set(revs)) and user_rev()[0] == max(revs)


def test_a_phone_receives_the_blank_markers(web, phone):
    made = make_content(web)
    cursor = sync(phone)["cursor"]
    web.delete(f"/api/habits/{made['habit']['id']}")
    result = sync(phone, cursor)
    [habit] = result["changes"]["habits"]
    assert habit["deleted"] and habit["name"] == "" and habit["description"] == ""
    assert len(result["changes"]["entries"]) == 3
    assert all(e["deleted"] and e["note"] == "" for e in result["changes"]["entries"])


def test_a_deletion_through_sync_is_blanked_and_sent_back_blank(phone):
    """An older phone sends its deletion with all its text; it gets the blank one back."""
    habit = habit_row()
    entry = entry_row(habit)
    cursor = sync(phone, habits=[habit], entries=[entry])["cursor"]
    stamp = now_ms()
    result = sync(phone, cursor, habits=[{**habit, "deleted": True, "updated_at": stamp}],
                  entries=[{**entry, "deleted": True, "updated_at": stamp}])
    assert result["rejected"] == []
    [back] = [h for h in result["changes"]["habits"] if h["id"] == habit["id"]]
    assert back["deleted"] and back["name"] == "" and back["reminder_time"] is None
    assert all(e["note"] == "" for e in result["changes"]["entries"])
    assert rows("SELECT name, description FROM habits") == [{"name": "", "description": ""}]
    assert rows("SELECT note FROM entries") == [{"note": ""}]


def test_a_phone_may_send_a_deletion_without_its_text(phone):
    """1.3.0 blanks a deletion before sending it, even one the server never had."""
    habit = habit_row()
    category = {"id": str(uuid.uuid4()), "name": "", "deleted": True, "updated_at": now_ms() - 1000}
    blank = {**habit, "name": "", "description": "", "deleted": True}
    note = {"day": MON, "note": "", "deleted": True, "updated_at": now_ms() - 1000}
    result = sync(phone, categories=[category], habits=[blank], day_notes=[note], headers=NEW_PHONE)
    assert result["rejected"] == []
    assert rows("SELECT name, deleted FROM habits") == [{"name": "", "deleted": True}]
    assert rows("SELECT name, deleted FROM categories") == [{"name": "", "deleted": True}]


def test_an_entry_for_a_deleted_habit_is_stored_deleted(phone, web):
    habit = habit_row()
    cursor = sync(phone, habits=[habit])["cursor"]
    web.delete(f"/api/habits/{habit['id']}")
    # A phone that hadn't heard yet logs a day for it.
    result = sync(phone, cursor, entries=[entry_row(habit, updated_at=now_ms())])
    assert result["rejected"] == []
    [entry] = [e for e in result["changes"]["entries"]]
    assert entry["deleted"] and entry["note"] == "" and entry["value"] == 0
    assert rows("SELECT deleted, note FROM entries") == [{"deleted": True, "note": ""}]


def test_a_newer_edit_from_a_phone_still_brings_a_deleted_habit_back(phone, web):
    """Newest change wins, as before: the phone's later edit revives it (without its old log)."""
    habit = habit_row()
    cursor = sync(phone, habits=[habit], entries=[entry_row(habit)])["cursor"]
    web.delete(f"/api/habits/{habit['id']}")
    result = sync(phone, cursor, habits=[{**habit, "name": "Back", "deleted": False,
                                                        "updated_at": now_ms() + 1000}])
    assert result["rejected"] == []
    assert rows("SELECT name, deleted FROM habits") == [{"name": "Back", "deleted": False}]
    assert rows("SELECT deleted FROM entries") == [{"deleted": True}]


# ---------------------------------------------------------------- the housekeeping job


def test_old_markers_are_removed_and_the_account_remembers_how_far(web):
    old = make_content(web)
    web.delete(f"/api/habits/{old['habit']['id']}")
    web.delete(f"/api/categories/{old['category']['id']}")
    web.put(f"/api/days/{MON}/note", json={"note": ""})
    old_revs = all_revs()
    age_deletions(91)
    young = web.post("/api/habits", json={"name": "Young", "kind": "check", "start_date": MON}).json()
    web.delete(f"/api/habits/{young['id']}")
    live = web.post("/api/habits", json={"name": "Live", "kind": "check", "start_date": MON}).json()

    counts = housekeeping.run()
    assert counts["deletion_markers"] == {
        "categories": 1,
        "groups": 0,
        "habits": 1,
        "entries": 3,
        "day_notes": 1,
        "journals": 0,
        "journal_entries": 0,
        "journal_prompts": 0,
    }
    assert {r["id"] for r in rows("SELECT id::text FROM habits")} == {young["id"], live["id"]}
    assert rows("SELECT * FROM entries") == [] and rows("SELECT * FROM day_notes") == []
    assert user_rev()[1] == max(old_revs)
    # Nothing old enough is left, so a second run removes nothing.
    assert housekeeping.run()["deletion_markers"] == {
        "categories": 0,
        "groups": 0,
        "habits": 0,
        "entries": 0,
        "day_notes": 0,
        "journals": 0,
        "journal_entries": 0,
        "journal_prompts": 0,
    }


def test_the_retention_period_is_a_setting(web, monkeypatch):
    habit = web.post("/api/habits", json={"name": "H", "kind": "check", "start_date": MON}).json()
    web.delete(f"/api/habits/{habit['id']}")
    age_deletions(10)
    assert housekeeping.run()["deletion_markers"]["habits"] == 0
    monkeypatch.setattr(get_settings(), "deleted_retention_days", 7)
    assert housekeeping.run()["deletion_markers"]["habits"] == 1


def test_rows_an_older_version_deleted_with_their_text_are_blanked(web, phone):
    """The previous release keeps serving during a deploy (and after a rollback)."""
    made = make_content(web)
    cursor = sync(phone)["cursor"]
    with OwnerSession() as db:  # what the previous version's delete did
        db.execute(text("UPDATE habits SET deleted = true, rev = 1000, updated_at = updated_at + 1"))
        db.execute(text("UPDATE users SET rev = 1000"))
        db.commit()
    counts = housekeeping.run()
    assert counts["blanked"] == 4  # the habit and its three days
    [habit] = rows("SELECT name, description FROM habits")
    assert habit == {"name": "", "description": ""}
    assert all(e["deleted"] and e["note"] == "" for e in rows("SELECT deleted, note FROM entries"))
    revs = all_revs()
    assert len(revs) == len(set(revs)) and user_rev()[0] == max(revs) > 1000
    # Phones get the blank versions as ordinary changes.
    result = sync(phone, cursor)
    assert [h["name"] for h in result["changes"]["habits"]] == [""]
    assert made  # the category and day note were not deleted, so they stay
    assert rows("SELECT name FROM categories") == [{"name": f"{SECRET} category"}]


def test_a_collection_an_older_version_deleted_loses_its_start_time(web):
    """Versions before migration 0009/0013 blank a deleted collection but don't know its start time or reminder fields."""
    made = make_content(web)
    with OwnerSession() as db:  # what such a version's delete leaves behind
        db.execute(
            text("UPDATE categories SET deleted = true, name = '', color = 'gray', position = 0, rev = 1000"),
        )
        db.execute(text("UPDATE users SET rev = 1000"))
        db.commit()
    assert rows("SELECT start_time, end_time, icon, weekdays, sound, vibration FROM categories WHERE id = :i", i=made["category"]["id"]) == [
        {"start_time": "05:20", "end_time": "06:30", "icon": "sunrise", "weekdays": 0b0011111, "sound": "sunrise", "vibration": "heartbeat"}
    ]
    assert housekeeping.run()["blanked"] == 1
    assert rows("SELECT start_time, end_time, icon, weekdays, sound, vibration FROM categories") == [
        {"start_time": None, "end_time": None, "icon": "", "weekdays": 127, "sound": "chime", "vibration": "pulse"}
    ]


def test_migration_0013_defaults_existing_routines_and_downgrades():
    with devdb.temporary_database("mig0013") as target:
        env = {**os.environ, **target.env}
        url = target.owner_url
        backend = Path(__file__).parent.parent

        def alembic(*args):
            result = subprocess.run(
                [sys.executable, "-m", "alembic", *args],
                cwd=backend,
                env=env,
                capture_output=True,
                text=True,
            )
            assert result.returncode == 0, result.stderr

        alembic("upgrade", "0012")
        cid = str(uuid.uuid4())
        with psycopg.connect(url.replace("postgresql+psycopg://", "postgresql://")) as conn:
            conn.execute(
                "INSERT INTO users (email, password_hash, display_name, created_at, rev) VALUES"
                " ('a@example.com', 'x', '', 0, 1)"
            )
            conn.execute(
                "INSERT INTO categories (id, user_id, name, color, position, start_time, updated_at, rev, deleted)"
                " VALUES (%s, 1, 'Morning', 'orange', 0, '06:30', 1000, 1, false)",
                (cid,),
            )
        alembic("upgrade", "head")
        with psycopg.connect(url.replace("postgresql+psycopg://", "postgresql://")) as conn:
            assert conn.execute(
                "SELECT weekdays, sound, vibration FROM categories WHERE id = %s", (cid,)
            ).fetchone() == (127, "chime", "pulse")
        alembic("downgrade", "0012")
        alembic("upgrade", "head")


def test_migration_0014_icons_and_none_vibration_upgrade_and_downgrade():
    with devdb.temporary_database("mig0014") as target:
        env = {**os.environ, **target.env}
        url = target.owner_url
        backend = Path(__file__).parent.parent

        def alembic(*args):
            result = subprocess.run(
                [sys.executable, "-m", "alembic", *args],
                cwd=backend,
                env=env,
                capture_output=True,
                text=True,
            )
            assert result.returncode == 0, result.stderr

        alembic("upgrade", "head")
        cid = str(uuid.uuid4())
        hid = str(uuid.uuid4())
        with psycopg.connect(url.replace("postgresql+psycopg://", "postgresql://")) as conn:
            conn.execute(
                "INSERT INTO users (email, password_hash, display_name, created_at, rev) VALUES"
                " ('a@example.com', 'x', '', 0, 2)"
            )
            conn.execute(
                "INSERT INTO categories (id, user_id, name, color, position, weekdays, sound, vibration, updated_at, rev, deleted)"
                " VALUES (%s, 1, 'Quiet', 'orange', 0, 127, 'silent', 'none', 1000, 1, false)",
                (cid,),
            )
            conn.execute(
                "INSERT INTO habits (id, user_id, name, description, kind, weight, schedule,"
                " color, icon, tile_size, position, start_date, updated_at, rev, deleted)"
                " VALUES (%s, 1, 'Lift', '', 'check', 2, '[{\"start\": \"2026-03-02\", \"weekdays\": 127}]',"
                " 'blue', 'dumbbell', 'compact', 0, '2026-03-02', 1000, 2, false)",
                (hid,),
            )
        alembic("downgrade", "0013")
        with psycopg.connect(url.replace("postgresql+psycopg://", "postgresql://")) as conn:
            assert conn.execute("SELECT vibration FROM categories WHERE id = %s", (cid,)).fetchone() == ("pulse",)
            assert conn.execute("SELECT icon FROM habits WHERE id = %s", (hid,)).fetchone() == ("",)
        alembic("upgrade", "head")


def test_a_habit_deleted_with_icon_and_category_ids_is_blanked(web):
    made = make_content(web)
    hid = made["habit"]["id"]
    web.patch(f"/api/habits/{hid}", json={"icon": "book"})
    with OwnerSession() as db:
        db.execute(
            text(
                "UPDATE habits SET deleted = true, name = '', description = '', category_id = NULL,"
                " weight = 2, reminder_time = NULL, color = 'blue', tile_size = 'compact', position = 0,"
                " archived_on = NULL, schedule = jsonb_build_array(jsonb_build_object('start', start_date::text, 'weekdays', 127)),"
                " rev = 1000 WHERE id = :i"
            ),
            {"i": hid},
        )
        db.execute(text("UPDATE users SET rev = 1000"))
        db.commit()
    assert housekeeping.run()["blanked"] == 4  # the habit and its three entries
    [habit] = rows("SELECT icon, category_ids FROM habits WHERE id = :i", i=hid)
    assert habit == {"icon": "", "category_ids": []}


def test_ended_sessions_used_links_and_old_counters_are_removed(web):
    me = rows("SELECT id FROM users")[0]["id"]
    now = now_ms()
    with OwnerSession() as db:
        def session(**times):
            db.add(models.AuthSession(id=str(uuid.uuid4()), user_id=me, token_hash=uuid.uuid4().hex * 2,
                                      device_name="d", platform="web",
                                      **{"created_at": now - 200 * DAY_MS, "last_used_at": now, "expires_at": now + DAY_MS,
                                         **times}))

        session(revoked_at=now - 31 * DAY_MS)  # signed out a month ago: removed
        session(revoked_at=now - 2 * DAY_MS)  # signed out lately: kept (its address still counts)
        session(last_used_at=now - 50 * DAY_MS, expires_at=now - 36 * DAY_MS)  # unused for 50 days: removed

        def link(purpose, **times):
            db.add(models.EmailLink(token_hash=uuid.uuid4().hex * 2, user_id=me, purpose=purpose,
                                    **{"created_at": now, "expires_at": now + DAY_MS, "used_at": None, **times}))

        link("reset", used_at=now)  # used: removed
        link("reset", expires_at=now - 1)  # expired: removed
        link("reset")  # still open: kept
        link("verify", used_at=now)  # used, still answers "confirmed": kept until it expires
        db.add(models.RateLimit(key="old", count=1, window_start=0, blocked_until=0, expires_at=now - 1))
        db.add(models.RateLimit(key="new", count=1, window_start=0, blocked_until=0, expires_at=now + DAY_MS))
        db.add(models.User(email="never@example.com", password_hash="x", created_at=now - 8 * DAY_MS, rev=0,
                           email_verified=False))
        db.add(models.User(email="lately@example.com", password_hash="x", created_at=now - DAY_MS, rev=0,
                           email_verified=False))
        db.add(models.DeletedAccountSession(token_hash="0" * 64, deleted_at=now - 91 * DAY_MS))
        db.add(models.DeletedAccountSession(token_hash="1" * 64, deleted_at=now - 89 * DAY_MS))

        def an_import(state, *, days, file):
            key = str(uuid.uuid4())
            ended = None if state == "waiting" else now - days * DAY_MS
            db.add(models.Import(user_id=me, id=key, state=state, size=1, created_at=now - days * DAY_MS, finished_at=ended))
            db.flush()
            if file:
                db.add(models.ImportFile(user_id=me, import_id=key, content=b"{}"))

        for state in ("done", "failed", "cancelled"):
            an_import(state, days=8, file=False)  # over for more than a week: removed
        an_import("failed", days=6, file=False)  # still shown: kept
        an_import("done", days=6, file=True)  # kept, but its file is removed
        an_import("waiting", days=8, file=True)  # not over: the import job ends it, with its file
        db.commit()

    counts = housekeeping.run()
    assert counts["sessions"] == 2
    assert counts["email_links"] == 2
    assert counts["rate_limits"] >= 1
    assert counts["unconfirmed_accounts"] == 1
    assert counts["deleted_account_devices"] == 1
    assert (counts["imports"], counts["import_files"]) == (3, 1)
    assert sorted(r["state"] for r in rows("SELECT state FROM imports")) == ["done", "failed", "waiting"]
    assert len(rows("SELECT user_id FROM import_files")) == 1
    assert len(rows("SELECT * FROM sessions")) == 2  # the browser signed in by the fixture, and the recent one
    assert sorted(r["purpose"] for r in rows("SELECT purpose FROM email_links")) == ["reset", "verify"]
    assert {r["key"] for r in rows("SELECT key FROM rate_limits")} >= {"new"}
    assert "old" not in {r["key"] for r in rows("SELECT key FROM rate_limits")}
    assert {r["email"] for r in rows("SELECT email FROM users")} == {EMAIL, "lately@example.com"}
    assert web.get("/api/auth/me").status_code == 200  # still signed in


def test_it_never_runs_twice_at_once():
    with engine.connect() as other:  # another process's run holds the lock
        other.execute(text("SELECT pg_advisory_lock(:k)"), {"k": housekeeping.LOCK})
        assert housekeeping.run() is None
        assert housekeeping.run_if_due() is None
        other.execute(text("SELECT pg_advisory_unlock(:k)"), {"k": housekeeping.LOCK})
    assert housekeeping.run() is not None


def test_it_runs_once_per_interval_across_processes(monkeypatch):
    monkeypatch.setattr(get_settings(), "housekeeping_every_minutes", 60)
    housekeeping.run()
    assert housekeeping.run_if_due() is None  # the last run was just now
    with OwnerSession() as db:
        db.execute(text("UPDATE housekeeping SET last_finished_at = last_finished_at - :ms"), {"ms": 61 * 60 * 1000})
        db.commit()
    assert housekeeping.run_if_due() is not None
    [row] = rows("SELECT * FROM housekeeping")
    assert row["last_finished_at"] >= row["last_started_at"] and "deletion_markers" in row["removed"]


def test_it_logs_numbers_only(web, caplog):
    made = make_content(web)
    web.delete(f"/api/habits/{made['habit']['id']}")
    age_deletions(91)
    with caplog.at_level("INFO", logger="habits"):
        housekeeping.run()
    [line] = [r.getMessage() for r in caplog.records if r.getMessage().startswith("housekeeping")]
    assert SECRET not in line and EMAIL not in line and made["habit"]["id"] not in line
    assert '"habits": 1' in line


def test_the_thread_is_off_when_the_interval_is_zero(monkeypatch):
    monkeypatch.setattr(get_settings(), "housekeeping_every_minutes", 0)
    assert housekeeping.start() is None


def test_the_command_line_runs_it():
    result = subprocess.run([sys.executable, "-m", "app.cli", "housekeeping"], cwd=Path(__file__).parent.parent,
                            capture_output=True, text=True)
    assert result.returncode == 0, result.stderr
    assert "Housekeeping done" in result.stdout


# ---------------------------------------------------------------- phones that come back late


def purge_after_phone_synced(web, phone) -> tuple[dict, int]:
    """The phone syncs a habit, another device deletes it, 91 days pass and the
    job removes its marker. Returns the habit and the phone's cursor."""
    habit = habit_row()
    cursor = sync(phone, habits=[habit], entries=[entry_row(habit)])["cursor"]
    web.delete(f"/api/habits/{habit['id']}")
    age_deletions(91)
    housekeeping.run()
    return habit, cursor


def test_a_phone_behind_the_purge_is_told_to_start_fresh(web, phone):
    habit, cursor = purge_after_phone_synced(web, phone)
    new = habit_row(name="Made offline")
    result = sync(phone, cursor, habits=[new], headers=NEW_PHONE)
    assert result["restart"] == "purged"
    assert result["cursor"] == 0 and result["changes"] == {
        "categories": [],
        "groups": [],
        "habits": [],
        "entries": [],
        "day_notes": [],
        "journals": [],
        "journal_prompts": [],
        "journal_entries": [],
    }
    assert rows("SELECT * FROM habits") == []  # nothing it sent was saved yet

    # Starting fresh: its own new habit goes up as new, the purged one as known.
    edit = {**habit, "name": "Edited offline", "updated_at": now_ms(), "known": True}
    result = sync(phone, 0, habits=[new, edit], entries=[entry_row(habit, known=True)], headers=NEW_PHONE)
    assert result["restart"] is None
    assert [(r["table"], r["reason"], r["message"], r["server"]) for r in result["rejected"]] == [
        ("habits", "purged", PURGED, None),
        ("entries", "purged", PURGED, None),
    ]
    assert [h["name"] for h in result["changes"]["habits"]] == ["Made offline"]
    assert [r["name"] for r in rows("SELECT name FROM habits")] == ["Made offline"]


def test_a_known_record_that_still_exists_is_saved_as_usual(phone):
    habit = habit_row()
    sync(phone, habits=[habit], headers=NEW_PHONE)
    result = sync(phone, 0, habits=[{**habit, "name": "Renamed", "updated_at": now_ms(), "known": True}],
                  headers=NEW_PHONE)
    assert result["rejected"] == []
    assert rows("SELECT name FROM habits") == [{"name": "Renamed"}]


def test_an_older_app_behind_the_purge_is_told_to_update(web, phone, monkeypatch):
    habit, cursor = purge_after_phone_synced(web, phone)
    monkeypatch.setattr(get_settings(), "min_android_version", "1.1.0")
    old_headers = {"X-Habits-Client": "android/1.1.0+2"}
    response = phone.post("/api/sync", json={"cursor": cursor, "changes": {"habits": [habit]}}, headers=old_headers)
    assert response.status_code == 426, response.text
    assert response.json()["code"] == "app_outdated" and response.json()["min_version"] == "1.3.0"
    assert rows("SELECT * FROM habits") == []  # the purged habit didn't come back
    # The same old app, from the start or once past the purge, syncs as usual.
    assert phone.post("/api/sync", json={"cursor": 0}, headers=old_headers).status_code == 200
    _, purged = user_rev()
    assert phone.post("/api/sync", json={"cursor": purged}, headers=old_headers).status_code == 200


def test_a_known_id_of_another_account_looks_purged_too(phone, _app):
    """"purged" mustn't tell another account's id from one that doesn't exist."""
    other = client_for(add_account("other@example.com", "another long password"), browser=False)
    theirs = habit_row()
    sync(other, habits=[theirs], entries=[entry_row(theirs)])
    mine = [{**theirs, "known": True}]
    unknown = [{**habit_row(), "known": True}]
    a = sync(phone, habits=mine, entries=[entry_row(theirs, known=True)], headers=NEW_PHONE)["rejected"]
    b = sync(phone, habits=unknown, entries=[entry_row(unknown[0], known=True)], headers=NEW_PHONE)["rejected"]
    assert [(r["reason"], r["message"], r["server"]) for r in a] == [(r["reason"], r["message"], r["server"]) for r in b]


# ---------------------------------------------------------------- nothing deleted is left


def text_columns() -> list[tuple[str, str]]:
    return [(r["table_name"], r["column_name"]) for r in rows(
        "SELECT table_name, column_name FROM information_schema.columns WHERE table_schema = 'public'"
        " AND data_type IN ('text', 'character varying', 'jsonb')"
    )]


def find_secret() -> list[str]:
    found = []
    for table, column in text_columns():
        n = rows(f'SELECT count(*) AS n FROM "{table}" WHERE "{column}"::text LIKE :s', s=f"%{SECRET}%")[0]["n"]
        if n:
            found.append(f"{table}.{column}: {n}")
    return found


def test_after_deletes_and_a_run_the_database_holds_no_deleted_text(web, phone):
    # Through the web: everything deleted, including journals, journal entries & prompts.
    made = make_content(web)
    j_sec = web.post("/api/journals", json={"name": f"{SECRET} journal", "color": "blue"}).json()
    j_entry = web.post(
        "/api/journal",
        json={
            "journal_id": j_sec["id"],
            "day": MON,
            "title": f"{SECRET} title",
            "body": f"{SECRET} journal body",
            "mood": "good",
            "tags": [SECRET.lower()],
            "prompt_text": f"{SECRET} prompt",
        },
    ).json()
    j_prompt = web.post("/api/journal/prompts", json={"text": f"{SECRET} custom prompt"}).json()
    web.delete(f"/api/journal/{j_entry['id']}")
    web.delete(f"/api/journals/{j_sec['id']}")
    web.delete(f"/api/journal/prompts/{j_prompt['id']}")
    web.delete(f"/api/entries/{made['habit']['id']}/{TUE}")
    web.delete(f"/api/habits/{made['habit']['id']}")
    web.delete(f"/api/categories/{made['category']['id']}")
    web.put(f"/api/days/{MON}/note", json={"note": ""})
    # Through sync, with the text sent along (an older app).
    habit = habit_row()
    cursor = sync(phone, categories=[{"id": str(uuid.uuid4()), "name": f"{SECRET} c", "updated_at": now_ms() - 9}],
                  habits=[habit], entries=[entry_row(habit, day=d) for d in (MON, TUE)],
                  day_notes=[{"day": TUE, "note": f"{SECRET} n", "updated_at": now_ms() - 9}])["cursor"]
    assert len(find_secret()) >= 5
    stamp = now_ms()
    category = rows("SELECT id::text FROM categories WHERE NOT deleted")[0]["id"]
    sync(phone, cursor, categories=[{"id": category, "name": f"{SECRET} c", "deleted": True, "updated_at": stamp}],
         habits=[{**habit, "deleted": True, "updated_at": stamp}],
         day_notes=[{"day": TUE, "note": f"{SECRET} n", "deleted": True, "updated_at": stamp}])
    # And one deletion the way the previous release wrote it (text kept).
    other = web.post("/api/habits", json={"name": f"{SECRET} old", "kind": "check", "start_date": MON}).json()
    with OwnerSession() as db:
        db.execute(text("UPDATE habits SET deleted = true WHERE id = :i"), {"i": other["id"]})
        db.commit()
    assert find_secret() == ["habits.name: 1"]  # only that one, before the run

    housekeeping.run()
    assert find_secret() == []
    age_deletions(91)
    housekeeping.run()
    assert find_secret() == []
    assert rows("SELECT count(*) AS n FROM habits")[0]["n"] == 0
    assert rows("SELECT count(*) AS n FROM journals WHERE NOT is_main")[0]["n"] == 0


def test_deleted_journal_blanking_and_90_day_purge(web):
    j = web.post("/api/journals", json={"name": f"{SECRET} Side", "color": "red", "position": 3}).json()
    with OwnerSession() as db:
        db.execute(text("UPDATE journals SET deleted = true, rev = 1000 WHERE id = :i"), {"i": j["id"]})
        db.execute(text("UPDATE users SET rev = 1000"))
        db.commit()
    assert housekeeping.run()["blanked"] == 1
    assert rows("SELECT name, color, is_main, position FROM journals WHERE id = :i", i=j["id"]) == [
        {"name": "", "color": "orange", "is_main": False, "position": 0}
    ]
    age_deletions(91)
    assert housekeeping.run()["deletion_markers"]["journals"] == 1
    assert rows("SELECT * FROM journals WHERE id = :i", i=j["id"]) == []


def test_deleted_journal_entry_blanks_title_and_housekeeping_cleans_legacy_title(web):
    e1 = web.post("/api/journal", json={"day": MON, "title": f"{SECRET} t1", "body": f"{SECRET} b1"}).json()
    assert web.delete(f"/api/journal/{e1['id']}").status_code == 204
    assert rows("SELECT title, body, deleted FROM journal_entries WHERE id = :i", i=e1["id"]) == [
        {"title": "", "body": "", "deleted": True}
    ]

    # Deleting a parent journal blanks title on its live entries
    side = web.post("/api/journals", json={"name": "Side", "color": "blue"}).json()
    e2 = web.post(
        "/api/journal",
        json={"journal_id": side["id"], "day": MON, "title": f"{SECRET} t2", "body": f"{SECRET} b2"},
    ).json()
    assert web.delete(f"/api/journals/{side['id']}").status_code == 200
    assert rows("SELECT title, body, deleted FROM journal_entries WHERE id = :i", i=e2["id"]) == [
        {"title": "", "body": "", "deleted": True}
    ]

    # Legacy deleted marker with unblanked title is cleaned by housekeeping
    e3 = web.post("/api/journal", json={"day": MON, "title": f"{SECRET} legacy", "body": "b3"}).json()
    with OwnerSession() as db:
        db.execute(
            text("UPDATE journal_entries SET deleted = true, body = '', rev = 1000 WHERE id = :i"),
            {"i": e3["id"]},
        )
        db.execute(text("UPDATE users SET rev = 1000"))
        db.commit()
    assert housekeeping.run()["blanked"] == 1
    assert rows("SELECT title FROM journal_entries WHERE id = :i", i=e3["id"]) == [{"title": ""}]


def test_migration_0020_ui_fields_upgrade_and_downgrade():
    with devdb.temporary_database("mig0020") as target:
        env = {**os.environ, **target.env}
        url = target.owner_url
        backend = Path(__file__).parent.parent

        def alembic(*args):
            result = subprocess.run(
                [sys.executable, "-m", "alembic", *args],
                cwd=backend,
                env=env,
                capture_output=True,
                text=True,
            )
            assert result.returncode == 0, result.stderr

        alembic("upgrade", "0019")
        cid = str(uuid.uuid4())
        jeid = str(uuid.uuid4())
        with psycopg.connect(url.replace("postgresql+psycopg://", "postgresql://")) as conn:
            conn.execute(
                "INSERT INTO users (email, password_hash, display_name, created_at, rev) VALUES"
                " ('a@example.com', 'x', '', 0, 2)"
            )
            conn.execute(
                "INSERT INTO categories (id, user_id, name, color, position, start_time, weekdays, sound, vibration, updated_at, rev, deleted)"
                " VALUES (%s, 1, 'Morning', 'orange', 0, '06:30', 127, 'chime', 'pulse', 1000, 1, false)",
                (cid,),
            )
            conn.execute(
                "INSERT INTO journal_entries (id, user_id, day, entry_at, body, updated_at, rev, deleted)"
                " VALUES (%s, 1, '2026-03-02', 1000, 'Body', 1000, 2, false)",
                (jeid,),
            )
        alembic("upgrade", "head")
        with psycopg.connect(url.replace("postgresql+psycopg://", "postgresql://")) as conn:
            assert conn.execute("SELECT end_time, icon FROM categories WHERE id = %s", (cid,)).fetchone() == (None, "")
            assert conn.execute("SELECT title FROM journal_entries WHERE id = %s", (jeid,)).fetchone() == ("",)
        alembic("downgrade", "0019")
        alembic("upgrade", "head")


def test_migration_0022_retires_unused_tables_and_activity_kinds():
    with devdb.temporary_database("mig0022") as target:
        env = {**os.environ, **target.env}
        url = target.owner_url.replace("postgresql+psycopg://", "postgresql://")
        backend = Path(__file__).parent.parent

        def alembic(*args):
            result = subprocess.run(
                [sys.executable, "-m", "alembic", *args], cwd=backend, env=env, capture_output=True, text=True
            )
            assert result.returncode == 0, result.stderr

        def tables(conn) -> set[str]:
            return {r[0] for r in conn.execute("SELECT tablename FROM pg_tables WHERE schemaname = 'public'")}

        alembic("upgrade", "0021")
        with psycopg.connect(url) as conn:
            conn.execute(
                "INSERT INTO users (email, password_hash, display_name, created_at, rev) VALUES ('a@example.com', 'x', '', 0, 0)"
            )
            for kind in ("sign_in", "plan_changed", "purchase"):
                conn.execute("INSERT INTO activity (user_id, at, kind, detail) VALUES (1, 1, %s, '')", (kind,))
            assert {"play_purchases", "billing_secret"} <= tables(conn)
        alembic("upgrade", "head")
        with psycopg.connect(url) as conn:
            # Only the kinds still in use remain, and the retired ones can't come back.
            assert [r[0] for r in conn.execute("SELECT kind FROM activity")] == ["sign_in"]
            with pytest.raises(psycopg.errors.CheckViolation):
                conn.execute("INSERT INTO activity (user_id, at, kind, detail) VALUES (1, 1, 'purchase', '')")
            conn.rollback()
            assert not {"play_purchases", "billing_secret"} & tables(conn)
            assert conn.execute("SELECT count(*) FROM pg_proc WHERE proname = 'play_purchase_account'").fetchone() == (0,)
        # Rolling back keeps working, past the migration that first made the tables too.
        alembic("downgrade", "0018")
        alembic("upgrade", "head")


# ---------------------------------------------------------------- migration 0005


def test_migration_0005_blanks_rows_already_deleted():
    with devdb.temporary_database("retention") as target:
        env = {**os.environ, **target.env}
        url = target.owner_url
        backend = Path(__file__).parent.parent

        def alembic(*args):
            result = subprocess.run([sys.executable, "-m", "alembic", *args], cwd=backend, env=env,
                                    capture_output=True, text=True)
            assert result.returncode == 0, result.stderr

        alembic("upgrade", "0004")
        habit, live = str(uuid.uuid4()), str(uuid.uuid4())
        with psycopg.connect(url.replace("postgresql+psycopg://", "postgresql://")) as conn:
            conn.execute("INSERT INTO users (email, password_hash, display_name, created_at, rev) VALUES"
                         " ('a@example.com', 'x', '', 0, 6)")
            conn.execute("INSERT INTO habits (id, user_id, name, description, kind, weight, schedule, color,"
                         " position, start_date, updated_at, rev, deleted) VALUES"
                         " (%s, 1, 'Secret', 'desc', 'check', 3, '[{\"start\": \"2026-03-02\", \"weekdays\": 5}]',"
                         " 'green', 3, '2026-03-02', 1000, 1, true),"
                         " (%s, 1, 'Live', '', 'check', 2, '[{\"start\": \"2026-03-02\", \"weekdays\": 127}]',"
                         " 'blue', 0, '2026-03-02', 1000, 2, false)", (habit, live))
            conn.execute("INSERT INTO entries (habit_id, day, user_id, value, note, updated_at, rev, deleted) VALUES"
                         " (%s, '2026-03-02', 1, 100, 'live note of a deleted habit', 1000, 3, false),"
                         " (%s, '2026-03-03', 1, 100, 'deleted note', 1000, 4, true),"
                         " (%s, '2026-03-02', 1, 100, 'kept', 1000, 5, false)", (habit, live, live))
            conn.execute("INSERT INTO day_notes (user_id, day, note, updated_at, rev, deleted) VALUES"
                         " (1, '2026-03-02', 'day secret', 1000, 6, true)")
        alembic("upgrade", "0005")
        with psycopg.connect(url.replace("postgresql+psycopg://", "postgresql://")) as conn:
            assert conn.execute("SELECT name, description, weight FROM habits WHERE id = %s", (habit,)).fetchone() == ("", "", 2)
            assert conn.execute("SELECT name FROM habits WHERE id = %s", (live,)).fetchone() == ("Live",)
            notes = dict(conn.execute("SELECT note, deleted FROM entries").fetchall())
            assert notes == {"": True, "kept": False}
            assert conn.execute("SELECT note FROM day_notes").fetchone() == ("",)
            revs = [r for (r,) in conn.execute(
                "SELECT rev FROM habits UNION ALL SELECT rev FROM entries UNION ALL SELECT rev FROM day_notes")]
            assert len(revs) == len(set(revs))
            assert conn.execute("SELECT rev, purged_rev FROM users").fetchone() == (max(revs), 0)
            assert max(revs) == 6 + 4  # four rows blanked, each with a new revision
        alembic("upgrade", "head")
        alembic("downgrade", "0004")  # and back, for a rollback by hand


def test_migration_0012_recolours_live_gray_routines_and_backfills_category_ids():
    with devdb.temporary_database("mig0012") as target:
        env = {**os.environ, **target.env}
        url = target.owner_url
        backend = Path(__file__).parent.parent

        def alembic(*args):
            result = subprocess.run(
                [sys.executable, "-m", "alembic", *args],
                cwd=backend,
                env=env,
                capture_output=True,
                text=True,
            )
            assert result.returncode == 0, result.stderr

        alembic("upgrade", "0011")
        gray_live = str(uuid.uuid4())
        gray_deleted = str(uuid.uuid4())
        blue_live = str(uuid.uuid4())
        habit_live = str(uuid.uuid4())
        habit_deleted = str(uuid.uuid4())
        with psycopg.connect(url.replace("postgresql+psycopg://", "postgresql://")) as conn:
            conn.execute(
                "INSERT INTO users (email, password_hash, display_name, created_at, rev) VALUES"
                " ('a@example.com', 'x', '', 0, 5)"
            )
            conn.execute(
                "INSERT INTO categories (id, user_id, name, color, position, updated_at, rev, deleted) VALUES"
                " (%s, 1, 'Old gray', 'gray', 0, 1000, 1, false),"
                " (%s, 1, '', 'gray', 0, 1000, 2, true),"
                " (%s, 1, 'Blue one', 'blue', 1, 1000, 3, false)",
                (gray_live, gray_deleted, blue_live),
            )
            conn.execute(
                "INSERT INTO habits (id, user_id, category_id, name, description, kind, weight, schedule,"
                " color, tile_size, position, start_date, updated_at, rev, deleted) VALUES"
                " (%s, 1, %s, 'Run', '', 'check', 2, '[{\"start\": \"2026-03-02\", \"weekdays\": 127}]',"
                " 'blue', 'compact', 0, '2026-03-02', 1000, 4, false),"
                " (%s, 1, NULL, '', '', 'check', 2, '[{\"start\": \"2026-03-02\", \"weekdays\": 127}]',"
                " 'blue', 'compact', 0, '2026-03-02', 1000, 5, true)",
                (habit_live, gray_live, habit_deleted),
            )
        alembic("upgrade", "0012")
        with psycopg.connect(url.replace("postgresql+psycopg://", "postgresql://")) as conn:
            # Live gray became orange with a new rev (> 5) and bumped updated_at so phones pull it on sync.
            c_live = conn.execute(
                "SELECT color, rev, updated_at FROM categories WHERE id = %s", (gray_live,)
            ).fetchone()
            assert c_live[0] == "orange" and c_live[1] == 6 and c_live[2] > 1000
            # Deletion marker stayed gray with its original rev and updated_at.
            assert conn.execute(
                "SELECT color, rev, updated_at FROM categories WHERE id = %s", (gray_deleted,)
            ).fetchone() == ("gray", 2, 1000)
            # Non-gray live routine stayed untouched.
            assert conn.execute(
                "SELECT color, rev, updated_at FROM categories WHERE id = %s", (blue_live,)
            ).fetchone() == ("blue", 3, 1000)
            # User rev advanced to match the new category revision (so sync from cursor 5 downloads it).
            assert conn.execute("SELECT rev FROM users WHERE id = 1").fetchone() == (6,)
            # Habits backfilled category_ids from category_id (live only) and default icon ''.
            assert conn.execute(
                "SELECT icon, category_ids FROM habits WHERE id = %s", (habit_live,)
            ).fetchone() == ("", [gray_live])
            assert conn.execute(
                "SELECT icon, category_ids FROM habits WHERE id = %s", (habit_deleted,)
            ).fetchone() == ("", [])
        alembic("upgrade", "head")
        # A phone syncing from its pre-migration cursor (5) receives the grey -> orange change.
        probe = "\n".join([
            "import uuid",
            "from fastapi.testclient import TestClient",
            "from sqlalchemy import text",
            "from app.db import owner_engine",
            "from app.main import app",
            "from app.security import new_session_token",
            "from app.services.store import now_ms",
            "tok, h = new_session_token()",
            "now = now_ms()",
            "with owner_engine().begin() as c:",
            "    c.execute(",
            "        text('INSERT INTO sessions (id, user_id, token_hash, device_name, platform, user_agent, ip, created_at, last_used_at, expires_at) VALUES (:id, 1, :h, :d, :p, :ua, :ip, :t, :t, :exp)'),",
            "        {'id': str(uuid.uuid4()), 'h': h, 'd': 'Phone', 'p': 'android', 'ua': '', 'ip': '', 't': now, 'exp': now + 3_600_000},",
            "    )",
            "r = TestClient(app, headers={'Authorization': f'Bearer {tok}', 'X-Habits-Client': 'android/5.0.0'}).post('/api/sync', json={'cursor': 5, 'changes': {}})",
            "assert r.status_code == 200, r.text",
            "cats = r.json()['changes']['categories']",
            f"assert [(x['id'], x['color'], x['deleted']) for x in cats] == [('{gray_live}', 'orange', False)], cats",
        ])
        synced = subprocess.run([sys.executable, "-c", probe], cwd=backend, env=env, capture_output=True, text=True)
        assert synced.returncode == 0, synced.stderr
        # Downgrade and upgrade back cleanly.
        alembic("downgrade", "0011")
        alembic("upgrade", "head")


def test_migration_0015_journal_tables_upgrade_and_downgrade():
    with devdb.temporary_database("mig0015") as target:
        env = {**os.environ, **target.env}
        url = target.owner_url
        backend = Path(__file__).parent.parent

        def alembic(*args):
            result = subprocess.run(
                [sys.executable, "-m", "alembic", *args],
                cwd=backend,
                env=env,
                capture_output=True,
                text=True,
            )
            assert result.returncode == 0, result.stderr

        alembic("upgrade", "0014")
        alembic("upgrade", "head")
        with psycopg.connect(url.replace("postgresql+psycopg://", "postgresql://")) as conn:
            tables = {
                r[0]
                for r in conn.execute(
                    "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'"
                ).fetchall()
            }
            assert {"journal_entries", "journal_prompts"} <= tables
        alembic("downgrade", "0014")
        with psycopg.connect(url.replace("postgresql+psycopg://", "postgresql://")) as conn:
            tables = {
                r[0]
                for r in conn.execute(
                    "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'"
                ).fetchall()
            }
            assert "journal_entries" not in tables and "journal_prompts" not in tables
        alembic("upgrade", "head")


# ---------------------------------------------------------------- exports


def test_the_json_export_covers_every_table_with_the_accounts_rows(web):
    tables = {"users"} | {
        table.name for table in Base.metadata.tables.values()
        if any(fk.column.table.name == "users" for fk in table.foreign_keys)
    }
    # oauth_codes are 5-minute single-use PKCE exchanges. An import's file is the
    # person's own and deleted when its import ends; how that went is exported.
    tables |= {models.ImportFile.__tablename__}
    assert tables - {"oauth_codes", "import_files"} == set(EXPORTED_TABLES), "a table with account data is missing from the export (stats.py)"
    make_content(web)
    key_resp = web.post("/api/mcp/keys", json={"name": "Export Key"}).json()
    data = web.get("/api/export").json()
    assert set(EXPORTED_TABLES.values()) <= set(data)
    [device] = data["devices"]
    assert set(device) == {"device_name", "platform", "user_agent", "last_address", "signed_in_at", "last_used_at",
                           "signed_out_at"}
    assert data["user"]["email"] == EMAIL and data["user"]["email_confirmed"] is True
    assert len(data["journals"]) == 1 and data["journals"][0]["is_main"] is True
    assert data["emailed_links"] == []
    assert len(data["mcp_connections"]) == 1
    assert set(data["mcp_connections"][0]) == {
        "id",
        "kind",
        "name",
        "client_id",
        "token_prefix",
        "permissions",
        "last_address",
        "created_at",
        "last_used_at",
        "revoked_at",
    }
    assert key_resp["secret"] not in web.get("/api/export").text
    assert "token" not in web.get("/api/export").text.replace("token_", "")


# What the export leaves out of each table: keys within the server, hashes of
# secrets and of devices, and what the server keeps count with.
NOT_EXPORTED = {
    "users": {"id", "password_hash", "rev", "purged_rev", "choose_password"},
    "sessions": {"id", "user_id", "token_hash", "expires_at"},
    "email_links": {"token_hash", "user_id", "requested_from"},
    "activity": {"id", "user_id", "session_id", "device_key"},
    "mcp_connections": {"user_id", "token_hash", "refresh_token_hash", "expires_at", "refresh_expires_at"},
    # "answer" says the same as "message", to an app that waits for it.
    "imports": {"user_id", "attempts", "give_up_at", "answer"},
}


def test_the_json_export_leaves_out_no_column_unnoticed(web, anon):
    """Every column of an exported table is in the export or named above, so a new
    one can't be forgotten. The parts written by hand call some of them otherwise
    ("last_address"), so those are counted."""
    made = make_content(web)
    web.post("/api/groups", json={"name": "Health", "habit_ids": [made["habit"]["id"]]})
    web.post("/api/journal", json={"day": MON, "body": "A day", "entry_at": now_ms()})
    web.post("/api/journal/prompts", json={"text": "What went well?"})
    web.post("/api/mcp/keys", json={"name": "Export Key"})
    assert web.post("/api/import", json={"habits": [{"name": " "}]}).status_code == 422
    anon.post("/api/auth/password/forgot", json={"email": EMAIL})
    data = web.get("/api/export").json()
    for table, part in EXPORTED_TABLES.items():
        columns = {column.name for column in Base.metadata.tables[table].columns}
        row = data[part] if table == "users" else (data[part] or [None])[0]
        assert row is not None, f"nothing to look at in {part}"
        if table in NOT_EXPORTED:
            assert NOT_EXPORTED[table] <= columns
            fields = [*row] + [*row.pop("permissions", {})] if table == "mcp_connections" else [*row]
            expected = len(columns - NOT_EXPORTED[table]) + (table == "mcp_connections")
            assert len(fields) == expected, f"{part} has {sorted(fields)} for {sorted(columns - NOT_EXPORTED[table])}"
        else:
            assert columns - {"user_id", "rev"} <= set(row), f"{part} lacks {columns - set(row)}"


def test_the_json_export_says_how_the_imports_went(web, anon):
    """Kept for 7 days with the device and the address that sent it, so they are
    the account's data too. The file itself and the technical answer are not in it."""
    assert web.post("/api/import", json={"habits": [{"name": f"{SECRET} broken", "kind": "nonsense"}]}).status_code == 422
    assert web.post("/api/import", json={"mode": "replace", "groups": [{"name": f"{SECRET} group"}]}).status_code == 200
    text = web.get("/api/export").text
    refused, done = json.loads(text)["imports"]
    assert (refused["state"], refused["counts"], done["state"], done["message"]) == ("failed", None, "done", None)
    assert refused["message"] == "A new habit needs: schedule, start_date. Nothing changed."
    assert (done["mode"], done["counts"]["groups"]) == ("replace", 1) and done["size"] > 20
    assert done["platform"] == "web" and done["device"] and done["address"]
    assert done["sent_at"] <= done["started_at"] <= done["finished_at"]
    assert "content" not in done and f"{SECRET} broken" not in text


def test_the_csv_export_neutralises_formulas(web):
    cat = web.post("/api/categories", json={"name": "Health"}).json()
    habit = web.post(
        "/api/habits",
        json={
            "name": "=HYPERLINK(\"x\")",
            "kind": "percent",
            "start_date": MON,
            "category_ids": [cat["id"]],
            "weight": 3,
            "color": "green",
            "icon": "dumbbell",
            "tile_size": "wide",
        },
    ).json()
    notes = {"2026-03-02": "+1", "2026-03-03": "-2", "2026-03-04": "@SUM(A1)", "2026-03-05": "\tx",
             "2026-03-06": "\rx", "2026-03-07": "fine = ok", "2026-03-08": "\n=CMD()"}
    for day, note in notes.items():
        web.put(f"/api/entries/{habit['id']}/{day}", json={"value": 50, "note": note})
    reader = list(csv.reader(io.StringIO(web.get("/api/export/entries.csv").text.lstrip("﻿"))))
    assert reader[0] == [
        "day", "habit", "kind", "value", "note", "routines", "weight", "color", "icon", "tile_size", "group"
    ]
    got = {row[0]: row for row in reader[1:]}
    assert {day: row[4] for day, row in got.items()} == {
        "2026-03-02": "'+1", "2026-03-03": "'-2", "2026-03-04": "'@SUM(A1)", "2026-03-05": "'\tx",
        "2026-03-06": "'\rx", "2026-03-07": "fine = ok", "2026-03-08": "'\n=CMD()",
    }
    assert {row[1] for row in got.values()} == {"'=HYPERLINK(\"x\")"}
    assert {tuple(row[5:]) for row in got.values()} == {("Health", "3", "green", "dumbbell", "wide", "")}


@pytest.mark.parametrize("cell", ["=1+1", "+1", "-1", "@A1", "\t1", "\r1", "\n=CMD()", " =1", "\u00a0 +1", "' =1", "''-1"])
def test_each_formula_start_is_caught(cell):
    """Also behind spaces, and one that has a ' already gets another: the import
    takes one off (shared/import-cases/own-csv.json)."""
    from app.routers.stats import _cell

    assert _cell(cell) == "'" + cell and _cell("a" + cell) == "a" + cell and _cell(5) == 5
    assert _cell("'tis = so") == "'tis = so" and _cell("  a = b") == "  a = b" and _cell("") == ""


def test_routines_in_one_cell_can_be_told_apart(web):
    names = ["Morning", "Work; deep", "a\\", "\\;"]
    ids = [web.post("/api/categories", json={"name": name}).json()["id"] for name in names]
    habit = web.post("/api/habits", json={"name": "Read", "kind": "check", "start_date": MON, "category_ids": ids}).json()
    web.put(f"/api/entries/{habit['id']}/{MON}", json={"value": 100})
    [_, row] = csv.reader(io.StringIO(web.get("/api/export/entries.csv").text))
    assert row[5] == "Morning;Work\\; deep;a\\\\;\\\\\\;"

