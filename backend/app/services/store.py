"""The single write path for user data.

Both the REST endpoints (web app) and the sync endpoint (mobile app) save
through the ``apply_*`` functions here, so both obey exactly the same rules:

- Newest change wins; accepted changes get the user's next sync revision.
- A field the caller left out keeps the server's value when the record exists,
  and gets the default when it is new. (An older app that doesn't know about a
  newer setting can't wipe it.)
- Business rules: no day more than one day in the future, a habit's kind never
  changes, check and avoid habits take only 0 or 100, an entry needs a habit of
  the same account, and a habit is only ever filed under a category of the
  same account (otherwise it is uncategorised). The same goes for a habit's
  group (otherwise it is ungrouped).
- Every change is checked against the full rules of app/schemas.py after
  merging, so nothing the database's CHECK constraints refuse gets that far.
- Quotas per account (app/config.py): live active habits, live habits
  (archived ones count), live categories, live groups, live entries, journals,
  daily journal entries, and a ceiling on all stored rows (deleted ones
  included), so a script can't fill the disk with records it creates already
  deleted. Edits, archives and deletions are never blocked by quotas.

Deleting keeps a deletion marker, so other devices learn of it, but nothing
else (``blanked``): the text is wiped (names, descriptions, notes) and every
setting goes back to a fixed value; only the key, ``deleted``, ``updated_at``
and ``rev`` mean anything. Deleting a habit deletes its whole log the same way
(``_delete_log``), and an entry saved later for a deleted habit is stored as
deleted. The housekeeping job removes old markers (app/housekeeping.py). A
device that says a record is ``known`` but whose record is gone gets
"purged": the deletion wins, and the record is not created again.

A change that breaks a rule raises ``Rejected``. The REST routes turn it into
an error reply; sync reports it for that row and saves the rest.

PostgreSQL runs many requests at once, so three rules keep this correct:

1. Every change to an account's data is made while holding that account's
   lock: its row in ``users``, locked by ``lock_user`` before anything is read
   and held until the transaction ends. Changes to one account therefore happen
   one at a time (other accounts are not held up), and a change based on what
   it read can't overwrite something saved in between.
2. Revisions come from the counter on that same row. A change takes the next
   number while holding the lock and keeps the lock until it commits, so every
   revision up to the counter's committed value is already committed, and no
   change can ever commit below a value a device was given as its cursor. The
   sync pull relies on this (routers/sync.py). A change to several rows gives
   them their revisions in a fixed order (the order of their old ones), never
   in whatever order the database happens to return them.
3. Each save is a single INSERT ... ON CONFLICT statement that only updates a
   row the account owns, and only with a newer change. Two identical requests
   at once, even from two accounts sending the same id, can't make it fail.
   A record the account doesn't have yet is inserted with DO NOTHING: if its
   id is another account's, nothing is written. (The database shows each
   request only its own account's rows, migration 0006, and PostgreSQL
   refuses an upsert that would touch a row it can't see, even one the
   WHERE would skip.)

An import (services/importer.py) brings thousands of new rows of one account.
"Many rows at once" at the end does the same as the ``apply_*`` functions row
by row, in two parts: ``new_*`` checks a row by the same rules without the
account's lock, and ``save_*`` saves the checked rows together, with the lock.

Every ``apply_*`` function takes the changed fields as a dict (the record's key and
``updated_at`` always included) and returns ``(row, accepted)``:
- ``row`` is the server's version after the call.
- ``accepted`` is False when the server already had this or a newer version
  (or, with ``only_new``, when the record already existed).
"""

import json
import re
import time
import unicodedata
import uuid
from collections import Counter
from collections.abc import Iterable
from dataclasses import dataclass
from datetime import date, datetime, timedelta, timezone
from functools import lru_cache
from typing import Any

from pydantic import BaseModel, ValidationError
from sqlalchemy import BigInteger, Date, Text, Uuid, bindparam, cast, column, func, literal, select, text, update
from sqlalchemy.dialects.postgresql import ARRAY, JSONB, insert
from sqlalchemy.exc import DataError, ProgrammingError
from sqlalchemy.orm import Session

from ..config import get_settings
from ..errors import Rejected
from ..models import (
    DEFAULT_ROUTINE_SOUND,
    DEFAULT_ROUTINE_VIBRATION,
    DEFAULT_ROUTINE_WEEKDAYS,
    KIND_PERCENT,
    Category,
    DatabaseIdentity,
    DayNote,
    Entry,
    Group,
    Habit,
    Journal,
    JournalEntry,
    JournalPrompt,
    User,
)
from ..schemas import (
    MAX_POSITION,
    CategoryIn,
    DayNoteIn,
    EntryIn,
    GroupIn,
    HabitIn,
    JournalEntryIn,
    JournalIn,
    JournalPromptIn,
    describe,
    has_line_break,
    one_line,
)
from . import scoring

# MAX_POSITION: used by the routes for new records' positions. Rejected and
# PlanLimitError live in app/errors.py; the routes, sync and MCP know them as
# store.Rejected and store.PlanLimitError.
__all__ = ["MAX_POSITION", "PlanLimitError", "Rejected"]

# Changes stamped further in the future than this (a device with a wrong clock)
# are pulled back so they cannot block later edits from other devices.
MAX_CLOCK_SKEW_MS = 5 * 60 * 1000


# Why a ``known`` record is refused once its deletion marker is gone. The
# phone shows it: "1 change couldn't be saved on the server: <this>."
PURGED = "It was deleted on another device"


def now_ms() -> int:
    return int(time.time() * 1000)


def stamp(previous: int | None) -> int:
    """A timestamp for a new server-side edit that is sure to beat ``previous``."""
    return max(now_ms(), (previous or 0) + 1)


def latest_day() -> date:
    """The latest day anything may be logged for. The server doesn't know the
    device's time zone, so it allows one day beyond its own (UTC) today."""
    return datetime.now(timezone.utc).date() + timedelta(days=1)


def lock_user(db: Session, user_id: int) -> int:
    """Take the account's lock (rule 1) and return its current revision.

    The lock lasts until the transaction commits or rolls back. Taking it again
    in the same transaction is harmless. It doesn't block sign-ins or foreign
    key checks on the row, only other changes to the account.
    """
    return db.execute(
        select(User.rev).where(User.id == user_id).with_for_update(key_share=True)
    ).scalar_one()


def _next_rev(db: Session, user_id: int) -> int:
    """Take the next revision. Only call it while holding the account's lock."""
    return db.execute(
        update(User).where(User.id == user_id).values(rev=User.rev + 1).returning(User.rev)
    ).scalar_one()


def database_identity(db: Session) -> DatabaseIdentity:
    """The database's identity row (models.DatabaseIdentity)."""
    return db.scalars(select(DatabaseIdentity).limit(1)).one()


# ---------------------------------------------------------------- helpers


def _save(
    db, model, user_id: int, rev: int, values: dict, key: list[str], *, existed: bool, only_new: bool = False
):
    """Insert the row, or update the account's own row if this change is newer (rule 3).

    ``rev`` is the revision the row gets; the counter moves to it only if the
    row was written. ``key`` names the primary key columns; ``existed`` says
    whether the account has this record already (an insert never touches an
    existing row then); ``only_new`` refuses to touch an existing row at all.
    Returns the saved row, or None.
    """
    statement = insert(model).values(**values, rev=rev)
    if only_new or not existed:
        statement = statement.on_conflict_do_nothing(index_elements=key)
    else:
        statement = _or_change(statement, model, user_id, key, [*values, "rev"])
    saved = db.scalars(
        statement.returning(model), execution_options={"populate_existing": True}
    ).one_or_none()
    if saved is not None:
        db.execute(update(User).where(User.id == user_id).values(rev=rev))
    return saved


def _or_change(statement, model, user_id: int, key: list[str], names: Iterable[str]):
    """The insert, changing the account's own row instead if there is an older one."""
    unchanged = {*key, "user_id", "kind", "is_main"}  # a habit's kind and journal's is_main are fixed at creation
    return statement.on_conflict_do_update(
        index_elements=key,
        set_={name: statement.excluded[name] for name in names if name not in unchanged},
        where=(model.user_id == user_id) & (model.updated_at < statement.excluded.updated_at),
    )


def _clamp(updated_at: int) -> int:
    return min(updated_at, now_ms() + MAX_CLOCK_SKEW_MS)


