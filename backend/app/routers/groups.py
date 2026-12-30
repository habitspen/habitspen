"""Groups: named, collapsible parts of the habit list (migration 0024).

A habit is in one group or none (``habits.group_id``). Every change goes
through services/store.py, like the phone's sync. The name rules live here,
for the web app's create and rename (the Android app checks them too): at most
40 characters, not "Completed" (Today's part for done habits), and no two live
groups with the same name (services/store.py group_name_key says when two are
the same). Sync accepts a second name, so a group made on an offline phone is
never lost.
"""

import uuid

from fastapi import APIRouter, HTTPException, status
from sqlalchemy import func, select
from sqlalchemy.orm import Session

from ..deps import AuthDep, DbDep, WriteAuthDep
from ..models import Group
from ..schemas import GroupCreate, GroupMoveIn, GroupReorderIn, GroupRow, GroupUpdate, has_line_break
from ..services import store
from .habits import _get_group, _get_habit, _refused

router = APIRouter(tags=["groups"])

# The heading of Today's done habits; a group can't take its name.
RESERVED_NAME = "Completed"


def _check_name(db: Session, user_id: int, name: str, *, renaming: str | None = None) -> None:
    """Refuse "Completed" and a name another live group already has."""
    wanted = store.group_name_key(name)
    if wanted == store.group_name_key(RESERVED_NAME):
        raise HTTPException(
            status.HTTP_422_UNPROCESSABLE_CONTENT,
            f'"{RESERVED_NAME}" is used for done habits on Today. Choose another name.',
        )
    taken = db.execute(
        select(Group.id, Group.name).where(Group.user_id == user_id, Group.deleted.is_(False))
    ).all()
    for group_id, existing in taken:
        if group_id != renaming and store.group_name_key(existing) == wanted:
            raise HTTPException(status.HTTP_409_CONFLICT, f"You already have a group called {existing}.")


def _move(db: Session, user_id: int, habit_ids: list[str], group_id: str | None) -> None:
    """Put the habits in ``group_id`` (or in none), each through the store with a
    revision of its own. Every habit is checked first, so nothing moves on a 404."""
    unique = list(dict.fromkeys(habit_ids))
    habits = [_get_habit(db, user_id, habit_id) for habit_id in unique]
    live = store.live_group_ids(db, user_id)
    for habit in habits:
        current = habit.group_id if habit.group_id in live else None
        if current == group_id:
            continue
        fields = {"id": habit.id, "group_id": group_id, "updated_at": store.stamp(habit.updated_at)}
        try:
            store.apply_habit(db, user_id, fields)
        except store.Rejected as error:
            _refused(error)


@router.get("/groups", response_model=list[GroupRow])
def list_groups(auth: AuthDep, db: DbDep):
    """The account's groups in their order, empty ones included."""
    return db.scalars(
        select(Group)
        .where(Group.user_id == auth.user.id, Group.deleted.is_(False))
        .order_by(Group.position, func.lower(Group.name), Group.name, Group.id)
    ).all()


@router.post("/groups", response_model=GroupRow, status_code=status.HTTP_201_CREATED)
def create_group(body: GroupCreate, auth: WriteAuthDep, db: DbDep):
    """A new group at the end of the list, with ``habit_ids`` moved into it."""
    user_id = auth.user.id
    habit_ids = body.habit_ids if "habit_ids" in body.model_fields_set else []
    for habit_id in set(habit_ids):
        _get_habit(db, user_id, habit_id)
    _check_name(db, user_id, body.name)
    last = db.scalar(
        select(func.max(Group.position)).where(Group.user_id == user_id, Group.deleted.is_(False))
    )
    fields = {
        "id": body.id or str(uuid.uuid4()),
        "name": body.name,
        "position": min((last if last is not None else -1) + 1, store.MAX_POSITION),
        "updated_at": store.now_ms(),
    }
    try:
        # Another account's id is "not found", exactly like an id that doesn't
        # exist where one must: the reply reveals nothing about other accounts.
        group, created = store.apply_group(db, user_id, fields, only_new=True)
    except store.Rejected as error:
        _refused(error)
    if not created:
        raise HTTPException(status.HTTP_409_CONFLICT, "Group already exists")
    if habit_ids:
        _move(db, user_id, habit_ids, group.id)
    db.commit()
    return group


@router.post("/groups/reorder", status_code=status.HTTP_204_NO_CONTENT)
def reorder_groups(body: GroupReorderIn, auth: WriteAuthDep, db: DbDep) -> None:
    """Groups in this order; any not listed follow in their current order."""
    user_id = auth.user.id
    for group_id in body.ids:
        _get_group(db, user_id, group_id)
    groups = list(
        db.scalars(
            select(Group)
            .where(Group.user_id == user_id, Group.deleted.is_(False))
            .order_by(Group.position, func.lower(Group.name), Group.name, Group.id)
        )
    )
    by_id = {g.id: g for g in groups}
    wanted = set(body.ids)
    ordered = [by_id[gid] for gid in body.ids] + [g for g in groups if g.id not in wanted]
    for position, group in enumerate(ordered):
        if group.position != position:
            fields = {"id": group.id, "position": position, "updated_at": store.stamp(group.updated_at)}
            try:
                store.apply_group(db, user_id, fields)
            except store.Rejected as error:
                _refused(error)
    db.commit()


@router.post("/groups/move", status_code=status.HTTP_204_NO_CONTENT)
def move_to_group(body: GroupMoveIn, auth: WriteAuthDep, db: DbDep) -> None:
    """Group mode's "Move to a group": the habits go into ``group_id``, or out of
    any group when it is null. Archived habits keep the group they're given."""
    user_id = auth.user.id
    if body.group_id is not None:
        _get_group(db, user_id, body.group_id)
    _move(db, user_id, body.habit_ids, body.group_id)
    db.commit()


@router.patch("/groups/{group_id}", response_model=GroupRow)
def update_group(group_id: str, body: GroupUpdate, auth: WriteAuthDep, db: DbDep):
    """Rename a group, or move it in the list."""
    user_id = auth.user.id
    group = _get_group(db, user_id, group_id)
    changes = body.model_dump(exclude_unset=True)
    if "name" in changes and changes["name"] != group.name:
        if has_line_break(changes["name"]):
            raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, "name: Must not contain line breaks")
        _check_name(db, user_id, changes["name"], renaming=group.id)
    if changes:
        fields = {**changes, "id": group.id, "updated_at": store.stamp(group.updated_at)}
        try:
            group, _ = store.apply_group(db, user_id, fields)
        except store.Rejected as error:
            _refused(error)
    db.commit()
    return group


@router.delete("/groups/{group_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_group(group_id: str, auth: WriteAuthDep, db: DbDep) -> None:
    """Delete a group. Its habits stay, without a group."""
    user_id = auth.user.id
    group = _get_group(db, user_id, group_id)
    fields = {"id": group.id, "deleted": True, "updated_at": store.stamp(group.updated_at)}
    try:
        store.apply_group(db, user_id, fields)
    except store.Rejected as error:
        _refused(error)
    store.ungroup_habits(db, user_id, group.id)
    db.commit()
