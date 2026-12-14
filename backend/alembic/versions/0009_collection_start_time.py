"""a collection's start time

Adds ``categories.start_time``: when a collection (the apps' word for a
category) starts in the day, "HH:MM" in the device's local time, or none.
Today's timeline in both apps puts collections in that order and marks the
one under way as "Now" (the owner's choice, 24 November 2026).

Safe for the previous version (backend/AGENTS.md, "expand now, contract
later"): a nullable column it never names, so its writes leave it empty
on new rows and untouched on existing ones. Phones before 1.6.0 don't send
it either; the store keeps the server's value for a field left out.

The check constraint repeats app/schemas.py's rule (``ClockTime``). The API
may change the column (its privileges on ``categories`` are per column,
migration 0006); the housekeeping job's are per table, so it can already
blank it on deletion markers.

Revision ID: 0009
Revises: 0008
Create Date: 2026-11-24 12:00:00
"""

import sqlalchemy as sa
from alembic import op

revision = "0009"
down_revision = "0008"
branch_labels = None
depends_on = None

# A copy of app/db_roles.py's name (a migration must not change when the app does).
APP = "habits_app"


def upgrade() -> None:
    op.add_column("categories", sa.Column("start_time", sa.String(5), nullable=True))
    op.create_check_constraint(
        "ck_categories_start_time",
        "categories",
        "start_time IS NULL OR start_time ~ '^([01][0-9]|2[0-3]):[0-5][0-9]$'",
    )
    op.execute(f"GRANT UPDATE (start_time) ON categories TO {APP}")


def downgrade() -> None:
    op.execute(f"REVOKE UPDATE (start_time) ON categories FROM {APP}")
    op.drop_constraint("ck_categories_start_time", "categories", type_="check")
    op.drop_column("categories", "start_time")
