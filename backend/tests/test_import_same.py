"""An import comes to the same as saving its rows one by one (tests/import_reference.py).

Made-up accounts with made-up files: ordinary ones, and ones with rows said
twice, days written in other ways, clocks that are ahead, limits nearly
reached and rows that are refused. Each file goes into two accounts that hold
the same, once each way, and everything must be equal afterwards: the answer,
every row with its revision and time, and what a phone downloads.

``HABITS_IMPORT_COMPARISONS=150`` compares more accounts than the usual few.
"""

import itertools
import json
import os
import random
import unicodedata
import uuid
from datetime import date, timedelta

import pytest
from sqlalchemy import select

from app import import_jobs, limits
from app.config import get_settings
from app.db import SessionLocal, act_as
from app.errors import Rejected
from app.models import (
    Activity, Category, DayNote, Entry, Group, Habit, Journal, JournalEntry, JournalPrompt, User,
)
from app.services import store

from . import import_reference
from .conftest import OwnerSession, add_account, client_for

ACCOUNTS = int(os.environ.get("HABITS_IMPORT_COMPARISONS", "20"))
# Files imported into each account, one after the other.
FILES = 3
TODAY = date(2026, 12, 20)
TABLES = (Category, Group, Habit, Entry, DayNote, Journal, JournalEntry, JournalPrompt)


# ---------------------------------------------------------------- made-up files


def _day(rng, back=60):
    return (TODAY - timedelta(days=rng.randrange(back))).isoformat()


def _twice(rng, rows):
    """Some of the rows said again further on, their days written in ways that
    only the database reads: the first of each stays."""
    for row in rng.sample(rows, min(len(rows), rng.randrange(1, 5))):
        day = str(row["day"])[:10]
        other = rng.choice([day, f"{day}T00:00:00", f"{day}T10:00:00", f" {day} ", day.replace("-", "")])
        rows.insert(rng.randrange(rows.index(row), len(rows)) + 1, {**row, "day": other, "note": "again"})


def _maybe(rng, chance, value, otherwise=None):
    return value if rng.random() < chance else otherwise


