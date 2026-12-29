"""Recent activity and the security emails (app/activity.py): what is
recorded, what each account sees, new-device emails, "This wasn't me", the
export, and the clean-up after 90 days."""

import pytest
from sqlalchemy import select, text, update

from app import housekeeping, limits
from app.main import app
from app.models import Activity, AuthSession, EmailLink
from app.services.store import now_ms

from fastapi.testclient import TestClient

from .conftest import (
    CSRF,
    EMAIL,
    PASSWORD,
    PHONE_APP,
    WEB_APP,
    OwnerSession,
    add_account,
    reset_token,
    sent,
    user_id,
)

DAY_MS = 24 * 60 * 60 * 1000
B_EMAIL = "b@example.com"
B_PASSWORD = "b's long password"


def rows(email: str = EMAIL) -> list[Activity]:
    with OwnerSession() as db:
        return list(
            db.scalars(select(Activity).where(Activity.user_id == user_id(email)).order_by(Activity.at, Activity.id))
        )


def kinds(email: str = EMAIL) -> list[str]:
    return [row.kind for row in rows(email)]


def browser() -> TestClient:
    return TestClient(app, headers={**CSRF, **WEB_APP})


def sign_in(client: TestClient | None = None, email: str = EMAIL, password: str = PASSWORD, **extra) -> TestClient:
    client = client or browser()
    reply = client.post("/api/auth/login", json={"email": email, "password": password, **extra})
    assert reply.status_code == 200, reply.text
    if "token" in reply.json() and reply.json()["token"]:
        client.headers["Authorization"] = f"Bearer {reply.json()['token']}"
    return client


def phone_sign_in(device_id: str = "", name: str = "Pixel 7", password: str = PASSWORD) -> TestClient:
    return sign_in(
        TestClient(app, headers=PHONE_APP),
        password=password,
        platform="android",
        device_name=name,
        device_id=device_id,
    )


def subjects(to: str = EMAIL) -> list[str]:
    return [mail.subject for mail in sent(to)]


def sign_in_emails(on: bool = True, email: str = EMAIL) -> None:
    """Switch the account's new sign-in emails on (or off), as Settings does."""
    with OwnerSession() as db:
        db.execute(text("UPDATE users SET sign_in_emails = :on WHERE email = :email"), {"on": on, "email": email})
        db.commit()


def code_subject(subject: str) -> bool:
    return subject.endswith("is your Habits Pen code") or subject.endswith("is your code to secure Habits Pen")


# ---------------------------------------------------------------- what is recorded


def test_sign_ins_are_recorded_with_device_and_address():
    web = sign_in()
    phone = phone_sign_in("phone-id-1")
    recorded = rows()
    assert [row.kind for row in recorded] == ["sign_in", "sign_in"]
    assert recorded[0].platform == "web" and recorded[0].ip == "testclient" and recorded[0].device
    assert recorded[1].device == "Pixel 7" and recorded[1].platform == "android"
    listed = phone.get("/api/auth/activity").json()
    assert not listed["more"] and [item["title"] for item in listed["items"]] == [
        "Signed in from a new device",
        "Signed in",
    ]
    # "current": done by the device asking.
    assert [item["current"] for item in listed["items"]] == [True, False]
    assert [item["current"] for item in web.get("/api/auth/activity").json()["items"]] == [False, True]


def test_failed_sign_ins_count_up_per_address_and_unknown_addresses_leave_nothing():
    anon = browser()
    for _ in range(3):
        assert anon.post("/api/auth/login", json={"email": EMAIL, "password": "wrong one"}).status_code == 401
    assert anon.post("/api/auth/login", json={"email": "nobody@example.com", "password": "wrong"}).status_code == 401
    recorded = rows()
    assert [(row.kind, row.count, row.ip) for row in recorded] == [("sign_in_failed", 3, "testclient")]
    with OwnerSession() as db:
        assert db.scalar(text("SELECT count(*) FROM activity")) == 1
    web = sign_in()
    titles = [item["title"] for item in web.get("/api/auth/activity").json()["items"]]
    assert titles == ["Signed in", "3 failed sign-ins"]


