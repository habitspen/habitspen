"""Tests for bulk import (POST /api/import) and backup format v2 export."""

import json
import threading
import time
from contextlib import contextmanager
from datetime import date, timedelta
from pathlib import Path

import pytest
from sqlalchemy import event, func, select

from app import import_jobs, limits
from app.db import engine
from app.models import ACTIVITY_KINDS, DayNote, Entry, Habit, JournalEntry, User
from app.routers import stats
from app.services import store

from .conftest import EMAIL, OwnerSession, _make_session_client, add_account, client_for, owner_engine

SHARED_CASES = Path(__file__).resolve().parents[2] / "shared" / "import-cases"


def test_export_includes_backup_format_v2(web):
    resp = web.get("/api/export")
    assert resp.status_code == 200
    data = resp.json()
    assert data["format"] == "habits-pen-backup"
    assert data["version"] == 2


def test_the_csv_exports_are_the_files_the_website_can_read(web):
    """The website's import is tested with these two texts, so a column can't be
    changed here without the import being told."""
    case = json.loads((SHARED_CASES / "own-csv.json").read_text(encoding="utf-8"))
    assert web.post("/api/import", json=case["backup"]).status_code == 200
    assert web.get("/api/export/entries.csv").text == case["habits_csv"]
    assert web.get("/api/export/journal.csv").text == case["journal_csv"]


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


def _long_habit(count, *, start_date="2025-01-06"):
    """Weekly parts, Mondays then Tuesdays: none can go without changing a day."""
    first = date(2025, 1, 6)
    parts = [{"start": (first + timedelta(weeks=i)).isoformat(), "weekdays": 1 + i % 2} for i in range(count)]
    return {"id": "00000000-0000-4000-8000-000000000001", "name": "Gym", "kind": "check",
            "start_date": start_date, "schedule": parts}


def test_import_that_would_change_old_days_names_the_habit_and_imports_nothing(web):
    web.post("/api/habits", json={"name": "Keep Me", "kind": "check", "start_date": "2026-11-01"})
    other = {**_long_habit(1), "id": "00000000-0000-4000-8000-000000000002", "name": "Read"}
    resp = web.post("/api/import", json={"mode": "replace", "habits": [other, _long_habit(61)]})
    assert resp.status_code == 422
    assert resp.json()["detail"] == (
        "The days of Gym have changed too many times to save the habit without changing its past.")
    assert [h["name"] for h in web.get("/api/habits").json()] == ["Keep Me"]


def test_import_shortens_a_schedule_where_no_day_changes(web):
    # The first two parts lie before the start date: only the later one counts.
    habit = _long_habit(61, start_date="2025-01-13")
    resp = web.post("/api/import", json={"mode": "merge", "habits": [habit]})
    assert resp.status_code == 200, resp.text
    [stored] = web.get("/api/habits").json()
    assert stored["schedule"] == habit["schedule"][1:]


# ---------------------------------------------------------------- many rows at once (store.py)

DAY = date(2026, 12, 1)
FIRST_HABIT = "00000000-0000-4000-8000-000000000001"
SECOND_HABIT = "00000000-0000-4000-8000-000000000002"


def _backup(days, *, value=100):
    """Two habits logged on each of ``days`` days, a day note and a journal entry on each."""
    def day(i):
        return (DAY - timedelta(days=i)).isoformat()

    habits = [
        {"id": key, "name": name, "kind": kind, "start_date": day(days), "schedule": [{"start": day(days), "weekdays": 127}]}
        for key, name, kind in ((FIRST_HABIT, "Read", "check"), (SECOND_HABIT, "Water", "percent"))
    ]
    return {
        "habits": habits,
        "entries": [{"habit_id": h["id"], "day": day(i), "value": value, "note": f"n{i}"} for i in range(days) for h in habits],
        "day_notes": [{"day": day(i), "note": f"day {i}"} for i in range(days)],
        "journal_entries": [
            {"day": day(i), "entry_at": 1_764_590_400_000 + i, "body": f"entry {i}", "tags": ["a"],
             "habit_id": FIRST_HABIT if i % 2 else "gone", "source_label": "forged"}
            for i in range(days)
        ],
    }


