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


def test_names_are_measured_without_their_outer_spaces(web):
    """So the longest name fits with a space behind it, and a name of nothing
    but spaces is none."""
    habit_body = {"kind": "check", "start_date": MON}
    for route, body, longest in (
        ("habits", habit_body, 100), ("categories", {}, 60), ("groups", {}, 40), ("journals", {"color": "blue"}, 40),
    ):
        made = web.post(f"/api/{route}", json={**body, "name": f" {'x' * longest}  "})
        assert made.status_code == 201, (route, made.text)
        assert made.json()["name"] == "x" * longest
        for name in (" ", "\u00a0", "x" * (longest + 1)):
            assert web.post(f"/api/{route}", json={**body, "name": name}).status_code == 422, (route, name)
            assert web.patch(f"/api/{route}/{made.json()['id']}", json={"name": name}).status_code == 422, (route, name)


def test_positions_and_lists_have_limits(web):
    h = habit(web)
    category = web.post("/api/categories", json={"name": "Mind"}).json()
    assert web.patch(f"/api/habits/{h['id']}", json={"position": -1}).status_code == 422
    assert web.patch(f"/api/habits/{h['id']}", json={"position": 100_001}).status_code == 422
    assert web.patch(f"/api/habits/{h['id']}", json={"position": 100_000}).status_code == 200
    assert web.patch(f"/api/categories/{category['id']}", json={"position": 10**12}).status_code == 422
    ids = [str(uuid.uuid4()) for _ in range(1025)]  # one more than an account may have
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


def test_line_breaks_in_names_are_refused_everywhere(web, phone, anon):
    """Names and titles of every kind refuse ASCII and Unicode line breaks,
    while multi-line descriptions, notes and journal bodies keep allowing them."""
    import pytest
    from app import cli
    from .conftest import EMAIL, PASSWORD, PHONE_APP
    from .test_mcp_protocol import _create_pat, _rpc

    h = habit(web)
    cat = web.post("/api/categories", json={"name": "Morning"}).json()
    grp = web.post("/api/groups", json={"name": "Health"}).json()
    jrn = web.post("/api/journals", json={"name": "Work", "color": "blue"}).json()
    je = web.post("/api/journal", json={"day": MON, "title": "First", "body": "Body"}).json()
    pat, pat_id = _create_pat(web, "AI Key", {"can_write_habits": True, "can_write_journal": True})

    reg = anon.post("/api/oauth/register", json={"client_name": "Clean AI", "redirect_uris": ["https://ai.example/cb"]})
    assert reg.status_code == 201
    cid = reg.json()["client_id"]

    for bad in ("A\r\nB", "A\nB", "A\rB", "A\u2028B", "A\u2029B", "A\x85B", "A\n"):
        assert anon.post("/api/auth/signup", json={"email": "new@example.com", "password": "long password 1", "display_name": bad}).status_code == 422, repr(bad)
        assert web.patch("/api/auth/me", json={"display_name": bad}).status_code == 422, repr(bad)
        assert (
            anon.post(
                "/api/auth/login",
                json={"email": EMAIL, "password": PASSWORD, "platform": "android", "device_name": bad},
                headers=PHONE_APP,
            ).status_code
            == 422
        ), repr(bad)
        assert web.post("/api/habits", json={"name": bad, "kind": "check", "start_date": MON}).status_code == 422, repr(bad)
        assert web.patch(f"/api/habits/{h['id']}", json={"name": bad}).status_code == 422, repr(bad)
        assert web.post("/api/categories", json={"name": bad}).status_code == 422, repr(bad)
        assert web.patch(f"/api/categories/{cat['id']}", json={"name": bad}).status_code == 422, repr(bad)
        assert web.post("/api/groups", json={"name": bad}).status_code == 422, repr(bad)
        assert web.patch(f"/api/groups/{grp['id']}", json={"name": bad}).status_code == 422, repr(bad)
        assert web.post("/api/journals", json={"name": bad, "color": "blue"}).status_code == 422, repr(bad)
        assert web.patch(f"/api/journals/{jrn['id']}", json={"name": bad}).status_code == 422, repr(bad)
        assert web.post("/api/journal", json={"day": MON, "title": bad, "body": "Body"}).status_code == 422, repr(bad)
        assert web.patch(f"/api/journal/{je['id']}", json={"title": bad}).status_code == 422, repr(bad)
        assert web.post("/api/mcp/keys", json={"name": bad}).status_code == 422, repr(bad)
        assert web.patch(f"/api/mcp/connections/{pat_id}", json={"name": bad}).status_code == 422, repr(bad)
        assert anon.post("/api/oauth/register", json={"client_name": bad, "redirect_uris": ["https://ai.example/cb"]}).status_code == 422, repr(bad)
        assert (
            web.post(
                "/api/oauth/authorize",
                json={
                    "client_id": cid,
                    "redirect_uri": "https://ai.example/cb",
                    "code_challenge": "a" * 43,
                    "connection_name": bad,
                },
            ).status_code
            == 422
        ), repr(bad)

    # MCP tool calls also reject line breaks in names and titles.
    for tool, args in (
        ("create_habits", {"habits": [{"name": "Bad\nHabit", "kind": "check", "start_date": MON}]}),
        ("update_habits", {"habits": [{"habit_id": h["id"], "name": "Bad\nHabit"}]}),
        ("create_routines", {"routines": [{"name": "Bad\nRoutine"}]}),
        ("update_routines", {"routines": [{"routine_id": cat["id"], "name": "Bad\nRoutine"}]}),
        ("add_journal_entries", {"entries": [{"title": "Bad\nTitle", "body": "Body", "day": MON}]}),
    ):
        reply = _rpc(anon, pat, "tools/call", {"name": tool, "arguments": args})
        assert reply.status_code == 200 and reply.json()["result"]["isError"] is True, tool

    with pytest.raises(SystemExit, match="single line"):
        cli.create_user("cli-nl@example.com", "Line 1\nLine 2", "a long password 1")

    # Multi-line fields still allow line breaks.
    assert web.patch(f"/api/habits/{h['id']}", json={"description": "Line 1\nLine 2"}).status_code == 200
    assert web.put(f"/api/entries/{h['id']}/{MON}", json={"value": 100, "note": "Line 1\nLine 2"}).status_code == 200
    assert web.put(f"/api/days/{MON}/note", json={"note": "Line 1\nLine 2"}).status_code == 200
    assert web.post("/api/journal", json={"day": MON, "title": "Single line", "body": "Line 1\n\nLine 2"}).status_code == 201


