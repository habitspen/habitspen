"""The housekeeping job: removes what the server no longer needs.

Each run:

1. **Blanks** any deletion marker that still holds content, and deletes the
   log of a deleted habit. Deleting already blanks (services/store.py,
   "Deleting"), so this only catches rows written by an older version: the
   previous release keeps serving while a deploy migrates, and runs again
   after a rollback. The blanked rows get new revisions, so phones replace
   their copies too.
2. **Removes deletion markers** older than ``deleted_retention_days`` (90),
   per account, and raises ``users.purged_rev`` to the newest revision it
   removed. A phone whose cursor is below that starts fresh (routers/sync.py).
   The log of a removed habit goes with it.
3. **Removes sessions** that ended (signed out, or unused for
   ``session_days``) more than ``SESSIONS_KEPT_DAYS`` ago. Until then the
   sign-in limit still counts their address as one the account knows
   (app/limits.py).
4. **Removes emailed links** once they are used or expired. A used
   confirmation link stays until it expires (at most 24 hours), because it
   still answers "confirmed" to mail scanners (routers/account.py).
5. **Removes rate-limit counters** past their time (each process also does
   this every few minutes, limits.clean_up).
6. **Removes accounts never confirmed** within ``unverified_account_days``.
7. **Removes the device hashes of deleted accounts** after 90 days.
8. **Removes Recent activity** older than ``activity_days`` (90, the
   owner's choice; app/activity.py), and the watchdog's old numbers: counts
   older than two days, start times older than 30 days (app/monitor.py).
9. **Signs out devices beyond `max_devices`** (default 16, app/config.py),
   keeping the most recently used, and says so in Recent activity. Sign-in
   does the same on the spot; this catches a lower configured cap on a
   self-hosted instance. It only writes when an account has too many.
10. **Removes finished imports** after ``IMPORTS_KEPT_DAYS`` (what they said
   can name a habit), and the file of any import that is over. The file goes
   the moment its import ends (app/import_jobs.py), so this finds none.

It runs inside the API processes, in a background thread, at most once per
``housekeeping_every_minutes`` across all of them: a PostgreSQL advisory lock
keeps two runs from overlapping, and the ``housekeeping`` row says when the
last one finished. It only talks to the database, so it works in the
read-only production containers. It logs counts only, never what was removed.
``python -m app.cli housekeeping`` runs it once by hand.

Every change to an account's data happens under the account's lock
(services/store.py), so a phone syncing at the same moment sees either the
markers or the raised ``purged_rev``, never neither.

It logs in as habits_housekeeping (app/db_roles.py), not as the API. Row-level
security (migration 0006) shows that login only deletion markers (and the log
of a deleted habit), never anything live; it can't read email addresses,
password hashes or devices, and may delete only accounts never confirmed.
"""

import json
import logging
import random
import threading
from collections.abc import Iterator
from contextlib import contextmanager
from typing import Any

from sqlalchemy import and_, delete, func, or_, select, text, update
from sqlalchemy.dialects.postgresql import insert
from sqlalchemy.orm import Session

from .config import get_settings
from .db import HousekeepingSession, housekeeping_engine, no_time_limits
from .models import (
    Activity,
    AuthSession,
    Category,
    DayNote,
    DeletedAccountSession,
    EmailLink,
    Entry,
    Group,
    Habit,
    Housekeeping,
    Import,
    ImportFile,
    Journal,
    JournalEntry,
    JournalPrompt,
    LINK_VERIFY,
    McpConnection,
    MonitorCount,
    OAuthClient,
    OAuthCode,
    ProcessStart,
    RateLimit,
    User,
)
from .services.store import lock_user, now_ms

log = logging.getLogger("habits")

