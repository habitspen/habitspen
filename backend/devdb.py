"""The local PostgreSQL server for development and tests.

Run from the backend folder with the backend's Python (.venv\\Scripts\\python on Windows):

    python devdb.py start
        Start the server if it isn't running, give it the app's roles, and
        bring the "habits" database's tables up to date (the app never
        migrates by itself). `pnpm dev` does this for you.
    python devdb.py check-migrations
        What CI checks: migrate an empty database, then `alembic check`.
    python devdb.py new-migration "describe the change"
        Write the migration for a change to app/models.py (into alembic/versions/).
    python devdb.py temp -- COMMAND ...
        Run COMMAND with the HABITS_*DATABASE_URL settings pointing at a new,
        empty database, and drop that database afterwards.

The server is the Docker container described in compose.dev.yml (Docker Desktop
must be running), unless the environment variable HABITS_TEST_POSTGRES_URL
names another one. It must be a superuser connection to the "postgres"
database of a server you don't mind tests creating databases and roles on.

The roles are production's (app/db_roles.py): habits_owner owns the tables and
runs the migrations, the app logs in as habits_app, the housekeeping job as
habits_housekeeping, the watchdog as habits_watchdog. Here each password is the
role's name (DEV_PASSWORDS); the server only listens on this PC. The superuser
("habits") only sets things up.

temporary_database() is what the backend tests and the scripts/ runners use:
a new database with a random name, set up exactly like production's, dropped
afterwards. They never connect to the "habits" database that `pnpm dev` uses.

This file must not import the app's settings: it runs before they exist.
app/db_roles.py imports nothing from the app, so it is used here.
"""

import contextlib
import os
import random
import re
import secrets
import shutil
import socket
import subprocess
import sys
import time
from collections.abc import Iterator
from dataclasses import dataclass
from pathlib import Path
from urllib.parse import urlsplit, urlunsplit

HERE = Path(__file__).resolve().parent
COMPOSE_FILE = HERE / "compose.dev.yml"
# The superuser of compose.dev.yml, on the maintenance database "postgres".
DEV_SERVER = "postgresql://habits:habits@127.0.0.1:23174/postgres"
# The database `pnpm dev` uses (app/config.py's defaults point there).
DEV_DATABASE = "habits"
SERVER_ENV = "HABITS_TEST_POSTGRES_URL"

TEMP_PREFIX = "habits_tmp_"
TEMP_NAME = re.compile(rf"^{TEMP_PREFIX}(\d+)_[a-z0-9]+_[0-9a-f]+$")
# A temporary database left behind by a run that was killed is dropped by a
# later run once it is this old.
LEFTOVER_SECONDS = 6 * 3600


def _say(message: str) -> None:
    print(f"[devdb] {message}", flush=True)


def _libpq(url: str) -> str:
    """The same URL without SQLAlchemy's "+psycopg" driver part."""
    return re.sub(r"^postgresql\+\w+://", "postgresql://", url)


def _reachable(url: str) -> bool:
    import psycopg

    try:
        with psycopg.connect(_libpq(url), connect_timeout=3):
            return True
    except psycopg.OperationalError:
        return False


def ensure_running() -> None:
    """Start the local server (compose.dev.yml) unless it is already answering."""
    if _reachable(DEV_SERVER):
        return
    docker = shutil.which("docker")
    if docker is None:
        sys.exit(
            "[devdb] Docker was not found. The local database runs in Docker:\n"
            "        install Docker Desktop, start it, then try again."
        )
    _say("Starting the local PostgreSQL in Docker (the first time downloads it)...")
    result = subprocess.run(
        [docker, "compose", "-f", str(COMPOSE_FILE), "up", "--detach", "--wait"],
        capture_output=True,
        text=True,
    )
    if result.returncode != 0:
        detail = (result.stderr or result.stdout).strip()
        if re.search(r"daemon|docker_engine|pipe", detail, re.IGNORECASE):
            sys.exit("[devdb] Docker Desktop is not running. Start it, wait until it is ready, then try again.")
        sys.exit(f"[devdb] Could not start the local PostgreSQL:\n{detail}")
    for _ in range(60):
        if _reachable(DEV_SERVER):
            return
        time.sleep(0.5)
    sys.exit("[devdb] The local PostgreSQL started but does not accept connections.")