def test_already_stored_names_with_line_breaks_keep_working(web, phone, anon):
    """Names already stored before the single-line rule keep working for reads,
    edits to other fields, older-app full-row syncs, deletions, and emails."""
    from sqlalchemy import update
    from app import emails, models
    from .conftest import EMAIL, OwnerSession, sent, user_id
    from .test_mcp_protocol import _create_pat

    h = habit(web)
    cat = web.post("/api/categories", json={"name": "Morning"}).json()
    grp = web.post("/api/groups", json={"name": "Health"}).json()
    jrn = web.post("/api/journals", json={"name": "Work", "color": "blue"}).json()
    je = web.post("/api/journal", json={"day": MON, "title": "Old title", "body": "Body"}).json()
    _, pat_id = _create_pat(web, "AI Key", {"can_read_journal": False})
    uid = user_id(EMAIL)

    # Plant pre-existing multi-line names directly in PostgreSQL as if stored before this rule.
    with OwnerSession() as db:
        db.execute(update(models.User).where(models.User.id == uid).values(display_name="Alice,\r\n\r\nForged line"))
        db.execute(update(models.Habit).where(models.Habit.id == h["id"]).values(name="Morning\nRun"))
        db.execute(update(models.Category).where(models.Category.id == cat["id"]).values(name="AM\nRoutine"))
        db.execute(update(models.Group).where(models.Group.id == grp["id"]).values(name="Body\nGroup"))
        db.execute(update(models.Journal).where(models.Journal.id == jrn["id"]).values(name="Work\nLog"))
        db.execute(
            update(models.JournalEntry)
            .where(models.JournalEntry.id == je["id"])
            .values(title="-Old\nTitle", source_label="Old\nAI")
        )
        db.execute(update(models.McpConnection).where(models.McpConnection.id == pat_id).values(name="Old\nAI"))
        db.commit()

    # Reads, exports, and editing other fields via REST all keep working.
    assert web.get("/api/auth/me").json()["display_name"] == "Alice,\r\n\r\nForged line"
    assert web.patch("/api/auth/me", json={"sign_in_emails": True}).status_code == 200
    assert web.patch(f"/api/habits/{h['id']}", json={"color": "green"}).status_code == 200
    assert web.post("/api/habits/reorder", json={"ids": [h["id"]]}).status_code == 204
    assert web.post("/api/groups/move", json={"habit_ids": [h["id"]], "group_id": grp["id"]}).status_code == 204
    assert web.patch(f"/api/categories/{cat['id']}", json={"color": "red"}).status_code == 200
    assert web.patch(f"/api/groups/{grp['id']}", json={"position": 2}).status_code == 200
    assert web.patch(f"/api/journals/{jrn['id']}", json={"color": "green"}).status_code == 200
    # The web journal composer sends the unchanged title alongside body edits.
    assert web.patch(f"/api/journal/{je['id']}", json={"title": "-Old\nTitle", "body": "Edited body"}).status_code == 200
    assert web.patch(f"/api/mcp/connections/{pat_id}", json={"can_read_journal": True}).status_code == 200
    assert web.get("/api/export").status_code == 200
    assert web.get("/api/export/journal.csv").status_code == 200

    # Emails flatten any already-stored line breaks onto one line so no extra paragraphs appear.
    assert anon.post("/api/auth/password/forgot", json={"email": EMAIL}).status_code == 202
    first_line = sent(EMAIL)[-1].text.splitlines()[0]
    assert first_line == "Hi Alice, Forged line,"
    sign_in_mail = emails.new_sign_in(EMAIL, "Alice\r\nForged", "Pixel\r\nFake", "1.2.3.4", now_ms(), "tok")
    assert "Pixel Fake" in sign_in_mail.text and "Pixel\nFake" not in sign_in_mail.text

    # An older app syncing full rows (including unchanged stored names) after editing other fields succeeds.
    ts = now_ms() + 20_000
    synced = phone.post(
        "/api/sync",
        json={
            "cursor": 0,
            "changes": {
                "categories": [{"id": cat["id"], "name": "AM\nRoutine", "color": "blue", "updated_at": ts}],
                "groups": [{"id": grp["id"], "name": "Body\nGroup", "position": 3, "updated_at": ts}],
                "habits": [
                    {
                        "id": h["id"],
                        "name": "Morning\nRun",
                        "kind": "check",
                        "color": "orange",
                        "schedule": [{"start": MON, "weekdays": 127}],
                        "start_date": MON,
                        "updated_at": ts,
                    }
                ],
                "journals": [{"id": jrn["id"], "name": "Work\nLog", "color": "violet", "updated_at": ts}],
                "journal_entries": [
                    {
                        "id": je["id"],
                        "journal_id": jrn["id"],
                        "day": MON,
                        "entry_at": ts,
                        "title": "-Old\nTitle",
                        "body": "Synced body",
                        "updated_at": ts,
                    }
                ],
            },
        },
    )
    assert synced.status_code == 200, synced.text
    assert synced.json()["rejected"] == []
    assert web.get("/api/habits").json()[0]["color"] == "orange"

    # Renaming an already-stored multi-line name to a different multi-line name is refused,
    # while cleaning it to a single-line name succeeds.
    assert web.patch(f"/api/habits/{h['id']}", json={"name": "Different\nBreak"}).status_code == 422
    assert web.patch(f"/api/habits/{h['id']}", json={"name": "Morning Run"}).status_code == 200
    assert web.patch(f"/api/habits/{h['id']}", json={"name": "Morning\nRun"}).status_code == 422


