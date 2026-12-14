"""rate limits: the counters shared by every API process

Adds the table rate_limits (app/limits.py). It is new and only the new version
uses it, so the previous version keeps working on the migrated database
(backend/AGENTS.md, "expand now, contract later").

UNLOGGED: the counters cost no WAL and never reach the backups. They survive
restarts; PostgreSQL empties the table after a crash, which only resets them.

Revision ID: 0003
Revises: 0002
Create Date: 2026-11-18 12:00:00
"""

import sqlalchemy as sa
from alembic import op

revision = "0003"
down_revision = "0002"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "rate_limits",
        sa.Column("key", sa.String(length=64), nullable=False),
        sa.Column("count", sa.Integer(), nullable=False),
        sa.Column("window_start", sa.BigInteger(), nullable=False),
        sa.Column("blocked_until", sa.BigInteger(), nullable=False),
        sa.Column("expires_at", sa.BigInteger(), nullable=False),
        sa.PrimaryKeyConstraint("key"),
        prefixes=["UNLOGGED"],
    )
    op.create_index("ix_rate_limits_expires_at", "rate_limits", ["expires_at"])


def downgrade() -> None:
    op.drop_index("ix_rate_limits_expires_at", table_name="rate_limits")
    op.drop_table("rate_limits")
