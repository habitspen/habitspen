"""Multiple journals: CRUD, main journal rules, cascade blanking, entry moves, stats, and migration 0017."""

import pytest
import os
import subprocess
import sys
import uuid
from datetime import datetime, timedelta, timezone
from pathlib import Path

import devdb
import psycopg
from fastapi.testclient import TestClient
from sqlalchemy import select, text

from app import cli, models
from app.services.store import now_ms

from .conftest import EMAIL, OwnerSession, sent, user_id

MON = "2026-03-02"
TUE = "2026-03-03"


def _find_secret(secret: str) -> list[str]:
    with OwnerSession() as db:
        cols = [
            (r[0], r[1])
            for r in db.execute(
                text(
                    "SELECT table_name, column_name FROM information_schema.columns"
                    " WHERE table_schema = 'public' AND data_type IN ('text', 'character varying', 'jsonb')"
                )
            )
        ]
        found = []
        for table, column in cols:
            n = db.scalar(
                text(f'SELECT count(*) FROM "{table}" WHERE "{column}"::text LIKE :s'),
                {"s": f"%{secret}%"},
            )
            if n:
                found.append(f"{table}.{column}: {n}")
        return found


def test_signup_and_cli_create_main_journal_atomically(anon):
    res = anon.post(
        "/api/auth/signup",
        json={"email": "fresh@example.com", "password": "correct horse battery", "display_name": "Fresh"},
    )
    assert res.status_code == 202, res.text
    uid = user_id("fresh@example.com")
    with OwnerSession() as db:
        journals = db.scalars(select(models.Journal).where(models.Journal.user_id == uid)).all()
        assert len(journals) == 1
        assert (journals[0].name, journals[0].color, journals[0].is_main, journals[0].deleted) == (
            "Journal",
            "orange",
            True,
            False,
        )

    # Verify email and check via API
    token = sent("fresh@example.com")[0].token()
    assert anon.post("/api/auth/verify", json={"token": token}).status_code == 200
    assert isinstance(anon, TestClient)

    # CLI create-user also creates the main journal in the same transaction
    cli.create_user("cli-user@example.com", "CLI", "correct horse battery")
    cli_uid = user_id("cli-user@example.com")
    with OwnerSession() as db:
        cli_journals = db.scalars(select(models.Journal).where(models.Journal.user_id == cli_uid)).all()
        assert len(cli_journals) == 1
        assert (cli_journals[0].name, cli_journals[0].color, cli_journals[0].is_main) == ("Journal", "orange", True)


def test_journal_crud_ceiling_main_protection_and_validation(web):
    initial = web.get("/api/journals").json()
    assert len(initial) == 1
    main = initial[0]
    assert (main["name"], main["color"], main["is_main"]) == ("Journal", "orange", True)

    # Main journal can be renamed and recoloured, but never deleted or have is_main changed
    renamed = web.patch(f"/api/journals/{main['id']}", json={"name": "Daily Log", "color": "blue"})
    assert renamed.status_code == 200, renamed.text
    assert renamed.json()["name"] == "Daily Log" and renamed.json()["color"] == "blue"

    del_main = web.delete(f"/api/journals/{main['id']}")
    assert del_main.status_code == 422
    assert del_main.json()["detail"] == "The main journal can't be deleted."

    assert web.patch(f"/api/journals/{main['id']}", json={"is_main": False}).status_code == 422
    assert web.post("/api/journals", json={"name": "Second Main", "is_main": True}).status_code == 422

    # Validation: blank/too-long name, legacy/invalid colour
    assert web.post("/api/journals", json={"name": "   "}).status_code == 422
    assert web.post("/api/journals", json={"name": "x" * 41}).status_code == 422
    assert web.post("/api/journals", json={"name": "Legacy", "color": "sky"}).status_code == 422

    # Pro: up to 8 journals total (main + 7 secondary); the 9th is refused by the plan (403)
    created_ids = []
    for i in range(7):
        r = web.post("/api/journals", json={"name": f"Side {i}", "color": "green"})
        assert r.status_code == 201, r.text
        created_ids.append(r.json()["id"])

    ninth = web.post("/api/journals", json={"name": "Ninth", "color": "red"})
    assert ninth.status_code == 422
    assert ninth.json()["detail"] == "You can have up to 8 journals. Delete a journal to add a new one."

    # Detail endpoint returns entry_count
    detail = web.get(f"/api/journals/{created_ids[0]}")
    assert detail.status_code == 200
    assert detail.json()["entry_count"] == 0

    # Deleting one secondary journal frees a slot
    deleted = web.delete(f"/api/journals/{created_ids[-1]}")
    assert deleted.status_code == 200 and deleted.json() == {"deleted_entries": 0}
    assert web.post("/api/journals", json={"name": "Replacement", "color": "violet"}).status_code == 201


