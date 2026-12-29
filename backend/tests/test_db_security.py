"""Database-level security: what each login may do, and row-level security
(app/db_roles.py, migration 0006, backend/AGENTS.md "Database security").

The point: even a route that forgets "WHERE user_id = ..." gets nothing of
another account's, because PostgreSQL itself refuses. The app's own filters
are bypassed here on purpose, with raw SQL inside real requests.
"""

import uuid
from datetime import date

import psycopg
import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient
from psycopg import errors
from sqlalchemy import text
from sqlalchemy.exc import DBAPIError, OperationalError

import devdb
from app import db, db_roles, models
from app.db import SessionLocal, act_as, engine
from app.deps import AuthDep, DbDep, WriteAuthDep
from app.main import _database_error
from app.security import new_session_token
from app.services.store import now_ms

from .conftest import DATABASE, EMAIL, PHONE_APP, OwnerSession, add_account, client_for, user_id

ACCOUNT_TABLES = (
    "sessions",
    "email_links",
    "mcp_connections",
    "oauth_codes",
    "categories",
    "groups",
    "habits",
    "entries",
    "day_notes",
    "journals",
    "journal_entries",
    "journal_prompts",
    "activity",
    "imports",
    "import_files",
)
TODAY = date.today().isoformat()


def libpq(url: str) -> str:
    return url.replace("postgresql+psycopg://", "postgresql://")


def fill(user: int, word: str) -> None:
    """One row of everything an account has, through the API (sync)."""
    phone = client_for(user, browser=False)
    category, habit, group = str(uuid.uuid4()), str(uuid.uuid4()), str(uuid.uuid4())
    journal, journal_entry, journal_prompt = str(uuid.uuid4()), str(uuid.uuid4()), str(uuid.uuid4())
    now = now_ms()
    reply = phone.post(
        "/api/sync",
        json={
            "cursor": 0,
            "changes": {
                "categories": [
                    {
                        "id": category,
                        "name": f"{word} category",
                        "start_time": "07:00",
                        "end_time": "08:00",
                        "icon": "sunrise",
                        "updated_at": now,
                    }
                ],
                "groups": [{"id": group, "name": f"{word} group", "updated_at": now}],
                "habits": [
                    {
                        "id": habit,
                        "category_id": category,
                        "group_id": group,
                        "name": f"{word} habit",
                        "kind": "check",
                        "schedule": [{"start": TODAY, "weekdays": 127}],
                        "start_date": TODAY,
                        "updated_at": now,
                    }
                ],
                "entries": [{"habit_id": habit, "day": TODAY, "value": 100, "note": f"{word} note", "updated_at": now}],
                "day_notes": [{"day": TODAY, "note": f"{word} day", "updated_at": now}],
                "journals": [{"id": journal, "name": f"{word} journal", "color": "blue", "position": 1, "updated_at": now}],
                "journal_prompts": [{"id": journal_prompt, "text": f"{word} prompt", "updated_at": now}],
                "journal_entries": [
                    {
                        "id": journal_entry,
                        "journal_id": journal,
                        "day": TODAY,
                        "entry_at": now,
                        "title": f"{word} title",
                        "body": f"{word} journal",
                        "mood": "good",
                        "tags": ["test"],
                        "habit_id": habit,
                        "updated_at": now,
                    }
                ],
            },
        },
    )
    assert reply.status_code == 200 and not reply.json()["rejected"], reply.text
    with OwnerSession() as db:
        db.add(
            models.EmailLink(
                token_hash=uuid.uuid4().hex * 2, user_id=user, purpose="reset", created_at=now, expires_at=now + 60_000
            )
        )
        db.add(
            models.McpConnection(
                id=str(uuid.uuid4()),
                user_id=user,
                kind="key",
                name=f"{word} key",
                token_prefix="hp_pat_test",
                token_hash=uuid.uuid4().hex * 2,
                created_at=now,
            )
        )
        db.add(
            models.OAuthCode(
                code_hash=uuid.uuid4().hex * 2,
                user_id=user,
                client_id="client-1",
                redirect_uri="https://example.com/cb",
                code_challenge="a" * 43,
                code_challenge_method="S256",
                connection_name=f"{word} app",
                permissions={"can_log_habits": True},
                created_at=now,
                expires_at=now + 60_000,
            )
        )
        db.add(models.Activity(user_id=user, at=now, kind="sign_in", device=f"{word} phone", ip="192.0.2.1"))
        done = str(uuid.uuid4())
        db.add(models.Import(user_id=user, id=done, state="failed", size=1, created_at=now, finished_at=now,
                             message=f"{word} message"))
        db.flush()
        db.add(models.ImportFile(user_id=user, import_id=done, content=f"{word} file".encode()))
        db.commit()


