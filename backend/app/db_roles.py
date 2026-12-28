"""The database's logins ("roles") and what each one may do.

The same roles exist everywhere: production, local development, the tests and
CI. Each part of the system logs in with the least it needs:

    habits_owner         owns the database and every table. Runs the migrations
                         and nothing else. Sees every row (BYPASSRLS): data
                         migrations must reach every account. Never used by the
                         API.
    habits_app           the API. Reads and writes rows, never the layout: it
                         owns nothing and may create nothing, not even a
                         temporary table. Row-level security (migration 0006)
                         shows it only the signed-in account's rows. Its own
                         statement time limit and connection limit.
    habits_housekeeping  the clean-up job (app/housekeeping.py). Sees and
                         changes only deletion markers, and removes ended
                         sessions, used links, old counters and accounts never
                         confirmed. Can't read an email address, a password
                         hash or anything live.
    habits_backup        the backups (deploy/postgres/habits-backup.sh). Reads
                         everything (to compare a restored copy with the live
                         database), changes nothing; may start base backups and
                         mark restore points.
    habits_watchdog      the watchdog (app/watchdog.py). Reads what the API
                         counted (requests, errors, failed sign-ins) and when
                         the parts started and the clean-up job last ran; keeps
                         the alerts' state. Nothing of any account.

The cluster's superuser (POSTGRES_USER, "habits" on the server) creates these
and is otherwise only for administration: restores, and psql by hand.
backend/AGENTS.md ("Database security") explains the whole design.

Two steps, both run by a superuser and safe to repeat:

- ``ensure_roles``: creates or corrects the five roles (cluster-wide): their
  passwords, attributes, limits and memberships.
- ``prepare_database``: in one database, makes habits_owner its owner and the
  owner of everything already in it (tables made by the superuser before these
  roles existed: the switch-over of an existing server), lets only these roles
  connect, and allows the backup role its server functions.

Table privileges and row-level security are in migration 0006, next to the
tables they protect. ``python -m app.db_roles`` runs both steps with
HABITS_ADMIN_DATABASE_URL and the passwords in DB_*_PASSWORD (from the
server's .env); the deploy's "migrate" step runs it before the migrations.
devdb.py does the same locally, with the passwords in DEV_PASSWORDS.

This module imports nothing from the app: devdb.py uses it before the app's
settings exist.
"""

import os
import re
import sys
from dataclasses import dataclass

import psycopg
from psycopg import sql

OWNER = "habits_owner"
APP = "habits_app"
HOUSEKEEPING = "habits_housekeeping"
BACKUP = "habits_backup"
WATCHDOG = "habits_watchdog"

# The API's connections: two processes (WEB_CONCURRENCY) with at most
# app/db.py's POOL_SIZE + POOL_OVERFLOW (15) each, plus room for the command
# line (docker compose exec api-<live slot> python -m app.cli ...). PostgreSQL allows 100
# in all, so the API can't take the connections the other roles need.
APP_CONNECTIONS = 40


@dataclass(frozen=True)
class Role:
    name: str
    bypass_rls: bool = False
    # -1: no limit of its own (PostgreSQL's max_connections still applies).
    connection_limit: int = -1
    # Settings PostgreSQL applies to every session of this role.
    settings: tuple[tuple[str, str], ...] = ()
    # Built-in roles whose rights it gets.
    member_of: tuple[str, ...] = ()


ROLES = (
    Role(OWNER, bypass_rls=True),
    Role(
        APP,
        connection_limit=APP_CONNECTIONS,
        # The same limits as the API's own (app/config.py), kept by the
        # database itself: they hold for every connection of this role, also
        # one made without the API's options.
        settings=(("statement_timeout", "10s"), ("idle_in_transaction_session_timeout", "30s")),
    ),
    # Each API process runs the job in a thread with at most two connections,
    # only while it runs (app/db.py).
    Role(HOUSEKEEPING, connection_limit=10),
    # pg_read_all_data: every table (BYPASSRLS: every row), to compare a
    # restored copy with the live database; pg_read_all_settings: WAL-G reads
    # the data folder's path ("data_directory") before a base backup.
    Role(BACKUP, bypass_rls=True, connection_limit=5, member_of=("pg_read_all_data", "pg_read_all_settings")),
    # One connection while it checks, once a minute (app/watchdog.py), plus
    # room for "docker compose exec watchdog python -m app.watchdog ...".
    Role(WATCHDOG, connection_limit=5, settings=(("statement_timeout", "10s"),)),
)
NAMES = tuple(role.name for role in ROLES)

