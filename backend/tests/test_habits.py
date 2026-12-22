"""Habits, entries, scores and streaks through the REST API (what the web app uses).

Dates: 2026-03-02 is a Monday.
"""

import uuid

MON, TUE, WED, THU, FRI, SAT, SUN = (f"2026-03-0{d}" for d in range(2, 9))
NEXT_MON, NEXT_TUE = "2026-03-09", "2026-03-10"
MON_WED_FRI = 0b0010101


def make_habit(client, name="Read", kind="check", **extra):
    body = {"name": name, "kind": kind, "start_date": MON, **extra}
    response = client.post("/api/habits", json=body)
    assert response.status_code == 201, response.text
    return response.json()


def log(client, habit, day, value=100, **extra):
    response = client.put(f"/api/entries/{habit['id']}/{day}", json={"value": value, **extra})
    assert response.status_code == 200, response.text
    return response.json()


def stats_for(client, habit, today):
    all_stats = client.get("/api/stats/habits", params={"today": today}).json()
    return next(s for s in all_stats if s["habit_id"] == habit["id"])


# ---------------------------------------------------------------- CRUD


def test_create_list_update_delete_habit(web):
    habit = make_habit(web, weight=3, reminder_time="07:30", color="sky")
    assert habit["schedule"] == [{"start": MON, "weekdays": 127}]
    assert habit["weight"] == 3 and habit["reminder_time"] == "07:30"

    updated = web.patch(f"/api/habits/{habit['id']}", json={"name": "Read 20 pages", "reminder_time": None})
    assert updated.status_code == 200
    assert updated.json()["name"] == "Read 20 pages"
    assert updated.json()["reminder_time"] is None
    assert updated.json()["weight"] == 3  # untouched fields stay

    assert [h["name"] for h in web.get("/api/habits").json()] == ["Read 20 pages"]
    assert web.delete(f"/api/habits/{habit['id']}").status_code == 204
    assert web.get("/api/habits").json() == []
    assert web.patch(f"/api/habits/{habit['id']}", json={"name": "x"}).status_code == 404


def test_validation(web):
    bad = [
        {"name": "", "kind": "check", "start_date": MON},
        {"name": "x", "kind": "timer", "start_date": MON},
        {"name": "x", "kind": "check", "start_date": MON, "weight": 4},
        {"name": "x", "kind": "check", "start_date": MON, "weekdays": 0},
        {"name": "x", "kind": "check", "start_date": MON, "reminder_time": "25:00"},
        {"name": "x", "kind": "check"},
    ]
    for body in bad:
        assert web.post("/api/habits", json=body).status_code == 422, body
    habit = make_habit(web)
    assert web.patch(f"/api/habits/{habit['id']}", json={"name": None}).status_code == 422
    assert web.put(f"/api/entries/{habit['id']}/{MON}", json={"value": 50}).status_code == 422
    assert web.put(f"/api/entries/{habit['id']}/{MON}", json={"value": 101}).status_code == 422
    assert web.put(f"/api/entries/{habit['id']}/2999-01-01", json={"value": 100}).status_code == 422


def test_categories_and_orphaning(web):
    category = web.post("/api/categories", json={"name": "Health", "color": "red"}).json()
    habit = make_habit(web, category_id=category["id"])
    assert habit["category_id"] == category["id"]
    renamed = web.patch(f"/api/categories/{category['id']}", json={"name": "Body"}).json()
    assert renamed["name"] == "Body" and renamed["color"] == "red"

    assert web.delete(f"/api/categories/{category['id']}").status_code == 204
    assert web.get("/api/categories").json() == []
    assert web.get("/api/habits").json()[0]["category_id"] is None  # habit survives


def test_reorder(web):
    a, b, c = (make_habit(web, name=n) for n in "abc")
    assert web.post("/api/habits/reorder", json={"ids": [c["id"], a["id"], b["id"]]}).status_code == 204
    assert [h["name"] for h in web.get("/api/habits").json()] == ["c", "a", "b"]


# ---------------------------------------------------------------- day view and score


def test_day_score_is_weighted_by_importance(web):
    read = make_habit(web, "Read", "check", weight=3)
    study = make_habit(web, "Study", "percent", weight=1)
    sugar = make_habit(web, "No sugar", "avoid", weight=2)

    day = web.get(f"/api/days/{MON}").json()
    assert (day["score"], day["due"], day["done"], day["logged"]) == (0.0, 3, 0, 0)

    log(web, read, MON, 100)
    log(web, study, MON, 70, note="only two chapters")
    day = web.get(f"/api/days/{MON}").json()
    # (3*100 + 1*70 + 2*0) / 6: the avoid habit is not confirmed yet, so it earns nothing.
    assert (day["score"], day["due"], day["done"], day["logged"]) == (61.7, 3, 2, 2)
    assert day["items"][1]["entry"]["note"] == "only two chapters"

    log(web, sugar, MON, 100)
    assert web.get(f"/api/days/{MON}").json()["score"] == 95.0

    log(web, sugar, MON, 0)  # slipped
    day = web.get(f"/api/days/{MON}").json()
    assert (day["score"], day["done"], day["logged"]) == (61.7, 2, 3)


