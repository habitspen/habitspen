"""Complete MCP tool suite for Habits Pen with hard safety guardrails."""

import json
import uuid
from collections import defaultdict
from collections.abc import Callable
from dataclasses import dataclass
from datetime import date, datetime, timedelta, timezone
from functools import lru_cache
from typing import Any

from pydantic import BaseModel
from sqlalchemy import exists, func, or_, select
from sqlalchemy.orm import Session

from ..config import BACKEND_DIR
from ..models import (
    JOURNAL_MOODS,
    Category,
    DayNote,
    Entry,
    Group,
    Habit,
    Journal,
    JournalEntry,
    JournalPrompt,
)
from ..schemas import (
    CategoryRow,
    HabitRow,
    JournalEntryRow,
    JournalPromptRow,
    JournalRow,
    MoodBucketOut,
    MoodStatsOut,
    extract_inline_tags,
    is_uuid,
)
from ..services import scoring, store
from .auth import McpAuth
from .schemas import (
    MAX_ARCHIVE_BATCH,
    MAX_ENTRY_BATCH,
    MAX_HABIT_BATCH,
    MAX_JOURNAL_ADD_BATCH,
    MAX_ROUTINE_BATCH,
    AddJournalEntriesIn,
    ArchiveHabitsIn,
    CreateHabitsIn,
    CreateRoutinesIn,
    EmptyIn,
    GetMoodStatsIn,
    GetStatsIn,
    GetTodayIn,
    ListHabitsIn,
    ListJournalEntriesIn,
    LogHabitEntriesIn,
    UpdateHabitsIn,
    UpdateRoutinesIn,
)


class ToolError(Exception):
    """Plain-English tool error returned as MCP isError: true."""


@dataclass(frozen=True)
class ToolSpec:
    name: str
    description: str
    permission: str | None
    permission_label: str
    input_model: type[BaseModel]
    handler: Callable[[Session, McpAuth, Any], dict[str, Any]]
    read_only: bool
    idempotent: bool

    def to_mcp_definition(self) -> dict[str, Any]:
        return {
            "name": self.name,
            "description": self.description,
            "inputSchema": self.input_model.model_json_schema(),
            "annotations": {
                "readOnlyHint": self.read_only,
                "destructiveHint": False,
                "idempotentHint": self.idempotent,
            },
        }


def _utc_today() -> date:
    return datetime.now(timezone.utc).date()


@lru_cache
def _curated_prompts() -> list[dict[str, str]]:
    for candidate in (
        BACKEND_DIR.parent / "shared" / "journal-prompts.json",
        BACKEND_DIR / "shared" / "journal-prompts.json",
    ):
        if candidate.is_file():
            return json.loads(candidate.read_text(encoding="utf-8"))
    return []


def _note(auth: McpAuth, note: str) -> str:
    """A note on a habit or a day, for an answer: private writing, so only for
    a connection that may read the journal. The field stays, empty, so
    connected apps keep working."""
    return note if auth.can_read_journal else ""


def _get_live_habit(db: Session, user_id: int, habit_id: str) -> Habit:
    habit = db.get(Habit, habit_id) if is_uuid(habit_id) else None
    if habit is None or habit.user_id != user_id or habit.deleted:
        raise ToolError("Habit not found")
    return habit


def _get_live_category(db: Session, user_id: int, category_id: str) -> Category:
    category = db.get(Category, category_id) if is_uuid(category_id) else None
    if category is None or category.user_id != user_id or category.deleted:
        raise ToolError("Routine not found")
    return category


def _live_routine_map(db: Session, user_id: int) -> dict[str, Category]:
    rows = db.scalars(
        select(Category)
        .where(Category.user_id == user_id, Category.deleted.is_(False))
        .order_by(Category.position, func.lower(Category.name), Category.name, Category.id)
    ).all()
    return {row.id: row for row in rows}


def _live_group_names(db: Session, user_id: int) -> dict[str, str]:
    """The account's live groups, id to name. AI connections see a habit's
    group but can't change groups (G17)."""
    query = select(Group.id, Group.name).where(Group.user_id == user_id, Group.deleted.is_(False))
    return {group_id: name for group_id, name in db.execute(query)}


