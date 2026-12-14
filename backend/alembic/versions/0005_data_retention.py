"""data retention: blank deletion markers, purge them later

- users.purged_rev: the newest revision of the account's deletion markers that
  the housekeeping job removed (0 = none). Sync compares a device's cursor
  with it (routers/sync.py).
- housekeeping: one row, the job's last run (app/housekeeping.py).
- The name checks on habits and categories allow a blank name on a deleted
  row: deletion markers keep no text.
- Partial indexes on updated_at WHERE deleted, for finding old markers.
- Blanks the content of every row already marked deleted, and deletes the log
  of every deleted habit, each such row with a new revision so phones replace
  their copies too.

The previous version keeps working on the migrated database (backend/AGENTS.md,
"expand now, contract later"): it doesn't know the new column and table, the
looser checks accept everything it writes, and it reads blank deletion markers
like any other (replies are lenient). Deletions it makes after this migration
still keep their text; the housekeeping job blanks those.

Revision ID: 0005
Revises: 0004
Create Date: 2026-11-19 12:00:00
"""

import sqlalchemy as sa
from alembic import op
from sqlalchemy.dialects import postgresql

revision = "0005"
down_revision = "0004"
branch_labels = None
depends_on = None

# A copy of app/housekeeping.py's statements as they were when this was
# written (a migration must not change when the app does).
BLANK = {
    "categories": (
        "id",
        "x.deleted AND (x.name <> '' OR x.color <> 'gray' OR x.position <> 0)",
        "name = '', color = 'gray', position = 0",
    ),
    "habits": (
        "id",
        "x.deleted AND (x.name <> '' OR x.description <> '' OR x.category_id IS NOT NULL OR x.weight <> 2"
        " OR x.reminder_time IS NOT NULL OR x.color <> 'blue' OR x.position <> 0 OR x.archived_on IS NOT NULL"
        " OR x.schedule <> jsonb_build_array(jsonb_build_object('start', x.start_date::text, 'weekdays', 127)))",
        "name = '', description = '', category_id = NULL, weight = 2, reminder_time = NULL, color = 'blue',"
        " position = 0, archived_on = NULL,"
        " schedule = jsonb_build_array(jsonb_build_object('start', x.start_date::text, 'weekdays', 127))",
    ),
    "entries": (
        "habit_id, day",
        "(x.deleted AND (x.note <> '' OR x.value <> 0))"
        " OR (NOT x.deleted AND EXISTS (SELECT 1 FROM habits h WHERE h.id = x.habit_id AND h.deleted))",
        "note = '', value = 0, deleted = true,"
        " updated_at = CASE WHEN x.deleted THEN x.updated_at"
        " ELSE GREATEST(x.updated_at + 1, (extract(epoch FROM clock_timestamp()) * 1000)::bigint) END",
    ),
    "day_notes": ("day", "x.deleted AND x.note <> ''", "note = ''"),
}


def _statement(table: str) -> str:
    key, which, becomes = BLANK[table]
    keys = [k.strip() for k in key.split(",")]
    return (
        f"WITH t AS (SELECT {key}, row_number() OVER (ORDER BY x.rev) AS n FROM {table} x"
        f"  WHERE x.user_id = :u AND ({which})),"
        " bump AS (UPDATE users SET rev = rev + (SELECT count(*) FROM t)"
        "  WHERE id = :u AND EXISTS (SELECT 1 FROM t) RETURNING rev - (SELECT count(*) FROM t) AS base)"
        f" UPDATE {table} x SET {becomes}, rev = bump.base + t.n FROM t, bump"
        f" WHERE ({', '.join('x.' + k for k in keys)}) = ({', '.join('t.' + k for k in keys)}) AND x.user_id = :u"
    )


def upgrade() -> None:
    op.add_column("users", sa.Column("purged_rev", sa.BigInteger(), server_default=sa.text("0"), nullable=False))
    op.create_table(
        "housekeeping",
        sa.Column("id", sa.Integer(), nullable=False),
        sa.Column("last_started_at", sa.BigInteger(), nullable=True),
        sa.Column("last_finished_at", sa.BigInteger(), nullable=True),
        sa.Column("removed", postgresql.JSONB(astext_type=sa.Text()), nullable=True),
        sa.CheckConstraint("id = 1", name="ck_housekeeping_one_row"),
        sa.PrimaryKeyConstraint("id"),
    )
    op.execute("INSERT INTO housekeeping (id) VALUES (1)")

    for table in ("habits", "categories"):
        op.drop_constraint(f"ck_{table}_name", table, type_="check")
        op.create_check_constraint(f"ck_{table}_name", table, "deleted OR char_length(name) >= 1")
    for table in ("categories", "habits", "entries", "day_notes"):
        op.create_index(f"ix_{table}_deleted_at", table, ["updated_at"], postgresql_where=sa.text("deleted"))

    # One account at a time, holding its lock (services/store.py): the
    # previous version keeps serving while this runs, and revisions must
    # commit in order.
    connection = op.get_bind()
    found = " UNION ".join(f"SELECT x.user_id FROM {table} x WHERE {which}" for table, (_, which, _) in BLANK.items())
    for (user_id,) in connection.execute(sa.text(f"SELECT DISTINCT user_id FROM ({found}) a ORDER BY 1")).all():
        connection.execute(sa.text("SELECT rev FROM users WHERE id = :u FOR NO KEY UPDATE"), {"u": user_id})
        for table in BLANK:
            connection.execute(sa.text(_statement(table)), {"u": user_id})


def downgrade() -> None:
    # Blanked content is gone for good; the checks come back with a stand-in name.
    for table in ("categories", "habits", "entries", "day_notes"):
        op.drop_index(f"ix_{table}_deleted_at", table_name=table)
    for table in ("habits", "categories"):
        op.execute(f"UPDATE {table} SET name = '-' WHERE name = ''")
        op.drop_constraint(f"ck_{table}_name", table, type_="check")
        op.create_check_constraint(f"ck_{table}_name", table, "char_length(name) >= 1")
    op.drop_table("housekeeping")
    op.drop_column("users", "purged_rev")