# Server functions the backups call, which only superusers may call by
# default: a base backup's start and end (WAL-G), finishing the current WAL
# file, and marking the moment a restore check stops at.
BACKUP_FUNCTIONS = (
    "pg_backup_start(text, boolean)",
    "pg_backup_stop(boolean)",
    "pg_switch_wal()",
    "pg_create_restore_point(text)",
)

# The .env setting with each role's password (setup-server.sh makes them).
PASSWORD_ENV = {
    OWNER: "DB_OWNER_PASSWORD",
    APP: "DB_APP_PASSWORD",
    HOUSEKEEPING: "DB_HOUSEKEEPING_PASSWORD",
    BACKUP: "DB_BACKUP_PASSWORD",
    WATCHDOG: "DB_WATCHDOG_PASSWORD",
}
# Local development, the tests and CI only, on a server that listens on
# 127.0.0.1: each password is the role's name. Production's come from .env.
DEV_PASSWORDS = {name: name for name in NAMES}

# Role changes take turns (two at once can fail with "tuple concurrently
# updated"). An advisory lock in the database the caller is connected to:
# devdb.py always uses the "postgres" database for this step.
LOCK = 7_461_003


def ensure_roles(conn: psycopg.Connection, passwords: dict[str, str], *, limit_connections: bool = True) -> None:
    """Create or correct every role. ``conn`` is a superuser's, in a
    transaction; the caller commits. Passwords travel as SCRAM verifiers,
    never as plain text. ``limit_connections``: production's limits. A role's
    limit counts its connections to every database of the server, so test runs
    side by side, each with a database of its own, would use up each other's
    (devdb.py)."""
    conn.execute("SELECT pg_advisory_xact_lock(%s)", (LOCK,))
    for role in ROLES:
        name = sql.Identifier(role.name)
        if conn.execute("SELECT 1 FROM pg_roles WHERE rolname = %s", (role.name,)).fetchone() is None:
            conn.execute(sql.SQL("CREATE ROLE {}").format(name))
        verifier = conn.pgconn.encrypt_password(
            passwords[role.name].encode(), role.name.encode(), b"scram-sha-256"
        ).decode()
        conn.execute(
            sql.SQL(
                "ALTER ROLE {} WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION INHERIT {}"
                " CONNECTION LIMIT {} PASSWORD {}"
            ).format(
                name,
                sql.SQL("BYPASSRLS" if role.bypass_rls else "NOBYPASSRLS"),
                sql.Literal(role.connection_limit if limit_connections else -1),
                sql.Literal(verifier),
            )
        )
        conn.execute(sql.SQL("ALTER ROLE {} RESET ALL").format(name))
        for key, value in role.settings:
            conn.execute(sql.SQL("ALTER ROLE {} SET {} = {}").format(name, sql.Identifier(key), sql.Literal(value)))
        # Exactly the memberships listed: never, say, habits_app in
        # habits_owner (it could then SET ROLE to the owner).
        current = {
            group
            for (group,) in conn.execute(
                "SELECT g.rolname FROM pg_auth_members m JOIN pg_roles g ON g.oid = m.roleid"
                " JOIN pg_roles r ON r.oid = m.member WHERE r.rolname = %s",
                (role.name,),
            )
        }
        for group in sorted(current - set(role.member_of)):
            conn.execute(sql.SQL("REVOKE {} FROM {}").format(sql.Identifier(group), name))
        for group in sorted(set(role.member_of) - current):
            conn.execute(sql.SQL("GRANT {} TO {}").format(sql.Identifier(group), name))


# Schemas of the app's own (not PostgreSQL's). Used in queries with
# parameters, hence "%%" for LIKE's "%".
_OWN_SCHEMAS = "n.nspname NOT IN ('pg_catalog', 'information_schema') AND n.nspname NOT LIKE 'pg\\_%%'"
_RELATION_KINDS = {"r": "TABLE", "p": "TABLE", "v": "VIEW", "m": "MATERIALIZED VIEW", "f": "FOREIGN TABLE", "S": "SEQUENCE"}


