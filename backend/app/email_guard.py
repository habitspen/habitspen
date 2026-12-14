"""Keeping the server's email from being misused (the owner's choices,
README.md, "Accounts": "Email limits").

Sign-up sends an email to whatever address is typed in, so a stranger could
use Habits to send emails to other people, or use up the provider's daily
allowance so that real people can't sign up or reset a password. Four things
stop that, all kept in ``rate_limits`` (hashed keys, like app/limits.py):

1. **The daily budget.** Every email actually sent is counted per UTC day
   (``record_sent``, called by app/mail.py). Emails a stranger can trigger
   (``SIGNUP_PURPOSES``) may use ``signup_emails_per_day``; everything
   together ``emails_per_day``, so the rest stays for people who already have
   an account. When a part is used up, the route that would send such an
   email refuses *every* request (``check_budget``) until 00:00 UTC, before
   looking anything up, so the refusal says nothing about which addresses
   have accounts. Security emails about something already done are never
   held back.
2. **"I didn't sign up"** (a button page opened from the confirmation
   email): the sign-up is deleted and its address gets no sign-up or
   email-change emails for ``refused_signup_block_days`` (``block_address``).
3. **Blocking the internet address behind it.** Each confirmation link
   remembers a fingerprint of the address that asked for it (``origin``, a
   hash of the address or its IPv6 /64, in ``email_links.requested_from``,
   deleted with the link). When people with two *different* inboxes say "I
   didn't sign up" about sign-ups from one address within a day, that
   address may not ask for emails (sign-up, confirmation again, password
   reset, deletion link) for 1 day, then 4, 8, and 30 for each repeat; the
   steps are forgotten 90 days after the last block. One report never blocks
   anyone, and a report from the address that made the sign-up itself (a
   person who changed their mind) doesn't count.
4. Per-address and per-recipient limits (app/limits.py, routers/account.py).

``rate_limits`` is UNLOGGED: a database crash (not a normal restart or a
deploy) forgets the counts and blocks. That only makes the server more
lenient for a while.
"""

import logging

from fastapi import HTTPException, status
from sqlalchemy import text
from sqlalchemy.orm import Session

from . import limits, monitor
from .config import get_settings
from .db import SessionLocal

log = logging.getLogger("habits")

# Emails anyone can make the server send to an address they type in.
SIGNUP_PURPOSES = frozenset({"verify", "email-change", "email-taken"})
# Never counted: the watchdog's alerts to the owner.
UNCOUNTED_PURPOSES = frozenset({"alert"})

SIGNUP = "signup"
ANY = "any"

# Days an internet address is blocked: the first time, second, third, then always the last.
BLOCK_DAYS = (1, 4, 8, 30)
BLOCK_STEPS_FORGOTTEN_DAYS = 90
# Reports from different inboxes within a day that block an address.
REPORTS_TO_BLOCK = 2

# Names counted for the watchdog (app/monitor.py, app/watchdog.py).
SENT = "emails_sent"
SENT_SIGNUP = "emails_signup"
FAILED = "emails_failed"
BLOCKS = "email_blocks"

SIGNUP_FULL = "Habits Pen can't send more sign-up emails today. Try again in about {wait}."
CHANGE_FULL = "Habits Pen can't send more confirmation emails today. Try again in about {wait}."
ALL_FULL = "Habits Pen can't send more emails today. Try again in about {wait}."


def _day(now: int) -> tuple[int, int]:
    """Today's number (UTC days since 1970) and milliseconds until the next."""
    return now // limits.DAY, limits.DAY - now % limits.DAY


def _budget_key(kind: str, day: int) -> str:
    return limits._key(f"email budget {kind}", str(day))


def used_today(db: Session) -> dict[str, int]:
    """Emails sent today: {"signup": n, "any": n}."""
    day, _ = _day(limits.now_ms())
    keys = {_budget_key(kind, day): kind for kind in (SIGNUP, ANY)}
    rows = db.execute(
        text("SELECT key, count FROM rate_limits WHERE key = ANY(CAST(:keys AS text[]))"), {"keys": list(keys)}
    ).all()
    found = {keys[key]: count for key, count in rows}
    return {SIGNUP: found.get(SIGNUP, 0), ANY: found.get(ANY, 0)}


def check_budget(db: Session, kind: str, sentence: str) -> None:
    """Refuse (429) when today's emails of this kind are used up.

    ``kind`` SIGNUP: emails a stranger can trigger (both parts must have room);
    ANY: emails to people with an account. Reads only.
    """
    settings = get_settings()
    used = used_today(db)
    full = used[ANY] >= settings.emails_per_day
    if kind == SIGNUP:
        full = full or used[SIGNUP] >= settings.signup_emails_per_day
    if full:
        _, left = _day(limits.now_ms())
        raise limits.too_many(left, sentence)


def record_sent(purpose: str) -> None:
    """Count one email that went out (app/mail.py, after sending). Never raises."""
    if purpose in UNCOUNTED_PURPOSES:
        return
    kinds = [ANY, SIGNUP] if purpose in SIGNUP_PURPOSES else [ANY]
    monitor.count(SENT)
    if SIGNUP in kinds:
        monitor.count(SENT_SIGNUP)
    now = limits.now_ms()
    day, left = _day(now)
    try:
        with SessionLocal() as db:
            for kind in kinds:
                db.execute(
                    text(
                        "INSERT INTO rate_limits AS r (key, count, window_start, blocked_until, expires_at) "
                        "VALUES (:key, 1, :now, 0, :expires) "
                        "ON CONFLICT (key) DO UPDATE SET count = r.count + 1"
                    ),
                    # Kept a day past its own, then cleaned up (limits.clean_up).
                    {"key": _budget_key(kind, day), "now": now, "expires": now + left + limits.DAY},
                )
            db.commit()
    except Exception as error:
        log.warning("email not counted: %s", type(error).__name__)


