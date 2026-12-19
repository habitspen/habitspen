"""Bulk import service for JSON, CSV, and third-party tracker migrations."""

import uuid
from collections import Counter
from typing import Any, Literal

from pydantic import BaseModel, Field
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
from . import store


class ImportPayload(BaseModel):
    mode: Literal["merge", "replace"] = "merge"
    categories: list[dict[str, Any]] = Field(default_factory=list, max_length=256)
    habits: list[dict[str, Any]] = Field(default_factory=list, max_length=2_048)
    entries: list[dict[str, Any]] = Field(default_factory=list, max_length=365_000)
    day_notes: list[dict[str, Any]] = Field(default_factory=list, max_length=50_000)
    journals: list[dict[str, Any]] = Field(default_factory=list, max_length=64)
    journal_entries: list[dict[str, Any]] = Field(default_factory=list, max_length=50_000)
    journal_prompts: list[dict[str, Any]] = Field(default_factory=list, max_length=200)


class ImportCounts(BaseModel):
    categories: int = 0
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


def _precheck_ceilings(
    db: Session,
    user_id: int,
    payload: ImportPayload,
    *,
    main_journal_exists: bool,
) -> None:
    settings = get_settings()
    live_cats = 0 if payload.mode == "replace" else _count_live(db, Category, user_id)
    live_habits = 0 if payload.mode == "replace" else _count_live(db, Habit, user_id)
    live_active = (
        0
        if payload.mode == "replace"
        else int(
            db.scalar(
                select(func.count())
                .select_from(Habit)
                .where(
                    Habit.user_id == user_id,
                    Habit.deleted.is_(False),
                    Habit.archived_on.is_(None),
                )
            )
            or 0
        )
    )
    live_journals = 1 if (payload.mode == "replace" and main_journal_exists) else (
        0 if payload.mode == "replace" else _count_live(db, Journal, user_id)
    )
    live_prompts = 0 if payload.mode == "replace" else _count_live(db, JournalPrompt, user_id)

    inc_cats = len(payload.categories)
    inc_habits = len(payload.habits)
    inc_active = sum(1 for h in payload.habits if not h.get("archived_on"))
    inc_non_main_journals = sum(1 for j in payload.journals if not j.get("is_main"))
    inc_has_main = any(bool(j.get("is_main")) for j in payload.journals)
    total_journals = live_journals + inc_non_main_journals + (
        0 if (main_journal_exists or not inc_has_main) else 1
    )

    if live_cats + inc_cats > settings.max_categories:
        raise Rejected(
            "limit_reached",
            f"Import exceeds the maximum of {settings.max_categories} routines.",
        )
    if live_active + inc_active > settings.max_active_habits:
        raise Rejected(
            "limit_reached",
            f"Import exceeds the maximum of {settings.max_active_habits} active habits.",
        )
    if live_habits + inc_habits > settings.max_habits:
        raise Rejected(
            "limit_reached",
            f"Import exceeds the maximum of {settings.max_habits} total habits.",
        )
    if total_journals > settings.max_journals:
        raise Rejected(
            "limit_reached",
            f"Import exceeds the maximum of {settings.max_journals} journals.",
        )
    if live_prompts + len(payload.journal_prompts) > settings.max_journal_prompts:
        raise Rejected(
            "limit_reached",
            f"Import exceeds the maximum of {settings.max_journal_prompts} reflection prompts.",
        )

    day_counts = Counter() if payload.mode == "replace" else _live_entries_per_day(db, user_id)
    for je in payload.journal_entries:
        day = str(je.get("day") or "")
        if day:
            day_counts[day] += 1
            if day_counts[day] > settings.max_journal_entries_per_day:
                raise Rejected(
                    "limit_reached",
                    f"Import exceeds the maximum of {settings.max_journal_entries_per_day} journal entries on {day}.",
                )


def _wipe_for_replace(db: Session, user_id: int, now: int) -> None:
    for je in db.scalars(
        select(JournalEntry).where(JournalEntry.user_id == user_id, JournalEntry.deleted.is_(False))
    ).all():
        store.apply_journal_entry(db, user_id, {"id": je.id, "updated_at": now, "deleted": True})
    for jp in db.scalars(
        select(JournalPrompt).where(JournalPrompt.user_id == user_id, JournalPrompt.deleted.is_(False))
    ).all():
        store.apply_journal_prompt(db, user_id, {"id": jp.id, "updated_at": now, "deleted": True})
    for j in db.scalars(
        select(Journal).where(Journal.user_id == user_id, Journal.deleted.is_(False), Journal.is_main.is_(False))
    ).all():
        store.apply_journal(db, user_id, {"id": j.id, "updated_at": now, "deleted": True})
    for e in db.scalars(
        select(Entry).where(Entry.user_id == user_id, Entry.deleted.is_(False))
    ).all():
        store.apply_entry(db, user_id, {"habit_id": e.habit_id, "day": e.day.isoformat(), "updated_at": now, "deleted": True})
    for n in db.scalars(
        select(DayNote).where(DayNote.user_id == user_id, DayNote.deleted.is_(False))
    ).all():
        store.apply_day_note(db, user_id, {"day": n.day.isoformat(), "updated_at": now, "deleted": True})
    for h in db.scalars(
        select(Habit).where(Habit.user_id == user_id, Habit.deleted.is_(False))
    ).all():
        store.apply_habit(db, user_id, {"id": h.id, "updated_at": now, "deleted": True})
    for c in db.scalars(
        select(Category).where(Category.user_id == user_id, Category.deleted.is_(False))
    ).all():
        store.apply_category(db, user_id, {"id": c.id, "updated_at": now, "deleted": True})
    for g in db.scalars(select(Group).where(Group.user_id == user_id, Group.deleted.is_(False))).all():
        store.apply_group(db, user_id, {"id": g.id, "updated_at": now, "deleted": True})


