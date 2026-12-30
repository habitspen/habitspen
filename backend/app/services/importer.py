"""Bulk import service for JSON, CSV, and third-party tracker migrations.

An import has two parts (app/import_jobs.py runs them):

- ``prepare`` takes nearly all the time and changes nothing. It gives every
  record a new id, checks every row and leaves compact lists. The account isn't
  locked meanwhile, so its devices go on saving.
- ``save`` does the rest in one transaction, with the account's lock: the
  limits (the account may have changed since), what "Replace all" deletes, the
  rows, and Recent activity.

The outcome is the same as saving the file's rows one by one, in order: the
rows, their revisions, and which refusal is given when several could be.
"""

import uuid
from collections import Counter
from collections.abc import Callable
from dataclasses import dataclass, field
from datetime import date
from typing import Any, Literal

from pydantic import BaseModel, Field, model_validator
from sqlalchemy import func, select
from sqlalchemy.orm import Session

from ..config import get_settings
from ..errors import Rejected
from ..models import (
    Activity,
    Category,
    DayNote,
    Entry,
    Group,
    Habit,
    Journal,
    JournalEntry,
    JournalPrompt,
)
from ..schemas import with_names_on_one_line
from . import store


class ImportPayload(BaseModel):
    mode: Literal["merge", "replace"] = "merge"
    categories: list[dict[str, Any]] = Field(default_factory=list, max_length=256)
    groups: list[dict[str, Any]] = Field(default_factory=list, max_length=256)
    habits: list[dict[str, Any]] = Field(default_factory=list, max_length=2_048)
    entries: list[dict[str, Any]] = Field(default_factory=list, max_length=365_000)
    day_notes: list[dict[str, Any]] = Field(default_factory=list, max_length=50_000)
    journals: list[dict[str, Any]] = Field(default_factory=list, max_length=64)
    journal_entries: list[dict[str, Any]] = Field(default_factory=list, max_length=50_000)
    journal_prompts: list[dict[str, Any]] = Field(default_factory=list, max_length=200)

    @model_validator(mode="after")
    def _names_on_one_line(self) -> "ImportPayload":
        """A file saved before names had to be one line is still imported whole."""
        for rows in (self.categories, self.groups, self.habits, self.journals, self.journal_entries):
            rows[:] = map(with_names_on_one_line, rows)
        return self


class ImportCounts(BaseModel):
    categories: int = 0
    groups: int = 0
    habits: int = 0
    entries: int = 0
    day_notes: int = 0
    journals: int = 0
    journal_entries: int = 0
    journal_prompts: int = 0


class ImportOut(BaseModel):
    mode: Literal["merge", "replace"]
    imported: ImportCounts


def _count_live(db: Session, model: type[Any], user_id: int) -> int:
    return int(
        db.scalar(
            select(func.count())
            .select_from(model)
            .where(model.user_id == user_id, model.deleted.is_(False))
        )
        or 0
    )


def _live_entries_per_day(db: Session, user_id: int) -> Counter[str]:
    rows = db.execute(
        select(JournalEntry.day, func.count())
        .where(JournalEntry.user_id == user_id, JournalEntry.deleted.is_(False))
        .group_by(JournalEntry.day)
    ).all()
    return Counter({day.isoformat(): int(count) for day, count in rows})


@dataclass
class _Sizes:
    """What the ceilings need to know of a file, once it has been taken apart."""

    mode: Literal["merge", "replace"]
    categories: int
    groups: list[str]  # what their names are compared by
    habits: int
    active_habits: int
    journals: int  # without the main one
    main_journal: bool
    journal_prompts: int
    journal_days: list[str]

    @classmethod
    def of(cls, payload: ImportPayload) -> "_Sizes":
        return cls(
            mode=payload.mode,
            categories=len(payload.categories),
            groups=[store.group_name_key(str(g.get("name") or "")) for g in payload.groups],
            habits=len(payload.habits),
            active_habits=sum(1 for h in payload.habits if not h.get("archived_on")),
            journals=sum(1 for j in payload.journals if not j.get("is_main")),
            main_journal=any(bool(j.get("is_main")) for j in payload.journals),
            journal_prompts=len(payload.journal_prompts),
            journal_days=[str(je.get("day") or "") for je in payload.journal_entries],
        )