def _set_routine_habits(db: Session, user_id: int, category_id: str, habit_ids: list[str]) -> None:
    wanted = set(habit_ids)
    for hid in wanted:
        _get_live_habit(db, user_id, hid)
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
        store.apply_habit(
            db,
            user_id,
            {"id": habit.id, "category_ids": updated_ids, "updated_at": store.stamp(habit.updated_at)},
        )


def _serialize_habit(habit: Habit, routines: dict[str, Category], groups: dict[str, str]) -> dict[str, Any]:
    row = HabitRow.model_validate(habit)
    cids = [cid for cid in row.category_ids if cid in routines]
    row.category_ids = cids
    row.category_id = cids[0] if cids else None
    if row.group_id not in groups:
        row.group_id = None
    data = row.model_dump(mode="json")
    data["routine_names"] = [routines[cid].name for cid in cids]
    data["group_name"] = groups[row.group_id] if row.group_id is not None else None
    return data


# ---------------------------------------------------------------- always-on read tools


def _get_today(db: Session, auth: McpAuth, args: GetTodayIn) -> dict[str, Any]:
    day = args.day or _utc_today()
    if day > store.latest_day():
        raise ToolError("That day is in the future")

    user_id = auth.user_id
    routines = _live_routine_map(db, user_id)
    groups = _live_group_names(db, user_id)
    habits = list(
        db.scalars(
            select(Habit)
            .where(Habit.user_id == user_id, Habit.deleted.is_(False))
            .order_by(Habit.position, func.lower(Habit.name), Habit.name, Habit.id)
        )
    )
    entries = {
        e.habit_id: e
        for e in db.scalars(
            select(Entry)
            .where(Entry.user_id == user_id, Entry.day == day, Entry.deleted.is_(False))
            .order_by(Entry.habit_id)
        )
    }
    day_note = db.get(DayNote, (user_id, day))

    due_habits: list[dict[str, Any]] = []
    counted: list[tuple[str, int, int | None]] = []
    done = in_progress = slipped = to_go = 0

    for habit in habits:
        entry = entries.get(habit.id)
        value = entry.value if entry else None
        if not scoring.counts_on(scoring.Plan(habit), day, value):
            continue
        counted.append((habit.kind, habit.weight, value))
        if value is None:
            to_go += 1
        elif value >= 100:
            done += 1
        elif habit.kind == "percent" and value > 0:
            in_progress += 1
        else:
            slipped += 1

        cids = [cid for cid in store.live_category_ids(db, user_id, habit) if cid in routines]
        group_id = habit.group_id if habit.group_id in groups else None
        due_habits.append(
            {
                "id": habit.id,
                "name": habit.name,
                "description": habit.description,
                "kind": habit.kind,
                "weight": habit.weight,
                "color": habit.color,
                "icon": habit.icon,
                "tile_size": habit.tile_size,
                "reminder_time": habit.reminder_time,
                "category_ids": cids,
                "routine_names": [routines[cid].name for cid in cids],
                "group_id": group_id,
                "group_name": groups[group_id] if group_id is not None else None,
                "logged": entry is not None,
                "value": value,
                "note": _note(auth, entry.note) if entry else "",
            }
        )

    totals = scoring.day_totals(counted)
    return {
        "day": day.isoformat(),
        "score": totals.score,
        "is_perfect": totals.is_perfect,
        "due": totals.due,
        "logged": totals.logged,
        "counts": {
            "done": done,
            "in_progress": in_progress,
            "slipped": slipped,
            "to_go": to_go,
        },
        "day_note": _note(auth, day_note.note) if day_note is not None and not day_note.deleted else "",
        "routines": [CategoryRow.model_validate(r).model_dump(mode="json") for r in routines.values()],
        "habits": due_habits,
    }


