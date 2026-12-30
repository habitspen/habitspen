"""Statistics and data export.

These are the heavy requests: their work grows with the account's habits and
history (an account at its limits has 1,024 habits and up to 365,000 entries).
So that no account can slow the server down for the others:

- **One at a time.** Each API process computes at most one of them at a time,
  and only a few more may wait for their turn; any beyond that are told the
  server is busy (503) at once. With two processes on two cores, ordinary
  requests always find a free one, and memory stays bounded.
- **After the database.** They read what they need in one snapshot, in chunks,
  then end the transaction (the database connection goes back to the pool) and
  only then compute.
- **Remembered.** A statistics result is kept in memory under the account's
  sync revision, which changes with every saved change: asking again before
  anything changed costs nothing (and doesn't wait for a turn).
- **Budgeted.** Each account may spend only so many seconds per minute on them
  (limits.STATS_TIME, measured here), on top of the per-account request
  ceilings (app/limits.py) and the quotas (app/config.py).
"""

import csv
import io
import json
import re
import threading
import time
from collections import OrderedDict, defaultdict
from collections.abc import Callable, Iterable, Iterator
from contextlib import contextmanager
from datetime import date, datetime, timedelta, timezone
from typing import Annotated, Any, TypeVar

from fastapi import APIRouter, HTTPException, Query, Request, Response, status
from sqlalchemy import func, select
from sqlalchemy.orm import Session

from .. import activity, limits
from ..deps import AuthDep, DbDep
from ..models import (
    JOURNAL_MOODS,
    Activity,
    AuthSession,
    Category,
    DayNote,
    EmailLink,
    Entry,
    Group,
    Habit,
    Import,
    Journal,
    JournalEntry,
    JournalPrompt,
    McpConnection,
    User,
)
from ..schemas import (
    CategoryRow,
    Day,
    DayNoteRow,
    GroupRow,
    HabitRow,
    HabitStats,
    JournalEntryRow,
    JournalPromptRow,
    JournalRow,
    MoodBucketOut,
    MoodStatsOut,
    ScorePoint,
    Uuid,
)
from ..security import Busy
from ..services import scoring, store

router = APIRouter(tags=["stats"])

MAX_RANGE_DAYS = 800
# Rows fetched from the database at a time, so a big account's history is
# never held twice (raw rows and the dictionaries built from them).
CHUNK_ROWS = 5000

T = TypeVar("T")

# ---------------------------------------------------------------- one at a time

# Heavy requests waiting for their turn in this process; more get 503 at once.
WAITING_AT_MOST = 6
# While an import runs in this process (routers/imports.py) each takes longer,
# and six are soon waiting. Always twelve would only make a crowded server slower.
WAITING_DURING_IMPORT = 12
TURN_WAIT_SECONDS = 20
_turn = threading.BoundedSemaphore(1)
_waiting = 0
_waiting_lock = threading.Lock()
_importing = False


@contextmanager
def beside_an_import() -> Iterator[None]:
    """Around this process's import (there is one at a time on the server)."""
    global _importing
    _importing = True
    try:
        yield
    finally:
        _importing = False


@contextmanager
def heavy_turn() -> Iterator[None]:
    """This process's one heavy computation at a time (or Busy: 503)."""
    global _waiting
    with _waiting_lock:
        if _waiting >= (WAITING_DURING_IMPORT if _importing else WAITING_AT_MOST):
            raise Busy()
        _waiting += 1
    try:
        got = _turn.acquire(timeout=TURN_WAIT_SECONDS)
    finally:
        with _waiting_lock:
            _waiting -= 1
    if not got:
        raise Busy()
    try:
        yield
    finally:
        _turn.release()


def _snapshot(db: Session) -> None:
    """Begin a transaction that sees the data as it was at one moment."""
    db.connection(execution_options={"isolation_level": "REPEATABLE READ"})


def _elapsed_ms(began: float) -> int:
    return int((time.perf_counter() - began) * 1000)


# ---------------------------------------------------------------- remembered results

# Recent results, per API process: (route, account, revision, parameters).
CACHE_SIZE = 64
_cache: OrderedDict[tuple, Any] = OrderedDict()
_cache_lock = threading.Lock()


def _cached(key: tuple) -> Any | None:
    with _cache_lock:
        result = _cache.get(key)
        if result is not None:
            _cache.move_to_end(key)
        return result


