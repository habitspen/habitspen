"""Database connections, one login per job (app/db_roles.py).

- ``engine`` / ``SessionLocal``: the API, as habits_app. Row-level security
  (migration 0006) shows it only the rows of "the current account", which each
  request names with ``act_as`` once it knows who is asking (deps.py,
  gate.py). The name lasts one transaction at a time (``set_config`` with
  is_local), so a pooled connection never carries it into another request;
  ``_name_the_account`` names it again at the start of every transaction of the
  same request. No account named: no rows at all.
- ``housekeeping_engine`` / ``HousekeepingSession``: the clean-up job, as
  habits_housekeeping, which sees only deletion markers (app/housekeeping.py).
- ``owner_engine()``: migrations and the one-time SQLite copy, as habits_owner.
- ``watchdog_engine()``: the watchdog (app/watchdog.py), as habits_watchdog,
  which sees no account's data.
"""

from collections.abc import Iterator

from sqlalchemy import Engine, create_engine, event, text
from sqlalchemy.orm import DeclarativeBase, Session, sessionmaker
from sqlalchemy.pool import NullPool

from .config import get_settings


class Base(DeclarativeBase):
    pass


_settings = get_settings()
# Connections each API process keeps, and how many more it may open in a
# burst. The API's role allows two processes' worth (db_roles.APP_CONNECTIONS).
POOL_SIZE = 5
POOL_OVERFLOW = 10

engine = create_engine(
    _settings.database_url,
    # A database error's message never repeats the statement's values (a
    # password hash, a note): errors are logged and reported (app/logs.py).
    hide_parameters=True,
    # Replaces a pooled connection that died (e.g. PostgreSQL restarted) instead
    # of failing the request that picks it up.
    pool_pre_ping=True,
    pool_size=POOL_SIZE,
    max_overflow=POOL_OVERFLOW,
    connect_args={
        "application_name": "habits-api",
        # Time limits for every statement and for a transaction left idle, so
        # no request can keep the database busy for long. A cancelled statement
        # becomes a 503 "busy" reply (main.py). The role has the same limits of
        # its own (db_roles.py). Migrations, the one-time SQLite copy and the
        # housekeeping job lift them (no_time_limits).
        "options": (
            f"-c statement_timeout={_settings.statement_timeout_ms}"
            f" -c idle_in_transaction_session_timeout={_settings.idle_in_transaction_timeout_ms}"
        ),
    },
)


def no_time_limits(connection) -> None:
    """Lift the time limits until the current transaction ends (long one-off jobs)."""
    connection.exec_driver_sql("SET LOCAL statement_timeout = 0")
    connection.exec_driver_sql("SET LOCAL idle_in_transaction_session_timeout = 0")


# Transactions run at PostgreSQL's default isolation, READ COMMITTED. Two
# exceptions, both set up in deps.py: requests that only read see one snapshot
# (REPEATABLE READ), and changes to an account's data hold that account's lock
# (services/store.py explains why).
SessionLocal = sessionmaker(bind=engine, expire_on_commit=False, autoflush=True)


# ---------------------------------------------------------------- the current account

# The setting row-level security reads (habits_user_id() in migration 0006).
ACCOUNT_SETTING = "habits.user_id"
_ACCOUNT = "habits_account"
_SET_ACCOUNT = text(f"SELECT set_config('{ACCOUNT_SETTING}', :account, true)")


def _as_text(user_id: int | None) -> str:
    # Empty means nobody: habits_user_id() is then NULL, and no row matches.
    return "" if user_id is None else str(int(user_id))


def remember_account(db: Session, user_id: int | None) -> None:
    """Name the account for the rest of this session's transactions (the
    current one must already have it: ``act_as`` or gate.act_as_session)."""
    db.info[_ACCOUNT] = user_id


def act_as(db: Session, user_id: int | None) -> None:
    """From now on, until the request ends, the database shows this session
    only ``user_id``'s rows. Call it only once the caller has proved who they
    are (a session token, the password, an emailed link)."""
    remember_account(db, user_id)
    db.execute(_SET_ACCOUNT, {"account": _as_text(user_id)})


def current_account(db: Session) -> int | None:
    return db.info.get(_ACCOUNT)


@event.listens_for(SessionLocal, "after_begin")
def _name_the_account(session: Session, _transaction, connection) -> None:
    """Every transaction starts by naming its account, or nobody: a request
    that commits halfway (statistics, sign-in) keeps its account, and nothing
    left on a pooled connection can name someone else."""
    connection.execute(_SET_ACCOUNT, {"account": _as_text(session.info.get(_ACCOUNT))})


def get_db() -> Iterator[Session]:
    db = SessionLocal()
    try:
        yield db
    finally:
        db.close()


# ---------------------------------------------------------------- the other logins

# The housekeeping job runs every few minutes in a thread of each API process
# and needs two connections only while it runs (its lock and its work), so it
# keeps none between runs.
housekeeping_engine = create_engine(
    _settings.housekeeping_database_url,
    hide_parameters=True,
    poolclass=NullPool,
    connect_args={"application_name": "habits-housekeeping"},
)
HousekeepingSession = sessionmaker(bind=housekeeping_engine, expire_on_commit=False, autoflush=True)


def owner_engine() -> Engine:
    """The owner's login: migrations (alembic/env.py) and the SQLite copy."""
    return create_engine(
        get_settings().owner_database_url,
        hide_parameters=True,
        poolclass=NullPool,
        connect_args={"application_name": "habits-owner"},
    )


def watchdog_engine() -> Engine:
    """The watchdog's login: what the API counted, the parts' starts, the
    alerts' state (app/watchdog.py). One connection, briefly, each minute."""
    return create_engine(
        get_settings().watchdog_database_url,
        hide_parameters=True,
        poolclass=NullPool,
        connect_args={"application_name": "habits-watchdog", "connect_timeout": 5},
    )