def make_file(rng: random.Random) -> dict:
    """A file in which something is wrong or unusual about one row in ``odd``."""
    odd = rng.choice([0, 0.05, 0.1])
    strange = lambda: rng.random() < odd  # noqa: E731
    bad = lambda: rng.random() < odd / 25  # noqa: E731
    names = lambda what, n: [f"{what}{i}" for i in range(rng.randrange(n + 1))]  # noqa: E731
    routines, habits, journals, groups = names("r", 5), names("h", 6), names("j", 3), names("g", 4)

    def text(words):
        return " ".join(rng.choice(["run", "Straße", "読む", "a\"b", "back\\slash", "{x,NULL}", "", "😀", "NULL"]) for _ in range(words))

    def category(key):
        row = {"id": key, "name": _maybe(rng, 0.95 if odd else 1, f"Routine {key}", " " * bad()+"R"), "color": rng.choice(["blue", "gray"]), "position": rng.randrange(9)}
        if rng.random() < 0.5:
            row |= {"start_time": rng.choice([None, "07:30"]), "end_time": "09:00", "icon": "sun", "weekdays": 31}
        if bad():
            row["color"] = "no colour"
        return row

    def group(key):
        # Few names, so that files after the first find some in the account, and
        # some name the same group twice.
        name = rng.choice(["Health", "Café", "Work", "Straße", f"Group {key}"])
        name = rng.choice([name, name.upper(), f" {name} ", unicodedata.normalize("NFD", name)])
        row = {"id": key, "name": name, "position": rng.randrange(9)}
        if rng.random() < 0.2:
            del row["position"]
        if rng.random() < odd / 5:  # (there are few groups, so oftener than ``bad``)
            row |= rng.choice([{"name": " "}, {"name": 5}, {"name": "x" * 61}, {"position": -1}, {"known": True}])
        return row

    def habit(key):
        start = TODAY - timedelta(days=rng.randrange(30, 400))
        days = sorted({start} | {start + timedelta(days=rng.randrange(1, 90)) for _ in range(rng.randrange(4))})
        if strange():
            days = [start + timedelta(days=i) for i in range(rng.choice([61, 70]))]
        row = {
            "id": key, "name": f"Habit {key}", "kind": rng.choice(["check", "percent", "avoid"]),
            "description": text(3), "weight": rng.randrange(1, 4), "position": rng.randrange(9),
            "start_date": start.isoformat(), "archived_on": _maybe(rng, 0.2, TODAY.isoformat()),
            "schedule": [{"start": d.isoformat(), "weekdays": rng.randrange(1, 128)} for d in days],
            "category_ids": rng.sample(routines, rng.randrange(len(routines) + 1)) + ["gone"] * strange(),
            "group_id": rng.choice([*groups, str(uuid.UUID(int=5)), None]),
        }
        if routines and rng.random() < 0.4:
            row["category_id"] = rng.choice(routines)
            if rng.random() < 0.5:
                del row["category_ids"]
        if bad():
            row |= rng.choice([{"archived_on": "2001-01-01"}, {"start_date": "2099-01-01"}, {"kind": "other"}, {"schedule": []}, {"known": True}])
        return row

    kinds = {}
    file: dict = {"mode": rng.choice(["merge", "replace"])}
    file["categories"] = [category(key) for key in routines]
    if groups or rng.random() < 0.5:  # files from before there were groups have none
        file["groups"] = [group(key) for key in groups]
    file["habits"] = [habit(key) for key in habits]
    for row in file["habits"]:
        kinds[row["id"]] = row["kind"]
        if strange():
            file["categories"].append({**(file["categories"] or [{"name": "Twice"}])[0], "name": "Same id"})
    entries = []
    for key in habits:
        for back in range(rng.randrange(30)):
            if rng.random() < 0.7:
                entries.append({"habit_id": key, "day": (TODAY - timedelta(days=back)).isoformat(),
                                "value": rng.choice([0, 100, 30] if kinds[key] == "percent" else [0, 100]),
                                "note": _maybe(rng, 0.2, text(4), "")})
    rng.shuffle(entries)
    for row in entries:
        if strange():
            row["day"] += "T00:00:00"
        if bad():
            row |= rng.choice([{"value": 50}, {"value": 101}, {"value": None}, {"known": True}, {"day": "2099-01-01"}, {"day": "soon"}, {"day": None}, {"note": 5}])
        if strange():
            row["habit_id"] = rng.choice(["gone", *habits])
        if rng.random() < 0.1:
            row.pop("note")
    if odd and entries:
        _twice(rng, entries)
    file["entries"] = entries
    file["day_notes"] = [{"day": _day(rng), "note": text(5)} for _ in range(rng.randrange(40))]
    for row in file["day_notes"]:
        if strange():
            row["day"] += "T00:00:00"
        if strange():
            row.pop("note")
        if bad():
            row |= rng.choice([{"note": "x" * 5001}, {"known": True}, {"day": "2099-01-01"}, {"day": 5}])
    if odd and file["day_notes"]:
        _twice(rng, file["day_notes"])
    file["journals"] = [{"id": key, "name": f"Journal {key}", "color": "blue", "position": i} for i, key in enumerate(journals)]
    if rng.random() < 0.6:
        main = {"id": "main", "name": "My days", "is_main": True} | _maybe(rng, 0.5, {"color": "green"}, {})
        if bad():
            main["name"] = "x" * 50
        file["journals"].insert(rng.randrange(len(journals) + 1), main)
    file["journal_entries"] = [
        {"day": _day(rng, 20), "entry_at": 1_764_590_400_000 + i, "body": text(6) + ".", "title": text(1), "tags": rng.sample(["a", "b-2", "c_3"], 2),
         "mood": _maybe(rng, 0.3, "good"), "journal_id": rng.choice([*journals, "main", "gone", None]),
         "habit_id": rng.choice([*habits, "gone", None]), "category_id": rng.choice([*routines, "gone", None]),
         "source_label": "forged", "prompt_text": text(2)}
        for i in range(rng.randrange(40))
    ]
    for row in file["journal_entries"]:
        if strange():
            row["day"] = f"{row['day']}T00:00:00"
        if bad():
            row |= rng.choice([{"body": " "}, {"day": "2099-01-01"}, {"mood": "?"}, {"entry_at": "x"}, {"known": True}, {"day": None}])
    file["journal_prompts"] = [{"text": f"Prompt {i}", "position": i} | ({"text": ""} if bad() else {}) for i in range(rng.randrange(5))]
    return file