def _list_habits(db: Session, auth: McpAuth, args: ListHabitsIn) -> dict[str, Any]:
    routines = _live_routine_map(db, auth.user_id)
    query = select(Habit).where(Habit.user_id == auth.user_id, Habit.deleted.is_(False))
    if not args.include_archived:
        query = query.where(Habit.archived_on.is_(None))
    habits = db.scalars(query.order_by(Habit.position, func.lower(Habit.name), Habit.name, Habit.id)).all()
    groups = _live_group_names(db, auth.user_id)
    items = [_serialize_habit(h, routines, groups) for h in habits]
    return {"habits": items, "count": len(items)}


def _list_routines(db: Session, auth: McpAuth, _: EmptyIn) -> dict[str, Any]:
    routines = _live_routine_map(db, auth.user_id)
    habits = db.scalars(
        select(Habit)
        .where(Habit.user_id == auth.user_id, Habit.deleted.is_(False))
        .order_by(Habit.position, func.lower(Habit.name), Habit.name, Habit.id)
    ).all()
    members: dict[str, list[dict[str, str]]] = defaultdict(list)
    for habit in habits:
        for cid in store.live_category_ids(db, auth.user_id, habit):
            if cid in routines:
                members[cid].append({"id": habit.id, "name": habit.name})

    out: list[dict[str, Any]] = []
    for cid, cat in routines.items():
        row = CategoryRow.model_validate(cat).model_dump(mode="json")
        row["habit_ids"] = [m["id"] for m in members[cid]]
        row["habits"] = members[cid]
        out.append(row)
    return {"routines": out, "count": len(out)}


def _get_stats(db: Session, auth: McpAuth, args: GetStatsIn) -> dict[str, Any]:
    ref_today = args.today or _utc_today()
    if ref_today > store.latest_day():
        raise ToolError("That day is in the future")
    start = ref_today - timedelta(days=args.days - 1)
    user_id = auth.user_id

    habits = list(
        db.scalars(
            select(Habit)
            .where(Habit.user_id == user_id, Habit.deleted.is_(False))
            .order_by(Habit.position, func.lower(Habit.name), Habit.name, Habit.id)
        )
    )
    values: dict[str, dict[date, int]] = defaultdict(dict)
    for habit_id, day, value in db.execute(
        select(Entry.habit_id, Entry.day, Entry.value).where(
            Entry.user_id == user_id, Entry.deleted.is_(False), Entry.day <= ref_today
        )
    ):
        values[habit_id][day] = value

    plans = {h.id: scoring.Plan(h) for h in habits}
    daily_scores: list[dict[str, Any]] = []
    perfect_run = perfect_best = 0
    cursor = start
    while cursor <= ref_today:
        counted: list[tuple[str, int, int | None]] = []
        for habit in habits:
            val = values.get(habit.id, {}).get(cursor)
            if scoring.counts_on(plans[habit.id], cursor, val):
                counted.append((habit.kind, habit.weight, val))
        totals = scoring.day_totals(counted)
        if totals.is_perfect:
            perfect_run += 1
        elif totals.due > 0 and not (cursor == ref_today and totals.logged == 0):
            perfect_run = 0
        perfect_best = max(perfect_best, perfect_run)
        daily_scores.append(
            {
                "day": cursor.isoformat(),
                "score": totals.score,
                "due": totals.due,
                "done": totals.done,
                "complete": totals.complete,
                "is_perfect": totals.is_perfect,
            }
        )
        cursor += timedelta(days=1)

    habit_stats: list[dict[str, Any]] = []
    for habit in habits:
        plan = plans[habit.id]
        logged = values.get(habit.id, {})
        cur, best = scoring.streaks(plan, logged, ref_today)
        rate_7, _ = scoring.window_stats(plan, logged, ref_today, 7)
        rate_30, average_30 = scoring.window_stats(plan, logged, ref_today, 30)
        rate_90, _ = scoring.window_stats(plan, logged, ref_today, 90)
        habit_stats.append(
            {
                "habit_id": habit.id,
                "name": habit.name,
                "kind": habit.kind,
                "current_streak": cur,
                "best_streak": best,
                "rate_7": rate_7,
                "rate_30": rate_30,
                "rate_90": rate_90,
                "average_30": average_30,
                "total_done": sum(1 for v in logged.values() if scoring.is_success(habit.kind, v)),
            }
        )

    return {
        "days": args.days,
        "today": ref_today.isoformat(),
        "perfect_day_streak": {"current": perfect_run, "best": perfect_best},
        "daily_scores": daily_scores,
        "habits": habit_stats,
    }


