"""database security: what each login may do, and row-level security

Run by habits_owner after app/db_roles.py has made the roles (the deploy's
"migrate" step, devdb.py locally). backend/AGENTS.md, "Database security",
explains the design.

- habits_user_id(): the account the current transaction acts for, from the
  setting "habits.user_id" (app/db.py, act_as). Not set, or empty: NULL, so
  no row matches.
- Row-level security, enabled and FORCED, on every table that holds an
  account's data: users, sessions, email_links, categories, habits, entries,
  day_notes. Policies:
  - habits_app (the API): only rows of habits_user_id(), for reading and for
    writing; a row written for another account is refused.
  - habits_housekeeping (the clean-up job): in categories, habits, entries and
    day_notes only deletion markers (and the log of a deleted habit); it may
    take any account's lock and count its revisions, delete only accounts
    never confirmed, and remove ended sessions and used links.
  - habits_owner and habits_backup have BYPASSRLS (db_roles.py): migrations
    and backups must reach every account. The superuser always does.
- Privileges, table by table and column by column: the API may never move a
  row to another account (no UPDATE of user_id or of a key), never change a
  habit's kind, never touch purged_rev, the housekeeping row or the migration
  history, and never hard-delete synced rows (deleting the account cascades).
  The housekeeping job can't read an email address, a password hash, a token
  hash or a device name. The backups may lock the tables they count.
- The schema "gate": five functions, the only way in for requests made before
  anyone is signed in (app/gate.py). Each looks up one row by its exact key
  (a token's hash, an email address) and answers one question. They run with
  the owner's rights (SECURITY DEFINER, with a fixed search_path), and only
  habits_app may call them.

The previous version keeps working on the migrated database (backend/AGENTS.md,
"expand now, contract later"): it logs in as the superuser, which no policy or
privilege limits. The new version's api logs in as habits_app.

Revision ID: 0006
Revises: 0005
Create Date: 2026-11-19 18:00:00
"""

from alembic import op

revision = "0006"
down_revision = "0005"
branch_labels = None
depends_on = None

# Copies of app/db_roles.py's names (a migration must not change when the app does).
APP, HOUSEKEEPING, BACKUP = "habits_app", "habits_housekeeping", "habits_backup"
# Tables with a user_id column; users itself is keyed by id.
ACCOUNT_TABLES = ("sessions", "email_links", "categories", "habits", "entries", "day_notes")
SYNCED = ("categories", "habits", "entries", "day_notes")

# What the API may change in each table, column by column (never user_id,
# never a key, never a habit's kind).
APP_UPDATES = {
    "users": "email, password_hash, display_name, created_at, rev, email_verified",
    "sessions": "last_used_at, expires_at, ip, revoked_at",
    "email_links": "used_at",
    "categories": "name, color, position, updated_at, rev, deleted",
    "habits": "category_id, name, description, weight, schedule, reminder_time, color, position,"
    " start_date, archived_on, updated_at, rev, deleted",
    "entries": "value, note, updated_at, rev, deleted",
    "day_notes": "note, updated_at, rev, deleted",
}