# ---------------------------------------------------------------- the two ways


def import_by_reference(user_id: int, file: dict, reference) -> tuple[int, object]:
    """(status, answer), as the route gave them when it did the import itself."""
    with SessionLocal() as db:
        act_as(db, user_id)
        payload = import_jobs.read_payload(json.dumps(file).encode())
        try:
            result = reference(db, user_id, payload, device="Test phone", platform="android", ip="testclient")
        except Rejected as error:
            db.rollback()
            return 422, error.message
        db.commit()
        return 200, result.model_dump()


def everything(user_id: int) -> dict:
    """All rows of the account in the order of their revisions, with its new
    ids replaced by their place in that order."""
    with OwnerSession() as db:
        found = {
            model.__tablename__: db.scalars(select(model).where(model.user_id == user_id).order_by(model.rev)).all()
            for model in TABLES
        }
        places = {}
        for table, rows in found.items():
            places |= {row.id: f"{table} {i}" for i, row in enumerate(rows) if hasattr(row, "id")}

        def plain(row):
            values = {column.key: getattr(row, column.key) for column in row.__table__.columns if column.key != "user_id"}
            for name in ("id", "habit_id", "category_id", "journal_id", "group_id"):
                if values.get(name):
                    values[name] = places.get(values[name], "purged")
            if "category_ids" in values:
                values["category_ids"] = [places.get(one, "purged") for one in values["category_ids"]]
            return values

        result: dict = {table: [plain(row) for row in rows] for table, rows in found.items()}
        result["rev"] = db.scalar(select(User.rev).where(User.id == user_id))
        result["activity"] = [
            (a.at, a.kind, a.detail, a.device, a.platform)
            for a in db.scalars(select(Activity).where(Activity.user_id == user_id).order_by(Activity.id))
        ]
        return result


def downloaded(user_id: int) -> tuple:
    """What a new phone downloads, as sizes and texts per table."""
    reply = client_for(user_id, browser=False).post("/api/sync", json={"cursor": 0, "changes": {}})
    assert reply.status_code == 200, reply.text
    body = reply.json()
    changes = {
        table: sorted(
            json.dumps({k: v for k, v in row.items() if not k.endswith("id") and k != "category_ids"}, sort_keys=True)
            for row in rows
        )
        for table, rows in body["changes"].items()
    }
    return body["cursor"], changes


def _clock_ahead(rng, user_ids):
    """A phone whose clock runs ahead wrote some of what the accounts hold."""
    ahead = store.now_ms() + rng.choice([1, 60_000, 299_000])
    pick = rng.randrange(1, 6)
    with OwnerSession() as db:
        for user_id in user_ids:
            for model in (DayNote, JournalEntry, Entry, Habit, Category, Group, JournalPrompt):
                for row in db.scalars(select(model).where(model.user_id == user_id)):
                    if row.rev % pick == 0 and not row.deleted:
                        row.updated_at = ahead
        db.commit()


