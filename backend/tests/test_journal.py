"""Journal entries, custom reflection prompts, mood stats, and journal CSV export."""

import csv
import io
import json
import uuid
from datetime import date, datetime, timedelta, timezone
from pathlib import Path

import pytest

from app.models import JOURNAL_MOODS
from app.services import store

from .conftest import EMAIL, OwnerSession, user_id

MON = "2026-03-02"
TUE = "2026-03-03"
WED = "2026-03-04"


def test_shared_journal_prompts_fixture():
    path = Path(__file__).resolve().parents[2] / "shared" / "journal-prompts.json"
    prompts = json.loads(path.read_text(encoding="utf-8"))
    assert len(prompts) == 24
    ids = [p["id"] for p in prompts]
    assert len(ids) == len(set(ids))
    categories = {p["category"] for p in prompts}
    assert categories == {"gratitude", "energy", "friction", "habits", "focus", "wind_down"}
    for prompt in prompts:
        assert set(prompt) == {"id", "text", "category"}
        assert 1 <= len(prompt["text"].strip()) <= 300


def test_journal_entry_crud_filters_tags_and_pagination(web):
    cat = web.post("/api/categories", json={"name": "Morning"}).json()
    habit = web.post("/api/habits", json={"name": "Run", "kind": "check", "start_date": MON}).json()

    # Create 3 entries across days/timestamps, with tag normalization and prompt snapshot.
    e1 = web.post(
        "/api/journal",
        json={
            "day": MON,
            "entry_at": 1_772_440_000_000,
            "body": "Morning run felt steady.",
            "mood": "good",
            "tags": [" #Work ", "work", "Deep-Focus_1"],
            "habit_id": habit["id"],
            "prompt_text": "Which habit felt almost automatic today?",
        },
    )
    assert e1.status_code == 201, e1.text
    d1 = e1.json()
    assert d1["tags"] == ["work", "deep-focus_1"]
    assert d1["source_label"] == ""

    e2 = web.post(
        "/api/journal",
        json={
            "day": TUE,
            "entry_at": 1_772_520_000_000,
            "body": "Routine check-in with calm energy.",
            "mood": "great",
            "tags": ["#gratitude"],
            "category_id": cat["id"],
        },
    )
    assert e2.status_code == 201, e2.text
    d2 = e2.json()

    e3 = web.post(
        "/api/journal",
        json={
            "day": TUE,
            "entry_at": 1_772_560_000_000,
            "body": "Evening wind-down note.",
            "mood": "okay",
            "tags": ["rest", "work"],
        },
    )
    assert e3.status_code == 201, e3.text
    d3 = e3.json()

    # Newest-first ordering: (day DESC, entry_at DESC, id DESC) + distinct sorted tags.
    listed = web.get("/api/journal").json()
    assert [x["id"] for x in listed["items"]] == [d3["id"], d2["id"], d1["id"]]
    assert listed["total"] == 3 and listed["has_more"] is False
    assert listed["tags"] == ["deep-focus_1", "gratitude", "rest", "work"]

    # Pagination
    p1 = web.get("/api/journal", params={"offset": 0, "limit": 2}).json()
    assert [x["id"] for x in p1["items"]] == [d3["id"], d2["id"]]
    assert p1["total"] == 3 and p1["has_more"] is True
    p2 = web.get("/api/journal", params={"offset": 2, "limit": 2}).json()
    assert [x["id"] for x in p2["items"]] == [d1["id"]]
    assert p2["total"] == 3 and p2["has_more"] is False

    # Filters: q (body & prompt_text), mood, tag, habit_id, category_id, start/end
    assert [x["id"] for x in web.get("/api/journal", params={"q": "AUTOMATIC"}).json()["items"]] == [d1["id"]]
    assert [x["id"] for x in web.get("/api/journal", params={"q": "calm"}).json()["items"]] == [d2["id"]]
    assert [x["id"] for x in web.get("/api/journal", params={"mood": "great"}).json()["items"]] == [d2["id"]]
    assert [x["id"] for x in web.get("/api/journal", params={"tag": "#Work"}).json()["items"]] == [d3["id"], d1["id"]]
    assert [x["id"] for x in web.get("/api/journal", params={"habit_id": habit["id"]}).json()["items"]] == [d1["id"]]
    assert [x["id"] for x in web.get("/api/journal", params={"category_id": cat["id"]}).json()["items"]] == [d2["id"]]
    assert [x["id"] for x in web.get("/api/journal", params={"start": TUE, "end": TUE}).json()["items"]] == [
        d3["id"],
        d2["id"],
    ]

    # Patch & delete
    patched = web.patch(f"/api/journal/{d1['id']}", json={"body": "Updated run note.", "mood": None, "tags": []})
    assert patched.status_code == 200
    assert patched.json()["body"] == "Updated run note."
    assert patched.json()["mood"] is None and patched.json()["tags"] == []

    assert web.delete(f"/api/journal/{d1['id']}").status_code == 204
    after = web.get("/api/journal").json()
    assert [x["id"] for x in after["items"]] == [d3["id"], d2["id"]]
    assert after["tags"] == ["gratitude", "rest", "work"]