def _remember(key: tuple, result: Any) -> None:
    with _cache_lock:
        _cache[key] = result
        _cache.move_to_end(key)
        while len(_cache) > CACHE_SIZE:
            _cache.popitem(last=False)


def _revision(db: Session, user_id: int) -> int:
    """The account's revision, read first so it belongs to the same snapshot
    as everything read after it."""
    return db.scalar(select(User.rev).where(User.id == user_id)) or 0


def _statistics(
    db: Session, user_id: int, name: str, params: tuple, read: Callable[[], T], compute: Callable[[T], Any]
) -> Any:
    """The remembered result, or ``read`` then ``compute`` it in this process's turn."""
    key = (name, user_id, _revision(db, user_id), *params)
    if (cached := _cached(key)) is not None:
        db.commit()
        return cached
    limits.check_stats_time(db, str(user_id))
    db.commit()  # nothing held while waiting for the turn
    with heavy_turn():
        began = time.perf_counter()  # the budget counts reading and computing
        _snapshot(db)
        key = (name, user_id, _revision(db, user_id), *params)
        if (cached := _cached(key)) is not None:  # computed while this one waited
            db.commit()
            return cached
        data = read()
        db.commit()  # done with the database: compute without holding a connection
        result = compute(data)
        took = _elapsed_ms(began)
    _remember(key, result)
    limits.charge_stats_time(db, str(user_id), took)
    return result


def _habits(db: Session, user_id: int) -> list[Habit]:
    return list(
        db.scalars(
            select(Habit)
            .where(Habit.user_id == user_id, Habit.deleted.is_(False))
            .order_by(Habit.position, func.lower(Habit.name), Habit.name, Habit.id)
        )
    )


def _values(
    db: Session, user_id: int, start: date | None = None, end: date | None = None
) -> dict[str, dict[date, int]]:
    """Logged values as habit id -> day -> value."""
    query = select(Entry.habit_id, Entry.day, Entry.value).where(
        Entry.user_id == user_id, Entry.deleted.is_(False)
    )
    if start is not None:
        query = query.where(Entry.day >= start)
    if end is not None:
        query = query.where(Entry.day <= end)
    values: dict[str, dict[date, int]] = defaultdict(dict)
    for habit_id, day, value in db.execute(query.execution_options(yield_per=CHUNK_ROWS)):
        values[habit_id][day] = value
    return values


# ---------------------------------------------------------------- statistics


@router.get("/stats/scores", response_model=list[ScorePoint])
def daily_scores(
    auth: AuthDep,
    db: DbDep,
    start: Annotated[Day, Query(description="First day, inclusive (2000-01-01 to 2100-12-31)")],
    end: Annotated[Day, Query(description="Last day, inclusive; normally the device's today")],
) -> list[ScorePoint]:
    """Daily score for every day in the range. Feeds the heatmap and trend chart."""
    if end < start or (end - start).days >= MAX_RANGE_DAYS:
        raise HTTPException(
            status.HTTP_422_UNPROCESSABLE_CONTENT,
            f"Range must be between 1 and {MAX_RANGE_DAYS} days",
        )
    effective_end = min(end, store.latest_day())
    if effective_end < start:
        return []
    user_id = auth.user.id

    def read():
        return _habits(db, user_id), _values(db, user_id, start, effective_end)

    def compute(data) -> list[ScorePoint]:
        habits, values = data
        plans = {h.id: scoring.Plan(h) for h in habits}
        points: list[ScorePoint] = []
        day = start
        while day <= effective_end:
            counted: list[tuple[str, int, int | None]] = []
            for habit in habits:
                value = values.get(habit.id, {}).get(day)
                if scoring.counts_on(plans[habit.id], day, value):
                    counted.append((habit.kind, habit.weight, value))
            totals = scoring.day_totals(counted)
            points.append(
                ScorePoint(
                    day=day,
                    score=totals.score,
                    due=totals.due,
                    done=totals.done,
                    complete=totals.complete,
                    is_perfect=totals.is_perfect,
                )
            )
            day += timedelta(days=1)
        return points

    return _statistics(db, user_id, "scores", (start, effective_end), read, compute)