def test_complete_counts_only_full_completions(web):
    read = make_habit(web, "Read", "check")
    study = make_habit(web, "Study", "percent")
    sugar = make_habit(web, "No sugar", "avoid")

    log(web, read, MON, 100)
    log(web, study, MON, 60)  # a success for streaks, but not complete
    log(web, sugar, MON, 0)  # slipped
    day = web.get(f"/api/days/{MON}").json()
    assert (day["done"], day["complete"]) == (2, 1)

    log(web, study, MON, 100)
    log(web, sugar, MON, 100)
    assert web.get(f"/api/days/{MON}").json()["complete"] == 3
    point = web.get("/api/stats/scores", params={"start": MON, "end": MON}).json()[0]
    assert (point["done"], point["complete"]) == (3, 3)


def test_a_habits_history_newest_first(web, phone):
    read = make_habit(web, "Read", "check")
    other = make_habit(web, "Other", "check")
    log(web, read, MON, 100)
    log(web, read, WED, 100, note="good chapter")
    log(web, read, TUE, 0, note="kept for the note")
    log(web, other, MON, 100)
    web.delete(f"/api/entries/{read['id']}/{TUE}")

    history = web.get(f"/api/habits/{read['id']}/entries").json()
    assert [(e["day"], e["value"], e["note"]) for e in history] == [
        (WED, 100, "good chapter"),
        (MON, 100, ""),
    ]
    # The phone app's session may read it too; unknown habits are not found.
    assert phone.get(f"/api/habits/{read['id']}/entries").status_code == 200
    missing = "00000000-0000-4000-8000-000000000000"
    assert web.get(f"/api/habits/{missing}/entries").status_code == 404


def test_unchecking_removes_the_entry_and_notes_survive_value_edits(web):
    study = make_habit(web, "Study", "percent")
    log(web, study, MON, 40, note="tired")
    assert log(web, study, MON, 80)["note"] == "tired"  # note omitted -> kept
    assert web.delete(f"/api/entries/{study['id']}/{MON}").status_code == 204
    assert web.get(f"/api/days/{MON}").json()["items"][0]["entry"] is None
    assert log(web, study, MON, 10)["note"] == ""  # a fresh entry starts clean


def test_weekday_schedule_and_logging_on_an_off_day(web):
    gym = make_habit(web, "Gym", weekdays=MON_WED_FRI)
    assert web.get(f"/api/days/{MON}").json()["due"] == 1
    tuesday = web.get(f"/api/days/{TUE}").json()
    assert tuesday["due"] == 0 and tuesday["score"] is None

    log(web, gym, TUE, 100)  # went anyway
    tuesday = web.get(f"/api/days/{TUE}").json()
    assert (tuesday["due"], tuesday["score"]) == (1, 100.0)


def test_day_note(web):
    assert web.put(f"/api/days/{MON}/note", json={"note": "Felt great"}).status_code == 200
    assert web.get(f"/api/days/{MON}").json()["note"] == "Felt great"
    web.put(f"/api/days/{MON}/note", json={"note": "  "})
    assert web.get(f"/api/days/{MON}").json()["note"] == ""


def test_archiving_keeps_history(web):
    habit = make_habit(web)
    log(web, habit, MON)
    web.patch(f"/api/habits/{habit['id']}", json={"archived_on": WED})
    assert web.get(f"/api/days/{MON}").json()["score"] == 100.0
    assert web.get(f"/api/days/{TUE}").json()["due"] == 1  # missed day before archiving
    assert web.get(f"/api/days/{WED}").json()["due"] == 0
    web.patch(f"/api/habits/{habit['id']}", json={"archived_on": None})
    assert web.get(f"/api/days/{WED}").json()["due"] == 1


def test_changing_weekdays_does_not_rewrite_the_past(web):
    habit = make_habit(web)  # every day from Monday
    for day in (MON, TUE, WED, THU, FRI, SAT, SUN):
        log(web, habit, day)
    assert web.patch(f"/api/habits/{habit['id']}", json={"weekdays": 1}).status_code == 422
    changed = web.patch(
        f"/api/habits/{habit['id']}", json={"weekdays": 1, "effective_from": NEXT_MON}
    ).json()
    assert changed["schedule"] == [
        {"start": MON, "weekdays": 127},
        {"start": NEXT_MON, "weekdays": 1},
    ]
    scores = web.get("/api/stats/scores", params={"start": MON, "end": NEXT_TUE}).json()
    assert [p["due"] for p in scores] == [1, 1, 1, 1, 1, 1, 1, 1, 0]
    assert scores[-1]["score"] is None
    # On the new Monday the streak is intact while that day is still pending.
    assert stats_for(web, habit, NEXT_MON)["current_streak"] == 7
    # Once logged, the unscheduled rest of the week does not break it.
    log(web, habit, NEXT_MON)
    assert stats_for(web, habit, "2026-03-15")["current_streak"] == 8