def _stored():
    """Everything an import of ``_backup`` wrote, without the ids (new each time)."""
    with OwnerSession() as db:
        names = {habit.id: habit.name for habit in db.scalars(select(Habit))}
        return (
            db.scalar(select(User.rev).where(User.email == EMAIL)),
            sorted((names[e.habit_id], e.day, e.value, e.note, e.updated_at, e.rev, e.deleted) for e in db.scalars(select(Entry))),
            sorted((n.day, n.note, n.updated_at, n.rev, n.deleted) for n in db.scalars(select(DayNote))),
            sorted(
                (j.rev, j.day, j.entry_at, j.title, j.body, j.mood, j.tags, names.get(j.habit_id), j.category_id,
                 j.source_label, j.updated_at, j.deleted)
                for j in db.scalars(select(JournalEntry))
            ),
        )


def test_replace_blanks_all_that_was_logged_with_a_revision_each(web, monkeypatch):
    monkeypatch.setattr(store, "DELETE_ROWS", 4)
    assert web.post("/api/import", json={"mode": "merge", **_backup(7)}).status_code == 200
    with OwnerSession() as db:
        before = db.scalar(select(User.rev).where(User.email == EMAIL))
        # A phone whose clock runs a little ahead: its later change stays.
        ahead = db.scalars(select(JournalEntry).where(JournalEntry.body == "entry 3")).one()
        ahead.updated_at = store.now_ms() + 120_000
        db.commit()
    assert web.post("/api/import", json={"mode": "replace"}).status_code == 200
    revisions = []
    with OwnerSession() as db:
        for model, count in ((Entry, 14), (DayNote, 7), (JournalEntry, 6)):
            gone = db.scalars(select(model).where(model.deleted)).all()
            assert len(gone) == count
            for row in gone:
                assert all(getattr(row, name) == value for name, value in store.blanked(model, {}).items())
            revisions += [row.rev for row in gone]
        assert [e.body for e in db.scalars(select(JournalEntry).where(~JournalEntry.deleted))] == ["entry 3"]
        after = db.scalar(select(User.rev).where(User.email == EMAIL))
    assert len(set(revisions)) == len(revisions) == 27
    assert before < min(revisions) and max(revisions) <= after


@pytest.mark.parametrize(
    ("table", "change", "message"),
    [
        ("entries", {"value": 50}, "This habit only accepts 0 or 100"),
        ("entries", {"day": "2099-01-01"}, "That day is in the future"),
        ("entries", {"known": True}, "It was deleted on another device"),
        ("day_notes", {"day": "2099-01-01"}, "That day is in the future"),
        ("journal_entries", {"body": " "}, "body: Journal entry body must not be empty"),
        ("journal_entries", {"day": "2099-01-01"}, "That day is in the future"),
    ],
)
def test_one_refused_row_after_saved_batches_imports_nothing(web, monkeypatch, table, change, message):
    monkeypatch.setattr(store, "BATCH_ROWS", 2)
    assert web.post("/api/import", json={"mode": "merge", **_backup(2)}).status_code == 200
    before = _stored()
    file = _backup(6)
    file[table][4].update(change)
    for mode in ("merge", "replace"):
        resp = web.post("/api/import", json={"mode": mode, **file})
        assert (resp.status_code, resp.json()["detail"]) == (422, message)
        assert _stored() == before


# Days that neither the rules nor the database can read; None stands for no day at all.
UNREADABLE_DAYS = ("garbage", "", "2026-02-30", "26/12/2026", "2026\x00", 5, True, {"a": 1}, None)


@pytest.mark.parametrize("table", ["categories", "groups", "habits", "journals", "journal_prompts"])
def test_a_name_of_nothing_but_spaces_is_refused_with_a_sentence(web, table):
    """Such a name has no character left to store, which the database refuses too."""
    habit = {"kind": "check", "start_date": DAY.isoformat(), "schedule": [{"start": DAY.isoformat(), "weekdays": 127}]}
    for blank in ("", " ", "\u00a0 "):
        row = {"habits": habit}.get(table, {}) | {"text" if table == "journal_prompts" else "name": blank}
        refused = web.post("/api/import", json={table: [row]})
        assert refused.status_code == 422, refused.text
        assert refused.json()["detail"].endswith("should have at least 1 character")


