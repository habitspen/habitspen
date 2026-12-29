"""Self-service accounts (routers/account.py): every flow, its links, its limits,
and that no reply tells anyone whether an address has an account.

Emails are read back from the test mail folder (conftest.sent). Time is moved
by changing the stored times, as the links' clock is the database's.
"""

import json
import os
import subprocess
import sys
from pathlib import Path

import devdb
import psycopg
import pytest
from fastapi.testclient import TestClient
from sqlalchemy import func, select, update

from app import cli, housekeeping, limits, models
from app.config import get_settings
from app.main import app
from app.routers import account as account_routes
from app.services.store import now_ms

from .conftest import (
    CSRF,
    EMAIL,
    PASSWORD,
    PHONE_APP,
    WEB_APP,
    OwnerSession,
    add_account,
    client_for,
    reset_token,
    sent,
    user_id,
    without_id,
)

NEW = "new.person@example.com"
NEW_PASSWORD = "a brand new password"
OTHER_PASSWORD = "another fine password"
DAY_MS = 24 * 60 * 60 * 1000


@pytest.fixture
def client(_app) -> TestClient:
    """A browser that isn't signed in (the web app's pages for links)."""
    return TestClient(_app, headers={**CSRF, **WEB_APP})


def sign_up(client: TestClient, email: str = NEW, password: str = NEW_PASSWORD, name: str = "New"):
    return client.post("/api/auth/signup", json={"email": email, "password": password, "display_name": name})


def login(client: TestClient, email: str, password: str, platform: str = "web"):
    headers = PHONE_APP if platform == "android" else WEB_APP
    return client.post(
        "/api/auth/login", json={"email": email, "password": password, "platform": platform}, headers=headers
    )


def account(email: str) -> models.User | None:
    with OwnerSession() as db:
        return db.scalar(select(models.User).where(models.User.email == email))


def links(email: str) -> list[models.EmailLink]:
    with OwnerSession() as db:
        return list(
            db.scalars(
                select(models.EmailLink).join(models.User).where(models.User.email == email)
            ).all()
        )


def expire_links() -> None:
    with OwnerSession() as db:
        db.execute(update(models.EmailLink).values(expires_at=now_ms() - 1))
        db.commit()


class Clock:
    """The rate-limit clock, stopped when the test starts and moved forward
    only by wait() (never by real time: a slow CI machine once turned
    "1 minute" into "59 seconds")."""

    def __init__(self, monkeypatch) -> None:
        self.offset = 0
        start = limits.now_ms()
        monkeypatch.setattr(limits, "now_ms", lambda: start + self.offset)

    def wait(self, seconds: float) -> None:
        self.offset += int(seconds * 1000)


@pytest.fixture
def clock(monkeypatch) -> Clock:
    return Clock(monkeypatch)


@pytest.fixture
def setting():
    """Change a setting for one test."""
    settings = get_settings()
    saved = {}

    def change(name: str, value) -> None:
        saved.setdefault(name, getattr(settings, name))
        setattr(settings, name, value)

    yield change
    for name, value in saved.items():
        setattr(settings, name, value)


# ---------------------------------------------------------------- sign-up and confirming


def test_sign_up_confirm_then_sign_in(client):
    response = sign_up(client)
    assert response.status_code == 202, response.text
    assert response.json()["detail"].startswith("Check your email")
    assert account(NEW).email_verified is False

    # Not before confirming: the right password says why, and nothing more.
    refused = login(client, NEW, NEW_PASSWORD)
    assert refused.status_code == 403
    assert refused.json()["code"] == "email_unverified"
    assert login(client, NEW, "wrong password!").status_code == 401

    [email] = sent(NEW)
    assert email.subject == "Confirm your email for Habits Pen"
    assert email.link().startswith("https://habits.test/verify-email#")
    # No name: whoever typed this address in chose it (app/email_guard.py).
    assert email.text.startswith("Hi,\n") and "New" not in email.text
    confirmed = client.post("/api/auth/verify", json={"token": email.token()})
    assert confirmed.status_code == 200 and confirmed.json() == {"email": NEW}
    assert account(NEW).email_verified is True

    signed_in = login(client, NEW, NEW_PASSWORD)
    assert signed_in.status_code == 200
    assert signed_in.json()["user"]["display_name"] == "New"
    # ...and from a phone too.
    assert login(TestClient(app), NEW, NEW_PASSWORD, platform="android").status_code == 200


def test_display_name_is_optional(client):
    response = client.post("/api/auth/signup", json={"email": NEW, "password": NEW_PASSWORD})
    assert response.status_code == 202
    assert account(NEW).display_name == ""
    assert sent(NEW)[0].text.startswith("Hi,")


def test_a_used_confirmation_link_still_says_confirmed(client):
    """Mail programs that test links by opening them may use it first."""
    sign_up(client)
    token = sent(NEW)[0].token()
    assert client.post("/api/auth/verify", json={"token": token}).status_code == 200
    again = client.post("/api/auth/verify", json={"token": token})
    assert again.status_code == 200 and again.json() == {"email": NEW}


def test_an_expired_confirmation_link_and_a_new_one(client, clock):
    sign_up(client)
    old = sent(NEW)[0].token()
    expire_links()
    gone = client.post("/api/auth/verify", json={"token": old})
    assert gone.status_code == 410 and gone.json()["code"] == "link_gone"

    clock.wait(61)
    assert client.post("/api/auth/verify/resend", json={"email": NEW}).status_code == 202
    fresh = sent(NEW)[-1].token()
    assert fresh != old
    assert client.post("/api/auth/verify", json={"token": fresh}).status_code == 200
    # The used-up old one stays dead.
    assert client.post("/api/auth/verify", json={"token": old}).status_code == 410


def test_links_only_do_their_own_job(client):
    sign_up(client)
    token = sent(NEW)[0].token()
    for path, body in (
        ("/api/auth/password/reset", {"token": token, "new_password": OTHER_PASSWORD}),
        ("/api/auth/email/confirm", {"token": token}),
        ("/api/auth/delete/confirm", {"token": token}),
    ):
        assert client.post(path, json=body).status_code == 410, path
    assert account(NEW) is not None and account(NEW).email_verified is False


