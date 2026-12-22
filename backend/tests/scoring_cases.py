"""Example cases for the scoring rules, shared by their three copies.

    cd backend
    .venv/Scripts/python -m tests.scoring_cases

writes ../shared/scoring-cases.json. The inputs are below; every expected
answer is worked out by the server's own rules (app/services/scoring.py), so
the file records what the server does today. Three test suites read it:

  backend   tests/test_scoring_cases.py: the file matches these rules (it fails
            until the file is written again after a change), and the day cases
            through the API;
  phone     frontends/mobile/test/scoring_cases_test.dart: lib/core/scoring.dart
            and the day screen's counts (Repository.dayView);
  web       frontends/browser/src/lib/scoring-cases.test.ts: src/lib/habits.ts
            (the web has no streaks or rates of its own: it shows the server's).

Never edit the JSON by hand. A case the three copies disagree on is a question
for the owner, not something to settle by changing one copy.

Days are "YYYY-MM-DD". 2026-03-02 is a Monday. A schedule's weekdays is a bit
mask, bit 0 = Monday: 127 every day, 31 Monday to Friday, 21 Monday, Wednesday
and Friday, 96 the weekend, 1 Mondays, 64 Sundays.
"""

import json
from datetime import date, timedelta
from pathlib import Path
from types import SimpleNamespace

from app.services import scoring

FILE = Path(__file__).resolve().parents[2] / "shared" / "scoring-cases.json"

MON, TUE, WED, THU, FRI, SAT, SUN = (f"2026-03-0{d}" for d in range(2, 9))
NEXT_MON, NEXT_TUE, NEXT_WED = "2026-03-09", "2026-03-10", "2026-03-11"

ABOUT = [
    "Example cases for the scoring rules, which exist three times: backend/app/services/scoring.py "
    "(the server), frontends/mobile/lib/core/scoring.dart (the phone, offline) and "
    "frontends/browser/src/lib/habits.ts (the web, for instant updates). All three test suites read this file.",
    "Generated from the server's rules by backend/tests/scoring_cases.py: change the cases there and run it, "
    "never edit this file by hand.",
    "Days are YYYY-MM-DD (2026-03-02 is a Monday). weekdays is a bit mask, bit 0 = Monday, 127 = every day.",
    "A habit: kind (check, percent, avoid), weight (1 low to 3 high), start_date, archived_on (null if not "
    "archived), schedule (parts {start, weekdays}: from start on, due on those weekdays). No two parts start "
    "on the same day: the copies would read that differently, so the server never stores it.",
    "values: the value logged on each day. value_runs: [first day, last day, value] for long stretches; "
    "values win where both name a day.",
    "days: which habits count on a day (due that day, or logged anyway) and the day's totals. done counts "
    "streak successes (any progress on a percentage habit); complete counts habits at 100 (the apps' "
    "'x of y done'); score is null when nothing counts.",
    "long_schedules: schedules of more than 60 parts, the most the server stores. shortened is the schedule with "
    "at most 60 parts that is due on exactly the same days, or null when there is none: the Kotlin app then "
    "declines the change (the owner's choice, 22 Dec 2026: a change of weekdays never alters a past day). The "
    "server's own compact_schedule can alter one. expected: whether the habit is due, before and after.",
]


def habit(start: str = MON, schedule=None, *, kind: str = "check", weight: int = 2, archived_on: str | None = None,
          weekdays: int = 127, **extra) -> dict:
    """A habit as the cases write it. Without a schedule: ``weekdays`` from the start date."""
    return {**extra, "kind": kind, "weight": weight, "start_date": start, "archived_on": archived_on,
            "schedule": schedule if schedule is not None else [{"start": start, "weekdays": weekdays}]}


def seg(start: str, weekdays: int) -> dict:
    return {"start": start, "weekdays": weekdays}


# ---------------------------------------------------------------- the cases

