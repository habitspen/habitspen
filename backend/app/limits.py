"""Rate limits inside the API, kept in PostgreSQL (table ``rate_limits``).

Every API process shares the same counters, and they survive restarts and
deploys. nginx is the outer wall (deploy/nginx-habits.conf: requests per second
and connections per address); these limits know about accounts, which nginx
can't.

Two kinds:

1. **Failure limits with growing delays** (sign-in, and the current-password
   check of "change password"). A key allows ``free`` attempts; each attempt
   after that must first wait ``first_delay``, then twice as long, and so on,
   up to ``max_delay``. It is never a lockout: once the wait is over, one more
   try is allowed, so a stranger can slow an account down but never shut its
   owner out. A key is forgotten ``forget`` seconds after its last attempt.

   Attempts are counted *before* the password is checked, and given back when
   it was right. So 40 attempts sent at the same moment can't all get through
   before the first one is counted: the rows are locked while counting.

   Sign-in counts three keys at once:
   - the address (an IPv6 address counts as its /64 network, which one
     household or one server usually has whole);
   - the address and the email together;
   - the email from any address, except addresses this account has signed in
     from before (they appear in its sessions). Guessing one account from many
     addresses is slowed down, while its owner, at home, is not.
   Unknown emails are counted exactly like real ones, so the replies reveal
   nothing about which accounts exist.

2. **Ceilings**: at most so many requests per account per minute (one fixed
   window), fewer for the heavy ones (statistics, exports), and at most so
   many seconds of computing statistics per account per minute (measured
   while they run; answers from the cache cost nothing). The account routes
   also have ceilings per day or month (sign-ups and resends per address,
   emails per recipient, email changes per account). The day's email budget
   and "I didn't sign up" are in app/email_guard.py.

Every refusal is a 429 with Retry-After (seconds) and a sentence saying how long
to wait, which both apps show as it is. Rows past ``expires_at`` are removed by
``clean_up``, at most every few minutes per process.
"""

import hashlib
import ipaddress
import math
import threading
from dataclasses import dataclass

from fastapi import HTTPException, status
from sqlalchemy import text
from sqlalchemy.orm import Session

from .config import get_settings
from .services.store import now_ms

SECOND = 1000
MINUTE = 60 * SECOND
HOUR = 60 * MINUTE
DAY = 24 * HOUR


@dataclass(frozen=True)
class Policy:
    """A failure limit with growing delays (see the module docstring)."""

    name: str
    free: int
    first_delay_ms: int
    max_delay_ms: int
    forget_ms: int

    def delay_ms(self, count: int) -> int:
        """How long the attempt after ``count`` counted attempts must wait."""
        if count < self.free:
            return 0
        doublings = min(count - self.free, 40)
        return min(self.first_delay_ms * 2**doublings, self.max_delay_ms)


# Tightened 25 November 2026 (owner's choice): steeper 5s starting delay,
# 8 free tries per address (was 10), and 10 per account from unknown addresses
# (was 20).
SIGN_IN_ADDRESS = Policy("sign-in address", free=8, first_delay_ms=5 * SECOND, max_delay_ms=15 * MINUTE, forget_ms=DAY)
SIGN_IN_PAIR = Policy("sign-in address+email", free=5, first_delay_ms=5 * SECOND, max_delay_ms=15 * MINUTE, forget_ms=DAY)
SIGN_IN_ACCOUNT = Policy("sign-in email", free=10, first_delay_ms=5 * SECOND, max_delay_ms=15 * MINUTE, forget_ms=DAY)
PASSWORD_CHECK = Policy("password check", free=3, first_delay_ms=30 * SECOND, max_delay_ms=HOUR, forget_ms=DAY)