@router.get("/stats/habits", response_model=list[HabitStats])
def habit_stats(
    auth: AuthDep,
    db: DbDep,
    today: Annotated[Day, Query(description="The device's local date: at most one day after the server's")],
) -> list[HabitStats]:
    """Streaks and completion rates for every habit, as of ``today``."""
    if today > store.latest_day():
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, "That day is in the future")
    user_id = auth.user.id

    def read():
        return _habits(db, user_id), _values(db, user_id, end=today)

    def compute(data) -> list[HabitStats]:
        habits, values = data
        result: list[HabitStats] = []
        for habit in habits:
            plan = scoring.Plan(habit)
            logged = values.get(habit.id, {})
            current, best = scoring.streaks(plan, logged, today)
            rate_7, _ = scoring.window_stats(plan, logged, today, 7)
            rate_30, average_30 = scoring.window_stats(plan, logged, today, 30)
            rate_90, _ = scoring.window_stats(plan, logged, today, 90)
            result.append(
                HabitStats(
                    habit_id=habit.id,
                    current_streak=current,
                    best_streak=best,
                    rate_7=rate_7,
                    rate_30=rate_30,
                    rate_90=rate_90,
                    average_30=average_30,
                    total_done=sum(1 for v in logged.values() if scoring.is_success(habit.kind, v)),
                )
            )
        return result

    return _statistics(db, user_id, "habits", (today,), read, compute)


@router.get("/stats/mood", response_model=MoodStatsOut)
def mood_stats(
    auth: AuthDep,
    db: DbDep,
    days: Annotated[int, Query(ge=7, le=365)] = 30,
    today: Annotated[Day | None, Query(description="The device's local date: at most one day after the server's")] = None,
    journal_id: Annotated[Uuid | None, Query()] = None,
) -> MoodStatsOut:
    """Mood distribution and average daily habit score by mood over ``days`` (J5)."""
    ref_today = today or datetime.now(timezone.utc).date()
    if ref_today > store.latest_day():
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, "That day is in the future")
    window_start = ref_today - timedelta(days=days - 1)
    completed_end = ref_today - timedelta(days=1)
    user_id = auth.user.id

    def read():
        habits = _habits(db, user_id)
        values = _values(db, user_id, window_start, completed_end)
        filters = [
            JournalEntry.user_id == user_id,
            JournalEntry.deleted.is_(False),
            JournalEntry.day >= window_start,
            JournalEntry.day <= ref_today,
            JournalEntry.mood.is_not(None),
        ]
        if journal_id is not None:
            filters.append(JournalEntry.journal_id == journal_id)
        journal_rows = db.execute(
            select(JournalEntry.day, JournalEntry.entry_at, JournalEntry.id, JournalEntry.mood)
            .where(*filters)
            .order_by(JournalEntry.day, JournalEntry.entry_at, JournalEntry.id)
            .execution_options(yield_per=CHUNK_ROWS)
        ).all()
        return habits, values, journal_rows

    def compute(data) -> MoodStatsOut:
        habits, values, journal_rows = data
        mood_counts = {m: 0 for m in JOURNAL_MOODS}
        latest_by_day: dict[date, tuple[int, str, str]] = {}
        for jday, entry_at, jid, mood in journal_rows:
            if mood in mood_counts:
                mood_counts[mood] += 1
            if jday <= completed_end and mood in mood_counts:
                prev = latest_by_day.get(jday)
                if prev is None or (entry_at, jid) > (prev[0], prev[1]):
                    latest_by_day[jday] = (entry_at, jid, mood)

        plans = {h.id: scoring.Plan(h) for h in habits}
        scores_by_mood: dict[str, list[float | None]] = {m: [] for m in JOURNAL_MOODS}
        for jday, (_, _, mood) in latest_by_day.items():
            counted: list[tuple[str, int, int | None]] = []
            for habit in habits:
                value = values.get(habit.id, {}).get(jday)
                if scoring.counts_on(plans[habit.id], jday, value):
                    counted.append((habit.kind, habit.weight, value))
            totals = scoring.day_totals(counted)
            scores_by_mood[mood].append(totals.score)

        by_mood: list[MoodBucketOut] = []
        for mood in JOURNAL_MOODS:
            day_scores = scores_by_mood[mood]
            valid_scores = [s for s in day_scores if s is not None]
            avg = round(sum(valid_scores) / len(valid_scores), 1) if valid_scores else None
            by_mood.append(
                MoodBucketOut(
                    mood=mood,  # type: ignore[arg-type]
                    entry_count=mood_counts[mood],
                    days_count=len(day_scores),
                    average_score=avg,
                )
            )

        return MoodStatsOut(
            days=days,
            total_entries=sum(mood_counts.values()),
            mood_counts=mood_counts,
            by_mood=by_mood,
        )

    return _statistics(db, user_id, "mood", (days, ref_today, journal_id), read, compute)


