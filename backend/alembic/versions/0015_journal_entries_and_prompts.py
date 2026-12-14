"""add journal_entries and journal_prompts tables

Additive Phase 1 journal tables with forced row-level security, minimal
column/table grants for ``habits_app`` and ``habits_housekeeping``, and
check constraints matching ``app/models.py``.

Revision ID: 0015
Revises: 0014
Create Date: 2026-12-03 15:30:00
"""

import sqlalchemy as sa
from alembic import op
from sqlalchemy.dialects import postgresql

revision = "0015"
down_revision = "0014"
branch_labels = None
depends_on = None

APP = "habits_app"
HOUSEKEEPING = "habits_housekeeping"
DAYS = "'2000-01-01' AND '2100-12-31'"
MOODS = ("great", "good", "okay", "low", "rough")


def upgrade() -> None:
    op.create_table(
        "journal_entries",
        sa.Column("id", sa.Uuid(as_uuid=False), nullable=False),
        sa.Column("user_id", sa.Integer(), nullable=False),
        sa.Column("day", sa.Date(), nullable=False),
        sa.Column("entry_at", sa.BigInteger(), nullable=False),
        sa.Column("body", sa.Text(), nullable=False, server_default=""),
        sa.Column("mood", sa.String(length=10), nullable=True),
        sa.Column("tags", postgresql.JSONB(astext_type=sa.Text()), nullable=False, server_default=sa.text("'[]'::jsonb")),
        sa.Column("habit_id", sa.Uuid(as_uuid=False), nullable=True),
        sa.Column("category_id", sa.Uuid(as_uuid=False), nullable=True),
        sa.Column("prompt_text", sa.String(length=300), nullable=False, server_default=""),
        sa.Column("source_label", sa.String(length=60), nullable=False, server_default=""),
        sa.Column("updated_at", sa.BigInteger(), nullable=False),
        sa.Column("rev", sa.BigInteger(), nullable=False),
        sa.Column("deleted", sa.Boolean(), nullable=False, server_default=sa.text("false")),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id"),
        sa.CheckConstraint(f"day BETWEEN {DAYS}", name="ck_journal_entries_day"),
        sa.CheckConstraint("deleted OR char_length(body) >= 1", name="ck_journal_entries_body"),
        sa.CheckConstraint(
            "mood IS NULL OR mood IN (" + ", ".join(f"'{m}'" for m in MOODS) + ")",
            name="ck_journal_entries_mood",
        ),
        sa.CheckConstraint(
            "jsonb_typeof(tags) = 'array' AND jsonb_array_length(tags) <= 10",
            name="ck_journal_entries_tags",
        ),
        sa.CheckConstraint(
            "NOT (habit_id IS NOT NULL AND category_id IS NOT NULL)",
            name="ck_journal_entries_single_link",
        ),
    )
    op.create_index("ix_journal_entries_user_rev", "journal_entries", ["user_id", "rev"])
    op.create_index("ix_journal_entries_user_day", "journal_entries", ["user_id", "day", "entry_at"])
    op.create_index(
        "ix_journal_entries_user_habit",
        "journal_entries",
        ["user_id", "habit_id"],
        postgresql_where=sa.text("habit_id IS NOT NULL"),
    )
    op.create_index(
        "ix_journal_entries_deleted_at",
        "journal_entries",
        ["updated_at"],
        postgresql_where=sa.text("deleted"),
    )

    op.create_table(
        "journal_prompts",
        sa.Column("id", sa.Uuid(as_uuid=False), nullable=False),
        sa.Column("user_id", sa.Integer(), nullable=False),
        sa.Column("text", sa.String(length=300, collation="C"), nullable=False),
        sa.Column("position", sa.BigInteger(), nullable=False, server_default=sa.text("0")),
        sa.Column("updated_at", sa.BigInteger(), nullable=False),
        sa.Column("rev", sa.BigInteger(), nullable=False),
        sa.Column("deleted", sa.Boolean(), nullable=False, server_default=sa.text("false")),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id"),
        sa.CheckConstraint("deleted OR char_length(text) >= 1", name="ck_journal_prompts_text"),
    )
    op.create_index("ix_journal_prompts_user_rev", "journal_prompts", ["user_id", "rev"])
    op.create_index(
        "ix_journal_prompts_deleted_at",
        "journal_prompts",
        ["updated_at"],
        postgresql_where=sa.text("deleted"),
    )

    for table in ("journal_entries", "journal_prompts"):
        op.execute(f"ALTER TABLE {table} ENABLE ROW LEVEL SECURITY")
        op.execute(f"ALTER TABLE {table} FORCE ROW LEVEL SECURITY")
        op.execute(
            f"CREATE POLICY app_own_rows ON {table} FOR ALL TO {APP}"
            " USING (user_id = habits_user_id()) WITH CHECK (user_id = habits_user_id())"
        )
        op.execute(
            f"CREATE POLICY housekeeping_deleted ON {table} FOR ALL TO {HOUSEKEEPING}"
            " USING (deleted) WITH CHECK (deleted)"
        )
        op.execute(f"GRANT SELECT, UPDATE, DELETE ON {table} TO {HOUSEKEEPING}")

    op.execute(f"GRANT SELECT, INSERT ON journal_entries TO {APP}")
    op.execute(
        "GRANT UPDATE (day, entry_at, body, mood, tags, habit_id, category_id,"
        f" prompt_text, source_label, updated_at, rev, deleted) ON journal_entries TO {APP}"
    )
    op.execute(f"GRANT SELECT, INSERT ON journal_prompts TO {APP}")
    op.execute(f"GRANT UPDATE (text, position, updated_at, rev, deleted) ON journal_prompts TO {APP}")


def downgrade() -> None:
    op.drop_table("journal_entries")
    op.drop_table("journal_prompts")