def owned(db: Session, model, key, user_id: int):
    """The server's current row, if this account owns it."""
    existing = db.get(model, key, populate_existing=True)
    return existing if existing is not None and existing.user_id == user_id else None


def _columns(row, names) -> dict[str, Any]:
    return {name: getattr(row, name) for name in names}


def _checked(schema: type[BaseModel], values: dict[str, Any]) -> dict[str, Any]:
    """``values`` checked against the full rules of ``schema``."""
    try:
        return schema.model_validate(values).model_dump()
    except ValidationError as error:
        raise Rejected("invalid", describe(error)) from None


def _merge(
    db: Session,
    model,
    key,
    user_id: int,
    fields: dict[str, Any],
    *,
    defaults: dict[str, Any],
    required: tuple[str, ...],
    columns: tuple[str, ...],
    what: str,
    only_new: bool,
):
    """Work out the full record a change leads to.

    Returns ``(existing, merged)``. ``merged`` is None when nothing is to be
    saved: the server already has this or a newer change, or (``only_new``)
    the record exists. Another account's record is "not found", exactly like
    one that doesn't exist where something must exist. A ``known`` record
    that is gone was deleted and purged ("purged"). A new record that arrives
    already deleted needs none of the text fields.
    """
    existing = db.get(model, key, populate_existing=True)
    if existing is not None and existing.user_id != user_id:
        # Exactly like a record that doesn't exist (purged, when ``known``).
        raise Rejected("purged", PURGED) if fields.get("known") else Rejected("not_found", f"{what} not found")
    return existing, _merged(
        existing, fields, defaults=defaults, required=required, columns=columns, what=what, only_new=only_new
    )


def _merged(
    existing,
    fields: dict[str, Any],
    *,
    defaults: dict[str, Any],
    required: tuple[str, ...],
    columns: tuple[str, ...],
    what: str,
    only_new: bool = False,
) -> dict[str, Any] | None:
    """``merged`` of ``_merge``, for a record whose stored version is known."""
    known = fields.get("known")
    fields = {name: value for name, value in fields.items() if name != "known"}
    if existing is None and known:
        raise Rejected("purged", PURGED)
    if fields.get("deleted"):
        required = tuple(name for name in required if name not in _TEXT)
    fields = {**fields, "updated_at": _clamp(fields["updated_at"])}
    if existing is not None:
        if only_new or fields["updated_at"] <= existing.updated_at:
            return None
        stored = _columns(existing, columns)
        if "position" in stored:
            # The old SQLite data may hold any position; bring it into range
            # when the record is next changed, so the change itself isn't refused.
            stored["position"] = min(max(stored["position"], 0), MAX_POSITION)
        return {**stored, **fields}
    missing = [name for name in required if fields.get(name) is None]
    if missing:
        raise Rejected("missing_fields", f"A new {what.lower()} needs: {', '.join(missing)}")
    return {**defaults, **fields}


# ---------------------------------------------------------------- deleting

# Required fields that a deletion may leave out (it is blanked anyway).
_TEXT = ("name", "value", "body", "text")
# Stands in for a blank name/body/text while a deletion is checked against the rules.
_STAND_IN = "-"


def blanked(model, record: dict[str, Any]) -> dict[str, Any]:
    """A deletion marker of ``record``: the key, ``deleted``, ``updated_at`` and
    the habit's kind and start are kept (a kind never changes; the start
    anchors the schedule), everything else is wiped or set to a fixed value.
    app/housekeeping.py and migration 0005 blank older rows the same way."""
    if model is Category:
        return {
            **record,
            "name": "",
            "color": "gray",
            "position": 0,
            "start_time": None,
            "end_time": None,
            "icon": "",
            "weekdays": DEFAULT_ROUTINE_WEEKDAYS,
            "sound": DEFAULT_ROUTINE_SOUND,
            "vibration": DEFAULT_ROUTINE_VIBRATION,
        }
    if model is Group:
        return {**record, "name": "", "position": 0}
    if model is Habit:
        return {
            **record,
            "name": "",
            "description": "",
            "category_id": None,
            "category_ids": [],
            "group_id": None,
            "icon": "",
            "weight": 2,
            "reminder_time": None,
            "color": "blue",
            "tile_size": "compact",
            "position": 0,
            "archived_on": None,
            "schedule": [{"start": record["start_date"], "weekdays": 127}],
        }
    if model is Entry:
        return {**record, "value": 0, "note": ""}
    if model is Journal:
        return {**record, "name": "", "color": "orange", "is_main": False, "position": 0}
    if model is JournalEntry:
        return {
            **record,
            "journal_id": None,
            "title": "",
            "body": "",
            "mood": None,
            "tags": [],
            "habit_id": None,
            "category_id": None,
            "prompt_text": "",
            "source_label": "",
        }
    if model is JournalPrompt:
        return {**record, "text": "", "position": 0}
    return {**record, "note": ""}


def _checked_row(model, schema: type[BaseModel], merged: dict[str, Any]) -> dict[str, Any]:
    """``merged`` checked against the rules; a deletion blanked first."""
    if not merged.get("deleted"):
        return _checked(schema, merged)
    merged = blanked(model, merged)
    for field in ("name", "body", "text"):
        if field in merged:
            row = _checked(schema, {**merged, field: _STAND_IN})
            return {**row, field: ""}
    return _checked(schema, merged)


def _check_single_line(existing, row: dict[str, Any], *fields: str) -> None:
    """Refuse line breaks in new or changed names. A name stored before this
    rule existed keeps working when another field is edited, until it is
    renamed. Sync and imports put names on one line before they get here
    (schemas.with_names_on_one_line)."""
    if row.get("deleted"):
        return
    for field in fields:
        value = row.get(field)
        if not value or not has_line_break(value):
            continue
        if existing is not None:
            stored = getattr(existing, field, None)
            if isinstance(stored, str) and (stored == value or stored.strip() == value):
                continue
        raise Rejected("invalid", f"{field}: Must not contain line breaks")


def _delete_log(db: Session, user_id: int, habit_id: str) -> None:
    """Delete (and blank) every live entry of a habit that was just deleted,
    each with a revision of its own. Only call it while holding the account's
    lock; the habit's own revision is already taken."""
    n = db.scalar(
        select(func.count()).select_from(Entry).where(
            Entry.user_id == user_id, Entry.habit_id == habit_id, Entry.deleted.is_(False)
        )
    )
    if not n:
        return
    end = db.execute(update(User).where(User.id == user_id).values(rev=User.rev + n).returning(User.rev)).scalar_one()
    db.execute(
        text(
            "UPDATE entries e SET deleted = true, note = '', value = 0,"
            "  updated_at = GREATEST(e.updated_at + 1, :now), rev = :base + t.n"
            " FROM (SELECT day, row_number() OVER (ORDER BY day) AS n FROM entries"
            "  WHERE user_id = :u AND habit_id = :h AND NOT deleted) t"
            " WHERE e.habit_id = :h AND e.day = t.day"
        ),
        {"u": user_id, "h": habit_id, "now": now_ms(), "base": end - n},
    )
    _counted(db, Entry, user_id, (-n, 0))


def _future(day: date) -> None:
    if day > latest_day():
        raise Rejected("future_day", "That day is in the future")


def _finish(db, model, key, user_id: int, saved, what: str):
    """``(row, accepted)`` after ``_save``."""
    if saved is not None:
        return saved, True
    # Not written: another account created the same id at the same moment, or
    # the server's version is as new.
    current = owned(db, model, key, user_id)
    if current is None:
        raise Rejected("not_found", f"{what} not found")
    return current, False


# ---------------------------------------------------------------- quotas

# How many stored rows (deleted ones included) an account may have, as a
# multiple of its quota of live ones. Deleted rows stay for the other devices'
# sake (sync), so this allows plenty of deleting and re-creating.
STORED_FACTOR = 3
# Journals are few (32 at most) and may be deleted and made again often; their
# deletion markers stay for 90 days, so they get a fixed, roomier allowance.
JOURNALS_STORED = 100