def record_failed(purpose: str) -> None:
    """An email that couldn't be sent at all (app/mail.py)."""
    if purpose not in UNCOUNTED_PURPOSES:
        monitor.count(FAILED)


# ---------------------------------------------------------------- "I didn't sign up"


def origin(ip: str) -> str:
    """The fingerprint of an internet address kept with a confirmation link."""
    return limits._key("email requested from", limits.address(ip))


def _row(db: Session, key: str) -> tuple[int, int] | None:
    """(count, blocked_until) of a live row, or None."""
    row = db.execute(
        text("SELECT count, blocked_until FROM rate_limits WHERE key = :key AND expires_at > :now"),
        {"key": key, "now": limits.now_ms()},
    ).one_or_none()
    return None if row is None else (row.count, row.blocked_until)


def _put(db: Session, key: str, count: int, blocked_until: int, expires_at: int) -> None:
    db.execute(
        text(
            "INSERT INTO rate_limits (key, count, window_start, blocked_until, expires_at) "
            "VALUES (:key, :count, :now, :blocked_until, :expires_at) "
            "ON CONFLICT (key) DO UPDATE SET count = EXCLUDED.count, window_start = EXCLUDED.window_start, "
            "blocked_until = EXCLUDED.blocked_until, expires_at = EXCLUDED.expires_at"
        ),
        {"key": key, "count": count, "now": limits.now_ms(), "blocked_until": blocked_until, "expires_at": expires_at},
    )


def _blocked_address_key(email: str) -> str:
    return limits._key("no sign-up emails", email)


def _blocked_origin_key(origin_: str) -> str:
    return limits._key("email requests blocked", origin_)


def _stamp(when_ms: int) -> str:
    from .emails import stamp  # emails imports mail, which imports this module

    return stamp(when_ms)


def check_address(db: Session, email: str, what: str) -> None:
    """Refuse (403) sign-up or email-change emails to an address that said
    "I didn't sign up" lately. ``what``: "sign-up" or "confirmation"."""
    row = _row(db, _blocked_address_key(email))
    if row is not None and row[1] > limits.now_ms():
        raise HTTPException(
            status.HTTP_403_FORBIDDEN,
            f"That address asked not to get {what} emails from Habits Pen. "
            f"It can be used again after {_stamp(row[1])}.",
        )


def check_origin(db: Session, ip: str) -> None:
    """Refuse (429) requests for emails from a blocked internet address."""
    row = _row(db, _blocked_origin_key(origin(ip)))
    now = limits.now_ms()
    if row is not None and row[1] > now:
        raise limits.too_many(
            row[1] - now,
            "Emails can't be requested from your internet address until "
            f"{_stamp(row[1])}: people reported sign-ups from it that they didn't make.",
        )


def block_address(db: Session, email: str) -> int:
    """No sign-up or email-change emails to this address for a while; returns until when."""
    until = limits.now_ms() + get_settings().refused_signup_block_days * limits.DAY
    _put(db, _blocked_address_key(email), 0, until, until)
    return until


def report(db: Session, email: str, origin_: str | None, reporter_ip: str) -> bool:
    """Someone with this inbox said they didn't sign up; the sign-up came from
    ``origin_``. Blocks that address when another inbox said the same about it
    within a day. Returns True if this report blocked it. The caller commits."""
    if not origin_ or origin_ == origin(reporter_ip):
        return False  # unknown, or the person who signed up changed their mind
    now = limits.now_ms()
    first = db.execute(
        text(
            "INSERT INTO rate_limits AS r (key, count, window_start, blocked_until, expires_at) "
            "VALUES (:key, 1, :now, 0, :expires) "
            "ON CONFLICT (key) DO UPDATE SET count = 1, window_start = :now, blocked_until = 0, expires_at = :expires "
            "WHERE r.expires_at <= :now "
            "RETURNING key"
        ),
        {"key": limits._key("sign-up reported", f"{origin_}\0{email}"), "now": now, "expires": now + limits.DAY},
    ).first()
    if first is None:
        return False  # this inbox already reported this address today
    reports_key = limits._key("sign-ups reported from", origin_)
    reports = db.execute(
        text(
            "INSERT INTO rate_limits AS r (key, count, window_start, blocked_until, expires_at) "
            "VALUES (:key, 1, :now, 0, :expires) "
            "ON CONFLICT (key) DO UPDATE SET count = CASE WHEN r.expires_at <= :now THEN 1 ELSE r.count + 1 END, "
            "expires_at = CASE WHEN r.expires_at <= :now THEN :expires ELSE r.expires_at END "
            "RETURNING count"
        ),
        {"key": reports_key, "now": now, "expires": now + limits.DAY},
    ).scalar_one()
    if reports < REPORTS_TO_BLOCK:
        return False
    steps_key = limits._key("email blocks so far", origin_)
    steps = (_row(db, steps_key) or (0, 0))[0]
    days = BLOCK_DAYS[min(steps, len(BLOCK_DAYS) - 1)]
    until = now + days * limits.DAY
    _put(db, _blocked_origin_key(origin_), 0, until, until)
    _put(db, steps_key, steps + 1, 0, until + BLOCK_STEPS_FORGOTTEN_DAYS * limits.DAY)
    db.execute(text("DELETE FROM rate_limits WHERE key = :key"), {"key": reports_key})
    monitor.count(BLOCKS)
    log.warning("internet address blocked from requesting emails for %d days", days)
    return True