def free_port() -> int:
    """A port for a test server. Not one the system gives out itself (port 0):
    between asking for it and starting the server, any new connection of this
    computer, one to the database say, could be given the same."""
    for port in random.sample(range(20_000, 30_000), 200):
        with socket.socket() as sock:
            try:
                sock.bind(("127.0.0.1", port))
            except OSError:
                continue
            return port
    sys.exit("[devdb] No free port between 20000 and 30000.")


def server_url() -> str:
    """A superuser connection to a server where temporary databases may be created."""
    configured = os.environ.get(SERVER_ENV)
    if configured:
        return _libpq(configured)
    ensure_running()
    return DEV_SERVER


@dataclass(frozen=True)
class Database:
    """One database on the server and a login for each part of the app."""

    name: str
    admin_url: str  # the superuser: sets things up, nothing else
    owner_url: str  # habits_owner: migrations
    app_url: str  # habits_app: the API
    housekeeping_url: str  # habits_housekeeping: the clean-up job
    watchdog_url: str  # habits_watchdog: the watchdog

    @property
    def env(self) -> dict[str, str]:
        """The app's settings for this database (app/config.py)."""
        return {
            "HABITS_DATABASE_URL": self.app_url,
            "HABITS_HOUSEKEEPING_DATABASE_URL": self.housekeeping_url,
            "HABITS_OWNER_DATABASE_URL": self.owner_url,
            "HABITS_WATCHDOG_DATABASE_URL": self.watchdog_url,
        }


def database(server: str, name: str) -> Database:
    from app.db_roles import APP, DEV_PASSWORDS, HOUSEKEEPING, OWNER, WATCHDOG

    parts = urlsplit(server)

    def login(role: str | None) -> str:
        netloc = parts.netloc
        if role is not None:
            netloc = f"{role}:{DEV_PASSWORDS[role]}@{parts.netloc.rpartition('@')[2]}"
        return urlunsplit(parts._replace(scheme="postgresql+psycopg", netloc=netloc, path=f"/{name}"))

    return Database(name, login(None), login(OWNER), login(APP), login(HOUSEKEEPING), login(WATCHDOG))


def prepare(server: str, name: str) -> Database:
    """Give the server the app's roles (with the local passwords) and set the
    database up like production's: its owner, who may connect, and who owns
    what is in it (app/db_roles.py). Safe to repeat."""
    import psycopg

    from app import db_roles

    with psycopg.connect(server) as conn:  # the maintenance database: role changes take turns here
        db_roles.ensure_roles(conn, db_roles.DEV_PASSWORDS, limit_connections=False)
    target = database(server, name)
    with psycopg.connect(_libpq(target.admin_url)) as conn:
        moved = db_roles.prepare_database(conn)
    if moved and name == DEV_DATABASE:
        _say(f"The local database now belongs to {db_roles.OWNER} (it belonged to the superuser).")
    return target


def _drop_leftovers(conn) -> None:
    from psycopg import sql

    cutoff = time.time() - LEFTOVER_SECONDS
    names = conn.execute(
        "SELECT datname FROM pg_database WHERE datname LIKE %s", (TEMP_PREFIX + "%",)
    ).fetchall()
    for (name,) in names:
        match = TEMP_NAME.match(name)
        if match and int(match.group(1)) < cutoff:
            conn.execute(sql.SQL("DROP DATABASE IF EXISTS {} WITH (FORCE)").format(sql.Identifier(name)))