def test_signing_up_again_replaces_an_unconfirmed_sign_up(client, clock):
    # Option A: editing name or password within the 1-minute cooldown updates
    # the unconfirmed account silently and keeps the link already sent valid,
    # without sending a second email.
    first = sign_up(client, name="First")
    assert first.status_code == 202
    assert len(sent(NEW)) == 1
    second = sign_up(client, password=OTHER_PASSWORD, name="Second")
    assert second.status_code == 202
    assert "already sent" in second.json()["detail"]
    assert len(sent(NEW)) == 1
    assert account(NEW).display_name == "Second"

    # Once the 1-minute cooldown has elapsed, re-submitting an unconfirmed
    # sign-up sends a fresh confirmation email.
    other = "later@example.com"
    assert sign_up(client, email=other, name="One").status_code == 202
    assert len(sent(other)) == 1
    clock.wait(61)
    assert sign_up(client, email=other, name="Two").status_code == 202
    assert len(sent(other)) == 2


def confirm(client: TestClient, token: str, password: str | None = None):
    body = {"token": token} if password is None else {"token": token, "new_password": password}
    return client.post("/api/auth/verify", json=body)


@pytest.mark.parametrize(
    ("seconds", "which"), [(0, 0), (61, 0), (61, 1)], ids=["same minute", "later, first email", "later, second email"]
)
def test_who_opens_the_link_chooses_the_password_after_a_second_sign_up(client, clock, seconds, which):
    """Anyone can sign up with someone else's address, so neither password
    typed at a sign-up may become the account's without its reader's word."""
    sign_up(client, password=NEW_PASSWORD)
    clock.wait(seconds)
    assert sign_up(client, password=OTHER_PASSWORD).status_code == 202
    token = sent(NEW)[which].token()

    # The link alone confirms nothing, and stays usable.
    for _ in range(2):
        asked = confirm(client, token)
        assert asked.status_code == 409 and asked.json()["code"] == "password_needed"
    assert account(NEW).email_verified is False
    weak = confirm(client, token, "short")
    assert weak.status_code == 422 and weak.json()["code"] == "weak_password"
    assert login(client, NEW, OTHER_PASSWORD).status_code == 403

    chosen = "chosen by the reader of the email"
    done = confirm(client, token, chosen)
    assert done.status_code == 200 and done.json() == {"email": NEW}
    assert account(NEW).choose_password is False
    assert login(client, NEW, NEW_PASSWORD).status_code == 401
    assert login(client, NEW, OTHER_PASSWORD).status_code == 401
    assert login(client, NEW, chosen).status_code == 200

    # Every link of the account is used up: none sets another password.
    for email in sent(NEW):
        assert confirm(client, email.token(), OTHER_PASSWORD).status_code == 410
    assert login(client, NEW, chosen).status_code == 200


def test_a_new_link_asks_for_the_password_too(client, clock):
    sign_up(client)
    sign_up(client, password=OTHER_PASSWORD)
    clock.wait(61)
    assert client.post("/api/auth/verify/resend", json={"email": NEW}).status_code == 202
    assert confirm(client, sent(NEW)[-1].token()).json()["code"] == "password_needed"


def test_the_same_sign_up_sent_twice_changes_nothing(client, clock):
    sign_up(client)
    sign_up(client)
    clock.wait(61)
    sign_up(client)
    assert confirm(client, sent(NEW)[0].token()).status_code == 200
    assert login(client, NEW, NEW_PASSWORD).status_code == 200


def test_a_reset_code_settles_the_password_too(client, clock):
    sign_up(client)
    sign_up(client, password=OTHER_PASSWORD)
    clock.wait(61)
    client.post("/api/auth/password/forgot", json={"email": NEW})
    body = {"token": reset_token(client, NEW), "new_password": "chosen with the code"}
    assert client.post("/api/auth/password/reset", json=body).status_code == 204
    assert account(NEW).choose_password is False
    assert login(client, NEW, "chosen with the code").status_code == 200


@pytest.mark.parametrize("seconds", [0, 61])
def test_a_sign_up_never_replaces_an_account_confirmed_meanwhile(client, clock, monkeypatch, seconds):
    """The confirmation arrives after the sign-up looked the address up and
    before it has the account's row."""
    sign_up(client)
    clock.wait(seconds)
    real = account_routes.act_as

    def confirmed_just_before(db, account_id):
        with OwnerSession() as other:
            other.execute(update(models.User).where(models.User.email == NEW).values(email_verified=True))
            other.commit()
        real(db, account_id)

    monkeypatch.setattr(account_routes, "act_as", confirmed_just_before)
    late = sign_up(client, password=OTHER_PASSWORD, name="Late")
    monkeypatch.undo()
    assert late.status_code == 409 and late.json()["code"] == "email_taken"
    assert account(NEW).display_name == "New"
    assert login(client, NEW, NEW_PASSWORD).status_code == 200


def test_migration_0026_finds_accounts_already_signed_up_again():
    """Links sent before the update ask for the password too, where a later
    sign-up had replaced it."""
    with devdb.temporary_database("mig0026") as target:

        def alembic(*args):
            result = subprocess.run(
                [sys.executable, "-m", "alembic", *args],
                cwd=Path(__file__).parent.parent,
                env={**os.environ, **target.env},
                capture_output=True,
                text=True,
            )
            assert result.returncode == 0, result.stderr

        alembic("upgrade", "0025")
        with psycopg.connect(target.owner_url.replace("postgresql+psycopg://", "postgresql://")) as conn:
            for name, confirmed, created, link in (
                ("once", False, 1000, 1001),
                ("again", False, 2000, 1001),
                ("confirmed", True, 2000, 1001),
            ):
                conn.execute(
                    "WITH person AS (INSERT INTO users (email, password_hash, display_name, created_at, rev,"
                    " email_verified) VALUES (%s, 'x', '', %s, 0, %s) RETURNING id)"
                    " INSERT INTO email_links (token_hash, user_id, purpose, created_at, expires_at)"
                    " SELECT %s, id, 'verify', %s, 9000 FROM person",
                    (name, created, confirmed, name, link),
                )
            conn.commit()
            alembic("upgrade", "head")
            assert conn.execute("SELECT email FROM users WHERE choose_password").fetchall() == [("again",)]
            conn.commit()
            alembic("downgrade", "0025")
            assert conn.execute("SELECT count(*) FROM users").fetchone() == (3,)
            conn.commit()


