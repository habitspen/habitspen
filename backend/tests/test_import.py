"""Tests for bulk import (POST /api/import) and backup format v2 export."""

import json
from pathlib import Path

from app.models import ACTIVITY_KINDS


SHARED_CASES = Path(__file__).resolve().parents[2] / "shared" / "import-cases"


def test_export_includes_backup_format_v2(web):
    resp = web.get("/api/export")
    assert resp.status_code == 200
    data = resp.json()
    assert data["format"] == "habits-pen-backup"
    assert data["version"] == 2


def test_import_merge_remaps_ids_and_records_activity(web):
    fixture = json.loads((SHARED_CASES / "habits-pen-v2.json").read_text(encoding="utf-8"))

    # Seed an existing routine & habit so merge keeps them alongside imported rows.
    web.post(
        "/api/habits",
        json={"name": "Existing", "kind": "check", "start_date": "2026-11-01"},
    )

    resp = web.post("/api/import", json={"mode": "merge", **fixture})
    assert resp.status_code == 200, resp.text
    body = resp.json()
    assert body["mode"] == "merge"
    assert body["imported"]["categories"] == 1
    assert body["imported"]["habits"] == 1
    assert body["imported"]["entries"] == 1
    assert body["imported"]["day_notes"] == 1
    assert body["imported"]["journal_entries"] == 1
    assert body["imported"]["journal_prompts"] == 1

    habits = web.get("/api/habits").json()
    names = {h["name"] for h in habits}
    assert names == {"Existing", "Read"}
    imported_habit = next(h for h in habits if h["name"] == "Read")
    # Fresh UUIDs are generated; the fixture UUID is never reused directly.
    assert imported_habit["id"] != fixture["habits"][0]["id"]
    assert imported_habit["category_id"] != fixture["categories"][0]["id"]

    # Activity feed records the import event.
    assert "import" in ACTIVITY_KINDS
    act = web.get("/api/auth/activity").json()["items"]
    assert any(item["kind"] == "import" and "merge" in item["title"] for item in act)


def test_import_replace_wipes_existing_and_preserves_main_journal(web):
    web.post("/api/habits", json={"name": "Old Habit", "kind": "check", "start_date": "2026-11-01"})
    fixture = json.loads((SHARED_CASES / "habits-pen-v2.json").read_text(encoding="utf-8"))

    resp = web.post("/api/import", json={"mode": "replace", **fixture})
    assert resp.status_code == 200, resp.text

    habits = web.get("/api/habits").json()
    assert [h["name"] for h in habits] == ["Read"]

    journals = web.get("/api/journals").json()
    assert sum(1 for j in journals if j["is_main"]) == 1


def test_import_rejects_over_ceiling_atomically(web):
    web.post("/api/habits", json={"name": "Keep Me", "kind": "check", "start_date": "2026-11-01"})
    too_many_routines = [
        {"id": f"00000000-0000-4000-8000-{i:012d}", "name": f"R{i}"}
        for i in range(129)
    ]
    resp = web.post("/api/import", json={"mode": "replace", "categories": too_many_routines})
    assert resp.status_code == 422
    # Existing data must remain completely untouched.
    assert [h["name"] for h in web.get("/api/habits").json()] == ["Keep Me"]
