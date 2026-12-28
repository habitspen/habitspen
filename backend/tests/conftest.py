import contextlib
import email
import email.policy
import faulthandler
import os
import re
import shutil
import tempfile
import threading
import time
import uuid
from pathlib import Path

import devdb

# Point the app at a throwaway database before anything imports it. It is a
# new database on the local development server (or on the server named by
# HABITS_TEST_POSTGRES_URL), set up like production's and dropped when the
# tests end. The tests never connect to the database that `pnpm dev` uses.
# The app under test logs in as in production: the API as habits_app (which
# sees only the signed-in account's rows), the housekeeping job as
# habits_housekeeping (app/db_roles.py).
_database = contextlib.ExitStack()
DATABASE = _database.enter_context(devdb.temporary_database("pytest", migrated=True))
os.environ.update(DATABASE.env)
# Emails go to a folder of their own (app/mail.py), read back with sent().
MAIL_FOLDER = Path(tempfile.mkdtemp(prefix="habits-test-mail-"))
os.environ["HABITS_MAIL_PROVIDER"] = "folder"
os.environ["HABITS_MAIL_FOLDER"] = str(MAIL_FOLDER)
os.environ["HABITS_PUBLIC_URL"] = "https://habits.test"
# The housekeeping job runs only when a test calls it (app/housekeeping.py).
os.environ["HABITS_HOUSEKEEPING_EVERY_MINUTES"] = "0"

import pytest  # noqa: E402
from fastapi.testclient import TestClient  # noqa: E402
from sqlalchemy import create_engine, select, text, update  # noqa: E402
from sqlalchemy.orm import sessionmaker  # noqa: E402

from app import models  # noqa: E402
from app.db import SessionLocal, engine  # noqa: E402
from app.main import app  # noqa: E402
from app import import_jobs, monitor  # noqa: E402
from app.limits import reset_clean_up_timer  # noqa: E402
from app.routers import stats  # noqa: E402
from app.security import SESSION_COOKIE, hash_password, new_session_token  # noqa: E402
from app.services.store import now_ms  # noqa: E402

from . import ordered_reads  # noqa: E402

# Every read of several records must have a complete order (ordered_reads.py).
ordered_reads.watch(SessionLocal)

# The import thread (app/import_jobs.py) works when a file arrives, but doesn't
# look by itself for what a test left on purpose.
import_jobs.LOOK_EVERY_S = 3600

EMAIL = "me@example.com"
PASSWORD = "correct horse battery"
CSRF = {"X-Requested-With": "habits"}
# What the apps send with every request (app/versions.py).
WEB_APP = {"X-Habits-Client": "web/2.0.0"}
PHONE_APP = {"X-Habits-Client": "android/4.0.0+19"}


# The tests' own login for setting things up and looking at the result:
# the owner, which sees every account's rows (the app never uses it).
owner_engine = create_engine(DATABASE.owner_url, pool_size=2, connect_args={"application_name": "habits-tests"})
OwnerSession = sessionmaker(bind=owner_engine, expire_on_commit=False)


def pytest_sessionfinish(session, exitstatus):
    engine.dispose()
    owner_engine.dispose()
    _database.close()
    shutil.rmtree(MAIL_FOLDER, ignore_errors=True)


class Sent:
    """One email the server wrote to the mail folder."""

    def __init__(self, path: Path) -> None:
        message = email.message_from_bytes(path.read_bytes(), policy=email.policy.default)
        self.to = str(message["To"])
        self.subject = str(message["Subject"])
        self.text = message.get_body(preferencelist=("plain",)).get_content()
        self.html = message.get_body(preferencelist=("html",)).get_content()

    def token(self) -> str:
        """The secret of the link in this email (after the "#")."""
        match = re.search(r"https://habits\.test/[a-z-]+#([A-Za-z0-9_-]+)", self.text)
        assert match, self.text
        return match.group(1)

    def link(self) -> str:
        match = re.search(r"https://habits\.test/[a-z-]+#[A-Za-z0-9_-]+", self.text)
        assert match, self.text
        return match.group(0)

    def code(self) -> str:
        """The 6-digit code in this email (a password reset), on its own line."""
        match = re.search(r"^ {4}([0-9]{6})$", self.text, re.MULTILINE)
        assert match, self.text
        return match.group(1)


def reset_token(client, email: str, code: str | None = None) -> str:
    """The reset secret for the newest code emailed to this address (or the
    code given): what the apps get after "Forgot password?" and the code."""
    if code is None:
        code = [item for item in sent(email) if item.subject.endswith("code") or "code to secure" in item.subject][
            -1
        ].code()
    reply = client.post("/api/auth/password/code", json={"email": email, "code": code})
    assert reply.status_code == 200, reply.text
    return reply.json()["token"]


def without_id(body: dict) -> dict:
    """An error reply without its request id (app/observe.py), which differs
    on every request: for comparing what the apps read."""
    return {key: value for key, value in body.items() if key != "request_id"}


def sent(to: str | None = None) -> list[Sent]:
    """The emails sent since the test began, oldest first (optionally to one address)."""
    emails = [Sent(path) for path in sorted(MAIL_FOLDER.glob("*.eml"))]
    return [item for item in emails if to is None or item.to == to]


# Cache real Argon2id hashes per distinct plaintext test password for the
# duration of the pytest session so _clean() and add_account() don't recompute
# the exact same 64 MiB hash hundreds of times.
_PASSWORD_HASHES: dict[str, str] = {}


def _cached_password_hash(password: str) -> str:
    hashed = _PASSWORD_HASHES.get(password)
    if hashed is None:
        hashed = hash_password(password)
        _PASSWORD_HASHES[password] = hashed
    return hashed