def test_a_later_failed_sign_in_starts_a_new_row():
    anon = browser()
    anon.post("/api/auth/login", json={"email": EMAIL, "password": "wrong one"})
    with OwnerSession() as db:  # as if it was more than an hour ago
        db.execute(text("UPDATE activity SET at = at - 3700000"))
        db.commit()
    anon.post("/api/auth/login", json={"email": EMAIL, "password": "wrong again"})
    assert [(row.kind, row.count) for row in rows()] == [("sign_in_failed", 1), ("sign_in_failed", 1)]


def test_password_email_sign_out_export_and_request_events(monkeypatch):
    web = sign_in()
    phone = phone_sign_in("phone-id-1")
    anon = browser()
    assert anon.post("/api/auth/password/forgot", json={"email": EMAIL}).status_code == 202
    # Wait past the 1-minute per-email cooldown before requesting deletion.
    real_now = limits.now_ms
    monkeypatch.setattr(limits, "now_ms", lambda: real_now() + 61_000)
    assert anon.post("/api/auth/delete/request", json={"email": EMAIL}).status_code == 202
    assert web.get("/api/export").status_code == 200
    assert web.get("/api/export/entries.csv").status_code == 200
    assert web.post("/api/auth/email", json={"new_email": "me2@example.com", "password": PASSWORD}).status_code == 202
    session_id = next(s["id"] for s in web.get("/api/auth/sessions").json() if s["platform"] == "android")
    assert web.delete(f"/api/auth/sessions/{session_id}").status_code == 204
    third = phone_sign_in("phone-id-2", "Pixel 9")
    assert web.post("/api/auth/sessions/revoke-others").status_code == 204
    assert web.post(
        "/api/auth/password", json={"current_password": PASSWORD, "new_password": "a new long password"}
    ).status_code == 204
    assert web.post("/api/auth/logout").status_code == 204
    assert phone.get("/api/auth/me").status_code == third.get("/api/auth/me").status_code == 401

    web = sign_in(password="a new long password")  # another browser: a new device
    titles = [item["title"] for item in web.get("/api/auth/activity").json()["items"]]
    assert titles == [
        "Signed in from a new device",
        "Signed out",
        "Password changed",
        "Signed out every other device",
        "Signed in from a new device",
        "Signed out Pixel 7",
        "Email change requested",
        "Data exported (CSV)",
        "Data exported (JSON)",
        "Account deletion link requested",
        "Password reset code requested",
        "Signed in from a new device",
        "Signed in",
    ]


def test_a_reset_and_an_email_change_are_recorded():
    anon = browser()
    anon.post("/api/auth/password/forgot", json={"email": EMAIL})
    token = reset_token(anon, EMAIL)
    assert anon.post("/api/auth/password/reset", json={"token": token, "new_password": "fresh long password"}).status_code == 204
    web = sign_in(password="fresh long password")
    web.post("/api/auth/email", json={"new_email": "moved@example.com", "password": "fresh long password"})
    change = sent("moved@example.com")[-1].token()
    assert anon.post("/api/auth/email/confirm", json={"token": change}).status_code == 200
    titles = [item["title"] for item in web.get("/api/auth/activity").json()["items"]]
    assert titles[:2] == ["Email address changed to moved@example.com", "Email change requested"]
    assert "Password reset by email" in titles


# ---------------------------------------------------------------- new devices and security emails