# ---------------------------------------------------------------- export
#
# Exports take a turn and count against the computing budget like statistics.
# They read entries in chunks as plain values (not database objects) and write
# the file as they go, so even an account at its quotas stays small in memory.


def _filename(extension: str) -> str:
    return f"habits-export-{datetime.now(timezone.utc):%Y%m%d}.{extension}"


@contextmanager
def _export_turn(db: Session, user_id: int) -> Iterator[None]:
    limits.check_stats_time(db, str(user_id))
    db.commit()
    with heavy_turn():
        _snapshot(db)
        began = time.perf_counter()
        yield
        db.commit()
        took = _elapsed_ms(began)
    limits.charge_stats_time(db, str(user_id), took)


def _indented(value: Any, depth: int) -> str:
    """``value`` as json.dumps(..., indent=2) prints it ``depth`` levels down."""
    return json.dumps(value, indent=2, ensure_ascii=False).replace("\n", "\n" + "  " * depth)


def _write_list(out: bytearray, items: Iterator[str]) -> None:
    """A list at depth 1 of the export, from items already printed at depth 2."""
    first = True
    for item in items:
        out += b"[\n" if first else b",\n"
        out += item.encode()
        first = False
    out += b"[]" if first else b"\n  ]"


def _entry_text(habit_id: str, day: date, value: int, note: str, updated_at: int) -> str:
    """One entry exactly as json.dumps(EntryRow..., indent=2) prints it in the export."""
    return (
        f'    {{\n      "habit_id": {json.dumps(habit_id)},\n      "day": "{day.isoformat()}",\n'
        f'      "value": {value},\n      "note": {json.dumps(note, ensure_ascii=False)},\n'
        f'      "updated_at": {updated_at},\n      "deleted": false\n    }}'
    )


# Every table that holds an account's rows, and the part of the JSON export
# that covers it. tests/test_retention.py fails when a table with a user_id is
# missing here, or a column of one that nobody decided about. Not exported:
# rate_limits (keyed by hashes that can't be traced back to an account),
# deleted_account_sessions (accounts that no longer exist), deletion markers
# (blank by design), oauth_codes (gone after 5 minutes) and import_files (the
# person's own file, deleted when its import ends).
EXPORTED_TABLES = {
    "users": "user",
    "sessions": "devices",
    "email_links": "emailed_links",
    "activity": "activity",
    "categories": "categories",
    "groups": "groups",
    "habits": "habits",
    "entries": "entries",
    "day_notes": "day_notes",
    "journals": "journals",
    "journal_entries": "journal_entries",
    "journal_prompts": "journal_prompts",
    "mcp_connections": "mcp_connections",
    "imports": "imports",
}


def _device(session: AuthSession) -> dict[str, Any]:
    return {
        "device_name": session.device_name,
        "platform": session.platform,
        "user_agent": session.user_agent,
        "last_address": session.ip,
        "signed_in_at": _iso(session.created_at),
        "last_used_at": _iso(session.last_used_at),
        "signed_out_at": _iso(session.revoked_at),
    }


def _link(link: EmailLink) -> dict[str, Any]:
    # The link's secret was never stored; only what it was for and when.
    return {
        "purpose": link.purpose,
        "new_email": link.new_email,
        "sent_at": _iso(link.created_at),
        "expires_at": _iso(link.expires_at),
        "used_at": _iso(link.used_at),
    }


def _mcp_connection(conn: McpConnection) -> dict[str, Any]:
    # Metadata only; token hashes are never exported.
    return {
        "id": conn.id,
        "kind": conn.kind,
        "name": conn.name,
        "client_id": conn.client_id,
        "token_prefix": conn.token_prefix,
        "permissions": {
            "can_log_habits": conn.can_log_habits,
            "can_write_habits": conn.can_write_habits,
            "can_read_journal": conn.can_read_journal,
            "can_write_journal": conn.can_write_journal,
            "can_archive_habits": conn.can_archive_habits,
        },
        "last_address": conn.last_ip,
        "created_at": _iso(conn.created_at),
        "last_used_at": _iso(conn.last_used_at),
        "revoked_at": _iso(conn.revoked_at),
    }