def run_import(
    db: Session,
    user_id: int,
    payload: ImportPayload,
    *,
    device: str = "",
    platform: str = "",
    ip: str = "",
) -> ImportOut:
    """Validate and apply a bulk import transactionally with fresh UUIDs."""
    store.lock_user(db, user_id)
    now = store.now_ms()
    main_journal = db.scalar(
        select(Journal).where(Journal.user_id == user_id, Journal.is_main.is_(True), Journal.deleted.is_(False))
    )
    _precheck_ceilings(db, user_id, payload, main_journal_exists=main_journal is not None)

    if payload.mode == "replace":
        _wipe_for_replace(db, user_id, now)

    if main_journal is None:
        main_journal = store.ensure_main_journal(db, user_id, now=now)

    cat_map: dict[str, str] = {}
    habit_map: dict[str, str] = {}
    journal_map: dict[str, str] = {}

    imported = ImportCounts()

    for raw in payload.categories:
        old_id = str(raw.get("id") or "")
        new_id = str(uuid.uuid4())
        if old_id:
            cat_map[old_id] = new_id
        fields = {
            **raw,
            "id": new_id,
            "updated_at": now,
            "deleted": False,
        }
        store.apply_category(db, user_id, fields)
        imported.categories += 1

    for raw in payload.habits:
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
        fields = {
            **raw,
            "id": new_id,
            "category_id": remapped_cid,
            "category_ids": remapped_cids,
            # Imported habits arrive without a group (G27).
            "group_id": None,
            "updated_at": now,
            "deleted": False,
        }
        store.apply_habit(db, user_id, fields)
        imported.habits += 1

    for raw in payload.entries:
        old_hid = str(raw.get("habit_id") or "")
        new_hid = habit_map.get(old_hid)
        if not new_hid:
            continue
        fields = {
            **raw,
            "habit_id": new_hid,
            "updated_at": now,
            "deleted": False,
        }
        store.apply_entry(db, user_id, fields)
        imported.entries += 1

    for raw in payload.day_notes:
        note = str(raw.get("note") or "")
        if payload.mode == "merge" and not note.strip():
            continue
        fields = {
            **raw,
            "updated_at": now,
            "deleted": False,
        }
        store.apply_day_note(db, user_id, fields)
        imported.day_notes += 1

    for raw in payload.journals:
        old_id = str(raw.get("id") or "")
        is_main = bool(raw.get("is_main"))
        if is_main:
            if old_id:
                journal_map[old_id] = main_journal.id
            if payload.mode == "replace" and raw.get("name"):
                store.apply_journal(
                    db,
                    user_id,
                    {
                        "id": main_journal.id,
                        "name": raw["name"],
                        "color": raw.get("color", main_journal.color),
                        "is_main": True,
                        "updated_at": now,
                        "deleted": False,
                    },
                )
            continue
        new_id = str(uuid.uuid4())
        if old_id:
            journal_map[old_id] = new_id
        fields = {
            **raw,
            "id": new_id,
            "is_main": False,
            "updated_at": now,
            "deleted": False,
        }
        store.apply_journal(db, user_id, fields)
        imported.journals += 1

    for raw in payload.journal_entries:
        old_jid = str(raw.get("journal_id") or "")
        old_hid = str(raw.get("habit_id") or "")
        old_cid = str(raw.get("category_id") or "")
        new_jid = journal_map.get(old_jid, main_journal.id)
        new_hid = habit_map.get(old_hid) if old_hid else None
        new_cid = cat_map.get(old_cid) if (old_cid and new_hid is None) else None
        fields = {
            **raw,
            "id": str(uuid.uuid4()),
            "journal_id": new_jid,
            "habit_id": new_hid,
            "category_id": new_cid,
            "updated_at": now,
            "deleted": False,
        }
        store.apply_journal_entry(db, user_id, fields)
        imported.journal_entries += 1

    for raw in payload.journal_prompts:
        fields = {
            **raw,
            "id": str(uuid.uuid4()),
            "updated_at": now,
            "deleted": False,
        }
        store.apply_journal_prompt(db, user_id, fields)
        imported.journal_prompts += 1

    db.add(
        Activity(
            user_id=user_id,
            at=now,
            kind="import",
            detail=payload.mode,
            device=device,
            platform=platform,
            ip=ip,
        )
    )
    return ImportOut(mode=payload.mode, imported=imported)
