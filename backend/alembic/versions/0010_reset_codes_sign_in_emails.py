"""password reset codes, and the switch for new sign-in emails

The owner's choices of 24 November 2026:

- "Forgot password?" emails a 6-digit code instead of a link. A code is an
  ``email_links`` row of the new purpose ``reset_code`` (routers/account.py).
- The "New sign-in" security email is sent only when the account switched it
  on in Settings: ``users.sign_in_emails``, false for every account, old and
  new, until then.

Safe for the previous version (backend/AGENTS.md, "expand now, contract
later"): it never writes the new purpose, never names the new column (which
has a server default, so its inserts still work), and it finds links by the
hash of a link's secret, which a code's row never matches.

The API may change the new column (its privileges on ``users`` are per
column, migration 0006). The housekeeping job reads no new column: it
removes used and expired links whatever their purpose.

Revision ID: 0010
Revises: 0009
Create Date: 2026-11-24 18:00:00
"""

import sqlalchemy as sa
from alembic import op

revision = "0010"
down_revision = "0009"
branch_labels = None
depends_on = None

# A copy of app/db_roles.py's name (a migration must not change when the app does).
APP = "habits_app"

PURPOSES = "'verify', 'reset', 'email_change', 'delete', 'not_me'"


def upgrade() -> None:
    op.execute("ALTER TABLE email_links DROP CONSTRAINT ck_email_links_purpose")
    op.execute(
        "ALTER TABLE email_links ADD CONSTRAINT ck_email_links_purpose"
        f" CHECK (purpose IN ({PURPOSES}, 'reset_code'))"
    )
    op.add_column(
        "users", sa.Column("sign_in_emails", sa.Boolean(), nullable=False, server_default=sa.text("false"))
    )
    op.execute(f"GRANT UPDATE (sign_in_emails) ON users TO {APP}")


def downgrade() -> None:
    op.execute(f"REVOKE UPDATE (sign_in_emails) ON users FROM {APP}")
    op.drop_column("users", "sign_in_emails")
    op.execute("DELETE FROM email_links WHERE purpose = 'reset_code'")
    op.execute("ALTER TABLE email_links DROP CONSTRAINT ck_email_links_purpose")
    op.execute(f"ALTER TABLE email_links ADD CONSTRAINT ck_email_links_purpose CHECK (purpose IN ({PURPOSES}))")