# Accounts (routers/account.py). These count every request, not only failures:
# each one may send an email, and email must not become a way to flood
# someone's inbox or to spoil the sender's reputation.
# - Sign-ups from one address (an IPv6 /64): 4 tries before delays (the owner's
#   choice, 25 November 2026; 5 before).
SIGN_UP_ADDRESS = Policy("sign-up address", free=4, first_delay_ms=MINUTE, max_delay_ms=HOUR, forget_ms=DAY)
# - Requests for a link/code (a new confirmation link, a password reset, a
#   deletion link) from one address: 5 tries before delays (the owner's choice,
#   25 November 2026; 10 before).
EMAIL_REQUESTS = Policy("email requests address", free=5, first_delay_ms=MINUTE, max_delay_ms=HOUR, forget_ms=DAY)
# - Emails to one recipient, whoever asks and whether or not the address has
#   an account (so the limit says nothing about which addresses do).
#   1 free email, then a 1-minute growing cooldown (1m -> 2m -> 4m ... up to
#   1 hour) so accidental double-clicks or bouncing between pages never sends
#   a burst of emails (the owner's choice, 25 November 2026; 5 before).
EMAILS_TO = Policy("emails to address", free=1, first_delay_ms=MINUTE, max_delay_ms=HOUR, forget_ms=DAY)
# - Links tried from one address that turned out unknown, expired or used.
#   Links carry 256 random bits, so this only keeps noise down. Given back
#   when the link works.
LINK_TRIES = Policy("link tries address", free=20, first_delay_ms=SECOND, max_delay_ms=15 * MINUTE, forget_ms=DAY)

# OAuth 2.1 Dynamic Client Registration and Token endpoints (routers/oauth.py).
OAUTH_REGISTER = Policy("oauth register address", free=10, first_delay_ms=10 * SECOND, max_delay_ms=15 * MINUTE, forget_ms=HOUR)
OAUTH_TOKEN = Policy("oauth token address", free=30, first_delay_ms=5 * SECOND, max_delay_ms=15 * MINUTE, forget_ms=HOUR)


def _key(name: str, subject: str) -> str:
    # Hashed: the table never holds an email address someone tried.
    return hashlib.sha256(f"{name}\0{subject}".encode()).hexdigest()


def address(ip: str) -> str:
    """What the address limits count: the address, or an IPv6 address's /64."""
    try:
        parsed = ipaddress.ip_address(ip)
    except ValueError:
        return ip
    if isinstance(parsed, ipaddress.IPv6Address):
        if parsed.ipv4_mapped is not None:
            return str(parsed.ipv4_mapped)
        return str(ipaddress.ip_network(f"{parsed}/64", strict=False))
    return str(parsed)


def wait_words(wait_ms: int) -> str:
    """'40 seconds', '3 minutes', '1 hour': how long, for people."""
    seconds = max(1, math.ceil(wait_ms / SECOND))
    if seconds < 60:
        return "1 second" if seconds == 1 else f"{seconds} seconds"
    minutes = math.ceil(seconds / 60)
    if minutes < 60:
        return "1 minute" if minutes == 1 else f"{minutes} minutes"
    hours = math.ceil(minutes / 60)
    return "1 hour" if hours == 1 else f"{hours} hours"


def too_many(wait_ms: int, sentence: str) -> HTTPException:
    """A 429 whose message says how long to wait. ``sentence`` has {wait}."""
    return HTTPException(
        status.HTTP_429_TOO_MANY_REQUESTS,
        sentence.format(wait=wait_words(wait_ms)),
        headers={"Retry-After": str(max(1, math.ceil(wait_ms / SECOND)))},
    )


# ---------------------------------------------------------------- failure limits


def attempt_stamped(db: Session, keys: list[tuple[Policy, str]]) -> tuple[int, dict[str, int]]:
    """Like :func:`attempt`, also returning each key's written ``blocked_until``
    stamp so :func:`give_back` can clear a cooldown only if no newer attempt
    overwrote it."""
    now = now_ms()
    policies = {_key(policy.name, subject): policy for policy, subject in keys}
    ordered = sorted(policies)  # always lock in the same order: no deadlocks
    db.execute(
        text(
            "INSERT INTO rate_limits (key, count, window_start, blocked_until, expires_at) "
            "SELECT k, 0, :now, 0, :now FROM unnest(CAST(:keys AS text[])) AS k "
            "ON CONFLICT (key) DO NOTHING"
        ),
        {"keys": ordered, "now": now},
    )
    rows = db.execute(
        text(
            "SELECT key, count, window_start, blocked_until, expires_at FROM rate_limits "
            "WHERE key = ANY(CAST(:keys AS text[])) ORDER BY key FOR UPDATE"
        ),
        {"keys": ordered},
    ).all()
    current = []
    wait = 0
    for key, count, window_start, blocked_until, expires_at in rows:
        if expires_at <= now:  # forgotten: start over
            count, window_start, blocked_until = 0, now, 0
        wait = max(wait, blocked_until - now)
        current.append((key, count, window_start))
    if wait > 0:
        return wait, {}
    updates = [
        {
            "key": key,
            "count": count + 1,
            "window_start": window_start,
            "blocked_until": now + policies[key].delay_ms(count + 1),
            "expires_at": now + policies[key].forget_ms,
        }
        for key, count, window_start in current
    ]
    db.execute(
        text(
            "UPDATE rate_limits SET count = :count, window_start = :window_start, "
            "blocked_until = :blocked_until, expires_at = :expires_at WHERE key = :key"
        ),
        updates,
    )
    return 0, {row["key"]: row["blocked_until"] for row in updates}