def _quota_numbers(model) -> tuple[int, str, str]:
    """(quota of live rows, what's counted, message when it's reached)."""
    settings = get_settings()
    if model is Habit:
        n = settings.max_habits
        return n, "habits", f"You can have up to {n:,} habits, archived ones included. Delete a habit to add a new one."
    if model is Category:
        n = settings.max_categories
        return n, "categories", f"You can have up to {n:,} routines. Delete a routine to add a new one."
    if model is Group:
        n = settings.max_groups
        return n, "groups", f"You can have up to {n:,} groups. Delete a group to add a new one."
    if model is Journal:
        n = settings.max_journals
        return n, "journals", f"You can have up to {n:,} journals. Delete a journal to add a new one."
    if model is JournalEntry:
        n = settings.max_journal_entries
        return n, "journal entries", f"You can have up to {n:,} journal entries. Delete an entry to add a new one."
    if model is JournalPrompt:
        n = settings.max_journal_prompts
        return n, "journal prompts", f"You can have up to {n:,} reflection prompts. Delete a prompt to add a new one."
    n = settings.max_entries
    return (
        n,
        "logged habit-days",
        f"You can log up to {n:,} habit-days in total, and this account has reached that.",
    )


def _stored_limit(model) -> int:
    """How many rows of a table an account may have, deleted ones included."""
    return JOURNALS_STORED if model is Journal else _quota_numbers(model)[0] * STORED_FACTOR


@dataclass
class _Counts:
    """How many rows of a table an account has."""

    live: int
    stored: int  # deleted ones included
    exact: bool  # False: there may be fewer live ones


def _counts(db: Session, model, user_id: int, adding: int = 1) -> _Counts:
    """The account's rows, counted once per request.

    An account can have very many entries, and nearly every tick asks. How many
    are stored an index alone can tell, so all of them are taken for live until
    ``adding`` more would be too many; only then the live ones are counted."""
    held = db.info.setdefault("quota_counts", {})
    key = (model.__tablename__, user_id)
    live = func.count().filter(model.deleted.is_(False))
    if key not in held:
        if model is Entry:
            stored = db.scalar(select(func.count()).select_from(Entry).where(Entry.user_id == user_id)) or 0
            held[key] = _Counts(stored, stored, exact=False)
        else:
            held[key] = _Counts(*db.execute(select(live, func.count()).where(model.user_id == user_id)).one(), exact=True)
    counts: _Counts = held[key]
    if not counts.exact and counts.live + adding > _quota_numbers(model)[0]:
        counts.live = db.scalar(select(live).where(model.user_id == user_id)) or 0
        counts.exact = True
    return counts


def _quota(db: Session, model, user_id: int, existing, row: dict[str, Any]):
    """Refuse a change that would take the account over a quota.

    Returns the change in (live, stored) counts, to record with ``_counted``
    once the row is saved. Counts are read once per request (cached in the
    session) and are exact because the account's lock is held.
    """
    new = existing is None
    live_before = existing is not None and not existing.deleted
    live_after = not row.get("deleted", False)
    delta = (int(live_after) - int(live_before), int(new))
    if delta == (0, 0) or (delta[0] <= 0 and not new):
        return delta
    counts = _counts(db, model, user_id)
    limit, what, message = _quota_numbers(model)
    if delta[0] > 0 and counts.live >= limit:
        raise Rejected("quota", message)
    stored_limit = _stored_limit(model)
    if new and counts.stored >= stored_limit:
        raise Rejected(
            "quota",
            f"This account holds {stored_limit:,} {what}, deleted ones included, which is the most it can store.",
        )
    return delta


def _counted(db: Session, model, user_id: int, delta: tuple[int, int]) -> None:
    counts: _Counts | None = db.info.get("quota_counts", {}).get((model.__tablename__, user_id))
    if counts is not None:
        counts.live += delta[0]
        counts.stored += delta[1]


def active_habits(db: Session, user_id: int) -> int:
    """How many habits are neither archived nor deleted."""
    return (
        db.scalar(
            select(func.count())
            .select_from(Habit)
            .where(Habit.user_id == user_id, Habit.deleted.is_(False), Habit.archived_on.is_(None))
        )
        or 0
    )


def _check_active_habits_limit(active: int) -> None:
    """Refuse adding or restoring an active habit past max_active_habits."""
    limit = get_settings().max_active_habits
    if active >= limit:
        raise Rejected(
            "quota",
            f"You can have up to {limit:,} active habits. Archive or delete a habit to add a new one.",
        )


def _check_journal_entries_per_day_limit(on_that_day: int) -> None:
    """Refuse adding or moving a journal entry onto a day past max_journal_entries_per_day."""
    limit = get_settings().max_journal_entries_per_day
    if on_that_day >= limit:
        raise Rejected(
            "quota",
            f"You can write up to {limit:,} journal entries a day. Delete an entry from that day to add another.",
        )


def _live(existing, row: dict[str, Any]) -> tuple[bool, bool]:
    """(live before, live after) for a change of a record."""
    return existing is not None and not existing.deleted, not row["deleted"]


# ---------------------------------------------------------------- categories

_CATEGORY = (
    "id",
    "name",
    "color",
    "position",
    "start_time",
    "end_time",
    "icon",
    "weekdays",
    "sound",
    "vibration",
    "updated_at",
    "deleted",
)
_CATEGORY_RULES: dict[str, Any] = {
    "defaults": {
        "color": "gray",
        "position": 0,
        "start_time": None,
        "end_time": None,
        "icon": "",
        "weekdays": DEFAULT_ROUTINE_WEEKDAYS,
        "sound": DEFAULT_ROUTINE_SOUND,
        "vibration": DEFAULT_ROUTINE_VIBRATION,
        "deleted": False,
    },
    "required": ("name",),
    "columns": _CATEGORY,
    "what": "Routine",
}


def _category_row(merged: dict[str, Any], *, existing: Category | None = None) -> dict[str, Any]:
    """The row to store for a change of a routine, checked against every rule but the quota."""
    row = _checked_row(Category, CategoryIn, merged)
    _check_single_line(existing, row, "name")
    if not row["deleted"] and row["start_time"] is None:
        row["end_time"] = None
    return row


def apply_category(
    db: Session, user_id: int, fields: dict[str, Any], *, only_new: bool = False
) -> tuple[Category, bool]:
    """``only_new``: create it, or leave an existing one of this account alone."""
    rev = lock_user(db, user_id) + 1
    existing, merged = _merge(db, Category, fields["id"], user_id, fields, **_CATEGORY_RULES, only_new=only_new)
    if merged is None:
        return existing, False
    row = _category_row(merged, existing=existing)
    delta = _quota(db, Category, user_id, existing, row)
    values = {name: row[name] for name in _CATEGORY} | {"user_id": user_id}
    saved = _save(db, Category, user_id, rev, values, ["id"], existed=existing is not None, only_new=only_new)
    if saved is not None:
        _counted(db, Category, user_id, delta)
    return _finish(db, Category, row["id"], user_id, saved, "Routine")


def uncategorise_habits(db: Session, user_id: int, category_id: str) -> None:
    """Detach every live habit and journal entry from a category that was just deleted."""
    lock_user(db, user_id)
    habits = db.scalars(
        select(Habit)
        .where(
            Habit.user_id == user_id,
            Habit.deleted.is_(False),
            (Habit.category_id == category_id) | Habit.category_ids.contains([category_id]),
        )
        .order_by(Habit.rev)
        .execution_options(populate_existing=True)
    ).all()
    for habit in habits:
        remaining = _own_categories(
            db, user_id, [cid for cid in _existing_category_ids(habit) if cid != category_id]
        )
        rev = _next_rev(db, user_id)
        habit.category_ids = remaining
        habit.category_id = remaining[0] if remaining else None
        habit.updated_at = stamp(habit.updated_at)
        habit.rev = rev
    journal_entries = db.scalars(
        select(JournalEntry)
        .where(
            JournalEntry.user_id == user_id,
            JournalEntry.deleted.is_(False),
            JournalEntry.category_id == category_id,
        )
        .order_by(JournalEntry.rev)
        .execution_options(populate_existing=True)
    ).all()
    for entry in journal_entries:
        entry.category_id = None
        entry.updated_at = stamp(entry.updated_at)
        entry.rev = _next_rev(db, user_id)
    db.flush()


# ---------------------------------------------------------------- groups

_GROUP = ("id", "name", "position", "updated_at", "deleted")
_GROUP_RULES: dict[str, Any] = {
    "defaults": {"position": 0, "deleted": False},
    "required": ("name",),
    "columns": _GROUP,
    "what": "Group",
}


def _group_row(merged: dict[str, Any], *, existing: Group | None = None) -> dict[str, Any]:
    """The row to store for a change of a group, checked against every rule but the quota."""
    row = _checked_row(Group, GroupIn, merged)
    _check_single_line(existing, row, "name")
    return row


