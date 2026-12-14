"""Journal entries and custom reflection prompts."""

import uuid
from typing import Annotated, NoReturn

from fastapi import APIRouter, HTTPException, Query, status
from sqlalchemy import exists, func, or_, select
from sqlalchemy.orm import Session

from ..deps import AuthDep, DbDep, WriteAuthDep
from ..models import Category, Habit, Journal, JournalEntry, JournalPrompt
from ..schemas import (
    Day,
    JournalCreate,
    JournalDeleteOut,
    JournalDetailOut,
    JournalEntryCreate,
    JournalEntryPatch,
    JournalEntryRow,
    JournalListOut,
    JournalMood,
    JournalPromptCreate,
    JournalPromptPatch,
    JournalPromptRow,
    JournalRow,
    JournalUpdate,
    Storable,
    Uuid,
    extract_inline_tags,
    is_uuid,
)
from ..services import store

router = APIRouter(tags=["journal"])


def _not_found(what: str) -> HTTPException:
    return HTTPException(status.HTTP_404_NOT_FOUND, f"{what} not found")


def _refused(error: store.Rejected) -> NoReturn:
    """The store's refusal as a reply: missing things are 404, the rest 422."""
    if error.reason in ("not_found", "unknown_habit"):
        raise HTTPException(status.HTTP_404_NOT_FOUND, error.message) from None
    raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, error.message) from None


def _get_habit(db: Session, user_id: int, habit_id: str) -> Habit:
    habit = db.get(Habit, habit_id) if is_uuid(habit_id) else None
    if habit is None or habit.user_id != user_id or habit.deleted:
        raise _not_found("Habit")
    return habit


def _get_category(db: Session, user_id: int, category_id: str) -> Category:
    category = db.get(Category, category_id) if is_uuid(category_id) else None
    if category is None or category.user_id != user_id or category.deleted:
        raise _not_found("Routine")
    return category


def _get_entry(db: Session, user_id: int, entry_id: str) -> JournalEntry:
    entry = db.get(JournalEntry, entry_id) if is_uuid(entry_id) else None
    if entry is None or entry.user_id != user_id or entry.deleted:
        raise _not_found("Journal entry")
    return entry


def _get_prompt(db: Session, user_id: int, prompt_id: str) -> JournalPrompt:
    prompt = db.get(JournalPrompt, prompt_id) if is_uuid(prompt_id) else None
    if prompt is None or prompt.user_id != user_id or prompt.deleted:
        raise _not_found("Reflection prompt")
    return prompt


def _get_journal(db: Session, user_id: int, journal_id: str) -> Journal:
    journal = db.get(Journal, journal_id) if is_uuid(journal_id) else None
    if journal is None or journal.user_id != user_id or journal.deleted:
        raise _not_found("Journal")
    return journal


# ---------------------------------------------------------------- journals


@router.get("/journals", response_model=list[JournalRow])
def list_journals(auth: AuthDep, db: DbDep):
    return db.scalars(
        select(Journal)
        .where(Journal.user_id == auth.user.id, Journal.deleted.is_(False))
        .order_by(Journal.is_main.desc(), Journal.position, func.lower(Journal.name), Journal.name, Journal.id)
    ).all()


@router.get("/journals/{journal_id}", response_model=JournalDetailOut)
def get_journal(journal_id: str, auth: AuthDep, db: DbDep) -> JournalDetailOut:
    journal = _get_journal(db, auth.user.id, journal_id)
    entry_count = (
        db.scalar(
            select(func.count())
            .select_from(JournalEntry)
            .where(
                JournalEntry.user_id == auth.user.id,
                JournalEntry.journal_id == journal.id,
                JournalEntry.deleted.is_(False),
            )
        )
        or 0
    )
    return JournalDetailOut.model_validate(
        {
            **JournalRow.model_validate(journal).model_dump(),
            "entry_count": int(entry_count),
        }
    )


@router.post("/journals", response_model=JournalRow, status_code=status.HTTP_201_CREATED)
def create_journal(body: JournalCreate, auth: WriteAuthDep, db: DbDep):
    if body.position is None:
        last = db.scalar(
            select(func.max(Journal.position)).where(
                Journal.user_id == auth.user.id, Journal.deleted.is_(False)
            )
        )
        position = min((last if last is not None else -1) + 1, store.MAX_POSITION)
    else:
        position = body.position
    fields = {
        "id": body.id or str(uuid.uuid4()),
        "name": body.name,
        "color": body.color,
        "is_main": body.is_main,
        "position": position,
        "updated_at": store.now_ms(),
    }
    try:
        journal, created = store.apply_journal(db, auth.user.id, fields, only_new=True)
    except store.Rejected as error:
        _refused(error)
    if not created:
        raise HTTPException(status.HTTP_409_CONFLICT, "Journal already exists")
    db.commit()
    return journal


