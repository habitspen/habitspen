"""Sync safety: one rule set for web and phone, bad rows refused one at a time,
missing fields kept, pages, restore detection and the app version check."""

import uuid
from datetime import datetime, timedelta, timezone

from fastapi.testclient import TestClient
from sqlalchemy import text

from app.services.store import now_ms

from .conftest import (
    EMAIL,
    PASSWORD,
    PHONE_APP,
    WEB_APP,
    OwnerSession,
    add_account,
    client_for,
    sent,
    user_id,
    without_id,
)

MON = "2026-03-02"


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


def reasons(result):
    return [(r["table"], r["index"], r["reason"]) for r in result["rejected"]]


# ---------------------------------------------------------------- one rule set


def test_a_day_in_2030_is_refused_by_sync_as_by_the_web(phone, web):
    habit = habit_row()
    result = sync(
        phone,
        habits=[habit],
        entries=[entry_row(habit, day="2030-01-01"), entry_row(habit)],
        day_notes=[{"day": "2030-01-01", "note": "later", "updated_at": now_ms()}],
    )
    assert reasons(result) == [("entries", 0, "future_day"), ("day_notes", 0, "future_day")]
    assert result["rejected"][0]["message"] == "That day is in the future"
    assert web.put(f"/api/entries/{habit['id']}/2030-01-01", json={"value": 100}).status_code == 422
    # The rest of the upload was saved.
    assert web.get(f"/api/days/{MON}").json()["logged"] == 1
    # Tomorrow (in some time zone it already is) is fine.
    tomorrow = (datetime.now(timezone.utc).date() + timedelta(days=1)).isoformat()
    assert reasons(sync(phone, entries=[entry_row(habit, day=tomorrow)])) == []


def test_values_per_kind_are_the_same_rule_everywhere(phone, web):
    check, percent = habit_row(), habit_row("Study", "percent")
    result = sync(phone, habits=[check, percent], entries=[entry_row(check, value=60), entry_row(percent, value=60)])
    assert reasons(result) == [("entries", 0, "invalid_value")]
    assert web.put(f"/api/entries/{check['id']}/{MON}", json={"value": 60}).status_code == 422
    values = {i["habit"]["name"]: i["entry"] for i in web.get(f"/api/days/{MON}").json()["items"]}
    assert values["Read"] is None and values["Study"]["value"] == 60


def test_a_habits_kind_never_changes(phone, web):
    habit = habit_row()
    sync(phone, habits=[habit])
    result = sync(phone, habits=[{**habit, "kind": "percent", "updated_at": now_ms()}])
    assert reasons(result) == [("habits", 0, "kind_changed")]
    # The device gets the server's version to put in place of its own.
    assert result["rejected"][0]["server"]["kind"] == "check"
    assert web.get("/api/habits").json()[0]["kind"] == "check"


def test_a_habit_is_only_filed_under_the_accounts_own_live_category(phone, web):
    category = web.post("/api/categories", json={"name": "Mind"}).json()
    # Another account can't use the category: its habit is kept, uncategorised.
    stranger = client_for(add_account("x@example.com", PASSWORD), browser=False)
    habit = habit_row(category_id=category["id"])
    assert reasons(sync(stranger, habits=[habit])) == []
    assert stranger.get("/api/habits").json()[0]["category_id"] is None
    # The web says so instead.
    assert stranger.get("/api/categories").json() == []


def test_one_bad_row_never_blocks_the_rest(phone, web):
    habit = habit_row()
    result = sync(
        phone,
        habits=[
            {**habit_row(), "name": "x" * 101},  # too long
            "not even an object",
            {**habit_row(), "position": 10**30},
            {**habit_row(), "updated_at": -(10**30)},
            habit,
        ],
        entries=[entry_row(habit), {"habit_id": habit["id"], "day": "9999-12-31", "value": 1, "updated_at": now_ms()}],
        categories=[{"id": "NOT-A-UUID", "name": "x", "updated_at": now_ms()}],
    )
    assert reasons(result) == [
        ("categories", 0, "invalid"),
        ("habits", 0, "invalid"),
        ("habits", 1, "invalid"),
        ("habits", 2, "invalid"),
        ("habits", 3, "invalid"),
        ("entries", 1, "invalid"),
    ]
    assert all(r["server"] is None for r in result["rejected"])
    assert [h["name"] for h in web.get("/api/habits").json()] == ["Read"]
    assert web.get(f"/api/days/{MON}").json()["logged"] == 1


