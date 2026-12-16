"""more habit and routine icons: 24 to 81 habit icons, 4 to 20 routine icons

- ``habits.icon``: widens ``ck_habits_icon`` to the 81 icons in
  ``shared/habit-icons.json`` (the 24 before plus 57 new), keeping '' allowed.
- ``categories.icon``: widens ``ck_categories_icon`` to its 20 routine icons.

Additive: the previous release keeps working on rollback (its API only sends
the older names). Older apps draw an automatic icon for a name they don't
know. Downgrade turns the new names back into '' (automatic) first.

Revision ID: 0023
Revises: 0022
Create Date: 2026-12-16 18:00:00
"""

from alembic import op

revision = "0023"
down_revision = "0022"
branch_labels = None
depends_on = None

# Local copies (migrations must not import app constants).
OLD_HABIT_ICONS = (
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
NEW_HABIT_ICONS = OLD_HABIT_ICONS + (
    "alarm",
    "tooth",
    "eye",
    "scale",
    "bath",
    "bike",
    "swim",
    "stretch",
    "ball",
    "hike",
    "timer",
    "smile",
    "journal",
    "target",
    "hourglass",
    "star",
    "fruit",
    "veggies",
    "salad",
    "drink",
    "cooking",
    "briefcase",
    "lightbulb",
    "code",
    "checklist",
    "calendar",
    "mail",
    "house",
    "laundry",
    "dishes",
    "plant",
    "trash",
    "groceries",
    "savings",
    "card",
    "budget",
    "investing",
    "shopping",
    "friends",
    "chat",
    "gift",
    "pet",
    "headphones",
    "mic",
    "camera",
    "art",
    "games",
    "movies",
    "sunrise",
    "tree",
    "globe",
    "car",
    "ban",
    "smoking",
    "alcohol",
    "sweets",
    "tv",
)
OLD_ROUTINE_ICONS = (
    "sunrise",
    "sun",
    "moon",
    "clock",
)
NEW_ROUTINE_ICONS = OLD_ROUTINE_ICONS + (
    "coffee",
    "utensils",
    "briefcase",
    "book",
    "dumbbell",
    "run",
    "calm",
    "prayer",
    "house",
    "broom",
    "friends",
    "car",
    "pill",
    "bed",
    "leaf",
    "heart",
)


def _check(table: str, name: str, icons: tuple[str, ...]) -> None:
    op.drop_constraint(name, table, type_="check")
    op.create_check_constraint(name, table, "icon = '' OR icon IN (" + ", ".join(f"'{i}'" for i in icons) + ")")


def upgrade() -> None:
    _check("habits", "ck_habits_icon", NEW_HABIT_ICONS)
    _check("categories", "ck_categories_icon", NEW_ROUTINE_ICONS)


def downgrade() -> None:
    for table, icons in (("habits", OLD_HABIT_ICONS), ("categories", OLD_ROUTINE_ICONS)):
        listed = ", ".join(f"'{i}'" for i in icons)
        op.execute(f"UPDATE {table} SET icon = '' WHERE icon <> '' AND icon NOT IN ({listed})")
    _check("categories", "ck_categories_icon", OLD_ROUTINE_ICONS)
    _check("habits", "ck_habits_icon", OLD_HABIT_ICONS)