def test_deleting_journal_blanks_entries_and_syncs(web, phone):
    secret = "ZqxJournalSecret"
    work = web.post("/api/journals", json={"name": f"{secret} Work", "color": "aqua"}).json()
    e1 = web.post(
        "/api/journal",
        json={"journal_id": work["id"], "day": MON, "body": f"{secret} body 1", "tags": ["zqxtag"], "prompt_text": f"{secret} prompt"},
    ).json()
    e2 = web.post(
        "/api/journal",
        json={"journal_id": work["id"], "day": TUE, "body": f"{secret} body 2", "mood": "good"},
    ).json()
    main_entry = web.post("/api/journal", json={"day": MON, "body": "Main stays"}).json()

    assert web.get(f"/api/journals/{work['id']}").json()["entry_count"] == 2
    cursor = phone.post("/api/sync", json={"cursor": 0}).json()["cursor"]

    res = web.delete(f"/api/journals/{work['id']}")
    assert res.status_code == 200
    assert res.json() == {"deleted_entries": 2}

    # Full DB text scan finds zero leaked journal or entry text
    assert _find_secret(secret) == []

    # Main entry is untouched
    items = web.get("/api/journal").json()["items"]
    assert [x["id"] for x in items] == [main_entry["id"]]

    # Sync delivers both the blanked journal deletion and the 2 blanked entry deletions
    delta = phone.post("/api/sync", json={"cursor": cursor}).json()
    j_changes = {j["id"]: j for j in delta["changes"]["journals"]}
    e_changes = {e["id"]: e for e in delta["changes"]["journal_entries"]}
    assert j_changes[work["id"]]["deleted"] is True and j_changes[work["id"]]["name"] == ""
    assert set(e_changes) == {e1["id"], e2["id"]}
    assert all(e["deleted"] and e["body"] == "" and e["journal_id"] is None for e in e_changes.values())