MINUTE_MS = 60 * 1000
DAY_MS = 24 * 60 * MINUTE_MS
# Ended sessions are kept this long (see 3. above).
SESSIONS_KEPT_DAYS = 30
# The deleted accounts' device hashes (routers/account.py).
DELETED_ACCOUNT_DEVICES_KEPT_DAYS = 90
# The watchdog's numbers (app/monitor.py): it reads the last minutes only.
MONITOR_COUNTS_KEPT_DAYS = 2
PROCESS_STARTS_KEPT_DAYS = 30
# Revoked MCP connections, expired/used OAuth codes, and stale DCR clients.
MCP_REVOKED_KEPT_DAYS = 90
OAUTH_CODES_KEPT_DAYS = 1
OAUTH_CLIENTS_UNUSED_DAYS = 90
# Finished imports (app/import_jobs.py), as long as the apps can show them.
IMPORTS_KEPT_DAYS = 7
IMPORT_OVER = ("done", "failed", "cancelled")
# Any fixed number, different from the migration lock.
LOCK = 72_026_117_007
# Each process looks this often whether a run is due.
CHECK_EVERY_S = 5 * 60
# Deletes that only count what they removed. (SQLAlchemy would otherwise ask
# for the removed rows' keys back, and this login may not read some of them:
# a link's hash, for one.)
PLAIN = {"synchronize_session": False}

# ---------------------------------------------------------------- blanking
# What a deletion marker keeps: its key, ``deleted``, ``updated_at`` and
# ``rev``. Everything else is set to these fixed values (services/store.py,
# ``blanked``, does the same for new deletions). Migration 0005 has its own
# copy of these statements, as migrations must.

_BLANK: dict[str, tuple[str, str, str]] = {
    # table: (key columns, which rows, what they become)
    "categories": (
        "id",
        "x.deleted AND (x.name <> '' OR x.color <> 'gray' OR x.position <> 0"
        " OR x.start_time IS NOT NULL OR x.end_time IS NOT NULL OR x.icon <> ''"
        " OR x.weekdays <> 127 OR x.sound <> 'chime' OR x.vibration <> 'pulse')",
        "name = '', color = 'gray', position = 0, start_time = NULL, end_time = NULL, icon = '',"
        " weekdays = 127, sound = 'chime', vibration = 'pulse'",
    ),
    "groups": ("id", "x.deleted AND (x.name <> '' OR x.position <> 0)", "name = '', position = 0"),
    "habits": (
        "id",
        "x.deleted AND (x.name <> '' OR x.description <> '' OR x.category_id IS NOT NULL"
        " OR x.category_ids <> '[]'::jsonb OR x.group_id IS NOT NULL OR x.icon <> '' OR x.weight <> 2"
        " OR x.reminder_time IS NOT NULL OR x.color <> 'blue' OR x.tile_size <> 'compact' OR x.position <> 0 OR x.archived_on IS NOT NULL"
        " OR x.schedule <> jsonb_build_array(jsonb_build_object('start', x.start_date::text, 'weekdays', 127)))",
        "name = '', description = '', category_id = NULL, category_ids = '[]'::jsonb, group_id = NULL,"
        " icon = '', weight = 2,"
        " reminder_time = NULL, color = 'blue', tile_size = 'compact', position = 0, archived_on = NULL,"
        " schedule = jsonb_build_array(jsonb_build_object('start', x.start_date::text, 'weekdays', 127))",
    ),
    # Also the live log of a deleted habit: it is deleted with the habit.
    "entries": (
        "habit_id, day",
        "(x.deleted AND (x.note <> '' OR x.value <> 0))"
        " OR (NOT x.deleted AND EXISTS (SELECT 1 FROM habits h WHERE h.id = x.habit_id AND h.deleted))",
        "note = '', value = 0, deleted = true,"
        " updated_at = CASE WHEN x.deleted THEN x.updated_at ELSE GREATEST(x.updated_at + 1, :now) END",
    ),
    "day_notes": ("day", "x.deleted AND x.note <> ''", "note = ''"),
    "journals": (
        "id",
        "x.deleted AND (x.name <> '' OR x.color <> 'orange' OR x.is_main OR x.position <> 0)",
        "name = '', color = 'orange', is_main = false, position = 0",
    ),
    "journal_entries": (
        "id",
        "x.deleted AND (x.title <> '' OR x.body <> '' OR x.mood IS NOT NULL OR x.tags <> '[]'::jsonb"
        " OR x.journal_id IS NOT NULL OR x.habit_id IS NOT NULL OR x.category_id IS NOT NULL"
        " OR x.prompt_text <> '' OR x.source_label <> '')",
        "title = '', body = '', mood = NULL, tags = '[]'::jsonb, journal_id = NULL, habit_id = NULL,"
        " category_id = NULL, prompt_text = '', source_label = ''",
    ),
    "journal_prompts": (
        "id",
        "x.deleted AND (x.text <> '' OR x.position <> 0)",
        "text = '', position = 0",
    ),
}


