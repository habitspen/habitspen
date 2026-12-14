"""expand habit icons to 24 and add 'none' routine vibration

- ``habits.icon``: expands ``ck_habits_icon`` from 14 to 24 Habits Pen icons
  (adding dumbbell, utensils, prayer, laptop, wallet, pill, broom, walk,
  graduation, flame), keeping '' allowed.
- ``categories.vibration``: expands ``ck_categories_vibration`` to include
  ``'none'``.

Strictly additive for older clients (1.7.0+); no columns, grants, or RLS
policies are altered.

Revision ID: 0014
Revises: 0013
Create Date: 2026-12-01 15:30:00
"""

from alembic import op

revision = "0014"
down_revision = "0013"
branch_labels = None
depends_on = None

OLD_ICONS = (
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
NEW_ICONS = (
    *OLD_ICONS,
    "dumbbell",
    "utensils",
    "prayer",
    "laptop",
    "wallet",
    "pill",
    "broom",
    "walk",
    "graduation",
    "flame",
)

OLD_VIBRATIONS = ("heartbeat", "pulse", "long_wave", "rapid")
NEW_VIBRATIONS = ("none", "heartbeat", "pulse", "long_wave", "rapid")


def upgrade() -> None:
    op.drop_constraint("ck_habits_icon", "habits", type_="check")
    op.create_check_constraint(
        "ck_habits_icon",
        "habits",
        "icon = '' OR icon IN (" + ", ".join(f"'{i}'" for i in NEW_ICONS) + ")",
    )
    op.drop_constraint("ck_categories_vibration", "categories", type_="check")
    op.create_check_constraint(
        "ck_categories_vibration",
        "categories",
        "vibration IN (" + ", ".join(f"'{v}'" for v in NEW_VIBRATIONS) + ")",
    )


def downgrade() -> None:
    old_icons_sql = ", ".join(f"'{i}'" for i in OLD_ICONS)
    op.execute(f"UPDATE habits SET icon = '' WHERE icon <> '' AND icon NOT IN ({old_icons_sql})")
    op.execute("UPDATE categories SET vibration = 'pulse' WHERE vibration = 'none'")

    op.drop_constraint("ck_categories_vibration", "categories", type_="check")
    op.create_check_constraint(
        "ck_categories_vibration",
        "categories",
        "vibration IN (" + ", ".join(f"'{v}'" for v in OLD_VIBRATIONS) + ")",
    )
    op.drop_constraint("ck_habits_icon", "habits", type_="check")
    op.create_check_constraint(
        "ck_habits_icon",
        "habits",
        "icon = '' OR icon IN (" + ", ".join(f"'{i}'" for i in OLD_ICONS) + ")",
    )