def test_entry_journal_id_routing_moves_filters_and_mood_stats(web):
    main = web.get("/api/journals").json()[0]
    work = web.post("/api/journals", json={"name": "Work", "color": "blue"}).json()
    deleted_j = web.post("/api/journals", json={"name": "Gone", "color": "red"}).json()
    web.delete(f"/api/journals/{deleted_j['id']}")

    today = datetime.now(timezone.utc).date()
    d1 = (today - timedelta(days=2)).isoformat()
    d2 = (today - timedelta(days=1)).isoformat()
    d_today = today.isoformat()

    # Null/omitted journal_id lands in main journal
    e_main = web.post("/api/journal", json={"day": d1, "body": "In main", "mood": "great", "journal_id": None}).json()
    assert e_main["journal_id"] == main["id"]

    # Explicit live own journal
    e_work = web.post("/api/journal", json={"day": d2, "body": "In work", "mood": "low", "journal_id": work["id"]}).json()
    assert e_work["journal_id"] == work["id"]

    # Deleted or unknown journal_id -> 422
    for bad_jid in (deleted_j["id"], str(uuid.uuid4())):
        bad = web.post("/api/journal", json={"day": d1, "body": "Bad", "journal_id": bad_jid})
        assert bad.status_code == 422
        assert bad.json()["detail"] == "That journal was deleted."

    # Filter GET /api/journal by journal_id
    assert [x["id"] for x in web.get("/api/journal", params={"journal_id": main["id"]}).json()["items"]] == [e_main["id"]]
    assert [x["id"] for x in web.get("/api/journal", params={"journal_id": work["id"]}).json()["items"]] == [e_work["id"]]

    # Move entry from main -> work, and back via null
    moved = web.patch(f"/api/journal/{e_main['id']}", json={"journal_id": work["id"]})
    assert moved.status_code == 200 and moved.json()["journal_id"] == work["id"]
    assert web.get("/api/journal", params={"journal_id": main["id"]}).json()["items"] == []
    assert len(web.get("/api/journal", params={"journal_id": work["id"]}).json()["items"]) == 2

    moved_back = web.patch(f"/api/journal/{e_main['id']}", json={"journal_id": None})
    assert moved_back.status_code == 200 and moved_back.json()["journal_id"] == main["id"]

    # Mood stats: all journals together vs filtered by journal_id (no cache collision)
    all_mood = web.get("/api/stats/mood", params={"days": 7, "today": d_today}).json()
    main_mood = web.get("/api/stats/mood", params={"days": 7, "today": d_today, "journal_id": main["id"]}).json()
    work_mood = web.get("/api/stats/mood", params={"days": 7, "today": d_today, "journal_id": work["id"]}).json()
    assert all_mood["total_entries"] == 2
    assert main_mood["total_entries"] == 1 and main_mood["mood_counts"]["great"] == 1
    assert work_mood["total_entries"] == 1 and work_mood["mood_counts"]["low"] == 1


def test_migration_0017_backfills_main_journal_and_entries_and_downgrades():
    with devdb.temporary_database("mig0017") as target:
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

        alembic("upgrade", "0016")
        e1, e2, e_del = str(uuid.uuid4()), str(uuid.uuid4()), str(uuid.uuid4())
        with psycopg.connect(url.replace("postgresql+psycopg://", "postgresql://")) as conn:
            conn.execute(
                "INSERT INTO users (email, password_hash, display_name, created_at, rev) VALUES"
                " ('u1@example.com', 'x', 'U1', 0, 2),"
                " ('u2@example.com', 'x', 'U2', 0, 1)"
            )
            conn.execute(
                "INSERT INTO journal_entries (id, user_id, day, entry_at, body, updated_at, rev, deleted) VALUES"
                " (%s, 1, '2026-03-02', 1000, 'U1 live', 1000, 1, false),"
                " (%s, 1, '2026-03-03', 2000, '', 2000, 2, true),"
                " (%s, 2, '2026-03-02', 1000, 'U2 live', 1000, 1, false)",
                (e1, e_del, e2),
            )

        alembic("upgrade", "head")
        with psycopg.connect(url.replace("postgresql+psycopg://", "postgresql://")) as conn:
            journals = conn.execute(
                "SELECT user_id, id::text, name, color, is_main, rev FROM journals ORDER BY user_id"
            ).fetchall()
            assert len(journals) == 2
            assert [(r[0], r[2], r[3], r[4]) for r in journals] == [
                (1, "Journal", "orange", True),
                (2, "Journal", "orange", True),
            ]
            j_by_user = {r[0]: r[1] for r in journals}
            entries = dict(
                conn.execute("SELECT id::text, journal_id::text FROM journal_entries").fetchall()
            )
            assert entries[e1] == j_by_user[1]
            assert entries[e2] == j_by_user[2]
            assert entries[e_del] is None
            # User revs advanced for both the created main journal and backfilled live entries
            assert conn.execute("SELECT id, rev FROM users ORDER BY id").fetchall() == [(1, 4), (2, 3)]

        alembic("downgrade", "0016")
        alembic("upgrade", "head")