def apply_group(
    db: Session, user_id: int, fields: dict[str, Any], *, only_new: bool = False
) -> tuple[Group, bool]:
    """``only_new``: create it, or leave an existing one of this account alone.

    Two groups may share a name here: a phone that made one offline must never
    lose it. The routes refuse a second name themselves (routers/groups.py)."""
    rev = lock_user(db, user_id) + 1
    existing, merged = _merge(db, Group, fields["id"], user_id, fields, **_GROUP_RULES, only_new=only_new)
    if merged is None:
        return existing, False
    row = _group_row(merged, existing=existing)
    delta = _quota(db, Group, user_id, existing, row)
    values = {name: row[name] for name in _GROUP} | {"user_id": user_id}
    saved = _save(db, Group, user_id, rev, values, ["id"], existed=existing is not None, only_new=only_new)
    if saved is not None:
        _counted(db, Group, user_id, delta)
    return _finish(db, Group, row["id"], user_id, saved, "Group")


def ungroup_habits(db: Session, user_id: int, group_id: str) -> None:
    """Take every live habit (archived ones too) out of a group that was just
    deleted, each with a revision of its own, so every device sees them ungrouped."""
    lock_user(db, user_id)
    habits = db.scalars(
        select(Habit)
        .where(Habit.user_id == user_id, Habit.deleted.is_(False), Habit.group_id == group_id)
        .order_by(Habit.rev)
        .execution_options(populate_existing=True)
    ).all()
    for habit in habits:
        habit.group_id = None
        habit.updated_at = stamp(habit.updated_at)
        habit.rev = _next_rev(db, user_id)
    db.flush()


def _own_group(db: Session, user_id: int, group_id: str | None) -> str | None:
    """The group, if it is a live one of this account; otherwise none.

    A phone may still put a habit in a group another device deleted; the habit
    is kept, ungrouped."""
    if group_id is None:
        return None
    group = db.get(Group, group_id)
    if group is None or group.user_id != user_id or group.deleted:
        return None
    return group_id


def live_group_ids(db: Session, user_id: int) -> set[str]:
    """Ids of the account's live groups (a habit pointing elsewhere reads as ungrouped)."""
    return set(db.scalars(select(Group.id).where(Group.user_id == user_id, Group.deleted.is_(False))))


def group_name_key(name: str) -> str:
    """What group names are compared by (G16). Capitals and outer spaces make no
    difference, nor which of the two ways of writing an accent a keyboard uses:
    as one character with its letter, or as one of its own behind it."""
    return unicodedata.normalize("NFC", name).strip().casefold()


def groups_by_name(db: Session, user_id: int) -> dict[str, str]:
    """``group_name_key`` of the account's live groups, and their ids. Of several
    with one name (made on phones that were offline) the first in the list."""
    groups = db.execute(
        select(Group.name, Group.id)
        .where(Group.user_id == user_id, Group.deleted.is_(False))
        .order_by(Group.position, Group.name, Group.id)
    )
    found: dict[str, str] = {}
    for name, group_id in groups:
        found.setdefault(group_name_key(name), group_id)
    return found


# ---------------------------------------------------------------- habits

_HABIT = (
    "id",
    "category_id",
    "category_ids",
    "group_id",
    "name",
    "description",
    "kind",
    "weight",
    "schedule",
    "reminder_time",
    "color",
    "icon",
    "tile_size",
    "position",
    "start_date",
    "archived_on",
    "updated_at",
    "deleted",
)


def _own_category(db: Session, user_id: int, category_id: str | None) -> str | None:
    """The category, if it is a live one of this account; otherwise none.

    A phone may still file a habit under a category another device deleted, or
    one whose upload was refused; the habit is kept, uncategorised.
    """
    if category_id is None:
        return None
    category = db.get(Category, category_id)
    if category is None or category.user_id != user_id or category.deleted:
        return None
    return category_id


def _own_categories(db: Session, user_id: int, category_ids: list[str]) -> list[str]:
    """Live categories of this account, deduplicated in order."""
    if not category_ids:
        return []
    unique: list[str] = []
    seen: set[str] = set()
    for cid in category_ids:
        if cid not in seen:
            seen.add(cid)
            unique.append(cid)
    live = set(
        db.scalars(
            select(Category.id).where(
                Category.user_id == user_id,
                Category.deleted.is_(False),
                Category.id.in_(unique),
            )
        )
    )
    return [cid for cid in unique if cid in live]


def _existing_category_ids(habit: Habit) -> list[str]:
    """The habit's stored routine ids, falling back to ``category_id`` if a row
    was copied from SQLite or written by the previous release during a deploy."""
    if habit.category_ids:
        return list(habit.category_ids)
    return [habit.category_id] if habit.category_id is not None else []


def live_category_ids(db: Session, user_id: int, habit: Habit) -> list[str]:
    """Live routine ids currently held by ``habit`` (for REST callers)."""
    return _own_categories(db, user_id, _existing_category_ids(habit))


def _resolve_categories(
    db: Session,
    user_id: int,
    existing: Habit | None,
    row: dict[str, Any],
    *,
    has_category_ids: bool,
    has_category_id: bool,
) -> tuple[str | None, list[str]]:
    """Keep ``category_ids`` (many routines) and ``category_id`` (first routine,
    for phones up to 1.8.0) in step, without letting an older phone wipe
    routines it doesn't know about (backend/AGENTS.md, "Sync and app versions")."""
    if row["deleted"]:
        return None, []
    if has_category_ids:
        ids = _own_categories(db, user_id, row["category_ids"])
        return (ids[0] if ids else None), ids
    if existing is None:
        cid = _own_category(db, user_id, row["category_id"])
        return cid, ([cid] if cid is not None else [])
    existing_ids = _existing_category_ids(existing)
    if not has_category_id:
        ids = _own_categories(db, user_id, existing_ids)
        return (ids[0] if ids else None), ids
    old_cid = existing.category_id
    new_cid = row["category_id"]
    if new_cid == old_cid:
        # Older phone saved other fields without changing the routine it sees.
        ids = _own_categories(db, user_id, existing_ids)
        return (ids[0] if ids else None), ids
    if new_cid is None:
        # Older phone cleared the routine it saw; keep any other routines.
        ids = _own_categories(db, user_id, [c for c in existing_ids if c != old_cid])
        return (ids[0] if ids else None), ids
    # Older phone moved the habit from old_cid to new_cid: replace old_cid at
    # the front while keeping any other routines the phone doesn't know about.
    valid_new = _own_category(db, user_id, new_cid)
    others = [c for c in existing_ids if c != old_cid and c != valid_new]
    raw = ([valid_new] if valid_new is not None else []) + others
    ids = _own_categories(db, user_id, raw)
    return (ids[0] if ids else None), ids


def changed_days(
    habit: Habit, weekdays: int, effective_from: date, *, start_date: date | None = None
) -> list[dict]:
    """The habit's schedule with ``weekdays`` from ``effective_from`` on.
    Refused when it could only be stored by changing earlier days."""
    schedule = scoring.compact_schedule(
        scoring.change_weekdays(habit.schedule, weekdays, effective_from),
        start_date=start_date or habit.start_date,
    )
    if schedule is None:
        raise Rejected(
            "invalid",
            f"The days of {habit.name} have changed too many times to change them again"
            " without changing your past. Its days stay as they are.",
        )
    return schedule


_HABIT_RULES: dict[str, Any] = {
    "defaults": {
        "category_id": None,
        "category_ids": [],
        "group_id": None,
        "description": "",
        "weight": 2,
        "reminder_time": None,
        "color": "blue",
        "icon": "",
        "tile_size": "compact",
        "position": 0,
        "archived_on": None,
        "deleted": False,
    },
    "required": ("name", "kind", "schedule", "start_date"),
    "columns": _HABIT,
    "what": "Habit",
}