def test_sync_puts_names_with_line_breaks_on_one_line(web, phone):
    """A phone removes a new row the server refuses, and a habit's log with it
    (SyncRules.kt), so a line break pasted into a name there never refuses the
    row: the name is saved on one line, and the phone gets it back that way."""
    h = habit(web)
    cat = web.post("/api/categories", json={"name": "Morning"}).json()
    ts = now_ms() + 10_000
    ids = {name: str(uuid.uuid4()) for name in ("category", "group", "habit", "journal", "entry")}
    reply = phone.post(
        "/api/sync",
        json={
            "cursor": 0,
            "changes": {
                "categories": [
                    {"id": ids["category"], "name": "New\r\nRoutine", "updated_at": ts},
                    {"id": cat["id"], "name": "Renamed\u2028Routine", "updated_at": ts},
                ],
                "groups": [{"id": ids["group"], "name": "New\nGroup", "updated_at": ts}],
                "habits": [
                    {"id": ids["habit"], "name": "New \n\n Habit\n", "description": "Line 1\nLine 2", "kind": "check",
                     "schedule": [{"start": MON, "weekdays": 127}], "start_date": MON, "updated_at": ts},
                    {"id": h["id"], "name": "Renamed\nHabit", "updated_at": ts},
                ],
                "entries": [{"habit_id": ids["habit"], "day": MON, "value": 100, "note": "Line 1\nLine 2", "updated_at": ts}],
                "journals": [{"id": ids["journal"], "name": "New\nJournal", "color": "blue", "updated_at": ts}],
                "journal_entries": [
                    {"id": ids["entry"], "journal_id": ids["journal"], "day": MON, "entry_at": ts,
                     "title": "New\nTitle", "body": "Line 1\nLine 2", "updated_at": ts}
                ],
            },
        },
    )
    assert reply.status_code == 200, reply.text
    synced = reply.json()
    assert synced["rejected"] == []
    changes = synced["changes"]
    names = {row["id"]: row["name"] for table in ("categories", "groups", "habits", "journals") for row in changes[table]}
    assert names[ids["category"]] == "New Routine" and names[cat["id"]] == "Renamed Routine"
    assert names[ids["group"]] == "New Group" and names[ids["journal"]] == "New Journal"
    assert names[ids["habit"]] == "New Habit" and names[h["id"]] == "Renamed Habit"
    # Text of several lines stays as it was typed, and nothing logged is lost.
    assert next(r for r in changes["habits"] if r["id"] == ids["habit"])["description"] == "Line 1\nLine 2"
    assert [r["note"] for r in changes["entries"] if r["habit_id"] == ids["habit"]] == ["Line 1\nLine 2"]
    entry = next(r for r in changes["journal_entries"] if r["id"] == ids["entry"])
    assert entry["title"] == "New Title" and entry["body"] == "Line 1\nLine 2"

    # Nothing but line breaks is still no name.
    empty = phone.post(
        "/api/sync",
        json={"cursor": 0, "changes": {"categories": [{"id": str(uuid.uuid4()), "name": "\n\n", "updated_at": ts}]}},
    ).json()
    assert [r["reason"] for r in empty["rejected"]] == ["invalid"]