_CLEAN_TABLES = ", ".join(
    model.__tablename__
    for model in (
        models.RateLimit,
        models.MonitorCount,
        models.ProcessStart,
        models.Alert,
        models.WatchdogRun,
        models.Housekeeping,
        models.DeletedAccountSession,
        models.ImportFile,
        models.Import,
        models.OAuthClient,
        models.OAuthCode,
        models.McpConnection,
        models.EmailLink,
        models.JournalEntry,
        models.JournalPrompt,
        models.Journal,
        models.Entry,
        models.DayNote,
        models.Habit,
        models.Category,
        models.AuthSession,
        models.User,
    )
)


def add_account(email: str, password: str, name: str = "") -> int:
    """Create an account directly in the database; returns its id."""
    now = now_ms()
    with OwnerSession() as db:
        user = models.User(
            email=email,
            password_hash=_cached_password_hash(password),
            display_name=name,
            created_at=now,
            rev=1,
        )
        db.add(user)
        db.flush()
        db.add(
            models.Journal(
                id=str(uuid.uuid4()),
                user_id=user.id,
                name="Journal",
                color="orange",
                is_main=True,
                position=0,
                updated_at=now,
                rev=1,
                deleted=False,
            )
        )
        db.commit()
    return user_id(email)


def user_id(email: str) -> int:
    with OwnerSession() as db:
        return db.scalar(select(models.User.id).where(models.User.email == email))


def _make_session_client(
    target_app,
    uid: int,
    *,
    browser: bool,
    device_name: str,
    raise_server_exceptions: bool,
) -> TestClient:
    token, token_hash = new_session_token()
    now = now_ms()
    with OwnerSession() as db:
        db.add(
            models.AuthSession(
                id=str(uuid.uuid4()),
                user_id=uid,
                token_hash=token_hash,
                device_name=device_name,
                platform="web" if browser else "android",
                user_agent="testclient",
                ip="127.0.0.1",
                created_at=now,
                last_used_at=now,
                expires_at=now + 24 * 3600 * 1000,
            )
        )
        db.commit()
    if browser:
        return TestClient(
            target_app,
            headers={**CSRF, **WEB_APP},
            cookies={SESSION_COOKIE: token},
            raise_server_exceptions=raise_server_exceptions,
        )
    return TestClient(
        target_app,
        headers={"Authorization": f"Bearer {token}", **PHONE_APP},
        raise_server_exceptions=raise_server_exceptions,
    )


def client_for(user_id: int, browser: bool) -> TestClient:
    """A client signed in with a session of its own, made directly in the
    database (no password check, so it's quick). A browser uses the cookie and
    the CSRF header; a phone uses its bearer token. A 500 comes back as a reply
    instead of an exception, so tests running threads can count them."""
    return _make_session_client(
        app,
        user_id,
        browser=browser,
        device_name="Test browser" if browser else "Test phone",
        raise_server_exceptions=False,
    )


@pytest.fixture(scope="session")
def _app():
    # The database was migrated when it was created (the server never migrates).
    with TestClient(app):
        yield app


def imports_idle(within: float = 30) -> None:
    """Wait until this process's import thread has nothing left to do."""
    give_up = time.monotonic() + within
    while import_jobs._wake.is_set() or not import_jobs._idle.is_set():
        if time.monotonic() > give_up:
            faulthandler.dump_traceback()
            pytest.fail(f"the import thread is still at work ({threading.enumerate()})")
        time.sleep(0.01)


@pytest.fixture(autouse=True)
def _clean(_app):
    if import_jobs._thread is None or not import_jobs._thread.is_alive():
        # Schemathesis starts and stops the app around its requests, and that
        # stops this process's import thread for everyone.
        import_jobs._wake.clear()
        import_jobs.start()
    imports_idle()  # an import left over from the test before
    reset_clean_up_timer()
    stats._cache.clear()
    monitor._pending.clear()  # counts not yet written (app/monitor.py)
    for path in MAIL_FOLDER.glob("*"):
        path.unlink()
    with OwnerSession() as db:
        # Every test starts with fresh rate-limit counters (app/limits.py),
        # and with nothing counted or alerted (app/monitor.py, app/watchdog.py).
        db.execute(text(f"TRUNCATE {_CLEAN_TABLES} CASCADE"))
        # A fresh database, as far as phones can tell (models.DatabaseIdentity).
        db.execute(text("UPDATE database_identity SET id = gen_random_uuid(), after_restore = 'resend'"))
        now = now_ms()
        user = models.User(
            email=EMAIL,
            password_hash=_cached_password_hash(PASSWORD),
            display_name="Me",
            created_at=now,
            rev=1,
        )
        db.add(user)
        db.flush()
        db.add(
            models.Journal(
                id=str(uuid.uuid4()),
                user_id=user.id,
                name="Journal",
                color="orange",
                is_main=True,
                position=0,
                updated_at=now,
                rev=1,
                deleted=False,
            )
        )
        db.commit()
    ordered_reads.taken()
    yield
    assert ordered_reads.taken() == [], "records read in no fixed order (tests/ordered_reads.py)"


@pytest.fixture
def anon(_app) -> TestClient:
    """A browser that is not signed in."""
    return TestClient(_app)


@pytest.fixture
def web(_app) -> TestClient:
    """A signed-in browser (cookie session) that sends the CSRF header."""
    return _make_session_client(
        _app,
        user_id(EMAIL),
        browser=True,
        device_name="Web browser",
        raise_server_exceptions=True,
    )


@pytest.fixture
def phone(_app) -> TestClient:
    """A signed-in mobile app (bearer token, no cookies)."""
    return _make_session_client(
        _app,
        user_id(EMAIL),
        browser=False,
        device_name="Pixel",
        raise_server_exceptions=True,
    )
