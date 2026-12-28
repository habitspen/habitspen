"""The watch over the order of reads (ordered_reads.py) sees what it must."""

from datetime import date

import pytest
from sqlalchemy import select

from app.db import SessionLocal, act_as
from app.models import Entry, Habit, Journal

from . import ordered_reads
from .conftest import EMAIL, user_id


@pytest.fixture
def me(web) -> int:
    for name in ("Read", "Read"):
        made = web.post("/api/habits", json={"name": name, "kind": "check", "start_date": "2026-01-01"})
        assert made.status_code == 201, made.text
    return user_id(EMAIL)


def _found(me: int, *statements) -> list[str]:
    ordered_reads.taken()
    with SessionLocal() as db:
        act_as(db, me)
        for statement in statements:
            db.scalars(statement).all()
    return ordered_reads.taken()


def test_records_in_no_order_are_found(me):
    (place,) = _found(me, select(Habit).where(Habit.user_id == me))
    assert "tests/test_ordered_reads.py" in place and "2 records without ORDER BY" in place


def test_an_order_with_ties_is_found(me):
    (place,) = _found(me, select(Habit).order_by(Habit.position, Habit.name))
    assert "leaves ties (add id)" in place


def test_complete_orders_and_single_records_are_fine(me):
    assert _found(
        me,
        select(Habit).order_by(Habit.name, Habit.id),
        select(Habit).order_by(Habit.rev),
        select(Entry).where(Entry.user_id == me, Entry.day == date(2026, 1, 1)).order_by(Entry.habit_id),
        select(Journal).where(Journal.user_id == me),  # there is one
        select(Habit.id),
    ) == []
