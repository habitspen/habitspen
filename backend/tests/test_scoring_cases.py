"""The scoring rules' shared example cases (shared/scoring-cases.json).

The phone's and the web's copies of the rules are checked against the same
file by their own tests (tests/scoring_cases.py says which).
"""

import json
import random
import uuid
from datetime import date, timedelta

import pytest

from app.services.store import now_ms

from . import scoring_cases


def on_disk() -> dict:
    return json.loads(scoring_cases.FILE.read_text(encoding="utf-8"))


def test_the_shared_cases_are_the_servers_answers():
    """Fails when the rules or the cases change and the file wasn't written
    again: `.venv/Scripts/python -m tests.scoring_cases`. Then the phone's
    and the web's tests show whether their copies still agree."""
    assert on_disk() == scoring_cases.build()


def test_the_file_covers_every_part_of_the_rules():
    cases = on_disk()
    for part in ("one_decimal", "is_success", "scheduled", "change_weekdays", "long_schedules", "day_score", "days",
                 "streaks", "window_stats"):
        assert len(cases[part]) >= 5, part


def _due_days(schedule: list[dict], start: date, last: date) -> list[date]:
    plan = scoring_cases._plan(scoring_cases.habit(start.isoformat(), schedule))
    days = (start + timedelta(days=i) for i in range((last - start).days + 1))
    return [day for day in days if plan.scheduled(day)]


def _same_days(schedule: list[dict], start: date) -> bool | None:
    """Whether shortening keeps every due day, or None when it can't shorten."""
    short = scoring_cases.shortened(schedule, start)
    if short is None:
        return None
    assert len(short) <= 60
    last = max(date.fromisoformat(part["start"]) for part in schedule) + timedelta(days=14)
    return _due_days(short, start, last) == _due_days(schedule, start, last)


@pytest.mark.parametrize("case", on_disk()["long_schedules"], ids=lambda case: case["name"])
def test_shortening_a_long_schedule_changes_no_day(case):
    """The Kotlin app's rule (the owner's choice, 22 Dec 2026). Every day is
    compared, not only the ones the file names."""
    start = date.fromisoformat(case["habit"]["start_date"])
    assert _same_days(case["habit"]["schedule"], start) is (None if case["shortened"] is None else True)


def test_shortening_random_long_schedules_changes_no_day():
    pick = random.Random(20261222)
    shortened = 0
    for _ in range(150):
        start = day = date(2024, 1, 1) + timedelta(days=pick.randrange(60))
        schedule = []
        for _ in range(pick.randrange(61, 90)):
            schedule.append({"start": day.isoformat(), "weekdays": pick.choice([1, 2, 3, 31, 96, 127])})
            day += timedelta(days=pick.choice([1, 1, 2, 3, 7, 9]))
        same = _same_days(schedule, start)
        assert same is not False
        shortened += same is True
    assert shortened > 50


def test_a_schedule_never_keeps_two_parts_starting_on_one_day(phone):
    """The three copies would read such a schedule differently (the server
    the wider part, the phone and the web the one listed last), so it is never
    stored: the part listed last is kept (the owner's choice, prompt 10)."""
    mon, next_mon = "2026-03-02", "2026-03-09"
    habit_id = str(uuid.uuid4())
    sent = [{"start": next_mon, "weekdays": 1}, {"start": mon, "weekdays": 127}, {"start": mon, "weekdays": 1}]
    reply = phone.post("/api/sync", json={"cursor": 0, "changes": {"habits": [{
        "id": habit_id, "name": "Odd", "kind": "check", "start_date": mon, "schedule": sent,
        "updated_at": now_ms() - 1000}]}})
    assert reply.status_code == 200 and reply.json()["rejected"] == [], reply.text
    [stored] = [h for h in phone.get("/api/habits").json() if h["id"] == habit_id]
    assert stored["schedule"] == [{"start": mon, "weekdays": 1}, {"start": next_mon, "weekdays": 1}]
    # Due on Mondays only, as the phone and the web read what was sent.
    assert [item["habit"]["id"] for item in phone.get(f"/api/days/{mon}").json()["items"]] == [habit_id]
    assert phone.get("/api/days/2026-03-03").json()["items"] == []


@pytest.mark.parametrize("case", on_disk()["days"], ids=lambda case: case["name"])
def test_the_day_cases_through_the_api(phone, case):
    """The day view and the score range, from habits and entries sent the way
    a phone sends them: which habits count, and the day's totals."""
    ids = {spec["id"]: str(uuid.uuid4()) for spec in case["habits"]}
    stamp = now_ms() - 1000
    habits = [{"id": ids[spec["id"]], "name": spec["id"], "kind": spec["kind"], "weight": spec["weight"],
               "start_date": spec["start_date"], "archived_on": spec["archived_on"], "schedule": spec["schedule"],
               "position": n, "updated_at": stamp} for n, spec in enumerate(case["habits"])]
    entries = [{"habit_id": ids[name], "day": case["day"], "value": value, "updated_at": stamp}
               for name, value in case["values"].items()]
    reply = phone.post("/api/sync", json={"cursor": 0, "changes": {"habits": habits, "entries": entries}})
    assert reply.status_code == 200 and reply.json()["rejected"] == [], reply.text

    expected = case["expected"]
    view = phone.get(f"/api/days/{case['day']}").json()
    names = {value: key for key, value in ids.items()}
    assert [names[item["habit"]["id"]] for item in view["items"]] == expected["counted"]
    assert {key: view[key] for key in ("score", "due", "done", "complete", "logged")} == {
        key: expected[key] for key in ("score", "due", "done", "complete", "logged")}

    [point] = phone.get(f"/api/stats/scores?start={case['day']}&end={case['day']}").json()
    assert {key: point[key] for key in ("score", "due", "done", "complete")} == {
        key: expected[key] for key in ("score", "due", "done", "complete")}