def _import(job: Import) -> dict[str, Any]:
    # Kept 7 days after it ended (app/housekeeping.py).
    return {
        "id": job.id,
        "state": job.state,
        "mode": job.mode,
        "size": job.size,
        "counts": job.counts,
        "message": job.message,
        "device": job.device,
        "platform": job.platform,
        "address": job.ip,
        "sent_at": _iso(job.created_at),
        "started_at": _iso(job.started_at),
        "finished_at": _iso(job.finished_at),
    }


def _iso(ms: int | None) -> str | None:
    if ms is None:
        return None
    return datetime.fromtimestamp(ms / 1000, timezone.utc).isoformat(timespec="seconds")


def _record_export(db: Session, auth, request: Request, kind: str) -> None:
    """The export in Recent activity, once the file is built (a write of its
    own, after the export's read-only snapshot has ended)."""
    activity.record_by_session(db, auth.session, request, "export", kind)
    db.commit()


@router.get("/export")
def export_json(auth: AuthDep, request: Request, db: DbDep) -> Response:
    """Everything the server holds about the account, as one JSON file: what
    the user entered, the profile, the signed-in devices, the links sent by
    email, the Recent activity, AI/MCP connections, and how the latest imports
    went (EXPORTED_TABLES).

    The same file as json.dumps(payload, indent=2, ensure_ascii=False) would
    give, written piece by piece.
    """
    user_id = auth.user.id
    user = {
        "email": auth.user.email,
        "display_name": auth.user.display_name,
        "created_at": _iso(auth.user.created_at),
        "email_confirmed": auth.user.email_verified,
        "new_sign_in_emails": auth.user.sign_in_emails,
    }

    def listed(model, describe, *order) -> Iterator[str]:
        for row in db.scalars(select(model).where(model.user_id == user_id).order_by(*order)):
            yield "    " + _indented(describe(row), 2)

    def rows(model, schema, *order) -> Iterator[str]:
        query = select(model).where(model.user_id == user_id, model.deleted.is_(False)).order_by(*order)
        for row in db.scalars(query):
            yield "    " + _indented(schema.model_validate(row).model_dump(mode="json"), 2)

    def exported_habits(live_categories: set[str], live_groups: set[str]) -> Iterator[str]:
        query = (
            select(Habit)
            .where(Habit.user_id == user_id, Habit.deleted.is_(False))
            .order_by(Habit.position, func.lower(Habit.name), Habit.name, Habit.id)
        )
        for row in db.scalars(query):
            habit_row = HabitRow.model_validate(row)
            habit_row.category_ids = [cid for cid in habit_row.category_ids if cid in live_categories]
            habit_row.category_id = habit_row.category_ids[0] if habit_row.category_ids else None
            if habit_row.group_id not in live_groups:
                habit_row.group_id = None
            yield "    " + _indented(habit_row.model_dump(mode="json"), 2)

    def entries() -> Iterator[str]:
        query = (
            select(Entry.habit_id, Entry.day, Entry.value, Entry.note, Entry.updated_at)
            .where(Entry.user_id == user_id, Entry.deleted.is_(False))
            .order_by(Entry.day, Entry.habit_id)
            .execution_options(yield_per=CHUNK_ROWS)
        )
        for row in db.execute(query):
            yield _entry_text(*row)

    def exported_journal_entries(live_habits: set[str], live_categories: set[str]) -> Iterator[str]:
        query = (
            select(JournalEntry)
            .where(JournalEntry.user_id == user_id, JournalEntry.deleted.is_(False))
            .order_by(JournalEntry.day.desc(), JournalEntry.entry_at.desc(), JournalEntry.id.desc())
            .execution_options(yield_per=CHUNK_ROWS)
        )
        for row in db.scalars(query):
            entry_row = JournalEntryRow.model_validate(row)
            if entry_row.habit_id is not None and entry_row.habit_id not in live_habits:
                entry_row.habit_id = None
            if entry_row.category_id is not None and entry_row.category_id not in live_categories:
                entry_row.category_id = None
            yield "    " + _indented(entry_row.model_dump(mode="json"), 2)

    # One growing buffer, handed to the reply without a copy: a big account's
    # export is tens of megabytes, and pieces joined into text and then
    # encoded would be held two or three times over.
    out = bytearray(b"{\n")
    with _export_turn(db, user_id):
        live_categories = set(
            db.scalars(select(Category.id).where(Category.user_id == user_id, Category.deleted.is_(False)))
        )
        live_habits = set(
            db.scalars(select(Habit.id).where(Habit.user_id == user_id, Habit.deleted.is_(False)))
        )
        live_groups = store.live_group_ids(db, user_id)
        for n, (key, write) in enumerate(
            [
                ("format", lambda: json.dumps("habits-pen-backup")),
                ("version", lambda: "2"),
                ("exported_at", lambda: json.dumps(datetime.now(timezone.utc).isoformat(timespec="seconds"))),
                ("user", lambda: _indented(user, 1)),
                (
                    "categories",
                    lambda: rows(Category, CategoryRow, Category.position, func.lower(Category.name), Category.name, Category.id),
                ),
                ("groups", lambda: rows(Group, GroupRow, Group.position, func.lower(Group.name), Group.name, Group.id)),
                ("habits", lambda: exported_habits(live_categories, live_groups)),
                ("entries", entries),
                ("day_notes", lambda: rows(DayNote, DayNoteRow, DayNote.day)),
                (
                    "journals",
                    lambda: rows(
                        Journal,
                        JournalRow,
                        Journal.is_main.desc(),
                        Journal.position,
                        func.lower(Journal.name),
                        Journal.name,
                        Journal.id,
                    ),
                ),
                ("journal_entries", lambda: exported_journal_entries(live_habits, live_categories)),
                (
                    "journal_prompts",
                    lambda: rows(
                        JournalPrompt,
                        JournalPromptRow,
                        JournalPrompt.position,
                        func.lower(JournalPrompt.text),
                        JournalPrompt.text,
                        JournalPrompt.id,
                    ),
                ),
                ("devices", lambda: listed(AuthSession, _device, AuthSession.created_at, AuthSession.id)),
                ("emailed_links", lambda: listed(EmailLink, _link, EmailLink.created_at, EmailLink.token_hash)),
                ("activity", lambda: listed(Activity, activity.exported, Activity.at, Activity.id)),
                (
                    "mcp_connections",
                    lambda: listed(McpConnection, _mcp_connection, McpConnection.created_at, McpConnection.id),
                ),
                ("imports", lambda: listed(Import, _import, Import.created_at, Import.id)),
            ]
        ):
            out += (b",\n" if n else b"") + f"  {json.dumps(key)}: ".encode()
            value = write()
            if isinstance(value, str):
                out += value.encode()
            else:
                _write_list(out, value)
    out += b"\n}"
    _record_export(db, auth, request, "json")
    return Response(
        memoryview(out),
        media_type="application/json",
        headers={"Content-Disposition": f'attachment; filename="{_filename("json")}"'},
    )