@pytest.fixture
def accounts() -> tuple[int, int]:
    """Account A (the tests' own) and account B, each with a row in every table."""
    a = user_id(EMAIL)
    b = add_account("b@example.com", "b's long password", "B")
    fill(a, "Alpha")
    fill(b, "Bravo")
    return a, b


def bearer(user: int) -> dict[str, str]:
    """A phone's headers for a new session of this account."""
    token, token_hash = new_session_token()
    now = now_ms()
    with OwnerSession() as db:
        db.add(
            models.AuthSession(
                id=str(uuid.uuid4()), user_id=user, token_hash=token_hash, device_name="Probe", platform="android",
                created_at=now, last_used_at=now, expires_at=now + 3_600_000,
            )
        )
        db.commit()
    return {"Authorization": f"Bearer {token}", **PHONE_APP}


def snapshot(user: int) -> dict[str, list]:
    """Everything of one account, as the owner sees it."""
    with OwnerSession() as db:
        found = {
            table: [tuple(row) for row in db.execute(text(f"SELECT * FROM {table} WHERE user_id = :u ORDER BY 1, 2"), {"u": user})]
            for table in ACCOUNT_TABLES
        }
        found["users"] = [tuple(row) for row in db.execute(text("SELECT * FROM users WHERE id = :u"), {"u": user})]
    return found


# A route that forgets every user condition: raw SQL, using the app's own
# sign-in check, as any future route would.
careless = FastAPI()


@careless.get("/read")
def read_everything(auth: AuthDep, db: DbDep) -> dict:
    seen = {table: sorted(set(db.scalars(text(f"SELECT user_id FROM {table}")))) for table in ACCOUNT_TABLES}
    seen["users"] = sorted(db.scalars(text("SELECT id FROM users")))
    seen["texts"] = sorted(db.scalars(text("SELECT name FROM habits UNION ALL SELECT note FROM entries")))
    db.commit()  # a request that commits halfway still acts for the same account
    seen["after_commit"] = sorted(set(db.scalars(text("SELECT user_id FROM habits"))))
    return seen


@careless.post("/write")
def write_everything(auth: WriteAuthDep, db: DbDep) -> dict:
    other = db.scalar(text("SELECT CAST(:a AS integer)"), {"a": careless.state.other})
    result = {
        "habits_renamed": db.execute(text("UPDATE habits SET name = 'Overwritten'")).rowcount,
        "notes_changed": db.execute(text("UPDATE day_notes SET note = 'Overwritten'")).rowcount,
        "journals_changed": db.execute(text("UPDATE journals SET name = 'Overwritten'")).rowcount,
        "journal_changed": db.execute(text("UPDATE journal_entries SET body = 'Overwritten'")).rowcount,
        "prompts_changed": db.execute(text("UPDATE journal_prompts SET text = 'Overwritten'")).rowcount,
        "imports_changed": db.execute(text("UPDATE imports SET message = 'Overwritten'")).rowcount,
        "files_removed": db.execute(text("DELETE FROM import_files")).rowcount,
        "names_changed": db.execute(text("UPDATE users SET display_name = 'Overwritten'")).rowcount,
        "sessions_removed": db.execute(
            text("DELETE FROM sessions WHERE token_hash <> (SELECT token_hash FROM sessions WHERE id = :me)"),
            {"me": auth.session.id},
        ).rowcount,
    }
    refused = {}
    for what, statement in {
        "a day note for the other account": "INSERT INTO day_notes (user_id, day, note, updated_at, rev, deleted)"
        " VALUES (:other, DATE '2026-01-01', 'planted', 1, 1, false)",
        "moving its own habit to the other account": "UPDATE habits SET user_id = :other",
        "moving its own journal to the other account": "UPDATE journals SET user_id = :other",
        "moving its own journal entry to the other account": "UPDATE journal_entries SET user_id = :other",
        "an import for the other account": "INSERT INTO imports (user_id, id, state, size, created_at)"
        " VALUES (:other, gen_random_uuid(), 'waiting', 1, 1)",
        "a file for the other account": "INSERT INTO import_files (user_id, import_id, content)"
        " VALUES (:other, gen_random_uuid(), 'planted')",
        "changing a file": "UPDATE import_files SET content = 'planted'",
        "giving its import to the other account": "UPDATE imports SET user_id = :other",
        "deleting an import": "DELETE FROM imports",
        "deleting the other account": "DELETE FROM users WHERE id = :other",
    }.items():
        savepoint = db.begin_nested()
        try:
            rows = db.execute(text(statement), {"other": other}).rowcount
            savepoint.commit()
            refused[what] = f"allowed ({rows} rows)"
        except DBAPIError as error:
            savepoint.rollback()
            refused[what] = type(error.orig).__name__
    result["refused"] = refused
    db.commit()
    return result