@router.patch("/journals/{journal_id}", response_model=JournalRow)
def update_journal(journal_id: str, body: JournalUpdate, auth: WriteAuthDep, db: DbDep):
    journal = _get_journal(db, auth.user.id, journal_id)
    changes = body.model_dump(exclude_unset=True)
    fields = {**changes, "id": journal.id, "updated_at": store.stamp(journal.updated_at)}
    try:
        journal, _ = store.apply_journal(db, auth.user.id, fields)
    except store.Rejected as error:
        _refused(error)
    db.commit()
    return journal


@router.delete("/journals/{journal_id}", response_model=JournalDeleteOut)
def delete_journal(journal_id: str, auth: WriteAuthDep, db: DbDep) -> JournalDeleteOut:
    journal = _get_journal(db, auth.user.id, journal_id)
    deleted_entries = int(
        db.scalar(
            select(func.count())
            .select_from(JournalEntry)
            .where(
                JournalEntry.user_id == auth.user.id,
                JournalEntry.journal_id == journal.id,
                JournalEntry.deleted.is_(False),
            )
        )
        or 0
    )
    fields = {"id": journal.id, "deleted": True, "updated_at": store.stamp(journal.updated_at)}
    try:
        store.apply_journal(db, auth.user.id, fields)
    except store.Rejected as error:
        _refused(error)
    db.commit()
    return JournalDeleteOut(deleted_entries=deleted_entries)


# ---------------------------------------------------------------- custom prompts
# Registered before /journal/{entry_id} so "prompts" is never matched as an entry_id.


@router.get("/journal/prompts", response_model=list[JournalPromptRow])
def list_journal_prompts(auth: AuthDep, db: DbDep):
    return db.scalars(
        select(JournalPrompt)
        .where(JournalPrompt.user_id == auth.user.id, JournalPrompt.deleted.is_(False))
        .order_by(JournalPrompt.position, func.lower(JournalPrompt.text), JournalPrompt.text, JournalPrompt.id)
    ).all()


@router.post("/journal/prompts", response_model=JournalPromptRow, status_code=status.HTTP_201_CREATED)
def create_journal_prompt(body: JournalPromptCreate, auth: WriteAuthDep, db: DbDep):
    if body.position is None:
        last = db.scalar(
            select(func.max(JournalPrompt.position)).where(
                JournalPrompt.user_id == auth.user.id, JournalPrompt.deleted.is_(False)
            )
        )
        position = min((last if last is not None else -1) + 1, store.MAX_POSITION)
    else:
        position = body.position
    fields = {
        "id": body.id or str(uuid.uuid4()),
        "text": body.text,
        "position": position,
        "updated_at": store.now_ms(),
    }
    try:
        prompt, created = store.apply_journal_prompt(db, auth.user.id, fields, only_new=True)
    except store.Rejected as error:
        _refused(error)
    if not created:
        raise HTTPException(status.HTTP_409_CONFLICT, "Reflection prompt already exists")
    db.commit()
    return prompt


@router.patch("/journal/prompts/{prompt_id}", response_model=JournalPromptRow)
def update_journal_prompt(prompt_id: str, body: JournalPromptPatch, auth: WriteAuthDep, db: DbDep):
    prompt = _get_prompt(db, auth.user.id, prompt_id)
    changes = body.model_dump(exclude_unset=True)
    fields = {**changes, "id": prompt.id, "updated_at": store.stamp(prompt.updated_at)}
    try:
        prompt, _ = store.apply_journal_prompt(db, auth.user.id, fields)
    except store.Rejected as error:
        _refused(error)
    db.commit()
    return prompt


