"""add mcp_connections, oauth_clients, oauth_codes, gate functions, and MCP activity kinds

Additive Phase 2 MCP/OAuth 2.1 tables with forced row-level security,
minimal grants for ``habits_app`` and ``habits_housekeeping``, three
``gate`` SECURITY DEFINER lookup functions, and expanded ``ck_activity_kind``.

Revision ID: 0016
Revises: 0015
Create Date: 2026-12-03 18:30:00
"""

import sqlalchemy as sa
from alembic import op
from sqlalchemy.dialects import postgresql

revision = "0016"
down_revision = "0015"
branch_labels = None
depends_on = None

APP = "habits_app"
HOUSEKEEPING = "habits_housekeeping"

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
)

NEW_ACTIVITY_KINDS = (
    *OLD_ACTIVITY_KINDS,
    "mcp_connected",
    "mcp_key_created",
    "mcp_permissions_changed",
    "mcp_revoked",
)

GATE_FUNCTIONS = {
    "mcp_token_account(secret_hash text)": """
        RETURNS integer LANGUAGE sql STABLE
        AS $$ SELECT c.user_id FROM public.mcp_connections c WHERE c.token_hash = secret_hash $$""",
    "mcp_refresh_account(secret_hash text)": """
        RETURNS integer LANGUAGE sql STABLE
        AS $$ SELECT c.user_id FROM public.mcp_connections c WHERE c.refresh_token_hash = secret_hash $$""",
    "oauth_code_account(secret_hash text)": """
        RETURNS integer LANGUAGE sql STABLE
        AS $$ SELECT o.user_id FROM public.oauth_codes o WHERE o.code_hash = secret_hash $$""",
}


