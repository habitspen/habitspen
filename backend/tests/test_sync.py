"""The offline sync protocol used by the mobile app."""

import uuid

from app.services.store import now_ms

MON, TUE = "2026-03-02", "2026-03-03"


def habit_row(name="Read", kind="check", **extra):
    return {
        "id": str(uuid.uuid4()),
        "name": name,
        "kind": kind,
        "schedule": [{"start": MON, "weekdays": 127}],
        "start_date": MON,
        "updated_at": now_ms() - 1000,
        **extra,
    }


def entry_row(habit, day=MON, value=100, **extra):
    return {"habit_id": habit["id"], "day": day, "value": value, "updated_at": now_ms() - 1000, **extra}


def sync(client, cursor=0, **changes):
    response = client.post("/api/sync", json={"cursor": cursor, "changes": changes})
    assert response.status_code == 200, response.text
    return response.json()


def test_first_sync_of_an_empty_account(phone):
    result = sync(phone)
    database = result.pop("database")
    journals = result["changes"].pop("journals")
    assert len(journals) == 1
    assert journals[0]["name"] == "Journal" and journals[0]["is_main"] is True
    assert result == {
        "cursor": 1,
        "more": False,
        "changes": {
            "categories": [],
            "groups": [],
            "habits": [],
            "entries": [],
            "day_notes": [],
            "journal_prompts": [],
            "journal_entries": [],
        },
        "rejected": [],
        "restart": None,
    }
    assert database["after_restore"] == "resend" and len(database["id"]) == 36


def test_offline_changes_reach_the_web_app(phone, web):
    category = {"id": str(uuid.uuid4()), "name": "Mind", "updated_at": now_ms() - 1000}
    habit = habit_row(category_id=category["id"])
    result = sync(
        phone,
        categories=[category],
        habits=[habit],
        entries=[entry_row(habit, note="on the bus")],
        day_notes=[{"day": MON, "note": "Good day", "updated_at": now_ms() - 1000}],
    )
    assert result["cursor"] == 5

    assert web.get("/api/habits").json()[0]["category_id"] == category["id"]
    day = web.get(f"/api/days/{MON}").json()
    assert day["score"] == 100.0 and day["note"] == "Good day"
    assert day["items"][0]["entry"]["note"] == "on the bus"


def test_pull_returns_only_what_changed_since_the_cursor(phone, web):
    habit = habit_row()
    cursor = sync(phone, habits=[habit])["cursor"]
    assert sync(phone, cursor)["changes"]["habits"] == []  # nothing new

    web.patch(f"/api/habits/{habit['id']}", json={"name": "Read more"})
    web.put(f"/api/entries/{habit['id']}/{MON}", json={"value": 100})
    result = sync(phone, cursor)
    assert [h["name"] for h in result["changes"]["habits"]] == ["Read more"]
    assert len(result["changes"]["entries"]) == 1
    assert result["cursor"] == cursor + 2


def test_newest_change_wins_and_the_loser_gets_the_winner_back(phone, web):
    habit = habit_row()
    cursor = sync(phone, habits=[habit])["cursor"]
    web.patch(f"/api/habits/{habit['id']}", json={"name": "Edited on web"})
    cursor = sync(phone, cursor)["cursor"]  # the phone has now seen the web edit

    # The phone then pushes an edit that is stamped older than the web edit.
    stale = {**habit, "name": "Old phone edit", "updated_at": habit["updated_at"] + 1}
    result = sync(phone, cursor, habits=[stale])
    assert web.get("/api/habits").json()[0]["name"] == "Edited on web"
    assert [h["name"] for h in result["changes"]["habits"]] == ["Edited on web"]
    assert result["cursor"] == cursor  # nothing was accepted

    newer = {**habit, "name": "New phone edit", "updated_at": now_ms() + 1000}
    sync(phone, cursor, habits=[newer])
    assert web.get("/api/habits").json()[0]["name"] == "New phone edit"


def test_resending_the_same_changes_is_harmless(phone):
    habit = habit_row()
    changes = {"habits": [habit], "entries": [entry_row(habit)]}
    first = sync(phone, **changes)
    again = sync(phone, **changes)  # e.g. the first reply was lost on a bad connection
    assert again["cursor"] == first["cursor"] == 3
    assert len(again["changes"]["habits"]) == len(again["changes"]["entries"]) == 1


def test_deletions_travel_both_ways(phone, web):
    habit = habit_row()
    entry = entry_row(habit)
    cursor = sync(phone, habits=[habit], entries=[entry])["cursor"]

    web.delete(f"/api/entries/{habit['id']}/{MON}")
    result = sync(phone, cursor)
    assert result["changes"]["entries"][0]["deleted"] is True

    deleted_habit = {**habit, "deleted": True, "updated_at": now_ms() + 1000}
    sync(phone, result["cursor"], habits=[deleted_habit])
    assert web.get("/api/habits").json() == []


def test_a_habit_left_in_a_deleted_category_reads_as_uncategorised(phone, web):
    category = {"id": str(uuid.uuid4()), "name": "Mind", "updated_at": now_ms() - 1000}
    habit = habit_row(category_id=category["id"])
    cursor = sync(phone, categories=[category], habits=[habit])["cursor"]
    # Another device deletes the category without knowing about this habit:
    # the server cleans dangling routine UUIDs from live habits and bumps rev.
    result = sync(phone, cursor, categories=[{**category, "deleted": True, "updated_at": now_ms()}])
    assert [(h["id"], h["category_id"], h["category_ids"]) for h in result["changes"]["habits"]] == [
        (habit["id"], None, [])
    ]
    assert web.get("/api/habits").json()[0]["category_id"] is None
    assert web.get(f"/api/days/{MON}").json()["items"][0]["habit"]["category_id"] is None
    exported = web.get("/api/export").json()
    assert exported["habits"][0]["category_id"] is None and exported["habits"][0]["category_ids"] == []