@pytest.mark.parametrize(("table", "what"), [("entries", "check-in"), ("day_notes", "day note")])
def test_a_row_without_a_readable_day_is_refused_with_a_sentence(web, monkeypatch, table, what):
    monkeypatch.setattr(store, "BATCH_ROWS", 2)
    monkeypatch.setattr(limits, "count_request", lambda *_, **__: None)  # more imports than a minute allows
    assert web.post("/api/import", json={"mode": "merge", **_backup(2)}).status_code == 200
    before = _stored()
    for day in UNREADABLE_DAYS:
        file = _backup(6)
        file[table][4]["day"] = day
        if day is None:
            del file[table][4]["day"]
        for mode in ("merge", "replace"):
            resp = web.post("/api/import", json={"mode": mode, **file})
            message = f"A {what} in this file has no day, or one that can't be read. A day looks like 2026-12-26."
            assert (resp.status_code, resp.json()["detail"]) == (422, message), day
            assert _stored() == before


@pytest.mark.parametrize("table", ["entries", "day_notes"])
def test_a_day_written_another_way_is_still_read(web, monkeypatch, table):
    monkeypatch.setattr(limits, "count_request", lambda *_, **__: None)
    # The day is in the file already, so what is said about it again is left out.
    for day in (f"{DAY}T00:00:00", f"{DAY}T10:00:00", f" {DAY} ", DAY.strftime("%b %d %Y")):
        file = _backup(3)
        file[table].append({**file[table][0], "day": day, "note": "again"})
        resp = web.post("/api/import", json={"mode": "replace", **file})
        assert resp.status_code == 200, (day, resp.text)
        assert "again" not in {row["note"] for row in web.get("/api/export").json()[table]}


def test_import_asks_the_database_little_however_long_the_log(web):
    asked = []

    def count(*_):
        asked.append(1)

    counts = []
    event.listen(engine, "before_cursor_execute", count)
    try:
        for days in (5, 200):
            for mode in ("merge", "replace"):
                asked.clear()
                assert web.post("/api/import", json={"mode": mode, **_backup(days)}).status_code == 200
                counts.append(len(asked))
    finally:
        event.remove(engine, "before_cursor_execute", count)
    merge_short, _, merge_long, replace_long = counts
    # 800 rows: a question for each would be hundreds more.
    assert merge_long < merge_short + 60 and replace_long < 200, counts


def _rows_handled(plan):
    """How many rows the steps of an EXPLAIN ANALYZE plan read or passed on, in all."""
    here = plan["Actual Rows"] + plan.get("Rows Removed by Join Filter", 0) + plan.get("Rows Removed by Filter", 0)
    return here * plan["Actual Loops"] + sum(_rows_handled(step) for step in plan.get("Plans", []))


def _owner(*statements):
    with owner_engine.connect().execution_options(isolation_level="AUTOCOMMIT") as db:
        for statement in statements:
            db.exec_driver_sql(statement)


@pytest.fixture
def old_statistics(_app):
    """What PostgreSQL knows just after many rows arrive: another account's
    rows, none of the signed-in one's (and it doesn't look again meanwhile)."""
    tables = ("habits", "entries", "day_notes", "journal_entries")
    _owner(*(f"ALTER TABLE {table} SET (autovacuum_enabled = false)" for table in tables))
    try:
        other = add_account("other@example.com", "another long password")
        client = _make_session_client(_app, other, browser=True, device_name="Other", raise_server_exceptions=True)
        assert client.post("/api/import", json={"mode": "merge", **_backup(300)}).status_code == 200
        _owner(*(f"ANALYZE {table}" for table in tables))
        yield
    finally:
        _owner(*(f"ALTER TABLE {table} RESET (autovacuum_enabled)" for table in tables))


@contextmanager
def _measured():
    """Run each question and deletion once more under EXPLAIN ANALYZE, undone
    at once, and note the rows it handled: per table deleted from, and the most
    that any one question did."""
    handled = {}

    def measure(_conn, cursor, statement, parameters, _context, many):
        words = statement.split()
        if words[0] == "SELECT" and not many and "set_config" not in statement:
            name = "a question"
        elif words[0] == "UPDATE" and "row_number()" in statement:
            name = words[1]
        elif words[0] == "INSERT" and "unnest" in statement:
            name = f"new {words[2]}"
        else:
            return
        cursor.execute("SAVEPOINT measured")
        cursor.execute(f"EXPLAIN (ANALYZE, FORMAT JSON) {statement}", parameters)
        rows = _rows_handled(cursor.fetchone()[0][0]["Plan"])
        cursor.execute("ROLLBACK TO SAVEPOINT measured")
        handled[name] = max(rows, handled.get(name, 0))

    event.listen(engine, "before_cursor_execute", measure)
    try:
        yield handled
    finally:
        event.remove(engine, "before_cursor_execute", measure)