def test_an_export_with_old_line_breaks_in_names_can_be_imported(web):
    """A file saved before names had to be one line, or from another app, is
    imported whole: its names are put on one line instead of refusing the file."""
    from sqlalchemy import update
    from app import models
    from .conftest import OwnerSession

    h = habit(web)
    cat = web.post("/api/categories", json={"name": "Morning"}).json()
    jrn = web.post("/api/journals", json={"name": "Work", "color": "blue"}).json()
    je = web.post("/api/journal", json={"day": MON, "title": "Old title", "body": "Line 1\nLine 2", "journal_id": jrn["id"]}).json()
    main = next(j for j in web.get("/api/journals").json() if j["is_main"])
    with OwnerSession() as db:
        db.execute(update(models.Habit).where(models.Habit.id == h["id"]).values(name="Morning\nRun"))
        db.execute(update(models.Category).where(models.Category.id == cat["id"]).values(name="AM\r\nRoutine"))
        db.execute(update(models.Journal).where(models.Journal.id == jrn["id"]).values(name="Work\nLog"))
        db.execute(update(models.Journal).where(models.Journal.id == main["id"]).values(name="My\nJournal"))
        db.execute(update(models.JournalEntry).where(models.JournalEntry.id == je["id"]).values(title="Old\nTitle"))
        db.commit()

    backup = web.get("/api/export").json()
    for mode in ("merge", "replace"):
        reply = web.post("/api/import", json={**backup, "mode": mode})
        assert reply.status_code == 200, f"{mode}: {reply.text}"
    assert [r["name"] for r in web.get("/api/habits").json()] == ["Morning Run"]
    assert [r["name"] for r in web.get("/api/categories").json()] == ["AM Routine"]
    assert {r["name"] for r in web.get("/api/journals").json()} == {"My Journal", "Work Log"}
    entries = web.get("/api/export").json()["journal_entries"]
    assert [(r["title"], r["body"]) for r in entries] == [("Old Title", "Line 1\nLine 2")]