@router.delete("/journal/prompts/{prompt_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_journal_prompt(prompt_id: str, auth: WriteAuthDep, db: DbDep) -> None:
    prompt = _get_prompt(db, auth.user.id, prompt_id)
    fields = {"id": prompt.id, "deleted": True, "updated_at": store.stamp(prompt.updated_at)}
    try:
        store.apply_journal_prompt(db, auth.user.id, fields)
    except store.Rejected as error:
        _refused(error)
    db.commit()


# ---------------------------------------------------------------- journal entries


@router.get("/journal", response_model=JournalListOut)
def list_journal_entries(
    auth: AuthDep,
    db: DbDep,
    journal_id: Annotated[Uuid | None, Query()] = None,
    q: Annotated[str | None, Query(max_length=200), Storable] = None,
    mood: Annotated[JournalMood | None, Query()] = None,
    tag: Annotated[str | None, Query(max_length=50), Storable] = None,
    habit_id: Annotated[Uuid | None, Query()] = None,
    category_id: Annotated[Uuid | None, Query()] = None,
    start: Annotated[Day | None, Query()] = None,
    end: Annotated[Day | None, Query()] = None,
    offset: Annotated[int, Query(ge=0, le=1_000_000)] = 0,
    limit: Annotated[int, Query(ge=1, le=200)] = 50,
) -> JournalListOut:
    user_id = auth.user.id
    filters = [JournalEntry.user_id == user_id, JournalEntry.deleted.is_(False)]
    if journal_id is not None:
        filters.append(JournalEntry.journal_id == journal_id)
    if q is not None and q.strip():
        needle = q.strip().lower()
        tag_needle = needle.removeprefix("#")
        tag_elem = func.jsonb_array_elements_text(JournalEntry.tags).table_valued("value").alias("tag_elem")
        clauses = [
            func.strpos(func.lower(JournalEntry.title), needle) > 0,
            func.strpos(func.lower(JournalEntry.body), needle) > 0,
            func.strpos(func.lower(JournalEntry.prompt_text), needle) > 0,
        ]
        if tag_needle:
            clauses.append(
                exists(
                    select(1)
                    .select_from(tag_elem)
                    .where(func.strpos(func.lower(tag_elem.c.value), tag_needle) > 0)
                )
            )
        filters.append(or_(*clauses))
    if mood is not None:
        filters.append(JournalEntry.mood == mood)
    if tag is not None and tag.strip():
        normalized = tag.strip().removeprefix("#").lower()
        filters.append(JournalEntry.tags.contains([normalized]))
    if habit_id is not None:
        filters.append(JournalEntry.habit_id == habit_id)
    if category_id is not None:
        filters.append(JournalEntry.category_id == category_id)
    if start is not None:
        filters.append(JournalEntry.day >= start)
    if end is not None:
        filters.append(JournalEntry.day <= end)

    total = db.scalar(select(func.count()).select_from(JournalEntry).where(*filters)) or 0
    rows = list(
        db.scalars(
            select(JournalEntry)
            .where(*filters)
            .order_by(JournalEntry.day.desc(), JournalEntry.entry_at.desc(), JournalEntry.id.desc())
            .offset(offset)
            .limit(limit)
        )
    )
    distinct_tags = sorted(
        db.scalars(
            select(func.jsonb_array_elements_text(JournalEntry.tags))
            .where(JournalEntry.user_id == user_id, JournalEntry.deleted.is_(False))
            .distinct()
        )
    )
    return JournalListOut(
        items=[JournalEntryRow.model_validate(row) for row in rows],
        total=total,
        has_more=offset + len(rows) < total,
        tags=distinct_tags,
    )


@router.post("/journal", response_model=JournalEntryRow, status_code=status.HTTP_201_CREATED)
def create_journal_entry(body: JournalEntryCreate, auth: WriteAuthDep, db: DbDep):
    if body.habit_id is not None:
        _get_habit(db, auth.user.id, body.habit_id)
    if body.category_id is not None:
        _get_category(db, auth.user.id, body.category_id)
    now = store.now_ms()
    fields = {
        "id": body.id or str(uuid.uuid4()),
        "journal_id": body.journal_id,
        "day": body.day,
        "entry_at": body.entry_at if body.entry_at is not None else now,
        "title": body.title,
        "body": body.body,
        "mood": body.mood,
        "tags": extract_inline_tags(body.body) if body.tags is None else body.tags,
        "habit_id": body.habit_id,
        "category_id": body.category_id,
        "prompt_text": body.prompt_text,
        "updated_at": now,
    }
    try:
        entry, created = store.apply_journal_entry(db, auth.user.id, fields, only_new=True)
    except store.Rejected as error:
        _refused(error)
    if not created:
        raise HTTPException(status.HTTP_409_CONFLICT, "Journal entry already exists")
    db.commit()
    return entry


@router.patch("/journal/{entry_id}", response_model=JournalEntryRow)
def update_journal_entry(entry_id: str, body: JournalEntryPatch, auth: WriteAuthDep, db: DbDep):
    entry = _get_entry(db, auth.user.id, entry_id)
    changes = body.model_dump(exclude_unset=True)
    if "tags" in changes and changes["tags"] is None:
        changes["tags"] = extract_inline_tags(changes.get("body", entry.body))
    elif "tags" not in changes and "body" in changes:
        changes["tags"] = extract_inline_tags(changes["body"])
    if changes.get("habit_id") is not None:
        _get_habit(db, auth.user.id, changes["habit_id"])
    if changes.get("category_id") is not None:
        _get_category(db, auth.user.id, changes["category_id"])
    fields = {**changes, "id": entry.id, "updated_at": store.stamp(entry.updated_at)}
    try:
        entry, _ = store.apply_journal_entry(db, auth.user.id, fields)
    except store.Rejected as error:
        _refused(error)
    db.commit()
    return entry


@router.delete("/journal/{entry_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_journal_entry(entry_id: str, auth: WriteAuthDep, db: DbDep) -> None:
    entry = _get_entry(db, auth.user.id, entry_id)
    fields = {"id": entry.id, "deleted": True, "updated_at": store.stamp(entry.updated_at)}
    try:
        store.apply_journal_entry(db, auth.user.id, fields)
    except store.Rejected as error:
        _refused(error)
    db.commit()