def test_duplicate_stale_rows_in_one_upload_return_at_most_once(phone, web):
    habit = habit_row()
    cursor = sync(phone, habits=[habit])["cursor"]
    web.patch(f"/api/habits/{habit['id']}", json={"name": "Server truth"})
    cursor = sync(phone, cursor)["cursor"]

    stale1 = {**habit, "name": "Stale 1", "updated_at": habit["updated_at"] + 1}
    stale2 = {**habit, "name": "Stale 2", "updated_at": habit["updated_at"] + 2}
    result = sync(phone, cursor, habits=[stale1, stale2])
    returned = [h for h in result["changes"]["habits"] if h["id"] == habit["id"]]
    assert len(returned) == 1 and returned[0]["name"] == "Server truth"


def test_deleting_a_habit_and_its_category_together_keeps_the_habit_deleted(phone, web):
    category = {"id": str(uuid.uuid4()), "name": "Mind", "updated_at": now_ms() - 1000}
    habit = habit_row(category_id=category["id"])
    cursor = sync(phone, categories=[category], habits=[habit])["cursor"]
    # Offline, the phone deletes the habit and then, a moment later, the category.
    moment = now_ms()
    result = sync(
        phone,
        cursor,
        habits=[{**habit, "deleted": True, "updated_at": moment}],
        categories=[{**category, "deleted": True, "updated_at": moment + 5}],
    )
    assert web.get("/api/habits").json() == []
    assert [h["deleted"] for h in result["changes"]["habits"]] == [True]


def test_bad_references_are_refused_or_dropped_not_fatal(phone, web):
    habit = habit_row(category_id=str(uuid.uuid4()))  # category that never existed
    ghost_entry = {"habit_id": str(uuid.uuid4()), "day": MON, "value": 100, "updated_at": now_ms()}
    result = sync(phone, habits=[habit], entries=[ghost_entry, entry_row(habit)])
    # The habit is kept, uncategorised; the entry of an unknown habit is refused.
    assert web.get("/api/habits").json()[0]["category_id"] is None
    assert web.get(f"/api/days/{MON}").json()["logged"] == 1
    assert [(r["table"], r["index"], r["reason"], r["server"]) for r in result["rejected"]] == [
        ("entries", 0, "unknown_habit", None)
    ]


def test_wild_clocks_are_reined_in(phone, web):
    habit = habit_row()
    far_future = now_ms() + 10 * 24 * 3600 * 1000  # phone clock 10 days ahead
    sync(phone, habits=[habit], entries=[entry_row(habit, value=0, updated_at=far_future)])
    assert web.get(f"/api/days/{MON}").json()["items"][0]["entry"]["value"] == 0
    # A normal edit from the web a moment later must still win.
    web.put(f"/api/entries/{habit['id']}/{MON}", json={"value": 100})
    assert web.get(f"/api/days/{MON}").json()["items"][0]["entry"]["value"] == 100


def test_sync_requires_login(anon):
    assert anon.post("/api/sync", json={"cursor": 0}).status_code == 401


def test_sync_preserves_omitted_ui_fields_and_clears_explicit_values(phone, web):
    cat = web.post(
        "/api/categories",
        json={"name": "Wind down", "start_time": "22:30", "end_time": "00:30", "icon": "moon"},
    ).json()
    entry = web.post(
        "/api/journal",
        json={"day": MON, "title": "Evening reflection", "body": "Quiet night", "tags": ["calm"]},
    ).json()

    # Older 3.0.0 client omits end_time, icon, title, tags -> server preserves all stored values
    t1 = max(cat["updated_at"], entry["updated_at"]) + 1000
    res = sync(
        phone,
        categories=[{"id": cat["id"], "name": "Wind down v2", "updated_at": t1}],
        journal_entries=[{"id": entry["id"], "body": "Quiet #updated night", "updated_at": t1}],
    )
    assert res["rejected"] == []
    cat_after = next(c for c in web.get("/api/categories").json() if c["id"] == cat["id"])
    assert (cat_after["name"], cat_after["start_time"], cat_after["end_time"], cat_after["icon"]) == (
        "Wind down v2",
        "22:30",
        "00:30",
        "moon",
    )
    entry_after = next(e for e in web.get("/api/journal").json()["items"] if e["id"] == entry["id"])
    assert (entry_after["title"], entry_after["body"], entry_after["tags"]) == (
        "Evening reflection",
        "Quiet #updated night",
        ["calm"],
    )

    # Explicit null / "" clears them
    t2 = t1 + 1000
    res2 = sync(
        phone,
        res["cursor"],
        categories=[{"id": cat["id"], "end_time": None, "icon": "", "updated_at": t2}],
        journal_entries=[{"id": entry["id"], "title": "", "tags": ["updated"], "updated_at": t2}],
    )
    assert res2["rejected"] == []
    cat_cleared = next(c for c in web.get("/api/categories").json() if c["id"] == cat["id"])
    assert (cat_cleared["start_time"], cat_cleared["end_time"], cat_cleared["icon"]) == ("22:30", None, "")
    entry_cleared = next(e for e in web.get("/api/journal").json()["items"] if e["id"] == entry["id"])
    assert (entry_cleared["title"], entry_cleared["tags"]) == ("", ["updated"])