# ---------------------------------------------------------------- write tools (habits & routines)


def _log_habit_entries(db: Session, auth: McpAuth, args: LogHabitEntriesIn) -> dict[str, Any]:
    if len(args.entries) > MAX_ENTRY_BATCH:
        raise ToolError(f"At most {MAX_ENTRY_BATCH} entries per call")

    results: list[dict[str, Any]] = []
    for item in args.entries:
        habit = _get_live_habit(db, auth.user_id, item.habit_id)
        existing = db.get(Entry, (habit.id, item.day))
        if item.clear:
            if existing is not None and not existing.deleted:
                store.apply_entry(
                    db,
                    auth.user_id,
                    {
                        "habit_id": habit.id,
                        "day": item.day,
                        "deleted": True,
                        "updated_at": store.stamp(existing.updated_at),
                    },
                )
            results.append({"habit_id": habit.id, "day": item.day.isoformat(), "cleared": True})
            continue

        note = item.note
        if note is None:
            note = existing.note if existing is not None and not existing.deleted else ""
        saved, _ = store.apply_entry(
            db,
            auth.user_id,
            {
                "habit_id": habit.id,
                "day": item.day,
                "value": item.value,
                "note": note,
                "deleted": False,
                "updated_at": store.stamp(existing.updated_at if existing else None),
            },
        )
        results.append(
            {
                "habit_id": habit.id,
                "day": item.day.isoformat(),
                "value": saved.value,
                # The note this call sent is no secret to it; one kept from before is.
                "note": saved.note if item.note is not None else _note(auth, saved.note),
                "cleared": False,
            }
        )
    return {"logged": results, "count": len(results)}


def _create_habits(db: Session, auth: McpAuth, args: CreateHabitsIn) -> dict[str, Any]:
    if len(args.habits) > MAX_HABIT_BATCH:
        raise ToolError(f"At most {MAX_HABIT_BATCH} habits per call")

    routines = _live_routine_map(db, auth.user_id)
    groups = _live_group_names(db, auth.user_id)
    for item in args.habits:
        for cid in item.category_ids:
            if cid not in routines:
                raise ToolError("Routine not found")

    last = db.scalar(
        select(func.max(Habit.position)).where(Habit.user_id == auth.user_id, Habit.deleted.is_(False))
    )
    next_pos = (last if last is not None else -1) + 1
    today = _utc_today()
    created: list[dict[str, Any]] = []

    for item in args.habits:
        start_date = item.start_date or today
        pos = min(next_pos, store.MAX_POSITION)
        next_pos += 1
        fields = {
            "id": str(uuid.uuid4()),
            "name": item.name,
            "description": item.description,
            "kind": item.kind,
            "weight": item.weight,
            "schedule": [{"start": start_date, "weekdays": item.weekdays}],
            "reminder_time": item.reminder_time,
            "color": item.color,
            "icon": item.icon,
            "tile_size": item.tile_size,
            "category_ids": item.category_ids,
            "start_date": start_date,
            "position": pos,
            "updated_at": store.now_ms(),
        }
        habit, _ = store.apply_habit(db, auth.user_id, fields, only_new=True)
        created.append(_serialize_habit(habit, routines, groups))
    return {"habits": created, "count": len(created)}