ONE_DECIMAL = [
    (6500, 80, "81.25: a half rounds up"),
    (305, 4, "76.25: a half rounds up"),
    (45, 100, "0.45: a half rounds up"),
    (15, 100, "0.15: rounding the decimal number would give 0.1 (it is stored as 0.1499...)"),
    (35, 100, "0.35: rounding the decimal number would give 0.3"),
    (105, 100, "1.05"),
    (1, 20, "0.05: the smallest value that rounds up to 0.1"),
    (1, 21, "0.0476"),
    (35, 1000, "0.035"),
    (100, 8, "12.5: already one decimal"),
    (200, 3, "66.666..."),
    (100, 3, "33.333..."),
    (500, 6, "83.333..."),
    (100, 6, "16.666..."),
    (0, 7, "nothing"),
    (700, 7, "everything"),
    (8900, 90, "98.888...: 89 of 90 days"),
    (19990, 200, "99.95 rounds up to 100.0"),
    (19989, 200, "99.945 stays 99.9"),
    (89999, 900, "99.9989 shows as 100.0"),
    (89997, 900, "300 habits of weight 3, one of them at 99%: 99.9967 shows as 100.0"),
    (30000, 900, "300 habits of weight 3"),
    (307197, 3072, "1,024 habits of weight 3, one of them at 99%: 99.999 shows as 100.0"),
    (102400, 3072, "the most weight a day can carry (1,024 habits of weight 3)"),
]

IS_SUCCESS = [(kind, value) for kind, values in (
    ("check", (None, 0, 100)),
    ("avoid", (None, 0, 100)),
    ("percent", (None, 0, 1, 50, 99, 100)),
) for value in values]

SCHEDULED = [
    ("every day from its start date", habit(MON), ["2026-03-01", MON, TUE, SUN, NEXT_MON]),
    ("Monday, Wednesday and Friday", habit(MON, weekdays=21), [MON, TUE, WED, THU, FRI, SAT, SUN]),
    ("weekends only", habit(MON, weekdays=96), [FRI, SAT, SUN, NEXT_MON]),
    ("Sundays only", habit(MON, weekdays=64), [SAT, SUN, NEXT_MON]),
    ("archived: not due from the archive date on", habit(MON, archived_on=THU), [WED, THU, FRI]),
    ("archived on its start date: never due", habit(MON, archived_on=MON), [MON, TUE]),
    ("a schedule change applies from its own date; earlier days keep the old weekdays",
     habit(MON, [seg(MON, 127), seg(NEXT_MON, 1)]), [TUE, SUN, NEXT_MON, NEXT_TUE, "2026-03-16"]),
    ("a change back to every day", habit(MON, [seg(MON, 127), seg(NEXT_MON, 1), seg("2026-03-16", 127)]),
     [NEXT_TUE, "2026-03-16", "2026-03-17"]),
    ("schedule parts given out of order are put in date order",
     habit(MON, [seg(NEXT_MON, 1), seg(MON, 127)]), [TUE, NEXT_MON, NEXT_TUE]),
    ("an empty schedule means every day", habit(MON, []), [MON, SAT]),
    ("days between the start date and a later first part follow that first part",
     habit(MON, [seg(NEXT_MON, 1)]), [MON, TUE, NEXT_MON, NEXT_TUE]),
    # No case has two parts starting on the same day: the copies read such a
    # schedule differently, so the server never stores one (it keeps the part
    # listed last; test_scoring_cases.py checks the save).
    ("the leap day (2028-02-28 is a Monday; Tuesdays only)", habit("2028-02-28", weekdays=2),
     ["2028-02-28", "2028-02-29", "2028-03-01", "2028-03-07"]),
    ("across New Year (Monday to Friday)", habit("2026-12-28", weekdays=31),
     ["2026-12-31", "2027-01-01", "2027-01-02", "2027-01-04"]),
    ("the days the clocks change in Europe (Sundays only)", habit(MON, weekdays=64),
     ["2026-03-29", "2026-03-30", "2026-10-25", "2026-10-26"]),
]

