"""One-time copy of the old SQLite database into PostgreSQL.

Production ran on SQLite (~/habit-tracker/data/habits.db on the server) before
it moved to PostgreSQL. The deploy (deploy/remote-deploy.sh) runs this in a
one-off container, with the SQLite folder mounted read-only:

    python -m app.sqlite_import status    what would happen; exit code 3 = a copy is needed
    python -m app.sqlite_import copy      copy if needed, then check the copy
    python -m app.sqlite_import confirm   the new version is live: never copy again

When a copy is needed:
- PostgreSQL has no data yet and an SQLite file is there (the first deploy), or
- an earlier copy was never confirmed (that deploy failed and went back to the
  SQLite version) and the SQLite file has changed since, because the old
  version kept running on it. PostgreSQL's copy is then out of date: it is
  emptied and copied again.

Safety:
- The SQLite file is never opened where it lies: it is copied to a temporary
  folder first (the deploy also mounts its folder read-only).
- Every table is copied, sessions included, so signed-in devices stay signed
  in. An unknown table or column stops the copy instead of being skipped.
- Afterwards every row is compared, plus each table's row count and each
  account's sync revision counter. Any difference stops the copy, and nothing
  is kept (it all happens in one transaction).
- Running it again is harmless: a finished copy is never repeated.

The bookkeeping lives in the table ops.sqlite_import, outside the app's own
tables (Alembic only looks at the "public" schema).
"""

import argparse
import hashlib
import json
import os
import re
import shutil
import sqlite3
import sys
import tempfile
import time
from collections import Counter
from datetime import date
from pathlib import Path

from sqlalchemy import Boolean, Date, Table, Uuid, func, insert, select, text
from sqlalchemy.dialects.postgresql import JSONB
from sqlalchemy.engine import Connection

from . import models
from .db import no_time_limits, owner_engine

# The copy writes every account's rows, so it logs in as the tables' owner
# (habits_owner, app/db_roles.py), never as the API.
engine = owner_engine()

DEFAULT_SQLITE_PATH = "/sqlite/habits.db"

# Parents before children, as the foreign keys need.
TABLES: list[Table] = [
    models.User.__table__,
    models.AuthSession.__table__,
    models.Category.__table__,
    models.Habit.__table__,
    models.Entry.__table__,
    models.DayNote.__table__,
]
# In the SQLite file but deliberately not copied: PostgreSQL has its own
# migration history (alembic/versions/0001_postgresql_baseline.py).
NOT_COPIED = {"alembic_version"}
# The SQLite layout this copy understands (the last SQLite migration on main).
SQLITE_SCHEMA_VERSION = "0001"
# Columns PostgreSQL gained after the move, which the SQLite file never had.
# Copied rows get their server default (email_verified: true, migration 0004;
# purged_rev: 0, migration 0005; sign_in_emails: false, migration 0010;
# tile_size: 'compact', migration 0011; icon: '', category_ids: [],
# migration 0012; routine weekdays: 127, sound: 'chime', vibration: 'pulse',
# migration 0013; routine icon: '', end_time: null, journal title: '',
# migration 0020) or none (a collection's start_time, migration 0009; a
# habit's group_id, migration 0024).
# Deleted rows arrive with their old text; the housekeeping job blanks them
# (app/housekeeping.py).
POSTGRES_ONLY = {
    "users": {"email_verified", "purged_rev", "sign_in_emails"},
    "categories": {"start_time", "end_time", "icon", "weekdays", "sound", "vibration"},
    "habits": {"tile_size", "icon", "category_ids", "group_id"},
    "journal_entries": {"title"},
}


def copied_columns(table: Table) -> list:
    """The columns both sides have: the ones this copy reads, writes and compares."""
    skip = POSTGRES_ONLY.get(table.name, set())
    return [column for column in table.columns if column.name not in skip]