def _habit_row(merged: dict[str, Any], *, starts: bool, existing: Habit | None = None) -> dict[str, Any]:
    """The row to store for a change of a habit, checked against every rule but
    the quotas and what it points to. ``starts``: the change says its start date."""
    if (
        not merged.get("deleted")
        and isinstance(merged.get("schedule"), list)
        and len(merged["schedule"]) > scoring.MAX_SCHEDULE_SEGMENTS
    ):
        raw_start = merged.get("start_date")
        if isinstance(raw_start, date):
            sd: date | None = raw_start
        elif isinstance(raw_start, str):
            try:
                sd = date.fromisoformat(raw_start)
            except ValueError:
                sd = None
        else:
            sd = None
        # Only an import gets here: the other ways in allow 60 parts at most.
        try:
            shorter = scoring.compact_schedule(merged["schedule"], start_date=sd)
        except (KeyError, TypeError, ValueError):
            pass  # malformed: _checked_row says what is wrong
        else:
            if shorter is None:
                raise Rejected(
                    "invalid",
                    f"The days of {merged.get('name')} have changed too many times"
                    " to save the habit without changing its past.",
                )
            merged = {**merged, "schedule": shorter}
    row = _checked_row(Habit, HabitIn, merged)
    _check_single_line(existing, row, "name")
    if not row["deleted"]:
        if starts:
            _future(row["start_date"])
        if row["archived_on"] is not None and row["archived_on"] < row["start_date"]:
            raise Rejected("invalid", "archived_on cannot be before start_date")
    return row


def _stored_schedule(schedule: list[dict[str, Any]]) -> list[dict[str, Any]]:
    return [{"start": s["start"].isoformat(), "weekdays": s["weekdays"]} for s in schedule]


def apply_habit(
    db: Session, user_id: int, fields: dict[str, Any], *, only_new: bool = False, log_gone: bool = False
) -> tuple[Habit, bool]:
    """``only_new``: create it, or leave an existing one of this account alone.
    ``log_gone``: the caller, who holds the account's lock, knows the habit has
    no live entry, so deleting it needn't look for them."""
    rev = lock_user(db, user_id) + 1
    has_category_ids = "category_ids" in fields
    has_category_id = "category_id" in fields
    existing, merged = _merge(db, Habit, fields["id"], user_id, fields, **_HABIT_RULES, only_new=only_new)
    if merged is None:
        return existing, False
    row = _habit_row(merged, starts=existing is None or "start_date" in fields, existing=existing)
    if existing is not None and row["kind"] != existing.kind:
        raise Rejected("kind_changed", "A habit's kind can't be changed")
    # Active: neither archived nor deleted. Restoring an archived habit adds one.
    active_before = existing is not None and not existing.deleted and existing.archived_on is None
    if not row["deleted"] and row["archived_on"] is None and not active_before:
        _check_active_habits_limit(active_habits(db, user_id))
    delta = _quota(db, Habit, user_id, existing, row)
    category_id, category_ids = _resolve_categories(
        db,
        user_id,
        existing,
        row,
        has_category_ids=has_category_ids,
        has_category_id=has_category_id,
    )
    values = {name: row[name] for name in _HABIT} | {
        "user_id": user_id,
        "category_id": category_id,
        "category_ids": category_ids,
        "group_id": None if row["deleted"] else _own_group(db, user_id, row["group_id"]),
        "schedule": _stored_schedule(row["schedule"]),
    }
    saved = _save(db, Habit, user_id, rev, values, ["id"], existed=existing is not None, only_new=only_new)
    if saved is not None:
        _counted(db, Habit, user_id, delta)
        if saved.deleted:
            # Its log goes with it ("Everything logged for it is removed"),
            # while journal entries remain intact with habit_id cleared (J1).
            if not log_gone:
                _delete_log(db, user_id, saved.id)
            _unlink_journal_habit(db, user_id, saved.id)
    return _finish(db, Habit, row["id"], user_id, saved, "Habit")


# ---------------------------------------------------------------- entries

_ENTRY = ("habit_id", "day", "value", "note", "updated_at", "deleted")
_ENTRY_RULES: dict[str, Any] = {
    "defaults": {"note": "", "deleted": False},
    "required": ("value",),
    "columns": _ENTRY,
    "what": "Entry",
}


def _entry_row(kind: str, merged: dict[str, Any]) -> dict[str, Any]:
    """The row to store for a change of an entry of a habit of this ``kind``,
    checked against every rule but the quota."""
    row = _checked_row(Entry, EntryIn, merged)
    # A deletion is always fine: it may tidy up something stored before a rule existed.
    if not row["deleted"]:
        _future(row["day"])
        if kind != KIND_PERCENT and row["value"] not in (0, 100):
            raise Rejected("invalid_value", "This habit only accepts 0 or 100")
    return row


def apply_entry(db: Session, user_id: int, fields: dict[str, Any]) -> tuple[Entry, bool]:
    rev = lock_user(db, user_id) + 1
    habit = db.get(Habit, fields["habit_id"])  # its owner and kind never change
    if habit is None or habit.user_id != user_id:
        if fields.get("known"):
            raise Rejected("purged", PURGED)
        raise Rejected("unknown_habit", "Habit not found")
    key = (fields["habit_id"], fields["day"])
    existing, merged = _merge(db, Entry, key, user_id, fields, **_ENTRY_RULES, only_new=False)
    if merged is None:
        return existing, False
    if habit.deleted:
        # The log of a deleted habit is deleted with it, also what arrives later.
        merged = {**merged, "deleted": True}
    row = _entry_row(habit.kind, merged)
    values = {name: row[name] for name in _ENTRY} | {"user_id": user_id}
    delta = _quota(db, Entry, user_id, existing, values)
    saved = _save(db, Entry, user_id, rev, values, ["habit_id", "day"], existed=existing is not None)
    if saved is not None:
        _counted(db, Entry, user_id, delta)
    return _finish(db, Entry, key, user_id, saved, "Entry")


# ---------------------------------------------------------------- day notes

_DAY_NOTE = ("day", "note", "updated_at", "deleted")
_DAY_NOTE_RULES: dict[str, Any] = {
    "defaults": {"note": "", "deleted": False},
    "required": (),
    "columns": _DAY_NOTE,
    "what": "Day note",
}


def _day_note_row(merged: dict[str, Any]) -> dict[str, Any]:
    """The row to store for a change of a day note, checked against every rule."""
    row = _checked_row(DayNote, DayNoteIn, merged)
    if not row["deleted"]:
        _future(row["day"])
    return row


def apply_day_note(db: Session, user_id: int, fields: dict[str, Any]) -> tuple[DayNote, bool]:
    rev = lock_user(db, user_id) + 1
    key = (user_id, fields["day"])
    existing, merged = _merge(db, DayNote, key, user_id, fields, **_DAY_NOTE_RULES, only_new=False)
    if merged is None:
        return existing, False
    row = _day_note_row(merged)
    values = {name: row[name] for name in _DAY_NOTE} | {"user_id": user_id}
    saved = _save(db, DayNote, user_id, rev, values, ["user_id", "day"], existed=existing is not None)
    return _finish(db, DayNote, key, user_id, saved, "Day note")


# ---------------------------------------------------------------- journal


def _own_habit(db: Session, user_id: int, habit_id: str | None) -> str | None:
    """The habit, if it is a live one of this account; otherwise none."""
    if habit_id is None:
        return None
    habit = db.get(Habit, habit_id)
    if habit is None or habit.user_id != user_id or habit.deleted:
        return None
    return habit_id


def _unlink_journal_habit(db: Session, user_id: int, habit_id: str) -> None:
    """Detach live journal entries from a habit that was just deleted (J1)."""
    entries = db.scalars(
        select(JournalEntry)
        .where(
            JournalEntry.user_id == user_id,
            JournalEntry.deleted.is_(False),
            JournalEntry.habit_id == habit_id,
        )
        .order_by(JournalEntry.rev)
        .execution_options(populate_existing=True)
    ).all()
    for entry in entries:
        entry.habit_id = None
        entry.updated_at = stamp(entry.updated_at)
        entry.rev = _next_rev(db, user_id)
    if entries:
        db.flush()


def ensure_main_journal(db: Session, user_id: int, now: int | None = None) -> Journal:
    """Return the account's live main journal, creating it if missing."""
    existing = db.scalar(
        select(Journal)
        .where(Journal.user_id == user_id, Journal.is_main.is_(True), Journal.deleted.is_(False))
        .execution_options(populate_existing=True)
    )
    if existing is not None:
        return existing
    rev = _next_rev(db, user_id)
    journal = Journal(
        id=str(uuid.uuid4()),
        user_id=user_id,
        name="Journal",
        color="orange",
        is_main=True,
        position=0,
        updated_at=now if now is not None else now_ms(),
        rev=rev,
        deleted=False,
    )
    db.add(journal)
    db.flush()
    return journal