def test_replace_right_after_a_big_import_does_work_that_grows_with_its_rows(web, old_statistics):
    """PostgreSQL then matched every row to delete against the whole list of
    rows to delete, and a large Replace all ran out of time ("server is busy")."""
    assert web.post("/api/import", json={"mode": "merge", **_backup(300)}).status_code == 200
    with _measured() as handled:
        assert web.post("/api/import", json={"mode": "replace"}).status_code == 200
    # 600 check-ins, 300 day notes and 300 journal entries. A few times each is
    # the sorting and joining; row against row would be tens of thousands.
    for table, rows in (("entries", 600), ("day_notes", 300), ("journal_entries", 300)):
        assert handled[table] < 20 * rows, handled


def test_finding_the_habits_without_a_log_reads_the_log_once(web, old_statistics):
    """The same mistake of PostgreSQL's: it read the whole log again for every
    habit of the account, deleted ones included, to see which have no log."""
    start = (DAY - timedelta(days=40)).isoformat()
    ids = [f"00000000-0000-4000-8000-{n:012d}" for n in range(60)]
    file = {
        "habits": [{"id": key, "name": "H", "kind": "check", "start_date": start,
                    "schedule": [{"start": start, "weekdays": 127}]} for key in ids],
        "entries": [{"habit_id": key, "day": (DAY - timedelta(days=i)).isoformat(), "value": 100}
                    for key in ids for i in range(40)],
    }
    assert web.post("/api/import", json={"mode": "merge", **file}).status_code == 200
    with _measured() as handled:
        assert web.post("/api/import", json={"mode": "replace", **file}).status_code == 200
    # 2,400 check-ins and as many deleted ones; once per habit would be 100 times that.
    assert handled["a question"] < 20_000, handled


def test_saving_new_rows_does_work_that_grows_with_them(web, old_statistics):
    file = {**_backup(300), "categories": [{"name": f"R{n}"} for n in range(60)],
            "groups": [{"name": f"G{n}"} for n in range(60)],
            "journals": [{"name": f"J{n}"} for n in range(20)], "journal_prompts": [{"text": f"P{n}"} for n in range(60)]}
    for mode in ("merge", "replace"):  # new rows, then day notes that replace older ones
        with _measured() as handled:
            assert web.post("/api/import", json={"mode": mode, **file}).status_code == 200
        for table, rows in (("categories", 60), ("habits", 2), ("entries", 600), ("day_notes", 300),
                            ("journals", 20), ("journal_entries", 300), ("journal_prompts", 60)):
            assert handled[f"new {table}"] < 20 * rows, handled
        assert handled["a question"] < 20 * 1_200, handled


def test_replace_looks_for_what_is_left_of_the_logs_once(web):
    """It counted the log of each habit, and PostgreSQL may read the account's whole log for that."""
    asked = []

    def note(_conn, _cursor, statement, *_):
        if "FROM entries" in statement:
            asked.append(statement)

    counts = []
    event.listen(engine, "before_cursor_execute", note)
    try:
        for habits in (2, 30):
            file = {"habits": [{"name": f"H{n}", "kind": "check", "start_date": DAY.isoformat(),
                                "schedule": [{"start": DAY.isoformat(), "weekdays": 127}]} for n in range(habits)]}
            assert web.post("/api/import", json={"mode": "merge", **file}).status_code == 200
            asked.clear()
            assert web.post("/api/import", json={"mode": "replace"}).status_code == 200
            counts.append(len(asked))
    finally:
        event.remove(engine, "before_cursor_execute", note)
    assert counts[0] == counts[1], counts


def test_replace_deletes_a_check_in_from_a_phone_whose_clock_is_ahead(web):
    """It isn't among those deleted at once, but it goes with its habit."""
    assert web.post("/api/import", json={"mode": "merge", **_backup(4)}).status_code == 200
    with OwnerSession() as db:
        ahead = db.scalars(select(Entry).where(Entry.note == "n2")).first()
        ahead.updated_at = later = store.now_ms() + 120_000
        habit_id = ahead.habit_id
        db.commit()
    assert web.post("/api/import", json={"mode": "replace"}).status_code == 200
    with OwnerSession() as db:
        rows = db.scalars(select(Entry)).all()
        assert len(rows) == 8 and all(row.deleted and row.note == "" and row.value == 0 for row in rows)
        assert [row.habit_id for row in rows if row.updated_at == later + 1] == [habit_id]
        revisions = [row.rev for model in (Entry, DayNote, JournalEntry, Habit) for row in db.scalars(select(model))]
        assert len(set(revisions)) == len(revisions)


