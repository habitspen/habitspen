"""An import the slow and simple way: every row on its own through the store's
``apply_*`` functions, in the file's order, with the account locked throughout.

It says what an import must do. The real one (app/services/importer.py) checks
first and saves many rows at once, and must come to the same: the same rows,
revisions, counts and refusals (tests/test_import_same.py). This is the
import as it was until it moved into the background, without its batches.
"""

import uuid
from collections.abc import Callable, Iterator
from typing import Any

from sqlalchemy import Date, literal, select
from sqlalchemy.exc import DataError, ProgrammingError
from sqlalchemy.orm import Session

from app.errors import Rejected
from app.models import Activity, Journal
from app.services import importer, store
from app.services.importer import ImportCounts, ImportOut, ImportPayload


def _each(db: Session, user_id: int, apply: Callable, rows: Iterator[dict[str, Any]], what: str = "") -> int:
    n = 0
    for n, fields in enumerate(rows, start=1):
        if what:
            _readable_day(db, fields, what)
        apply(db, user_id, fields)
    return n


def _readable_day(db: Session, fields: dict[str, Any], what: str) -> None:
    try:
        if "day" in fields:
            db.scalar(select(literal(fields["day"], Date).is_(None)))
            return
    except (DataError, ProgrammingError):
        pass
    raise Rejected(
        "invalid",
        f"A {what} in this file has no day, or one that can't be read. A day looks like 2026-12-26.",
    )


def run_import(
    db: Session,
    user_id: int,
    payload: ImportPayload,
    *,
    device: str = "",
    platform: str = "",
    ip: str = "",
) -> ImportOut:
    """Import the file row by row (the caller commits)."""
    store.lock_user(db, user_id)
    now = store.now_ms()
    main_journal = db.scalar(
        select(Journal).where(Journal.user_id == user_id, Journal.is_main.is_(True), Journal.deleted.is_(False))
    )
    importer._precheck_ceilings(
        db, user_id, importer._Sizes.of(payload), main_journal_exists=main_journal is not None
    )

    if payload.mode == "replace":
        importer._wipe_for_replace(db, user_id, now)

    if main_journal is None:
        main_journal = store.ensure_main_journal(db, user_id, now=now)

    cat_map: dict[str, str] = {}
    group_map: dict[str, str] = {}
    habit_map: dict[str, str] = {}
    journal_map: dict[str, str] = {}

    imported = ImportCounts()
    held_groups = store.groups_by_name(db, user_id)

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

    for raw in payload.groups:
        old_id = str(raw.get("id") or "")
        fields = {**raw, "id": str(uuid.uuid4()), "updated_at": now, "deleted": False}
        # One the account has by that name already becomes that one (G27).
        same = held_groups.get(store.group_name_key(store.new_group(fields)["name"]))
        if same is None:
            store.apply_group(db, user_id, fields)
        if old_id:
            group_map[old_id] = same or fields["id"]
        imported.groups += 1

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
            "group_id": group_map.get(str(raw.get("group_id") or "")),
            "updated_at": now,
            "deleted": False,
        }
        store.apply_habit(db, user_id, fields)
        imported.habits += 1

    def entries() -> Iterator[dict[str, Any]]:
        for raw in payload.entries:
            new_hid = habit_map.get(str(raw.get("habit_id") or ""))
            if new_hid:
                yield {**raw, "habit_id": new_hid, "updated_at": now, "deleted": False}

    imported.entries = _each(db, user_id, store.apply_entry, entries(), "check-in")

    # What the days held was just deleted at ``now``; the file's notes come after it.
    notes_at = store.after_day_notes(db, user_id, now) if payload.mode == "replace" else now

    def day_notes() -> Iterator[dict[str, Any]]:
        for raw in payload.day_notes:
            if payload.mode == "merge" and not str(raw.get("note") or "").strip():
                continue
            yield {**raw, "updated_at": notes_at, "deleted": False}

    imported.day_notes = _each(db, user_id, store.apply_day_note, day_notes(), "day note")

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

    def journal_entries() -> Iterator[dict[str, Any]]:
        for raw in payload.journal_entries:
            old_hid = str(raw.get("habit_id") or "")
            old_cid = str(raw.get("category_id") or "")
            new_hid = habit_map.get(old_hid) if old_hid else None
            yield {
                **raw,
                "id": str(uuid.uuid4()),
                "journal_id": journal_map.get(str(raw.get("journal_id") or ""), main_journal.id),
                "habit_id": new_hid,
                "category_id": cat_map.get(old_cid) if (old_cid and new_hid is None) else None,
                "updated_at": now,
                "deleted": False,
            }

    imported.journal_entries = _each(db, user_id, store.apply_journal_entry, journal_entries())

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
