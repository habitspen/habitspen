"""Two-way sync for the offline-capable mobile app.

The device sends what it changed since its last sync (at most
``MAX_UPLOAD_ROWS`` rows per request; it splits bigger uploads) together with
the cursor it got back last time. The server:

1. checks and saves each row on its own (services/store.py, the same rules as
   the web app). A row that breaks a rule is listed in ``rejected`` with the
   reason and the server's own version of that record, if any; the other rows
   are saved anyway.
2. answers with what changed on the server since that cursor, at most
   ``DOWNLOAD_PAGE_ROWS`` rows at a time, plus the new cursor. ``more`` says
   another page is waiting; the device asks again straight away.
3. names the database (``database.id``). The id changes when the database is
   restored from a backup; the device then starts over (schemas.DatabaseInfo).

Deletion markers are removed after ``deleted_retention_days``
(app/housekeeping.py), and ``users.purged_rev`` is the newest revision removed.
A device whose cursor is below it may have missed a deletion, so it is told to
start fresh (``restart: "purged"``) before anything it sent is saved. Apps
before 1.3.0 don't understand that and get 426 "Update required" instead; they
keep working offline until updated. The check is made again after the rows are
read, because the job may remove markers while this request runs.

Losing a reply is harmless: the device sends the same rows with the same
cursor again, and saving the same change twice changes nothing.

Every row obeys the account ceilings (app/config.py): a row that would add
past them is refused with reason "quota", and the rest is saved.
"""

from datetime import date
from typing import Any

from fastapi import APIRouter, Request
from pydantic import BaseModel, ValidationError
from sqlalchemy import select, union_all

from ..deps import AuthDep, DbDep
from ..models import Category, DayNote, Entry, Group, Habit, Journal, JournalEntry, JournalPrompt, User
from ..schemas import (
    CategoryIn,
    CategoryRow,
    DatabaseInfo,
    DayNoteIn,
    DayNoteRow,
    EntryIn,
    EntryRow,
    GroupIn,
    GroupRow,
    HabitIn,
    HabitRow,
    JournalEntryIn,
    JournalEntryRow,
    JournalIn,
    JournalPromptIn,
    JournalPromptRow,
    JournalRow,
    Rejection,
    SyncChanges,
    SyncIn,
    SyncOut,
    describe,
    is_uuid,
    with_names_on_one_line,
)
from ..services import store
from ..versions import require_android

router = APIRouter(tags=["sync"])

DOWNLOAD_PAGE_ROWS = 1000
# The first phone app that can start fresh after a purge.
RESTART_ANDROID_VERSION = "1.3.0"

# Order matters: habits refer to categories and groups, entries refer to
# habits, journal_entries refer to journals/habits/categories.
TABLES: list[tuple[str, type, type[BaseModel], type[BaseModel], Any]] = [
    ("categories", Category, CategoryIn, CategoryRow, store.apply_category),
    ("groups", Group, GroupIn, GroupRow, store.apply_group),
    ("habits", Habit, HabitIn, HabitRow, store.apply_habit),
    ("entries", Entry, EntryIn, EntryRow, store.apply_entry),
    ("day_notes", DayNote, DayNoteIn, DayNoteRow, store.apply_day_note),
    ("journals", Journal, JournalIn, JournalRow, store.apply_journal),
    ("journal_prompts", JournalPrompt, JournalPromptIn, JournalPromptRow, store.apply_journal_prompt),
    ("journal_entries", JournalEntry, JournalEntryIn, JournalEntryRow, store.apply_journal_entry),
]


def _parse(schema: type[BaseModel], raw: Any) -> dict[str, Any]:
    """The fields the device sent, checked; only those it actually sent."""
    raw = with_names_on_one_line(raw)
    try:
        return schema.model_validate(raw).model_dump(exclude_unset=True)
    except ValidationError as error:
        raise store.Rejected("invalid", describe(error)) from None


def _day(value: Any) -> date | None:
    try:
        return date.fromisoformat(value) if isinstance(value, str) else None
    except ValueError:
        return None


def _key(table: str, raw: Any, user_id: int):
    """The database key of an uploaded row, if it has a usable one."""
    if not isinstance(raw, dict):
        return None
    if table in ("categories", "groups", "habits", "journals", "journal_prompts", "journal_entries"):
        value = raw.get("id")
        return value if isinstance(value, str) and is_uuid(value) else None
    day = _day(raw.get("day"))
    if day is None:
        return None
    if table == "day_notes":
        return (user_id, day)
    habit_id = raw.get("habit_id")
    return (habit_id, day) if isinstance(habit_id, str) and is_uuid(habit_id) else None


def _row_key(table: str, row: Any) -> Any:
    """The primary key of a database model instance for deduplication."""
    if table in ("categories", "groups", "habits", "journals", "journal_prompts", "journal_entries"):
        return row.id
    if table == "entries":
        return (row.habit_id, row.day)
    return (row.user_id, row.day)


def _behind_purge(db, user_id: int, cursor: int) -> bool:
    """Whether deletion markers this device hadn't seen were removed since."""
    purged = db.scalar(select(User.purged_rev).where(User.id == user_id)) or 0
    return 0 < cursor < purged


def _start_fresh(request: Request, db) -> SyncOut:
    db.rollback()
    require_android(request, RESTART_ANDROID_VERSION)
    identity = store.database_identity(db)
    db.commit()
    return SyncOut(
        cursor=0,
        database=DatabaseInfo(id=identity.id, after_restore=identity.after_restore),
        changes=SyncChanges(),
        restart="purged",
    )