def _blank_statement(table: str) -> str:
    """Blanks one account's rows of ``table`` that need it, each with a new
    revision. Run it while holding the account's lock."""
    key, which, becomes = _BLANK[table]
    return (
        f"WITH t AS (SELECT {key}, row_number() OVER (ORDER BY x.rev) AS n FROM {table} x"
        f"  WHERE x.user_id = :u AND ({which})),"
        " bump AS (UPDATE users SET rev = rev + (SELECT count(*) FROM t)"
        "  WHERE id = :u AND EXISTS (SELECT 1 FROM t) RETURNING rev - (SELECT count(*) FROM t) AS base)"
        f" UPDATE {table} x SET {becomes}, rev = bump.base + t.n FROM t, bump"
        f" WHERE ({', '.join('x.' + k.strip() for k in key.split(','))}) = ({', '.join('t.' + k.strip() for k in key.split(','))})"
        "  AND x.user_id = :u"
    )


# Which accounts have rows to blank: _BLANK's conditions, written so that each
# search starts from deleted rows (the partial indexes) or from deleted
# habits, never from every entry.
_TO_BLANK = " UNION ".join(
    [
        f"SELECT x.user_id FROM categories x WHERE {_BLANK['categories'][1]}",
        f"SELECT x.user_id FROM groups x WHERE {_BLANK['groups'][1]}",
        f"SELECT x.user_id FROM habits x WHERE {_BLANK['habits'][1]}",
        "SELECT x.user_id FROM entries x WHERE x.deleted AND (x.note <> '' OR x.value <> 0)",
        "SELECT h.user_id FROM habits h JOIN entries x ON x.habit_id = h.id WHERE h.deleted AND NOT x.deleted",
        f"SELECT x.user_id FROM day_notes x WHERE {_BLANK['day_notes'][1]}",
        f"SELECT x.user_id FROM journals x WHERE {_BLANK['journals'][1]}",
        f"SELECT x.user_id FROM journal_entries x WHERE {_BLANK['journal_entries'][1]}",
        f"SELECT x.user_id FROM journal_prompts x WHERE {_BLANK['journal_prompts'][1]}",
    ]
)


def _accounts_to_blank(db: Session) -> list[int]:
    return list(db.scalars(text(f"SELECT DISTINCT user_id FROM ({_TO_BLANK}) a ORDER BY 1")))


def blank_account(db: Session, user_id: int) -> int:
    """Blank whatever of this account still needs it (the caller commits)."""
    lock_user(db, user_id)
    return sum(
        db.execute(text(_blank_statement(table)), {"u": user_id, "now": now_ms()}).rowcount  # type: ignore[attr-defined]
        for table in _BLANK
    )


# ---------------------------------------------------------------- removing markers

_MARKED = (Entry, DayNote, Habit, Category, Group, Journal, JournalEntry, JournalPrompt)