def _update_habits(db: Session, auth: McpAuth, args: UpdateHabitsIn) -> dict[str, Any]:
    if len(args.habits) > MAX_HABIT_BATCH:
        raise ToolError(f"At most {MAX_HABIT_BATCH} habits per call")

    routines = _live_routine_map(db, auth.user_id)
    groups = _live_group_names(db, auth.user_id)
    today = _utc_today()
    updated: list[dict[str, Any]] = []

    for item in args.habits:
        habit = _get_live_habit(db, auth.user_id, item.habit_id)
        changes = item.model_dump(exclude_unset=True, exclude={"habit_id", "weekdays", "effective_from"})
        if "category_ids" in changes:
            for cid in changes["category_ids"]:
                if cid not in routines:
                    raise ToolError("Routine not found")
        if "weekdays" in item.model_fields_set and item.weekdays is not None:
            eff = item.effective_from or today
            if eff > store.latest_day():
                raise ToolError("That day is in the future")
            changes["schedule"] = store.changed_days(habit, item.weekdays, eff)
        fields = {**changes, "id": habit.id, "updated_at": store.stamp(habit.updated_at)}
        saved, _ = store.apply_habit(db, auth.user_id, fields)
        updated.append(_serialize_habit(saved, routines, groups))
    return {"habits": updated, "count": len(updated)}


def _create_routines(db: Session, auth: McpAuth, args: CreateRoutinesIn) -> dict[str, Any]:
    if len(args.routines) > MAX_ROUTINE_BATCH:
        raise ToolError(f"At most {MAX_ROUTINE_BATCH} routines per call")

    for item in args.routines:
        if item.habit_ids is not None:
            for hid in set(item.habit_ids):
                _get_live_habit(db, auth.user_id, hid)

    last = db.scalar(
        select(func.max(Category.position)).where(Category.user_id == auth.user_id, Category.deleted.is_(False))
    )
    next_pos = (last if last is not None else -1) + 1
    created: list[dict[str, Any]] = []

    for item in args.routines:
        pos = min(next_pos, store.MAX_POSITION)
        next_pos += 1
        fields = {
            "id": str(uuid.uuid4()),
            "name": item.name,
            "color": item.color,
            "start_time": item.start_time,
            "end_time": item.end_time,
            "icon": item.icon,
            "weekdays": item.weekdays,
            "sound": item.sound,
            "vibration": item.vibration,
            "position": pos,
            "updated_at": store.now_ms(),
        }
        cat, _ = store.apply_category(db, auth.user_id, fields, only_new=True)
        if item.habit_ids is not None:
            _set_routine_habits(db, auth.user_id, cat.id, item.habit_ids)
        row = CategoryRow.model_validate(cat).model_dump(mode="json")
        if item.habit_ids is not None:
            row["habit_ids"] = item.habit_ids
        created.append(row)
    return {"routines": created, "count": len(created)}


def _update_routines(db: Session, auth: McpAuth, args: UpdateRoutinesIn) -> dict[str, Any]:
    if len(args.routines) > MAX_ROUTINE_BATCH:
        raise ToolError(f"At most {MAX_ROUTINE_BATCH} routines per call")

    updated: list[dict[str, Any]] = []
    for item in args.routines:
        cat = _get_live_category(db, auth.user_id, item.routine_id)
        changes = item.model_dump(exclude_unset=True, exclude={"routine_id", "habit_ids"})
        habit_ids = item.habit_ids if "habit_ids" in item.model_fields_set else None
        if habit_ids is not None:
            for hid in set(habit_ids):
                _get_live_habit(db, auth.user_id, hid)
        if changes or habit_ids is None:
            cat, _ = store.apply_category(
                db,
                auth.user_id,
                {**changes, "id": cat.id, "updated_at": store.stamp(cat.updated_at)},
            )
        if habit_ids is not None:
            _set_routine_habits(db, auth.user_id, cat.id, habit_ids)
        row = CategoryRow.model_validate(cat).model_dump(mode="json")
        if habit_ids is not None:
            row["habit_ids"] = habit_ids
        updated.append(row)
    return {"routines": updated, "count": len(updated)}


