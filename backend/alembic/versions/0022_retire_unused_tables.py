"""retire unused tables: what the app stopped using when it became free and open source

Habits Pen has no paid tiers. This removes what nothing reads or writes any
more:

- the tables ``play_purchases`` and ``billing_secret``, and the lookup
  ``gate.play_purchase_account``;
- Recent activity rows of the kinds ``plan_changed`` and ``purchase``, and
  those two kinds themselves.

The previous release never touches any of these, so a rollback keeps working.
Three unused columns of ``users`` stay one more release, because the previous
release still reads them (alembic/env.py, RETIRED_COLUMNS); a later migration
drops them.

Revision ID: 0022
Revises: 0021
Create Date: 2026-12-16 12:00:00
"""

from alembic import op

revision = "0022"
down_revision = "0021"
branch_labels = None
depends_on = None

KINDS = (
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
    "import",
)
RETIRED_KINDS = ("plan_changed", "purchase")


def _activity_kinds(kinds: tuple[str, ...]) -> None:
    op.drop_constraint("ck_activity_kind", "activity", type_="check")
    op.create_check_constraint("ck_activity_kind", "activity", "kind IN (" + ", ".join(f"'{k}'" for k in kinds) + ")")


def upgrade() -> None:
    op.execute("DELETE FROM activity WHERE kind IN (" + ", ".join(f"'{k}'" for k in RETIRED_KINDS) + ")")
    _activity_kinds(KINDS)
    op.execute("DROP FUNCTION IF EXISTS gate.play_purchase_account(text)")
    op.execute("DROP TABLE IF EXISTS play_purchases")
    op.execute("DROP TABLE IF EXISTS billing_secret")


def downgrade() -> None:
    # The kinds come back; the tables don't: no release since 4.0.0 uses them,
    # and migration 0019's downgrade drops them only if they are there.
    _activity_kinds((*KINDS, *RETIRED_KINDS))