def test_a_route_without_a_user_condition_sees_only_its_own_account(accounts):
    a, b = accounts
    a_before = snapshot(a)
    seen = TestClient(careless, headers=bearer(b)).get("/read").json()
    for table in (*ACCOUNT_TABLES, "users", "after_commit"):
        assert seen[table] == [b], (table, seen[table])
    assert seen["texts"] == ["Bravo habit", "Bravo note"]
    assert snapshot(a) == a_before


def test_a_route_without_a_user_condition_changes_only_its_own_account(accounts):
    a, b = accounts
    a_before = snapshot(a)
    careless.state.other = a
    result = TestClient(careless, headers=bearer(b)).post("/write").json()
    assert result["habits_renamed"] == 1 and result["notes_changed"] == 1 and result["names_changed"] == 1
    assert result["journals_changed"] == 2 and result["journal_changed"] == 1 and result["prompts_changed"] == 1
    assert result["imports_changed"] == 1 and result["files_removed"] == 1
    assert result["sessions_removed"] == 1  # B's phone from fill(); A's devices are untouched
    assert result["refused"] == {
        # Row-level security's check on new rows.
        "a day note for the other account": "InsufficientPrivilege",
        # The API may not change user_id at all (column privileges).
        "moving its own habit to the other account": "InsufficientPrivilege",
        "moving its own journal to the other account": "InsufficientPrivilege",
        "moving its own journal entry to the other account": "InsufficientPrivilege",
        "an import for the other account": "InsufficientPrivilege",
        "a file for the other account": "InsufficientPrivilege",
        "changing a file": "InsufficientPrivilege",
        "giving its import to the other account": "InsufficientPrivilege",
        "deleting an import": "InsufficientPrivilege",
        # Invisible, so nothing to delete.
        "deleting the other account": "allowed (0 rows)",
    }
    assert snapshot(a) == a_before
    # And through the real API, A's data is all there.
    habits = client_for(a, browser=True).get("/api/habits").json()
    assert [h["name"] for h in habits] == ["Alpha habit"]


def test_no_account_named_means_no_rows(accounts):
    with SessionLocal() as db:
        for table in (*ACCOUNT_TABLES, "users"):
            assert db.scalar(text(f"SELECT count(*) FROM {table}")) == 0, table
        assert db.execute(text("UPDATE habits SET name = 'x'")).rowcount == 0
        with pytest.raises(Exception, match="row-level security"):
            db.execute(text("INSERT INTO day_notes (user_id, day, note, updated_at, rev, deleted)"
                            " VALUES (:a, DATE '2026-01-01', 'x', 1, 1, false)"), {"a": accounts[0]})


def test_the_account_lasts_one_transaction_on_a_connection(accounts):
    a, _ = accounts
    with engine.connect() as connection:
        connection.execute(text("SELECT set_config('habits.user_id', :a, true)"), {"a": str(a)})
        assert connection.scalar(text("SELECT count(*) FROM habits")) == 1
        connection.commit()
        # The same connection, the next transaction: nobody.
        assert connection.scalar(text("SELECT count(*) FROM habits")) == 0
        connection.rollback()
        # Even a value left at session level (no code does that) is replaced
        # when an app session starts its transaction.
        connection.exec_driver_sql(f"SET habits.user_id = '{a}'")
        connection.commit()
        with SessionLocal(bind=connection) as db:
            assert db.scalar(text("SELECT count(*) FROM habits")) == 0
        connection.exec_driver_sql("RESET habits.user_id")
        connection.commit()


def test_an_app_session_keeps_its_account_across_commits(accounts):
    a, b = accounts
    with SessionLocal() as db:
        act_as(db, b)
        assert db.scalars(text("SELECT user_id FROM habits")).all() == [b]
        db.commit()
        assert db.scalars(text("SELECT user_id FROM habits")).all() == [b]
        db.rollback()
        assert db.scalars(text("SELECT user_id FROM habits")).all() == [b]