def test_journal_validation_boundaries(web):
    cat = web.post("/api/categories", json={"name": "Morning"}).json()
    habit = web.post("/api/habits", json={"name": "Run", "kind": "check", "start_date": MON}).json()
    future = (datetime.now(timezone.utc).date() + timedelta(days=5)).isoformat()

    # Empty / whitespace body
    for bad_body in ("", "   \n\t "):
        assert web.post("/api/journal", json={"day": MON, "body": bad_body}).status_code == 422

    # Mutually exclusive habit_id and category_id
    assert (
        web.post(
            "/api/journal",
            json={"day": MON, "body": "Both", "habit_id": habit["id"], "category_id": cat["id"]},
        ).status_code
        == 422
    )

    # Future date > latest_day()
    assert web.post("/api/journal", json={"day": future, "body": "Future"}).status_code == 422

    # Invalid mood
    assert web.post("/api/journal", json={"day": MON, "body": "Mood", "mood": "ecstatic"}).status_code == 422

    # >10 tags or invalid tag
    assert (
        web.post(
            "/api/journal",
            json={"day": MON, "body": "Too many tags", "tags": [f"t{i}" for i in range(11)]},
        ).status_code
        == 422
    )
    for bad_tag in ("", "#", "bad tag", "bad!tag", "-leading"):
        assert web.post("/api/journal", json={"day": MON, "body": "Bad tag", "tags": [bad_tag]}).status_code == 422

    # Valid entry, then invalid patch
    entry = web.post("/api/journal", json={"day": MON, "body": "Valid"}).json()
    assert web.patch(f"/api/journal/{entry['id']}", json={"body": "  "}).status_code == 422
    assert web.patch(f"/api/journal/{entry['id']}", json={"day": future}).status_code == 422
    assert (
        web.patch(
            f"/api/journal/{entry['id']}",
            json={"habit_id": habit["id"], "category_id": cat["id"]},
        ).status_code
        == 422
    )