def test_new_device_emails_are_off_until_switched_on():
    """The owner's choice: no "New sign-in" email unless Settings says so;
    Recent activity still names the new device."""
    web = sign_in()
    assert web.get("/api/auth/me").json()["sign_in_emails"] is False
    sign_in()
    phone_sign_in("phone-id-1")
    assert subjects() == []
    assert [row.detail for row in rows()] == ["", "new", "new"]

    # Switched on in Settings: the next new device gets the email.
    on = web.patch("/api/auth/me", json={"sign_in_emails": True})
    assert on.status_code == 200 and on.json()["sign_in_emails"] is True
    assert on.json()["display_name"] == "Me"  # a field left out keeps its value
    phone_sign_in("phone-id-2")
    assert subjects() == ["New log-in to your Habits Pen account"]
    # And off again: none.
    assert web.patch("/api/auth/me", json={"sign_in_emails": False}).json()["sign_in_emails"] is False
    phone_sign_in("phone-id-3")
    assert subjects() == ["New log-in to your Habits Pen account"]
    # Apps that only know the name keep the switch as it is.
    assert web.patch("/api/auth/me", json={"display_name": "Renamed"}).json()["sign_in_emails"] is False
    assert web.patch("/api/auth/me", json={"sign_in_emails": "maybe"}).status_code == 422


def test_new_device_emails():
    sign_in_emails()
    sign_in()
    # The account's first sign-in ever: the person who signed up. No email.
    assert subjects() == []
    known = browser()
    sign_in(known)
    assert subjects() == ["New log-in to your Habits Pen account"]  # another browser: no device cookie yet
    sign_in(known)  # the same browser again
    phone_sign_in("phone-id-1")
    phone_sign_in("phone-id-1")  # the same phone again
    phone_sign_in(name="Old phone")  # a phone before 1.4.0: known by its name
    phone_sign_in(name="Old phone")
    assert subjects() == ["New log-in to your Habits Pen account"] * 3
    mail = sent(EMAIL)[1]
    assert "Pixel 7" in mail.text and "testclient" in mail.text and "UTC" in mail.text
    assert "https://habits.test/not-me#" in mail.text and "This wasn't me" in mail.text
    with OwnerSession() as db:
        links = db.scalars(select(EmailLink).where(EmailLink.purpose == "not_me")).all()
        assert len(links) == 3 and all(6.9 * DAY_MS < link.expires_at - link.created_at <= 7 * DAY_MS for link in links)


def test_an_existing_signed_in_account_counts_each_device_as_new_once():
    """Accounts from before this version have sessions but no activity yet."""
    with OwnerSession() as db:
        db.add(
            AuthSession(
                id="11111111-1111-4111-8111-111111111111",
                user_id=user_id(EMAIL),
                token_hash="0" * 64,
                device_name="Old browser",
                platform="web",
                created_at=now_ms(),
                last_used_at=now_ms(),
                expires_at=now_ms() + DAY_MS,
            )
        )
        db.commit()
    sign_in_emails()
    client = sign_in()
    sign_in(client)
    assert subjects() == ["New log-in to your Habits Pen account"]


def test_a_password_change_and_a_reset_send_a_notice_with_a_not_me_link():
    web = sign_in()
    web.post("/api/auth/password", json={"current_password": PASSWORD, "new_password": "a new long password"})
    notice = sent(EMAIL)[-1]
    assert notice.subject == "Your Habits Pen password was changed" and "in Settings" in notice.text
    assert notice.link().startswith("https://habits.test/not-me#")
    anon = browser()
    anon.post("/api/auth/password/forgot", json={"email": EMAIL})
    reset = reset_token(anon, EMAIL)
    anon.post("/api/auth/password/reset", json={"token": reset, "new_password": "another long one"})
    notice = sent(EMAIL)[-1]
    assert notice.subject == "Your Habits Pen password was changed" and "code sent to this address" in notice.text


# ---------------------------------------------------------------- "This wasn't me"