# ---------------------------------------------------------------- streaks and rates


def test_streak_waits_for_today_then_breaks(web):
    habit = make_habit(web)
    for day in (MON, TUE, WED):
        log(web, habit, day)
    pending = stats_for(web, habit, THU)  # Thursday not logged yet
    assert (pending["current_streak"], pending["best_streak"]) == (3, 3)
    missed = stats_for(web, habit, FRI)  # Thursday was missed
    assert (missed["current_streak"], missed["best_streak"]) == (0, 3)
    log(web, habit, FRI)
    assert stats_for(web, habit, FRI)["current_streak"] == 1


def test_streak_skips_days_that_are_not_scheduled(web):
    gym = make_habit(web, "Gym", weekdays=MON_WED_FRI)
    for day in (MON, WED, FRI):
        log(web, gym, day)
    assert stats_for(web, gym, SUN)["current_streak"] == 3


def test_percent_streak_counts_any_progress(web):
    study = make_habit(web, "Study", "percent")
    log(web, study, MON, 5)
    log(web, study, TUE, 100)
    assert stats_for(web, study, TUE)["current_streak"] == 2
    log(web, study, WED, 0)
    assert stats_for(web, study, WED)["current_streak"] == 0


def test_avoid_habit_must_be_confirmed(web):
    sugar = make_habit(web, "No sugar", "avoid")
    log(web, sugar, MON, 100)
    log(web, sugar, WED, 100)  # Tuesday never confirmed
    stats = stats_for(web, sugar, WED)
    assert (stats["current_streak"], stats["best_streak"]) == (1, 1)


def test_completion_rate_and_average(web):
    study = make_habit(web, "Study", "percent")
    log(web, study, MON, 100)
    log(web, study, TUE, 50)
    # Wednesday missed, Thursday (today) still pending -> 2 of 3 due days.
    stats = stats_for(web, study, THU)
    assert stats["rate_7"] == stats["rate_30"] == stats["rate_90"] == 66.7
    assert stats["average_30"] == 50.0
    assert stats["total_done"] == 2


def test_scores_range_is_validated(web):
    assert web.get("/api/stats/scores", params={"start": TUE, "end": MON}).status_code == 422
    assert web.get("/api/stats/scores", params={"start": "2020-01-01", "end": MON}).status_code == 422


# ---------------------------------------------------------------- export


def test_export(web):
    r1 = web.post(
        "/api/categories",
        json={
            "name": "Morning",
            "color": "orange",
            "start_time": "06:30",
            "end_time": "08:00",
            "icon": "sunrise",
            "weekdays": 0b0011111,
            "sound": "sunrise",
            "vibration": "heartbeat",
        },
    ).json()
    r2 = web.post("/api/categories", json={"name": "Midday", "color": "aqua"}).json()
    habit = make_habit(web, "Read", icon="book", category_ids=[r1["id"], r2["id"]])
    log(web, habit, MON, note="chapter 3, part \"two\"")
    gone = make_habit(web, "Gone")
    log(web, gone, MON)
    web.delete(f"/api/habits/{gone['id']}")

    exported = web.get("/api/export")
    assert "attachment" in exported.headers["content-disposition"]
    data = exported.json()
    assert [h["name"] for h in data["habits"]] == ["Read"]
    assert data["habits"][0]["icon"] == "book"
    assert data["habits"][0]["category_ids"] == [r1["id"], r2["id"]]
    assert data["habits"][0]["category_id"] == r1["id"]
    cats_by_id = {c["id"]: c for c in data["categories"]}
    assert (
        cats_by_id[r1["id"]]["end_time"],
        cats_by_id[r1["id"]]["icon"],
        cats_by_id[r1["id"]]["weekdays"],
        cats_by_id[r1["id"]]["sound"],
        cats_by_id[r1["id"]]["vibration"],
    ) == ("08:00", "sunrise", 0b0011111, "sunrise", "heartbeat")
    assert (
        cats_by_id[r2["id"]]["end_time"],
        cats_by_id[r2["id"]]["icon"],
        cats_by_id[r2["id"]]["weekdays"],
        cats_by_id[r2["id"]]["sound"],
        cats_by_id[r2["id"]]["vibration"],
    ) == (None, "", 127, "chime", "pulse")
    assert "password_hash" not in exported.text

    csv_text = web.get("/api/export/entries.csv").text
    lines = csv_text.lstrip("﻿").strip().splitlines()
    assert lines[0] == "day,habit,kind,value,note,routines,weight,color,icon,tile_size,group"
    assert lines[1:] == [f'{MON},Read,check,100,"chapter 3, part ""two""",Morning;Midday,2,blue,book,compact,']