def start_main_journal(db: Session, user_id: int, journal_id: str | None, now: int) -> Journal:
    """The main journal of an account being signed up (routers/account.py).

    A guest phone signing up sends its own main journal's id (DECISIONS.md
    T8), and the account's main journal gets that id, so the guest's journal
    and entries upload into it unchanged. A sign-up that replaces an
    unconfirmed one (which could never sign in, so its main journal is empty)
    swaps that empty journal for the phone's. An id already used by any other
    journal (any account's) is never taken over: the account gets a new one,
    and the phone moves its entries over after its first download.
    """
    if journal_id is None:
        return ensure_main_journal(db, user_id, now=now)
    current = db.scalar(
        select(Journal)
        .where(Journal.user_id == user_id, Journal.is_main.is_(True), Journal.deleted.is_(False))
        .execution_options(populate_existing=True)
    )
    if current is not None:
        holds = db.scalar(
            select(func.count()).select_from(JournalEntry).where(JournalEntry.journal_id == current.id)
        )
        if current.id == journal_id or holds:
            return current
        current.name, current.position, current.deleted = "", 0, True
        current.updated_at, current.rev = now, _next_rev(db, user_id)
        db.flush()
    rev = _next_rev(db, user_id)
    # DO NOTHING when the id is taken, even by a row this account can't see:
    # nothing is written, and the account gets a new id below.
    made = db.scalar(
        insert(Journal)
        .values(
            id=journal_id,
            user_id=user_id,
            name="Journal",
            color="orange",
            is_main=True,
            position=0,
            updated_at=now,
            rev=rev,
            deleted=False,
        )
        .on_conflict_do_nothing(index_elements=[Journal.id])
        .returning(Journal.id)
    )
    if made is None:
        return ensure_main_journal(db, user_id, now=now)
    return db.get(Journal, made, populate_existing=True)


def _delete_journal_entries(db: Session, user_id: int, journal_id: str) -> int:
    """Soft-delete and blank every live entry of a journal that was just deleted."""
    n = (
        db.scalar(
            select(func.count())
            .select_from(JournalEntry)
            .where(
                JournalEntry.user_id == user_id,
                JournalEntry.journal_id == journal_id,
                JournalEntry.deleted.is_(False),
            )
        )
        or 0
    )
    if not n:
        return 0
    end = db.execute(update(User).where(User.id == user_id).values(rev=User.rev + n).returning(User.rev)).scalar_one()
    db.execute(
        text(
            "UPDATE journal_entries e SET deleted = true, title = '', body = '', mood = NULL,"
            " tags = '[]'::jsonb, habit_id = NULL, category_id = NULL, journal_id = NULL,"
            " prompt_text = '', source_label = '',"
            " updated_at = GREATEST(e.updated_at + 1, :now), rev = :base + t.n"
            " FROM (SELECT id, row_number() OVER (ORDER BY day, entry_at, id) AS n FROM journal_entries"
            "  WHERE user_id = :u AND journal_id = :j AND NOT deleted) t"
            " WHERE e.id = t.id AND e.user_id = :u"
        ),
        {"u": user_id, "j": journal_id, "now": now_ms(), "base": end - n},
    )
    _counted(db, JournalEntry, user_id, (-n, 0))
    return n


_JOURNAL = ("id", "name", "color", "is_main", "position", "updated_at", "deleted")
_JOURNAL_RULES: dict[str, Any] = {
    "defaults": {"color": "orange", "is_main": False, "position": 0, "deleted": False},
    "required": ("name",),
    "columns": _JOURNAL,
    "what": "Journal",
}


def _journal_row(merged: dict[str, Any], *, existing: Journal | None = None) -> dict[str, Any]:
    """The row to store for a change of a journal, checked against every rule but the quota."""
    row = _checked_row(Journal, JournalIn, merged)
    _check_single_line(existing, row, "name")
    return row


def apply_journal(
    db: Session, user_id: int, fields: dict[str, Any], *, only_new: bool = False
) -> tuple[Journal, bool]:
    """Create, update, or delete a journal (REST and sync)."""
    rev = lock_user(db, user_id) + 1
    existing, merged = _merge(db, Journal, fields["id"], user_id, fields, **_JOURNAL_RULES, only_new=only_new)
    if merged is None:
        return existing, False
    if merged.get("deleted") and (
        (existing is not None and existing.is_main) or (existing is None and merged.get("is_main"))
    ):
        raise Rejected("main_journal", "The main journal can't be deleted.")
    row = _journal_row(merged, existing=existing)
    if existing is not None and row["is_main"] != existing.is_main:
        if row["is_main"]:
            raise Rejected("main_journal", "Only one main journal is allowed.")
        raise Rejected("main_journal", "The main journal can't be changed.")
    if (existing is None or existing.deleted) and row["is_main"] and not row["deleted"]:
        has_main = db.scalar(
            select(Journal.id)
            .where(Journal.user_id == user_id, Journal.is_main.is_(True), Journal.deleted.is_(False))
            .limit(1)
        )
        if has_main is not None:
            raise Rejected("main_journal", "Only one main journal is allowed.")
    delta = _quota(db, Journal, user_id, existing, row)
    values = {name: row[name] for name in _JOURNAL} | {"user_id": user_id}
    saved = _save(db, Journal, user_id, rev, values, ["id"], existed=existing is not None, only_new=only_new)
    if saved is not None:
        _counted(db, Journal, user_id, delta)
        if saved.deleted:
            _delete_journal_entries(db, user_id, saved.id)
    return _finish(db, Journal, row["id"], user_id, saved, "Journal")


_JOURNAL_ENTRY = (
    "id",
    "journal_id",
    "day",
    "entry_at",
    "title",
    "body",
    "mood",
    "tags",
    "habit_id",
    "category_id",
    "prompt_text",
    "source_label",
    "updated_at",
    "deleted",
)
_JOURNAL_ENTRY_RULES: dict[str, Any] = {
    "defaults": {
        "journal_id": None,
        "title": "",
        "mood": None,
        "tags": [],
        "habit_id": None,
        "category_id": None,
        "prompt_text": "",
        "source_label": "",
        "deleted": False,
    },
    "required": ("day", "entry_at", "body"),
    "columns": _JOURNAL_ENTRY,
    "what": "Journal entry",
}


def _journal_entry_row(merged: dict[str, Any], *, existing: JournalEntry | None = None) -> dict[str, Any]:
    """The row to store for a change of a journal entry, checked against every
    rule but the limits and what it points to."""
    row = _checked_row(JournalEntry, JournalEntryIn, merged)
    _check_single_line(existing, row, "title", "source_label")
    if not row["deleted"]:
        _future(row["day"])
    return row


def apply_journal_entry(
    db: Session,
    user_id: int,
    fields: dict[str, Any],
    *,
    only_new: bool = False,
    forced_source_label: str | None = None,
) -> tuple[JournalEntry, bool]:
    """Save a journal entry. User REST/Sync writes cannot forge or strip ``source_label`` (J4)."""
    rev = lock_user(db, user_id) + 1
    sanitized = {name: value for name, value in fields.items() if name != "source_label"}
    existing, merged = _merge(
        db, JournalEntry, sanitized["id"], user_id, sanitized, **_JOURNAL_ENTRY_RULES, only_new=only_new
    )
    if merged is None:
        return existing, False
    row = _journal_entry_row(merged, existing=existing)
    if not row["deleted"]:
        if row["journal_id"] is None:
            journal_id = ensure_main_journal(db, user_id).id
            rev = lock_user(db, user_id) + 1
        else:
            journal = db.get(Journal, row["journal_id"], populate_existing=True)
            if journal is None or journal.user_id != user_id or journal.deleted:
                raise Rejected("journal_deleted", "That journal was deleted.")
            journal_id = journal.id
        habit_id = _own_habit(db, user_id, row["habit_id"])
        category_id = _own_category(db, user_id, row["category_id"]) if habit_id is None else None
        source_label = (
            one_line(forced_source_label)[:60]
            if forced_source_label is not None
            else (existing.source_label if existing is not None else "")
        )
    else:
        journal_id = None
        habit_id = None
        category_id = None
        source_label = ""
    # Counted per day, all journals together: a new entry, or one moved to
    # another day, adds one to that day. A move to another journal on the same
    # day changes no day's count, so it is an edit like any other.
    counted_on = existing.day if existing is not None and not existing.deleted else None
    if not row["deleted"] and counted_on != row["day"]:
        _check_journal_entries_per_day_limit(
            db.scalar(
                select(func.count())
                .select_from(JournalEntry)
                .where(JournalEntry.user_id == user_id, JournalEntry.day == row["day"], JournalEntry.deleted.is_(False))
            )
            or 0
        )
    delta = _quota(db, JournalEntry, user_id, existing, row)
    values = {name: row[name] for name in _JOURNAL_ENTRY} | {
        "user_id": user_id,
        "journal_id": journal_id,
        "habit_id": habit_id,
        "category_id": category_id,
        "source_label": source_label,
    }
    saved = _save(
        db, JournalEntry, user_id, rev, values, ["id"], existed=existing is not None, only_new=only_new
    )
    if saved is not None:
        _counted(db, JournalEntry, user_id, delta)
    return _finish(db, JournalEntry, row["id"], user_id, saved, "Journal entry")