def _archive_habits(db: Session, auth: McpAuth, args: ArchiveHabitsIn) -> dict[str, Any]:
    if len(args.items) > MAX_ARCHIVE_BATCH:
        raise ToolError(f"At most {MAX_ARCHIVE_BATCH} habits per call")

    routines = _live_routine_map(db, auth.user_id)
    groups = _live_group_names(db, auth.user_id)
    today = _utc_today()
    out: list[dict[str, Any]] = []
    for item in args.items:
        habit = _get_live_habit(db, auth.user_id, item.habit_id)
        archived_on = (item.archived_on or today) if item.archive else None
        saved, _ = store.apply_habit(
            db,
            auth.user_id,
            {"id": habit.id, "archived_on": archived_on, "updated_at": store.stamp(habit.updated_at)},
        )
        out.append(_serialize_habit(saved, routines, groups))
    return {"habits": out, "count": len(out)}


# ---------------------------------------------------------------- journal tools


def _list_journals(db: Session, auth: McpAuth, _: EmptyIn) -> dict[str, Any]:
    journals = list(
        db.scalars(
            select(Journal)
            .where(Journal.user_id == auth.user_id, Journal.deleted.is_(False))
            .order_by(Journal.is_main.desc(), Journal.position, func.lower(Journal.name), Journal.name, Journal.id)
        )
    )
    counts = dict(
        db.execute(
            select(JournalEntry.journal_id, func.count())
            .where(JournalEntry.user_id == auth.user_id, JournalEntry.deleted.is_(False))
            .group_by(JournalEntry.journal_id)
        ).all()
    )
    out: list[dict[str, Any]] = []
    for journal in journals:
        row = JournalRow.model_validate(journal).model_dump(mode="json")
        row["entry_count"] = int(counts.get(journal.id, 0))
        out.append(row)
    return {"journals": out, "count": len(out)}


def _list_journal_entries(db: Session, auth: McpAuth, args: ListJournalEntriesIn) -> dict[str, Any]:
    filters = [JournalEntry.user_id == auth.user_id, JournalEntry.deleted.is_(False)]
    if args.journal_id is not None:
        filters.append(JournalEntry.journal_id == args.journal_id)
    if args.q is not None and args.q.strip():
        needle = args.q.strip().lower()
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
    if args.mood is not None:
        filters.append(JournalEntry.mood == args.mood)
    if args.tag is not None and args.tag.strip():
        normalized = args.tag.strip().removeprefix("#").lower()
        filters.append(JournalEntry.tags.contains([normalized]))
    if args.habit_id is not None:
        filters.append(JournalEntry.habit_id == args.habit_id)
    if args.category_id is not None:
        filters.append(JournalEntry.category_id == args.category_id)
    if args.start is not None:
        filters.append(JournalEntry.day >= args.start)
    if args.end is not None:
        filters.append(JournalEntry.day <= args.end)

    total = int(db.scalar(select(func.count()).select_from(JournalEntry).where(*filters)) or 0)
    rows = list(
        db.scalars(
            select(JournalEntry)
            .where(*filters)
            .order_by(JournalEntry.day.desc(), JournalEntry.entry_at.desc(), JournalEntry.id.desc())
            .limit(args.limit)
        )
    )
    items = [JournalEntryRow.model_validate(row).model_dump(mode="json") for row in rows]
    return {"items": items, "total": total, "has_more": len(items) < total}


def _get_mood_stats(db: Session, auth: McpAuth, args: GetMoodStatsIn) -> dict[str, Any]:
    ref_today = args.today or _utc_today()
    if ref_today > store.latest_day():
        raise ToolError("That day is in the future")
    window_start = ref_today - timedelta(days=args.days - 1)
    completed_end = ref_today - timedelta(days=1)
    user_id = auth.user_id

    habits = list(
        db.scalars(
            select(Habit)
            .where(Habit.user_id == user_id, Habit.deleted.is_(False))
            .order_by(Habit.position, func.lower(Habit.name), Habit.name, Habit.id)
        )
    )
    values: dict[str, dict[date, int]] = defaultdict(dict)
    for habit_id, day, value in db.execute(
        select(Entry.habit_id, Entry.day, Entry.value).where(
            Entry.user_id == user_id,
            Entry.deleted.is_(False),
            Entry.day >= window_start,
            Entry.day <= completed_end,
        )
    ):
        values[habit_id][day] = value

    journal_rows = db.execute(
        select(JournalEntry.day, JournalEntry.entry_at, JournalEntry.id, JournalEntry.mood)
        .where(
            JournalEntry.user_id == user_id,
            JournalEntry.deleted.is_(False),
            JournalEntry.day >= window_start,
            JournalEntry.day <= ref_today,
            JournalEntry.mood.is_not(None),
        )
        .order_by(JournalEntry.day, JournalEntry.entry_at, JournalEntry.id)
    ).all()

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

    out = MoodStatsOut(
        days=args.days,
        total_entries=sum(mood_counts.values()),
        mood_counts=mood_counts,
        by_mood=by_mood,
    )
    return out.model_dump(mode="json")