CHANGE_WEEKDAYS = [
    ("a change from a later day adds a part", [seg(MON, 127)], 1, NEXT_MON),
    ("changing to the weekdays already in force adds nothing", [seg(MON, 127)], 127, NEXT_MON),
    ("a change on the day the last part starts replaces that part", [seg(MON, 127), seg(NEXT_MON, 1)], 21,
     NEXT_MON),
    ("a change before later parts drops them", [seg(MON, 127), seg(NEXT_MON, 1), seg("2026-03-16", 21)], 31,
     "2026-03-12"),
    ("changing back to what was in force before drops the later part and adds nothing",
     [seg(MON, 127), seg(NEXT_MON, 1)], 127, NEXT_MON),
    ("a change from the first day replaces everything", [seg(MON, 127), seg(NEXT_MON, 1)], 21, MON),
    ("an empty schedule gets its first part", [], 1, NEXT_MON),
]

DAY_SCORE = [
    ("weighted by importance; nothing logged counts as 0", [(3, 100), (1, 70), (2, None)]),
    ("every habit done", [(3, 100), (1, 70), (2, 100)]),
    ("nothing counts: no score", []),
    ("76.25 rounds up", [(1, 100), (1, 100), (1, 100), (1, 5)]),
    ("logged zero and not logged are both 0", [(2, 0), (2, None)]),
    ("one habit, done", [(1, 100)]),
    ("a high-importance half and a low-importance miss", [(3, 50), (1, 0)]),
    ("300 habits of weight 3, one at 99%", [(3, 100)] * 299 + [(3, 99)]),
    ("1,024 habits of weight 3, one at 99%", [(3, 100)] * 1023 + [(3, 99)]),
]

DAYS = [
    ("habits due that day count, logged or not", MON,
     [habit(MON, kind="check", weight=3, id="read"), habit(MON, kind="percent", weight=1, id="study"),
      habit(MON, kind="avoid", weight=2, id="sugar")],
     {"read": 100, "study": 70}),
    ("a habit not due that day counts only when something was logged", TUE,
     [habit(MON, weekdays=21, id="gym"), habit(MON, weekdays=21, id="swim"),
      habit(MON, kind="percent", id="study")],
     {"gym": 100, "study": 40}),
    ("before its start date, or once archived, a habit counts only when logged", THU,
     [habit(MON, archived_on=THU, id="old"), habit(MON, archived_on=THU, id="old-logged"),
      habit(FRI, id="new"), habit(FRI, id="new-logged")],
     {"old-logged": 100, "new-logged": 100}),
    ("nothing due and nothing logged: no score", SAT,
     [habit(MON, weekdays=31, id="work")], {}),
    ("a percentage habit at 40 is done (a streak success) but not complete", MON,
     [habit(MON, kind="percent", id="study")], {"study": 40}),
    ("a slip on an avoid habit is logged, but neither done nor complete", MON,
     [habit(MON, kind="avoid", id="sugar")], {"sugar": 0}),
    ("x of y done counts only full completion", MON,
     [habit(MON, kind="percent", weight=1, id="a"), habit(MON, kind="percent", weight=2, id="b"),
      habit(MON, kind="check", weight=3, id="c"), habit(MON, kind="avoid", weight=1, id="d")],
     {"a": 100, "b": 99, "c": 0, "d": 100}),
    ("a schedule change: the old weekdays before it, the new ones from it", NEXT_TUE,
     [habit(MON, [seg(MON, 127), seg(NEXT_MON, 1)], id="changed"), habit(MON, id="daily")],
     {"daily": 100}),
]