def test_a_broken_account_setting_fails_instead_of_showing_rows(accounts):
    with engine.connect() as connection:
        connection.execute(text("SELECT set_config('habits.user_id', 'everyone', true)"))
        with pytest.raises(Exception, match="invalid input syntax"):
            connection.execute(text("SELECT count(*) FROM habits"))


# ---------------------------------------------------------------- the API's login can't change the layout


@pytest.mark.parametrize(
    "statement",
    [
        "CREATE TABLE planted (x integer)",
        "CREATE TEMP TABLE planted (x integer)",
        "CREATE SCHEMA planted",
        "CREATE FUNCTION planted() RETURNS integer LANGUAGE sql AS 'SELECT 1'",
        "CREATE VIEW planted AS SELECT 1",
        "ALTER TABLE habits ADD COLUMN planted integer",
        "ALTER TABLE habits DISABLE ROW LEVEL SECURITY",
        "DROP POLICY app_own_rows ON habits",
        "DROP TABLE day_notes",
        "TRUNCATE entries",
        "CREATE INDEX planted ON habits (name)",
        "SET ROLE habits_owner",
        "SELECT * FROM alembic_version",
        "SELECT * FROM housekeeping",
        "UPDATE users SET purged_rev = 0",
        "UPDATE habits SET kind = 'percent'",
        "DELETE FROM entries",
    ],
)
def test_the_api_login_is_refused(statement):
    with psycopg.connect(libpq(DATABASE.app_url), autocommit=True) as conn:
        with pytest.raises(errors.InsufficientPrivilege):
            conn.execute(statement)


def test_the_api_login_can_grant_nothing():
    with psycopg.connect(libpq(DATABASE.app_url), autocommit=True) as conn:
        conn.execute("GRANT SELECT ON habits TO PUBLIC")  # PostgreSQL only warns: "no privileges were granted"
    with OwnerSession() as db:
        assert db.scalar(text("SELECT has_table_privilege('habits_housekeeping', 'habits', 'INSERT')")) is False
        assert db.scalar(text(
            "SELECT count(*) FROM information_schema.table_privileges WHERE grantee = 'PUBLIC' AND table_schema = 'public'"
        )) == 0


def test_the_logins_have_only_their_attributes():
    with OwnerSession() as db:
        roles = {
            row.rolname: row
            for row in db.execute(text(
                "SELECT rolname, rolsuper, rolcreatedb, rolcreaterole, rolreplication, rolbypassrls,"
                " rolconnlimit, coalesce(rolconfig, '{}') AS config FROM pg_roles WHERE rolname LIKE 'habits\\_%'"
            ))
        }
        members = dict(db.execute(text(
            "SELECT r.rolname, array_agg(g.rolname ORDER BY g.rolname) FROM pg_auth_members m"
            " JOIN pg_roles g ON g.oid = m.roleid JOIN pg_roles r ON r.oid = m.member"
            " WHERE r.rolname LIKE 'habits\\_%' GROUP BY 1"
        )).all())
        owners = set(db.scalars(text(
            "SELECT DISTINCT pg_get_userbyid(relowner) FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace"
            " WHERE n.nspname IN ('public', 'gate', 'ops') UNION SELECT DISTINCT pg_get_userbyid(proowner) FROM pg_proc p"
            " JOIN pg_namespace n ON n.oid = p.pronamespace WHERE n.nspname IN ('public', 'gate')"
            " UNION SELECT pg_get_userbyid(nspowner) FROM pg_namespace WHERE nspname = 'gate'"
            " UNION SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname = current_database()"
        )))
        connect = set(db.scalars(text(
            "SELECT CASE a.grantee WHEN 0 THEN 'PUBLIC' ELSE pg_get_userbyid(a.grantee) END"
            " FROM pg_database d, aclexplode(d.datacl) a"
            " WHERE d.datname = current_database() AND a.privilege_type IN ('CONNECT', 'TEMPORARY')"
        )))
    assert set(roles) >= set(db_roles.NAMES)
    for name in db_roles.NAMES:
        role = roles[name]
        assert not (role.rolsuper or role.rolcreatedb or role.rolcreaterole or role.rolreplication), name
        assert role.rolbypassrls == (name in (db_roles.OWNER, db_roles.BACKUP)), name
    app = roles[db_roles.APP]
    assert set(app.config) == {"statement_timeout=10s", "idle_in_transaction_session_timeout=30s"}
    assert members == {db_roles.BACKUP: ["pg_read_all_data", "pg_read_all_settings"]}
    assert owners == {db_roles.OWNER}  # the API owns nothing, and neither does the superuser any more
    assert connect == set(db_roles.NAMES)  # no PUBLIC connections or temporary tables