UUID_TEXT = re.compile(r"^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
# Any fixed number; keeps two copies from running at once.
IMPORT_LOCK = 7_461_003

EXIT_NOTHING_TO_DO = 0
EXIT_FAILED = 1
EXIT_COPY_NEEDED = 3


class ImportProblem(Exception):
    """Something in the data or the layout that stops the copy."""


def say(message: str) -> None:
    print(f"[sqlite-import] {message}", flush=True)


def now_ms() -> int:
    return int(time.time() * 1000)


# ------------------------------------------------------------------ SQLite side


def sqlite_files(path: Path) -> list[Path]:
    """The database file and, if there is one, its write-ahead log."""
    wal = path.with_name(path.name + "-wal")
    return [path, wal] if wal.exists() else [path]


def fingerprint(files: list[Path]) -> str:
    digest = hashlib.sha256()
    for file in files:
        digest.update(file.name.encode())
        digest.update(file.read_bytes())
    return digest.hexdigest()


def snapshot(path: Path, folder: Path) -> tuple[sqlite3.Connection, str]:
    """Copy the SQLite files into `folder` and open the copy.

    Opening the copy may replay its write-ahead log; that only changes the copy."""
    copies = []
    for file in sqlite_files(path):
        target = folder / file.name
        shutil.copyfile(file, target)
        copies.append(target)
    conn = sqlite3.connect(folder / path.name)
    conn.row_factory = sqlite3.Row
    return conn, fingerprint(copies)


def check_layout(conn: sqlite3.Connection) -> None:
    names = {row[0] for row in conn.execute("SELECT name FROM sqlite_master WHERE type = 'table'")}
    names = {name for name in names if not name.startswith("sqlite_")}
    expected = {table.name for table in TABLES}
    unknown = names - expected - NOT_COPIED
    if unknown:
        raise ImportProblem(f"the SQLite file has tables this copy doesn't know: {sorted(unknown)}")
    missing = expected - names
    if missing:
        raise ImportProblem(f"the SQLite file lacks the tables {sorted(missing)}")
    version = conn.execute("SELECT version_num FROM alembic_version").fetchone()
    if version is None or version[0] != SQLITE_SCHEMA_VERSION:
        raise ImportProblem(
            f"the SQLite file is at layout {version[0] if version else 'none'}, "
            f"this copy understands {SQLITE_SCHEMA_VERSION}"
        )
    for table in TABLES:
        columns = {row[1] for row in conn.execute(f'PRAGMA table_info("{table.name}")')}
        wanted = {column.name for column in copied_columns(table)}
        if columns != wanted:
            raise ImportProblem(
                f"table {table.name}: SQLite has columns {sorted(columns)}, PostgreSQL {sorted(wanted)}"
            )


def convert(table: Table, row: sqlite3.Row) -> dict:
    """One SQLite row as the values PostgreSQL stores."""
    values = {}
    for column in copied_columns(table):
        value = row[column.name]
        kind = column.type
        if value is None:
            pass
        elif isinstance(kind, Uuid):
            if not isinstance(value, str) or not UUID_TEXT.match(value):
                raise ImportProblem(f"{table.name}.{column.name}: {value!r} is not a lowercase UUID")
        elif isinstance(kind, Date):
            value = date.fromisoformat(value)
        elif isinstance(kind, Boolean):
            if value not in (0, 1):
                raise ImportProblem(f"{table.name}.{column.name}: {value!r} is not 0 or 1")
            value = bool(value)
        elif isinstance(kind, JSONB):
            value = json.loads(value) if isinstance(value, str) else value
        elif isinstance(value, str) and "\x00" in value:
            raise ImportProblem(f"{table.name}.{column.name} holds a NUL character, which PostgreSQL can't store")
        values[column.name] = value
    return values


def read_sqlite(conn: sqlite3.Connection) -> dict[str, list[dict]]:
    return {
        table.name: [convert(table, row) for row in conn.execute(f'SELECT * FROM "{table.name}"')]
        for table in TABLES
    }


# -------------------------------------------------------------- PostgreSQL side


def ensure_bookkeeping(conn: Connection) -> None:
    conn.execute(text("CREATE SCHEMA IF NOT EXISTS ops"))
    conn.execute(
        text(
            """
            CREATE TABLE IF NOT EXISTS ops.sqlite_import (
                id smallint PRIMARY KEY CHECK (id = 1),
                state text NOT NULL CHECK (state IN ('pending', 'done')),
                fingerprint text NOT NULL,
                copied_at bigint NOT NULL,
                confirmed_at bigint,
                counts jsonb NOT NULL
            )
            """
        )
    )


def read_marker(conn: Connection) -> dict | None:
    if conn.execute(text("SELECT to_regclass('ops.sqlite_import')")).scalar() is None:
        return None
    row = conn.execute(text("SELECT state, fingerprint, copied_at, counts FROM ops.sqlite_import")).first()
    return dict(row._mapping) if row else None


def postgres_has_data(conn: Connection) -> bool:
    return any(conn.execute(select(table).limit(1)).first() for table in TABLES)


def canonical(table: Table, values: dict) -> tuple:
    """A row in a form that compares equal on both sides."""
    out = []
    for column in copied_columns(table):
        value = values[column.name]
        if isinstance(value, date):
            value = value.isoformat()
        elif isinstance(column.type, JSONB):
            value = json.dumps(value, sort_keys=True)
        elif isinstance(column.type, Uuid) and value is not None:
            value = str(value)
        out.append(value)
    return tuple(out)


def counts_and_revs(conn: Connection) -> tuple[dict[str, int], dict[int, int]]:
    counts = {table.name: conn.execute(select(func.count()).select_from(table)).scalar() for table in TABLES}
    users = models.User.__table__
    revs = dict(conn.execute(select(users.c.id, users.c.rev)).all())
    return counts, revs


def verify(conn: Connection, source: dict[str, list[dict]]) -> dict[str, int]:
    """Compare PostgreSQL with the SQLite rows; raise on any difference."""
    for table in TABLES:
        expected = Counter(canonical(table, row) for row in source[table.name])
        stored = Counter(canonical(table, dict(row._mapping)) for row in conn.execute(select(table)))
        if expected != stored:
            missing = sum((expected - stored).values())
            extra = sum((stored - expected).values())
            raise ImportProblem(f"table {table.name} differs: {missing} rows missing, {extra} unexpected")
    counts, revs = counts_and_revs(conn)
    for table in TABLES:
        if counts[table.name] != len(source[table.name]):
            raise ImportProblem(
                f"table {table.name}: {len(source[table.name])} rows in SQLite, {counts[table.name]} in PostgreSQL"
            )
    sqlite_revs = {row["id"]: row["rev"] for row in source["users"]}
    if revs != sqlite_revs:
        raise ImportProblem(f"sync revision counters differ: SQLite {sqlite_revs}, PostgreSQL {revs}")
    return counts


# ------------------------------------------------------------------- commands


def plan(sqlite_path: Path) -> tuple[bool, str]:
    """(copy needed?, why)."""
    if not sqlite_path.exists():
        return False, f"no SQLite file at {sqlite_path}: nothing to copy"
    with engine.connect() as conn:
        marker = read_marker(conn)
        if marker is None:
            if postgres_has_data(conn):
                return False, "PostgreSQL already holds data; the SQLite file is left alone"
            return True, "PostgreSQL is empty and there is an SQLite file: copying it"
        if marker["state"] == "done":
            return False, "the SQLite data was copied before and that version went live"
        if marker["fingerprint"] == fingerprint(sqlite_files(sqlite_path)):
            return False, "the SQLite data was copied before and hasn't changed since"
        return True, (
            "an earlier copy never went live and the SQLite file has changed since "
            "(the old version kept running on it): copying it again"
        )


def copy(sqlite_path: Path) -> int:
    needed, why = plan(sqlite_path)
    say(why)
    if not needed:
        return EXIT_NOTHING_TO_DO
    with tempfile.TemporaryDirectory(prefix="sqlite-import-") as folder:
        lite, print_ = snapshot(sqlite_path, Path(folder))
        try:
            check_layout(lite)
            source = read_sqlite(lite)
        finally:
            lite.close()

    with engine.begin() as conn:
        # The copy may take longer than the API's statement time limit allows.
        no_time_limits(conn)
        conn.execute(text("SELECT pg_advisory_xact_lock(:key)"), {"key": IMPORT_LOCK})
        ensure_bookkeeping(conn)
        if read_marker(conn) is not None:
            # A copy that never went live: start again from empty tables.
            names = ", ".join(table.name for table in TABLES)
            conn.execute(text(f"TRUNCATE {names} RESTART IDENTITY CASCADE"))
            conn.execute(text("DELETE FROM ops.sqlite_import"))
        elif postgres_has_data(conn):
            raise ImportProblem("PostgreSQL received data while the copy was starting")
        for table in TABLES:
            rows = source[table.name]
            if rows:
                conn.execute(insert(table), rows)
        # users.id counts on from the largest copied id.
        conn.execute(
            text(
                "SELECT setval(pg_get_serial_sequence('users', 'id'), "
                "coalesce((SELECT max(id) FROM users), 0) + 1, false)"
            )
        )
        counts = verify(conn, source)
        conn.execute(
            text(
                "INSERT INTO ops.sqlite_import (id, state, fingerprint, copied_at, counts) "
                "VALUES (1, 'pending', :fingerprint, :at, CAST(:counts AS jsonb))"
            ),
            {"fingerprint": print_, "at": now_ms(), "counts": json.dumps(counts)},
        )

    # Read it back once more, from a fresh connection, after the commit.
    with engine.connect() as conn:
        counts_after, revs_after = counts_and_revs(conn)
    sqlite_revs = {row["id"]: row["rev"] for row in source["users"]}
    if counts_after != counts or revs_after != sqlite_revs:
        raise ImportProblem("the committed copy doesn't match what was checked")

    say("copied and checked. Rows per table (SQLite = PostgreSQL):")
    for name, count in counts.items():
        say(f"    {name:<10} {count}")
    say(f"sync revision counters match for all {len(sqlite_revs)} accounts: {sqlite_revs}")
    return EXIT_NOTHING_TO_DO


def confirm() -> int:
    with engine.begin() as conn:
        if read_marker(conn) is None:
            say("nothing to confirm (no copy was made)")
            return EXIT_NOTHING_TO_DO
        updated = conn.execute(
            text("UPDATE ops.sqlite_import SET state = 'done', confirmed_at = :at WHERE state = 'pending'"),
            {"at": now_ms()},
        ).rowcount
    say("the copy is live: it will never be repeated" if updated else "already confirmed")
    return EXIT_NOTHING_TO_DO


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(prog="python -m app.sqlite_import", description=__doc__.split("\n\n")[0])
    parser.add_argument("command", choices=["status", "copy", "confirm"])
    parser.add_argument(
        "--sqlite",
        type=Path,
        default=Path(os.environ.get("HABITS_SQLITE_PATH", DEFAULT_SQLITE_PATH)),
        help=f"the SQLite file (default {DEFAULT_SQLITE_PATH})",
    )
    args = parser.parse_args(argv)
    try:
        if args.command == "status":
            needed, why = plan(args.sqlite)
            say(why)
            return EXIT_COPY_NEEDED if needed else EXIT_NOTHING_TO_DO
        if args.command == "copy":
            return copy(args.sqlite)
        return confirm()
    except ImportProblem as problem:
        say(f"STOPPED: {problem}. Nothing was copied; the SQLite file is unchanged.")
        return EXIT_FAILED


if __name__ == "__main__":
    sys.exit(main())