def _list_journal_prompts(db: Session, auth: McpAuth, _: EmptyIn) -> dict[str, Any]:
    custom = db.scalars(
        select(JournalPrompt)
        .where(JournalPrompt.user_id == auth.user_id, JournalPrompt.deleted.is_(False))
        .order_by(JournalPrompt.position, func.lower(JournalPrompt.text), JournalPrompt.text, JournalPrompt.id)
    ).all()
    return {
        "curated": _curated_prompts(),
        "custom": [JournalPromptRow.model_validate(row).model_dump(mode="json") for row in custom],
    }


def _add_journal_entries(db: Session, auth: McpAuth, args: AddJournalEntriesIn) -> dict[str, Any]:
    if len(args.entries) > MAX_JOURNAL_ADD_BATCH:
        raise ToolError(f"At most {MAX_JOURNAL_ADD_BATCH} journal entries per call")

    today = _utc_today()
    created: list[dict[str, Any]] = []
    for item in args.entries:
        if item.habit_id is not None:
            _get_live_habit(db, auth.user_id, item.habit_id)
        if item.category_id is not None:
            _get_live_category(db, auth.user_id, item.category_id)
        now = store.now_ms()
        fields = {
            "id": str(uuid.uuid4()),
            "journal_id": item.journal_id,
            "day": item.day or today,
            "entry_at": item.entry_at if item.entry_at is not None else now,
            "title": item.title,
            "body": item.body,
            "mood": item.mood,
            "tags": extract_inline_tags(item.body) if item.tags is None else item.tags,
            "habit_id": item.habit_id,
            "category_id": item.category_id,
            "prompt_text": item.prompt_text,
            "updated_at": now,
        }
        saved, _ = store.apply_journal_entry(
            db,
            auth.user_id,
            fields,
            only_new=True,
            forced_source_label=auth.connection_name,
        )
        created.append(JournalEntryRow.model_validate(saved).model_dump(mode="json"))
    return {"entries": created, "count": len(created)}


# ---------------------------------------------------------------- tool registry (zero delete tools)

