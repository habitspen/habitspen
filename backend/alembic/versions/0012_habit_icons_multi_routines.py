"""habit icons, multi-routine membership, and one-time grey -> orange recolour

- ``habits.icon``: one of the 14 Habits Pen icons, or '' for automatic choice.
- ``habits.category_ids``: JSONB array of routine (category) UUIDs a habit
  belongs to. ``habits.category_id`` stays synced to the first element so older
  phone apps (up to 1.8.0) still file every habit under one routine.
- Backfills ``category_ids`` from ``category_id`` for existing live habits.
- Recolours live routines stored as ``'gray'`` (made before colours could be
  picked) to ``'orange'`` once, under each account's lock with new sync
  revisions and timestamps so every device receives the change. Deletion
  markers stay ``'gray'``.

Safe for the previous version (backend/AGENTS.md, "expand now, contract
later"): both new columns have server defaults ('' and '[]'::jsonb), so inserts
from the previous release keep working, and older phones omit both columns in
sync.

The API may update both columns (its privileges on ``habits`` are per column,
migration 0006); housekeeping has table-level privileges.

Revision ID: 0012
Revises: 0011
Create Date: 2026-11-26 16:00:00
"""

import sqlalchemy as sa
from alembic import op
from sqlalchemy.dialects import postgresql

revision = "0012"
down_revision = "0011"
branch_labels = None
depends_on = None

# Copies of the app's constants as they were when this migration was written
# (a migration must not change when the app does).
APP = "habits_app"
ICONS = (
    "run",
    "water",
    "calm",
    "book",
    "shield",
    "phone",
    "moon",
    "pencil",
    "heart",
    "sun",
    "coffee",
    "music",
    "leaf",
    "bed",
)


def upgrade() -> None:
    op.add_column(
        "habits",
        sa.Column("icon", sa.String(20), nullable=False, server_default=""),
    )
    op.add_column(
        "habits",
        sa.Column(
            "category_ids",
            postgresql.JSONB(astext_type=sa.Text()),
            nullable=False,
            server_default=sa.text("'[]'::jsonb"),
        ),
    )
    op.create_check_constraint(
        "ck_habits_icon",
        "habits",
        "icon = '' OR icon IN (" + ", ".join(f"'{i}'" for i in ICONS) + ")",
    )
    op.create_check_constraint(
        "ck_habits_category_ids",
        "habits",
        "jsonb_typeof(category_ids) = 'array' AND jsonb_array_length(category_ids) <= 100",
    )
    op.execute(f"GRANT UPDATE (icon, category_ids) ON habits TO {APP}")

    # Copy each existing live habit's single routine into category_ids.
    op.execute(
        "UPDATE habits SET category_ids = jsonb_build_array(category_id::text)"
        " WHERE NOT deleted AND category_id IS NOT NULL AND category_ids = '[]'::jsonb"
    )

    # One-time recolour of live 'gray' routines -> 'orange' (the owner's choice,
    # 26 November 2026). Done one account at a time under the account's lock so
    # revisions stay strictly ordered and every syncing device picks it up.
    connection = op.get_bind()
    for (user_id,) in connection.execute(
        sa.text("SELECT DISTINCT user_id FROM categories WHERE NOT deleted AND color = 'gray' ORDER BY 1")
    ).all():
        connection.execute(sa.text("SELECT rev FROM users WHERE id = :u FOR NO KEY UPDATE"), {"u": user_id})
        connection.execute(
            sa.text(
                "WITH t AS ("
                "  SELECT id, row_number() OVER (ORDER BY rev, id) AS n FROM categories"
                "  WHERE user_id = :u AND NOT deleted AND color = 'gray'"
                "), bump AS ("
                "  UPDATE users SET rev = rev + (SELECT count(*) FROM t)"
                "  WHERE id = :u AND EXISTS (SELECT 1 FROM t)"
                "  RETURNING rev - (SELECT count(*) FROM t) AS base"
                ") UPDATE categories c SET color = 'orange',"
                "  updated_at = GREATEST(c.updated_at + 1, (extract(epoch FROM clock_timestamp()) * 1000)::bigint),"
                "  rev = bump.base + t.n"
                " FROM t, bump WHERE c.id = t.id AND c.user_id = :u"
            ),
            {"u": user_id},
        )


def downgrade() -> None:
    # The one-time gray -> orange recolour cannot distinguish previously-gray
    # routines from already-orange ones, so it stays as-is on downgrade.
    op.execute(f"REVOKE UPDATE (icon, category_ids) ON habits FROM {APP}")
    op.drop_constraint("ck_habits_category_ids", "habits", type_="check")
    op.drop_constraint("ck_habits_icon", "habits", type_="check")
    op.drop_column("habits", "category_ids")
    op.drop_column("habits", "icon")