def _precheck_ceilings(
    db: Session,
    user_id: int,
    sizes: _Sizes,
    *,
    main_journal_exists: bool,
) -> None:
    settings = get_settings()
    live_cats = 0 if sizes.mode == "replace" else _count_live(db, Category, user_id)
    live_habits = 0 if sizes.mode == "replace" else _count_live(db, Habit, user_id)
    live_active = 0 if sizes.mode == "replace" else store.active_habits(db, user_id)
    live_journals = 1 if (sizes.mode == "replace" and main_journal_exists) else (
        0 if sizes.mode == "replace" else _count_live(db, Journal, user_id)
    )
    live_prompts = 0 if sizes.mode == "replace" else _count_live(db, JournalPrompt, user_id)

    total_journals = live_journals + sizes.journals + (
        0 if (main_journal_exists or not sizes.main_journal) else 1
    )

    if live_cats + sizes.categories > settings.max_categories:
        raise Rejected(
            "limit_reached",
            f"Import exceeds the maximum of {settings.max_categories} routines.",
        )
    # A group the account has by that name takes no room (``_join_groups``).
    held = {} if sizes.mode == "replace" else store.groups_by_name(db, user_id)
    live_groups = 0 if sizes.mode == "replace" else _count_live(db, Group, user_id)
    if live_groups + sum(name not in held for name in sizes.groups) > settings.max_groups:
        raise Rejected(
            "limit_reached",
            f"Import exceeds the maximum of {settings.max_groups} groups.",
        )
    if live_active + sizes.active_habits > settings.max_active_habits:
        raise Rejected(
            "limit_reached",
            f"Import exceeds the maximum of {settings.max_active_habits} active habits.",
        )
    if live_habits + sizes.habits > settings.max_habits:
        raise Rejected(
            "limit_reached",
            f"Import exceeds the maximum of {settings.max_habits} total habits.",
        )
    if total_journals > settings.max_journals:
        raise Rejected(
            "limit_reached",
            f"Import exceeds the maximum of {settings.max_journals} journals.",
        )
    if live_prompts + sizes.journal_prompts > settings.max_journal_prompts:
        raise Rejected(
            "limit_reached",
            f"Import exceeds the maximum of {settings.max_journal_prompts} reflection prompts.",
        )

    day_counts = Counter() if sizes.mode == "replace" else _live_entries_per_day(db, user_id)
    for day in sizes.journal_days:
        if day:
            day_counts[day] += 1
            if day_counts[day] > settings.max_journal_entries_per_day:
                raise Rejected(
                    "limit_reached",
                    f"Import exceeds the maximum of {settings.max_journal_entries_per_day} journal entries on {day}.",
                )


def _wipe_for_replace(db: Session, user_id: int, now: int) -> None:
    store.delete_all_live(db, user_id, JournalEntry, now)
    for jp in db.scalars(
        select(JournalPrompt).where(JournalPrompt.user_id == user_id, JournalPrompt.deleted.is_(False)).order_by(JournalPrompt.rev)
    ).all():
        store.apply_journal_prompt(db, user_id, {"id": jp.id, "updated_at": now, "deleted": True})
    for j in db.scalars(
        select(Journal)
        .where(Journal.user_id == user_id, Journal.deleted.is_(False), Journal.is_main.is_(False))
        .order_by(Journal.rev)
    ).all():
        store.apply_journal(db, user_id, {"id": j.id, "updated_at": now, "deleted": True})
    store.delete_all_live(db, user_id, Entry, now)
    store.delete_all_live(db, user_id, DayNote, now)
    # Asked once, not per habit: only entries changed later than ``now`` are left.
    logged = store.logged_habits(db, user_id)
    for h in db.scalars(
        select(Habit).where(Habit.user_id == user_id, Habit.deleted.is_(False)).order_by(Habit.rev)
    ).all():
        store.apply_habit(
            db, user_id, {"id": h.id, "updated_at": now, "deleted": True}, log_gone=h.id not in logged
        )
    for c in db.scalars(
        select(Category).where(Category.user_id == user_id, Category.deleted.is_(False)).order_by(Category.rev)
    ).all():
        store.apply_category(db, user_id, {"id": c.id, "updated_at": now, "deleted": True})
    for g in db.scalars(
        select(Group).where(Group.user_id == user_id, Group.deleted.is_(False)).order_by(Group.rev)
    ).all():
        store.apply_group(db, user_id, {"id": g.id, "updated_at": now, "deleted": True})