def test_production_limits_the_connections_of_each_login():
    """The test server's logins have no limit (devdb.py): what production sets
    up is made here and taken back."""
    with psycopg.connect(devdb.server_url()) as conn:
        db_roles.ensure_roles(conn, db_roles.DEV_PASSWORDS)
        limits = dict(conn.execute("SELECT rolname, rolconnlimit FROM pg_roles WHERE rolname LIKE 'habits\\_%'"))
        conn.rollback()
    assert limits == {role.name: role.connection_limit for role in db_roles.ROLES}
    assert limits[db_roles.APP] == db_roles.APP_CONNECTIONS
    # Room for both API processes at their busiest (WEB_CONCURRENCY=2).
    assert db_roles.APP_CONNECTIONS >= 2 * (db.POOL_SIZE + db.POOL_OVERFLOW)


def test_the_database_keeps_the_api_logins_time_limits():
    # A connection made without the API's own options (app/db.py).
    with psycopg.connect(libpq(DATABASE.app_url)) as conn:
        assert conn.execute("SHOW statement_timeout").fetchone() == ("10s",)
        assert conn.execute("SHOW idle_in_transaction_session_timeout").fetchone() == ("30s",)


def test_every_table_with_account_data_has_forced_row_level_security():
    with OwnerSession() as db:
        with_user = set(db.scalars(text(
            "SELECT table_name FROM information_schema.columns WHERE table_schema = 'public' AND column_name = 'user_id'"
        )))
        forced = set(db.scalars(text(
            "SELECT relname FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind = 'r'"
            " AND relrowsecurity AND relforcerowsecurity"
        )))
        app_policies = set(db.scalars(text(
            "SELECT tablename FROM pg_policies WHERE schemaname = 'public' AND 'habits_app' = ANY(roles)"
        )))
    assert with_user == set(ACCOUNT_TABLES)
    assert forced == app_policies == {*ACCOUNT_TABLES, "users"}


def test_the_api_may_touch_only_these_tables():
    """A new table gets no privileges by accident; a test with this list
    makes adding them a deliberate step (migration 0006 has the details)."""
    with OwnerSession() as db:
        grants = {}
        for table, privilege in db.execute(text(
            "SELECT table_name, privilege_type FROM information_schema.table_privileges"
            " WHERE grantee = 'habits_app' AND table_schema = 'public'"
        )):
            grants.setdefault(table, set()).add(privilege)
        updatable = {}
        for table, column in db.execute(text(
            "SELECT table_name, column_name FROM information_schema.column_privileges"
            " WHERE grantee = 'habits_app' AND table_schema = 'public' AND privilege_type = 'UPDATE'"
        )):
            updatable.setdefault(table, set()).add(column)
        user_inserts = set(db.scalars(text(
            "SELECT column_name FROM information_schema.column_privileges"
            " WHERE grantee = 'habits_app' AND table_name = 'users' AND privilege_type = 'INSERT'"
        )))
    assert user_inserts == {
        "id", "email", "password_hash", "display_name", "created_at", "rev", "email_verified", "purged_rev",
        "sign_in_emails", "choose_password",
    }
    assert grants == {
        # INSERT on users is per column (below).
        "users": {"SELECT", "DELETE"},
        "sessions": {"SELECT", "INSERT", "DELETE"},
        "email_links": {"SELECT", "INSERT"},
        "mcp_connections": {"SELECT", "INSERT"},
        "oauth_codes": {"SELECT", "INSERT"},
        "oauth_clients": {"SELECT", "INSERT", "UPDATE"},
        "categories": {"SELECT", "INSERT"},
        "groups": {"SELECT", "INSERT"},
        "habits": {"SELECT", "INSERT"},
        "entries": {"SELECT", "INSERT"},
        "day_notes": {"SELECT", "INSERT"},
        "journals": {"SELECT", "INSERT"},
        "journal_entries": {"SELECT", "INSERT"},
        "journal_prompts": {"SELECT", "INSERT"},
        "deleted_account_sessions": {"SELECT", "INSERT"},
        "rate_limits": {"SELECT", "INSERT", "UPDATE", "DELETE"},
        "database_identity": {"SELECT"},
        # Recent activity: read and add its own account's (migration 0007).
        "activity": {"SELECT", "INSERT"},
        # Imports: a file is only ever added or removed whole (migration 0025).
        "imports": {"SELECT", "INSERT"},
        "import_files": {"SELECT", "INSERT", "DELETE"},
        # What it counts for the watchdog, its own starts, and the watchdog's
        # state for the detailed health check (app/health.py).
        "monitor_counts": {"SELECT", "INSERT", "UPDATE"},
        "process_starts": {"INSERT"},
        "alerts": {"SELECT"},
        "watchdog": {"SELECT"},
    }
    # Never user_id, never a key, never a habit's kind, never purged_rev.
    assert all("user_id" not in columns for columns in updatable.values())
    assert "kind" not in updatable["habits"] and "id" not in updatable["habits"]
    assert {"icon", "category_ids", "group_id"} <= updatable["habits"]
    assert {"name", "position", "updated_at", "rev", "deleted"} == updatable["groups"]
    assert {"end_time", "icon", "weekdays", "sound", "vibration"} <= updatable["categories"]
    assert "id" not in updatable["journals"] and "is_main" not in updatable["journals"]
    assert {"name", "color", "position", "updated_at", "rev", "deleted"} == updatable["journals"]
    assert "id" not in updatable["journal_entries"] and {"title", "body", "journal_id"} <= updatable["journal_entries"]
    assert "id" not in updatable["journal_prompts"] and "text" in updatable["journal_prompts"]
    assert updatable["users"] == {
        "email", "password_hash", "display_name", "created_at", "rev", "email_verified", "sign_in_emails",
        "choose_password",
    }
    # It may forget which devices it knows ("This wasn't me"), never rewrite what happened.
    assert updatable["activity"] == {"device_key"}
    # Where an import stands, never whose it is, when it came or who sent it.
    assert updatable["imports"] == {
        "state", "mode", "attempts", "started_at", "finished_at", "counts", "message", "answer"
    }
    assert "import_files" not in updatable