def upgrade() -> None:
    op.create_table(
        "mcp_connections",
        sa.Column("id", sa.Uuid(as_uuid=False), nullable=False),
        sa.Column("user_id", sa.Integer(), nullable=False),
        sa.Column("kind", sa.String(length=10), nullable=False),
        sa.Column("name", sa.String(length=60), nullable=False),
        sa.Column("client_id", sa.String(length=120), nullable=True),
        sa.Column("token_prefix", sa.String(length=16), nullable=False),
        sa.Column("token_hash", sa.String(length=64), nullable=False),
        sa.Column("refresh_token_hash", sa.String(length=64), nullable=True),
        sa.Column("expires_at", sa.BigInteger(), nullable=True),
        sa.Column("refresh_expires_at", sa.BigInteger(), nullable=True),
        sa.Column("can_log_habits", sa.Boolean(), nullable=False, server_default=sa.text("true")),
        sa.Column("can_write_habits", sa.Boolean(), nullable=False, server_default=sa.text("true")),
        sa.Column("can_read_journal", sa.Boolean(), nullable=False, server_default=sa.text("false")),
        sa.Column("can_write_journal", sa.Boolean(), nullable=False, server_default=sa.text("false")),
        sa.Column("can_archive_habits", sa.Boolean(), nullable=False, server_default=sa.text("false")),
        sa.Column("created_at", sa.BigInteger(), nullable=False),
        sa.Column("last_used_at", sa.BigInteger(), nullable=True),
        sa.Column("last_ip", sa.String(length=64), nullable=False, server_default=""),
        sa.Column("revoked_at", sa.BigInteger(), nullable=True),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id"),
        sa.UniqueConstraint("token_hash"),
        sa.UniqueConstraint("refresh_token_hash"),
        sa.CheckConstraint("kind IN ('oauth', 'key')", name="ck_mcp_connections_kind"),
        sa.CheckConstraint("char_length(name) >= 1", name="ck_mcp_connections_name"),
    )
    op.create_index("ix_mcp_connections_user", "mcp_connections", ["user_id", "created_at"])
    op.create_index(
        "ix_mcp_connections_revoked_at",
        "mcp_connections",
        ["revoked_at"],
        postgresql_where=sa.text("revoked_at IS NOT NULL"),
    )

    op.create_table(
        "oauth_clients",
        sa.Column("client_id", sa.String(length=120), nullable=False),
        sa.Column("client_name", sa.String(length=100), nullable=False),
        sa.Column("redirect_uris", postgresql.JSONB(astext_type=sa.Text()), nullable=False),
        sa.Column("created_at", sa.BigInteger(), nullable=False),
        sa.Column("last_used_at", sa.BigInteger(), nullable=False),
        sa.Column("created_ip", sa.String(length=64), nullable=False, server_default=""),
        sa.PrimaryKeyConstraint("client_id"),
    )

    op.create_table(
        "oauth_codes",
        sa.Column("code_hash", sa.String(length=64), nullable=False),
        sa.Column("user_id", sa.Integer(), nullable=False),
        sa.Column("client_id", sa.String(length=120), nullable=False),
        sa.Column("redirect_uri", sa.String(length=500), nullable=False),
        sa.Column("code_challenge", sa.String(length=128), nullable=False),
        sa.Column("code_challenge_method", sa.String(length=10), nullable=False),
        sa.Column("connection_name", sa.String(length=60), nullable=False),
        sa.Column("permissions", postgresql.JSONB(astext_type=sa.Text()), nullable=False),
        sa.Column("created_at", sa.BigInteger(), nullable=False),
        sa.Column("expires_at", sa.BigInteger(), nullable=False),
        sa.Column("used_at", sa.BigInteger(), nullable=True),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("code_hash"),
        sa.CheckConstraint("code_challenge_method = 'S256'", name="ck_oauth_codes_method"),
    )
    op.create_index("ix_oauth_codes_user", "oauth_codes", ["user_id"])
    op.create_index("ix_oauth_codes_expires", "oauth_codes", ["expires_at"])

    for table in ("mcp_connections", "oauth_codes"):
        op.execute(f"ALTER TABLE {table} ENABLE ROW LEVEL SECURITY")
        op.execute(f"ALTER TABLE {table} FORCE ROW LEVEL SECURITY")
        op.execute(
            f"CREATE POLICY app_own_rows ON {table} FOR ALL TO {APP}"
            " USING (user_id = habits_user_id()) WITH CHECK (user_id = habits_user_id())"
        )
        op.execute(f"CREATE POLICY housekeeping_find ON {table} FOR SELECT TO {HOUSEKEEPING} USING (true)")
        op.execute(f"CREATE POLICY housekeeping_remove ON {table} FOR DELETE TO {HOUSEKEEPING} USING (true)")

    op.execute(f"GRANT SELECT, INSERT ON mcp_connections TO {APP}")
    op.execute(
        "GRANT UPDATE (name, token_prefix, token_hash, refresh_token_hash, expires_at, refresh_expires_at,"
        " can_log_habits, can_write_habits, can_read_journal, can_write_journal, can_archive_habits,"
        f" last_used_at, last_ip, revoked_at) ON mcp_connections TO {APP}"
    )
    op.execute(f"GRANT SELECT (id, user_id, revoked_at), DELETE ON mcp_connections TO {HOUSEKEEPING}")

    op.execute(f"GRANT SELECT, INSERT, UPDATE (used_at) ON oauth_codes TO {APP}")
    op.execute(f"GRANT SELECT (user_id, expires_at, used_at), DELETE ON oauth_codes TO {HOUSEKEEPING}")

    op.execute(f"GRANT SELECT, INSERT, UPDATE ON oauth_clients TO {APP}")
    op.execute(f"GRANT SELECT, DELETE ON oauth_clients TO {HOUSEKEEPING}")

    for signature, body in GATE_FUNCTIONS.items():
        op.execute(f"CREATE FUNCTION gate.{signature} {body.strip()}")
        op.execute(f"ALTER FUNCTION gate.{signature} SECURITY DEFINER SET search_path = pg_catalog, pg_temp")
        op.execute(f"REVOKE ALL ON FUNCTION gate.{signature} FROM PUBLIC")
        op.execute(f"GRANT EXECUTE ON FUNCTION gate.{signature} TO {APP}")

    op.execute("ALTER TABLE activity DROP CONSTRAINT ck_activity_kind")
    op.execute(
        "ALTER TABLE activity ADD CONSTRAINT ck_activity_kind"
        " CHECK (kind IN (" + ", ".join(f"'{k}'" for k in NEW_ACTIVITY_KINDS) + "))"
    )


def downgrade() -> None:
    op.execute(
        "DELETE FROM activity WHERE kind IN ('mcp_connected', 'mcp_key_created', 'mcp_permissions_changed', 'mcp_revoked')"
    )
    op.execute("ALTER TABLE activity DROP CONSTRAINT ck_activity_kind")
    op.execute(
        "ALTER TABLE activity ADD CONSTRAINT ck_activity_kind"
        " CHECK (kind IN (" + ", ".join(f"'{k}'" for k in OLD_ACTIVITY_KINDS) + "))"
    )
    for signature in GATE_FUNCTIONS:
        op.execute(f"DROP FUNCTION gate.{signature}")
    op.drop_table("oauth_codes")
    op.drop_table("oauth_clients")
    op.drop_table("mcp_connections")