# ---------------------------------------------------------------- prepare

# Rows between two looks at whether the import was cancelled.
LOOK_EVERY_ROWS = 2_000


@dataclass
class Prepared:
    """A file taken apart and checked, ready to be saved."""

    sizes: _Sizes
    imported: ImportCounts = field(default_factory=ImportCounts)
    categories: store.NewRows = field(default_factory=store.new_categories)
    groups: store.NewRows = field(default_factory=store.new_groups)
    habits: store.NewRows = field(default_factory=store.new_habits)
    entries: store.NewRows = field(default_factory=store.new_entries)
    day_notes: store.NewRows = field(default_factory=store.new_day_notes)
    # In the file's order: new journals, and new names for the main one.
    journals: list[store.NewRows | dict[str, Any]] = field(default_factory=list)
    # Without a journal: in the main one, which may only be made while saving.
    journal_entries: store.NewRows = field(default_factory=store.new_journal_entries)
    journal_prompts: store.NewRows = field(default_factory=store.new_journal_prompts)
    # The file's next row is refused, but a limit or the main journal's new name
    # may refuse one before it, and that is known only while saving.
    refusal: Rejected | None = None

    def nothing_else_can_refuse(self, db: Session, user_id: int) -> bool:
        if any(isinstance(step, dict) for step in self.journals):
            return False
        many = [
            self.categories, self.groups, self.habits, self.entries, self.journal_entries, self.journal_prompts,
        ]
        return store.limits_allow(db, user_id, [*many, *(j for j in self.journals if isinstance(j, store.NewRows))])


def _main_journal(db: Session, user_id: int) -> Journal | None:
    return db.scalar(
        select(Journal).where(Journal.user_id == user_id, Journal.is_main.is_(True), Journal.deleted.is_(False))
    )


def prepare(
    db: Session, user_id: int, payload: ImportPayload, look: Callable[[], None] = lambda: None
) -> Prepared:
    """Check the whole file and give its records new ids; nothing is changed.

    Raises ``Rejected`` when a row can't be imported whatever happens. Takes
    ``payload`` apart (its lists are emptied as they are done with), calls
    ``look`` now and then, which may raise to stop, and leaves no transaction
    of ``db`` open while it computes."""
    ready = Prepared(_Sizes.of(payload))
    _precheck_ceilings(db, user_id, ready.sizes, main_journal_exists=_main_journal(db, user_id) is not None)
    db.commit()
    try:
        _prepare_rows(db, user_id, payload, ready, look)
    except Rejected as refusal:
        if ready.nothing_else_can_refuse(db, user_id):
            raise
        ready.refusal = refusal
    finally:
        db.rollback()
    return ready


