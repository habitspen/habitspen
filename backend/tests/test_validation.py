"""Every number, date and list has a range, so nonsense gets a clean 422, never a 500.

The first test repeats the five inputs that crashed the server in the review
("Backend review.md", item 4).
"""

import json
import uuid
from datetime import datetime, timedelta, timezone

from fastapi.testclient import TestClient

from app.services.store import now_ms

from .conftest import CSRF, WEB_APP

MON = "2026-03-02"


def habit(web):
    response = web.post("/api/habits", json={"name": "Read", "kind": "check", "start_date": MON})
    assert response.status_code == 201
    return response.json()


def test_the_reviews_five_crash_inputs_get_a_clean_422(web, phone):
    h = habit(web)
    replies = {
        "score range ending in 9999": web.get("/api/stats/scores", params={"start": "9999-12-01", "end": "9999-12-31"}),
        "today in 9999": web.get("/api/stats/habits", params={"today": "9999-12-31"}),
        "today in year 1": web.get("/api/stats/habits", params={"today": "0001-01-05"}),
        "position of 10^30": web.patch(f"/api/habits/{h['id']}", json={"position": 10**30}),
        "change time of -10^30 (whole upload)": phone.post(
            "/api/sync", json={"cursor": -(10**30), "changes": {}}
        ),
    }
    assert {name: r.status_code for name, r in replies.items()} == {name: 422 for name in replies}
    # Inside a sync upload such a row is refused on its own (the rest is saved).
    row = {**h, "updated_at": -(10**30)}
    synced = phone.post("/api/sync", json={"cursor": 0, "changes": {"habits": [row]}})
    assert synced.status_code == 200
    assert [r["reason"] for r in synced.json()["rejected"]] == ["invalid"]


def test_days_must_lie_between_2000_and_2100(web):
    h = habit(web)
    for day in ("1999-12-31", "2101-01-01", "0001-01-01", "9999-12-31"):
        assert web.get(f"/api/days/{day}").status_code == 422, day
        assert web.put(f"/api/entries/{h['id']}/{day}", json={"value": 100}).status_code == 422, day
        assert web.delete(f"/api/entries/{h['id']}/{day}").status_code == 422, day
        assert web.put(f"/api/days/{day}/note", json={"note": "x"}).status_code == 422, day
        assert web.post("/api/habits", json={"name": "x", "kind": "check", "start_date": day}).status_code == 422
        assert web.patch(f"/api/habits/{h['id']}", json={"archived_on": day}).status_code == 422
        assert (
            web.patch(f"/api/habits/{h['id']}", json={"weekdays": 1, "effective_from": day}).status_code == 422
        )
        assert web.get("/api/stats/scores", params={"start": day, "end": day}).status_code == 422
    assert web.get("/api/days/2000-01-01").status_code == 200
    assert web.get("/api/days/2100-12-31").status_code == 200


def test_stats_today_may_be_at_most_one_day_ahead(web):
    assert web.get("/api/stats/habits", params={"today": "2099-01-01"}).status_code == 422
    assert web.get("/api/stats/habits", params={"today": "2000-01-01"}).status_code == 200


def test_positions_and_lists_have_limits(web):
    h = habit(web)
    category = web.post("/api/categories", json={"name": "Mind"}).json()
    assert web.patch(f"/api/habits/{h['id']}", json={"position": -1}).status_code == 422
    assert web.patch(f"/api/habits/{h['id']}", json={"position": 100_001}).status_code == 422
    assert web.patch(f"/api/habits/{h['id']}", json={"position": 100_000}).status_code == 200
    assert web.patch(f"/api/categories/{category['id']}", json={"position": 10**12}).status_code == 422
    ids = [str(uuid.uuid4()) for _ in range(501)]
    assert web.post("/api/habits/reorder", json={"ids": ids}).status_code == 422


def test_sync_cursor_and_change_times_have_limits(phone):
    for cursor in (-1, 2**53, 10**30):
        assert phone.post("/api/sync", json={"cursor": cursor}).status_code == 422, cursor
    habit_row = {
        "id": str(uuid.uuid4()),
        "name": "Read",
        "kind": "check",
        "schedule": [{"start": MON, "weekdays": 127}],
        "start_date": MON,
    }
    year = 366 * 24 * 3600 * 1000
    rows = [
        {**habit_row, "id": str(uuid.uuid4()), "updated_at": 0},  # 1970
        {**habit_row, "id": str(uuid.uuid4()), "updated_at": now_ms() + year + 60_000},  # over a year ahead
        {**habit_row, "id": str(uuid.uuid4()), "updated_at": 10**30},
        {**habit_row, "id": str(uuid.uuid4()), "updated_at": now_ms()},  # fine
    ]
    result = phone.post("/api/sync", json={"cursor": 0, "changes": {"habits": rows}}).json()
    assert [(r["index"], r["reason"]) for r in result["rejected"]] == [(0, "invalid"), (1, "invalid"), (2, "invalid")]
    assert len(result["changes"]["habits"]) == 1