def attempt(db: Session, keys: list[tuple[Policy, str]]) -> int:
    """Count one attempt against every key, or refuse it.

    Returns 0 when the attempt may go ahead (it is then counted on every key),
    or how many milliseconds to wait when any key says it must wait first (then
    nothing is counted). The caller commits straight away, so other requests
    see the count before the password is even checked.
    """
    wait, _ = attempt_stamped(db, keys)
    return wait


def give_back(
    db: Session,
    keys: list[tuple[Policy, str]],
    stamps: dict[str, int] | None = None,
) -> None:
    """Undo one counted attempt on each key (it turned out to be right).

    When ``stamps`` from :func:`attempt_stamped` is provided, also clears
    ``blocked_until`` for keys whose ``blocked_until`` still equals the stamp
    this attempt wrote.
    """
    if not keys:
        return
    hashed = [_key(policy.name, subject) for policy, subject in keys]
    if not stamps:
        db.execute(
            text("UPDATE rate_limits SET count = greatest(count - 1, 0) WHERE key = ANY(CAST(:keys AS text[]))"),
            {"keys": hashed},
        )
        return
    for key in hashed:
        stamp = stamps.get(key)
        if stamp is None:
            db.execute(
                text("UPDATE rate_limits SET count = greatest(count - 1, 0) WHERE key = :key"),
                {"key": key},
            )
        else:
            db.execute(
                text(
                    "UPDATE rate_limits SET count = greatest(count - 1, 0), "
                    "blocked_until = CASE WHEN blocked_until = :stamp THEN 0 ELSE blocked_until END "
                    "WHERE key = :key"
                ),
                {"key": key, "stamp": stamp},
            )


def forget(db: Session, keys: list[tuple["Policy | Ceiling", str]]) -> None:
    """Drop these keys (failure limits or ceilings) altogether."""
    db.execute(
        text("DELETE FROM rate_limits WHERE key = ANY(CAST(:keys AS text[]))"),
        {"keys": [_key(policy.name, subject) for policy, subject in keys]},
    )


# ---------------------------------------------------------------- ceilings


@dataclass(frozen=True)
class Ceiling:
    name: str
    window_ms: int
    setting: str  # the app/config.py setting with the number per window

    def limit(self) -> int:
        return getattr(get_settings(), self.setting)


ACCOUNT_REQUESTS = Ceiling("account requests", MINUTE, "account_requests_per_minute")
HEAVY_REQUESTS = Ceiling("account heavy requests", MINUTE, "account_heavy_requests_per_minute")
# Paths that count against HEAVY_REQUESTS too: work that grows with the account.
# (Asking how an import is going, /api/imports/..., is not.)
HEAVY_PATHS = ("/api/stats/", "/api/export")
HEAVY_PATH = "/api/import"
IMPORTS_PER_MINUTE = Ceiling("account imports", MINUTE, "imports_per_account_per_minute")
OAUTH_REGISTERS_PER_DAY = Ceiling(
    "oauth registers per address per day", DAY, "oauth_registers_per_address_per_day"
)
# Milliseconds spent computing statistics (routers/stats.py), per minute.
STATS_TIME = Ceiling("account statistics time", MINUTE, "account_stats_seconds_per_minute")


