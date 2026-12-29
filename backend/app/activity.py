"""Recent activity: each account's security events, and the emails about them.

Recorded (models.Activity), each with its time, the device and its network
address: sign-ins (marked when the device is new), failed sign-ins (a wrong
password for the account; repeats from one address within an hour are one
row with a count), password changes (in Settings, or with an emailed reset
link), password-reset requests, email changes (asked for, and done), devices
signed out (one, every other one, or every one through "This wasn't me"),
exports, and requests from the public deletion page. Both apps show them in
Settings, "Recent activity", with ``title`` as the words. They are kept
``activity_days`` (90, the owner's choice; the housekeeping job removes older
ones), go with the account when it is deleted, and are in the JSON export.

**A new device** is one this account has never signed in from, as far as the
last ``activity_days`` go. Each device has an id of its own: browsers get a
random one in a cookie (``habits_device``, sent only to /api/auth/) the first
time they sign in, and the phone app (from 1.4.0) keeps one and sends it with
each sign-in. Older phones are known by their name and platform. Only a hash
of the id is stored. The account's very first sign-in (nothing before it at
all) is not "new": that is the person who just signed up.

**Security emails** (app/emails.py): a sign-in from a new device (only when
the account switched these on in Settings, ``users.sign_in_emails``), a changed
password (in Settings or with an emailed reset code) and a changed email address (to the
old address). Each has a "This wasn't me" link (an emailed link with purpose
``not_me``, lasting ``not_me_link_days``) that holds the address it was sent
to. Its page (the web app's /not-me) asks for one button press, then
(routers/account.py, ``not_me``) every device is signed out, every other open
link is used up (a pending email change, say), the account goes back to the
address the link was sent to if it has another one by now, which devices are
known is forgotten, and a fresh reset code goes to that address, never to
another (the owner's choice: the link itself can't set a password). Links sent
since to other addresses then end (``end_links_sent_elsewhere``). They also end
when the account is moved back to such an address in Settings, and the address
it leaves then gets its email without a link.
"""

import hashlib
import secrets
from typing import Any

from fastapi import Request, Response
from sqlalchemy import exists, func, select, text, update
from sqlalchemy.orm import Session

from .config import get_settings
from .models import LINK_NOT_ME, Activity, AuthSession, EmailLink
from .security import new_session_token
from .services.store import now_ms

DEVICE_COOKIE = "habits_device"
# Browsers cap cookie lifetimes at 400 days.
DEVICE_COOKIE_MAX_AGE = 400 * 24 * 60 * 60
DAY_MS = 24 * 60 * 60 * 1000


def client_ip(request: Request) -> str:
    return request.client.host if request.client else ""


def describe_device(user_agent: str) -> str:
    """A readable device name from a browser's User-Agent string."""
    ua = user_agent.lower()
    browser = next(
        (
            name
            for key, name in (
                ("edg/", "Edge"),
                ("opr/", "Opera"),
                ("firefox/", "Firefox"),
                ("chrome/", "Chrome"),
                ("safari/", "Safari"),
            )
            if key in ua
        ),
        "Browser",
    )
    system = next(
        (
            name
            for key, name in (
                ("android", "Android"),
                ("iphone", "iPhone"),
                ("ipad", "iPad"),
                ("windows", "Windows"),
                ("mac os", "Mac"),
                ("linux", "Linux"),
            )
            if key in ua
        ),
        "",
    )
    return f"{browser} on {system}" if system else browser


def request_device(request: Request, device_name: str = "", platform: str = "") -> tuple[str, str]:
    """(device, platform) for an event from a request without a session."""
    name = device_name or describe_device(request.headers.get("user-agent", ""))
    return name[:100], platform[:20]


