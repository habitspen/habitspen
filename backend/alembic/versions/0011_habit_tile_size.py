"""habit tile size on Today

Adds ``habits.tile_size``: "compact" (half width) or "wide" (full width) for
the Habits Pen Today grid (the owner's choice, 25 November 2026).

Safe for the previous version (backend/AGENTS.md, "expand now, contract
later"): has a server default of ``'compact'`` so older inserts keep working,
and older phone apps omit it during sync so the store preserves the server's
value.

The API may change the column (its privileges on ``habits`` are per column,
migration 0006); the housekeeping job's are per table, so it can already
reset it on deletion markers.

Revision ID: 0011
Revises: 0010
Create Date: 2026-11-25 16:00:00
"""

import sqlalchemy as sa
from alembic import op

revision = "0011"
down_revision = "0010"
branch_labels = None
depends_on = None

# A copy of app/db_roles.py's name (a migration must not change when the app does).
APP = "habits_app"


def upgrade() -> None:
    op.add_column(
        "habits",
        sa.Column("tile_size", sa.String(10), nullable=False, server_default="compact"),
    )
    op.create_check_constraint(
        "ck_habits_tile_size",
        "habits",
        "tile_size IN ('compact', 'wide')",
    )
    op.execute(f"GRANT UPDATE (tile_size) ON habits TO {APP}")


def downgrade() -> None:
    op.execute(f"REVOKE UPDATE (tile_size) ON habits FROM {APP}")
    op.drop_constraint("ck_habits_tile_size", "habits", type_="check")
    op.drop_column("habits", "tile_size")
