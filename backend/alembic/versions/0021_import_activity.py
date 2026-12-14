"""Add 'import' to activity.ck_activity_kind

Revision ID: 0021
Revises: 0020
Create Date: 2026-12-13 10:00:00
"""

from alembic import op

revision = "0021"
down_revision = "0020"
branch_labels = None
depends_on = None

OLD_KINDS = (
    "sign_in",
    "sign_in_failed",
    "password_changed",
    "reset_requested",
    "email_change_requested",
    "email_changed",
    "signed_out",
    "signed_out_others",
    "signed_out_everywhere",
    "export",
    "deletion_requested",
    "mcp_connected",
    "mcp_key_created",
    "mcp_permissions_changed",
    "mcp_revoked",
    "plan_changed",
    "purchase",
)

NEW_KINDS = (*OLD_KINDS, "import")


def upgrade() -> None:
    op.drop_constraint("ck_activity_kind", "activity", type_="check")
    op.create_check_constraint(
        "ck_activity_kind",
        "activity",
        "kind IN (" + ", ".join(f"'{k}'" for k in NEW_KINDS) + ")",
    )


def downgrade() -> None:
    op.drop_constraint("ck_activity_kind", "activity", type_="check")
    op.create_check_constraint(
        "ck_activity_kind",
        "activity",
        "kind IN (" + ", ".join(f"'{k}'" for k in OLD_KINDS) + ")",
    )