STREAKS = [
    ("today is pending until it is over", habit(MON), {MON: 100, TUE: 100, WED: 100}, THU),
    ("a missed day breaks the streak once it is over", habit(MON), {MON: 100, TUE: 100, WED: 100}, FRI),
    ("today counts as soon as it is logged", habit(MON), {MON: 100, TUE: 100, WED: 100, FRI: 100}, FRI),
    ("days the habit isn't due never break it", habit(MON, weekdays=21), {MON: 100, WED: 100, FRI: 100}, SUN),
    ("a log on a day the habit isn't due still adds to it", habit(MON, weekdays=21),
     {MON: 100, TUE: 100, WED: 100}, WED),
    ("a percentage habit: any progress keeps it going", habit(MON, kind="percent"), {MON: 5, TUE: 100}, TUE),
    ("a percentage habit: a logged 0 breaks it, even today", habit(MON, kind="percent"),
     {MON: 5, TUE: 100, WED: 0}, WED),
    ("an avoid habit must be confirmed every day", habit(MON, kind="avoid"), {MON: 100, WED: 100}, WED),
    ("a slip on an avoid habit breaks it, even today", habit(MON, kind="avoid"),
     {MON: 100, TUE: 100, WED: 0}, WED),
    ("it survives a schedule change", habit(MON, [seg(MON, 127), seg(NEXT_MON, 1)]),
     {d: 100 for d in (MON, TUE, WED, THU, FRI, SAT, SUN)}, NEXT_MON),
    ("after a change to Mondays only, the days between Mondays don't break it",
     habit(MON, [seg(MON, 127), seg(NEXT_MON, 1)]),
     {d: 100 for d in (MON, TUE, WED, THU, FRI, SAT, SUN, NEXT_MON)}, "2026-03-15"),
    ("the best streak is kept after a break", habit(MON),
     {MON: 100, TUE: 100, WED: 100, THU: 100, FRI: 100, SUN: 100, NEXT_MON: 100}, NEXT_MON),
    ("logs before the start date count", habit(WED), {MON: 100, TUE: 100, WED: 100}, WED),
    ("archived: the days after it don't break it", habit(MON, archived_on=THU),
     {MON: 100, TUE: 100, WED: 100}, NEXT_TUE),
    ("archived: a log after archiving still adds to it", habit(MON, archived_on=THU),
     {MON: 100, TUE: 100, WED: 100, FRI: 100}, NEXT_TUE),
    ("nothing logged yet, on the first day", habit(MON), {}, MON),
    ("nothing logged yet, a day later", habit(MON), {}, TUE),
    ("a start date after today", habit(NEXT_MON), {}, THU),
    ("a weekly habit (Mondays)", habit(MON, weekdays=1), {MON: 100, NEXT_MON: 100, "2026-03-16": 100},
     "2026-03-22"),
    ("a streak never looks back more than 3,660 days", habit("2016-01-01"),
     {"value_runs": [["2016-01-01", MON, 100]]}, MON),
    ("a best streak older than 3,660 days is forgotten", habit("2010-01-01"),
     {"value_runs": [["2010-01-01", "2011-12-31", 100]]}, MON),
]

WINDOW_STATS = [
    ("a pending today is left out; days due count", habit(MON, kind="percent"), {MON: 100, TUE: 50}, THU, 7),
    ("before the start date nothing is due: no rate", habit(MON), {}, "2026-03-01", 7),
    ("days the habit isn't due are left out", habit(MON, weekdays=21), {MON: 100, FRI: 100}, SUN, 7),
    ("a log on a day it isn't due counts as due and done", habit(MON, weekdays=21), {TUE: 100}, WED, 7),
    ("today counts once logged", habit(MON), {THU: 100}, THU, 7),
    ("misses count as 0 in the average", habit(MON), {MON: 100, TUE: 0, WED: 100}, THU, 7),
    ("a slip on an avoid habit is due and not done", habit(MON, kind="avoid"), {MON: 100, TUE: 0}, WED, 7),
    ("a 30-day average of a percentage habit, rounded", habit("2026-01-01", kind="percent"),
     {"value_runs": [["2026-02-01", MON, 33]], "2026-03-01": 100}, MON, 30),
    ("89 of 90 days", habit("2025-01-01"),
     {"value_runs": [["2025-12-03", "2026-01-15", 100], ["2026-01-17", MON, 100]]}, MON, 90),
    ("a window reaching back before a schedule change and after archiving",
     habit("2026-01-05", [seg("2026-01-05", 127), seg("2026-02-02", 21)], archived_on="2026-02-23"),
     {"value_runs": [["2026-01-05", "2026-02-27", 100]], "2026-02-11": 0}, MON, 90),
]


# ---------------------------------------------------------------- the server's answers