def prepare_database(conn: psycopg.Connection) -> list[str]:
    """Owner, connections, ownership and the backup functions of the database
    ``conn`` is connected to (a superuser's, in a transaction; the caller
    commits). Returns what changed hands, for the log."""
    database = sql.Identifier(conn.execute("SELECT current_database()").fetchone()[0])
    owner = sql.Identifier(OWNER)
    conn.execute(sql.SQL("ALTER DATABASE {} OWNER TO {}").format(database, owner))
    # Nobody else may connect, and nobody may make temporary tables.
    conn.execute(sql.SQL("REVOKE ALL ON DATABASE {} FROM PUBLIC").format(database))
    conn.execute(
        sql.SQL("GRANT CONNECT ON DATABASE {} TO {}").format(
            database, sql.SQL(", ").join(sql.Identifier(name) for name in NAMES)
        )
    )

    moved: list[str] = []
    for (schema,) in conn.execute(
        "SELECT n.nspname FROM pg_namespace n JOIN pg_roles o ON o.oid = n.nspowner"
        f" WHERE {_OWN_SCHEMAS} AND o.rolname NOT IN (%s, 'pg_database_owner') ORDER BY 1",
        (OWNER,),
    ).fetchall():
        conn.execute(sql.SQL("ALTER SCHEMA {} OWNER TO {}").format(sql.Identifier(schema), owner))
        moved.append(f"schema {schema}")
    # Tables first: a table's change of owner takes its indexes and its own
    # sequences (users.id) along. Sequences of a column are skipped below.
    for schema, relation, kind in conn.execute(
        "SELECT n.nspname, c.relname, c.relkind FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace"
        f" JOIN pg_roles o ON o.oid = c.relowner WHERE {_OWN_SCHEMAS} AND o.rolname <> %s"
        " AND c.relkind IN ('r', 'p', 'v', 'm', 'f', 'S')"
        " AND NOT (c.relkind = 'S' AND EXISTS (SELECT 1 FROM pg_depend d WHERE d.classid = 'pg_class'::regclass"
        "   AND d.objid = c.oid AND d.deptype IN ('a', 'i')))"
        " ORDER BY c.relkind = 'S', 1, 2",
        (OWNER,),
    ).fetchall():
        conn.execute(
            sql.SQL("ALTER {} {} OWNER TO {}").format(
                sql.SQL(_RELATION_KINDS[kind]), sql.Identifier(schema, relation), owner
            )
        )
        moved.append(f"{_RELATION_KINDS[kind].lower()} {schema}.{relation}")
    for schema, function, arguments, kind in conn.execute(
        "SELECT n.nspname, p.proname, pg_get_function_identity_arguments(p.oid), p.prokind FROM pg_proc p"
        " JOIN pg_namespace n ON n.oid = p.pronamespace JOIN pg_roles o ON o.oid = p.proowner"
        f" WHERE {_OWN_SCHEMAS} AND o.rolname <> %s AND p.prokind IN ('f', 'p') ORDER BY 1, 2",
        (OWNER,),
    ).fetchall():
        conn.execute(
            sql.SQL("ALTER {} {}({}) OWNER TO {}").format(
                sql.SQL("PROCEDURE" if kind == "p" else "FUNCTION"),
                sql.Identifier(schema, function),
                sql.SQL(arguments),
                owner,
            )
        )
        moved.append(f"function {schema}.{function}")

    for function in BACKUP_FUNCTIONS:
        conn.execute(sql.SQL(f"GRANT EXECUTE ON FUNCTION pg_catalog.{function} TO {{}}").format(sql.Identifier(BACKUP)))
    return moved


def libpq(url: str) -> str:
    """A SQLAlchemy URL ("postgresql+psycopg://...") as libpq wants it."""
    return re.sub(r"^postgresql\+\w+://", "postgresql://", url)


def main() -> int:
    """The deploy's step before the migrations (deploy/docker-compose.yml, "migrate")."""
    admin = os.environ.get("HABITS_ADMIN_DATABASE_URL", "")
    missing = [env for env in PASSWORD_ENV.values() if not os.environ.get(env)]
    if not admin or missing:
        print(
            "[roles] HABITS_ADMIN_DATABASE_URL and every role's password are needed;"
            f" missing: {', '.join(missing) or 'HABITS_ADMIN_DATABASE_URL'}."
            " Run setup-server.sh on the server (deploy/README.md, 'Database roles').",
            file=sys.stderr,
        )
        return 2
    weak = [env for env in PASSWORD_ENV.values() if not re.fullmatch(r"[A-Za-z0-9]{24,}", os.environ[env])]
    if weak:
        print(
            f"[roles] {', '.join(weak)} must be at least 24 letters and digits (setup-server.sh makes them).",
            file=sys.stderr,
        )
        return 2
    passwords = {name: os.environ[env] for name, env in PASSWORD_ENV.items()}
    with psycopg.connect(libpq(admin), application_name="habits-roles") as conn:
        ensure_roles(conn, passwords)
        moved = prepare_database(conn)
    print(f"[roles] {', '.join(NAMES)}: up to date", flush=True)
    if moved:
        print(f"[roles] now owned by {OWNER}: {', '.join(moved)}", flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
