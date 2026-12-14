"""Keeping email from being misused (app/email_guard.py, routers/account.py):
the day's email budget, per-address and per-inbox limits per day, email
changes per day and month, no typed-in names before an address is
confirmed, "I didn't sign up", blocking the internet address behind
reported sign-ups, and the watchdog's alerts about email."""

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import select

from app import email_guard, limits, mail, models, monitor
from app.config import get_settings

from .conftest import CSRF, EMAIL, PASSWORD, WEB_APP, OwnerSession, sent
from .test_monitoring import count, make_dog, problems, status  # noqa: F401 (a fixture)

NEW_PASSWORD = "a brand new password"
DAY = 24 * 60 * 60  # seconds


class Clock:
    """The limits' clock (which the email guard uses too), moved by hand."""

    def __init__(self, monkeypatch) -> None:
        self.offset = 0
        real = limits.now_ms
        monkeypatch.setattr(limits, "now_ms", lambda: real() + self.offset)

    def wait(self, seconds: float) -> None:
        self.offset += int(seconds * 1000)


@pytest.fixture
def clock(monkeypatch) -> Clock:
    return Clock(monkeypatch)


@pytest.fixture
def setting(monkeypatch):
    def change(name: str, value) -> None:
        monkeypatch.setattr(get_settings(), name, value)

    return change


@pytest.fixture
def no_delays(monkeypatch):
    """Only the per-day limits under test: the growing delays let everything through."""
    for name in ("SIGN_UP_ADDRESS", "EMAIL_REQUESTS", "EMAILS_TO"):
        monkeypatch.setattr(limits, name, limits.Policy(getattr(limits, name).name, 10_000, 1, 1, 1))


def browser(app, address: str, signed_in: bool = False) -> TestClient:
    client = TestClient(app, client=(address, 50000), headers={**CSRF, **WEB_APP}, raise_server_exceptions=False)
    if signed_in:
        assert client.post("/api/auth/login", json={"email": EMAIL, "password": PASSWORD}).status_code == 200
    return client


def sign_up(client: TestClient, email: str, name: str = "New"):
    return client.post("/api/auth/signup", json={"email": email, "password": NEW_PASSWORD, "display_name": name})


def account(email: str) -> models.User | None:
    with OwnerSession() as db:
        return db.scalar(select(models.User).where(models.User.email == email))


def refuse(client: TestClient, token: str):
    return client.post("/api/auth/verify/refuse", json={"token": token})


# ---------------------------------------------------------------- the day's budget


def test_sign_up_emails_have_a_daily_budget_and_the_rest_stays_for_accounts(_app, setting, no_delays, clock):
    setting("signup_emails_per_day", 3)
    setting("emails_per_day", 5)
    for n in range(3):
        assert sign_up(browser(_app, f"10.1.0.{n}"), f"person{n}@example.com").status_code == 202
    assert email_guard_used() == {"signup": 3, "any": 3}

    # The fourth sign-up is refused, from anywhere, and makes no account.
    refused = sign_up(browser(_app, "10.1.0.9"), "late@example.com")
    assert refused.status_code == 429
    assert refused.json()["detail"].startswith("Habits Pen can't send more sign-up emails today. Try again in about ")
    assert int(refused.headers["Retry-After"]) <= DAY
    assert account("late@example.com") is None
    # Every request is refused the same, whether the address has an account or not.
    for email in ("person0@example.com", EMAIL):
        again = browser(_app, "10.1.0.9").post("/api/auth/verify/resend", json={"email": email})
        assert again.status_code == 429
        assert sign_up(browser(_app, "10.1.0.9"), email).status_code == 429

    # People with an account still get their emails, up to the whole day's.
    other = browser(_app, "10.1.0.8")
    assert other.post("/api/auth/password/forgot", json={"email": EMAIL}).status_code == 202
    assert other.post("/api/auth/delete/request", json={"email": EMAIL}).status_code == 202
    assert email_guard_used() == {"signup": 3, "any": 5}
    full = other.post("/api/auth/password/forgot", json={"email": EMAIL})
    assert full.status_code == 429
    assert full.json()["detail"].startswith("Habits Pen can't send more emails today. Try again in about ")

    # Security emails about something already done always go out.
    signed_in = browser(_app, "10.1.0.7", signed_in=True)
    changed = signed_in.post(
        "/api/auth/password", json={"current_password": PASSWORD, "new_password": NEW_PASSWORD}
    )
    assert changed.status_code in (200, 204), changed.text
    assert any(email.subject == "Your Habits Pen password was changed" for email in sent(EMAIL))

    # A new day (UTC) starts again.
    clock.wait(DAY)
    assert sign_up(browser(_app, "10.1.0.9"), "late@example.com").status_code == 202