def test_a_rejected_change_to_a_known_record_hands_back_the_servers_version(phone):
    habit = habit_row(weight=3)
    sync(phone, habits=[habit])
    result = sync(phone, habits=[{**habit, "weight": 9, "updated_at": now_ms()}])
    assert reasons(result) == [("habits", 0, "invalid")]
    assert result["rejected"][0]["server"]["weight"] == 3
    assert result["rejected"][0]["server"]["id"] == habit["id"]


def test_new_records_need_their_essential_fields(phone):
    result = sync(
        phone,
        habits=[{"id": str(uuid.uuid4()), "name": "No kind", "updated_at": now_ms()}],
        categories=[{"id": str(uuid.uuid4()), "updated_at": now_ms()}],
    )
    assert reasons(result) == [("categories", 0, "missing_fields"), ("habits", 0, "missing_fields")]
    assert result["rejected"][1]["message"] == "A new habit needs: kind, schedule, start_date"


def test_another_accounts_ids_are_simply_not_found(phone, web):
    habit = habit_row()
    sync(phone, habits=[habit], entries=[entry_row(habit)])
    stranger = client_for(add_account("x@example.com", PASSWORD), browser=False)
    result = sync(stranger, habits=[{**habit, "name": "Mine now", "updated_at": now_ms()}], entries=[entry_row(habit)])
    assert reasons(result) == [("habits", 0, "not_found"), ("entries", 0, "unknown_habit")]
    assert all(r["server"] is None for r in result["rejected"])
    assert web.get("/api/habits").json()[0]["name"] == "Read"


# ---------------------------------------------------------------- missing fields


def test_fields_an_older_app_leaves_out_keep_the_servers_values(phone, web):
    # Phones before 1.6.0 know nothing of start_time; before 2.0.0 know nothing of weekdays/sound/vibration.
    category = web.post(
        "/api/categories",
        json={
            "name": "Mind",
            "start_time": "05:20",
            "weekdays": 0b0011111,
            "sound": "sunrise",
            "vibration": "heartbeat",
        },
    ).json()
    assert (category["start_time"], category["weekdays"], category["sound"], category["vibration"]) == (
        "05:20",
        0b0011111,
        "sunrise",
        "heartbeat",
    )
    habit = web.post(
        "/api/habits",
        json={
            "name": "Read",
            "description": "20 pages",
            "kind": "check",
            "weight": 3,
            "reminder_time": "07:30",
            "color": "sky",
            "category_id": category["id"],
            "start_date": MON,
        },
    ).json()
    web.put(f"/api/entries/{habit['id']}/{MON}", json={"value": 100, "note": "on the bus"})
    web.put(f"/api/days/{MON}/note", json={"note": "Good day"})

    # An app that only knows the bare essentials renames the habit and edits the rest.
    result = sync(
        phone,
        categories=[{"id": category["id"], "name": "Mind and body", "updated_at": now_ms()}],
        habits=[{"id": habit["id"], "name": "Read more", "updated_at": now_ms()}],
        entries=[{"habit_id": habit["id"], "day": MON, "value": 0, "updated_at": now_ms()}],
        day_notes=[{"day": MON, "updated_at": now_ms()}],
    )
    assert result["rejected"] == []
    saved = web.get("/api/habits").json()[0]
    assert {k: saved[k] for k in ("name", "description", "weight", "reminder_time", "color", "category_id")} == {
        "name": "Read more",
        "description": "20 pages",
        "weight": 3,
        "reminder_time": "07:30",
        "color": "sky",
        "category_id": category["id"],
    }
    assert saved["schedule"] == habit["schedule"] and saved["kind"] == "check"
    assert web.get("/api/categories").json()[0] | {"updated_at": 0} == {
        **category,
        "name": "Mind and body",
        "updated_at": 0,
    }
    day = web.get(f"/api/days/{MON}").json()
    assert day["items"][0]["entry"]["note"] == "on the bus" and day["items"][0]["entry"]["value"] == 0
    assert day["note"] == "Good day"