# Accounts (routers/account.py), per day or month (a window from the first
# request), on top of the growing delays above.
SIGN_UPS_PER_DAY = Ceiling("sign-ups per address per day", DAY, "signups_per_address_per_day")
RESENDS_PER_DAY = Ceiling("resends per address per day", DAY, "resends_per_address_per_day")
EMAILS_TO_PER_DAY = Ceiling("emails to address per day", DAY, "emails_to_address_per_day")
EMAIL_CHANGES_PER_DAY = Ceiling("email changes per day", DAY, "email_changes_per_day")
EMAIL_CHANGES_PER_MONTH = Ceiling("email changes per month", 30 * DAY, "email_changes_per_month")
# Password reset codes tried per typed email address (routers/account.py),
# whether or not it has an account, so the answers say nothing about which
# addresses do. A code has six digits: after ``reset_code_tries`` the code
# stops working. Asking for a new code (a new email, which the limits above
# count) forgets the count.
RESET_CODE_TRIES = Ceiling("reset code tries per email", DAY, "reset_code_tries")


def count_try(db: Session, ceiling: Ceiling, subject: str) -> int:
    """Count one try in the window and return the count so far, this one
    included, without refusing anything: the caller decides what the number
    means. Commit before acting on it, so tries made at the same moment each
    see their own number."""
    count, _ = _add(db, ceiling, subject, 1, now_ms())
    return count


def is_heavy(path: str) -> bool:
    return path == HEAVY_PATH or path.startswith(HEAVY_PATHS)


def count_request(
    db: Session,
    ceiling: Ceiling,
    subject: str,
    amount: int = 1,
    sentence: str = "Too many requests. Try again in {wait}.",
) -> int:
    """Count one request; raise 429 when the window's ceiling is reached.

    A refused request isn't counted: the caller doesn't commit then.
    Returns the count so far in this window.
    """
    now = now_ms()
    window = ceiling.window_ms
    count, window_start = _add(db, ceiling, subject, amount, now)
    if count > ceiling.limit():
        raise too_many(window_start + window - now, sentence)
    return count


def check_stats_time(db: Session, subject: str) -> None:
    """Raise 429 if this account used up its statistics time for this minute.

    Only reads, so it works inside a read-only request's snapshot.
    """
    now = now_ms()
    row = db.execute(
        text("SELECT count, window_start FROM rate_limits WHERE key = :key"),
        {"key": _key(STATS_TIME.name, subject)},
    ).one_or_none()
    if row is None or row.window_start + STATS_TIME.window_ms <= now:
        return
    if row.count >= STATS_TIME.limit() * SECOND:
        raise too_many(
            row.window_start + STATS_TIME.window_ms - now, "Too many statistics requests. Try again in {wait}."
        )


def charge_stats_time(db: Session, subject: str, milliseconds: int) -> None:
    """Add time spent computing statistics to this minute's total, and commit."""
    _add(db, STATS_TIME, subject, max(1, milliseconds), now_ms())
    db.commit()


def _add(db: Session, ceiling: Ceiling, subject: str, amount: int, now: int) -> tuple[int, int]:
    """Add ``amount`` to the counter of this window; (count, window start)."""
    window = ceiling.window_ms
    return db.execute(
        text(
            "INSERT INTO rate_limits AS r (key, count, window_start, blocked_until, expires_at) "
            "VALUES (:key, :amount, :now, 0, :now + :window) "
            "ON CONFLICT (key) DO UPDATE SET "
            "  count = CASE WHEN r.window_start + :window <= :now THEN :amount ELSE r.count + :amount END, "
            "  window_start = CASE WHEN r.window_start + :window <= :now THEN :now ELSE r.window_start END, "
            "  expires_at = CASE WHEN r.window_start + :window <= :now THEN :now ELSE r.window_start END + :window "
            "RETURNING count, window_start"
        ),
        {"key": _key(ceiling.name, subject), "now": now, "window": window, "amount": amount},
    ).one()  # type: ignore[return-value]


# ---------------------------------------------------------------- clean-up

CLEAN_UP_EVERY_MS = 5 * MINUTE
_next_clean_up = 0
_clean_up_lock = threading.Lock()


def clean_up(db: Session) -> None:
    """Remove forgotten counters, at most every few minutes per process."""
    global _next_clean_up
    now = now_ms()
    with _clean_up_lock:
        if now < _next_clean_up:
            return
        _next_clean_up = now + CLEAN_UP_EVERY_MS
    db.execute(text("DELETE FROM rate_limits WHERE expires_at < :now"), {"now": now})


def reset_clean_up_timer() -> None:
    """For tests: let the next call clean up at once."""
    global _next_clean_up
    _next_clean_up = 0