def _prepare_rows(
    db: Session, user_id: int, payload: ImportPayload, ready: Prepared, look: Callable[[], None]
) -> None:
    now = store.now_ms()  # for the checks: saving gives every row its time
    new = {"updated_at": now, "deleted": False}
    imported = ready.imported
    cat_map: dict[str, str] = {}
    group_map: dict[str, str] = {}
    habit_map: dict[str, str] = {}
    journal_map: dict[str, str] = {}
    kinds: dict[str, str] = {}
    rows_seen = 0

    def tick() -> None:
        nonlocal rows_seen
        rows_seen += 1
        if rows_seen % LOOK_EVERY_ROWS == 0:
            look()

    for raw in payload.categories:
        old_id = str(raw.get("id") or "")
        new_id = str(uuid.uuid4())
        if old_id:
            cat_map[old_id] = new_id
        ready.categories.add(store.new_category({**raw, **new, "id": new_id}))
        imported.categories += 1
    payload.categories = []

    for raw in payload.groups:
        old_id = str(raw.get("id") or "")
        new_id = str(uuid.uuid4())
        if old_id:
            group_map[old_id] = new_id
        ready.groups.add(store.new_group({**raw, **new, "id": new_id}))
        imported.groups += 1
    payload.groups = []
    look()

    for raw in payload.habits:
        tick()
        old_id = str(raw.get("id") or "")
        new_id = str(uuid.uuid4())
        if old_id:
            habit_map[old_id] = new_id
        raw_cids = raw.get("category_ids")
        remapped_cids = (
            [cat_map[str(cid)] for cid in raw_cids if str(cid) in cat_map]
            if isinstance(raw_cids, list)
            else []
        )
        raw_cid = raw.get("category_id")
        remapped_cid = cat_map.get(str(raw_cid)) if raw_cid else (remapped_cids[0] if remapped_cids else None)
        if remapped_cid and remapped_cid not in remapped_cids:
            remapped_cids.insert(0, remapped_cid)
        habit = store.new_habit(
            {
                **raw,
                **new,
                "id": new_id,
                "category_id": remapped_cid,
                "category_ids": remapped_cids,
                # None: the file names no group for it, or one that isn't in it.
                "group_id": group_map.get(str(raw.get("group_id") or "")),
            }
        )
        kinds[new_id] = habit["kind"]
        ready.habits.add(habit)
        imported.habits += 1
    payload.habits = []
    look()

    _prepare_entries(db, payload, ready, new, habit_map, kinds, tick)
    payload.entries = []
    look()

    _prepare_day_notes(db, user_id, payload, ready, new, tick)
    payload.day_notes = []
    look()

    for raw in payload.journals:
        old_id = str(raw.get("id") or "")
        if raw.get("is_main"):
            if old_id:
                # The main one: it is filled in while saving.
                journal_map[old_id] = ""
            if payload.mode == "replace" and raw.get("name"):
                ready.journals.append({name: raw[name] for name in ("name", "color") if name in raw})
            continue
        new_id = str(uuid.uuid4())
        if old_id:
            journal_map[old_id] = new_id
        journal = store.new_journal({**raw, **new, "id": new_id, "is_main": False})
        if not ready.journals or isinstance(ready.journals[-1], dict):
            ready.journals.append(store.new_journals())
        ready.journals[-1].add(journal)  # type: ignore[union-attr]
        imported.journals += 1

    for raw in payload.journal_entries:
        tick()
        old_hid = str(raw.get("habit_id") or "")
        old_cid = str(raw.get("category_id") or "")
        new_hid = habit_map.get(old_hid) if old_hid else None
        ready.journal_entries.add(
            store.new_journal_entry(
                {
                    **raw,
                    **new,
                    "id": str(uuid.uuid4()),
                    "journal_id": journal_map.get(str(raw.get("journal_id") or "")) or None,
                    "habit_id": new_hid,
                    "category_id": cat_map.get(old_cid) if (old_cid and new_hid is None) else None,
                }
            )
        )
        imported.journal_entries += 1
    payload.journal_entries = []
    look()

    for raw in payload.journal_prompts:
        ready.journal_prompts.add(store.new_journal_prompt({**raw, **new, "id": str(uuid.uuid4())}))
        imported.journal_prompts += 1


def _prepare_entries(
    db: Session,
    payload: ImportPayload,
    ready: Prepared,
    new: dict[str, Any],
    habit_map: dict[str, str],
    kinds: dict[str, str],
    tick: Callable[[], None],
) -> None:
    logged: dict[str, set[date]] = {}
    for raw in payload.entries:
        tick()
        habit_id = habit_map.get(str(raw.get("habit_id") or ""))
        if not habit_id:
            continue
        day = store.read_day(db, raw, "check-in")
        days = logged.setdefault(habit_id, set())
        if day not in days:  # said twice: the first stays, as for any change that isn't newer
            row = store.new_entry(kinds[habit_id], {**raw, **new, "habit_id": habit_id})
            if row["day"] == day:
                row["day"] = day  # one object per day, not one per row
            elif row["day"] in days:  # the rules read it as another day than the database
                raise Rejected("not_found", "Entry not found")
            days.add(row["day"])
            ready.entries.add({**row, "habit_id": habit_id})
        ready.imported.entries += 1


