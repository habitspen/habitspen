"""accounts: sign-up, emailed links, deleted accounts' devices

- users.email_verified: false from sign-up until the address is confirmed.
  Every existing account gets true (the server default), and so does any
  account the previous version's command line creates after a rollback.
- email_links: the links sent by email, stored only as hashes.
- deleted_account_sessions: hashes of the device tokens of deleted accounts,
  so their phones learn the account is gone and remove their copy.

Everything is new and only the new version uses it, so the previous version
keeps working on the migrated database (backend/AGENTS.md, "expand now,
contract later").

Revision ID: 0004
Revises: 0003
Create Date: 2026-11-18 18:00:00
"""

import sqlalchemy as sa
from alembic import op

revision = "0004"
down_revision = "0003"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.add_column(
        "users",
        sa.Column("email_verified", sa.Boolean(), server_default=sa.text("true"), nullable=False),
    )
    op.create_table(
        "email_links",
        sa.Column("token_hash", sa.String(length=64), nullable=False),
        sa.Column("user_id", sa.Integer(), nullable=False),
        sa.Column("purpose", sa.String(length=20), nullable=False),
        sa.Column("new_email", sa.String(length=254), nullable=True),
        sa.Column("created_at", sa.BigInteger(), nullable=False),
        sa.Column("expires_at", sa.BigInteger(), nullable=False),
        sa.Column("used_at", sa.BigInteger(), nullable=True),
        sa.CheckConstraint(
            "purpose IN ('verify', 'reset', 'email_change', 'delete')", name="ck_email_links_purpose"
        ),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("token_hash"),
    )
    op.create_index("ix_email_links_user_id", "email_links", ["user_id"])
    op.create_table(
        "deleted_account_sessions",
        sa.Column("token_hash", sa.String(length=64), nullable=False),
        sa.Column("deleted_at", sa.BigInteger(), nullable=False),
        sa.PrimaryKeyConstraint("token_hash"),
    )
    op.create_index("ix_deleted_account_sessions_deleted_at", "deleted_account_sessions", ["deleted_at"])


def downgrade() -> None:
    op.drop_index("ix_deleted_account_sessions_deleted_at", table_name="deleted_account_sessions")
    op.drop_table("deleted_account_sessions")
    op.drop_index("ix_email_links_user_id", table_name="email_links")
    op.drop_table("email_links")
    op.drop_column("users", "email_verified")
