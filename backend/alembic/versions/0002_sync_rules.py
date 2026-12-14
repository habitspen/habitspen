"""sync rules: CHECK constraints and the database identity

Two additions, both safe for the previous version (backend/AGENTS.md, "expand
now, contract later"):

- CHECK constraints repeating the basic rules of app/schemas.py (values 0-100,
  importance 1-3, the three kinds, days 2000-2100, ...). Positions get none:
  the one-time SQLite copy, which runs after this migration, must take the old
  ones as they are. The previous version already refuses all of this except
  through abuse, so its normal writes keep working. Each constraint is added NOT VALID, which
  applies it to every new or changed row at once without failing on old ones,
  then validated against the existing rows. If an old row breaks one, that
  constraint stays NOT VALID (a warning in the deploy log) instead of stopping
  the deploy; the API's own checks still hold for every write.
- database_identity: one row whose id changes when the database is restored
  from a backup (deploy/postgres/habits-backup.sh). Sync replies carry it so
  phones notice the restore.

Revision ID: 0002
Revises: 0001
Create Date: 2026-11-17 18:00:00
"""

import sqlalchemy as sa
from alembic import op

revision = "0002"
down_revision = "0001"
branch_labels = None
depends_on = None

DAYS = "'2000-01-01' AND '2100-12-31'"
CONSTRAINTS = [
    ("categories", "ck_categories_name", "char_length(name) >= 1"),
    ("habits", "ck_habits_kind", "kind IN ('check', 'percent', 'avoid')"),
    ("habits", "ck_habits_weight", "weight BETWEEN 1 AND 3"),
    ("habits", "ck_habits_name", "char_length(name) >= 1"),
    ("habits", "ck_habits_start_date", f"start_date BETWEEN {DAYS}"),
    ("habits", "ck_habits_archived_on", f"archived_on IS NULL OR archived_on BETWEEN {DAYS}"),
    (
        "habits",
        "ck_habits_reminder_time",
        "reminder_time IS NULL OR reminder_time ~ '^([01][0-9]|2[0-3]):[0-5][0-9]$'",
    ),
    (
        "habits",
        "ck_habits_schedule",
        "jsonb_typeof(schedule) = 'array' AND jsonb_array_length(schedule) BETWEEN 1 AND 60",
    ),
    ("entries", "ck_entries_value", "value BETWEEN 0 AND 100"),
    ("entries", "ck_entries_day", f"day BETWEEN {DAYS}"),
    ("day_notes", "ck_day_notes_day", f"day BETWEEN {DAYS}"),
]


def upgrade() -> None:
    for table, name, condition in CONSTRAINTS:
        op.execute(f"ALTER TABLE {table} ADD CONSTRAINT {name} CHECK ({condition}) NOT VALID")
        # A DO block undoes only itself when the check fails, so the migration goes on.
        op.execute(
            f"""
            DO $$
            BEGIN
                ALTER TABLE {table} VALIDATE CONSTRAINT {name};
            EXCEPTION WHEN check_violation THEN
                RAISE WARNING 'Existing rows of {table} break {name}; it applies to new and changed rows only.';
            END $$;
            """
        )

    op.create_table(
        "database_identity",
        sa.Column("id", sa.Uuid(as_uuid=False), nullable=False),
        sa.Column("after_restore", sa.String(length=10), server_default="resend", nullable=False),
        sa.CheckConstraint("after_restore IN ('resend', 'discard')", name="ck_database_identity_after_restore"),
        sa.PrimaryKeyConstraint("id"),
    )
    op.execute("INSERT INTO database_identity (id) VALUES (gen_random_uuid())")


def downgrade() -> None:
    op.drop_table("database_identity")
    for table, name, _ in reversed(CONSTRAINTS):
        op.drop_constraint(name, table, type_="check")
