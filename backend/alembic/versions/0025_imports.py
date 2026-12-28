"""imports in the background: the imports and the files they wait with

Expand-only:
- New table ``imports``: one row per import, with where it stands
  (app/import_jobs.py). Its key is the account and the id the app made, so
  another account's id can't be told apart from an unknown one. A partial
  unique index allows one unfinished import per account.
- New table ``import_files``: the file as it arrived, until its import ends.
  UNLOGGED, like ``rate_limits``: it costs no WAL and a restored backup never
  holds a file. PostgreSQL empties it after a crash; an import without its
  file is then told to have been interrupted.
- Both: forced row-level security, policies, and only the grants each login
  needs.
- ``gate.next_import`` and ``gate.imports_waiting``: the API's login sees no
  rows until an account is named, so the job that works imports off learns
  whose turn it is (an account and an id, nothing else) from a function, and
  how many wait on the whole server from another.

The previous release never reads or writes any of these, so rolling back the
app while this migration stays is safe. Downgrade drops them all.

Revision ID: 0025
Revises: 0024
Create Date: 2026-12-27 12:00:00
"""

import sqlalchemy as sa
from alembic import op
from sqlalchemy.dialects import postgresql

revision = "0025"
down_revision = "0024"
branch_labels = None
depends_on = None

APP = "habits_app"
HOUSEKEEPING = "habits_housekeeping"

UNFINISHED = "state IN ('waiting', 'running', 'saving')"

GATE_FUNCTIONS = {
    # Whose turn it is: the unfinished import that arrived first.
    "next_import()": f"""
        RETURNS TABLE (user_id integer, import_id uuid) LANGUAGE sql STABLE
        AS $$ SELECT i.user_id, i.id FROM public.imports i WHERE i.{UNFINISHED}
              ORDER BY i.created_at, i.id LIMIT 1 $$""",
    # How many files wait on the whole server.
    "imports_waiting()": """
        RETURNS bigint LANGUAGE sql STABLE
        AS $$ SELECT count(*) FROM public.imports i WHERE i.state = 'waiting' $$""",
}


def upgrade() -> None:
    op.create_table(
        "imports",
        sa.Column("user_id", sa.Integer(), nullable=False),
        sa.Column("id", sa.Uuid(as_uuid=False), nullable=False),
        sa.Column("state", sa.String(length=10), nullable=False),
        sa.Column("mode", sa.String(length=10), nullable=True),
        sa.Column("size", sa.Integer(), nullable=False),
        sa.Column("attempts", sa.Integer(), nullable=False, server_default=sa.text("0")),
        sa.Column("created_at", sa.BigInteger(), nullable=False),
        sa.Column("started_at", sa.BigInteger(), nullable=True),
        sa.Column("finished_at", sa.BigInteger(), nullable=True),
        sa.Column("give_up_at", sa.BigInteger(), nullable=True),
        sa.Column("counts", postgresql.JSONB(astext_type=sa.Text()), nullable=True),
        sa.Column("message", sa.Text(), nullable=True),
        sa.Column("answer", sa.Text(), nullable=True),
        sa.Column("device", sa.String(length=100), nullable=False, server_default=""),
        sa.Column("platform", sa.String(length=20), nullable=False, server_default=""),
        sa.Column("ip", sa.String(length=64), nullable=False, server_default=""),
        sa.ForeignKeyConstraint(["user_id"], ["users.id"], ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("user_id", "id"),
        sa.CheckConstraint(
            "state IN ('waiting', 'running', 'saving', 'done', 'failed', 'cancelled')", name="ck_imports_state"
        ),
        sa.CheckConstraint("mode IS NULL OR mode IN ('merge', 'replace')", name="ck_imports_mode"),
    )
    op.create_index("uq_imports_unfinished", "imports", ["user_id"], unique=True, postgresql_where=sa.text(UNFINISHED))
    op.create_index("ix_imports_turn", "imports", ["created_at", "id"], postgresql_where=sa.text(UNFINISHED))
    op.create_index(
        "ix_imports_finished_at", "imports", ["finished_at"], postgresql_where=sa.text("finished_at IS NOT NULL")
    )

    op.create_table(
        "import_files",
        sa.Column("user_id", sa.Integer(), nullable=False),
        sa.Column("import_id", sa.Uuid(as_uuid=False), nullable=False),
        sa.Column("content", sa.LargeBinary(), nullable=False),
        sa.ForeignKeyConstraint(["user_id", "import_id"], ["imports.user_id", "imports.id"], ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("user_id", "import_id"),
        prefixes=["UNLOGGED"],
    )
    # It stays for seconds: packing 16 MB would cost more time than it saves.
    op.execute("ALTER TABLE import_files ALTER COLUMN content SET STORAGE EXTERNAL")

    for table in ("imports", "import_files"):
        op.execute(f"ALTER TABLE {table} ENABLE ROW LEVEL SECURITY")
        op.execute(f"ALTER TABLE {table} FORCE ROW LEVEL SECURITY")
        op.execute(
            f"CREATE POLICY app_own_rows ON {table} FOR ALL TO {APP}"
            " USING (user_id = habits_user_id()) WITH CHECK (user_id = habits_user_id())"
        )
        op.execute(f"CREATE POLICY housekeeping_find ON {table} FOR SELECT TO {HOUSEKEEPING} USING (true)")
        op.execute(f"CREATE POLICY housekeeping_remove ON {table} FOR DELETE TO {HOUSEKEEPING} USING (true)")

    op.execute(f"GRANT SELECT, INSERT ON imports TO {APP}")
    op.execute(
        "GRANT UPDATE (state, mode, attempts, started_at, finished_at, counts, message, answer)"
        f" ON imports TO {APP}"
    )
    op.execute(f"GRANT SELECT, INSERT, DELETE ON import_files TO {APP}")
    # Which are over, never what they said or whose device it was; and never a file.
    op.execute(f"GRANT SELECT (user_id, id, state, finished_at), DELETE ON imports TO {HOUSEKEEPING}")
    op.execute(f"GRANT SELECT (user_id, import_id), DELETE ON import_files TO {HOUSEKEEPING}")

    for signature, body in GATE_FUNCTIONS.items():
        op.execute(f"CREATE FUNCTION gate.{signature} {body.strip()}")
        op.execute(f"ALTER FUNCTION gate.{signature} SECURITY DEFINER SET search_path = pg_catalog, pg_temp")
        op.execute(f"REVOKE ALL ON FUNCTION gate.{signature} FROM PUBLIC")
        op.execute(f"GRANT EXECUTE ON FUNCTION gate.{signature} TO {APP}")


def downgrade() -> None:
    for signature in GATE_FUNCTIONS:
        op.execute(f"DROP FUNCTION gate.{signature}")
    op.drop_table("import_files")
    op.drop_table("imports")
