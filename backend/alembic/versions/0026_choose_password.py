"""an address signed up more than once: its password is chosen at the emailed link

- ``users.choose_password``: true while an unconfirmed account's password was
  replaced by a later sign-up. Whoever opens the confirmation link then
  chooses the password there (routers/account.py). False for every other
  account. The API may set it on a sign-up and clear it on confirming.
- Unconfirmed accounts signed up again before this migration get it too: their
  creation time starts again with each sign-up, so a confirmation link older
  than the account shows it.

Additive: the previous release ignores the column on rollback.

Revision ID: 0026
Revises: 0025
Create Date: 2026-12-29 12:00:00
"""

import sqlalchemy as sa

from alembic import op

revision = "0026"
down_revision = "0025"
branch_labels = None
depends_on = None

# Local copy (migrations must not import app constants).
APP = "habits_app"


def upgrade() -> None:
    op.add_column(
        "users", sa.Column("choose_password", sa.Boolean(), nullable=False, server_default=sa.text("false"))
    )
    op.execute(f"GRANT INSERT (choose_password), UPDATE (choose_password) ON users TO {APP}")
    op.execute(
        "UPDATE users SET choose_password = true WHERE NOT email_verified AND EXISTS ("
        "SELECT 1 FROM email_links WHERE email_links.user_id = users.id AND email_links.purpose = 'verify'"
        " AND email_links.created_at < users.created_at)"
    )


def downgrade() -> None:
    op.execute(f"REVOKE INSERT (choose_password), UPDATE (choose_password) ON users FROM {APP}")
    op.drop_column("users", "choose_password")