def test_not_me_signs_out_everywhere_and_sends_a_reset_code():
    sign_in_emails()
    web = sign_in()
    phone = phone_sign_in("phone-id-1")  # a new device: the email with the link
    not_me = sent(EMAIL)[-1].token()
    # Someone starts an email change meanwhile.
    web.post("/api/auth/email", json={"new_email": "thief@example.com", "password": PASSWORD})
    change = sent("thief@example.com")[-1].token()

    anon = browser()
    check = anon.post("/api/auth/links/check", json={"token": not_me})
    assert check.status_code == 200 and check.json()["purpose"] == "not_me"
    reply = anon.post("/api/auth/not-me", json={"token": not_me})
    assert reply.status_code == 200, reply.text
    assert reply.json() == {"email": EMAIL, "restored_email": False, "reset_sent": True}
    # Every device out, old password blocked right away, the open email change cancelled, the link used up.
    assert web.get("/api/auth/me").status_code == phone.get("/api/auth/me").status_code == 401
    assert anon.post("/api/auth/login", json={"email": EMAIL, "password": PASSWORD}).status_code == 401
    assert anon.post("/api/auth/email/confirm", json={"token": change}).status_code == 410
    assert anon.post("/api/auth/not-me", json={"token": not_me}).status_code == 410
    # A fresh reset code went to the account's address; it works.
    mail = sent(EMAIL)[-1]
    assert mail.subject == f"{mail.code()} is your code to secure Habits Pen"
    assert "/reset-password" not in mail.text
    token = reset_token(anon, EMAIL, mail.code())
    assert anon.post(
        "/api/auth/password/reset", json={"token": token, "new_password": "taken back long"}
    ).status_code == 204
    # Known devices are forgotten: even the same phone counts as new again.
    assert sent(EMAIL)[-1].subject == "Your Habits Pen password was changed"
    phone_sign_in("phone-id-1", password="taken back long")
    assert sent(EMAIL)[-1].subject == "New log-in to your Habits Pen account"
    assert "signed_out_everywhere" in kinds()


def test_not_me_after_an_email_change_puts_the_old_address_back():
    web = sign_in()
    web.post("/api/auth/email", json={"new_email": "thief@example.com", "password": PASSWORD})
    browser().post("/api/auth/email/confirm", json={"token": sent("thief@example.com")[-1].token()})
    changed = sent(EMAIL)[-1]
    assert changed.subject == "Your Habits Pen email address was changed" and "/not-me#" in changed.text
    reply = browser().post("/api/auth/not-me", json={"token": changed.token()})
    assert reply.json() == {"email": EMAIL, "restored_email": True, "reset_sent": True}
    assert code_subject(sent(EMAIL)[-1].subject)
    assert "changed back" in sent(EMAIL)[-1].text
    assert user_id(EMAIL) is not None and user_id("thief@example.com") is None


THIEF = "thief@example.com"


def move_account(client: TestClient, password: str, to: str = THIEF) -> None:
    """Someone who knows the password gives the account another address."""
    assert client.post("/api/auth/email", json={"new_email": to, "password": password}).status_code == 202
    reply = browser().post("/api/auth/email/confirm", json={"token": sent(to)[-1].token()})
    assert reply.status_code == 200, reply.text


def after_a_new_sign_in() -> tuple[TestClient, str]:
    sign_in_emails()
    sign_in()
    return phone_sign_in("thiefs-phone-1"), PASSWORD


def after_a_changed_password() -> tuple[TestClient, str]:
    web = sign_in()
    body = {"current_password": PASSWORD, "new_password": "a thief's password"}
    assert web.post("/api/auth/password", json=body).status_code == 204
    return web, body["new_password"]


def after_a_reset_password() -> tuple[TestClient, str]:
    anon = browser()
    anon.post("/api/auth/password/forgot", json={"email": EMAIL})
    body = {"token": reset_token(anon, EMAIL), "new_password": "a thief's password"}
    assert anon.post("/api/auth/password/reset", json=body).status_code == 204
    return sign_in(password=body["new_password"]), body["new_password"]