def test_unconfirmed_accounts_go_after_seven_days(client):
    sign_up(client)
    with OwnerSession() as db:
        db.execute(
            update(models.User).where(models.User.email == NEW).values(created_at=now_ms() - 8 * DAY_MS)
        )
        db.commit()
    sign_up(client, email="someone.else@example.com")
    housekeeping.run()  # the hourly clean-up (app/housekeeping.py)
    assert account(NEW) is None
    assert account("someone.else@example.com") is not None
    assert account(EMAIL) is not None  # confirmed accounts are never touched


def test_resend_only_writes_to_addresses_waiting_for_it(client):
    for email in (EMAIL, "nobody@example.com"):
        response = client.post("/api/auth/verify/resend", json={"email": email})
        assert response.status_code == 202
    assert sent() == []


# ---------------------------------------------------------------- no reply tells


def test_sign_up_with_an_address_that_has_an_account(client):
    taken = sign_up(client, email=EMAIL, password=OTHER_PASSWORD)
    assert taken.status_code == 409
    assert taken.json()["code"] == "email_taken"
    assert "already exists" in taken.json()["detail"]
    assert sent(EMAIL) == []
    # The existing account is exactly as it was.
    assert login(client, EMAIL, PASSWORD).status_code == 200
    assert login(client, EMAIL, OTHER_PASSWORD).status_code == 401
    # Probing confirmed addresses still counts against the caller's IP limit
    # (4 tries before delays), without burning the owner's inbox email limit.
    rest = [sign_up(client, email=EMAIL, password=OTHER_PASSWORD).status_code for _ in range(4)]
    assert rest == [409, 409, 409, 429]
    assert sent(EMAIL) == []
    assert client.post("/api/auth/password/forgot", json={"email": EMAIL}).status_code == 202
    assert len(sent(EMAIL)) == 1


@pytest.mark.parametrize(
    "path",
    ["/api/auth/verify/resend", "/api/auth/password/forgot", "/api/auth/delete/request"],
)
def test_link_requests_answer_the_same_for_every_address(client, clock, path):
    sign_up(client, email="waiting@example.com")
    clock.wait(61)
    replies = {
        email: client.post(path, json={"email": email})
        for email in (EMAIL, "waiting@example.com", "nobody@example.com")
    }
    seen = {(r.status_code, r.text) for r in replies.values()}
    assert len(seen) == 1, seen
    assert next(iter(seen))[0] == 202


def test_email_change_answers_the_same_for_a_taken_address(_app):
    me = client_for(user_id(EMAIL), browser=True)
    add_account("taken@example.com", OTHER_PASSWORD)
    taken = me.post("/api/auth/email", json={"new_email": "taken@example.com", "password": PASSWORD})
    free = me.post("/api/auth/email", json={"new_email": "free@example.com", "password": PASSWORD})
    assert (taken.status_code, taken.json()) == (free.status_code, free.json()) and taken.status_code == 202
    # The old address hears about both, so its inbox can't tell them apart either.
    assert [e.subject for e in sent(EMAIL)] == ["Your Habits Pen email address is about to change"] * 2
    assert sent("taken@example.com")[0].subject == "About your Habits Pen account"
    assert sent("free@example.com")[0].subject == "Confirm your new email address for Habits Pen"


def test_a_wrong_password_reads_the_same_for_every_address(client):
    sign_up(client, email="waiting@example.com")
    replies = {
        email: login(client, email, "not the password")
        for email in (EMAIL, "waiting@example.com", "nobody@example.com")
    }
    # The same, apart from each reply's own request id.
    assert {(r.status_code, json.dumps(without_id(r.json()))) for r in replies.values()} == {
        (401, '{"detail": "Incorrect email or password"}')
    }


# ---------------------------------------------------------------- password reset


def code_reply(client, email: str, code: str):
    return client.post("/api/auth/password/code", json={"email": email, "code": code})


def wrong(code: str) -> str:
    """Another 6-digit code than this one."""
    return f"{(int(code) + 1) % 1_000_000:06d}"


def test_forgot_and_reset_password(client, web, phone):
    forgot = client.post("/api/auth/password/forgot", json={"email": EMAIL})
    assert forgot.status_code == 202
    assert "6-digit code" in forgot.json()["detail"]
    # (The phone's sign-in sent no new-device notice: those are off by default.)
    [email] = sent(EMAIL)
    code = email.code()
    assert email.subject == f"{code} is your Habits Pen code"
    assert code in email.html and "https://habits.test/reset-password" not in email.text
    assert "15 minutes" in email.text and "5 wrong tries" in email.text

    # The code is swapped for a reset secret, once.
    swapped = code_reply(client, f" {EMAIL.upper()} ", code)
    assert swapped.status_code == 200, swapped.text
    assert swapped.json()["email"] == EMAIL
    token = swapped.json()["token"]
    assert len(token) == 43
    assert code_reply(client, EMAIL, code).status_code == 400

    check = client.post("/api/auth/links/check", json={"token": token})
    assert check.json() == {"purpose": "reset", "email": EMAIL, "new_email": None}

    # A weak password leaves the secret usable.
    weak = client.post("/api/auth/password/reset", json={"token": token, "new_password": "short"})
    assert weak.status_code == 422 and weak.json()["code"] == "weak_password"

    done = client.post("/api/auth/password/reset", json={"token": token, "new_password": NEW_PASSWORD})
    assert done.status_code == 204
    # Every device signs in again (the owner's choice).
    assert web.get("/api/auth/me").status_code == 401
    assert phone.get("/api/auth/me").status_code == 401
    assert login(client, EMAIL, PASSWORD).status_code == 401
    assert login(client, EMAIL, NEW_PASSWORD).status_code == 200
    # Once only.
    again = client.post("/api/auth/password/reset", json={"token": token, "new_password": OTHER_PASSWORD})
    assert again.status_code == 410
    assert client.post("/api/auth/links/check", json={"token": token}).status_code == 410


