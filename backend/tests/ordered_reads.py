"""A read of several records must say in which order it wants them.

Without a complete ORDER BY the database returns rows in whatever order they
lie in its files. That is usually the order they were written in, so a rule
that depends on it seems to work, and then fails now and then: revisions given
out in a different order for two equal accounts (28 Dec 2026), or two habits
of the same name changing places between two requests.

So during every test (conftest.py), each read of whole records by the server
is looked at. The test fails, every time and with the line that read them, if

- several records came back and nothing was said about their order, or
- the order leaves ties: it names neither the revision (unique per account)
  nor the table's key. Columns the WHERE pins to one value count as named.

Reads of single columns are left alone: they fill sets and dictionaries.
"""

import sys

from sqlalchemy import event, inspect
from sqlalchemy.sql import operators, visitors
from sqlalchemy.sql.elements import BinaryExpression, ColumnElement

found: list[str] = []


def _where() -> str:
    frame = sys._getframe()
    while frame is not None:
        path = frame.f_code.co_filename.replace("\\", "/")
        if ("/app/" in path or "/tests/" in path) and not path.endswith("/ordered_reads.py") and "site-packages" not in path:
            return f"{path.rsplit('/backend/', 1)[-1]}:{frame.f_lineno} in {frame.f_code.co_name}"
        frame = frame.f_back
    return "somewhere"


def _names(expressions) -> set[str]:
    return {
        element.name
        for expression in expressions
        for element in visitors.iterate(expression)
        if isinstance(element, ColumnElement) and getattr(element, "table", None) is not None
    }


def _pinned(statement) -> set[str]:
    """Columns that ``WHERE column = value AND ...`` holds to one value."""
    clauses = list(statement._where_criteria)
    pinned = set()
    while clauses:
        clause = clauses.pop()
        if getattr(clause, "operator", None) is operators.and_:
            clauses.extend(clause.clauses)
        elif isinstance(clause, BinaryExpression) and clause.operator is operators.eq:
            pinned |= {side.name for side in (clause.left, clause.right) if getattr(side, "table", None) is not None}
    return pinned


def _look(state):
    if not state.is_select or state.is_column_load or state.is_relationship_load:
        return None
    statement = state.statement
    read = getattr(statement, "column_descriptions", None) or []
    if len(read) != 1 or not isinstance(read[0].get("expr"), type):
        return None  # columns, not records
    order = statement._order_by_clauses
    if order:
        key = {column.name for column in inspect(read[0]["expr"]).primary_key}
        named = _names(order)
        if "rev" not in named and not key <= named | _pinned(statement):
            found.append(f"{_where()}: ORDER BY leaves ties (add {', '.join(sorted(key - named))})")
        return None
    if state.execution_options.get("yield_per"):
        found.append(f"{_where()}: many records without ORDER BY")
        return None
    result = state.invoke_statement().freeze()
    if len(result.data) > 1:
        found.append(f"{_where()}: {len(result.data)} records without ORDER BY")
    return result()


def watch(*sessions) -> None:
    for session in sessions:
        event.listen(session, "do_orm_execute", _look)


def taken() -> list[str]:
    """What was found since the last time, each place once."""
    places = sorted(set(found))
    found.clear()
    return places