@pytest.mark.parametrize(
    ("event", "subject"),
    [
        (after_a_new_sign_in, "New log-in to your Habits Pen account"),
        (after_a_changed_password, "Your Habits Pen password was changed"),
        (after_a_reset_password, "Your Habits Pen password was changed"),
    ],
)
def test_every_not_me_link_puts_back_the_address_it_was_sent_to(event, subject):
    """The account got another address after this email was sent. Its link puts
    back the address that received it, and the code goes there: whoever changed
    the address gets nothing."""
    thief, password = event()
    assert sent(EMAIL)[-1].subject == subject
    not_me = sent(EMAIL)[-1].token()
    move_account(thief, password)
    assert thief.post(
        "/api/auth/password", json={"current_password": password, "new_password": "changed once more"}
    ).status_code == 204
    thiefs_own_link = sent(THIEF)[-1].token()
    sent_to_thief = len(sent(THIEF))

    anon = browser()
    # The page can say beforehand which address comes back.
    check = anon.post("/api/auth/links/check", json={"token": not_me})
    assert check.json() == {"purpose": "not_me", "email": THIEF, "new_email": EMAIL}
    reply = anon.post("/api/auth/not-me", json={"token": not_me})
    assert reply.json() == {"email": EMAIL, "restored_email": True, "reset_sent": True}
    assert len(sent(THIEF)) == sent_to_thief
    assert "changed back" in sent(EMAIL)[-1].text

    # The owner is back in; whoever took the account has no way left.
    token = reset_token(anon, EMAIL, sent(EMAIL)[-1].code())
    body = {"token": token, "new_password": "the owner's new one"}
    assert anon.post("/api/auth/password/reset", json=body).status_code == 204
    sign_in(password="the owner's new one")
    assert thief.get("/api/auth/me").status_code == 401
    assert anon.post("/api/auth/not-me", json={"token": thiefs_own_link}).status_code == 410
    assert user_id(EMAIL) is not None and user_id(THIEF) is None


def test_not_me_changes_nothing_while_another_account_has_the_old_address():
    """The owner thought the account was gone and signed up again. The link
    can't put the address back then. It says so, sends no code to the other
    address, and still works once the address is free."""
    thief = sign_in()
    move_account(thief, PASSWORD)
    not_me = sent(EMAIL)[-1].token()
    add_account(EMAIL, "signed up once more")
    sent_before = len(sent())

    anon = browser()
    reply = anon.post("/api/auth/not-me", json={"token": not_me})
    assert reply.status_code == 409 and reply.json()["code"] == "email_taken", reply.text
    assert "own Habits Pen account" in reply.json()["detail"]
    assert len(sent()) == sent_before
    assert thief.get("/api/auth/me").json()["email"] == THIEF

    new_account = sign_in(password="signed up once more")
    assert new_account.post("/api/auth/delete", json={"password": "signed up once more"}).status_code == 204
    reply = anon.post("/api/auth/not-me", json={"token": not_me})
    assert reply.json() == {"email": EMAIL, "restored_email": True, "reset_sent": True}
    assert thief.get("/api/auth/me").status_code == 401


def not_me_links(to: str) -> list[str]:
    return [mail.token() for mail in sent(to) if "/not-me#" in mail.text]


def test_an_address_the_owner_moved_away_from_gets_no_way_back_in():
    """Someone moved the account to another address. The owner, still signed in,
    moves it back in Settings. Nothing that went to the address in between may
    open the account again, before or after the owner secures it."""
    sign_in_emails()
    owner = sign_in()
    thief = phone_sign_in("thiefs-phone-1")
    move_account(thief, PASSWORD)
    owners_links = not_me_links(EMAIL)
    sign_in(email=THIEF)  # a new browser: its email goes to the thief's address
    assert len(not_me_links(THIEF)) == 1

    move_account(owner, PASSWORD, to=EMAIL)
    notice = sent(THIEF)[-1]
    assert notice.subject == "Your Habits Pen email address was changed"
    assert f"uses {EMAIL} again" in notice.text and "https://habits.test/help" in notice.text
    assert "/not-me" not in notice.text and "/not-me" not in notice.html

    anon = browser()
    [thiefs_link] = not_me_links(THIEF)
    assert anon.post("/api/auth/not-me", json={"token": thiefs_link}).status_code == 410
    assert owner.get("/api/auth/me").json()["email"] == EMAIL  # still signed in

    # The links in the owner's own emails go on working.
    sent_to_thief = len(sent(THIEF))
    for link in owners_links:
        reply = anon.post("/api/auth/not-me", json={"token": link})
        assert reply.json() == {"email": EMAIL, "restored_email": False, "reset_sent": True}
    assert anon.post("/api/auth/not-me", json={"token": thiefs_link}).status_code == 410
    assert len(sent(THIEF)) == sent_to_thief