# Python's JSON reader accepts values that JSON can't carry back out: an unpaired
# surrogate, written as an escape such as \ud800 (it has no UTF-8 form), and NaN,
# Infinity or a number too big for a float (1e400 reads as Infinity). A refused
# request is answered with what was sent, so each of these once turned the 422
# into a 500 (prompt-logs/2026-11-18-problems-and-fixes.md, P1). Random-input
# testing never finds them: Hypothesis makes neither surrogates nor these numbers.
CANT_WRITE_BACK = {
    "an unpaired high surrogate": r'"a\ud800b"',
    "an unpaired low surrogate": r'"\udc00"',
    "NaN": "NaN",
    "Infinity": "Infinity",
    "-Infinity": "-Infinity",
    "1e400": "1e400",
}


def send_raw(client, method, path, body: str):
    """Send a JSON body exactly as written (httpx can't encode a lone surrogate)."""
    return client.request(method, path, content=body.encode(), headers={"content-type": "application/json"})


def test_values_json_cannot_send_back_get_a_clean_422(web, phone, _app):
    h = habit(web)
    category = web.post("/api/categories", json={"name": "Mind"}).json()
    j_entry = web.post("/api/journal", json={"day": MON, "body": "Initial"}).json()
    signed_out = TestClient(_app, headers={**CSRF, **WEB_APP})
    # ODD is replaced by each value above: every text and number field a route takes.
    targets = [
        (web, "POST", "/api/habits", '{"name": ODD, "kind": "check", "start_date": "2026-03-02"}'),
        (web, "POST", "/api/habits", '{"name": "Run", "description": ODD, "kind": "check", "start_date": "2026-03-02"}'),
        (web, "POST", "/api/habits", '{"name": "Run", "kind": "check", "start_date": "2026-03-02", "weight": ODD}'),
        (web, "POST", "/api/habits", "ODD"),
        (web, "PATCH", f"/api/habits/{h['id']}", '{"name": ODD}'),
        (web, "PATCH", f"/api/habits/{h['id']}", '{"position": ODD}'),
        (web, "POST", "/api/habits/reorder", '{"ids": [ODD]}'),
        (web, "POST", "/api/categories", '{"name": ODD}'),
        (web, "PATCH", f"/api/categories/{category['id']}", '{"name": ODD}'),
        (web, "POST", "/api/journal", '{"day": "2026-03-02", "title": ODD, "body": "x"}'),
        (web, "PATCH", f"/api/journal/{j_entry['id']}", '{"title": ODD}'),
        (web, "PUT", f"/api/entries/{h['id']}/2026-03-03", '{"value": 100, "note": ODD}'),
        (web, "PUT", f"/api/entries/{h['id']}/2026-03-03", '{"value": ODD}'),
        (web, "PUT", "/api/days/2026-03-03/note", '{"note": ODD}'),
        (web, "PATCH", "/api/auth/me", '{"display_name": ODD}'),
        (web, "POST", "/api/auth/password", '{"current_password": ODD, "new_password": "long enough"}'),
        (signed_out, "POST", "/api/auth/login", '{"email": ODD, "password": "x"}'),
        (signed_out, "POST", "/api/auth/login", '{"email": "me@example.com", "password": ODD}'),
        (phone, "POST", "/api/sync", '{"cursor": ODD}'),
        (phone, "POST", "/api/sync", '{"cursor": 0, "changes": {"habits": ODD}}'),
    ]
    for name, odd in CANT_WRITE_BACK.items():
        for client, method, path, template in targets:
            reply = send_raw(client, method, path, template.replace("ODD", odd))
            where = f"{name}: {method} {path} {template}"
            assert reply.status_code == 422, where
            assert reply.json()["detail"][0]["msg"], where  # what both apps show
    assert [x["name"] for x in web.get("/api/habits").json()] == ["Read"]
    assert [x["name"] for x in web.get("/api/categories").json()] == ["Mind"]
    # Ordinary text in such a reply goes out exactly as before, as UTF-8.
    too_long = web.post("/api/habits", json={"name": "ä" * 101, "kind": "check", "start_date": MON})
    assert too_long.status_code == 422
    assert "ä" * 101 in too_long.content.decode("utf-8")