def email_guard_used() -> dict[str, int]:
    with OwnerSession() as db:
        return email_guard.used_today(db)


def test_emails_sent_and_dropped_are_counted_for_the_watchdog(_app, monkeypatch):
    assert sign_up(browser(_app, "10.2.0.1"), "a@example.com").status_code == 202
    assert monitor._pending and sum(n for (_, name), n in monitor._pending.items() if name == "emails_signup") == 1

    def broken(*_args):
        raise OSError("the provider can't be reached")

    monkeypatch.setattr(mail, "_to_folder", broken)
    monkeypatch.setattr(mail, "RETRY_WAITS", (0, 0))
    assert browser(_app, "10.2.0.2").post("/api/auth/password/forgot", json={"email": EMAIL}).status_code == 202
    assert sum(n for (_, name), n in monitor._pending.items() if name == "emails_failed") == 1
    # A dropped email isn't counted against the day's budget.
    assert email_guard_used() == {"signup": 1, "any": 1}


# ---------------------------------------------------------------- per address, per inbox, per account


def test_one_internet_address_gets_eight_sign_ups_and_twenty_resends_a_day(_app, no_delays, clock):
    client = browser(_app, "10.3.0.1")
    for n in range(8):
        assert sign_up(client, f"s{n}@example.com").status_code == 202
    refused = sign_up(client, "s8@example.com")
    assert refused.status_code == 429
    assert refused.json()["detail"].startswith("Too many sign-ups today. Try again in ")
    assert account("s8@example.com") is None

    for n in range(20):
        assert client.post("/api/auth/verify/resend", json={"email": f"r{n}@example.com"}).status_code == 202
    again = client.post("/api/auth/verify/resend", json={"email": "r20@example.com"})
    assert again.status_code == 429
    assert again.json()["detail"].startswith("Too many confirmation emails asked for today.")

    # Another address isn't held up; this one is free again a day later.
    assert sign_up(browser(_app, "10.3.0.2"), "s8@example.com").status_code == 202
    clock.wait(DAY)
    assert sign_up(client, "s9@example.com").status_code == 202


def test_one_inbox_gets_at_most_eight_emails_a_day(_app, no_delays):
    for n in range(8):
        reply = browser(_app, f"10.4.0.{n}").post("/api/auth/password/forgot", json={"email": EMAIL})
        assert reply.status_code == 202
    ninth = browser(_app, "10.4.0.99").post("/api/auth/password/forgot", json={"email": EMAIL})
    assert ninth.status_code == 429
    assert ninth.json()["detail"].startswith("Too many emails to that address today.")
    # Also for an address without an account (so the limit says nothing).
    for n in range(8):
        browser(_app, f"10.4.1.{n}").post("/api/auth/password/forgot", json={"email": "nobody@example.com"})
    nobody = browser(_app, "10.4.1.99").post("/api/auth/password/forgot", json={"email": "nobody@example.com"})
    assert nobody.status_code == 429
    assert len(sent(EMAIL)) == 8


def test_email_changes_are_limited_per_day_and_per_month(_app, no_delays, setting, clock):
    client = browser(_app, "10.5.0.1", signed_in=True)

    def change(n: int):
        return client.post("/api/auth/email", json={"new_email": f"new{n}@example.com", "password": PASSWORD})

    for n in range(8):
        assert change(n).status_code == 202, change(n).text
    ninth = change(8)
    assert ninth.status_code == 429
    assert ninth.json()["detail"].startswith("Too many email changes today.")
    assert len(sent("new8@example.com")) == 0

    setting("email_changes_per_month", 10)
    clock.wait(DAY)
    assert change(10).status_code == 202
    assert change(11).status_code == 202
    month = change(12)
    assert month.status_code == 429
    assert month.json()["detail"].startswith("Too many email changes this month.")


# ---------------------------------------------------------------- names