def test_moving_between_two_other_addresses_does_not_end_the_owners_link():
    """Going back to an address ends only the links sent since then to others:
    the owner's older one stays, and still puts the first address back."""
    thief = sign_in()
    move_account(thief, PASSWORD)
    owners_link = sent(EMAIL)[-1].token()
    second = "thief-2@example.com"
    move_account(thief, PASSWORD, to=second)
    move_account(thief, PASSWORD, to=THIEF)

    anon = browser()
    reply = anon.post("/api/auth/not-me", json={"token": owners_link})
    assert reply.json() == {"email": EMAIL, "restored_email": True, "reset_sent": True}
    left = not_me_links(THIEF) + not_me_links(second)
    assert left and all(anon.post("/api/auth/not-me", json={"token": link}).status_code == 410 for link in left)


def test_not_me_takes_the_old_address_back_from_a_sign_up_never_confirmed():
    thief = sign_in()
    move_account(thief, PASSWORD)
    not_me = sent(EMAIL)[-1].token()
    signed_up = browser().post("/api/auth/signup", json={"email": EMAIL, "password": "never confirmed one"})
    assert signed_up.status_code == 202, signed_up.text
    reply = browser().post("/api/auth/not-me", json={"token": not_me})
    assert reply.json() == {"email": EMAIL, "restored_email": True, "reset_sent": True}


@pytest.mark.parametrize("moved", [False, True])
def test_a_not_me_link_that_names_no_address_ends_when_the_address_changes(moved):
    """Links sent before 30 December 2026 may not say which address they went
    to. They go on working until the account gets another address; from then on
    only the email about that change helps."""
    thief, password = after_a_changed_password()
    not_me = sent(EMAIL)[-1].token()
    with OwnerSession() as db:
        db.execute(update(EmailLink).where(EmailLink.purpose == "not_me").values(new_email=None))
        db.commit()
    anon = browser()
    if not moved:
        reply = anon.post("/api/auth/not-me", json={"token": not_me})
        assert reply.json() == {"email": EMAIL, "restored_email": False, "reset_sent": True}
        return
    move_account(thief, password)
    sent_to_thief = len(sent(THIEF))
    reply = anon.post("/api/auth/not-me", json={"token": not_me})
    assert reply.status_code == 410 and reply.json()["code"] == "link_gone", reply.text
    assert len(sent(THIEF)) == sent_to_thief
    reply = anon.post("/api/auth/not-me", json={"token": sent(EMAIL)[-1].token()})
    assert reply.json() == {"email": EMAIL, "restored_email": True, "reset_sent": True}