def test_rounding_matches_the_other_apps():
    """Halves round up, e.g. 65 of 80 days is 81.25% and shows as 81.3."""
    from app.services.scoring import day_score, one_decimal

    assert one_decimal(100 * 65, 80) == 81.3
    assert one_decimal(100 * 1, 8) == 12.5
    assert one_decimal(100 * 2, 3) == 66.7
    assert day_score([(1, 100), (1, 100), (1, 100), (1, 5)]) == 76.3  # 76.25


def test_habit_tile_size(web, phone):
    habit = make_habit(web, "Read", "percent")
    assert habit["tile_size"] == "compact"

    updated = web.patch(f"/api/habits/{habit['id']}", json={"tile_size": "wide"})
    assert updated.status_code == 200
    assert updated.json()["tile_size"] == "wide"

    assert web.patch(f"/api/habits/{habit['id']}", json={"tile_size": "huge"}).status_code == 422

    # An older phone syncing without tile_size leaves the server's value alone.
    pull = phone.post("/api/sync", json={"cursor": 0, "changes": {}}).json()
    synced = next(h for h in pull["changes"]["habits"] if h["id"] == habit["id"])
    assert synced["tile_size"] == "wide"
    push = phone.post(
        "/api/sync",
        json={
            "cursor": pull["cursor"],
            "changes": {
                "habits": [
                    {
                        "id": habit["id"],
                        "name": "Read 20 pages",
                        "updated_at": synced["updated_at"] + 1000,
                    }
                ]
            },
        },
    )
    assert push.status_code == 200 and not push.json()["rejected"]
    after = web.get("/api/habits").json()[0]
    assert after["name"] == "Read 20 pages" and after["tile_size"] == "wide"

    # Deleting resets tile_size to compact on the blank deletion marker.
    assert web.delete(f"/api/habits/{habit['id']}").status_code == 204
    deleted_pull = phone.post("/api/sync", json={"cursor": push.json()["cursor"], "changes": {}}).json()
    marker = next(h for h in deleted_pull["changes"]["habits"] if h["id"] == habit["id"])
    assert marker["deleted"] is True and marker["tile_size"] == "compact"


def test_icon_lists_match_shared_file():
    """The server accepts exactly the icons in shared/habit-icons.json, which
    the Android app and the web check their own copies against."""
    import json
    from pathlib import Path
    from typing import get_args

    from app.models import HABIT_ICONS, ROUTINE_ICONS
    from app.schemas import HabitIcon, RoutineIcon

    spec = json.loads((Path(__file__).resolve().parents[2] / "shared" / "habit-icons.json").read_text("utf-8"))
    habit = [i["name"] for g in spec["habit_groups"] for i in g["icons"]]
    routine = [i["name"] for i in spec["routine_icons"]]
    assert len(habit) == len(set(habit)) == 81
    assert len(routine) == len(set(routine)) == 20
    assert sorted(HABIT_ICONS) == sorted(habit)
    assert sorted(ROUTINE_ICONS) == sorted(routine)
    assert sorted(get_args(HabitIcon)) == sorted(["", *habit])
    assert sorted(get_args(RoutineIcon)) == sorted(["", *routine])


def test_habit_icons(web, phone):
    from app.models import HABIT_ICONS

    habit = make_habit(web, "Drink water")
    assert habit["icon"] == ""

    # Every icon in the allow-list (and empty string) is accepted.
    for icon in (*HABIT_ICONS, ""):
        res = web.patch(f"/api/habits/{habit['id']}", json={"icon": icon})
        assert res.status_code == 200 and res.json()["icon"] == icon, icon

    # Unknown icons and null are refused.
    for bad in ("sparkle", "RUN", "check", None):
        assert web.patch(f"/api/habits/{habit['id']}", json={"icon": bad}).status_code == 422, bad
        assert web.post(
            "/api/habits", json={"name": "X", "kind": "check", "start_date": MON, "icon": bad}
        ).status_code == 422, bad

    # Set an icon, then sync from an older phone omitting icon: server keeps it.
    water = web.patch(f"/api/habits/{habit['id']}", json={"icon": "water"}).json()
    pull = phone.post("/api/sync", json={"cursor": 0, "changes": {}}).json()
    synced = next(h for h in pull["changes"]["habits"] if h["id"] == habit["id"])
    assert synced["icon"] == "water"
    push = phone.post(
        "/api/sync",
        json={
            "cursor": pull["cursor"],
            "changes": {"habits": [{"id": habit["id"], "name": "Hydrate", "updated_at": water["updated_at"] + 1000}]},
        },
    )
    assert push.status_code == 200 and not push.json()["rejected"]
    assert web.get("/api/habits").json()[0]["icon"] == "water"

    # Deleting resets icon to '' on the blank deletion marker.
    assert web.delete(f"/api/habits/{habit['id']}").status_code == 204
    deleted_pull = phone.post("/api/sync", json={"cursor": push.json()["cursor"], "changes": {}}).json()
    marker = next(h for h in deleted_pull["changes"]["habits"] if h["id"] == habit["id"])
    assert marker["deleted"] is True and marker["icon"] == ""


