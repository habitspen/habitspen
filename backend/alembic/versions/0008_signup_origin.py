"""where a confirmation link was asked for

Adds ``email_links.requested_from``: for a confirmation link, a fingerprint
(SHA-256) of the internet address (or IPv6 /64) that asked for it, so "I
didn't sign up" can tell which address keeps making sign-ups for other
people's inboxes (app/email_guard.py). Empty for every other link and for
links made before. It goes with its link: the housekeeping job removes
confirmation links when they expire (24 hours).

The table's privileges are per table for the API (SELECT, INSERT) and per
column for the housekeeping job, which doesn't get the new one. The previous
version keeps working on the migrated database: it never names the column,
which stays empty.

Revision ID: 0008
Revises: 0007
Create Date: 2026-11-21 10:00:00
"""

import sqlalchemy as sa
from alembic import op

revision = "0008"
down_revision = "0007"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.add_column("email_links", sa.Column("requested_from", sa.String(64), nullable=True))


def downgrade() -> None:
    op.drop_column("email_links", "requested_from")