def test_the_way_in_before_sign_in_is_narrow():
    with OwnerSession() as db:
        functions = db.execute(text(
            "SELECT p.proname, p.prosecdef, p.proconfig, pg_get_userbyid(p.proowner) AS owner,"
            " array(SELECT CASE a.grantee WHEN 0 THEN 'PUBLIC' ELSE pg_get_userbyid(a.grantee) END"
            "       FROM aclexplode(p.proacl) a"
            "       WHERE a.privilege_type = 'EXECUTE' ORDER BY 1) AS callers"
            " FROM pg_proc p WHERE p.pronamespace = 'gate'::regnamespace ORDER BY 1"
        )).all()
        schema_users = set(db.scalars(text(
            "SELECT CASE a.grantee WHEN 0 THEN 'PUBLIC' ELSE pg_get_userbyid(a.grantee) END"
            " FROM pg_namespace n, aclexplode(n.nspacl) a"
            " WHERE n.nspname = 'gate' AND a.privilege_type = 'USAGE'"
        )))
    assert [f.proname for f in functions] == [
        "account_for_email",
        "imports_waiting",
        "link_account",
        "mcp_refresh_account",
        "mcp_token_account",
        "next_import",
        "oauth_code_account",
        "record_failed_sign_in",
        "remove_unconfirmed",
        "session_account",
        "sign_in_account",
    ]
    for f in functions:
        assert f.prosecdef and f.proconfig == ["search_path=pg_catalog, pg_temp"], f.proname
        assert f.owner == db_roles.OWNER and set(f.callers) == {db_roles.OWNER, db_roles.APP}, f.proname
    assert schema_users == {db_roles.OWNER, db_roles.APP}


def test_the_gate_answers_the_api_and_nobody_else():
    with psycopg.connect(libpq(DATABASE.app_url)) as conn:
        assert conn.execute("SELECT gate.session_account('no such token')").fetchone() == (None,)
    with psycopg.connect(libpq(DATABASE.housekeeping_url)) as conn:
        with pytest.raises(errors.InsufficientPrivilege):
            conn.execute("SELECT gate.session_account('no such token')")