def test_multi_routine_membership_and_deletion(web, phone):
    r1 = web.post("/api/categories", json={"name": "Morning", "color": "orange", "start_time": "06:30"}).json()
    r2 = web.post("/api/categories", json={"name": "Midday", "color": "aqua", "start_time": "13:00"}).json()
    r3 = web.post("/api/categories", json={"name": "Wind down", "color": "violet", "start_time": "22:30"}).json()

    # Create a habit in two routines (deduplicated, order kept, category_id = first).
    water = make_habit(web, "Drink water", icon="water", category_ids=[r1["id"], r2["id"], r1["id"]])
    assert water["category_ids"] == [r1["id"], r2["id"]]
    assert water["category_id"] == r1["id"]

    # Day view returns both category_ids and category_id.
    day_item = web.get(f"/api/days/{MON}").json()["items"][0]["habit"]
    assert day_item["category_ids"] == [r1["id"], r2["id"]]
    assert day_item["icon"] == "water"

    # Update membership from the habit side.
    updated = web.patch(f"/api/habits/{water['id']}", json={"category_ids": [r2["id"], r3["id"]]}).json()
    assert updated["category_ids"] == [r2["id"], r3["id"]]
    assert updated["category_id"] == r2["id"]

    # Update membership from the routine side (atomic habit_ids on PATCH and POST).
    run = make_habit(web, "Morning run", icon="run")
    res = web.patch(f"/api/categories/{r1['id']}", json={"habit_ids": [water["id"], run["id"]]})
    assert res.status_code == 200
    habits = {h["name"]: h for h in web.get("/api/habits").json()}
    assert habits["Drink water"]["category_ids"] == [r2["id"], r3["id"], r1["id"]]
    assert habits["Morning run"]["category_ids"] == [r1["id"]]
    assert habits["Morning run"]["category_id"] == r1["id"]

    # Creating a routine with habit_ids attaches those habits right away.
    r4 = web.post(
        "/api/categories",
        json={"name": "Stretch break", "color": "green", "habit_ids": [run["id"]]},
    ).json()
    habits = {h["name"]: h for h in web.get("/api/habits").json()}
    assert habits["Morning run"]["category_ids"] == [r1["id"], r4["id"]]

    # Removing a habit via routine PATCH keeps its other routines intact.
    assert web.patch(f"/api/categories/{r2['id']}", json={"habit_ids": []}).status_code == 200
    habits = {h["name"]: h for h in web.get("/api/habits").json()}
    assert habits["Drink water"]["category_ids"] == [r3["id"], r1["id"]]
    assert habits["Drink water"]["category_id"] == r3["id"]

    # Deleting a routine removes it from every habit (both first and secondary slots).
    cursor = phone.post("/api/sync", json={"cursor": 0, "changes": {}}).json()["cursor"]
    assert web.delete(f"/api/categories/{r1['id']}").status_code == 204
    habits = {h["name"]: h for h in web.get("/api/habits").json()}
    assert habits["Drink water"]["category_ids"] == [r3["id"]]
    assert habits["Drink water"]["category_id"] == r3["id"]
    assert habits["Morning run"]["category_ids"] == [r4["id"]]
    assert habits["Morning run"]["category_id"] == r4["id"]
    # Phone receives the updated habits with r1 removed.
    pull = phone.post("/api/sync", json={"cursor": cursor, "changes": {}}).json()
    pulled = {h["id"]: h for h in pull["changes"]["habits"]}
    assert pulled[water["id"]]["category_ids"] == [r3["id"]]
    assert pulled[run["id"]]["category_ids"] == [r4["id"]] and pulled[run["id"]]["category_id"] == r4["id"]

    # Deleting the last routine leaves category_ids=[] and category_id=None.
    assert web.delete(f"/api/categories/{r3['id']}").status_code == 204
    water_now = next(h for h in web.get("/api/habits").json() if h["id"] == water["id"])
    assert water_now["category_ids"] == [] and water_now["category_id"] is None

    # Deleting a habit blanks category_ids to [] on the deletion marker.
    assert web.delete(f"/api/habits/{run['id']}").status_code == 204
    marker = next(
        h
        for h in phone.post("/api/sync", json={"cursor": pull["cursor"], "changes": {}}).json()["changes"]["habits"]
        if h["id"] == run["id"]
    )
    assert marker["deleted"] is True and marker["category_ids"] == [] and marker["category_id"] is None