def test_source_label_cannot_be_forged_or_stripped(web, phone):
    # User POST trying to pass source_label="Claude" is ignored -> ""
    created = web.post(
        "/api/journal",
        json={"day": MON, "body": "User entry", "source_label": "Claude"},
    )
    assert created.status_code == 201
    assert created.json()["source_label"] == ""

    # AI-added entry via forced_source_label="Claude"
    uid = user_id(EMAIL)
    ai_id = str(uuid.uuid4())
    with OwnerSession() as db:
        entry, accepted = store.apply_journal_entry(
            db,
            uid,
            {
                "id": ai_id,
                "day": MON,
                "entry_at": 1_772_440_000_000,
                "body": "Logged via MCP.",
                "updated_at": store.now_ms(),
            },
            only_new=True,
            forced_source_label="Claude",
        )
        assert accepted and entry.source_label == "Claude"
        db.commit()

    # User PATCH preserves source_label="Claude" even if client tries to overwrite it
    patched = web.patch(
        f"/api/journal/{ai_id}",
        json={"body": "User refined AI note.", "source_label": ""},
    )
    assert patched.status_code == 200
    assert patched.json()["body"] == "User refined AI note."
    assert patched.json()["source_label"] == "Claude"

    # Sync trying to forge or strip source_label also preserves server's source_label
    synced = phone.post(
        "/api/sync",
        json={
            "cursor": 0,
            "changes": {
                "journal_entries": [
                    {
                        "id": ai_id,
                        "day": MON,
                        "entry_at": 1_772_440_000_000,
                        "body": "Synced edit",
                        "source_label": "Forged",
                        "updated_at": store.now_ms() + 1000,
                    }
                ]
            },
        },
    )
    assert synced.status_code == 200 and synced.json()["rejected"] == []
    items = web.get("/api/journal").json()["items"]
    ai_row = next(x for x in items if x["id"] == ai_id)
    assert ai_row["body"] == "Synced edit" and ai_row["source_label"] == "Claude"


def test_deleting_habit_or_routine_detaches_journal_entries_without_deleting_them(web, phone):
    cat = web.post("/api/categories", json={"name": "Morning"}).json()
    habit = web.post("/api/habits", json={"name": "Run", "kind": "check", "start_date": MON}).json()
    e_habit = web.post("/api/journal", json={"day": MON, "body": "Habit note", "habit_id": habit["id"]}).json()
    e_cat = web.post("/api/journal", json={"day": MON, "body": "Routine note", "category_id": cat["id"]}).json()

    cursor = phone.post("/api/sync", json={"cursor": 0}).json()["cursor"]

    assert web.delete(f"/api/habits/{habit['id']}").status_code == 204
    assert web.delete(f"/api/categories/{cat['id']}").status_code == 204

    # Both journal entries remain intact with links cleared
    items = {x["id"]: x for x in web.get("/api/journal").json()["items"]}
    assert set(items) == {e_habit["id"], e_cat["id"]}
    assert items[e_habit["id"]]["habit_id"] is None and items[e_habit["id"]]["body"] == "Habit note"
    assert items[e_cat["id"]]["category_id"] is None and items[e_cat["id"]]["body"] == "Routine note"

    # Sync sees the detached links via bumped rev
    delta = phone.post("/api/sync", json={"cursor": cursor}).json()["changes"]["journal_entries"]
    by_id = {x["id"]: x for x in delta}
    assert by_id[e_habit["id"]]["habit_id"] is None
    assert by_id[e_cat["id"]]["category_id"] is None


def test_custom_prompts_crud(web):
    p1 = web.post("/api/journal/prompts", json={"text": "What gave you energy?"}).json()
    p2 = web.post("/api/journal/prompts", json={"text": "What slowed you down?"}).json()
    assert [p["text"] for p in web.get("/api/journal/prompts").json()] == [
        "What gave you energy?",
        "What slowed you down?",
    ]
    assert web.post("/api/journal/prompts", json={"text": "   "}).status_code == 422

    patched = web.patch(f"/api/journal/prompts/{p1['id']}", json={"text": "Updated prompt", "position": 5}).json()
    assert patched["text"] == "Updated prompt" and patched["position"] == 5
    assert [p["id"] for p in web.get("/api/journal/prompts").json()] == [p2["id"], p1["id"]]

    assert web.delete(f"/api/journal/prompts/{p2['id']}").status_code == 204
    assert [p["id"] for p in web.get("/api/journal/prompts").json()] == [p1["id"]]