def test_sync_refuses_such_rows_one_by_one_and_saves_the_rest(phone):
    def row(**fields):
        return {
            "id": str(uuid.uuid4()),
            "name": "Run",
            "kind": "check",
            "schedule": [{"start": MON, "weekdays": 127}],
            "start_date": MON,
            "updated_at": now_ms(),
            **fields,
        }

    rows = [json.dumps(row(**{field: "ODD"})).replace('"ODD"', odd)
            for field in ("name", "updated_at") for odd in CANT_WRITE_BACK.values()]
    good = row()
    rows.append(json.dumps(good))
    reply = send_raw(phone, "POST", "/api/sync", '{"cursor": 0, "changes": {"habits": [%s]}}' % ", ".join(rows))
    assert reply.status_code == 200
    result = reply.json()
    assert [(r["index"], r["reason"]) for r in result["rejected"]] == [(i, "invalid") for i in range(len(rows) - 1)]
    assert [x["id"] for x in result["changes"]["habits"]] == [good["id"]]


def test_color_allowlist_icons_and_vibration_validation(web, phone):
    from app.models import HABIT_ICONS, ROUTINE_VIBRATIONS

    cat = web.post("/api/categories", json={"name": "Morning", "vibration": "none"}).json()
    assert cat["vibration"] == "none"
    assert web.patch(f"/api/categories/{cat['id']}", json={"color": "foobar"}).status_code == 422
    assert web.post("/api/categories", json={"name": "Bad", "color": "foobar"}).status_code == 422

    h = habit(web)
    assert web.patch(f"/api/habits/{h['id']}", json={"color": "foobar"}).status_code == 422
    assert web.post("/api/habits", json={"name": "Bad", "kind": "check", "start_date": MON, "color": "foobar"}).status_code == 422

    for icon in HABIT_ICONS:
        r = web.patch(f"/api/habits/{h['id']}", json={"icon": icon})
        assert r.status_code == 200 and r.json()["icon"] == icon
    for vib in ROUTINE_VIBRATIONS:
        r = web.patch(f"/api/categories/{cat['id']}", json={"vibration": vib})
        assert r.status_code == 200 and r.json()["vibration"] == vib

    bad_sync = phone.post(
        "/api/sync",
        json={"cursor": 0, "changes": {"habits": [{**h, "color": "foobar", "updated_at": now_ms()}]}},
    ).json()
    assert [(r["table"], r["reason"]) for r in bad_sync["rejected"]] == [("habits", "invalid")]

    # Date and field integrity checks
    assert web.post("/api/habits", json={"name": "Future", "kind": "check", "start_date": "2099-01-01"}).status_code == 422
    assert web.patch(f"/api/habits/{h['id']}", json={"start_date": "2099-01-01"}).status_code == 422
    assert web.patch(f"/api/habits/{h['id']}", json={"weekdays": 1, "effective_from": "2099-01-01"}).status_code == 422
    assert web.patch(f"/api/habits/{h['id']}", json={"effective_from": MON}).status_code == 422
    assert web.patch(f"/api/habits/{h['id']}", json={"archived_on": "2026-03-01"}).status_code == 422
    assert web.patch(f"/api/habits/{h['id']}", json={"archived_on": MON}).status_code == 200
    assert web.patch(f"/api/habits/{h['id']}", json={"archived_on": None}).status_code == 200

    # Conflicting category_id and category_ids
    cat2 = web.post("/api/categories", json={"name": "Evening"}).json()
    assert (
        web.post(
            "/api/habits",
            json={"name": "Conflict", "kind": "check", "start_date": MON, "category_id": cat["id"], "category_ids": [cat2["id"]]},
        ).status_code
        == 422
    )
    assert (
        web.patch(f"/api/habits/{h['id']}", json={"category_id": cat["id"], "category_ids": [cat2["id"]]}).status_code
        == 422
    )

    # Reorder duplicate IDs -> 422; partial reorder re-indexes omitted habits deterministically
    h2 = web.post("/api/habits", json={"name": "Write", "kind": "check", "start_date": MON}).json()
    h3 = web.post("/api/habits", json={"name": "Walk", "kind": "check", "start_date": MON}).json()
    assert web.post("/api/habits/reorder", json={"ids": [h["id"], h["id"]]}).status_code == 422
    assert web.post("/api/habits/reorder", json={"ids": [h3["id"]]}).status_code == 204
    reordered = web.get("/api/habits").json()
    assert [x["id"] for x in reordered] == [h3["id"], h["id"], h2["id"]]
    assert [x["position"] for x in reordered] == [0, 1, 2]

    # Future end on GET /api/stats/scores does not synthesize rows past latest_day()
    # (the server's days are UTC days; this PC's own date can already be the next one)
    today = datetime.now(timezone.utc).date()
    latest = today + timedelta(days=1)
    scores = web.get(
        "/api/stats/scores",
        params={"start": today.isoformat(), "end": (today + timedelta(days=10)).isoformat()},
    ).json()
    assert len(scores) == 2
    assert [s["day"] for s in scores] == [today.isoformat(), latest.isoformat()]