def test_emails_to_an_unconfirmed_address_carry_no_name(_app, no_delays):
    client = browser(_app, "10.6.0.1")
    sign_up(client, "stranger@example.com", name="WIN 500 USD at prize.example")
    client.post("/api/auth/password/forgot", json={"email": "stranger@example.com"})
    client.post("/api/auth/delete/request", json={"email": "stranger@example.com"})
    signed_in = browser(_app, "10.6.0.2", signed_in=True)
    with OwnerSession() as db:
        me = db.scalar(select(models.User).where(models.User.email == EMAIL))
        assert me is not None
        me.display_name = "WIN 500 USD at prize.example"
        db.commit()
    signed_in.post("/api/auth/email", json={"new_email": "other@example.com", "password": PASSWORD})
    received = sent("stranger@example.com") + sent("other@example.com")
    assert [email.subject for email in received] == [
        "Confirm your email for Habits Pen",
        f"{received[1].code()} is your Habits Pen code",
        "Delete your Habits Pen account",
        "Confirm your new email address for Habits Pen",
    ]
    for email in received:
        assert email.text.startswith("Hi,\n") and "prize" not in email.text and "prize" not in email.html
    # The account's own, confirmed address is greeted by name.
    [notice] = sent(EMAIL)
    assert notice.text.startswith("Hi WIN 500 USD at prize.example,")


# ---------------------------------------------------------------- "I didn't sign up"


def test_i_didnt_sign_up_deletes_it_and_stops_sign_up_emails_for_30_days(_app, clock):
    sign_up(browser(_app, "10.7.0.1"), "victim@example.com")
    [email] = sent("victim@example.com")
    assert "https://habits.test/not-signed-up#" + email.token() in email.text
    assert "no more sign-up emails for 30 days" in email.text

    reader = browser(_app, "10.7.0.50")
    # The page asks what the link is for first, then the button does it.
    assert reader.post("/api/auth/links/check", json={"token": email.token()}).json()["purpose"] == "verify"
    done = refuse(reader, email.token())
    assert done.status_code == 200, done.text
    assert done.json()["email"] == "victim@example.com"
    assert account("victim@example.com") is None
    assert refuse(reader, email.token()).status_code == 410
    assert reader.post("/api/auth/verify", json={"token": email.token()}).status_code == 410

    # No sign-up and no email-change emails to that address for 30 days, from anyone.
    blocked = sign_up(browser(_app, "10.7.0.2"), "victim@example.com")
    assert blocked.status_code == 403
    assert "asked not to get sign-up emails" in blocked.json()["detail"]
    assert any(month in blocked.json()["detail"] for month in ("January", "February", "March", "December"))
    signed_in = browser(_app, "10.7.0.3", signed_in=True)
    moved = signed_in.post("/api/auth/email", json={"new_email": "victim@example.com", "password": PASSWORD})
    assert moved.status_code == 403
    assert len(sent("victim@example.com")) == 1
    clock.wait(30 * DAY + 60)
    assert sign_up(browser(_app, "10.7.0.2"), "victim@example.com").status_code == 202


def test_a_confirmed_account_cant_be_refused(_app):
    client = browser(_app, "10.8.0.1")
    sign_up(client, "real@example.com")
    [email] = sent("real@example.com")
    assert client.post("/api/auth/verify", json={"token": email.token()}).status_code == 200
    assert refuse(browser(_app, "10.8.0.2"), email.token()).status_code == 410
    assert account("real@example.com") is not None


# ---------------------------------------------------------------- blocking the internet address


def make_and_refuse(app, abuser: str, inbox: str, reporter: str = "10.9.9.9") -> None:
    assert sign_up(browser(app, abuser), inbox).status_code == 202
    [email] = sent(inbox)
    assert refuse(browser(app, reporter), email.token()).status_code == 200


def is_blocked(app, address: str, inbox: str = "next@example.com") -> bool:
    reply = sign_up(browser(app, address), inbox)
    if reply.status_code == 429 and "people reported sign-ups" in reply.json()["detail"]:
        return True
    assert reply.status_code == 202, reply.text
    return False


def test_two_inboxes_reporting_one_address_in_a_day_block_it(_app, no_delays):
    abuser = "10.10.0.1"
    make_and_refuse(_app, abuser, "one@example.com", reporter="10.10.5.1")
    # One report never blocks anyone.
    assert not is_blocked(_app, abuser, "unrelated@example.com")
    make_and_refuse(_app, abuser, "two@example.com", reporter="10.10.5.2")

    blocked = sign_up(browser(_app, abuser), "three@example.com")
    assert blocked.status_code == 429
    detail = blocked.json()["detail"]
    assert detail.startswith("Emails can't be requested from your internet address until ")
    assert 23 * 3600 < int(blocked.headers["Retry-After"]) <= DAY
    client = browser(_app, abuser)
    for path in ("/api/auth/verify/resend", "/api/auth/password/forgot", "/api/auth/delete/request"):
        assert client.post(path, json={"email": EMAIL}).status_code == 429, path
    # Signing in and everything else still work from there, and other addresses aren't blocked.
    assert client.post("/api/auth/login", json={"email": EMAIL, "password": PASSWORD}).status_code == 200
    assert not is_blocked(_app, "10.10.0.2", "elsewhere@example.com")


