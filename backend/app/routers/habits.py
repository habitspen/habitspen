"""Categories, habits, entries and the per-day view used by the web app
(groups are in routers/groups.py).

Every change goes through services/store.py, which applies the same rules as
the phone's sync. A change the store refuses becomes an error reply here.
"""

import uuid
from typing import NoReturn

from fastapi import APIRouter, HTTPException, status
from sqlalchemy import func, or_, select
from sqlalchemy.orm import Session

from ..deps import AuthDep, DbDep, WriteAuthDep
from ..models import Category, DayNote, Entry, Group, Habit
from ..schemas import (
    CategoryCreate,
    CategoryRow,
    CategoryUpdate,
    Day,
    DayItem,
    DayNoteRow,
    DayOut,
    EntryPut,
    EntryRow,
    HabitCreate,
    HabitRow,
    HabitUpdate,
    NotePut,
    ReorderIn,
    is_uuid,
)
from ..services import scoring, store

router = APIRouter(tags=["habits"])


def _not_found(what: str) -> HTTPException:
    return HTTPException(status.HTTP_404_NOT_FOUND, f"{what} not found")


def _refused(error: store.Rejected) -> NoReturn:
    """The store's refusal as a reply: missing things are 404, the rest 422."""
    if error.reason in ("not_found", "unknown_habit"):
        raise HTTPException(status.HTTP_404_NOT_FOUND, error.message) from None
    raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, error.message) from None


def _get_category(db: Session, user_id: int, category_id: str) -> Category:
    category = db.get(Category, category_id) if is_uuid(category_id) else None
    if category is None or category.user_id != user_id or category.deleted:
        raise _not_found("Routine")
    return category


def _get_group(db: Session, user_id: int, group_id: str) -> Group:
    group = db.get(Group, group_id) if is_uuid(group_id) else None
    if group is None or group.user_id != user_id or group.deleted:
        raise _not_found("Group")
    return group


def _get_habit(db: Session, user_id: int, habit_id: str) -> Habit:
    habit = db.get(Habit, habit_id) if is_uuid(habit_id) else None
    if habit is None or habit.user_id != user_id or habit.deleted:
        raise _not_found("Habit")
    return habit


# ---------------------------------------------------------------- categories


@router.get("/categories", response_model=list[CategoryRow])
def list_categories(auth: AuthDep, db: DbDep):
    return db.scalars(
        select(Category)
        .where(Category.user_id == auth.user.id, Category.deleted.is_(False))
        .order_by(Category.position, func.lower(Category.name), Category.name, Category.id)
    ).all()


def _set_category_habits(db: Session, user_id: int, category_id: str, habit_ids: list[str]) -> None:
    """Make ``category_id`` contain exactly ``habit_ids``, updating only habits
    whose membership actually changed (each through the store with its own rev)."""
    wanted = set(habit_ids)
    # Check every referenced habit belongs to this account before touching any.
    for habit_id in wanted:
        _get_habit(db, user_id, habit_id)
    matches = [Habit.category_id == category_id, Habit.category_ids.contains([category_id])]
    if wanted:
        matches.append(Habit.id.in_(wanted))
    affected = db.scalars(
        select(Habit)
        .where(Habit.user_id == user_id, Habit.deleted.is_(False), or_(*matches))
        .order_by(Habit.position, func.lower(Habit.name), Habit.name, Habit.id)
        .execution_options(populate_existing=True)
    ).all()
    for habit in affected:
        current = store.live_category_ids(db, user_id, habit)
        has = category_id in current
        want = habit.id in wanted
        if has == want:
            continue
        updated_ids = [*current, category_id] if want else [cid for cid in current if cid != category_id]
        try:
            store.apply_habit(
                db,
                user_id,
                {"id": habit.id, "category_ids": updated_ids, "updated_at": store.stamp(habit.updated_at)},
            )
        except store.Rejected as error:
            _refused(error)