# A spreadsheet runs a cell that starts like this as a formula (CSV
# injection), some also when spaces stand before it. Such a cell gets a ' in
# front, which spreadsheets show as text and hide. The user's own text, so the
# risk is small, but the fix is cheap. The website's import takes one ' off
# such a cell (frontends/browser/src/lib/importers/csv.ts, the same rule), so
# a cell that already has one gets another and comes back as it was.
FORMULA = re.compile(r"'*(?:[ \t\n\v\f\r\xa0]*[=+\-@]|[\t\r\n])")


def _cell(value: Any) -> Any:
    if isinstance(value, str) and FORMULA.match(value):
        return "'" + value
    return value


def _names(names: Iterable[str]) -> str:
    """Several names in one cell, with ; between them. In a name it is written
    \\; (and \\ as \\\\), so that the import can tell them apart."""
    return ";".join(re.sub(r"[\\;]", r"\\\g<0>", name) for name in names)


@router.get("/export/entries.csv")
def export_csv(auth: AuthDep, request: Request, db: DbDep) -> Response:
    """One row per logged habit per day, for spreadsheets."""
    user_id = auth.user.id
    buffer = io.StringIO()
    with _export_turn(db, user_id):
        categories = {
            c.id: c.name
            for c in db.scalars(
                select(Category)
                .where(Category.user_id == user_id, Category.deleted.is_(False))
                .order_by(Category.id)
            )
        }
        groups = {
            g.id: g.name
            for g in db.scalars(
                select(Group).where(Group.user_id == user_id, Group.deleted.is_(False)).order_by(Group.id)
            )
        }
        habits = {h.id: h for h in _habits(db, user_id)}
        entries = db.execute(
            select(Entry.habit_id, Entry.day, Entry.value, Entry.note)
            .where(Entry.user_id == user_id, Entry.deleted.is_(False))
            .order_by(Entry.day, Entry.habit_id)
            .execution_options(yield_per=CHUNK_ROWS)
        )
        writer = csv.writer(buffer)
        writer.writerow(
            ["day", "habit", "kind", "value", "note", "routines", "weight", "color", "icon", "tile_size", "group"]
        )
        for habit_id, day, value, note in entries:
            habit = habits.get(habit_id)
            if habit is None:
                continue  # entry of a deleted habit
            cids = habit.category_ids if habit.category_ids else ([habit.category_id] if habit.category_id is not None else [])
            routines = _names(categories[cid] for cid in cids if cid in categories)
            writer.writerow(
                [
                    _cell(cell)
                    for cell in (
                        day.isoformat(),
                        habit.name,
                        habit.kind,
                        value,
                        note,
                        routines,
                        habit.weight,
                        habit.color,
                        habit.icon,
                        habit.tile_size,
                        groups.get(habit.group_id, "") if habit.group_id is not None else "",
                    )
                ]
            )
    _record_export(db, auth, request, "csv")
    return Response(
        # The BOM makes Excel read the file as UTF-8.
        "﻿" + buffer.getvalue(),
        media_type="text/csv; charset=utf-8",
        headers={"Content-Disposition": f'attachment; filename="{_filename("csv")}"'},
    )