# ---------------------------------------------------------------- Replace all and day notes


def _notes(client):
    return {note["day"]: note["note"] for note in client.get("/api/export").json()["day_notes"]}


def test_replace_keeps_the_files_day_notes_on_days_that_had_one(web, phone):
    assert web.post("/api/import", json={"mode": "merge", **_backup(3)}).status_code == 200
    cursor = phone.post("/api/sync", json={"cursor": 0, "changes": {}}).json()["cursor"]
    first, second, third = [(DAY - timedelta(days=i)).isoformat() for i in range(3)]
    new = (DAY - timedelta(days=9)).isoformat()
    file = {
        "day_notes": [
            {"day": first, "note": "from the file"},
            {"day": first, "note": "said twice: the first wins"},
            {"day": second + "T00:00:00", "note": "written another way"},
            {"day": new, "note": "a day without one"},
        ]
    }
    expected = {first: "from the file", second: "written another way", new: "a day without one"}
    for _ in range(2):  # the same file again changes nothing
        resp = web.post("/api/import", json={"mode": "replace", **file})
        assert resp.status_code == 200, resp.text
        assert resp.json()["imported"]["day_notes"] == 4
        assert _notes(web) == expected
    # A phone that had the old notes gets the file's, and the deletion of the third.
    rows = phone.post("/api/sync", json={"cursor": cursor, "changes": {}}).json()["changes"]["day_notes"]
    assert {row["day"]: row["note"] for row in rows if not row["deleted"]} == expected
    assert [row["day"] for row in rows if row["deleted"]] == [third]


def test_replace_beats_a_day_note_from_a_phone_whose_clock_is_ahead(web, phone):
    day = DAY.isoformat()
    note = {"day": day, "note": "from the phone", "updated_at": store.now_ms() + 120_000}
    assert phone.post("/api/sync", json={"cursor": 0, "changes": {"day_notes": [note]}}).json()["rejected"] == []
    file = {"day_notes": [{"day": day, "note": "from the file"}]}
    assert web.post("/api/import", json={"mode": "replace", **file}).status_code == 200
    assert _notes(web) == {day: "from the file"}


# ---------------------------------------------------------------- while an import runs


@contextmanager
def _import_under_way(client, monkeypatch, file):
    """``file`` being imported by ``client``: stopped halfway, with the account
    locked and the check-ins saved, until the block ends."""
    halfway, go_on = threading.Event(), threading.Event()
    save = store.save_new

    def stop_halfway(db, user_id, rows, now):
        save(db, user_id, rows, now)
        if rows.model is Entry:
            halfway.set()
            assert go_on.wait(60)

    monkeypatch.setattr(store, "save_new", stop_halfway)
    replies = []
    thread = threading.Thread(target=lambda: replies.append(client.post("/api/import", json=file)))
    thread.start()
    try:
        assert halfway.wait(60), replies
        monkeypatch.setattr(store, "save_new", save)
        yield replies
    finally:
        go_on.set()
        thread.join(60)
    assert [reply.status_code for reply in replies] == [200], replies[0].text


def test_an_import_does_not_hold_up_other_peoples_statistics(web, monkeypatch):
    other = client_for(add_account("other@example.com", "another long password"), browser=False)
    monkeypatch.setattr(stats, "TURN_WAIT_SECONDS", 0.5)
    today = date.today()
    with _import_under_way(web, monkeypatch, {"mode": "merge", **_backup(5)}):
        for path in (f"/api/stats/habits?today={today}", f"/api/stats/scores?start={today}&end={today}",
                     "/api/stats/mood", "/api/export"):
            reply = other.get(path)
            assert reply.status_code == 200, (path, reply.text)


def test_the_importing_accounts_own_statistics_go_on_too(web, phone, monkeypatch):
    monkeypatch.setattr(stats, "TURN_WAIT_SECONDS", 0.5)
    with _import_under_way(web, monkeypatch, {"mode": "merge", **_backup(5)}):
        # As the account was before the import, of which nothing shows until it is whole.
        assert phone.get(f"/api/stats/habits?today={date.today()}").json() == []
        assert phone.get("/api/export").json()["entries"] == []
    assert len(phone.get(f"/api/stats/habits?today={date.today()}").json()) == 2