def test_routine_reminder_fields(web, phone):
    from app.models import ROUTINE_SOUNDS, ROUTINE_VIBRATIONS

    # Defaults match the owner's choice (every day, chime, pulse).
    routine = web.post("/api/categories", json={"name": "Morning", "color": "orange", "start_time": "06:30"}).json()
    assert (routine["weekdays"], routine["sound"], routine["vibration"]) == (127, "chime", "pulse")

    # Every sound, every vibration, and weekdays 0 (muted) .. 127 are accepted.
    for sound in ROUTINE_SOUNDS:
        res = web.patch(f"/api/categories/{routine['id']}", json={"sound": sound})
        assert res.status_code == 200 and res.json()["sound"] == sound, sound
    for vibration in ROUTINE_VIBRATIONS:
        res = web.patch(f"/api/categories/{routine['id']}", json={"vibration": vibration})
        assert res.status_code == 200 and res.json()["vibration"] == vibration, vibration
    for mask in (0, 1, 0b0011111, 0b1100000, 127):
        res = web.patch(f"/api/categories/{routine['id']}", json={"weekdays": mask})
        assert res.status_code == 200 and res.json()["weekdays"] == mask, mask

    # Invalid values and null are refused on REST and in sync.
    for bad in (
        {"weekdays": -1},
        {"weekdays": 128},
        {"weekdays": None},
        {"sound": "gong"},
        {"sound": None},
        {"vibration": "buzz"},
        {"vibration": None},
    ):
        assert web.patch(f"/api/categories/{routine['id']}", json=bad).status_code == 422, bad
        assert web.post("/api/categories", json={"name": "Bad", **bad}).status_code == 422, bad

    # Set custom values, then sync from an older phone omitting them: server keeps them.
    saved = web.patch(
        f"/api/categories/{routine['id']}",
        json={"weekdays": 0b0011111, "sound": "marimba", "vibration": "rapid"},
    ).json()
    pull = phone.post("/api/sync", json={"cursor": 0, "changes": {}}).json()
    synced = next(c for c in pull["changes"]["categories"] if c["id"] == routine["id"])
    assert (synced["weekdays"], synced["sound"], synced["vibration"]) == (0b0011111, "marimba", "rapid")

    push = phone.post(
        "/api/sync",
        json={
            "cursor": pull["cursor"],
            "changes": {
                "categories": [
                    {
                        "id": routine["id"],
                        "name": "Early morning",
                        "updated_at": saved["updated_at"] + 1000,
                    }
                ]
            },
        },
    )
    assert push.status_code == 200 and not push.json()["rejected"]
    after = web.get("/api/categories").json()[0]
    assert after["name"] == "Early morning"
    assert (after["weekdays"], after["sound"], after["vibration"]) == (0b0011111, "marimba", "rapid")

    # Sync also accepts updates to the three fields and rejects invalid values.
    bad_sync = phone.post(
        "/api/sync",
        json={
            "cursor": push.json()["cursor"],
            "changes": {
                "categories": [
                    {"id": routine["id"], "sound": "alarm", "updated_at": after["updated_at"] + 1000}
                ]
            },
        },
    ).json()
    assert [(r["table"], r["reason"]) for r in bad_sync["rejected"]] == [("categories", "invalid")]

    good_sync = phone.post(
        "/api/sync",
        json={
            "cursor": push.json()["cursor"],
            "changes": {
                "categories": [
                    {
                        "id": routine["id"],
                        "weekdays": 0,
                        "sound": "silent",
                        "vibration": "long_wave",
                        "updated_at": after["updated_at"] + 2000,
                    }
                ]
            },
        },
    ).json()
    assert good_sync["rejected"] == []
    updated = web.get("/api/categories").json()[0]
    assert (updated["weekdays"], updated["sound"], updated["vibration"]) == (0, "silent", "long_wave")

    # Deleting resets weekdays/sound/vibration back to defaults on the blank deletion marker.
    assert web.delete(f"/api/categories/{routine['id']}").status_code == 204
    deleted_pull = phone.post("/api/sync", json={"cursor": good_sync["cursor"], "changes": {}}).json()
    marker = next(c for c in deleted_pull["changes"]["categories"] if c["id"] == routine["id"])
    assert marker["deleted"] is True
    assert (marker["weekdays"], marker["sound"], marker["vibration"]) == (127, "chime", "pulse")