@router.post("/categories", response_model=CategoryRow, status_code=status.HTTP_201_CREATED)
def create_category(body: CategoryCreate, auth: WriteAuthDep, db: DbDep):
    habit_ids = body.habit_ids if "habit_ids" in body.model_fields_set else None
    if habit_ids is not None:
        for habit_id in set(habit_ids):
            _get_habit(db, auth.user.id, habit_id)
    last = db.scalar(
        select(func.max(Category.position)).where(
            Category.user_id == auth.user.id, Category.deleted.is_(False)
        )
    )
    fields = {
        "id": body.id or str(uuid.uuid4()),
        "name": body.name,
        "color": body.color,
        "start_time": body.start_time,
        "end_time": body.end_time,
        "icon": body.icon,
        "weekdays": body.weekdays,
        "sound": body.sound,
        "vibration": body.vibration,
        "position": min((last if last is not None else -1) + 1, store.MAX_POSITION),
        "updated_at": store.now_ms(),
    }
    try:
        # Another account's id is "not found", exactly like an id that doesn't
        # exist where one must: the reply reveals nothing about other accounts.
        category, created = store.apply_category(db, auth.user.id, fields, only_new=True)
    except store.Rejected as error:
        _refused(error)
    if not created:
        raise HTTPException(status.HTTP_409_CONFLICT, "Routine already exists")
    if habit_ids is not None:
        _set_category_habits(db, auth.user.id, category.id, habit_ids)
    db.commit()
    return category


@router.patch("/categories/{category_id}", response_model=CategoryRow)
def update_category(category_id: str, body: CategoryUpdate, auth: WriteAuthDep, db: DbDep):
    category = _get_category(db, auth.user.id, category_id)
    changes = body.model_dump(exclude_unset=True)
    habit_ids = changes.pop("habit_ids", None)
    if habit_ids is not None:
        for habit_id in set(habit_ids):
            _get_habit(db, auth.user.id, habit_id)
    if changes or habit_ids is None:
        fields = {
            **changes,
            "id": category.id,
            "updated_at": store.stamp(category.updated_at),
        }
        try:
            category, _ = store.apply_category(db, auth.user.id, fields)
        except store.Rejected as error:
            _refused(error)
    if habit_ids is not None:
        _set_category_habits(db, auth.user.id, category.id, habit_ids)
    db.commit()
    return category