# Schedules past the 60 parts the server stores (scoring.MAX_SCHEDULE_SEGMENTS).


def _weekly(first: str, masks: tuple[int, ...], count: int) -> list[dict]:
    """``count`` parts a week apart from ``first``, taking ``masks`` in turn."""
    start = date.fromisoformat(first)
    return [seg((start + timedelta(weeks=i)).isoformat(), masks[i % len(masks)]) for i in range(count)]


# Four parts in December 2016, then weekly. The part of 22 Dec 2016 (a Thursday)
# lasts one day and changes nothing. compact_schedule drops what is older than
# 3,660 days first, so its answer for 12 Dec 2016 depends on the day it runs.
_TEN_YEARS = [seg("2016-12-06", 1), seg("2016-12-15", 2), seg("2016-12-22", 3), seg("2016-12-23", 127),
              *_weekly("2016-12-30", (1, 127), 57)]

LONG_SCHEDULES = [
    ("60 parts: stays as it is", habit("2025-01-06", _weekly("2025-01-06", (1, 2), 60)),
     ["2025-01-06", "2025-01-07", "2025-01-13", "2025-01-14"]),
    ("61 weekly parts that all matter: can't be shortened",
     habit("2025-01-06", _weekly("2025-01-06", (1, 2), 61)),
     ["2025-01-06", "2025-01-07", "2025-01-13", "2025-01-14", "2026-03-02", "2026-03-03"]),
    ("two neighbours with the same weekdays become one",
     habit("2025-01-06", [*_weekly("2025-01-06", (1, 2), 60), seg("2026-03-02", 2)]),
     ["2025-01-06", "2025-01-07", "2026-02-24", "2026-03-02", "2026-03-03"]),
    ("a one-day part that changes nothing on its day goes",
     habit("2025-01-06", [*_weekly("2025-01-06", (1, 2), 59), seg("2026-02-18", 1), seg("2026-02-19", 4)]),
     ["2025-01-06", "2026-02-16", "2026-02-17", "2026-02-18", "2026-02-19", "2026-02-25"]),
    ("parts from before the start date become the last of them",
     habit("2025-01-20", _weekly("2025-01-06", (1, 2), 61)),
     ["2025-01-13", "2025-01-20", "2025-01-21", "2025-01-28"]),
    ("a part that lasts only the leap day (a Tuesday) and changes nothing goes",
     habit("2027-01-04", [*_weekly("2027-01-04", (1, 2), 59), seg("2028-02-29", 4), seg("2028-03-01", 2)]),
     ["2027-01-04", "2028-02-28", "2028-02-29", "2028-03-01", "2028-03-07"]),
    ("older than 3,660 days: the oldest days stay as they were", habit("2016-12-06", _TEN_YEARS),
     ["2016-12-06", "2016-12-12", "2016-12-15", "2016-12-20", "2016-12-22", "2016-12-23"]),
]


def shortened(schedule: list[dict], start_date: date) -> list[dict] | None:
    """The Kotlin app's rule: the parts of ``compact_schedule`` that change no
    due day, without its two steps that can (the 3,660-day cutoff and dropping
    the oldest parts). None when more than 60 parts are left."""
    limit = scoring.MAX_SCHEDULE_SEGMENTS
    if len(schedule) <= limit:
        return schedule
    parts = sorted({_day(s["start"]): s["weekdays"] for s in schedule}.items())
    before = [part for part in parts if part[0] <= start_date]
    parts = scoring._collapse_adjacent([*before[-1:], *(part for part in parts if part[0] > start_date)])
    i = 1
    while i < len(parts) - 1 and len(parts) > limit:
        if scoring._same_window_due(parts[i - 1][1], parts[i][1], parts[i][0], parts[i + 1][0]):
            parts = scoring._collapse_adjacent(parts[:i] + parts[i + 1:])
            i = max(1, i - 1)
        else:
            i += 1
    return [seg(start.isoformat(), weekdays) for start, weekdays in parts] if len(parts) <= limit else None


def _day(text: str) -> date:
    return date.fromisoformat(text)


