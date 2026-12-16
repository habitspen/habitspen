"""play purchases: Google Play purchases, the account tag's secret, the gate lookup

Additive (expand-only), for Google Play Billing (app/billing/,
docs/plans/pricing-and-guest/DECISIONS.md T2, T3, T4, T11):

- ``play_purchases``: one row per Google Play purchase, bound to one account
  (``token_hash`` unique). Forced row-level security like every account
  table. The API (habits_app) reads and adds its own account's rows and may
  change only what Google says about them (state, dates, flags, order id),
  never the account, the product, the token or its hash. Deleting the account
  removes them (cascade); Google Play itself is not told (T11).
- The housekeeping job's hourly re-check (habits_housekeeping) reads every
  account's purchases (the token included: it asks Google with it) and may
  change only what Google says, as the API may: state, expiry, renewal and
  trial flags, acknowledgement, order id, base plan and when it last checked.
- ``billing_secret``: one row with a random key, made here once, for the
  account tag the app passes to Google Play (HMAC-SHA256 of the account id).
  The API may only read it.
- ``gate.play_purchase_account(hash)``: the account of a purchase, by its
  token's hash, for Google's notifications, which come without a session.
- Recent activity gains the kind ``purchase``.

The previous release never touches these, so a rollback keeps working.

Revision ID: 0019
Revises: 0018
Create Date: 2026-12-08 12:00:00
"""

import secrets

import sqlalchemy as sa
from alembic import op

revision = "0019"
down_revision = "0018"
branch_labels = None
depends_on = None

APP = "habits_app"
HOUSEKEEPING = "habits_housekeeping"

STATES = (
    "active",
    "in_grace",
    "on_hold",
    "paused",
    "canceled_active",
    "expired",
    "refunded",
    "revoked",
    "pending",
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
    "plan_changed",
)
NEW_ACTIVITY_KINDS = (*OLD_ACTIVITY_KINDS, "purchase")

# What Google says about a purchase, which the API and the re-check may change.
GOOGLE_SAYS = "state, expires_at, auto_renewing, in_trial, acknowledged, order_id, base_plan, last_checked_at"
# What the re-check reads: everything but the hash.
RECHECK_READS = (
    "id, user_id, product_id, base_plan, kind, purchase_token, order_id, state, expires_at,"
    " auto_renewing, in_trial, acknowledged, last_checked_at, created_at"
)

GATE = "play_purchase_account(secret_hash text)"
GATE_BODY = """
    RETURNS integer LANGUAGE sql STABLE
    AS $$ SELECT p.user_id FROM public.play_purchases p WHERE p.token_hash = secret_hash $$"""


def _activity_kinds(kinds: tuple[str, ...]) -> None:
    op.execute("ALTER TABLE activity DROP CONSTRAINT ck_activity_kind")
    op.execute(
        "ALTER TABLE activity ADD CONSTRAINT ck_activity_kind"
        " CHECK (kind IN (" + ", ".join(f"'{k}'" for k in kinds) + "))"
    )


