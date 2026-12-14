"""add journals table and journal_entries.journal_id

Additive Phase 1 multiple-journals table with forced row-level security,
minimal column/table grants for ``habits_app`` and ``habits_housekeeping``,
nullable ``journal_entries.journal_id``, and backfill of one main journal
("Journal", orange) per existing account.

Revision ID: 0017
Revises: 0016
Create Date: 2026-12-07 13:00:00
"""

import time

import sqlalchemy as sa
from alembic import op

revision = "0017"
down_revision = "0016"
branch_labels = None
depends_on = None

APP = "habits_app"
HOUSEKEEPING = "habits_housekeeping"
JOURNAL_COLORS = ("blue", "orange", "aqua", "yellow", "magenta", "green", "violet", "red", "gray")


def upgrade() -> None:
    op.create_table(
        "journals",
        sa.Column("id", sa.Uuid(as_uuid=False), nullable=False),
        sa.Column("user_id", sa.Integer(), nullable=False),
        sa.Column("name", sa.String(length=40, collation="C"), nullable=False),
        sa.Column("color", sa.String(length=20), nullable=False, server_default="orange"),
        sa.Column("is_main", sa.Boolean(), nullable=False, server_default=sa.text("false")),
        sa.Column("position", sa.BigInteger(), nullable=False, server_default=sa.text("0")),
        sa.Column("updated_at", sa.BigInteger(), nullable=False),
        sa.Column("rev", sa.BigInteger(), nullable=False),
        sa.Column("deleted", sa.Boolean(), nullable=False, server_default=sa.text("false")),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id"),
        sa.CheckConstraint("deleted OR char_length(name) >= 1", name="ck_journals_name"),
        sa.CheckConstraint(
            "color IN (" + ", ".join(f"'{c}'" for c in JOURNAL_COLORS) + ")",
            name="ck_journals_color",
        ),
    )
    op.create_index(
        "uq_journals_user_main",
        "journals",
        ["user_id"],
        unique=True,
        postgresql_where=sa.text("is_main AND NOT deleted"),
    )
    op.create_index("ix_journals_user_rev", "journals", ["user_id", "rev"])
    op.create_index(
        "ix_journals_deleted_at",
        "journals",
        ["updated_at"],
        postgresql_where=sa.text("deleted"),
    )

    op.add_column("journal_entries", sa.Column("journal_id", sa.Uuid(as_uuid=False), nullable=True))
    op.create_index(
        "ix_journal_entries_user_journal_day",
        "journal_entries",
        ["user_id", "journal_id", "day"],
    )

    # Backfill: create one main journal ("Journal", orange) for every existing
    # user and point all their live entries at it, advancing users.rev and
    # updated_at so synced phones pull both the new journal and linked entries.
    now = int(time.time() * 1000)
    op.execute(
        sa.text(
            """
            WITH missing AS (
                SELECT u.id AS user_id
                FROM users u
                WHERE NOT EXISTS (
                    SELECT 1 FROM journals j
                    WHERE j.user_id = u.id AND j.is_main AND NOT j.deleted
                )
            ),
            bump AS (
                UPDATE users u
                SET rev = u.rev + 1
                FROM missing m
                WHERE u.id = m.user_id
                RETURNING u.id AS user_id, u.rev AS rev
            )
            INSERT INTO journals (id, user_id, name, color, is_main, position, updated_at, rev, deleted)
            SELECT gen_random_uuid(), b.user_id, 'Journal', 'orange', true, 0, :now, b.rev, false
            FROM bump b
            """
        ).bindparams(now=now)
    )

    op.execute(
        sa.text(
            """
            WITH targets AS (
                SELECT
                    je.id,
                    je.user_id,
                    j.id AS main_id,
                    row_number() OVER (PARTITION BY je.user_id ORDER BY je.rev, je.id) AS seq
                FROM journal_entries je
                JOIN journals j ON j.user_id = je.user_id AND j.is_main AND NOT j.deleted
                WHERE NOT je.deleted AND je.journal_id IS NULL
            ),
            per_user AS (
                SELECT user_id, count(*)::bigint AS cnt
                FROM targets
                GROUP BY user_id
            ),
            bump AS (
                UPDATE users u
                SET rev = u.rev + p.cnt
                FROM per_user p
                WHERE u.id = p.user_id
                RETURNING u.id AS user_id, u.rev - p.cnt AS base_rev
            )
            UPDATE journal_entries je
            SET journal_id = t.main_id,
                updated_at = GREATEST(je.updated_at + 1, :now),
                rev = b.base_rev + t.seq
            FROM targets t
            JOIN bump b ON b.user_id = t.user_id
            WHERE je.id = t.id
            """
        ).bindparams(now=now)
    )

    op.execute("ALTER TABLE journals ENABLE ROW LEVEL SECURITY")
    op.execute("ALTER TABLE journals FORCE ROW LEVEL SECURITY")
    op.execute(
        f"CREATE POLICY app_own_rows ON journals FOR ALL TO {APP}"
        " USING (user_id = habits_user_id()) WITH CHECK (user_id = habits_user_id())"
    )
    op.execute(
        f"CREATE POLICY housekeeping_deleted ON journals FOR ALL TO {HOUSEKEEPING}"
        " USING (deleted) WITH CHECK (deleted)"
    )
    op.execute(f"GRANT SELECT, UPDATE, DELETE ON journals TO {HOUSEKEEPING}")
    op.execute(f"GRANT SELECT, INSERT ON journals TO {APP}")
    op.execute(f"GRANT UPDATE (name, color, position, updated_at, rev, deleted) ON journals TO {APP}")

    op.execute(f"GRANT UPDATE (journal_id) ON journal_entries TO {APP}")


def downgrade() -> None:
    op.execute(f"REVOKE UPDATE (journal_id) ON journal_entries FROM {APP}")
    op.drop_index("ix_journal_entries_user_journal_day", table_name="journal_entries")
    op.drop_column("journal_entries", "journal_id")
    op.drop_table("journals")