def _accounts_with_old_markers(db: Session, cutoff: int) -> list[int]:
    found: set[int] = set()
    for model in _MARKED:
        found.update(
            db.scalars(select(model.user_id).where(model.deleted.is_(True), model.updated_at < cutoff).distinct())
        )
    return sorted(found)


def purge_account(db: Session, user_id: int, cutoff: int) -> dict[str, int]:
    """Remove this account's deletion markers last changed before ``cutoff``
    (the caller commits). Returns how many of each were removed."""
    lock_user(db, user_id)
    old_habits = select(Habit.id).where(Habit.user_id == user_id, Habit.deleted.is_(True), Habit.updated_at < cutoff)
    removed: dict[str, list[int]] = {
        # The log of a removed habit goes with it, whatever its state.
        "entries": list(
            db.scalars(
                delete(Entry)
                .where(
                    Entry.user_id == user_id,
                    or_(and_(Entry.deleted.is_(True), Entry.updated_at < cutoff), Entry.habit_id.in_(old_habits)),
                )
                .returning(Entry.rev)
            )
        ),
    }
    for name, model in (
        ("day_notes", DayNote),
        ("habits", Habit),
        ("categories", Category),
        ("groups", Group),
        ("journals", Journal),
        ("journal_entries", JournalEntry),
        ("journal_prompts", JournalPrompt),
    ):
        removed[name] = list(
            db.scalars(
                delete(model)
                .where(model.user_id == user_id, model.deleted.is_(True), model.updated_at < cutoff)
                .returning(model.rev)
            )
        )
    newest = max((rev for revs in removed.values() for rev in revs), default=0)
    if newest:
        db.execute(update(User).where(User.id == user_id).values(purged_rev=func.greatest(User.purged_rev, newest)))
    return {name: len(revs) for name, revs in removed.items()}


# ---------------------------------------------------------------- devices beyond max_devices


def _signed_in(clock: int):
    return (
        AuthSession.revoked_at.is_(None),
        AuthSession.expires_at > clock,
        AuthSession.last_used_at + get_settings().session_days * DAY_MS > clock,
    )


def trim_devices(db: Session, clock: int) -> int:
    """Sign out devices beyond ``max_devices`` per account, least recently used
    first; returns how many. Reads only unless an account has too many."""
    allowed = get_settings().max_devices
    candidates = db.execute(
        select(User.id, func.count())
        .join(AuthSession, AuthSession.user_id == User.id)
        .where(*_signed_in(clock))
        .group_by(User.id)
        .having(func.count() > allowed)
    ).all()
    db.rollback()
    signed_out = 0
    for user_id, _count in candidates:
        _transaction(db)
        lock_user(db, user_id)
        surplus = list(
            db.scalars(
                select(AuthSession.id)
                .where(AuthSession.user_id == user_id, *_signed_in(clock))
                .order_by(AuthSession.last_used_at.desc(), AuthSession.created_at.desc(), AuthSession.id)
                .offset(allowed)
            )
        )
        if surplus:
            now = now_ms()
            n = db.execute(
                update(AuthSession).where(AuthSession.id.in_(surplus)).values(revoked_at=now),
                execution_options=PLAIN,
            ).rowcount  # type: ignore[attr-defined]
            db.execute(
                text("INSERT INTO activity (user_id, at, kind, detail) VALUES (:u, :at, 'signed_out', :detail)"),
                {
                    "u": user_id,
                    "at": now,
                    "detail": f"{n} device{'' if n == 1 else 's'}: up to {allowed} signed-in devices are allowed",
                },
            )
            signed_out += n
        db.commit()
    return signed_out


# ---------------------------------------------------------------- the run


def _transaction(db: Session) -> None:
    """Start the next transaction without the API's time limits: a big
    account's markers can take longer than a request may."""
    no_time_limits(db.connection())