def test_not_me_blocks_old_password_and_forgot_password_still_recovers():
    """Owner decision (29 Dec 2026): "This wasn't me" blocks the old password
    at once, and if its reset email is late, "Forgot password?" still works
    right away so nobody is locked out."""
    sign_in_emails()
    sign_in()
    phone_sign_in("phone-id-1")
    not_me = sent(EMAIL)[-1].token()
    anon = browser()
    # Even if an email cooldown was already active on this address, not-me
    # clears it so "Forgot password?" works straight away if the code is late.
    assert anon.post("/api/auth/password/forgot", json={"email": EMAIL}).status_code == 202

    reply = anon.post("/api/auth/not-me", json={"token": not_me})
    assert reply.status_code == 200 and reply.json()["reset_sent"] is True
    not_me_code = sent(EMAIL)[-1].code()

    # Old password fails immediately on both web and phone.
    assert anon.post("/api/auth/login", json={"email": EMAIL, "password": PASSWORD}).status_code == 401
    assert (
        TestClient(app, headers=PHONE_APP)
        .post("/api/auth/login", json={"email": EMAIL, "password": PASSWORD, "platform": "android"})
        .status_code
        == 401
    )

    # Suppose the not-me email is late: "Forgot password?" works immediately.
    assert anon.post("/api/auth/password/forgot", json={"email": EMAIL}).status_code == 202
    fresh_code = sent(EMAIL)[-1].code()
    if fresh_code != not_me_code:
        assert anon.post("/api/auth/password/code", json={"email": EMAIL, "code": not_me_code}).status_code == 400
    token = reset_token(anon, EMAIL, fresh_code)
    assert anon.post("/api/auth/password/reset", json={"token": token, "new_password": "recovered password 1"}).status_code == 204
    assert anon.post("/api/auth/login", json={"email": EMAIL, "password": "recovered password 1"}).status_code == 200


def test_not_me_link_survives_password_change_reset_cli_and_email_changes():
    """Open "This wasn't me" links survive later password changes, resets, CLI
    password updates, and further email changes; only pressing their own button
    (or the 7-day expiry) ends them, and restoring an email invalidates newer
    "This wasn't me" links sent to the hijacker's address."""
    from app import cli

    # 1. Email change -> password change (cancels other open links, keeps not-me).
    web = sign_in()
    assert web.post("/api/auth/email", json={"new_email": "atk1@example.com", "password": PASSWORD}).status_code == 202
    assert browser().post("/api/auth/email/confirm", json={"token": sent("atk1@example.com")[-1].token()}).status_code == 200
    victim_not_me = sent(EMAIL)[-1].token()
    assert web.post("/api/auth/email", json={"new_email": "pending@example.com", "password": PASSWORD}).status_code == 202
    pending_change = sent("pending@example.com")[-1].token()

    assert web.post("/api/auth/password", json={"current_password": PASSWORD, "new_password": "attacker pass 1"}).status_code == 204
    assert browser().post("/api/auth/email/confirm", json={"token": pending_change}).status_code == 410
    assert browser().post("/api/auth/links/check", json={"token": victim_not_me}).status_code == 200

    # 2. Password reset on the attacker's address still leaves victim_not_me alive.
    anon = browser()
    assert anon.post("/api/auth/password/forgot", json={"email": "atk1@example.com"}).status_code == 202
    reset_tok = reset_token(anon, "atk1@example.com")
    assert anon.post("/api/auth/password/reset", json={"token": reset_tok, "new_password": "attacker pass 2"}).status_code == 204
    assert anon.post("/api/auth/links/check", json={"token": victim_not_me}).status_code == 200

    # 3. Second email change (atk1 -> atk2) and attacker clicking their own newer
    #    not-me link still leave victim's older not-me link alive.
    atk_web = sign_in(email="atk1@example.com", password="attacker pass 2")
    assert atk_web.post("/api/auth/email", json={"new_email": "atk2@example.com", "password": "attacker pass 2"}).status_code == 202
    assert anon.post("/api/auth/email/confirm", json={"token": sent("atk2@example.com")[-1].token()}).status_code == 200
    atk1_not_me = sent("atk1@example.com")[-1].token()
    assert atk_web.post("/api/auth/password", json={"current_password": "attacker pass 2", "new_password": "attacker pass 3"}).status_code == 204
    atk2_pw_not_me = sent("atk2@example.com")[-1].token()
    assert anon.post("/api/auth/not-me", json={"token": atk2_pw_not_me}).status_code == 200
    assert anon.post("/api/auth/links/check", json={"token": victim_not_me}).status_code == 200

    # 4. Victim recovers with their 7-day link: email returns to EMAIL, and the
    #    newer atk1_not_me link sent after the hijack is ended so it cannot undo recovery.
    recover = anon.post("/api/auth/not-me", json={"token": victim_not_me})
    assert recover.status_code == 200 and recover.json() == {"email": EMAIL, "restored_email": True, "reset_sent": True}
    assert anon.post("/api/auth/not-me", json={"token": atk1_not_me}).status_code == 410
    assert anon.post("/api/auth/not-me", json={"token": victim_not_me}).status_code == 410

    # 5. CLI set-password ends other open links (delete) but keeps open not-me links.
    reset_tok2 = reset_token(anon, EMAIL, sent(EMAIL)[-1].code())
    assert anon.post("/api/auth/password/reset", json={"token": reset_tok2, "new_password": "owner fresh pass 1"}).status_code == 204
    fresh_not_me = sent(EMAIL)[-1].token()
    with OwnerSession() as db:
        limits.forget(db, [(limits.EMAILS_TO, EMAIL)])
        db.commit()
    assert anon.post("/api/auth/delete/request", json={"email": EMAIL}).status_code == 202
    delete_tok = sent(EMAIL)[-1].token()
    cli.set_password(EMAIL, "owner cli pass 2")
    assert anon.post("/api/auth/delete/confirm", json={"token": delete_tok}).status_code == 410
    assert anon.post("/api/auth/links/check", json={"token": fresh_not_me}).status_code == 200
    assert anon.post("/api/auth/not-me", json={"token": fresh_not_me}).status_code == 200