def test_wrong_codes_count_and_the_last_one_ends_the_code(client, clock):
    client.post("/api/auth/password/forgot", json={"email": EMAIL})
    code = sent(EMAIL)[-1].code()
    answers = [code_reply(client, EMAIL, wrong(code)) for _ in range(5)]
    assert [reply.status_code for reply in answers] == [400] * 5
    assert {reply.json()["code"] for reply in answers} == {"code_wrong"}
    assert [reply.json()["detail"] for reply in answers[:4]] == [
        f"That code isn't right, or it ran out. {left} left." for left in ("4 tries", "3 tries", "2 tries", "1 try")
    ]
    assert answers[4].json()["detail"] == "That code isn't right, and that was the last try. Ask for a new code."
    # Even the right code doesn't work any more.
    gone = code_reply(client, EMAIL, code)
    assert gone.status_code == 410 and gone.json()["code"] == "code_gone"
    # A new code starts again (after the 1-minute per-email cooldown).
    clock.wait(61)
    assert client.post("/api/auth/password/forgot", json={"email": EMAIL}).status_code == 202
    assert code_reply(client, EMAIL, sent(EMAIL)[-1].code()).status_code == 200


def test_only_the_newest_code_works(client, clock):
    assert client.post("/api/auth/password/forgot", json={"email": EMAIL}).status_code == 202
    # An accidental second tap inside 1 minute is refused and keeps the first code valid.
    assert client.post("/api/auth/password/forgot", json={"email": EMAIL}).status_code == 429
    assert len(sent(EMAIL)) == 1
    clock.wait(61)
    assert client.post("/api/auth/password/forgot", json={"email": EMAIL}).status_code == 202
    first, second = (mail.code() for mail in sent(EMAIL))
    if first != second:
        assert code_reply(client, EMAIL, first).status_code == 400
    assert code_reply(client, EMAIL, second).status_code == 200


def test_reset_codes_run_out(client):
    client.post("/api/auth/password/forgot", json={"email": EMAIL})
    [code_row] = links(EMAIL)
    assert code_row.purpose == "reset_code"
    assert code_row.expires_at - code_row.created_at == 15 * 60 * 1000
    expire_links()
    reply = code_reply(client, EMAIL, sent(EMAIL)[0].code())
    assert reply.status_code == 400 and reply.json()["code"] == "code_wrong"
    assert login(client, EMAIL, PASSWORD).status_code == 200


def test_the_reset_secret_runs_out(client):
    client.post("/api/auth/password/forgot", json={"email": EMAIL})
    token = reset_token(client, EMAIL)
    reset_link = [link for link in links(EMAIL) if link.purpose == "reset"]
    assert len(reset_link) == 1 and reset_link[0].expires_at - reset_link[0].created_at == 30 * 60 * 1000
    expire_links()
    reply = client.post("/api/auth/password/reset", json={"token": token, "new_password": NEW_PASSWORD})
    assert reply.status_code == 410
    assert login(client, EMAIL, PASSWORD).status_code == 200


def test_codes_answer_the_same_with_or_without_an_account(client):
    """Unknown addresses count their tries and answer exactly like real ones."""
    client.post("/api/auth/password/forgot", json={"email": EMAIL})
    client.post("/api/auth/password/forgot", json={"email": "nobody@example.com"})
    code = sent(EMAIL)[-1].code()
    for _ in range(6):
        real = code_reply(client, EMAIL, wrong(code))
        unknown = code_reply(client, "nobody@example.com", wrong(code))
        assert (real.status_code, without_id(real.json())) == (unknown.status_code, without_id(unknown.json()))


def test_codes_are_checked_for_shape(client):
    for code in ("12345", "1234567", "12a456", "", "Ù¡Ù¢Ù£Ù¤Ù¥Ù¦"):
        assert code_reply(client, EMAIL, code).status_code == 422, code
    assert code_reply(client, "not an address", "123456").status_code == 422


def test_codes_that_dont_work_slow_the_address_down(client):
    """Like links: from one internet address, 20 free, then growing waits."""
    for n in range(20):
        email = f"person{n}@example.com"
        assert code_reply(client, email, "000000").status_code == 400
    slowed = code_reply(client, "person99@example.com", "000000")
    assert slowed.status_code == 429 and "codes that didn't work" in slowed.json()["detail"]


def test_a_reset_uses_up_every_other_link(client, web, clock):
    client.post("/api/auth/delete/request", json={"email": EMAIL})
    delete_token = sent(EMAIL)[0].token()
    assert web.post("/api/auth/email", json={"new_email": "moved-reset@example.com", "password": PASSWORD}).status_code == 202
    email_change_token = sent("moved-reset@example.com")[0].token()
    clock.wait(61)
    client.post("/api/auth/password/forgot", json={"email": EMAIL})
    token = reset_token(client, EMAIL)
    assert client.post("/api/auth/password/reset", json={"token": token, "new_password": NEW_PASSWORD}).status_code == 204
    assert client.post("/api/auth/delete/confirm", json={"token": delete_token}).status_code == 410
    assert client.post("/api/auth/email/confirm", json={"token": email_change_token}).status_code == 410
    assert account(EMAIL) is not None