def test_null_is_a_real_value_and_left_out_is_not(phone, web):
    habit = habit_row(reminder_time="07:30", archived_on="2026-04-01")
    sync(phone, habits=[habit])
    sync(phone, habits=[{"id": habit["id"], "reminder_time": None, "updated_at": now_ms()}])
    saved = web.get("/api/habits").json()[0]
    assert saved["reminder_time"] is None and saved["archived_on"] == "2026-04-01"


def test_a_collections_start_time_is_set_cleared_and_checked(phone, web):
    category = {"id": str(uuid.uuid4()), "name": "Fajr", "start_time": "05:20", "updated_at": now_ms() - 5000}
    assert sync(phone, categories=[category])["rejected"] == []
    assert web.get("/api/categories").json()[0]["start_time"] == "05:20"
    # Back down to a phone, as a field of the row.
    assert sync(phone)["changes"]["categories"][0]["start_time"] == "05:20"

    # The web changes it and clears it; leaving it out keeps it.
    path = f"/api/categories/{category['id']}"
    assert web.patch(path, json={"start_time": "05:35"}).json()["start_time"] == "05:35"
    assert web.patch(path, json={"name": "Fajr prayers"}).json()["start_time"] == "05:35"
    assert web.patch(path, json={"start_time": None}).json()["start_time"] is None

    # Only a real time of day, on the web and in sync alike.
    for bad in ("24:00", "5:20", "05:60", "noon", "05:20:00"):
        assert web.patch(path, json={"start_time": bad}).status_code == 422, bad
        result = sync(phone, categories=[{**category, "start_time": bad, "updated_at": now_ms()}])
        assert reasons(result) == [("categories", 0, "invalid")], bad
    assert web.post("/api/categories", json={"name": "Isha", "start_time": "7pm"}).status_code == 422

    # A new collection without one has none.
    assert web.post("/api/categories", json={"name": "Anytime"}).json()["start_time"] is None


def test_new_records_get_the_defaults(phone, web):
    habit = habit_row()
    sync(phone, habits=[habit], entries=[{"habit_id": habit["id"], "day": MON, "value": 100, "updated_at": now_ms()}])
    saved = web.get("/api/habits").json()[0]
    assert (
        saved["description"],
        saved["weight"],
        saved["color"],
        saved["icon"],
        saved["category_ids"],
        saved["reminder_time"],
        saved["position"],
    ) == (
        "",
        2,
        "blue",
        "",
        [],
        None,
        0,
    )
    assert web.get(f"/api/days/{MON}").json()["items"][0]["entry"]["note"] == ""


