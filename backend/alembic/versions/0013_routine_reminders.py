"""routine reminder days, sound and vibration

- ``categories.weekdays``: bitmask of days the routine rings (bit 0 = Monday ..
  bit 6 = Sunday; 127 = every day, 0 = no days / muted).
- ``categories.sound``: one of the five Habits Pen sounds (sunrise, chime,
  soft_bell, marimba, silent).
- ``categories.vibration``: one of the four Habits Pen vibration patterns
  (heartbeat, pulse, long_wave, rapid).

Existing routines get the owner's chosen defaults (every day, chime, pulse),
matching a newly created routine.

Safe for the previous version (backend/AGENTS.md, "expand now, contract
later"): all three columns have server defaults, so inserts from the previous
release keep working, and older phones omit all three columns in sync.

The API may update all three columns (its privileges on ``categories`` are per
column, migration 0006); housekeeping has table-level privileges.

Revision ID: 0013
Revises: 0012
Create Date: 2026-11-26 23:55:00
"""

import sqlalchemy as sa
from alembic import op

revision = "0013"
down_revision = "0012"
branch_labels = None
depends_on = None

# Copies of the app's constants as they were when this migration was written
# (a migration must not change when the app does).
APP = "habits_app"
SOUNDS = ("sunrise", "chime", "soft_bell", "marimba", "silent")
VIBRATIONS = ("heartbeat", "pulse", "long_wave", "rapid")


def upgrade() -> None:
    op.add_column(
        "categories",
        sa.Column("weekdays", sa.Integer(), nullable=False, server_default=sa.text("127")),
    )
    op.add_column(
        "categories",
        sa.Column("sound", sa.String(20), nullable=False, server_default="chime"),
    )
    op.add_column(
        "categories",
        sa.Column("vibration", sa.String(20), nullable=False, server_default="pulse"),
    )
    op.create_check_constraint(
        "ck_categories_weekdays",
        "categories",
        "weekdays BETWEEN 0 AND 127",
    )
    op.create_check_constraint(
        "ck_categories_sound",
        "categories",
        "sound IN (" + ", ".join(f"'{s}'" for s in SOUNDS) + ")",
    )
    op.create_check_constraint(
        "ck_categories_vibration",
        "categories",
        "vibration IN (" + ", ".join(f"'{v}'" for v in VIBRATIONS) + ")",
    )
    op.execute(f"GRANT UPDATE (weekdays, sound, vibration) ON categories TO {APP}")


def downgrade() -> None:
    op.drop_constraint("ck_categories_vibration", "categories", type_="check")
    op.drop_constraint("ck_categories_sound", "categories", type_="check")
    op.drop_constraint("ck_categories_weekdays", "categories", type_="check")
    op.drop_column("categories", "vibration")
    op.drop_column("categories", "sound")
    op.drop_column("categories", "weekdays")