def test_schedule_compacts_past_60_weekday_edits(web):
    from datetime import date, timedelta

    start = date(2025, 1, 6)
    h = web.post("/api/habits", json={"name": "Gym", "kind": "check", "start_date": start.isoformat()}).json()
    # Apply 60 distinct-day weekday edits (61 segments total -> compacted to <= 60).
    for i in range(1, 61):
        eff = (start + timedelta(days=i)).isoformat()
        mask = 127 if i % 2 == 0 else 1
        res = web.patch(f"/api/habits/{h['id']}", json={"weekdays": mask, "effective_from": eff})
        assert res.status_code == 200, (i, res.text)
    updated = res.json()
    assert len(updated["schedule"]) <= 60
    # Historical due date at day 0 (2025-01-06) remains intact.
    assert web.get(f"/api/days/{start.isoformat()}").json()["due"] == 1


def _full_schedule(count=60):
    """``count`` weekly parts, Mondays then Tuesdays: none can go without changing a day."""
    from datetime import date, timedelta

    return [{"start": (date(2025, 1, 6) + timedelta(weeks=i)).isoformat(), "weekdays": 1 + i % 2} for i in range(count)]


def _habit_with_a_full_schedule(phone):
    from app.services.store import now_ms

    hid = str(uuid.uuid4())
    row = {"id": hid, "name": "Gym", "kind": "check", "start_date": "2025-01-06", "schedule": _full_schedule(),
           "updated_at": now_ms() - 1000}
    reply = phone.post("/api/sync", json={"cursor": 0, "changes": {"habits": [row]}})
    assert reply.status_code == 200 and reply.json()["rejected"] == [], reply.text
    return hid


def test_a_change_of_days_that_would_change_the_past_is_refused(web, phone):
    hid = _habit_with_a_full_schedule(phone)
    before = web.get("/api/habits").json()[0]
    first_week = [web.get(f"/api/days/2025-01-{day:02}").json()["due"] for day in range(6, 20)]

    refused = web.patch(f"/api/habits/{hid}", json={"name": "New", "weekdays": 127, "effective_from": "2026-03-10"})
    assert refused.status_code == 422
    assert refused.json()["detail"] == (
        "The days of Gym have changed too many times to change them again without changing your past."
        " Its days stay as they are.")
    assert web.get("/api/habits").json()[0] == before
    assert [web.get(f"/api/days/2025-01-{day:02}").json()["due"] for day in range(6, 20)] == first_week

    # Everything else can still be changed.
    renamed = web.patch(f"/api/habits/{hid}", json={"name": "New"})
    assert renamed.status_code == 200 and renamed.json()["schedule"] == before["schedule"]


def test_is_perfect_distinguishes_99_95_rounded_to_100_from_true_100(web, phone):
    from app.services.store import now_ms

    # Total weight = 200 (100 habits of weight 2).
    habits = [
        {
            "id": str(__import__("uuid").uuid4()),
            "name": f"H{i:03d}",
            "kind": "percent" if i == 99 else "check",
            "weight": 2,
            "schedule": [{"start": MON, "weekdays": 127}],
            "start_date": MON,
            "position": i,
            "updated_at": now_ms(),
        }
        for i in range(100)
    ]
    entries = [
        {"habit_id": h["id"], "day": MON, "value": 95 if i == 99 else 100, "updated_at": now_ms()}
        for i, h in enumerate(habits)
    ]
    sync_res = phone.post("/api/sync", json={"cursor": 0, "changes": {"habits": habits, "entries": entries}}).json()
    assert sync_res["rejected"] == []

    # 19990 / 200 = 99.95 -> rounds to 100.0, but NOT perfect!
    day = web.get(f"/api/days/{MON}").json()
    assert day["score"] == 100.0 and day["is_perfect"] is False
    [point] = web.get("/api/stats/scores", params={"start": MON, "end": MON}).json()
    assert point["score"] == 100.0 and point["is_perfect"] is False

    # Completing the last habit to 100 makes it truly perfect.
    log(web, habits[99], MON, 100)
    day = web.get(f"/api/days/{MON}").json()
    assert day["score"] == 100.0 and day["is_perfect"] is True
    [point] = web.get("/api/stats/scores", params={"start": MON, "end": MON}).json()
    assert point["score"] == 100.0 and point["is_perfect"] is True

    # Empty day (nothing due) is not perfect.
    empty_day = web.get("/api/days/2026-03-01").json()
    assert empty_day["score"] is None and empty_day["is_perfect"] is False


