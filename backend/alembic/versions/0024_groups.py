"""groups: named parts of the habit list, and habits.group_id

Expand-only:
- New table ``groups`` (id, user_id, name, position, updated_at, rev, deleted)
  with forced row-level security, the same policies as the other synced tables,
  and only the grants each role needs.
- ``habits.group_id``: nullable UUID, no foreign key (like ``category_id``): a
  habit filed under a group another device deleted reads as ungrouped.

The previous release never reads or writes either, so rolling back the app
while this migration stays is safe. Downgrade drops both.

Revision ID: 0024
Revises: 0023
Create Date: 2026-12-19 12:00:00
"""

import sqlalchemy as sa
from alembic import op

revision = "0024"
down_revision = "0023"
branch_labels = None
depends_on = None

APP = "habits_app"
HOUSEKEEPING = "habits_housekeeping"


def upgrade() -> None:
    op.create_table(
        "groups",
        sa.Column("id", sa.Uuid(as_uuid=False), nullable=False),
        sa.Column("user_id", sa.Integer(), nullable=False),
        sa.Column("name", sa.String(length=60, collation="C"), nullable=False),
        sa.Column("position", sa.BigInteger(), nullable=False, server_default=sa.text("0")),
        sa.Column("updated_at", sa.BigInteger(), nullable=False),
        sa.Column("rev", sa.BigInteger(), nullable=False),
        sa.Column("deleted", sa.Boolean(), nullable=False, server_default=sa.text("false")),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id"),
        sa.CheckConstraint("deleted OR char_length(name) >= 1", name="ck_groups_name"),
    )
    op.create_index("ix_groups_user_rev", "groups", ["user_id", "rev"])
    op.create_index(
        "ix_groups_deleted_at",
        "groups",
        ["updated_at"],
        postgresql_where=sa.text("deleted"),
    )

    op.execute("ALTER TABLE groups ENABLE ROW LEVEL SECURITY")
    op.execute("ALTER TABLE groups FORCE ROW LEVEL SECURITY")
    op.execute(
        f"CREATE POLICY app_own_rows ON groups FOR ALL TO {APP}"
        " USING (user_id = habits_user_id()) WITH CHECK (user_id = habits_user_id())"
    )
    op.execute(
        f"CREATE POLICY housekeeping_deleted ON groups FOR ALL TO {HOUSEKEEPING}"
        " USING (deleted) WITH CHECK (deleted)"
    )
    op.execute(f"GRANT SELECT, UPDATE, DELETE ON groups TO {HOUSEKEEPING}")
    op.execute(f"GRANT SELECT, INSERT ON groups TO {APP}")
    op.execute(f"GRANT UPDATE (name, position, updated_at, rev, deleted) ON groups TO {APP}")

    op.add_column("habits", sa.Column("group_id", sa.Uuid(as_uuid=False), nullable=True))
    op.execute(f"GRANT UPDATE (group_id) ON habits TO {APP}")


def downgrade() -> None:
    op.execute(f"REVOKE UPDATE (group_id) ON habits FROM {APP}")
    op.drop_column("habits", "group_id")
    op.drop_table("groups")