def upgrade() -> None:
    op.create_table(
        "play_purchases",
        sa.Column("id", sa.Uuid(as_uuid=False), nullable=False),
        sa.Column("user_id", sa.Integer(), nullable=False),
        sa.Column("product_id", sa.String(length=40), nullable=False),
        sa.Column("base_plan", sa.String(length=20), nullable=False, server_default=""),
        sa.Column("kind", sa.String(length=20), nullable=False),
        sa.Column("purchase_token", sa.Text(), nullable=False),
        sa.Column("token_hash", sa.String(length=64), nullable=False),
        sa.Column("order_id", sa.String(length=100), nullable=False, server_default=""),
        sa.Column("state", sa.String(length=20), nullable=False),
        sa.Column("expires_at", sa.BigInteger(), nullable=True),
        sa.Column("auto_renewing", sa.Boolean(), nullable=False, server_default=sa.text("false")),
        sa.Column("in_trial", sa.Boolean(), nullable=False, server_default=sa.text("false")),
        sa.Column("acknowledged", sa.Boolean(), nullable=False, server_default=sa.text("false")),
        sa.Column("last_checked_at", sa.BigInteger(), nullable=False),
        sa.Column("created_at", sa.BigInteger(), nullable=False),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id"),
        sa.UniqueConstraint("token_hash"),
        sa.CheckConstraint(
            "(product_id = 'habitspen_pro' AND kind = 'subscription' AND base_plan IN ('monthly', 'yearly'))"
            " OR (product_id = 'habitspen_lifetime' AND kind = 'one_time' AND base_plan = '')",
            name="ck_play_purchases_product",
        ),
        sa.CheckConstraint(
            "state IN (" + ", ".join(f"'{s}'" for s in STATES) + ")", name="ck_play_purchases_state"
        ),
        sa.CheckConstraint("char_length(token_hash) = 64", name="ck_play_purchases_token_hash"),
    )
    op.create_index("ix_play_purchases_user", "play_purchases", ["user_id", "created_at"])

    op.execute("ALTER TABLE play_purchases ENABLE ROW LEVEL SECURITY")
    op.execute("ALTER TABLE play_purchases FORCE ROW LEVEL SECURITY")
    op.execute(
        f"CREATE POLICY app_own_rows ON play_purchases FOR ALL TO {APP}"
        " USING (user_id = habits_user_id()) WITH CHECK (user_id = habits_user_id())"
    )
    op.execute(f"GRANT SELECT, INSERT ON play_purchases TO {APP}")
    op.execute(f"GRANT UPDATE ({GOOGLE_SAYS}) ON play_purchases TO {APP}")

    op.execute(f"CREATE POLICY housekeeping_recheck ON play_purchases FOR SELECT TO {HOUSEKEEPING} USING (true)")
    op.execute(
        f"CREATE POLICY housekeeping_update ON play_purchases FOR UPDATE TO {HOUSEKEEPING}"
        " USING (true) WITH CHECK (true)"
    )
    op.execute(f"GRANT SELECT ({RECHECK_READS}) ON play_purchases TO {HOUSEKEEPING}")
    op.execute(f"GRANT UPDATE ({GOOGLE_SAYS}) ON play_purchases TO {HOUSEKEEPING}")

    op.create_table(
        "billing_secret",
        sa.Column("id", sa.Integer(), nullable=False),
        sa.Column("account_tag_key", sa.String(length=64), nullable=False),
        sa.PrimaryKeyConstraint("id"),
        sa.CheckConstraint("id = 1", name="ck_billing_secret_one_row"),
        sa.CheckConstraint("account_tag_key ~ '^[0-9a-f]{64}$'", name="ck_billing_secret_key"),
    )
    op.execute(
        sa.text("INSERT INTO billing_secret (id, account_tag_key) VALUES (1, :key)").bindparams(
            key=secrets.token_hex(32)
        )
    )
    op.execute(f"GRANT SELECT ON billing_secret TO {APP}")

    op.execute(f"CREATE FUNCTION gate.{GATE} {GATE_BODY.strip()}")
    op.execute(f"ALTER FUNCTION gate.{GATE} SECURITY DEFINER SET search_path = pg_catalog, pg_temp")
    op.execute(f"REVOKE ALL ON FUNCTION gate.{GATE} FROM PUBLIC")
    op.execute(f"GRANT EXECUTE ON FUNCTION gate.{GATE} TO {APP}")

    _activity_kinds(NEW_ACTIVITY_KINDS)


def downgrade() -> None:
    op.execute("DELETE FROM activity WHERE kind = 'purchase'")
    _activity_kinds(OLD_ACTIVITY_KINDS)
    # Migration 0022 may have removed them already.
    op.execute(f"DROP FUNCTION IF EXISTS gate.{GATE}")
    op.execute("DROP TABLE IF EXISTS billing_secret")
    op.execute("DROP TABLE IF EXISTS play_purchases")