def test_older_phone_sync_preserves_and_updates_multi_routines(phone, web):
    r1 = web.post("/api/categories", json={"name": "Morning", "color": "orange"}).json()
    r2 = web.post("/api/categories", json={"name": "Midday", "color": "aqua"}).json()
    r3 = web.post("/api/categories", json={"name": "Evening", "color": "violet"}).json()

    habit = web.post(
        "/api/habits",
        json={
            "name": "Drink water",
            "kind": "check",
            "icon": "water",
            "category_ids": [r1["id"], r2["id"]],
            "start_date": MON,
        },
    ).json()
    assert habit["category_id"] == r1["id"] and habit["category_ids"] == [r1["id"], r2["id"]]

    # 1. Older phone edits name while sending its single category_id (unchanged) and omitting category_ids/icon.
    t1 = habit["updated_at"] + 1000
    res = sync(
        phone,
        habits=[{"id": habit["id"], "name": "Drink water 2L", "category_id": r1["id"], "updated_at": t1}],
    )
    assert res["rejected"] == []
    saved = web.get("/api/habits").json()[0]
    assert saved["name"] == "Drink water 2L"
    assert saved["icon"] == "water"
    assert saved["category_id"] == r1["id"] and saved["category_ids"] == [r1["id"], r2["id"]]

    # 2. Older phone moves the habit from r1 -> r3 (omitting category_ids): replaces r1 with r3, keeps r2.
    t2 = t1 + 1000
    res = sync(phone, habits=[{"id": habit["id"], "category_id": r3["id"], "updated_at": t2}])
    assert res["rejected"] == []
    saved = web.get("/api/habits").json()[0]
    assert saved["category_id"] == r3["id"] and saved["category_ids"] == [r3["id"], r2["id"]]

    # 3. Older phone clears category_id (None, omitting category_ids): removes r3 only, shifts primary to r2.
    cursor = res["cursor"]
    t3 = t2 + 1000
    res = sync(phone, cursor, habits=[{"id": habit["id"], "category_id": None, "updated_at": t3}])
    assert res["rejected"] == []
    saved = web.get("/api/habits").json()[0]
    assert saved["category_id"] == r2["id"] and saved["category_ids"] == [r2["id"]]
    # Phone receives the server's resolved category_id (r2) back in the same sync response.
    returned = next(h for h in res["changes"]["habits"] if h["id"] == habit["id"])
    assert returned["category_id"] == r2["id"] and returned["category_ids"] == [r2["id"]]

    # 4. Newer client syncs category_ids directly, stripping unknown/stranger routine ids and checking icon.
    stranger = client_for(add_account("other@example.com", PASSWORD), browser=False)
    foreign_cat = stranger.post("/api/categories", json={"name": "Theirs"}).json()
    t4 = t3 + 1000
    res = sync(
        phone,
        res["cursor"],
        habits=[
            {
                "id": habit["id"],
                "icon": "leaf",
                "category_ids": [r1["id"], foreign_cat["id"], r3["id"]],
                "updated_at": t4,
            }
        ],
    )
    assert res["rejected"] == []
    saved = web.get("/api/habits").json()[0]
    assert saved["icon"] == "leaf"
    assert saved["category_ids"] == [r1["id"], r3["id"]]
    assert saved["category_id"] == r1["id"]

    bad_icon = sync(phone, res["cursor"], habits=[{"id": habit["id"], "icon": "rocket", "updated_at": t4 + 1000}])
    assert reasons(bad_icon) == [("habits", 0, "invalid")]


# ---------------------------------------------------------------- pages and caps


def test_uploads_are_capped_per_request(phone):
    habit = habit_row()
    too_many = [entry_row(habit, day=f"2026-0{1 + i // 28}-{1 + i % 28:02d}") for i in range(501)]
    response = phone.post("/api/sync", json={"cursor": 0, "changes": {"habits": [habit], "entries": too_many[:500]}})
    assert response.status_code == 422
    assert "At most 500 rows" in response.text
    assert phone.post("/api/sync", json={"cursor": 0, "changes": {"entries": too_many}}).status_code == 422


def test_a_big_first_sync_comes_down_in_pages(phone):
    habit = habit_row()
    days = [(datetime(2023, 1, 1) + timedelta(days=i)).date().isoformat() for i in range(1400)]
    sync(phone, habits=[habit])
    for start in range(0, len(days), 500):
        assert sync(phone, entries=[entry_row(habit, day=d) for d in days[start : start + 500]])["rejected"] == []

    # A new phone starts from nothing.
    first = sync(phone)
    assert first["more"] is True
    assert len(first["changes"]["habits"]) + len(first["changes"]["entries"]) + len(first["changes"]["journals"]) == 1000
    # The reply was lost: asking again with the same cursor gives the same page.
    assert sync(phone)["cursor"] == first["cursor"]

    # Something changes between two pages: it still arrives.
    sync(phone, entries=[entry_row(habit, day=days[0], value=0, updated_at=now_ms())])
    second = sync(phone, first["cursor"])
    assert second["more"] is False
    received = first["changes"]["entries"] + second["changes"]["entries"]
    assert {e["day"] for e in received} == set(days)
    latest = {e["day"]: e for e in received}
    assert latest[days[0]]["value"] == 0
    assert len(first["changes"]["habits"] + second["changes"]["habits"]) == 1
    assert sync(phone, second["cursor"])["changes"]["entries"] == []