def migrate(target: Database) -> None:
    """Bring a database's tables up to date (alembic upgrade head, as habits_owner).

    The server never migrates by itself: production runs this as a separate
    deploy step, and locally devdb.py does it (`start`, temporary databases)."""
    result = subprocess.run(
        [sys.executable, "-m", "alembic", "upgrade", "head"],
        cwd=HERE,
        env={**os.environ, **target.env},
        capture_output=True,
        text=True,
    )
    if result.returncode != 0:
        sys.exit(f"[devdb] Migrating the database failed:\n{(result.stderr or result.stdout).strip()}")


@contextlib.contextmanager
def temporary_database(label: str = "test", migrated: bool = False) -> Iterator[Database]:
    """Create a new, empty database set up like production's; yield it
    (``.env`` holds the app's settings for it); drop it afterwards.

    With migrated=True the tables are created first (what the server expects)."""
    import psycopg
    from psycopg import sql

    label = re.sub(r"[^a-z0-9]", "", label.lower()) or "test"
    server = server_url()
    name = f"{TEMP_PREFIX}{int(time.time())}_{label}_{secrets.token_hex(4)}"
    with psycopg.connect(server, autocommit=True) as conn:
        _drop_leftovers(conn)
        # The same locale as production (deploy/docker-compose.yml): PostgreSQL's
        # own C.UTF-8, which doesn't depend on the operating system's libraries.
        conn.execute(
            sql.SQL(
                "CREATE DATABASE {} TEMPLATE template0 ENCODING 'UTF8' "
                "LOCALE_PROVIDER builtin BUILTIN_LOCALE 'C.UTF-8' LOCALE 'C.UTF-8'"
            ).format(sql.Identifier(name))
        )
    try:
        target = prepare(server, name)
        if migrated:
            migrate(target)
        yield target
    finally:
        with psycopg.connect(server, autocommit=True) as conn:
            # FORCE ends connections a crashed test or server left open.
            conn.execute(sql.SQL("DROP DATABASE IF EXISTS {} WITH (FORCE)").format(sql.Identifier(name)))


def _count_accounts(target: Database) -> int | None:
    """Accounts in the dev database, or None before its tables exist."""
    import psycopg

    with psycopg.connect(_libpq(target.admin_url), connect_timeout=3) as conn:
        if conn.execute("SELECT to_regclass('public.users')").fetchone()[0] is None:
            return None
        return conn.execute("SELECT count(*) FROM users").fetchone()[0]


def _run_in_temp(*commands: list[str], migrated: bool = False) -> int:
    with temporary_database("cli") as target:
        env = {**os.environ, **target.env}
        if migrated:
            commands = ([sys.executable, "-m", "alembic", "upgrade", "head"], *commands)
        for command in commands:
            code = subprocess.run(command, cwd=HERE, env=env).returncode
            if code != 0:
                return code
    return 0


def main(argv: list[str]) -> int:
    command, rest = (argv[0], argv[1:]) if argv else ("help", [])
    alembic = [sys.executable, "-m", "alembic"]
    if command == "start":
        ensure_running()
        if os.environ.get("HABITS_DATABASE_URL"):
            return 0  # the app is pointed elsewhere; nothing to check here
        # The roles, then the tables: the server doesn't migrate by itself.
        target = prepare(DEV_SERVER, DEV_DATABASE)
        migrate(target)
        if not _count_accounts(target):
            python = r".venv\Scripts\python" if os.name == "nt" else ".venv/bin/python"
            _say("The local database has no account yet. Create yours once, from the backend folder:")
            _say(f"    {python} -m app.cli create-user --email you@example.com")
        return 0
    if command == "check-migrations":
        return _run_in_temp([*alembic, "upgrade", "head"], [*alembic, "check"])
    if command == "new-migration" and len(rest) == 1:
        return _run_in_temp([*alembic, "revision", "--autogenerate", "-m", rest[0]], migrated=True)
    if command == "temp" and rest[:1] == ["--"] and len(rest) > 1:
        program, *args = rest[1:]
        # "python" means this Python (the backend's own); anything else is looked up.
        program = sys.executable if program in ("python", "python3") else shutil.which(program) or program
        return _run_in_temp([program, *args])
    print(__doc__)
    return 0 if command in ("help", "-h", "--help") else 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