GATE_FUNCTIONS = {
    # The account of a device's session, by the hash of its token.
    "session_account(secret_hash text)": """
        RETURNS integer LANGUAGE sql STABLE
        AS $$ SELECT s.user_id FROM public.sessions s WHERE s.token_hash = secret_hash $$""",
    # The account of an emailed link, by the hash of its secret.
    "link_account(secret_hash text)": """
        RETURNS integer LANGUAGE sql STABLE
        AS $$ SELECT l.user_id FROM public.email_links l WHERE l.token_hash = secret_hash $$""",
    # What sign-in needs before the password is checked: the hash to check it
    # against, whether the address is confirmed, and whether this account has
    # signed in from this network address before (the sign-in limits).
    "sign_in_account(wanted_email text, from_address text)": """
        RETURNS TABLE (user_id integer, password_hash text, email_verified boolean, known_address boolean)
        LANGUAGE sql STABLE
        AS $$ SELECT u.id, u.password_hash::text, u.email_verified,
                     EXISTS (SELECT 1 FROM public.sessions s WHERE s.user_id = u.id AND s.ip = from_address)
              FROM public.users u WHERE u.email = wanted_email $$""",
    # Sign-up, "send the link again", "forgot password", the deletion page and
    # an email change: is there an account with this address, and is it confirmed?
    "account_for_email(wanted_email text)": """
        RETURNS TABLE (user_id integer, email_verified boolean)
        LANGUAGE sql STABLE
        AS $$ SELECT u.id, u.email_verified FROM public.users u WHERE u.email = wanted_email $$""",
    # Confirming an email change to an address whose own sign-up was never
    # confirmed: that sign-up goes (whoever opened the link proved the address
    # is theirs). Never a confirmed account.
    "remove_unconfirmed(wanted_email text)": """
        RETURNS boolean LANGUAGE sql VOLATILE
        AS $$ WITH gone AS (DELETE FROM public.users u WHERE u.email = wanted_email AND NOT u.email_verified
                            RETURNING 1)
              SELECT EXISTS (SELECT 1 FROM gone) $$""",
}