def test_mood_stats_uses_latest_mood_per_completed_day_and_excludes_today(web):
    today = datetime.now(timezone.utc).date()
    d1 = (today - timedelta(days=2)).isoformat()  # score 100
    d2 = (today - timedelta(days=1)).isoformat()  # score 0
    d_today = today.isoformat()  # excluded from average_score

    habit = web.post("/api/habits", json={"name": "Read", "kind": "check", "start_date": d1}).json()
    assert web.put(f"/api/entries/{habit['id']}/{d1}", json={"value": 100}).status_code == 200
    assert web.put(f"/api/entries/{habit['id']}/{d2}", json={"value": 0}).status_code == 200
    assert web.put(f"/api/entries/{habit['id']}/{d_today}", json={"value": 100}).status_code == 200

    # d1 has two entries: earlier "low", later "great" -> latest is "great"
    web.post("/api/journal", json={"day": d1, "entry_at": 1_772_400_000_000, "body": "Slow start", "mood": "low"})
    web.post("/api/journal", json={"day": d1, "entry_at": 1_772_410_000_000, "body": "Strong finish", "mood": "great"})
    # d2 has one entry: "low"
    web.post("/api/journal", json={"day": d2, "entry_at": 1_772_500_000_000, "body": "Tired", "mood": "low"})
    # today has one entry: "great" (counted in mood_counts, excluded from average_score)
    web.post("/api/journal", json={"day": d_today, "entry_at": 1_772_600_000_000, "body": "Today", "mood": "great"})

    stats = web.get("/api/stats/mood", params={"days": 7, "today": d_today})
    assert stats.status_code == 200, stats.text
    data = stats.json()
    assert data["days"] == 7
    assert data["total_entries"] == 4
    assert data["mood_counts"] == {"great": 2, "good": 0, "okay": 0, "low": 2, "rough": 0}
    by_mood = {b["mood"]: b for b in data["by_mood"]}
    assert list(by_mood) == list(JOURNAL_MOODS)
    assert by_mood["great"] == {"mood": "great", "entry_count": 2, "days_count": 1, "average_score": 100.0}
    assert by_mood["low"] == {"mood": "low", "entry_count": 2, "days_count": 1, "average_score": 0.0}
    assert by_mood["okay"] == {"mood": "okay", "entry_count": 0, "days_count": 0, "average_score": None}

    # Invalid days bounds -> 422
    assert web.get("/api/stats/mood", params={"days": 6}).status_code == 422
    assert web.get("/api/stats/mood", params={"days": 366}).status_code == 422


def test_journal_csv_export_neutralizes_formulas(web):
    habit = web.post("/api/habits", json={"name": "=Habit", "kind": "check", "start_date": MON}).json()
    cat = web.post("/api/categories", json={"name": "+Routine"}).json()
    work_j = web.post("/api/journals", json={"name": "@Work", "color": "blue"}).json()

    samples = [
        (MON, 1_772_440_000_000, "=Title", "=1+1", habit["id"], None, "@prompt", None),
        (TUE, 1_772_520_000_000, "+Title", "+2", None, cat["id"], "-prompt", work_j["id"]),
        (WED, 1_772_600_000_000, "-Title\n=CMD()", "\t\r\n=CMD()", None, None, "Normal prompt", None),
    ]
    for day, ts, title, body, hid, cid, prompt, jid in samples:
        r = web.post(
            "/api/journal",
            json={
                "journal_id": jid,
                "day": day,
                "entry_at": ts,
                "title": title,
                "body": body,
                "mood": "good",
                "tags": ["work", "focus"],
                "habit_id": hid,
                "category_id": cid,
                "prompt_text": prompt,
            },
        )
        assert r.status_code == 201, r.text

    res = web.get("/api/export/journal.csv")
    assert res.status_code == 200
    rows = list(csv.reader(io.StringIO(res.text.lstrip("\ufeff"))))
    assert rows[0] == ["day", "journal", "entry_at", "mood", "tags", "linked_type", "linked_name", "prompt", "source", "title", "body"]
    assert len(rows) == 4
    # Newest first: WED, TUE, MON
    assert rows[1][0] == WED and rows[1][1] == "Journal" and rows[1][9] == "'-Title\n=CMD()" and rows[1][10] == "'\t\r\n=CMD()"
    assert rows[2][0] == TUE and rows[2][1] == "'@Work" and rows[2][5:8] == ["routine", "'+Routine", "'-prompt"] and rows[2][9:11] == ["'+Title", "'+2"]
    assert rows[3][0] == MON and rows[3][1] == "Journal" and rows[3][5:8] == ["habit", "'=Habit", "'@prompt"] and rows[3][9:11] == ["'=Title", "'=1+1"]
    assert rows[3][4] == "work;focus"