def test_requesting_a_new_reset_code_ends_an_already_swapped_reset_token(client, clock):
    """Asking for a new reset code ends both the older 6-digit code and any
    30-minute reset secret already swapped from it."""
    assert client.post("/api/auth/password/forgot", json={"email": EMAIL}).status_code == 202
    first_token = reset_token(client, EMAIL)
    assert client.post("/api/auth/links/check", json={"token": first_token}).status_code == 200

    clock.wait(61)
    assert client.post("/api/auth/password/forgot", json={"email": EMAIL}).status_code == 202
    assert client.post("/api/auth/links/check", json={"token": first_token}).status_code == 410
    assert client.post("/api/auth/password/reset", json={"token": first_token, "new_password": NEW_PASSWORD}).status_code == 410

    # The newer code works cleanly.
    second_token = reset_token(client, EMAIL)
    assert client.post("/api/auth/password/reset", json={"token": second_token, "new_password": NEW_PASSWORD}).status_code == 204
    assert login(client, EMAIL, NEW_PASSWORD).status_code == 200


def test_a_reset_confirms_an_unconfirmed_address(client, clock):
    sign_up(client)
    clock.wait(61)
    client.post("/api/auth/password/forgot", json={"email": NEW})
    reset = sent(NEW)[-1]
    assert reset.subject.endswith("is your Habits Pen code")
    assert reset.text.startswith("Hi,\n")  # no typed-in name before the address is confirmed
    token = reset_token(client, NEW, reset.code())
    client.post("/api/auth/password/reset", json={"token": token, "new_password": OTHER_PASSWORD})
    assert login(client, NEW, OTHER_PASSWORD).status_code == 200


def test_links_and_codes_are_stored_only_as_hashes(client, clock):
    client.post("/api/auth/delete/request", json={"email": EMAIL})
    token = sent(EMAIL)[0].token()
    assert len(token) == 43
    clock.wait(61)
    client.post("/api/auth/password/forgot", json={"email": EMAIL})
    code = sent(EMAIL)[1].code()
    with OwnerSession() as db:
        rows = db.execute(select(models.EmailLink.__table__)).all()
    assert len(rows) == 2
    assert token not in repr(rows) and code not in repr(rows)
    assert all(len(row.token_hash) == 64 for row in rows)


# ---------------------------------------------------------------- email change


def test_change_email(web, phone):
    reply = web.post("/api/auth/email", json={"new_email": " New.Address@Example.com ", "password": PASSWORD})
    assert reply.status_code == 202, reply.text
    [notice] = [mail for mail in sent(EMAIL) if "about to change" in mail.subject]
    assert "new.address@example.com" in notice.text
    [confirm] = sent("new.address@example.com")
    assert confirm.link().startswith("https://habits.test/confirm-email#")

    anyone = TestClient(app)
    check = anyone.post("/api/auth/links/check", json={"token": confirm.token()})
    assert check.json() == {"purpose": "email_change", "email": EMAIL, "new_email": "new.address@example.com"}
    done = anyone.post("/api/auth/email/confirm", json={"token": confirm.token()})
    assert done.status_code == 200 and done.json() == {"email": "new.address@example.com"}

    # Devices stay signed in (the owner's choice) and see the new address.
    assert web.get("/api/auth/me").json()["email"] == "new.address@example.com"
    assert phone.get("/api/auth/me").status_code == 200
    assert sent(EMAIL)[-1].subject == "Your Habits Pen email address was changed"
    assert login(anyone, "new.address@example.com", PASSWORD).status_code == 200
    assert login(anyone, EMAIL, PASSWORD).status_code == 401
    assert anyone.post("/api/auth/email/confirm", json={"token": confirm.token()}).status_code == 410


def test_change_email_needs_the_password_and_a_new_valid_address(web):
    wrong = web.post("/api/auth/email", json={"new_email": "x@example.com", "password": "not it at all"})
    assert wrong.status_code == 400
    same = web.post("/api/auth/email", json={"new_email": EMAIL.upper(), "password": PASSWORD})
    assert same.status_code == 422
    for bad in ("no-at-sign", "a@b", "two@@example.com", "a b@example.com"):
        reply = web.post("/api/auth/email", json={"new_email": bad, "password": PASSWORD})
        assert reply.status_code == 422 and "valid email" in reply.json()["detail"], bad
    assert sent() == []


def test_change_email_to_a_taken_address_changes_nothing(web):
    add_account("taken@example.com", OTHER_PASSWORD)
    web.post("/api/auth/email", json={"new_email": "taken@example.com", "password": PASSWORD})
    assert links(EMAIL) == []  # no link at all, only the notice
    assert web.get("/api/auth/me").json()["email"] == EMAIL


def test_an_address_taken_after_the_request_is_refused_at_confirmation(web, client):
    web.post("/api/auth/email", json={"new_email": "race@example.com", "password": PASSWORD})
    token = sent("race@example.com")[0].token()
    add_account("race@example.com", OTHER_PASSWORD)
    refused = client.post("/api/auth/email/confirm", json={"token": token})
    assert refused.status_code == 409 and refused.json()["code"] == "email_taken"
    assert web.get("/api/auth/me").json()["email"] == EMAIL


def test_an_unconfirmed_sign_up_doesnt_block_an_email_change(web, client, clock):
    sign_up(client, email="squat@example.com")
    clock.wait(61)
    web.post("/api/auth/email", json={"new_email": "squat@example.com", "password": PASSWORD})
    token = sent("squat@example.com")[-1].token()
    assert client.post("/api/auth/email/confirm", json={"token": token}).status_code == 200
    assert web.get("/api/auth/me").json()["email"] == "squat@example.com"
    assert account("squat@example.com").id == user_id("squat@example.com")


def test_changing_the_password_cancels_an_email_change(web, client):
    web.post("/api/auth/email", json={"new_email": "elsewhere@example.com", "password": PASSWORD})
    token = sent("elsewhere@example.com")[0].token()
    changed = web.post("/api/auth/password", json={"current_password": PASSWORD, "new_password": NEW_PASSWORD})
    assert changed.status_code == 204
    assert client.post("/api/auth/email/confirm", json={"token": token}).status_code == 410


# ---------------------------------------------------------------- deletion


def owned_rows(account_id: int) -> int:
    with OwnerSession() as db:
        total = db.scalar(select(func.count()).select_from(models.User).where(models.User.id == account_id))
        for model in (models.AuthSession, models.Category, models.Habit, models.Entry, models.DayNote, models.EmailLink):
            total += db.scalar(select(func.count()).select_from(model).where(model.user_id == account_id))
        return total