# ---------------------------------------------------------------- restore detection


def test_the_database_id_changes_when_it_is_restored(phone):
    before = sync(phone)["database"]
    assert sync(phone)["database"] == before
    # What deploy/postgres/habits-backup.sh does after restoring to an earlier time.
    with OwnerSession() as db:
        db.execute(text("UPDATE database_identity SET id = gen_random_uuid(), after_restore = 'discard'"))
        db.commit()
    after = sync(phone)["database"]
    assert after["id"] != before["id"] and after["after_restore"] == "discard"


# ---------------------------------------------------------------- app versions


def test_apps_older_than_the_minimum_are_told_to_update(_app):
    old_phone = {"X-Habits-Client": "android/3.9.9+18"}
    login = {"email": EMAIL, "password": PASSWORD, "platform": "android", "device_name": "Pixel"}

    for headers in (old_phone, {}):  # the app before the version check sends no header
        response = TestClient(_app, headers=headers).post("/api/auth/login", json=login)
        assert response.status_code == 426, response.text
        assert without_id(response.json()) == {
            "detail": "Update required. Install the latest version of Habits Pen to keep syncing.",
            "code": "app_outdated",
            "platform": "android",
            "min_version": "4.0.0",
        }

    token = TestClient(_app, headers=PHONE_APP).post("/api/auth/login", json=login).json()["token"]
    signed_in = {"Authorization": f"Bearer {token}"}
    for headers in (old_phone, {}):
        assert TestClient(_app, headers={**signed_in, **headers}).post("/api/sync", json={}).status_code == 426
    for version in ("4.0.0", "4.0.0+99", "4.1", "5.0.0"):
        client = TestClient(_app, headers={**signed_in, "X-Habits-Client": f"android/{version}"})
        assert client.post("/api/sync", json={}).status_code == 200, version


def test_the_web_is_checked_when_it_says_its_version(web):
    assert web.get("/api/auth/me").status_code == 200
    old_tab = web.get("/api/auth/me", headers={"X-Habits-Client": "web/1.0.0"})
    assert old_tab.status_code == 426
    assert old_tab.json()["detail"] == "Update required. Reload the page to get the latest version of Habits Pen."
    # Plain links (the export downloads) can't send the header and still work.
    del web.headers["X-Habits-Client"]
    assert web.get("/api/export").status_code == 200
    assert WEB_APP  # the version the fixtures send