def test_the_gate_says_whose_import_is_next_and_nothing_about_it(accounts):
    a, b = accounts
    with psycopg.connect(libpq(DATABASE.app_url)) as conn:
        assert conn.execute("SELECT * FROM gate.next_import()").fetchall() == []  # A's and B's are over
    waiting = str(uuid.uuid4())
    with OwnerSession() as db:
        db.add(models.Import(user_id=b, id=waiting, state="waiting", size=1, created_at=now_ms()))
        db.commit()
    with psycopg.connect(libpq(DATABASE.app_url)) as conn:
        asked = conn.execute("SELECT * FROM gate.next_import()")
        assert [column.name for column in asked.description] == ["user_id", "import_id"]
        assert [(user, str(key)) for user, key in asked.fetchall()] == [(b, waiting)]
        assert conn.execute("SELECT gate.imports_waiting()").fetchone() == (1,)
        # Knowing it shows nothing: that takes naming the account (app/db.py, act_as).
        assert conn.execute("SELECT count(*) FROM imports").fetchone() == (0,)
        assert conn.execute("SELECT count(*) FROM import_files").fetchone() == (0,)
    with psycopg.connect(libpq(DATABASE.housekeeping_url)) as conn:
        for function in ("next_import", "imports_waiting"):
            with pytest.raises(errors.InsufficientPrivilege):
                conn.execute(f"SELECT gate.{function}()")
            conn.rollback()


def test_an_imported_file_is_not_in_the_write_ahead_log_that_backups_are_made_of():
    with OwnerSession() as db:
        kept = dict(db.execute(text("SELECT relname, relpersistence FROM pg_class WHERE relname IN ('imports', 'import_files')")).all())
    assert kept == {"imports": "p", "import_files": "u"}


def test_the_gate_never_removes_a_confirmed_account(accounts):
    with SessionLocal() as db:
        assert db.scalar(text("SELECT gate.remove_unconfirmed(:e)"), {"e": EMAIL}) is False
        db.commit()
    assert user_id(EMAIL) is not None


# ---------------------------------------------------------------- the other logins


def test_the_housekeeping_login_sees_only_deletion_markers(accounts, phone):
    a, b = accounts
    habit = phone.get("/api/habits").json()[0]
    assert phone.delete(f"/api/habits/{habit['id']}").status_code == 204
    with psycopg.connect(libpq(DATABASE.housekeeping_url)) as conn:
        # A's deleted habit and its (now deleted) log; nothing live.
        assert conn.execute("SELECT count(*), bool_and(deleted) FROM habits").fetchone() == (1, True)
        assert conn.execute("SELECT count(*), bool_and(deleted) FROM entries").fetchone() == (1, True)
        assert conn.execute("SELECT count(*) FROM categories WHERE NOT deleted").fetchone() == (0,)
        assert conn.execute("SELECT count(*) FROM journals WHERE NOT deleted").fetchone() == (0,)
        assert conn.execute("SELECT count(*) FROM journal_entries WHERE NOT deleted").fetchone() == (0,)
        assert conn.execute("SELECT count(*) FROM journal_prompts WHERE NOT deleted").fetchone() == (0,)
        assert conn.execute("UPDATE habits SET name = 'x' WHERE NOT deleted").rowcount == 0
        assert conn.execute("DELETE FROM users WHERE email_verified").rowcount == 0  # only unconfirmed ones
        assert conn.execute("SELECT count(*) FROM users").fetchone() == (2,)  # to take each account's lock
        conn.rollback()
        for column in ("email", "password_hash", "display_name"):
            with pytest.raises(errors.InsufficientPrivilege):
                conn.execute(f"SELECT {column} FROM users")
            conn.rollback()
        for statement in ("SELECT token_hash FROM sessions", "SELECT ip FROM sessions", "SELECT token_hash FROM email_links",
                          "SELECT token_hash FROM mcp_connections", "SELECT code_hash FROM oauth_codes",
                          "SELECT * FROM rate_limits", "INSERT INTO habits SELECT * FROM habits",
                          "SELECT device_name FROM sessions", "SELECT detail FROM activity",
                          "UPDATE sessions SET expires_at = 0", "SELECT content FROM import_files",
                          "SELECT message FROM imports", "SELECT answer FROM imports", "SELECT device FROM imports",
                          "SELECT ip FROM imports", "UPDATE imports SET state = 'waiting'"):
            with pytest.raises(errors.InsufficientPrivilege):
                conn.execute(statement)
            conn.rollback()
        # Its device trim (migration 0018): it may only sign devices out, never back in,
        # and may only add "signed_out" to Recent activity.
        assert conn.execute("UPDATE sessions SET revoked_at = 1 WHERE revoked_at IS NULL").rowcount >= 1
        assert conn.execute("UPDATE sessions SET revoked_at = NULL").rowcount == 0
        conn.rollback()
        with pytest.raises(errors.InsufficientPrivilege):  # the WITH CHECK refuses bringing one back
            conn.execute("UPDATE sessions SET revoked_at = NULL WHERE revoked_at IS NULL")
        conn.rollback()
        conn.execute("INSERT INTO activity (user_id, at, kind, detail) VALUES (%s, 1, 'signed_out', 'x')", (a,))
        conn.rollback()
        with pytest.raises(errors.InsufficientPrivilege):
            conn.execute("INSERT INTO activity (user_id, at, kind, detail) VALUES (%s, 1, 'sign_in', 'x')", (a,))
        conn.rollback()


