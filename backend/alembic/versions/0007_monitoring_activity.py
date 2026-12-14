"""monitoring and recent activity

Run by habits_owner after app/db_roles.py has made the roles, habits_watchdog
included (the deploy's "migrate" step, devdb.py locally).

- ``activity``: each account's security events (Settings > "Recent
  activity", app/activity.py). Account data, so: row-level security enabled
  and FORCED, the API sees and adds only its own account's rows, the
  housekeeping job sees only their times and removes old ones, a foreign key
  that goes with the account, an index starting with user_id.
- ``gate.record_failed_sign_in``: a wrong password names no account (the
  request hasn't proved who it is), so the API records the failed sign-in in
  that account's activity through this one function, which can only add (or
  count up) that one kind of row.
- ``monitor_counts`` (UNLOGGED), ``process_starts``, ``alerts``,
  ``watchdog``: what the API counts and the watchdog reads (app/monitor.py,
  app/watchdog.py). No account data in any of them.
- ``email_links.purpose`` may be ``not_me`` ("This wasn't me" links).

The previous version keeps working on the migrated database: it never reads
the new tables, never writes a ``not_me`` link, and its login (habits_app)
keeps every privilege it had.

Revision ID: 0007
Revises: 0006
Create Date: 2026-11-20 10:00:00
"""

import sqlalchemy as sa
from alembic import op

revision = "0007"
down_revision = "0006"
branch_labels = None
depends_on = None

# Copies of app/db_roles.py's names (a migration must not change when the app does).
APP, HOUSEKEEPING, WATCHDOG = "habits_app", "habits_housekeeping", "habits_watchdog"

# Copy of models.ACTIVITY_KINDS.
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
)

# Repeated failed sign-ins from one address within an hour are one row with a count.
RECORD_FAILED_SIGN_IN = """
    gate.record_failed_sign_in(account integer, at_ms bigint, from_address text, device_name text,
                               device_platform text)
    RETURNS void LANGUAGE sql VOLATILE
    AS $$
      WITH counted AS (
        UPDATE public.activity a SET count = a.count + 1, at = at_ms
        WHERE a.id = (SELECT b.id FROM public.activity b
                      WHERE b.user_id = account AND b.kind = 'sign_in_failed' AND b.ip = from_address
                        AND b.at > at_ms - 3600000
                      ORDER BY b.at DESC LIMIT 1)
        RETURNING 1)
      INSERT INTO public.activity (user_id, at, kind, device, platform, ip)
      SELECT u.id, at_ms, 'sign_in_failed', left(device_name, 100), left(device_platform, 20), left(from_address, 64)
      FROM public.users u
      WHERE u.id = account AND NOT EXISTS (SELECT 1 FROM counted)
    $$"""
RECORD_SIGNATURE = "gate.record_failed_sign_in(integer, bigint, text, text, text)"