@router.delete("/categories/{category_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_category(category_id: str, auth: WriteAuthDep, db: DbDep) -> None:
    category = _get_category(db, auth.user.id, category_id)
    fields = {"id": category.id, "deleted": True, "updated_at": store.stamp(category.updated_at)}
    try:
        store.apply_category(db, auth.user.id, fields)
    except store.Rejected as error:
        _refused(error)
    store.uncategorise_habits(db, auth.user.id, category_id)
    db.commit()


# ---------------------------------------------------------------- habits


def _habit_rows(db: Session, user_id: int, habits: list[Habit]) -> list[HabitRow]:
    """Habits for display: a category or group that no longer exists is omitted.

    That can happen when one device deletes a category or group while another,
    offline, still files habits under it.
    """
    live = set(
        db.scalars(
            select(Category.id).where(Category.user_id == user_id, Category.deleted.is_(False))
        )
    )
    groups = store.live_group_ids(db, user_id)
    rows = [HabitRow.model_validate(habit) for habit in habits]
    for row in rows:
        row.category_ids = [cid for cid in row.category_ids if cid in live]
        row.category_id = row.category_ids[0] if row.category_ids else None
        if row.group_id not in groups:
            row.group_id = None
    return rows


@router.get("/habits", response_model=list[HabitRow])
def list_habits(auth: AuthDep, db: DbDep):
    """All habits including archived ones (``archived_on`` is set on those)."""
    habits = db.scalars(
        select(Habit)
        .where(Habit.user_id == auth.user.id, Habit.deleted.is_(False))
        .order_by(Habit.position, func.lower(Habit.name), Habit.name, Habit.id)
    ).all()
    return _habit_rows(db, auth.user.id, list(habits))


@router.post("/habits", response_model=HabitRow, status_code=status.HTTP_201_CREATED)
def create_habit(body: HabitCreate, auth: WriteAuthDep, db: DbDep):
    payload = body.model_dump(exclude={"weekdays"})
    if "category_ids" in body.model_fields_set:
        for cid in body.category_ids:
            _get_category(db, auth.user.id, cid)
    else:
        payload.pop("category_ids", None)
    if body.category_id is not None:
        _get_category(db, auth.user.id, body.category_id)
    if body.group_id is not None:
        _get_group(db, auth.user.id, body.group_id)
    last = db.scalar(
        select(func.max(Habit.position)).where(
            Habit.user_id == auth.user.id, Habit.deleted.is_(False)
        )
    )
    fields = {
        **payload,
        "id": body.id or str(uuid.uuid4()),
        "schedule": [{"start": body.start_date, "weekdays": body.weekdays}],
        "position": min((last if last is not None else -1) + 1, store.MAX_POSITION),
        "updated_at": store.now_ms(),
    }
    try:
        # Another account's id is "not found" (see create_category).
        habit, created = store.apply_habit(db, auth.user.id, fields, only_new=True)
    except store.Rejected as error:
        _refused(error)
    if not created:
        raise HTTPException(status.HTTP_409_CONFLICT, "Habit already exists")
    db.commit()
    return habit


@router.post("/habits/reorder", status_code=status.HTTP_204_NO_CONTENT)
def reorder_habits(body: ReorderIn, auth: WriteAuthDep, db: DbDep) -> None:
    for habit_id in body.ids:
        _get_habit(db, auth.user.id, habit_id)
    all_habits = list(
        db.scalars(
            select(Habit)
            .where(Habit.user_id == auth.user.id, Habit.deleted.is_(False))
            .order_by(Habit.position, func.lower(Habit.name), Habit.name, Habit.id)
        )
    )
    by_id = {h.id: h for h in all_habits}
    wanted = set(body.ids)
    ordered = [by_id[hid] for hid in body.ids] + [h for h in all_habits if h.id not in wanted]
    for position, habit in enumerate(ordered):
        if habit.position != position:
            fields = {"id": habit.id, "position": position, "updated_at": store.stamp(habit.updated_at)}
            try:
                store.apply_habit(db, auth.user.id, fields)
            except store.Rejected as error:
                _refused(error)
    db.commit()


@router.patch("/habits/{habit_id}", response_model=HabitRow)
def update_habit(habit_id: str, body: HabitUpdate, auth: WriteAuthDep, db: DbDep):
    habit = _get_habit(db, auth.user.id, habit_id)
    changes = body.model_dump(exclude_unset=True)
    weekdays = changes.pop("weekdays", None)
    effective_from = changes.pop("effective_from", None)
    if "category_ids" in changes:
        for cid in changes["category_ids"]:
            _get_category(db, auth.user.id, cid)
    if changes.get("category_id") is not None:
        _get_category(db, auth.user.id, changes["category_id"])
    if changes.get("group_id") is not None:
        _get_group(db, auth.user.id, changes["group_id"])

    if weekdays is not None:
        if effective_from is None:
            raise HTTPException(
                status.HTTP_422_UNPROCESSABLE_CONTENT,
                "effective_from is required when changing weekdays",
            )
        if effective_from > store.latest_day():
            raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, "That day is in the future")
        try:
            changes["schedule"] = store.changed_days(
                habit, weekdays, effective_from, start_date=changes.get("start_date")
            )
        except store.Rejected as error:
            _refused(error)

    fields = {**changes, "id": habit.id, "updated_at": store.stamp(habit.updated_at)}
    try:
        habit, _ = store.apply_habit(db, auth.user.id, fields)
    except store.Rejected as error:
        _refused(error)
    db.commit()
    return habit