@router.get("/export/journal.csv")
def export_journal_csv(auth: AuthDep, request: Request, db: DbDep) -> Response:
    """One row per journal entry, newest first, for spreadsheets."""
    user_id = auth.user.id
    buffer = io.StringIO()
    with _export_turn(db, user_id):
        journals = {
            j.id: j.name
            for j in db.scalars(
                select(Journal)
                .where(Journal.user_id == user_id, Journal.deleted.is_(False))
                .order_by(Journal.id)
            )
        }
        categories = {
            c.id: c.name
            for c in db.scalars(
                select(Category)
                .where(Category.user_id == user_id, Category.deleted.is_(False))
                .order_by(Category.id)
            )
        }
        habits = {h.id: h.name for h in _habits(db, user_id)}
        journal_entries = db.scalars(
            select(JournalEntry)
            .where(JournalEntry.user_id == user_id, JournalEntry.deleted.is_(False))
            .order_by(JournalEntry.day.desc(), JournalEntry.entry_at.desc(), JournalEntry.id.desc())
            .execution_options(yield_per=CHUNK_ROWS)
        )
        writer = csv.writer(buffer)
        writer.writerow(["day", "journal", "entry_at", "mood", "tags", "linked_type", "linked_name", "prompt", "source", "title", "body"])
        for entry in journal_entries:
            if entry.habit_id is not None and entry.habit_id in habits:
                linked_type = "habit"
                linked_name = habits[entry.habit_id]
            elif entry.category_id is not None and entry.category_id in categories:
                linked_type = "routine"
                linked_name = categories[entry.category_id]
            else:
                linked_type = ""
                linked_name = ""
            journal_name = journals.get(entry.journal_id, "") if entry.journal_id is not None else ""
            writer.writerow(
                [
                    _cell(cell)
                    for cell in (
                        entry.day.isoformat(),
                        journal_name,
                        entry.entry_at,
                        entry.mood or "",
                        ";".join(entry.tags or []),
                        linked_type,
                        linked_name,
                        entry.prompt_text,
                        entry.source_label,
                        entry.title,
                        entry.body,
                    )
                ]
            )
    _record_export(db, auth, request, "csv")
    filename = f"habits-journal-{datetime.now(timezone.utc):%Y%m%d}.csv"
    return Response(
        "\ufeff" + buffer.getvalue(),
        media_type="text/csv; charset=utf-8",
        headers={"Content-Disposition": f'attachment; filename="{filename}"'},
    )