def test_tied_positions_sort_case_insensitively(web):
    c_z = web.post("/api/categories", json={"name": "Zebra"}).json()
    c_a = web.post("/api/categories", json={"name": "apple"}).json()
    web.patch(f"/api/categories/{c_z['id']}", json={"position": 0})
    web.patch(f"/api/categories/{c_a['id']}", json={"position": 0})
    assert [c["name"] for c in web.get("/api/categories").json()] == ["apple", "Zebra"]

    h_z = make_habit(web, "Zebra")
    h_a = make_habit(web, "apple")
    web.patch(f"/api/habits/{h_z['id']}", json={"position": 0})
    web.patch(f"/api/habits/{h_a['id']}", json={"position": 0})
    assert [h["name"] for h in web.get("/api/habits").json()] == ["apple", "Zebra"]
    assert [i["habit"]["name"] for i in web.get(f"/api/days/{MON}").json()["items"]] == ["apple", "Zebra"]
    exported = web.get("/api/export").json()
    assert [c["name"] for c in exported["categories"]] == ["apple", "Zebra"]
    assert [h["name"] for h in exported["habits"]] == ["apple", "Zebra"]


def test_routine_end_time_and_icon(web, phone):
    from app.models import ROUTINE_ICONS

    # Defaults on create
    routine = web.post("/api/categories", json={"name": "Evening", "start_time": "22:30"}).json()
    assert routine["end_time"] is None and routine["icon"] == ""

    # Valid end_time (same-day and overnight/midnight-crossing)
    overnight = web.patch(f"/api/categories/{routine['id']}", json={"end_time": "00:30", "icon": "moon"})
    assert overnight.status_code == 200
    assert overnight.json()["end_time"] == "00:30" and overnight.json()["icon"] == "moon"

    # All allowlisted icons + "" accepted
    for icon in (*ROUTINE_ICONS, ""):
        res = web.patch(f"/api/categories/{routine['id']}", json={"icon": icon})
        assert res.status_code == 200 and res.json()["icon"] == icon, icon

    # Invalid end_time and icon rejected with 422 on POST, PATCH, and invalid in sync
    for bad in (
        {"end_time": "24:00"},
        {"end_time": "7:00"},
        {"end_time": "abc"},
        {"icon": "star"},
        {"icon": "SUN"},
        {"icon": None},
    ):
        assert web.patch(f"/api/categories/{routine['id']}", json=bad).status_code == 422, bad
        assert web.post("/api/categories", json={"name": "Bad", **bad}).status_code == 422, bad
        bad_sync = phone.post(
            "/api/sync",
            json={
                "cursor": 0,
                "changes": {"categories": [{"id": routine["id"], **bad, "updated_at": routine["updated_at"] + 5000}]},
            },
        ).json()
        assert [(r["table"], r["reason"]) for r in bad_sync["rejected"]] == [("categories", "invalid")], bad

    # Untimed routine cannot hold an orphan end_time
    untimed = web.post("/api/categories", json={"name": "Untimed", "start_time": None, "end_time": "09:00"}).json()
    assert untimed["start_time"] is None and untimed["end_time"] is None

    # Clearing start_time clears end_time; clearing end_time alone keeps start_time
    web.patch(f"/api/categories/{routine['id']}", json={"start_time": "07:00", "end_time": "08:30", "icon": "sunrise"})
    cleared_end = web.patch(f"/api/categories/{routine['id']}", json={"end_time": None}).json()
    assert cleared_end["start_time"] == "07:00" and cleared_end["end_time"] is None
    web.patch(f"/api/categories/{routine['id']}", json={"end_time": "08:30"})
    cleared_start = web.patch(f"/api/categories/{routine['id']}", json={"start_time": None}).json()
    assert cleared_start["start_time"] is None and cleared_start["end_time"] is None

    # Restore values, then verify older phone omitting end_time/icon preserves them
    saved = web.patch(
        f"/api/categories/{routine['id']}",
        json={"start_time": "21:00", "end_time": "22:00", "icon": "clock"},
    ).json()
    pull = phone.post("/api/sync", json={"cursor": 0, "changes": {}}).json()
    push = phone.post(
        "/api/sync",
        json={
            "cursor": pull["cursor"],
            "changes": {"categories": [{"id": routine["id"], "name": "Night", "updated_at": saved["updated_at"] + 1000}]},
        },
    )
    assert push.status_code == 200 and not push.json()["rejected"]
    after = next(c for c in web.get("/api/categories").json() if c["id"] == routine["id"])
    assert after["name"] == "Night" and after["end_time"] == "22:00" and after["icon"] == "clock"

    # Deleting resets end_time=None and icon="" on the blank marker
    assert web.delete(f"/api/categories/{routine['id']}").status_code == 204
    deleted_pull = phone.post("/api/sync", json={"cursor": push.json()["cursor"], "changes": {}}).json()
    marker = next(c for c in deleted_pull["changes"]["categories"] if c["id"] == routine["id"])
    assert marker["deleted"] is True and marker["end_time"] is None and marker["icon"] == ""