@router.post("/sync", response_model=SyncOut)
def sync(body: SyncIn, request: Request, auth: AuthDep, db: DbDep) -> SyncOut:
    """One round of the phone's sync: save what it uploads, row by row (a
    refused row is listed in `rejected`, the rest is saved), then send what
    changed since its cursor, a page at a time (`more`). A phone behind the
    purge is told to start fresh instead ("Sync and app versions" in
    backend/AGENTS.md; the order of the reads below matters, see there)."""
    # Uses AuthDep, not WriteAuthDep: saving takes the account's lock in the
    # store, so a sync with nothing to upload reads without holding anyone up.
    user_id = auth.user.id
    if _behind_purge(db, user_id, body.cursor):
        return _start_fresh(request, db)

    # Rows where the server had a newer version than the device sent. They are
    # returned even if the device's cursor says it has seen them, so the two
    # sides cannot stay out of step.
    stale: dict[str, list] = {table: [] for table, *_ in TABLES}
    rejected: list[Rejection] = []
    deleted_categories: list[str] = []
    deleted_groups: list[str] = []

    for table, model, schema, row_schema, apply in TABLES:
        for index, raw in enumerate(getattr(body.changes, table)):
            try:
                fields = _parse(schema, raw)
                server_row, accepted = apply(db, user_id, fields)
            except store.Rejected as refusal:
                key = _key(table, raw, user_id)
                current = store.owned(db, model, key, user_id) if key is not None else None
                rejected.append(
                    Rejection(
                        table=table,
                        index=index,
                        reason=refusal.reason,
                        message=refusal.message,
                        server=row_schema.model_validate(current).model_dump(mode="json") if current else None,
                    )
                )
                continue
            if not accepted and server_row.updated_at != fields["updated_at"]:
                stale[table].append(server_row)
            elif accepted and server_row.deleted:
                # A deletion comes back blank, so the device's copy loses its
                # text too (store.blanked).
                stale[table].append(server_row)
                if table == "categories":
                    deleted_categories.append(server_row.id)
                elif table == "groups":
                    deleted_groups.append(server_row.id)

    if deleted_categories:
        # Run after all tables so simultaneous category + habit/journal deletions
        # leave deleted rows deleted and only clean live habits and journal entries.
        for cid in deleted_categories:
            store.uncategorise_habits(db, user_id, cid)
    for gid in deleted_groups:
        store.ungroup_habits(db, user_id, gid)

    # The newest cursor is read BEFORE the changed rows, never after. Every
    # revision up to it is already committed (services/store.py, rule 2), so
    # the reads below return all of them. A change committed meanwhile has a
    # higher revision: it comes with a later sync. Read after the rows, the
    # cursor could pass a change the reads missed, and this device would never
    # receive it.
    newest = db.scalar(select(User.rev).where(User.id == user_id)) or 0

    # One page: the changes with the lowest revisions after the device's
    # cursor. Revisions are unique per account, so the page ends at the
    # DOWNLOAD_PAGE_ROWS-th of them. A row changed again while this runs moves
    # to a revision above ``newest`` and comes with a later page instead.
    revisions = union_all(
        *(
            select(model.rev).where(model.user_id == user_id, model.rev > body.cursor, model.rev <= newest)
            for _, model, *_ in TABLES
        )
    ).subquery()
    page_end = db.scalar(
        select(revisions.c.rev).order_by(revisions.c.rev).offset(DOWNLOAD_PAGE_ROWS - 1).limit(1)
    )
    cursor = page_end if page_end is not None else newest

    def changed(model, table: str) -> list:
        rows = list(
            db.scalars(
                select(model)
                .where(model.user_id == user_id, model.rev > body.cursor, model.rev <= cursor)
                .order_by(model.rev)
            )
        )
        included = {_row_key(table, r) for r in rows}
        for r in stale[table]:
            key = _row_key(table, r)
            if key not in included:
                included.add(key)
                rows.append(r)
        return rows

    changes = SyncChanges(
        categories=[CategoryRow.model_validate(r) for r in changed(Category, "categories")],
        groups=[GroupRow.model_validate(r) for r in changed(Group, "groups")],
        habits=[HabitRow.model_validate(r) for r in changed(Habit, "habits")],
        entries=[EntryRow.model_validate(r) for r in changed(Entry, "entries")],
        day_notes=[DayNoteRow.model_validate(r) for r in changed(DayNote, "day_notes")],
        journals=[JournalRow.model_validate(r) for r in changed(Journal, "journals")],
        journal_prompts=[JournalPromptRow.model_validate(r) for r in changed(JournalPrompt, "journal_prompts")],
        journal_entries=[JournalEntryRow.model_validate(r) for r in changed(JournalEntry, "journal_entries")],
    )
    if _behind_purge(db, user_id, body.cursor):
        return _start_fresh(request, db)
    identity = store.database_identity(db)
    db.commit()
    return SyncOut(
        # After a restore the device's cursor can be ahead of the database;
        # the reply's cursor is then lower, and the new database id tells the
        # device to start over.
        cursor=cursor,
        more=cursor < newest,
        database=DatabaseInfo(id=identity.id, after_restore=identity.after_restore),
        changes=changes,
        rejected=rejected,
    )