def _run(clock: int) -> dict[str, Any]:
    """One run, with ``clock`` as the time for every "older than" (tests and
    the live sync test move it forward). Times written are real ones."""
    settings = get_settings()
    counts: dict[str, Any] = {}
    with HousekeepingSession() as db:
        _transaction(db)
        db.execute(
            insert(Housekeeping)
            .values(id=1, last_started_at=now_ms())
            .on_conflict_do_update(index_elements=["id"], set_={"last_started_at": now_ms()})
        )
        db.commit()

        _transaction(db)
        blanked = 0
        for user_id in _accounts_to_blank(db):
            db.commit()
            _transaction(db)
            blanked += blank_account(db, user_id)
            db.commit()
        counts["blanked"] = blanked

        markers = {
            "categories": 0,
            "groups": 0,
            "habits": 0,
            "entries": 0,
            "day_notes": 0,
            "journals": 0,
            "journal_entries": 0,
            "journal_prompts": 0,
        }
        cutoff = clock - settings.deleted_retention_days * DAY_MS
        _transaction(db)
        for user_id in _accounts_with_old_markers(db, cutoff):
            db.commit()
            _transaction(db)
            for name, n in purge_account(db, user_id, cutoff).items():
                markers[name] += n
            db.commit()
        counts["deletion_markers"] = markers

        _transaction(db)
        ended = clock - SESSIONS_KEPT_DAYS * DAY_MS
        counts["sessions"] = db.execute(
            delete(AuthSession).where(
                or_(
                    AuthSession.revoked_at < ended,
                    AuthSession.expires_at < ended,
                    # Sessions from when they lasted 90 days end on the shorter rule too (deps.py).
                    AuthSession.last_used_at + settings.session_days * DAY_MS < ended,
                )
            ),
            execution_options=PLAIN,
        ).rowcount  # type: ignore[attr-defined]
        counts["email_links"] = db.execute(
            delete(EmailLink).where(
                or_(
                    EmailLink.expires_at <= clock,
                    and_(EmailLink.used_at.is_not(None), EmailLink.purpose != LINK_VERIFY),
                )
            ),
            execution_options=PLAIN,
        ).rowcount  # type: ignore[attr-defined]
        counts["rate_limits"] = db.execute(
            delete(RateLimit).where(RateLimit.expires_at < clock), execution_options=PLAIN
        ).rowcount  # type: ignore[attr-defined]
        unconfirmed = (
            select(User.id)
            .where(
                User.email_verified.is_(False),
                User.created_at < clock - settings.unverified_account_days * DAY_MS,
            )
            .with_for_update(skip_locked=True)
        )
        counts["unconfirmed_accounts"] = db.execute(
            delete(User).where(User.id.in_(unconfirmed.scalar_subquery())), execution_options=PLAIN
        ).rowcount  # type: ignore[attr-defined]
        counts["deleted_account_devices"] = db.execute(
            delete(DeletedAccountSession).where(
                DeletedAccountSession.deleted_at < clock - DELETED_ACCOUNT_DEVICES_KEPT_DAYS * DAY_MS
            ),
            execution_options=PLAIN,
        ).rowcount  # type: ignore[attr-defined]
        counts["activity"] = db.execute(
            delete(Activity).where(Activity.at < clock - settings.activity_days * DAY_MS), execution_options=PLAIN
        ).rowcount  # type: ignore[attr-defined]
        counts["mcp_connections"] = db.execute(
            delete(McpConnection).where(McpConnection.revoked_at < clock - MCP_REVOKED_KEPT_DAYS * DAY_MS),
            execution_options=PLAIN,
        ).rowcount  # type: ignore[attr-defined]
        counts["oauth_codes"] = db.execute(
            delete(OAuthCode).where(
                or_(
                    OAuthCode.expires_at < clock - OAUTH_CODES_KEPT_DAYS * DAY_MS,
                    OAuthCode.used_at < clock - OAUTH_CODES_KEPT_DAYS * DAY_MS,
                )
            ),
            execution_options=PLAIN,
        ).rowcount  # type: ignore[attr-defined]
        counts["oauth_clients"] = db.execute(
            delete(OAuthClient).where(OAuthClient.last_used_at < clock - OAUTH_CLIENTS_UNUSED_DAYS * DAY_MS),
            execution_options=PLAIN,
        ).rowcount  # type: ignore[attr-defined]
        over = select(Import.id).where(
            Import.user_id == ImportFile.user_id, Import.id == ImportFile.import_id, Import.state.in_(IMPORT_OVER)
        )
        counts["import_files"] = db.execute(
            delete(ImportFile).where(over.exists()), execution_options=PLAIN
        ).rowcount  # type: ignore[attr-defined]
        counts["imports"] = db.execute(
            delete(Import).where(
                Import.state.in_(IMPORT_OVER), Import.finished_at < clock - IMPORTS_KEPT_DAYS * DAY_MS
            ),
            execution_options=PLAIN,
        ).rowcount  # type: ignore[attr-defined]
        db.execute(
            delete(MonitorCount).where(MonitorCount.minute < (clock - MONITOR_COUNTS_KEPT_DAYS * DAY_MS) // MINUTE_MS),
            execution_options=PLAIN,
        )
        db.execute(
            delete(ProcessStart).where(ProcessStart.at < clock - PROCESS_STARTS_KEPT_DAYS * DAY_MS),
            execution_options=PLAIN,
        )
        db.commit()

        _transaction(db)
        counts["devices_signed_out"] = trim_devices(db, clock)

        _transaction(db)
        db.execute(update(Housekeeping).where(Housekeeping.id == 1).values(last_finished_at=now_ms(), removed=counts))
        db.commit()
    # Numbers only: nothing about what was removed.
    log.info("housekeeping: %s", json.dumps(counts, separators=(", ", ": ")))
    return counts


@contextmanager
def _turn() -> Iterator[bool]:
    """The job's lock, if no other run holds it (any process). Yields whether
    this one got it. A session lock on its own connection: if the process
    dies, PostgreSQL releases it with the connection."""
    with housekeeping_engine.connect() as connection:
        got = connection.scalar(text("SELECT pg_try_advisory_lock(:key)"), {"key": LOCK})
        connection.commit()
        try:
            yield bool(got)
        finally:
            if got:
                connection.execute(text("SELECT pg_advisory_unlock(:key)"), {"key": LOCK})
                connection.commit()


def run(now: int | None = None) -> dict[str, Any] | None:
    """Run once now. None if another run is going on."""
    with _turn() as mine:
        return _run(now if now is not None else now_ms()) if mine else None


def run_if_due() -> dict[str, Any] | None:
    """Run if the last run finished more than the interval ago."""
    every = get_settings().housekeeping_every_minutes * MINUTE_MS
    with _turn() as mine:
        if not mine:
            return None
        with HousekeepingSession() as db:
            last = db.scalar(select(Housekeeping.last_finished_at).where(Housekeeping.id == 1))
        now = now_ms()
        if last is not None and now - last < every:
            return None
        return _run(now)


# ---------------------------------------------------------------- the thread

_stop = threading.Event()


def _loop() -> None:
    # Not during start-up: a deploy's health check comes first.
    if _stop.wait(random.uniform(60, 180)):
        return
    while True:
        try:
            run_if_due()
        except Exception as error:  # the next check tries again
            # The kind of error only: its message could quote data.
            log.error("housekeeping failed: %s", type(error).__name__)
        if _stop.wait(CHECK_EVERY_S + random.uniform(0, 60)):
            return


def start() -> threading.Thread | None:
    """Start this process's housekeeping thread (main.py), unless switched off."""
    if get_settings().housekeeping_every_minutes <= 0:
        return None
    _stop.clear()
    thread = threading.Thread(target=_loop, name="housekeeping", daemon=True)
    thread.start()
    return thread


def stop() -> None:
    _stop.set()