def upgrade() -> None:
    # ------------------------------------------------ recent activity
    op.create_table(
        "activity",
        sa.Column("id", sa.BigInteger(), sa.Identity(), primary_key=True),
        sa.Column("user_id", sa.Integer(), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
        sa.Column("at", sa.BigInteger(), nullable=False),
        sa.Column("kind", sa.String(30), nullable=False),
        sa.Column("device", sa.String(100), nullable=False, server_default=""),
        sa.Column("platform", sa.String(20), nullable=False, server_default=""),
        sa.Column("ip", sa.String(64), nullable=False, server_default=""),
        sa.Column("session_id", sa.Uuid(as_uuid=False), nullable=True),
        sa.Column("count", sa.Integer(), nullable=False, server_default=sa.text("1")),
        sa.Column("detail", sa.String(254), nullable=False, server_default=""),
        sa.Column("device_key", sa.String(64), nullable=True),
        sa.CheckConstraint("kind IN (" + ", ".join(f"'{kind}'" for kind in KINDS) + ")", name="ck_activity_kind"),
    )
    op.create_index("ix_activity_user_at", "activity", ["user_id", "at"])
    op.create_index("ix_activity_at", "activity", ["at"])
    op.execute("ALTER TABLE activity ENABLE ROW LEVEL SECURITY")
    op.execute("ALTER TABLE activity FORCE ROW LEVEL SECURITY")
    op.execute(
        f"CREATE POLICY app_own_rows ON activity TO {APP}"
        " USING (user_id = habits_user_id()) WITH CHECK (user_id = habits_user_id())"
    )
    op.execute(f"CREATE POLICY housekeeping_find ON activity FOR SELECT TO {HOUSEKEEPING} USING (true)")
    op.execute(f"CREATE POLICY housekeeping_remove ON activity FOR DELETE TO {HOUSEKEEPING} USING (true)")
    # The API reads and adds its account's rows; it may only forget which
    # devices it knows ("This wasn't me"), never rewrite what happened.
    op.execute(f"GRANT SELECT, INSERT, UPDATE (device_key) ON activity TO {APP}")
    op.execute(f"GRANT USAGE ON SEQUENCE activity_id_seq TO {APP}")
    op.execute(f"GRANT SELECT (at), DELETE ON activity TO {HOUSEKEEPING}")

    op.execute(f"CREATE FUNCTION {RECORD_FAILED_SIGN_IN.strip()}")
    op.execute(f"ALTER FUNCTION {RECORD_SIGNATURE} SECURITY DEFINER SET search_path = pg_catalog, pg_temp")
    op.execute(f"REVOKE ALL ON FUNCTION {RECORD_SIGNATURE} FROM PUBLIC")
    op.execute(f"GRANT EXECUTE ON FUNCTION {RECORD_SIGNATURE} TO {APP}")

    # ------------------------------------------------ "This wasn't me" links
    op.execute("ALTER TABLE email_links DROP CONSTRAINT ck_email_links_purpose")
    op.execute(
        "ALTER TABLE email_links ADD CONSTRAINT ck_email_links_purpose"
        " CHECK (purpose IN ('verify', 'reset', 'email_change', 'delete', 'not_me'))"
    )

    # ------------------------------------------------ monitoring
    op.create_table(
        "monitor_counts",
        sa.Column("minute", sa.BigInteger(), primary_key=True),
        sa.Column("name", sa.String(30), primary_key=True),
        sa.Column("n", sa.Integer(), nullable=False),
        prefixes=["UNLOGGED"],
    )
    op.create_table(
        "process_starts",
        sa.Column("id", sa.BigInteger(), sa.Identity(), primary_key=True),
        sa.Column("part", sa.String(20), nullable=False),
        sa.Column("at", sa.BigInteger(), nullable=False),
        sa.Column("instance", sa.String(64), nullable=False, server_default=""),
    )
    op.create_index("ix_process_starts_part_at", "process_starts", ["part", "at"])
    op.create_table(
        "alerts",
        sa.Column("key", sa.String(40), primary_key=True),
        sa.Column("opened_at", sa.BigInteger(), nullable=False),
        sa.Column("notified_at", sa.BigInteger(), nullable=True),
        sa.Column("resolved_at", sa.BigInteger(), nullable=True),
        sa.Column("summary", sa.Text(), nullable=False, server_default=""),
    )
    op.create_table(
        "watchdog",
        sa.Column("id", sa.Integer(), primary_key=True),
        sa.Column("last_check_at", sa.BigInteger(), nullable=True),
        sa.CheckConstraint("id = 1", name="ck_watchdog_one_row"),
    )

    # The API counts and records its own starts; it reads the rest for the
    # detailed health check, including when the clean-up job last ran (only
    # the times: the counts of a run stay out of its reach).
    op.execute(f"GRANT SELECT, INSERT, UPDATE ON monitor_counts TO {APP}")
    op.execute(f"GRANT INSERT ON process_starts TO {APP}")
    op.execute(f"GRANT USAGE ON SEQUENCE process_starts_id_seq TO {APP}")
    op.execute(f"GRANT SELECT ON alerts, watchdog TO {APP}")
    op.execute(f"GRANT SELECT (last_started_at, last_finished_at) ON housekeeping TO {APP}")
    # The watchdog.
    op.execute(f"GRANT SELECT ON monitor_counts TO {WATCHDOG}")
    op.execute(f"GRANT SELECT, INSERT ON process_starts TO {WATCHDOG}")
    op.execute(f"GRANT USAGE ON SEQUENCE process_starts_id_seq TO {WATCHDOG}")
    op.execute(f"GRANT SELECT, INSERT, UPDATE ON alerts, watchdog TO {WATCHDOG}")
    op.execute(f"GRANT SELECT (last_started_at, last_finished_at) ON housekeeping TO {WATCHDOG}")
    # The housekeeping job removes old counts and starts.
    op.execute(f"GRANT SELECT (minute), DELETE ON monitor_counts TO {HOUSEKEEPING}")
    op.execute(f"GRANT SELECT (at), DELETE ON process_starts TO {HOUSEKEEPING}")


def downgrade() -> None:
    op.execute(f"DROP FUNCTION {RECORD_SIGNATURE}")
    op.execute(f"REVOKE SELECT (last_started_at, last_finished_at) ON housekeeping FROM {APP}, {WATCHDOG}")
    for table in ("watchdog", "alerts", "process_starts", "monitor_counts", "activity"):
        op.drop_table(table)
    op.execute("DELETE FROM email_links WHERE purpose = 'not_me'")
    op.execute("ALTER TABLE email_links DROP CONSTRAINT ck_email_links_purpose")
    op.execute(
        "ALTER TABLE email_links ADD CONSTRAINT ck_email_links_purpose"
        " CHECK (purpose IN ('verify', 'reset', 'email_change', 'delete'))"
    )
