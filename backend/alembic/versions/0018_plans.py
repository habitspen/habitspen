"""plans: Pro granted by hand, the housekeeping's device trim, journal repair

Additive (expand-only), for the plans & limits engine (app/plans.py,
docs/plans/pricing-and-guest/DECISIONS.md T1, T4, T5):

- ``users.pro_lifetime``, ``users.pro_granted_until`` (ms) and
  ``users.pro_note``: Pro given by hand (``python -m app.cli grant-pro``).
  The API (habits_app) may read them but never write them: its INSERT on
  ``users`` becomes a column grant on the columns it already wrote, so a new
  account always starts on the database's defaults (free). Only the owner's
  login sets them. The previous release inserts exactly those columns, so it
  keeps working after a rollback.
- The housekeeping job may sign out devices beyond the plan's limit
  (``sessions.revoked_at``, only from signed in to signed out), read the plan
  columns, and add a "signed_out" row to Recent activity. It still can't
  read devices' names, addresses or tokens.
- Recent activity gains the kind ``plan_changed``.
- Repair after 0017: journal entries the previous release saved during that
  deploy (before it knew journals) got no journal; they join their account's
  main journal, made first if that account has none. Only ``rev`` moves (so
  apps download the change), never ``updated_at``: an edit a phone made
  offline must still win when it arrives.

Revision ID: 0018
Revises: 0017
Create Date: 2026-12-07 18:00:00
"""

import time

import sqlalchemy as sa
from alembic import op

revision = "0018"
down_revision = "0017"
branch_labels = None
depends_on = None

APP = "habits_app"
HOUSEKEEPING = "habits_housekeeping"

# What the API inserts into users (every column before this migration).
USER_INSERT_COLUMNS = (
    "id, email, password_hash, display_name, created_at, rev, email_verified, purged_rev, sign_in_emails"
)

OLD_ACTIVITY_KINDS = (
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
)
NEW_ACTIVITY_KINDS = (*OLD_ACTIVITY_KINDS, "plan_changed")


def _activity_kinds(kinds: tuple[str, ...]) -> None:
    op.execute("ALTER TABLE activity DROP CONSTRAINT ck_activity_kind")
    op.execute(
        "ALTER TABLE activity ADD CONSTRAINT ck_activity_kind"
        " CHECK (kind IN (" + ", ".join(f"'{k}'" for k in kinds) + "))"
    )


def upgrade() -> None:
    # ------------------------------------------------ Pro given by hand
    op.add_column("users", sa.Column("pro_lifetime", sa.Boolean(), nullable=False, server_default=sa.text("false")))
    op.add_column("users", sa.Column("pro_granted_until", sa.BigInteger(), nullable=True))
    op.add_column("users", sa.Column("pro_note", sa.String(length=60), nullable=False, server_default=""))
    op.execute(f"REVOKE INSERT ON users FROM {APP}")
    op.execute(f"GRANT INSERT ({USER_INSERT_COLUMNS}) ON users TO {APP}")

    # ------------------------------------------------ the housekeeping's device trim
    op.execute(f"GRANT SELECT (pro_lifetime, pro_granted_until) ON users TO {HOUSEKEEPING}")
    op.execute(f"GRANT SELECT (created_at), UPDATE (revoked_at) ON sessions TO {HOUSEKEEPING}")
    op.execute(
        f"CREATE POLICY housekeeping_sign_out ON sessions FOR UPDATE TO {HOUSEKEEPING}"
        " USING (revoked_at IS NULL) WITH CHECK (revoked_at IS NOT NULL)"
    )
    op.execute(f"GRANT INSERT (user_id, at, kind, detail) ON activity TO {HOUSEKEEPING}")
    op.execute(f"GRANT USAGE ON SEQUENCE activity_id_seq TO {HOUSEKEEPING}")
    op.execute(
        f"CREATE POLICY housekeeping_signed_out ON activity FOR INSERT TO {HOUSEKEEPING}"
        " WITH CHECK (kind = 'signed_out')"
    )

    _activity_kinds(NEW_ACTIVITY_KINDS)

    # ------------------------------------------------ journal repair (after 0017)
    now = int(time.time() * 1000)
    op.execute(
        sa.text(
            """
            WITH missing AS (
                SELECT u.id AS user_id
                FROM users u
                WHERE NOT EXISTS (
                    SELECT 1 FROM journals j
                    WHERE j.user_id = u.id AND j.is_main AND NOT j.deleted
                )
            ),
            bump AS (
                UPDATE users u
                SET rev = u.rev + 1
                FROM missing m
                WHERE u.id = m.user_id
                RETURNING u.id AS user_id, u.rev AS rev
            )
            INSERT INTO journals (id, user_id, name, color, is_main, position, updated_at, rev, deleted)
            SELECT gen_random_uuid(), b.user_id, 'Journal', 'orange', true, 0, :now, b.rev, false
            FROM bump b
            """
        ).bindparams(now=now)
    )
    op.execute(
        """
        WITH targets AS (
            SELECT
                je.id,
                je.user_id,
                j.id AS main_id,
                row_number() OVER (PARTITION BY je.user_id ORDER BY je.rev, je.id) AS seq
            FROM journal_entries je
            JOIN journals j ON j.user_id = je.user_id AND j.is_main AND NOT j.deleted
            WHERE NOT je.deleted AND je.journal_id IS NULL
        ),
        per_user AS (
            SELECT user_id, count(*)::bigint AS cnt FROM targets GROUP BY user_id
        ),
        bump AS (
            UPDATE users u
            SET rev = u.rev + p.cnt
            FROM per_user p
            WHERE u.id = p.user_id
            RETURNING u.id AS user_id, u.rev - p.cnt AS base_rev
        )
        UPDATE journal_entries je
        SET journal_id = t.main_id, rev = b.base_rev + t.seq
        FROM targets t
        JOIN bump b ON b.user_id = t.user_id
        WHERE je.id = t.id
        """
    )


def downgrade() -> None:
    # The journal repair stays: the previous release reads entries either way.
    op.execute("DELETE FROM activity WHERE kind = 'plan_changed'")
    _activity_kinds(OLD_ACTIVITY_KINDS)

    op.execute("DROP POLICY housekeeping_signed_out ON activity")
    op.execute(f"REVOKE USAGE ON SEQUENCE activity_id_seq FROM {HOUSEKEEPING}")
    op.execute(f"REVOKE INSERT (user_id, at, kind, detail) ON activity FROM {HOUSEKEEPING}")
    op.execute("DROP POLICY housekeeping_sign_out ON sessions")
    op.execute(f"REVOKE UPDATE (revoked_at) ON sessions FROM {HOUSEKEEPING}")
    op.execute(f"REVOKE SELECT (created_at) ON sessions FROM {HOUSEKEEPING}")
    op.execute(f"REVOKE SELECT (pro_lifetime, pro_granted_until) ON users FROM {HOUSEKEEPING}")

    op.execute(f"REVOKE INSERT ({USER_INSERT_COLUMNS}) ON users FROM {APP}")
    op.execute(f"GRANT INSERT ON users TO {APP}")
    op.drop_column("users", "pro_note")
    op.drop_column("users", "pro_granted_until")
    op.drop_column("users", "pro_lifetime")