def compare(seed: int, monkeypatch, reference=import_reference.run_import) -> list[int]:
    """Import the same files both ways into two accounts; returns the answers' statuses."""
    rng = random.Random(seed)
    clock = [store.now_ms()]
    # New ids that sort in the order they were made. Some rules number an
    # account's rows in the order of their ids; with random ones, two accounts
    # that hold the same would not get the same numbers, whichever way.
    ids = itertools.count(1)
    monkeypatch.setattr(uuid, "uuid4", lambda: uuid.UUID(int=(seed + 1 << 64) + next(ids)))
    monkeypatch.setattr(limits, "count_request", lambda *_, **__: None)
    monkeypatch.setattr(store, "BATCH_ROWS", rng.choice([3, 50, 20_000]))
    ours, theirs = (add_account(f"{who}{seed}@example.com", "a long enough password") for who in ("ours", "theirs"))
    with OwnerSession() as db:
        db.query(Journal).filter(Journal.user_id.in_((ours, theirs))).update({"updated_at": clock[0] - 5000})
        if rng.random() < 0.1:  # an account without a main journal gets one
            db.query(Journal).filter(Journal.user_id.in_((ours, theirs))).delete()
        db.commit()
    monkeypatch.setattr(store, "now_ms", lambda: clock[0])
    settings = get_settings()
    if rng.random() < 0.25:  # limits that these small files reach
        for name, limit in (("max_entries", 150), ("max_active_habits", 6), ("max_habits", 8), ("max_categories", 7),
                            ("max_groups", 4), ("max_journals", 4), ("max_journal_entries_per_day", 4),
                            ("max_journal_entries", 60), ("max_journal_prompts", 5)):
            if rng.random() < 0.6:
                monkeypatch.setattr(settings, name, limit)
    client = client_for(ours, browser=False)
    statuses = []
    for _ in range(FILES):
        clock[0] += rng.choice([1, 1000])
        file = make_file(rng)
        reply = client.post("/api/import", json=file)
        expected = import_by_reference(theirs, file, reference)
        got = reply.json() if reply.status_code == 200 else reply.json()["detail"]
        assert (reply.status_code, got) == expected, (seed, file["mode"])
        mine, reference_rows = everything(ours), everything(theirs)
        for what, rows in reference_rows.items():
            if isinstance(rows, list):  # the first difference, readable
                assert [one for one in zip(mine[what], rows, strict=False) if one[0] != one[1]][:1] == [], (seed, what)
            assert mine[what] == rows, (seed, what)
        assert downloaded(ours) == downloaded(theirs), seed
        statuses.append(reply.status_code)
        if rng.random() < 0.3:
            _clock_ahead(rng, (ours, theirs))
    return statuses


@pytest.mark.parametrize("seed", range(ACCOUNTS))
def test_an_import_equals_its_rows_one_by_one(seed, monkeypatch):
    compare(seed, monkeypatch)


def test_the_made_up_files_are_of_every_kind():
    """Otherwise the comparison would prove little."""
    files = [make_file(random.Random(seed)) for seed in range(200)]
    assert {file["mode"] for file in files} == {"merge", "replace"}
    rows = [row for file in files for table in ("entries", "day_notes") for row in file[table]]
    refused = [row for row in rows if "known" in row or row["day"] in ("2099-01-01", "soon", None, 5)]
    assert 3 < len(refused) < 200  # some files, not most
    assert any("T" in str(row["day"]) for row in rows) and any(" " in str(row["day"]) for row in rows)
    assert any(row.get("note") == "again" for row in rows) and any("note" not in row for row in rows)
    assert any(len(habit["schedule"]) > 60 for file in files for habit in file["habits"])
    groups = [[store.group_name_key(str(group["name"])) for group in file.get("groups", [])] for file in files]
    assert any(len(set(names)) < len(names) for names in groups) and [] in groups
    refused = [
        group for file in files for group in file.get("groups", [])
        if "known" in group or group.get("position", 0) < 0 or not 0 < len(str(group["name"]).strip()) < 61 or group["name"] == 5
    ]
    assert 0 < len(refused) < 40