def fill(web) -> None:
    category = web.post("/api/categories", json={"name": "Health", "color": "red"}).json()
    habit = web.post(
        "/api/habits",
        json={"name": "Walk", "kind": "check", "start_date": "2026-03-02", "category_id": category["id"]},
    ).json()
    web.put(f"/api/entries/{habit['id']}/2026-03-02", json={"value": 100, "note": "a note"})
    web.put("/api/days/2026-03-02/note", json={"note": "a day note"})


def test_delete_account_in_the_app(web, phone):
    fill(web)
    me = user_id(EMAIL)
    web.post("/api/auth/password/forgot", json={"email": EMAIL})  # an open link goes too
    assert owned_rows(me) > 6

    wrong = web.post("/api/auth/delete", json={"password": "not the password"})
    assert wrong.status_code == 400
    assert owned_rows(me) > 6

    done = web.post("/api/auth/delete", json={"password": PASSWORD})
    assert done.status_code == 204
    assert "habits_session=" in done.headers["set-cookie"]  # this browser's cookie is cleared
    assert owned_rows(me) == 0
    assert sent(EMAIL)[-1].subject == "Your Habits Pen account was deleted"

    # The phone hears that the account is gone, so it removes its copy.
    gone = phone.post("/api/sync", json={"cursor": 0})
    assert gone.status_code == 401
    assert without_id(gone.json()) == {
        "detail": "This account was deleted, so its data was removed from the server.",
        "code": "account_deleted",
    }
    # The address is free again.
    assert sign_up(TestClient(app), email=EMAIL).status_code == 202
    assert sent(EMAIL)[-1].subject == "Confirm your email for Habits Pen"


def test_a_signed_out_device_is_not_told_about_the_deletion(web, phone):
    """Only devices still signed in get "account deleted"; a token signed out
    before is just signed out (nothing more about the account is kept)."""
    phone_token = phone.headers["Authorization"]
    phone.post("/api/auth/logout")
    web.post("/api/auth/delete", json={"password": PASSWORD})
    reply = TestClient(app, headers={"Authorization": phone_token, **PHONE_APP}).get("/api/auth/me")
    assert reply.status_code == 401 and "code" not in reply.json()


def test_delete_account_from_the_public_page(client, phone):
    fill(client_for(user_id(EMAIL), browser=True))
    me = user_id(EMAIL)
    assert client.post("/api/auth/delete/request", json={"email": EMAIL}).status_code == 202
    [email] = sent(EMAIL)
    assert email.subject == "Delete your Habits Pen account"
    assert email.link().startswith("https://habits.test/delete-account#")
    token = email.token()

    check = client.post("/api/auth/links/check", json={"token": token})
    assert check.json()["purpose"] == "delete"
    assert owned_rows(me) > 0  # nothing happens until the final button

    done = client.post("/api/auth/delete/confirm", json={"token": token})
    assert done.status_code == 200 and done.json() == {"email": EMAIL}
    assert owned_rows(me) == 0
    assert phone.get("/api/auth/me").json()["code"] == "account_deleted"
    assert client.post("/api/auth/delete/confirm", json={"token": token}).status_code == 410


def test_deletion_links_run_out(client):
    client.post("/api/auth/delete/request", json={"email": EMAIL})
    [link] = links(EMAIL)
    assert link.expires_at - link.created_at == 60 * 60 * 1000
    expire_links()
    assert client.post("/api/auth/delete/confirm", json={"token": sent(EMAIL)[0].token()}).status_code == 410
    assert account(EMAIL) is not None


def test_deleted_accounts_device_hashes_are_kept_90_days(web, phone):
    with OwnerSession() as db:
        db.add(models.DeletedAccountSession(token_hash="0" * 64, deleted_at=now_ms() - 91 * DAY_MS))
        db.add(models.DeletedAccountSession(token_hash="1" * 64, deleted_at=now_ms() - 89 * DAY_MS))
        db.commit()
    web.post("/api/auth/delete", json={"password": PASSWORD})
    housekeeping.run()  # the hourly clean-up removes the old ones (app/housekeeping.py)
    with OwnerSession() as db:
        kept = set(db.scalars(select(models.DeletedAccountSession.token_hash)).all())
    assert "0" * 64 not in kept and "1" * 64 in kept
    assert len(kept) == 3  # the 89-day one, and this account's browser and phone


# ---------------------------------------------------------------- passwords


@pytest.mark.parametrize(
    ("password", "reason"),
    [
        ("short", "Use at least 8 characters."),
        (NEW, "email address"),
        ("new.person", "email address"),
    ],
)
def test_weak_passwords_are_refused_everywhere(client, web, password, reason):
    reply = sign_up(client, password=password)
    assert reply.status_code == 422 and reason in reply.json()["detail"], reply.text
    assert account(NEW) is None and sent() == []
    if password in (NEW, "new.person"):
        return  # those are only weak for that address
    change = web.post("/api/auth/password", json={"current_password": PASSWORD, "new_password": password})
    assert change.status_code == 422 and reason in change.json()["detail"]


@pytest.mark.parametrize("password", ["password1", "Qwerty123", "  iloveyou12  "])
def test_common_passwords_are_allowed(client, web, password):
    """There is no list of common passwords (the owner's choice, 15 Dec 2026):
    eight characters that aren't the email address are enough."""
    assert sign_up(client, password=password).status_code == 202
    change = web.post("/api/auth/password", json={"current_password": PASSWORD, "new_password": password})
    assert change.status_code == 204, change.text


def test_a_weak_new_password_doesnt_count_as_a_wrong_guess(web):
    for _ in range(6):
        web.post("/api/auth/password", json={"current_password": PASSWORD, "new_password": "short"})
    ok = web.post("/api/auth/password", json={"current_password": PASSWORD, "new_password": NEW_PASSWORD})
    assert ok.status_code == 204


