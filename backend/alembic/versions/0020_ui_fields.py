"""UI rebuild fields: routine end_time & icon, journal entry title

Expand-only additive migration:
- ``categories.end_time``: nullable String(5) ("HH:MM"), may be earlier than
  ``start_time`` for overnight routines.
- ``categories.icon``: String(20), default "" (auto-pick from start_time on clients),
  or one of ("sunrise", "sun", "moon", "clock").
- ``journal_entries.title``: String(120), default "".

Grants UPDATE on the new columns to ``habits_app`` (``habits_housekeeping``
already holds table-level privileges from migrations 0006 and 0015). Forced
RLS remains intact. Safe to roll back while previous release runs.

Revision ID: 0020
Revises: 0019
Create Date: 2026-12-11 11:45:00
"""

import sqlalchemy as sa
from alembic import op

revision = "0020"
down_revision = "0019"
branch_labels = None
depends_on = None

# Local copies of constants (migrations must not import app constants).
APP = "habits_app"
ROUTINE_ICONS = ("sunrise", "sun", "moon", "clock")


def upgrade() -> None:
    op.add_column("categories", sa.Column("end_time", sa.String(length=5), nullable=True))
    op.add_column("categories", sa.Column("icon", sa.String(length=20), nullable=False, server_default=""))
    op.create_check_constraint(
        "ck_categories_end_time",
        "categories",
        "end_time IS NULL OR end_time ~ '^([01][0-9]|2[0-3]):[0-5][0-9]$'",
    )
    op.create_check_constraint(
        "ck_categories_icon",
        "categories",
        "icon = '' OR icon IN (" + ", ".join(f"'{i}'" for i in ROUTINE_ICONS) + ")",
    )
    op.add_column("journal_entries", sa.Column("title", sa.String(length=120), nullable=False, server_default=""))

    op.execute(f"GRANT UPDATE (end_time, icon) ON categories TO {APP}")
    op.execute(f"GRANT UPDATE (title) ON journal_entries TO {APP}")


def downgrade() -> None:
    op.execute(f"REVOKE UPDATE (title) ON journal_entries FROM {APP}")
    op.drop_column("journal_entries", "title")
    op.execute(f"REVOKE UPDATE (end_time, icon) ON categories FROM {APP}")
    op.drop_constraint("ck_categories_icon", "categories", type_="check")
    op.drop_constraint("ck_categories_end_time", "categories", type_="check")
    op.drop_column("categories", "icon")
    op.drop_column("categories", "end_time")