def test_journal_title_search_inline_tags_and_json_export(web):
    from app.schemas import extract_inline_tags

    # Pure helper: lowercase, dedup in order, capped at 10, ignores invalid/URL fragments
    assert extract_inline_tags("Walked #Morning #focus #morning #-bad #__ https://ex.com/a#sec C# #a_1") == [
        "morning",
        "focus",
        "a_1",
    ]
    assert extract_inline_tags(" ".join(f"#t{i}" for i in range(15))) == [f"t{i}" for i in range(10)]

    # Create with title (stripped) and omitted tags -> extracts inline #tags
    e1 = web.post(
        "/api/journal",
        json={"day": MON, "title": "  Morning Walk  ", "body": "Felt #Calm and #Energized today."},
    )
    assert e1.status_code == 201, e1.text
    d1 = e1.json()
    assert d1["title"] == "Morning Walk"
    assert d1["tags"] == ["calm", "energized"]

    # Explicit tags: null also extracts inline #tags; explicit tags: [] honours empty list
    e2 = web.post(
        "/api/journal",
        json={"day": TUE, "title": "Quiet Desk", "body": "Deep #Focus session.", "tags": None},
    ).json()
    assert e2["tags"] == ["focus"]
    e3 = web.post(
        "/api/journal",
        json={"day": WED, "title": "", "body": "Has #ignored inline tag.", "tags": []},
    ).json()
    assert e3["tags"] == []

    # Title validation: None, NUL byte, and >120 chars -> 422
    assert web.post("/api/journal", json={"day": MON, "title": None, "body": "x"}).status_code == 422
    assert web.post("/api/journal", json={"day": MON, "title": "bad\x00title", "body": "x"}).status_code == 422
    assert web.post("/api/journal", json={"day": MON, "title": "x" * 121, "body": "x"}).status_code == 422
    assert web.patch(f"/api/journal/{d1['id']}", json={"title": "x" * 121}).status_code == 422
    assert web.patch(f"/api/journal/{d1['id']}", json={"title": "bad\x00title"}).status_code == 422

    # Search q across title, body, prompt_text, and tags (case-insensitive)
    assert [x["id"] for x in web.get("/api/journal", params={"q": "morning walk"}).json()["items"]] == [d1["id"]]
    assert [x["id"] for x in web.get("/api/journal", params={"q": "#ENERGIZED"}).json()["items"]] == [d1["id"]]
    assert [x["id"] for x in web.get("/api/journal", params={"q": "focu"}).json()["items"]] == [e2["id"]]
    assert web.get("/api/journal", params={"q": "["}).json()["items"] == []

    # Patching only title preserves existing tags; patching body without tags re-extracts; clearing title with ""
    p_title = web.patch(f"/api/journal/{d1['id']}", json={"title": "Evening Walk"}).json()
    assert p_title["title"] == "Evening Walk" and p_title["tags"] == ["calm", "energized"]
    p_body = web.patch(f"/api/journal/{d1['id']}", json={"body": "Now #rested.", "title": ""}).json()
    assert p_body["title"] == "" and p_body["tags"] == ["rested"]
    p_explicit = web.patch(f"/api/journal/{d1['id']}", json={"body": "Has #ignored", "tags": ["custom"]}).json()
    assert p_explicit["tags"] == ["custom"]

    # JSON export includes title
    exported = web.get("/api/export").json()["journal_entries"]
    by_id = {x["id"]: x for x in exported}
    assert by_id[e2["id"]]["title"] == "Quiet Desk"
    assert by_id[d1["id"]]["title"] == ""