def test_invalid_addresses_are_refused_at_sign_up(client):
    for bad in ("", "plain", "a@b", "@example.com", "a@.com", "a@example."):
        reply = sign_up(client, email=bad)
        assert reply.status_code == 422, bad
    assert sent() == []


def test_invisible_characters_in_email_are_refused(client, web):
    invisible = (
        "user\u200b@example.com",
        "\u200buser@example.com",
        "user@example.com\u200b",
        "user\u200c@example.com",
        "user\u200d@example.com",
        "user\ufeff@example.com",
        "user\u00ad@example.com",
        "user\u202e@example.com",
        "user\u2060@example.com",
        "user\u00a0@example.com",
        "\u00a0user@example.com",
        "user\u3164@example.com",
        "user\u2800@example.com",
        "user\u034f@example.com",
        "user\ufe0f@example.com",
        "user\x07@example.com",
        "user\r\n@example.com",
        "user@example.com\r\n",
        "\tuser@example.com",
    )
    for bad in invisible:
        r_signup = sign_up(client, email=bad)
        assert r_signup.status_code == 422 and "valid email" in r_signup.json()["detail"], repr(bad)
        assert client.post("/api/auth/verify/resend", json={"email": bad}).status_code == 422, repr(bad)
        assert client.post("/api/auth/password/forgot", json={"email": bad}).status_code == 422, repr(bad)
        assert client.post("/api/auth/password/code", json={"email": bad, "code": "123456"}).status_code == 422, repr(bad)
        assert client.post("/api/auth/delete/request", json={"email": bad}).status_code == 422, repr(bad)
        assert web.post("/api/auth/email", json={"new_email": bad, "password": PASSWORD}).status_code == 422, repr(bad)
        assert login(client, bad, PASSWORD).status_code == 422, repr(bad)
    with pytest.raises(SystemExit, match="valid email"):
        cli.create_user("user\u200b@example.com", "Name", NEW_PASSWORD)
    assert sent() == []
    # Ordinary surrounding ASCII spaces and international letters keep working.
    assert login(client, f"  {EMAIL.upper()}  ", PASSWORD).status_code == 200
    assert sign_up(client, email="jos\u00e9@example.com").status_code == 202


# ---------------------------------------------------------------- limits


@pytest.mark.parametrize("email", [EMAIL, "nobody@example.com"])
def test_emails_to_one_address_are_limited(client, clock, email):
    """One email, then a 1-minute growing cooldown (1m -> 2m -> ...), for an
    address with an account and one without alike."""
    first = client.post("/api/auth/password/forgot", json={"email": email})
    assert first.status_code == 202
    immediate = client.post("/api/auth/password/forgot", json={"email": email})
    assert immediate.status_code == 429
    assert "1 minute" in immediate.json()["detail"]
    if email == EMAIL:
        assert len(sent(EMAIL)) == 1
    clock.wait(61)
    second = client.post("/api/auth/password/forgot", json={"email": email})
    assert second.status_code == 202
    third = client.post("/api/auth/password/forgot", json={"email": email})
    assert third.status_code == 429
    assert "2 minutes" in third.json()["detail"]
    if email == EMAIL:
        assert len(sent(EMAIL)) == 2


def test_emails_to_one_address_count_across_kinds(client):
    codes = [
        client.post(path, json={"email": EMAIL}).status_code
        for path in ("/api/auth/password/forgot", "/api/auth/delete/request", "/api/auth/verify/resend")
    ]
    assert codes == [202, 429, 429]
    assert len(sent(EMAIL)) == 1


def test_sign_ups_from_one_address_are_limited(client):
    codes = [sign_up(client, email=f"person{i}@example.com").status_code for i in range(6)]
    assert codes == [202] * 4 + [429] * 2
    refused = sign_up(client, email="late@example.com")
    assert "Try again in" in refused.json()["detail"]
    assert refused.headers["Retry-After"]


def test_email_requests_from_one_address_are_limited(client):
    """Five link/code requests from one IP across different addresses, then a
    growing delay (tightened from 10 to 5 on 25 November 2026)."""
    paths = [
        "/api/auth/password/forgot",
        "/api/auth/verify/resend",
        "/api/auth/delete/request",
        "/api/auth/password/forgot",
        "/api/auth/verify/resend",
        "/api/auth/password/forgot",
    ]
    codes = [client.post(path, json={"email": f"req{i}@example.com"}).status_code for i, path in enumerate(paths)]
    assert codes == [202] * 5 + [429]
    refused = client.post("/api/auth/password/forgot", json={"email": "req99@example.com"})
    assert refused.status_code == 429
    assert "1 minute" in refused.json()["detail"]
    assert refused.headers["Retry-After"]


def test_wrong_links_are_limited(client):
    codes = [client.post("/api/auth/verify", json={"token": "y" * 43}).status_code for _ in range(22)]
    assert codes[:20] == [410] * 20 and 429 in codes[20:]


def test_changing_email_and_deleting_share_the_password_limit(web):
    codes = [
        web.post("/api/auth/delete", json={"password": f"guess {i}"}).status_code for i in range(3)
    ] + [web.post("/api/auth/email", json={"new_email": "x@example.com", "password": "guess"}).status_code]
    assert codes == [400, 400, 400, 429]
    assert account(EMAIL) is not None


# ---------------------------------------------------------------- server settings


def test_without_email_the_email_routes_say_so(client, web, setting):
    setting("mail_provider", "off")
    assert client.get("/api/auth/features").json() == {"signup": False, "email": False}
    for path, body in (
        ("/api/auth/signup", {"email": NEW, "password": NEW_PASSWORD}),
        ("/api/auth/verify/resend", {"email": NEW}),
        ("/api/auth/password/forgot", {"email": EMAIL}),
        ("/api/auth/delete/request", {"email": EMAIL}),
    ):
        reply = client.post(path, json=body)
        assert reply.status_code == 503 and reply.json()["code"] == "mail_off", path
    reply = web.post("/api/auth/email", json={"new_email": "x@example.com", "password": PASSWORD})
    assert reply.status_code == 503
    # Deleting from inside the app needs no email.
    assert web.post("/api/auth/delete", json={"password": PASSWORD}).status_code == 204
    assert account(EMAIL) is None