_TOOL_LIST: tuple[ToolSpec, ...] = (
    ToolSpec(
        name="get_today",
        description="Get habits due on a day (defaults to UTC today), routines, logged values, daily score, and counts. "
        "Notes are empty unless the connection may read the journal.",
        permission=None,
        permission_label="Read habits, routines & stats",
        input_model=GetTodayIn,
        handler=_get_today,
        read_only=True,
        idempotent=True,
    ),
    ToolSpec(
        name="list_habits",
        description="List the user's habits with schedules, icons, colours, weights, descriptions, and routine memberships.",
        permission=None,
        permission_label="Read habits, routines & stats",
        input_model=ListHabitsIn,
        handler=_list_habits,
        read_only=True,
        idempotent=True,
    ),
    ToolSpec(
        name="list_routines",
        description="List the user's routines with start times, weekdays, sounds, vibrations, and ordered member habits.",
        permission=None,
        permission_label="Read habits, routines & stats",
        input_model=EmptyIn,
        handler=_list_routines,
        read_only=True,
        idempotent=True,
    ),
    ToolSpec(
        name="get_stats",
        description="Get daily score series, per-habit streaks, 7/30/90-day completion rates, and perfect-day streak.",
        permission=None,
        permission_label="Read habits, routines & stats",
        input_model=GetStatsIn,
        handler=_get_stats,
        read_only=True,
        idempotent=True,
    ),
    ToolSpec(
        name="log_habit_entries",
        description="Log or clear up to 32 habit entries (0 or 100 for check/avoid; 0-100 for percent; optional note).",
        permission="can_log_habits",
        permission_label="Check / log habits",
        input_model=LogHabitEntriesIn,
        handler=_log_habit_entries,
        read_only=False,
        idempotent=True,
    ),
    ToolSpec(
        name="create_habits",
        description="Create up to 32 new habits in one call.",
        permission="can_write_habits",
        permission_label="Create / edit habits & routines",
        input_model=CreateHabitsIn,
        handler=_create_habits,
        read_only=False,
        idempotent=False,
    ),
    ToolSpec(
        name="update_habits",
        description="Edit up to 32 existing habits (never changes kind, never deletes).",
        permission="can_write_habits",
        permission_label="Create / edit habits & routines",
        input_model=UpdateHabitsIn,
        handler=_update_habits,
        read_only=False,
        idempotent=True,
    ),
    ToolSpec(
        name="create_routines",
        description="Create up to 8 new routines in one call with optional member habit_ids.",
        permission="can_write_habits",
        permission_label="Create / edit habits & routines",
        input_model=CreateRoutinesIn,
        handler=_create_routines,
        read_only=False,
        idempotent=False,
    ),
    ToolSpec(
        name="update_routines",
        description="Edit up to 8 existing routines and optionally update their member habit_ids.",
        permission="can_write_habits",
        permission_label="Create / edit habits & routines",
        input_model=UpdateRoutinesIn,
        handler=_update_routines,
        read_only=False,
        idempotent=True,
    ),
    ToolSpec(
        name="archive_habits",
        description="Archive or unarchive up to 32 habits (preserves all history; never deletes).",
        permission="can_archive_habits",
        permission_label="Archive habits",
        input_model=ArchiveHabitsIn,
        handler=_archive_habits,
        read_only=False,
        idempotent=True,
    ),
    ToolSpec(
        name="list_journals",
        description="List the user's journals (id, name, colour, is_main, position, entry_count).",
        permission="can_read_journal",
        permission_label="Read journal entries",
        input_model=EmptyIn,
        handler=_list_journals,
        read_only=True,
        idempotent=True,
    ),
    ToolSpec(
        name="list_journal_entries",
        description="Read newest-first journal entries with optional search, mood, tag, habit/routine link, and date filters.",
        permission="can_read_journal",
        permission_label="Read journal entries",
        input_model=ListJournalEntriesIn,
        handler=_list_journal_entries,
        read_only=True,
        idempotent=True,
    ),
    ToolSpec(
        name="get_mood_stats",
        description="Get mood distribution and mood-vs-habit-score breakdown over 7-365 days.",
        permission="can_read_journal",
        permission_label="Read journal entries",
        input_model=GetMoodStatsIn,
        handler=_get_mood_stats,
        read_only=True,
        idempotent=True,
    ),
    ToolSpec(
        name="list_journal_prompts",
        description="List curated reflection prompts and the user's custom reflection prompts.",
        permission="can_read_journal",
        permission_label="Read journal entries",
        input_model=EmptyIn,
        handler=_list_journal_prompts,
        read_only=True,
        idempotent=True,
    ),
    ToolSpec(
        name="add_journal_entries",
        description="Append up to 3 new journal entries (append-only; never edits or deletes existing entries).",
        permission="can_write_journal",
        permission_label="Write journal entries",
        input_model=AddJournalEntriesIn,
        handler=_add_journal_entries,
        read_only=False,
        idempotent=False,
    ),
)

TOOLS: dict[str, ToolSpec] = {spec.name: spec for spec in _TOOL_LIST}


def list_permitted_tools(auth: McpAuth) -> list[dict[str, Any]]:
    return [spec.to_mcp_definition() for spec in _TOOL_LIST if auth.has_permission(spec.permission)]