def test_journal_sync_round_trip_conflicts_purged_and_unlink(phone, web):
    cat = web.post("/api/categories", json={"name": "Morning"}).json()
    habit = web.post("/api/habits", json={"name": "Run", "kind": "check", "start_date": MON}).json()
    p_id = str(uuid.uuid4())
    e_id = str(uuid.uuid4())
    t1 = now_ms() - 5000

    # Upload prompt + journal entry via sync
    res = sync(
        phone,
        journal_prompts=[{"id": p_id, "text": "Sync prompt", "position": 1, "updated_at": t1}],
        journal_entries=[
            {
                "id": e_id,
                "day": MON,
                "entry_at": t1,
                "body": "Synced journal",
                "mood": "good",
                "tags": ["#Focus"],
                "habit_id": habit["id"],
                "updated_at": t1,
            }
        ],
    )
    assert res["rejected"] == []
    assert [p["text"] for p in web.get("/api/journal/prompts").json()] == ["Sync prompt"]
    items = web.get("/api/journal").json()["items"]
    assert len(items) == 1 and items[0]["tags"] == ["focus"] and items[0]["habit_id"] == habit["id"]

    # Stale update via sync returns server's newer row in changes
    web.patch(f"/api/journal/{e_id}", json={"body": "Newer web edit"})
    stale = sync(
        phone,
        res["cursor"],
        journal_entries=[{"id": e_id, "day": MON, "entry_at": t1, "body": "Stale phone edit", "updated_at": t1}],
    )
    assert stale["rejected"] == []
    assert any(x["id"] == e_id and x["body"] == "Newer web edit" for x in stale["changes"]["journal_entries"])

    # Known purged/missing record is rejected with purged
    purged = sync(
        phone,
        stale["cursor"],
        journal_entries=[{"id": str(uuid.uuid4()), "day": MON, "entry_at": t1, "body": "Ghost", "updated_at": t1, "known": True}],
        journal_prompts=[{"id": str(uuid.uuid4()), "text": "Ghost", "updated_at": t1, "known": True}],
    )
    assert reasons(purged) == [("journal_prompts", 0, "purged"), ("journal_entries", 0, "purged")]

    # Synced habit deletion unlinks journal entry without deleting it
    e_cat_id = str(uuid.uuid4())
    sync(
        phone,
        journal_entries=[
            {"id": e_cat_id, "day": MON, "entry_at": t1, "body": "Cat note", "category_id": cat["id"], "updated_at": t1}
        ],
    )
    t2 = now_ms()
    del_res = sync(
        phone,
        purged["cursor"],
        habits=[{**habit, "deleted": True, "updated_at": t2}],
        categories=[{**cat, "deleted": True, "updated_at": t2}],
    )
    assert del_res["rejected"] == []
    after = {x["id"]: x for x in web.get("/api/journal").json()["items"]}
    assert after[e_id]["habit_id"] is None and after[e_id]["body"] == "Newer web edit"
    assert after[e_cat_id]["category_id"] is None and after[e_cat_id]["body"] == "Cat note"


def test_journals_sync_round_trip_offline_delete_conflict_and_old_client(phone, web):
    main = web.get("/api/journals").json()[0]
    j_id = str(uuid.uuid4())
    t1 = now_ms() - 5000

    # Round trip of journals via sync
    res = sync(
        phone,
        journals=[{"id": j_id, "name": "Work", "color": "blue", "position": 1, "updated_at": t1}],
    )
    assert res["rejected"] == []
    assert [j["name"] for j in web.get("/api/journals").json()] == ["Journal", "Work"]

    # Old client upload without journal_id lands in main journal
    old_e_id = str(uuid.uuid4())
    res = sync(
        phone,
        res["cursor"],
        journal_entries=[{"id": old_e_id, "day": MON, "entry_at": t1, "body": "Legacy client", "updated_at": t1}],
    )
    assert res["rejected"] == []
    assert next(x for x in web.get("/api/journal").json()["items"] if x["id"] == old_e_id)["journal_id"] == main["id"]

    # Editing a secondary-journal entry without sending journal_id preserves its journal_id
    work_e_id = str(uuid.uuid4())
    res = sync(
        phone,
        res["cursor"],
        journal_entries=[
            {"id": work_e_id, "journal_id": j_id, "day": MON, "entry_at": t1 + 1, "body": "In work", "updated_at": t1 + 1}
        ],
    )
    assert res["rejected"] == []
    res = sync(
        phone,
        res["cursor"],
        journal_entries=[{"id": work_e_id, "body": "Edited without journal_id", "updated_at": t1 + 2}],
    )
    assert res["rejected"] == []
    assert next(x for x in web.get("/api/journal").json()["items"] if x["id"] == work_e_id)["journal_id"] == j_id

    # Device A deletes journal J while Device B adds an entry to J offline
    cursor_b = res["cursor"]
    assert web.delete(f"/api/journals/{j_id}").status_code == 200
    t2 = now_ms() + 1000
    offline_e_id = str(uuid.uuid4())
    conflict = sync(
        phone,
        cursor_b,
        journal_entries=[
            {"id": offline_e_id, "journal_id": j_id, "day": MON, "entry_at": t2, "body": "Offline to deleted", "updated_at": t2}
        ],
    )
    assert reasons(conflict) == [("journal_entries", 0, "journal_deleted")]
    assert conflict["rejected"][0]["message"] == "That journal was deleted."
    assert conflict["rejected"][0]["server"] is None
    assert any(j["id"] == j_id and j["deleted"] is True for j in conflict["changes"]["journals"])