_JOURNAL_PROMPT = ("id", "text", "position", "updated_at", "deleted")
_JOURNAL_PROMPT_RULES: dict[str, Any] = {
    "defaults": {"position": 0, "deleted": False},
    "required": ("text",),
    "columns": _JOURNAL_PROMPT,
    "what": "Reflection prompt",
}


def apply_journal_prompt(
    db: Session, user_id: int, fields: dict[str, Any], *, only_new: bool = False
) -> tuple[JournalPrompt, bool]:
    """``only_new``: create it, or leave an existing one of this account alone."""
    rev = lock_user(db, user_id) + 1
    existing, merged = _merge(
        db, JournalPrompt, fields["id"], user_id, fields, **_JOURNAL_PROMPT_RULES, only_new=only_new
    )
    if merged is None:
        return existing, False
    row = _checked_row(JournalPrompt, JournalPromptIn, merged)
    delta = _quota(db, JournalPrompt, user_id, existing, row)
    values = {name: row[name] for name in _JOURNAL_PROMPT} | {"user_id": user_id}
    saved = _save(
        db, JournalPrompt, user_id, rev, values, ["id"], existed=existing is not None, only_new=only_new
    )
    if saved is not None:
        _counted(db, JournalPrompt, user_id, delta)
    return _finish(db, JournalPrompt, row["id"], user_id, saved, "Reflection prompt")


# ---------------------------------------------------------------- many rows at once
# For an import (services/importer.py). The result is exactly what the apply_*
# functions would leave, row after row: the same rules (the same code checks
# them), quotas, refusals and one revision per row, in order.
#
# Every record of an import is new: its id was just made up, and a check-in
# belongs to a habit that was. So all but the limits can be checked before the
# account's lock is taken (``new_*``), and only saving needs it (``save_*``).
# Day notes are the exception (a day has one, whoever wrote it): which of them
# beat what the account holds is decided while saving.

# Rows in one insert or deletion, so that none comes near the statement time limit.
BATCH_ROWS = 20_000
DELETE_ROWS = 10_000
_PLAIN_DAY = re.compile(r"[0-9]{4}-[0-9]{2}-[0-9]{2}")


@lru_cache(maxsize=50_000)
def _plain_day(value: str) -> date | None:
    """The day, if it is written the way the apps write it ("2026-12-26")."""
    if _PLAIN_DAY.fullmatch(value) is None:
        return None
    try:
        return date.fromisoformat(value)
    except ValueError:
        return None


def read_day(db: Session, fields: dict[str, Any], what: str) -> date | None:
    """The day of a row of a file, to tell whether the file said that day before.

    PostgreSQL reads more ways of writing a day than the rules do, and it is
    what finds a record by its day, so it is asked about an unusual one. Refused
    here is only what it can't read. None: no day the rules accept either.
    For ``new_*`` only: it ends ``db``'s transaction."""
    value = fields.get("day")
    day = _plain_day(value) if isinstance(value, str) else None
    if day is not None:
        return day
    try:
        if "day" in fields:
            written = db.scalar(select(cast(literal(value, Date), Text)))
            return _plain_day(written) if written is not None else None
    except (DataError, ProgrammingError, UnicodeError):
        pass
    finally:
        db.rollback()  # no transaction is left open: nothing was changed
    raise Rejected(
        "invalid",
        f"A {what} in this file has no day, or one that can't be read. A day looks like 2026-12-26.",
    )


class NewRows:
    """New records of one table, checked and waiting to be saved. Kept column
    by column: an object for each of 365,000 check-ins would take many times
    the memory. What all rows share (the account, the time) isn't kept."""

    def __init__(self, model, names: tuple[str, ...]) -> None:
        self.model = model
        self.columns: dict[str, list[Any]] = {
            name: [] for name in names if name not in ("updated_at", "deleted")
        }

    def add(self, row: dict[str, Any]) -> None:
        for name, values in self.columns.items():
            values.append(row[name])

    def __len__(self) -> int:
        return len(next(iter(self.columns.values())))


def new_categories() -> NewRows:
    return NewRows(Category, _CATEGORY)


def new_category(fields: dict[str, Any]) -> dict[str, Any]:
    """The row ``apply_category`` would store for a new routine, or its refusal."""
    return _category_row(_merged(None, fields, **_CATEGORY_RULES))  # type: ignore[arg-type]


def new_groups() -> NewRows:
    return NewRows(Group, _GROUP)


def new_group(fields: dict[str, Any]) -> dict[str, Any]:
    """The row ``apply_group`` would store for a new group, or its refusal."""
    return _group_row(_merged(None, fields, **_GROUP_RULES))  # type: ignore[arg-type]


def new_habits() -> NewRows:
    return NewRows(Habit, _HABIT)


def new_habit(fields: dict[str, Any]) -> dict[str, Any]:
    """The row ``apply_habit`` would store for a new habit, whose routines and
    group (if it has any) are new ones of the same account."""
    row = _habit_row(_merged(None, fields, **_HABIT_RULES), starts=True)  # type: ignore[arg-type]
    ids = list(dict.fromkeys(row["category_ids"]))
    return {
        **row,
        "category_id": ids[0] if ids else None,
        "category_ids": ids,
        "schedule": _stored_schedule(row["schedule"]),
    }


def new_entries() -> NewRows:
    return NewRows(Entry, _ENTRY)


def new_entry(kind: str, fields: dict[str, Any]) -> dict[str, Any]:
    """The row ``apply_entry`` would store for a day without one, of a new habit of this ``kind``."""
    return _entry_row(kind, _merged(None, fields, **_ENTRY_RULES))  # type: ignore[arg-type]


def new_day_notes() -> NewRows:
    return NewRows(DayNote, _DAY_NOTE)


def new_day_note(fields: dict[str, Any]) -> dict[str, Any]:
    """The row ``apply_day_note`` would store. A note that isn't mentioned
    stays None: on a day that has one already, it is kept."""
    row = _day_note_row(_merged(None, fields, **_DAY_NOTE_RULES))  # type: ignore[arg-type]
    return row if "note" in fields else {**row, "note": None}


def new_journals() -> NewRows:
    return NewRows(Journal, _JOURNAL)


def new_journal(fields: dict[str, Any]) -> dict[str, Any]:
    """The row ``apply_journal`` would store for a new journal that isn't the main one."""
    return _journal_row(_merged(None, fields, **_JOURNAL_RULES))  # type: ignore[arg-type]


def new_journal_entries() -> NewRows:
    return NewRows(JournalEntry, _JOURNAL_ENTRY)


def new_journal_entry(fields: dict[str, Any]) -> dict[str, Any]:
    """The row ``apply_journal_entry`` would store for a new entry, whose habit
    or routine is a new one of the same account. No journal: the main one."""
    # An import can't forge ``source_label`` either (J4).
    sanitized = {name: value for name, value in fields.items() if name != "source_label"}
    row = _journal_entry_row(_merged(None, sanitized, **_JOURNAL_ENTRY_RULES))  # type: ignore[arg-type]
    return {**row, "source_label": ""}


def new_journal_prompts() -> NewRows:
    return NewRows(JournalPrompt, _JOURNAL_PROMPT)


def new_journal_prompt(fields: dict[str, Any]) -> dict[str, Any]:
    """The row ``apply_journal_prompt`` would store for a new prompt."""
    return _checked_row(JournalPrompt, JournalPromptIn, _merged(None, fields, **_JOURNAL_PROMPT_RULES))  # type: ignore[arg-type]