def _plan(spec: dict) -> scoring.Plan:
    starts = [part["start"] for part in spec["schedule"]]
    assert len(set(starts)) == len(starts), f"two schedule parts on one day can't be stored: {starts}"
    return scoring.Plan(SimpleNamespace(
        kind=spec["kind"], weight=spec["weight"], start_date=_day(spec["start_date"]),
        archived_on=_day(spec["archived_on"]) if spec["archived_on"] else None, schedule=spec["schedule"]))


def _logged(given: dict) -> tuple[dict, list]:
    """The case's values (days to values) and value_runs, as written in the file."""
    values = {day: value for day, value in given.items() if day != "value_runs"}
    return values, given.get("value_runs", [])


def expand(values: dict, runs: list) -> dict[date, int]:
    """Every logged day: the runs, then the single values over them."""
    out: dict[date, int] = {}
    for first, last, value in runs:
        day = _day(first)
        while day <= _day(last):
            out[day] = value
            day += timedelta(days=1)
    out.update({_day(day): value for day, value in values.items()})
    return out


def _logged_case(name: str, spec: dict, given: dict, today: str) -> dict:
    values, runs = _logged(given)
    case = {"name": name, "habit": spec, "today": today, "values": values}
    if runs:
        case["value_runs"] = runs
    return case


def build() -> dict:
    """Every case with the server's answer."""
    days = []
    for name, day, habits, values in DAYS:
        counted = [(spec["id"], spec["kind"], spec["weight"], values.get(spec["id"])) for spec in habits
                   if scoring.counts_on(_plan(spec), _day(day), values.get(spec["id"]))]
        totals = scoring.day_totals([(kind, weight, value) for _, kind, weight, value in counted])
        days.append({"name": name, "day": day, "habits": habits, "values": values,
                     "expected": {"counted": [id_ for id_, *_ in counted], **totals._asdict()}})

    streaks = []
    for name, spec, given, today in STREAKS:
        case = _logged_case(name, spec, given, today)
        current, best = scoring.streaks(_plan(spec), expand(*_logged(given)), _day(today))
        streaks.append({**case, "expected": {"current": current, "best": best}})

    windows = []
    for name, spec, given, today, window in WINDOW_STATS:
        case = _logged_case(name, spec, given, today)
        rate, average = scoring.window_stats(_plan(spec), expand(*_logged(given)), _day(today), window)
        windows.append({**case, "window": window, "expected": {"rate": rate, "average": average}})

    return {
        "about": ABOUT,
        "one_decimal": [{"numerator": n, "denominator": d, "expected": scoring.one_decimal(n, d), "note": note}
                        for n, d, note in ONE_DECIMAL],
        "is_success": [{"kind": kind, "value": value, "expected": scoring.is_success(kind, value)}
                       for kind, value in IS_SUCCESS],
        "scheduled": [{"name": name, "habit": spec,
                       "expected": {day: _plan(spec).scheduled(_day(day)) for day in check}}
                      for name, spec, check in SCHEDULED],
        "change_weekdays": [{"name": name, "schedule": schedule, "weekdays": weekdays, "effective_from": start,
                             "expected": scoring.change_weekdays(schedule, weekdays, _day(start))}
                            for name, schedule, weekdays, start in CHANGE_WEEKDAYS],
        "long_schedules": [{"name": name, "habit": spec,
                            "shortened": shortened(spec["schedule"], _day(spec["start_date"])),
                            "expected": {day: _plan(spec).scheduled(_day(day)) for day in check}}
                           for name, spec, check in LONG_SCHEDULES],
        "day_score": [{"name": name, "items": [list(item) for item in items],
                       "expected": scoring.day_score(items)} for name, items in DAY_SCORE],
        "days": days,
        "streaks": streaks,
        "window_stats": windows,
    }


def text() -> str:
    return json.dumps(build(), indent=2, ensure_ascii=False) + "\n"


if __name__ == "__main__":
    FILE.parent.mkdir(exist_ok=True)
    FILE.write_text(text(), encoding="utf-8", newline="\n")
    print(f"wrote {FILE}")