# ---------------------------------------------------------------- plans: guests and refused rows (app/plans.py)


def journal_entry_row(day=MON, **extra):
    return {"id": str(uuid.uuid4()), "day": day, "entry_at": now_ms(), "body": "Guest entry", "updated_at": now_ms(), **extra}


def live(table: str, extra: str = "") -> int:
    with OwnerSession() as db:
        return db.scalar(text(f"SELECT count(*) FROM {table} WHERE NOT deleted {extra}"))


def _signed_up_phone(anon, email: str, main_journal_id: str | None):
    body = {"email": email, "password": "correct horse battery", "display_name": "Guest"}
    if main_journal_id is not None:
        body["main_journal_id"] = main_journal_id
    assert anon.post("/api/auth/signup", json=body).status_code == 202
    assert anon.post("/api/auth/verify", json={"token": sent(email)[-1].token()}).status_code == 200
    return client_for(user_id(email), browser=False)


def _main_journals(email: str) -> list[tuple[str, bool]]:
    with OwnerSession() as db:
        return [
            (r[0], r[1])
            for r in db.execute(
                text("SELECT id::text, deleted FROM journals WHERE user_id = :u AND is_main ORDER BY deleted"),
                {"u": user_id(email)},
            )
        ]


def test_a_guest_signing_up_keeps_its_main_journal_and_uploads_like_any_phone(anon):
    """A guest moving to a brand-new account keeps its main journal and uploads cleanly."""
    main = str(uuid.uuid4())
    phone = _signed_up_phone(anon, "guest@example.com", main)
    assert _main_journals("guest@example.com") == [(main, False)]
    guest = {
        "categories": [{"id": str(uuid.uuid4()), "name": f"Guest routine {i}", "updated_at": now_ms()} for i in range(8)],
        "habits": [habit_row(f"Guest {i}") for i in range(30)],
        "journals": [{"id": main, "name": "My journal", "color": "blue", "is_main": True, "updated_at": now_ms()}],
        "journal_entries": [journal_entry_row(journal_id=main) for _ in range(5)],
    }
    reply = sync(phone, **guest)
    assert reply["rejected"] == []
    assert _main_journals("guest@example.com") == [(main, False)]
    assert live("journal_entries", f"AND journal_id = '{main}'") == 5


def test_a_main_journal_id_taken_by_anyone_is_never_taken_over(anon, web):
    theirs = web.get("/api/journals").json()[0]["id"]
    _signed_up_phone(anon, "second@example.com", theirs)
    [(mine, deleted)] = _main_journals("second@example.com")
    assert mine != theirs and not deleted
    assert _main_journals(EMAIL) == [(theirs, False)]


def test_signing_up_again_before_confirming_swaps_the_empty_main_journal(anon):
    first, second = str(uuid.uuid4()), str(uuid.uuid4())
    body = {"email": "twice@example.com", "password": "correct horse battery"}
    assert anon.post("/api/auth/signup", json={**body, "main_journal_id": first}).status_code == 202
    assert _main_journals("twice@example.com") == [(first, False)]
    # Again at once (the quiet path inside the email cooldown), from another phone.
    assert anon.post("/api/auth/signup", json={**body, "main_journal_id": second}).status_code == 202
    assert _main_journals("twice@example.com") == [(second, False), (first, True)]
    # The same phone again: nothing changes.
    assert anon.post("/api/auth/signup", json={**body, "main_journal_id": second}).status_code == 202
    assert _main_journals("twice@example.com") == [(second, False), (first, True)]