def upgrade() -> None:
    op.execute(
        "CREATE FUNCTION habits_user_id() RETURNS integer LANGUAGE sql STABLE"
        " AS $$ SELECT nullif(current_setting('habits.user_id', true), '')::integer $$"
    )
    op.execute("REVOKE ALL ON FUNCTION habits_user_id() FROM PUBLIC")
    op.execute(f"GRANT EXECUTE ON FUNCTION habits_user_id() TO {APP}")

    # ------------------------------------------------ row-level security
    for table in ("users", *ACCOUNT_TABLES):
        op.execute(f"ALTER TABLE {table} ENABLE ROW LEVEL SECURITY")
        op.execute(f"ALTER TABLE {table} FORCE ROW LEVEL SECURITY")
    op.execute(
        f"CREATE POLICY app_own_account ON users TO {APP}"
        " USING (id = habits_user_id()) WITH CHECK (id = habits_user_id())"
    )
    for table in ACCOUNT_TABLES:
        op.execute(
            f"CREATE POLICY app_own_rows ON {table} TO {APP}"
            " USING (user_id = habits_user_id()) WITH CHECK (user_id = habits_user_id())"
        )

    # The housekeeping job.
    op.execute(f"CREATE POLICY housekeeping_find ON users FOR SELECT TO {HOUSEKEEPING} USING (true)")
    op.execute(f"CREATE POLICY housekeeping_lock ON users FOR UPDATE TO {HOUSEKEEPING} USING (true) WITH CHECK (true)")
    op.execute(f"CREATE POLICY housekeeping_unconfirmed ON users FOR DELETE TO {HOUSEKEEPING} USING (NOT email_verified)")
    for table in ("categories", "habits", "day_notes"):
        op.execute(f"CREATE POLICY housekeeping_markers ON {table} TO {HOUSEKEEPING} USING (deleted) WITH CHECK (deleted)")
    op.execute(
        f"CREATE POLICY housekeeping_markers ON entries TO {HOUSEKEEPING}"
        " USING (deleted OR habit_id IN (SELECT h.id FROM habits h WHERE h.deleted)) WITH CHECK (deleted)"
    )
    for table in ("sessions", "email_links"):
        op.execute(f"CREATE POLICY housekeeping_find ON {table} FOR SELECT TO {HOUSEKEEPING} USING (true)")
        op.execute(f"CREATE POLICY housekeeping_remove ON {table} FOR DELETE TO {HOUSEKEEPING} USING (true)")

    # ------------------------------------------------ privileges
    # The API.
    op.execute(f"GRANT SELECT, INSERT, DELETE ON users, sessions TO {APP}")
    op.execute(f"GRANT SELECT, INSERT ON email_links, {', '.join(SYNCED)}, deleted_account_sessions TO {APP}")
    for table, columns in APP_UPDATES.items():
        op.execute(f"GRANT UPDATE ({columns}) ON {table} TO {APP}")
    op.execute(f"GRANT SELECT, INSERT, UPDATE, DELETE ON rate_limits TO {APP}")
    op.execute(f"GRANT SELECT ON database_identity TO {APP}")
    # A new account's id, taken before its row is written (routers/account.py).
    op.execute(f"GRANT USAGE ON SEQUENCE users_id_seq TO {APP}")

    # The housekeeping job.
    op.execute(
        f"GRANT SELECT (id, rev, purged_rev, email_verified, created_at), UPDATE (rev, purged_rev), DELETE"
        f" ON users TO {HOUSEKEEPING}"
    )
    op.execute(f"GRANT SELECT, UPDATE, DELETE ON {', '.join(SYNCED)} TO {HOUSEKEEPING}")
    op.execute(f"GRANT SELECT (id, user_id, revoked_at, expires_at, last_used_at), DELETE ON sessions TO {HOUSEKEEPING}")
    op.execute(f"GRANT SELECT (user_id, purpose, expires_at, used_at), DELETE ON email_links TO {HOUSEKEEPING}")
    op.execute(f"GRANT SELECT (expires_at), DELETE ON rate_limits TO {HOUSEKEEPING}")
    op.execute(f"GRANT SELECT (deleted_at), DELETE ON deleted_account_sessions TO {HOUSEKEEPING}")
    op.execute(f"GRANT SELECT, INSERT, UPDATE ON housekeeping TO {HOUSEKEEPING}")

    # The backups read everything (pg_read_all_data, db_roles.py). The restore
    # check locks the tables it counts for a moment (LOCK ... IN SHARE MODE).
    op.execute(f"GRANT MAINTAIN ON users, sessions, categories, habits, entries, day_notes TO {BACKUP}")

    # ------------------------------------------------ the way in before sign-in
    op.execute("CREATE SCHEMA gate")
    op.execute("REVOKE ALL ON SCHEMA gate FROM PUBLIC")
    op.execute(f"GRANT USAGE ON SCHEMA gate TO {APP}")
    for signature, body in GATE_FUNCTIONS.items():
        op.execute(f"CREATE FUNCTION gate.{signature} {body.strip()}")
        # The owner's rights, and a fixed search path, so nothing the caller
        # sets up can change what the function's names refer to.
        op.execute(f"ALTER FUNCTION gate.{signature} SECURITY DEFINER SET search_path = pg_catalog, pg_temp")
        op.execute(f"REVOKE ALL ON FUNCTION gate.{signature} FROM PUBLIC")
        op.execute(f"GRANT EXECUTE ON FUNCTION gate.{signature} TO {APP}")


def downgrade() -> None:
    op.execute("DROP SCHEMA gate CASCADE")
    for role in (APP, HOUSEKEEPING, BACKUP):
        op.execute(
            f"REVOKE ALL ON users, sessions, email_links, categories, habits, entries, day_notes,"
            f" deleted_account_sessions, rate_limits, database_identity, housekeeping FROM {role}"
        )
    op.execute(f"REVOKE ALL ON SEQUENCE users_id_seq FROM {APP}")
    for table in ("users", *ACCOUNT_TABLES):
        for (policy,) in op.get_bind().exec_driver_sql(
            "SELECT policyname FROM pg_policies WHERE schemaname = 'public' AND tablename = %(t)s", {"t": table}
        ):
            op.execute(f'DROP POLICY "{policy}" ON {table}')
        op.execute(f"ALTER TABLE {table} NO FORCE ROW LEVEL SECURITY")
        op.execute(f"ALTER TABLE {table} DISABLE ROW LEVEL SECURITY")
    op.execute("DROP FUNCTION habits_user_id()")