def limits_allow(db: Session, user_id: int, many: Iterable[NewRows]) -> bool:
    """Whether no limit can refuse any of these rows, as the account is now."""
    for rows in many:
        # One more: the main journal, when the account has none.
        n = len(rows) + int(rows.model is Journal)
        counts = _counts(db, rows.model, user_id, adding=n)
        if counts.stored + n > _stored_limit(rows.model) or counts.live + n > _quota_numbers(rows.model)[0]:
            return False
        if rows.model is Habit:
            adding = rows.columns["archived_on"].count(None)
            if active_habits(db, user_id) + adding > get_settings().max_active_habits:
                return False
        if rows.model is JournalEntry:
            on_day = _journal_entries_per_day(db, user_id) + Counter(rows.columns["day"])
            if max(on_day.values(), default=0) > get_settings().max_journal_entries_per_day:
                return False
    return True


def _journal_entries_per_day(db: Session, user_id: int) -> Counter[date]:
    counted = db.execute(
        select(JournalEntry.day, func.count())
        .where(JournalEntry.user_id == user_id, JournalEntry.deleted.is_(False))
        .group_by(JournalEntry.day)
    )
    return Counter({day: count for day, count in counted})


def _add_to_quota(db: Session, model, user_id: int, n: int) -> None:
    """``_quota`` and ``_counted`` for ``n`` new rows, one after the other."""
    counts = _counts(db, model, user_id, adding=n)
    fits = min(_stored_limit(model) - counts.stored, _quota_numbers(model)[0] - counts.live)
    if n > fits:
        _counted(db, model, user_id, (max(fits, 0), max(fits, 0)))
        _quota(db, model, user_id, None, {"deleted": False})  # refuses the first that doesn't fit
    _counted(db, model, user_id, (n, n))


def save_new(db: Session, user_id: int, rows: NewRows, now: int) -> None:
    """Save checked new rows, changed at ``now``, within the account's limits."""
    model, columns = rows.model, rows.columns
    lock_user(db, user_id)
    if not len(rows):
        return
    if model is Habit:
        active = active_habits(db, user_id)
        for archived_on in columns["archived_on"]:
            if archived_on is None:
                _check_active_habits_limit(active)
                active += 1
            _add_to_quota(db, model, user_id, 1)
    elif model is JournalEntry:
        on_day = _journal_entries_per_day(db, user_id)
        for day in columns["day"]:
            _check_journal_entries_per_day_limit(on_day[day])
            on_day[day] += 1
            _add_to_quota(db, model, user_id, 1)
    else:
        _add_to_quota(db, model, user_id, len(rows))
    _insert(db, user_id, rows, now)


def _insert(db: Session, user_id: int, rows: NewRows, now: int, *, changing: bool = False) -> None:
    """Insert the rows in parts, each row with a revision of its own, in order
    (rules 2 and 3). ``changing``: a row may also replace an older one.

    Each part is one statement that takes the columns as arrays: far quicker
    than a statement per row, which is what a list of rows becomes."""
    table = rows.model.__table__
    key = [column.name for column in table.primary_key]
    # Sent as text, and turned into what the column holds by the database.
    as_text = {name: isinstance(table.c[name].type, JSONB | Uuid) for name in rows.columns}
    for first in range(0, len(rows), BATCH_ROWS):
        part = {name: values[first : first + BATCH_ROWS] for name, values in rows.columns.items()}
        for name in part:
            if isinstance(table.c[name].type, JSONB):
                part[name] = [json.dumps(value) for value in part[name]]
        n = len(next(iter(part.values())))
        # (Not the column's own type for text: a cast to VARCHAR(100) would cut it off.)
        types = {
            name: Text() if as_text[name] or table.c[name].type.python_type is str else table.c[name].type
            for name in part
        }
        sent = func.unnest(
            *(bindparam(None, values, ARRAY(types[name]), unique=True) for name, values in part.items())
        ).table_valued(*(column(name, types[name]) for name in part), with_ordinality="n", name="sent").render_derived()
        rev = lock_user(db, user_id)
        chosen = {name: cast(sent.c[name], table.c[name].type) if as_text[name] else sent.c[name] for name in part} | {
            "user_id": literal(user_id),
            "updated_at": literal(now, BigInteger),
            "deleted": literal(False),
            "rev": literal(rev, BigInteger) + sent.c.n,
        }
        statement = insert(table).from_select(
            list(chosen), select(*(value.label(name) for name, value in chosen.items())), include_defaults=False
        )
        if changing:
            statement = _or_change(statement, rows.model, user_id, key, list(chosen))
        else:
            statement = statement.on_conflict_do_nothing(index_elements=key)
        saved = db.execute(statement, execution_options={"preserve_rowcount": True})
        if saved.rowcount != n:  # type: ignore[attr-defined]
            # As in ``_finish``: an id is another account's.
            raise Rejected("not_found", f"{_WHAT[rows.model]} not found")
        db.execute(update(User).where(User.id == user_id).values(rev=rev + n))


_WHAT = {
    Category: _CATEGORY_RULES["what"],
    Group: _GROUP_RULES["what"],
    Habit: _HABIT_RULES["what"],
    Entry: _ENTRY_RULES["what"],
    DayNote: _DAY_NOTE_RULES["what"],
    Journal: _JOURNAL_RULES["what"],
    JournalEntry: _JOURNAL_ENTRY_RULES["what"],
    JournalPrompt: _JOURNAL_PROMPT_RULES["what"],
}


def day_notes_changed(db: Session, user_id: int) -> dict[date, int]:
    """The days that have a note (or its deletion marker), and when it changed."""
    changed = db.execute(select(DayNote.day, DayNote.updated_at).where(DayNote.user_id == user_id))
    return {day: updated_at for day, updated_at in changed}


def after_day_notes(db: Session, user_id: int, now: int) -> int:
    """``now``, or just after the newest change of any of the account's day
    notes: a time at which a day note beats what its day holds, a deletion made
    at ``now`` included. (A day has one note, so a new one can't have a new id.)"""
    newest = db.scalar(select(func.max(DayNote.updated_at)).where(DayNote.user_id == user_id))
    return max(now, (newest or 0) + 1)


def save_day_notes(db: Session, user_id: int, rows: NewRows, at: int) -> None:
    """Save checked day notes, one per day at most, changed at ``at``: each
    where the account holds none, or an older one."""
    lock_user(db, user_id)
    at = _clamp(at)
    taken = day_notes_changed(db, user_id)
    winning = new_day_notes()
    for day, note in zip(rows.columns["day"], rows.columns["note"], strict=True):
        if day in taken and at <= taken[day]:
            continue  # the server's is as new: it stays, as in ``_merged``
        if day in taken and note is None:
            _insert(db, user_id, winning, at, changing=True)
            winning = new_day_notes()
            apply_day_note(db, user_id, {"day": day, "updated_at": at, "deleted": False})
            continue
        winning.add({"day": day, "note": note or ""})
    _insert(db, user_id, winning, at, changing=True)


def logged_habits(db: Session, user_id: int) -> set[str]:
    """The habits that have a live entry."""
    query = select(Entry.habit_id).where(Entry.user_id == user_id, Entry.deleted.is_(False)).distinct()
    return set(db.scalars(query))


def delete_all_live(db: Session, user_id: int, model: type[Entry | DayNote | JournalEntry], now: int) -> None:
    """Delete (and blank) every live entry, day note or journal entry of the
    account, as its apply_* function does with ``deleted`` at the time ``now``:
    each gets a revision of its own, and one changed later than ``now`` stays."""
    table = model.__table__
    keys = [column for column in table.primary_key if column.name != "user_id"]
    order = [table.c.day, *(column for column in keys if column.name != "day")]
    now = _clamp(now)
    # Right after rows arrive, PostgreSQL still believes the account has almost
    # none, and then matches every row with the whole list of rows to delete (a
    # nested loop): a large account runs into the statement time limit.
    db.execute(text("SET LOCAL enable_nestloop = off"))
    n = DELETE_ROWS
    while n == DELETE_ROWS:
        rev = lock_user(db, user_id)
        part = (
            select(*keys, func.row_number().over(order_by=order).label("n"))
            .where(table.c.user_id == user_id, table.c.deleted.is_(False), table.c.updated_at < now)
            .order_by(*order)
            .limit(DELETE_ROWS)
            .subquery()
        )
        n = db.execute(
            update(table)
            .where(table.c.user_id == user_id, *(column == part.c[column.name] for column in keys))
            .values(**blanked(model, {}), deleted=True, updated_at=now, rev=rev + part.c.n)
        ).rowcount
        if n:
            db.execute(update(User).where(User.id == user_id).values(rev=rev + n))
            _counted(db, model, user_id, (-n, 0))
    db.execute(text("SET LOCAL enable_nestloop TO DEFAULT"))