def record(
    db: Session,
    user_id: int,
    kind: str,
    *,
    device: str = "",
    platform: str = "",
    ip: str = "",
    session_id: str | None = None,
    detail: str = "",
    device_key: str | None = None,
) -> None:
    """Add one event to the account's activity. The request must already act
    for this account (db.act_as); the caller commits."""
    db.add(
        Activity(
            user_id=user_id,
            at=now_ms(),
            kind=kind,
            device=device[:100],
            platform=platform[:20],
            ip=ip[:64],
            session_id=session_id,
            detail=detail[:254],
            device_key=device_key,
        )
    )


def record_by_session(
    db: Session, session: AuthSession, request: Request, kind: str, detail: str = ""
) -> None:
    """An event done by a signed-in device."""
    record(
        db,
        session.user_id,
        kind,
        device=session.device_name,
        platform=session.platform,
        ip=client_ip(request),
        session_id=session.id,
        detail=detail,
    )


def record_failed_sign_in(db: Session, user_id: int | None, request: Request, device: str, platform: str) -> None:
    """A wrong password for this account. The request doesn't act for the
    account (it hasn't proved anything), so this goes through the one
    database function that may add this kind of row (migration 0007). With
    no account (an unknown address) it records nothing, in the same time."""
    db.execute(
        text("SELECT gate.record_failed_sign_in(:account, :at, :address, :device, :platform)"),
        {"account": user_id, "at": now_ms(), "address": client_ip(request), "device": device, "platform": platform},
    )


# ---------------------------------------------------------------- devices


def _hash(value: str) -> str:
    return hashlib.sha256(value.encode()).hexdigest()


def device_key(request: Request, response: Response, platform: str, device_id: str, device_name: str) -> str:
    """The hash that identifies this device across sign-ins. A browser
    without the device cookie gets one now."""
    if device_id:
        return _hash(f"id:{device_id}")
    if platform == "web":
        cookie = request.cookies.get(DEVICE_COOKIE, "")
        if not (20 <= len(cookie) <= 100 and cookie.replace("-", "").replace("_", "").isalnum()):
            cookie = secrets.token_urlsafe(32)
            response.set_cookie(
                DEVICE_COOKIE,
                cookie,
                max_age=DEVICE_COOKIE_MAX_AGE,
                httponly=True,
                secure=get_settings().cookie_secure,
                samesite="lax",
                path="/api/auth",
            )
        return _hash(f"cookie:{cookie}")
    # Phones before 1.4.0 send no id of their own: their name and platform.
    return _hash(f"name:{platform}:{device_name}")


def is_new_device(db: Session, user_id: int, key: str) -> bool:
    """True for a device this account never signed in from (within the
    activity kept), unless this is the account's first sign-in ever."""
    known = db.scalar(
        select(exists().where(Activity.user_id == user_id, Activity.kind == "sign_in", Activity.device_key == key))
    )
    if known:
        return False
    earlier = db.scalar(select(exists().where(Activity.user_id == user_id, Activity.kind == "sign_in"))) or db.scalar(
        select(exists().where(AuthSession.user_id == user_id))
    )
    return bool(earlier)


def forget_devices(db: Session, user_id: int) -> None:
    """Every device counts as new again ("This wasn't me")."""
    db.execute(
        update(Activity)
        .where(Activity.user_id == user_id, Activity.device_key.is_not(None))
        .values(device_key=None)
        .execution_options(synchronize_session=False)
    )


# ---------------------------------------------------------------- how it reads