def test_a_failed_sign_in_can_only_be_added_through_the_gate(accounts):
    a, b = accounts
    with SessionLocal() as db:  # nobody named: the gate is the only way in
        for _ in range(2):
            db.execute(text("SELECT gate.record_failed_sign_in(:a, :at, '198.51.100.7', 'X', 'web')"),
                       {"a": a, "at": now_ms()})
        db.execute(text("SELECT gate.record_failed_sign_in(NULL, :at, '198.51.100.7', 'X', 'web')"), {"at": now_ms()})
        db.execute(text("SELECT gate.record_failed_sign_in(999999, :at, '198.51.100.7', 'X', 'web')"), {"at": now_ms()})
        db.commit()
    with OwnerSession() as db:
        failed = db.execute(text("SELECT user_id, count FROM activity WHERE kind = 'sign_in_failed'")).all()
    assert [tuple(row) for row in failed] == [(a, 2)]


def test_the_watchdog_login_sees_no_account_data(accounts):
    with psycopg.connect(libpq(DATABASE.watchdog_url)) as conn:
        conn.execute("SELECT * FROM monitor_counts")
        conn.execute("SELECT last_finished_at FROM housekeeping")
        conn.execute("INSERT INTO alerts (key, opened_at) VALUES ('probe', 1)")
        conn.execute("SELECT * FROM process_starts")
        conn.rollback()
        for statement in ("SELECT * FROM users", "SELECT id FROM users", "SELECT * FROM activity", "SELECT * FROM sessions",
                          "SELECT * FROM habits", "SELECT * FROM rate_limits", "DELETE FROM process_starts",
                          "SELECT removed FROM housekeeping", "CREATE TABLE planted (x integer)"):
            with pytest.raises(errors.InsufficientPrivilege):
                conn.execute(statement)
            conn.rollback()


def test_the_backup_login_reads_everything_and_changes_nothing(accounts):
    backup_url = DATABASE.app_url.replace("habits_app:habits_app@", "habits_backup:habits_backup@")
    with psycopg.connect(libpq(backup_url)) as conn:
        for table in (*ACCOUNT_TABLES, "users"):
            assert conn.execute(f"SELECT count(DISTINCT {'id' if table == 'users' else 'user_id'}) FROM {table}").fetchone() == (2,), table
        conn.execute("LOCK TABLE users, sessions, categories, habits, entries, day_notes IN SHARE MODE")
        conn.rollback()
        for statement in ("UPDATE users SET display_name = 'x'", "DELETE FROM day_notes", "TRUNCATE entries",
                          "INSERT INTO rate_limits VALUES ('k', 1, 1, 1, 1)", "CREATE TABLE planted (x integer)"):
            with pytest.raises(errors.InsufficientPrivilege):
                conn.execute(statement)
            conn.rollback()
        for function in db_roles.BACKUP_FUNCTIONS:
            assert conn.execute(f"SELECT has_function_privilege('pg_catalog.{function}', 'EXECUTE')").fetchone() == (True,)


# ---------------------------------------------------------------- indexes and errors


def test_indexes_serve_the_policies(accounts):
    """With sequential scans off, every account table is read through an index
    on its account column: the policy's condition can use one (a function the
    planner can't see into would leave a filter on a full scan)."""
    a, _ = accounts
    with engine.connect() as connection:
        connection.execute(text("SELECT set_config('habits.user_id', :a, true)"), {"a": str(a)})
        connection.exec_driver_sql("SET LOCAL enable_seqscan = off")
        for table, column in (*((t, "user_id") for t in ACCOUNT_TABLES), ("users", "id")):
            plan = "\n".join(connection.scalars(text(f"EXPLAIN SELECT * FROM {table}")))
            assert "Index" in plan and f"{column} = " in plan and "Seq Scan" not in plan, (table, plan)


def test_the_connection_limit_is_answered_busy():
    class Refused(Exception):
        sqlstate = "53300"  # too many connections for the role

    reply = _database_error(None, OperationalError("connect", {}, Refused()))  # type: ignore[arg-type]
    assert reply.status_code == 503 and reply.headers["retry-after"] == "5"