# ---------------------------------------------------------------- accounts kept apart, export, clean-up


def test_each_account_sees_only_its_own_activity():
    add_account(B_EMAIL, B_PASSWORD)
    a = sign_in()
    b = sign_in(email=B_EMAIL, password=B_PASSWORD)
    # B, aiming at A's address: these show up in A's activity, as they should.
    anon = browser()
    anon.post("/api/auth/login", json={"email": EMAIL, "password": B_PASSWORD})
    anon.post("/api/auth/password/forgot", json={"email": EMAIL})
    b_items = b.get("/api/auth/activity").json()["items"]
    assert [item["title"] for item in b_items] == ["Signed in"]
    assert sorted(kinds()) == ["reset_requested", "sign_in", "sign_in_failed"]
    assert [item["title"] for item in a.get("/api/auth/activity").json()["items"]] == [
        "Password reset code requested",
        "Failed sign-in",
        "Signed in",
    ]


def test_activity_is_in_the_json_export():
    web = sign_in()
    browser().post("/api/auth/login", json={"email": EMAIL, "password": "wrong"})
    exported = web.get("/api/export").json()["activity"]
    assert [item["what"] for item in exported] == ["Signed in", "Failed sign-in"]
    assert set(exported[0]) == {"at", "what", "kind", "device", "platform", "address", "count"}
    assert exported[0]["at"].endswith("+00:00")


def test_the_list_comes_in_pages():
    web = sign_in()
    for _ in range(4):
        web.get("/api/export/entries.csv")
    first = web.get("/api/auth/activity", params={"limit": 3}).json()
    second = web.get("/api/auth/activity", params={"limit": 3, "offset": 3}).json()
    assert first["more"] and not second["more"]
    assert len(first["items"]) == 3 and len(second["items"]) == 2
    assert web.get("/api/auth/activity", params={"limit": 101}).status_code == 422


def test_the_clean_up_removes_activity_after_90_days():
    sign_in()
    housekeeping.run(now=now_ms() + 89 * DAY_MS)
    assert kinds() == ["sign_in"]
    counts = housekeeping.run(now=now_ms() + 91 * DAY_MS)
    assert counts is not None and counts["activity"] == 1 and kinds() == []