def test_sign_up_can_be_closed(client, setting):
    assert client.get("/api/auth/features").json() == {"signup": True, "email": True}
    setting("signup_open", False)
    assert client.get("/api/auth/features").json() == {"signup": False, "email": True}
    reply = sign_up(client)
    assert reply.status_code == 403 and reply.json()["code"] == "signup_closed"
    # Everything else still works.
    assert client.post("/api/auth/password/forgot", json={"email": EMAIL}).status_code == 202


# ---------------------------------------------------------------- emails


def test_emails_are_plain_and_their_links_hide_the_secret(client):
    sign_up(client, name="<b>Ann</b>")
    [email] = sent(NEW)
    # The secret is after "#", which browsers never send to a server.
    assert "?" not in email.link()
    # A name typed at sign-up never reaches the address before it is confirmed.
    assert "Ann" not in email.html and "Ann" not in email.text
    add_account("ann@example.com", PASSWORD, "<b>Ann</b>")
    assert client.post("/api/auth/password/forgot", json={"email": "ann@example.com"}).status_code == 202
    [reset] = sent("ann@example.com")
    assert "&lt;b&gt;Ann&lt;/b&gt;" in reset.html and "<b>Ann</b>" not in reset.html
    assert email.link() in email.html
    assert "doesn't receive replies" in email.text


# ---------------------------------------------------------------- the command line


def test_command_line_accounts_are_confirmed_and_follow_the_rules(client, capsys):
    cli.create_user("cli@example.com", "Cli", "a cli made password")
    assert account("cli@example.com").email_verified is True
    assert login(client, "cli@example.com", "a cli made password").status_code == 200
    with pytest.raises(SystemExit, match="at least 8 characters"):
        cli.create_user("cli2@example.com", "", "pass123")

    sign_up(client)  # waiting for confirmation...
    cli.set_password(NEW, "set by the owner")  # ...which the owner vouches for
    assert login(client, NEW, "set by the owner").status_code == 200


def test_limits_policies_exist_for_every_route():
    """Names are part of the stored keys: changing one resets its counters."""
    names = {policy.name for policy in (limits.SIGN_UP_ADDRESS, limits.EMAIL_REQUESTS, limits.EMAILS_TO, limits.LINK_TRIES)}
    assert len(names) == 4


def test_transactional_emails_use_habits_pen_design_copy_and_pluralization(client, setting):
    from app import emails, mail

    assert emails._minutes(1) == "1 minute"
    assert emails._days(1) == "1 day"

    setting("unverified_account_days", 1)
    mail.send(emails.verify("v@example.com", "tok1"))
    mail.send(emails.reset("r@example.com", "Alex", "123456"))
    mail.send(emails.new_sign_in("s@example.com", "Alex", "Pixel", "1.2.3.4", 1_700_000_000_000, "tok2"))
    mail.send(emails.password_changed("p@example.com", "Alex", 1_700_000_000_000, False, "tok3"))
    mail.send(emails.email_changed("e@example.com", "Alex", "new@example.com", "tok4"))
    mail.send(emails.delete_link("d@example.com", "Alex", "tok5"))
    mail.send(emails.email_changed("b@example.com", "Alex", "old@example.com", None))

    all_sent = sent()
    assert len(all_sent) == 7
    retired = ("#5bd6a8", "#00382a", "#3a8f72", "#f1f5f3", "#dfe8e3", "#0f2a20", "link to choose a new password")
    for item in all_sent:
        for bad in retired:
            assert bad not in item.html and bad not in item.text, (item.subject, bad)
        assert "#0A0A0A" in item.html and "#FFFFFF" in item.html
        assert "sign in" not in item.text.lower() and "signed in" not in item.text.lower() and "sign-in" not in item.text.lower()
        assert "sign in" not in item.html.lower() and "signed in" not in item.html.lower() and "sign-in" not in item.html.lower()

    verify_msg, reset_msg, signin_msg, pw_msg, email_msg, delete_msg, back_msg = all_sent
    assert "1 day." in verify_msg.text and "1 days" not in verify_msg.text
    assert "#C2410C" in verify_msg.html
    assert "#F4F4F5" in reset_msg.html and "#E4E4E7" in reset_msg.html
    for notice in (signin_msg, pw_msg, email_msg):
        assert "6-digit code" in notice.text and "6-digit code" in notice.html
    assert "your habit notes" in delete_msg.text and "your habit notes" in delete_msg.html
    # Back to an earlier address: the one that was left gets no link and no code.
    assert "old@example.com again" in back_msg.text and "/not-me" not in back_msg.text + back_msg.html
    assert "6-digit code" not in back_msg.text


def test_confirm_email_change_and_deletion_with_mail_off_leave_no_not_me_links(web, client, setting):
    from .conftest import MAIL_FOLDER

    web.post("/api/auth/email", json={"new_email": "next@example.com", "password": PASSWORD})
    change_token = sent("next@example.com")[0].token()
    for p in MAIL_FOLDER.glob("*.eml"):
        p.unlink()

    setting("mail_provider", "off")
    confirm = client.post("/api/auth/email/confirm", json={"token": change_token})
    assert confirm.status_code == 200, confirm.text
    with OwnerSession() as db:
        not_me_rows = db.scalars(select(models.EmailLink).where(models.EmailLink.purpose == models.LINK_NOT_ME)).all()
    assert not_me_rows == []
    assert sent() == []

    setting("mail_provider", "folder")
    assert client.post("/api/auth/delete/request", json={"email": "next@example.com"}).status_code == 202
    delete_token = sent("next@example.com")[0].token()
    for p in MAIL_FOLDER.glob("*.eml"):
        p.unlink()

    setting("mail_provider", "off")
    deleted = client.post("/api/auth/delete/confirm", json={"token": delete_token})
    assert deleted.status_code == 200, deleted.text
    assert sent() == []
