"""a habit may be in every routine an account can have: 128 instead of 100

``habits.category_ids``: ``ck_habits_category_ids`` allowed 100 routines on one
habit, while an account may have 128 (app/config.py ``max_categories``) and the
API's rules let a habit be in all of them. The database now allows as many.

Additive: the previous release keeps working on rollback (its rules allow 128
too). Downgrade keeps the first 100 routines of a habit that is in more.

Revision ID: 0027
Revises: 0026
Create Date: 2026-12-30 12:00:00
"""

from alembic import op

revision = "0027"
down_revision = "0026"
branch_labels = None
depends_on = None


def _allow(routines: int) -> None:
    op.drop_constraint("ck_habits_category_ids", "habits", type_="check")
    op.create_check_constraint(
        "ck_habits_category_ids",
        "habits",
        f"jsonb_typeof(category_ids) = 'array' AND jsonb_array_length(category_ids) <= {routines}",
    )


def upgrade() -> None:
    _allow(128)


def downgrade() -> None:
    op.execute(
        "UPDATE habits SET category_ids = (SELECT jsonb_agg(id ORDER BY n)"
        " FROM jsonb_array_elements(category_ids) WITH ORDINALITY AS routine(id, n) WHERE n <= 100)"
        " WHERE jsonb_array_length(category_ids) > 100"
    )
    _allow(100)