def title(row: Activity) -> str:
    kind, detail, count = row.kind, row.detail, row.count
    if kind == "sign_in":
        return "Signed in from a new device" if detail == "new" else "Signed in"
    if kind == "sign_in_failed":
        return "Failed sign-in" if count <= 1 else f"{count} failed sign-ins"
    if kind == "password_changed":
        return "Password reset by email" if detail == "reset" else "Password changed"
    if kind == "reset_requested":
        return "Password reset code requested"
    if kind == "email_change_requested":
        return "Email change requested"
    if kind == "email_changed":
        return f"Email address changed to {detail}" if detail else "Email address changed"
    if kind == "signed_out":
        # detail: the device that was signed out, or "this device" (signing out).
        if detail == "this device":
            return "Signed out"
        return f"Signed out {detail}" if detail else "Signed out a device"
    if kind == "signed_out_others":
        return "Signed out every other device"
    if kind == "signed_out_everywhere":
        return "Signed out every device (“This wasn’t me”)"
    if kind == "export":
        return f"Data exported ({detail.upper()})" if detail else "Data exported"
    if kind == "import":
        return f"Data imported ({detail})" if detail else "Data imported"
    if kind == "deletion_requested":
        return "Account deletion link requested"
    if kind == "mcp_connected":
        return f"Connected AI app ({detail})" if detail else "Connected AI app"
    if kind == "mcp_key_created":
        return f"Created AI access key ({detail})" if detail else "Created AI access key"
    if kind == "mcp_permissions_changed":
        return f"Changed AI permissions ({detail})" if detail else "Changed AI permissions"
    if kind == "mcp_revoked":
        return f"Revoked AI access ({detail})" if detail else "Revoked AI access"
    return "Account activity"


def listed(db: Session, user_id: int, current_session: str | None, offset: int, limit: int) -> dict[str, Any]:
    rows = db.scalars(
        select(Activity)
        .where(Activity.user_id == user_id)
        .order_by(Activity.at.desc(), Activity.id.desc())
        .offset(offset)
        .limit(limit + 1)
    ).all()
    items = [
        {
            "id": row.id,
            "at": row.at,
            "kind": row.kind,
            "title": title(row),
            "device": row.device,
            "platform": row.platform,
            "ip": row.ip,
            "count": row.count,
            "current": row.session_id is not None and row.session_id == current_session,
        }
        for row in rows[:limit]
    ]
    return {"items": items, "more": len(rows) > limit}


def exported(row: Activity) -> dict[str, Any]:
    from datetime import UTC, datetime

    return {
        "at": datetime.fromtimestamp(row.at / 1000, UTC).isoformat(timespec="seconds"),
        "what": title(row),
        "kind": row.kind,
        "device": row.device,
        "platform": row.platform,
        "address": row.ip,
        "count": row.count,
    }


# ---------------------------------------------------------------- "This wasn't me"


def not_me_link(db: Session, user_id: int, sent_to: str) -> str:
    """A new "This wasn't me" link for a security email; returns its secret
    (only the hash is stored). ``sent_to``: the address the email goes to. The
    link puts it back if the account has another one by the time it is pressed.
    The request acts for the account; the caller commits."""
    token, token_hash = new_session_token()
    now = now_ms()
    db.add(
        EmailLink(
            token_hash=token_hash,
            user_id=user_id,
            purpose=LINK_NOT_ME,
            new_email=sent_to,
            created_at=now,
            expires_at=now + get_settings().not_me_link_days * DAY_MS,
        )
    )
    return token


def end_links_sent_elsewhere(db: Session, user_id: int, address: str) -> bool:
    """The account is with whoever reads ``address`` now: they pressed a "This
    wasn't me" link sent there, or moved the account back to it. Links sent to
    other addresses since the first open one went to this address end: whoever
    took the account may hold them. Older links stay, so the earliest address
    with an open link always wins, and nobody can end its links by moving the
    account about. Returns whether ``address`` had an open link."""
    now = now_ms()
    open_links = (EmailLink.user_id == user_id, EmailLink.purpose == LINK_NOT_ME, EmailLink.used_at.is_(None))
    first = db.scalar(
        select(func.min(EmailLink.created_at)).where(
            *open_links, EmailLink.new_email == address, EmailLink.expires_at > now
        )
    )
    if first is None:
        return False
    db.execute(
        update(EmailLink)
        .where(*open_links, EmailLink.created_at > first, EmailLink.new_email.is_distinct_from(address))
        .values(used_at=now)
    )
    return True


def address_changed_since(db: Session, user_id: int, when: int) -> bool:
    """Whether the account got another email address after ``when``."""
    changed = exists().where(Activity.user_id == user_id, Activity.kind == "email_changed", Activity.at > when)
    return bool(db.scalar(select(changed)))