def test_the_same_ipv6_network_is_one_address(_app, no_delays):
    make_and_refuse(_app, "2001:db8:1:1::10", "v6a@example.com")
    make_and_refuse(_app, "2001:db8:1:1::20", "v6b@example.com", reporter="10.9.9.8")
    assert is_blocked(_app, "2001:db8:1:1::30")
    assert not is_blocked(_app, "2001:db8:1:2::30", "v6c@example.com")


def test_reports_that_arent_abuse_never_block(_app, no_delays, clock):
    person = "10.11.0.1"
    # Someone who signed up and then changed their mind, from the same place.
    make_and_refuse(_app, person, "mine@example.com", reporter=person)
    make_and_refuse(_app, person, "mine2@example.com", reporter=person)
    assert not is_blocked(_app, person, "mine3@example.com")
    # Two reports more than a day apart.
    other = "10.11.0.2"
    make_and_refuse(_app, other, "far1@example.com")
    clock.wait(DAY + 60)
    make_and_refuse(_app, other, "far2@example.com")
    assert not is_blocked(_app, other, "far3@example.com")


def test_repeat_blocks_last_1_4_8_then_30_days(_app, no_delays, clock):
    abuser = "10.12.0.1"
    for round_, days in enumerate((1, 4, 8, 30, 30)):
        make_and_refuse(_app, abuser, f"r{round_}a@example.com")
        make_and_refuse(_app, abuser, f"r{round_}b@example.com", reporter="10.9.9.7")
        reply = sign_up(browser(_app, abuser), f"r{round_}c@example.com")
        assert reply.status_code == 429
        retry = int(reply.headers["Retry-After"])
        assert (days - 1) * DAY < retry <= days * DAY, (round_, retry)
        clock.wait(days * DAY + 60)
    # Forgotten 90 days after the last block: back to 1 day.
    clock.wait(91 * DAY)
    make_and_refuse(_app, abuser, "late1@example.com")
    make_and_refuse(_app, abuser, "late2@example.com", reporter="10.9.9.7")
    reply = sign_up(browser(_app, abuser), "late3@example.com")
    assert int(reply.headers["Retry-After"]) <= DAY


# ---------------------------------------------------------------- the watchdog


def test_the_watchdog_tells_when_sign_up_emails_run_low_and_out(status):
    dog = make_dog(signup_emails_per_day=10)
    count("emails_signup", 7)
    dog.check()
    assert problems(dog) == []
    count("emails_signup", 1)
    dog.check()
    dog.check()
    assert problems(dog) == ["Habits problem: Sign-up emails 80% used"]
    assert "8 of today's 10 sign-up emails are used" in dog.notifier.sent[0][1]  # type: ignore[union-attr]
    count("emails_signup", 2)
    dog.check()
    dog.check()
    assert problems(dog)[1:] == ["Habits problem: Sign-up emails used up"]
    assert "00:00 UTC" in dog.notifier.sent[1][1]  # type: ignore[union-attr]


def test_the_watchdog_tells_when_emails_fail_to_send(status):
    dog = make_dog()
    count("emails_failed", 1, minutes_ago=90)  # too long ago
    dog.check()
    assert problems(dog) == []
    count("emails_failed", 2)
    dog.check()
    dog.check()
    assert problems(dog) == ["Habits problem: Emails failing to send"]
    assert "2 emails couldn't be sent in the last hour" in dog.notifier.sent[0][1]  # type: ignore[union-attr]


def test_expired_report_row_is_refreshed_and_counted_without_cleanup(_app, no_delays):
    abuser = "10.13.0.1"
    origin_hash = email_guard.origin(abuser)
    with OwnerSession() as db:
        db.add(
            models.RateLimit(
                key=limits._key("sign-up reported", f"{origin_hash}\0one@example.com"),
                count=1,
                window_start=0,
                blocked_until=0,
                expires_at=limits.now_ms() - 1000,
            )
        )
        db.commit()

    make_and_refuse(_app, abuser, "one@example.com", reporter="10.13.5.1")
    make_and_refuse(_app, abuser, "two@example.com", reporter="10.13.5.2")
    assert is_blocked(_app, abuser) is True