def test_more_statistics_may_wait_while_an_import_slows_them(web, phone, monkeypatch):
    monkeypatch.setattr(stats, "WAITING_AT_MOST", 0)
    monkeypatch.setattr(stats, "WAITING_DURING_IMPORT", 1)
    with _import_under_way(web, monkeypatch, {"mode": "merge", **_backup(5)}):
        assert phone.get(f"/api/stats/habits?today={date.today()}").status_code == 200
    assert web.get(f"/api/stats/habits?today={date.today()}").status_code == 503


def test_only_one_import_runs_and_few_wait_unread(web, monkeypatch):
    other = client_for(add_account("other@example.com", "another long password"), browser=False)
    read = []
    take_apart = import_jobs.read_payload
    monkeypatch.setattr(import_jobs, "read_payload", lambda content: read.append(1) or take_apart(content))
    file = {"mode": "merge", **_backup(5)}
    with _import_under_way(web, monkeypatch, file):
        monkeypatch.setattr(import_jobs, "ANSWER_WITHIN_S", 1)
        connections = []
        replies = []
        thread = threading.Thread(target=lambda: replies.append(other.post("/api/import", json=file)))
        thread.start()
        while thread.is_alive():
            connections.append(engine.pool.checkedout())
            time.sleep(0.01)
        monkeypatch.setattr(import_jobs, "WAITING_AT_MOST", 0)  # the waiting line is full
        monkeypatch.setattr(import_jobs, "ANSWER_WITHIN_S", 60)
        began = time.monotonic()
        replies.append(other.post("/api/import", json=file))
        assert time.monotonic() - began < 30  # refused at once, not after a minute in line
        for reply in replies:
            assert (reply.status_code, reply.headers["retry-after"]) == (503, "5")
            assert reply.json()["detail"] == "The server is busy. Try again in a moment."
        assert len(read) == 1  # only the one under way was read into memory
        assert min(connections) == 2  # and only that one keeps connections: its turn and its work
        monkeypatch.setattr(import_jobs, "ANSWER_WITHIN_S", 50)
    assert other.get("/api/habits").json() == []
    monkeypatch.setattr(import_jobs, "WAITING_AT_MOST", 10)
    assert other.post("/api/import", json=file).status_code == 200
    assert len(other.get("/api/habits").json()) == 2  # the cancelled one never came after all


def test_the_imports_turn_is_shared_with_the_other_api_process(web, monkeypatch):
    """The lock and its number are those of the release before (it held them to
    the end of its transaction), so that during a deploy one import runs, too."""
    assert import_jobs.LOCK == 72_026_117_008
    monkeypatch.setattr(import_jobs, "ANSWER_WITHIN_S", 0.3)
    with engine.connect() as other_process:
        other_process.execute(select(func.pg_advisory_xact_lock(import_jobs.LOCK)))
        assert web.post("/api/import", json={"mode": "merge", **_backup(1)}).status_code == 503
    # Over, however it ended: the next one runs.
    monkeypatch.setattr(import_jobs, "ANSWER_WITHIN_S", 50)
    assert web.post("/api/import", json={"mode": "merge", **_backup(1)}).status_code == 200
    assert len(web.get("/api/habits").json()) == 2  # those of one file


@pytest.mark.parametrize(
    ("body", "kind", "status", "says"),
    [
        (b"", "application/json", 422, [("missing", ["body"], "Field required")]),
        (b'{"mode": ', "application/json", 422, [("json_invalid", ["body", 9], "JSON decode error")]),
        (b'{"mode": "\xff"}', "application/json", 400, "There was an error parsing the body"),
        # A page of another site could send this without asking: it isn't read as JSON.
        (b'{"mode": "merge"}', "text/plain", 422, [
            ("model_attributes_type", ["body"], "Input should be a valid dictionary or object to extract fields from")]),
        (b'{"mode": "other", "habits": 5}', "application/json", 422, [
            ("literal_error", ["body", "mode"], "Input should be 'merge' or 'replace'"),
            ("list_type", ["body", "habits"], "Input should be a valid list")]),
        (b'{"mode": "merge"}', "application/json; charset=utf-8", 200, None),
    ],
)
def test_a_body_that_is_no_file_is_refused_as_on_every_route(web, body, kind, status, says):
    reply = web.post("/api/import", content=body, headers={"content-type": kind})
    assert reply.status_code == status, reply.text
    if status != 200:
        detail = reply.json()["detail"]
        assert says == (detail if isinstance(detail, str) else [(e["type"], e["loc"], e["msg"]) for e in detail])