@router.delete("/habits/{habit_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_habit(habit_id: str, auth: WriteAuthDep, db: DbDep) -> None:
    """Remove a habit and its history from scores. Archive instead to keep history."""
    habit = _get_habit(db, auth.user.id, habit_id)
    fields = {"id": habit.id, "deleted": True, "updated_at": store.stamp(habit.updated_at)}
    try:
        store.apply_habit(db, auth.user.id, fields)
    except store.Rejected as error:
        _refused(error)
    db.commit()


# ---------------------------------------------------------------- entries


@router.put("/entries/{habit_id}/{day}", response_model=EntryRow)
def put_entry(habit_id: str, day: Day, body: EntryPut, auth: WriteAuthDep, db: DbDep):
    habit = _get_habit(db, auth.user.id, habit_id)
    existing = db.get(Entry, (habit.id, day))
    note = body.note
    if note is None:
        note = existing.note if existing is not None and not existing.deleted else ""
    fields = {
        "habit_id": habit.id,
        "day": day,
        "value": body.value,
        "note": note,
        "deleted": False,
        "updated_at": store.stamp(existing.updated_at if existing else None),
    }
    try:
        entry, _ = store.apply_entry(db, auth.user.id, fields)
    except store.Rejected as error:
        _refused(error)
    db.commit()
    return entry


@router.get("/habits/{habit_id}/entries", response_model=list[EntryRow])
def habit_entries(habit_id: str, auth: AuthDep, db: DbDep) -> list[Entry]:
    """Everything logged for one habit, newest first. Feeds the habit's page."""
    _get_habit(db, auth.user.id, habit_id)
    return list(
        db.scalars(
            select(Entry)
            .where(
                Entry.user_id == auth.user.id,
                Entry.habit_id == habit_id,
                Entry.deleted.is_(False),
            )
            .order_by(Entry.day.desc())
        )
    )


@router.delete("/entries/{habit_id}/{day}", status_code=status.HTTP_204_NO_CONTENT)
def delete_entry(habit_id: str, day: Day, auth: WriteAuthDep, db: DbDep) -> None:
    """Back to "not logged" for that habit and day."""
    habit = _get_habit(db, auth.user.id, habit_id)
    existing = db.get(Entry, (habit.id, day))
    if existing is None or existing.deleted:
        return
    fields = {
        "habit_id": habit.id,
        "day": day,
        "deleted": True,
        "updated_at": store.stamp(existing.updated_at),
    }
    try:
        store.apply_entry(db, auth.user.id, fields)
    except store.Rejected as error:
        _refused(error)
    db.commit()


# ---------------------------------------------------------------- day view


@router.get("/days/{day}", response_model=DayOut)
def get_day(day: Day, auth: AuthDep, db: DbDep) -> DayOut:
    user_id = auth.user.id
    habits = db.scalars(
        select(Habit)
        .where(Habit.user_id == user_id, Habit.deleted.is_(False))
        .order_by(Habit.position, func.lower(Habit.name), Habit.name, Habit.id)
    ).all()
    entries = {
        e.habit_id: e
        for e in db.scalars(
            select(Entry)
            .where(Entry.user_id == user_id, Entry.day == day, Entry.deleted.is_(False))
            .order_by(Entry.habit_id)
        )
    }
    note = db.get(DayNote, (user_id, day))

    items: list[DayItem] = []
    counted: list[tuple[str, int, int | None]] = []
    for habit, habit_row in zip(habits, _habit_rows(db, user_id, list(habits))):
        entry = entries.get(habit.id)
        value = entry.value if entry else None
        if not scoring.counts_on(scoring.Plan(habit), day, value):
            continue
        items.append(
            DayItem(habit=habit_row, entry=EntryRow.model_validate(entry) if entry else None)
        )
        counted.append((habit.kind, habit.weight, value))

    totals = scoring.day_totals(counted)
    return DayOut(
        day=day,
        score=totals.score,
        due=totals.due,
        done=totals.done,
        complete=totals.complete,
        is_perfect=totals.is_perfect,
        logged=totals.logged,
        note=note.note if note is not None and not note.deleted else "",
        items=items,
    )


@router.put("/days/{day}/note", response_model=DayNoteRow)
def put_day_note(day: Day, body: NotePut, auth: WriteAuthDep, db: DbDep):
    existing = db.get(DayNote, (auth.user.id, day))
    fields = {
        "day": day,
        "note": body.note,
        # An empty note is stored as a deletion.
        "deleted": body.note.strip() == "",
        "updated_at": store.stamp(existing.updated_at if existing else None),
    }
    try:
        note, _ = store.apply_day_note(db, auth.user.id, fields)
    except store.Rejected as error:
        _refused(error)
    db.commit()
    return note