def _prepare_day_notes(
    db: Session,
    user_id: int,
    payload: ImportPayload,
    ready: Prepared,
    new: dict[str, Any],
    tick: Callable[[], None],
) -> None:
    held = store.day_notes_changed(db, user_id)
    db.rollback()
    said: set[date | None] = set()
    for raw in payload.day_notes:
        tick()
        if payload.mode == "merge" and not str(raw.get("note") or "").strip():
            continue
        day = store.read_day(db, raw, "day note")
        if day is None or day not in said:
            fields = {**raw, **new}
            if day in held:  # ``known`` only matters where nothing is
                fields.pop("known", None)
            try:
                row = store.new_day_note(fields)
                if row["day"] not in said:
                    ready.day_notes.add(row)
                said.add(row["day"])
            except Rejected:
                # A merge passes over a day whose note is newer (a phone's clock is
                # ahead), whatever the file says; Replace all beats any note.
                if payload.mode == "replace" or day is None or held.get(day, 0) < new["updated_at"]:
                    raise
                said.add(day)
        ready.imported.day_notes += 1


# ---------------------------------------------------------------- save


def _join_groups(db: Session, user_id: int, ready: Prepared) -> None:
    """A group of the file whose name the account has already becomes that one,
    as when a guest's data moves into an account (G27). Two of the file with one
    name both stay: it says that they are two."""
    held = store.groups_by_name(db, user_id)
    if not held:
        return
    adding, joined = store.new_groups(), {}
    columns = ready.groups.columns
    for values in zip(*columns.values(), strict=True):
        row = dict(zip(columns, values, strict=True))
        same = held.get(store.group_name_key(row["name"]))
        if same is None:
            adding.add(row)
        else:
            joined[row["id"]] = same
    ready.groups = adding
    habits = ready.habits.columns
    habits["group_id"] = [joined.get(group_id, group_id) for group_id in habits["group_id"]]


def save(
    db: Session,
    user_id: int,
    ready: Prepared,
    *,
    device: str = "",
    platform: str = "",
    ip: str = "",
) -> ImportOut:
    """Save a prepared file, all of it or (``Rejected``) nothing: the caller
    commits. Takes the account's lock."""
    store.lock_user(db, user_id)
    now = store.now_ms()
    mode = ready.sizes.mode
    main_journal = _main_journal(db, user_id)
    _precheck_ceilings(db, user_id, ready.sizes, main_journal_exists=main_journal is not None)

    if mode == "replace":
        _wipe_for_replace(db, user_id, now)

    if main_journal is None:
        main_journal = store.ensure_main_journal(db, user_id, now=now)

    _join_groups(db, user_id, ready)
    store.save_new(db, user_id, ready.categories, now)
    store.save_new(db, user_id, ready.groups, now)
    store.save_new(db, user_id, ready.habits, now)
    store.save_new(db, user_id, ready.entries, now)
    # What the days held was just deleted at ``now``; the file's notes come after it.
    notes_at = store.after_day_notes(db, user_id, now) if mode == "replace" else now
    store.save_day_notes(db, user_id, ready.day_notes, notes_at)

    for step in ready.journals:
        if isinstance(step, store.NewRows):
            store.save_new(db, user_id, step, now)
        else:
            store.apply_journal(
                db,
                user_id,
                {
                    "id": main_journal.id,
                    "name": step["name"],
                    "color": step.get("color", main_journal.color),
                    "is_main": True,
                    "updated_at": now,
                    "deleted": False,
                },
            )

    columns = ready.journal_entries.columns
    columns["journal_id"] = [journal_id or main_journal.id for journal_id in columns["journal_id"]]
    store.save_new(db, user_id, ready.journal_entries, now)
    store.save_new(db, user_id, ready.journal_prompts, now)
    if ready.refusal is not None:
        raise ready.refusal

    db.add(
        Activity(
            user_id=user_id,
            at=now,
            kind="import",
            detail=mode,
            device=device,
            platform=platform,
            ip=ip,
        )
    )
    return ImportOut(mode=mode, imported=ready.imported)
