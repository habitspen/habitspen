"""Alembic environment: migrations run as the owner of the tables, habits_owner
(HABITS_OWNER_DATABASE_URL), never as the API's login."""

from alembic import context

from app import models  # noqa: F401  (registers the tables on Base.metadata)
from app.db import Base, no_time_limits, owner_engine
from app.db_roles import OWNER

target_metadata = Base.metadata

# Columns the app no longer uses that stay in the database one more release:
# a failed deploy runs the previous release against the migrated tables, and
# it still reads them (expand now, contract later). A migration in the next
# release drops them; until then the model check (devdb.py
# check-migrations) leaves them alone.
RETIRED_COLUMNS = {("users", "pro_lifetime"), ("users", "pro_granted_until"), ("users", "pro_note")}


def include_object(obj, name, type_, reflected, compare_to) -> bool:
    return not (type_ == "column" and reflected and compare_to is None and (obj.table.name, name) in RETIRED_COLUMNS)

# Any fixed number: while one process migrates, another one (the server and the
# CLI starting together, say) waits here instead of racing it.
MIGRATION_LOCK = 7_461_002


def run_migrations_online() -> None:
    with owner_engine().connect() as connection:
        # Everything a migration makes belongs to whoever runs it. Only the
        # owner, so the API's login (and the superuser) never own a table.
        user = connection.exec_driver_sql("SELECT current_user").scalar()
        if user != OWNER:
            raise SystemExit(
                f"Migrations run as {OWNER}, not {user}: set HABITS_OWNER_DATABASE_URL (app/db_roles.py)."
            )
        context.configure(connection=connection, target_metadata=target_metadata, include_object=include_object)
        with context.begin_transaction():
            # The API's statement time limit (app/db.py) doesn't apply here.
            no_time_limits(connection)
            connection.exec_driver_sql(f"SELECT pg_advisory_xact_lock({MIGRATION_LOCK})")
            context.run_migrations()
        connection.commit()


run_migrations_online()
