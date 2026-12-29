import uuid
from typing import Annotated

from fastapi import APIRouter, BackgroundTasks, HTTPException, Query, Request, Response, status
from sqlalchemy import delete, select, update

from .. import activity, ai_connections, emails, gate, limits, mail, monitor, passwords
from ..config import get_settings
from ..db import act_as
from ..deps import DAY_MS, AuthDep, DbDep, WriteAuthDep, client_ip
from ..errors import Refused
from ..models import LINK_NOT_ME, AuthSession, EmailLink, User
from ..schemas import (
    ActivityPage,
    LoginIn,
    LoginOut,
    PasswordChangeIn,
    ProfileUpdate,
    SessionOut,
    UserOut,
    is_uuid,
)
from ..security import (
    SESSION_COOKIE,
    hash_password,
    hash_token,
    new_session_token,
    password_needs_rehash,
    verify_password,
)
from ..services.store import now_ms
from ..versions import check as check_version

router = APIRouter(prefix="/auth", tags=["auth"])

# Browsers cap cookie lifetimes at 400 days. The server-side session expiry
# (which slides forward with use) is what actually decides when a login ends.
COOKIE_MAX_AGE = 400 * 24 * 60 * 60

UNVERIFIED = (
    "Confirm your email address first: open the link we sent you when you signed up. "
    "Can't find it? Send a new one."
)


def _set_cookie(response: Response, token: str) -> None:
    response.set_cookie(
        SESSION_COOKIE,
        token,
        max_age=COOKIE_MAX_AGE,
        httponly=True,
        secure=get_settings().cookie_secure,
        samesite="lax",
        path="/",
    )


def clear_cookie(response: Response) -> None:
    response.delete_cookie(
        SESSION_COOKIE,
        path="/",
        httponly=True,
        secure=get_settings().cookie_secure,
        samesite="lax",
    )


def _revoke_prior_cookie_session(db: DbDep, request: Request) -> None:
    """If this browser already holds a live session cookie, revoke that session
    before issuing a new one so switching accounts leaves no ghost device."""
    prior = request.cookies.get(SESSION_COOKIE)
    if not prior:
        return
    token_hash = hash_token(prior)
    prior_user_id = gate.session_account(db, token_hash)
    if prior_user_id is None:
        return
    act_as(db, prior_user_id)
    prior_session = db.scalar(select(AuthSession).where(AuthSession.token_hash == token_hash).with_for_update())
    now = now_ms()
    if prior_session is not None and prior_session.revoked_at is None and prior_session.expires_at > now:
        prior_session.revoked_at = now
        activity.record_by_session(db, prior_session, request, "signed_out", "this device")
    db.commit()
    act_as(db, None)


@router.post("/login", response_model=LoginOut)
def login(
    body: LoginIn, request: Request, response: Response, background: BackgroundTasks, db: DbDep
) -> LoginOut:
    """Sign in with email and password.

    In order: the app's version, the sign-in limits (counted before the
    password is checked), the password, a confirmed address, then a new
    session (`_open_session`). The phone gets the session's token in the
    reply; a browser gets it as an httpOnly cookie instead.
    """
    # An app too old for this server can't sign in either (app/versions.py).
    check_version(request, body.platform)
    email = body.email.lower()
    ip = client_ip(request)
    # Nobody is signed in yet, so the database shows no account's rows: the
    # gate looks up just what this needs (app/gate.py).
    account = gate.sign_in_account(db, email, ip)

    # Growing delays on failed sign-ins (app/limits.py): per address, per
    # address and email, and per email from addresses this account has never
    # signed in from. The attempt is counted before the password is checked.
    keys = [(limits.SIGN_IN_ADDRESS, limits.address(ip)), (limits.SIGN_IN_PAIR, f"{limits.address(ip)}|{email}")]
    if account is None or not account.known_address:
        keys.append((limits.SIGN_IN_ACCOUNT, email))
    limits.clean_up(db)
    wait, stamps = limits.attempt_stamped(db, keys)
    db.commit()
    if wait:
        monitor.count(monitor.SIGN_INS_LIMITED)
        raise limits.too_many(wait, "Too many failed sign-ins. Try again in {wait}.")

    if not verify_password(account.password_hash if account else None, body.password) or account is None:
        monitor.count(monitor.SIGN_INS_FAILED)
        # In the account's Recent activity (app/activity.py). Called for an
        # unknown address too (it then records nothing), so both take as long.
        device, _ = activity.request_device(request, body.device_name)
        activity.record_failed_sign_in(db, account.user_id if account else None, request, device, body.platform)
        db.commit()
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "Incorrect email or password")
    # Right: this attempt doesn't count, and the owner's own typos from this
    # address are forgiven.
    limits.give_back(db, [key for key in keys if key[0] is not limits.SIGN_IN_PAIR], stamps)
    limits.forget(db, [keys[1]])
    if not account.email_verified:
        # Only someone who knows the password learns this: a wrong one is
        # "Incorrect email or password" like any other (routers/account.py).
        db.commit()
        raise Refused(status.HTTP_403_FORBIDDEN, UNVERIFIED, "email_unverified")

    if body.platform == "web":
        _revoke_prior_cookie_session(db, request)

    # The password proved who this is: from here on the database shows this
    # request the account's own rows, and only those.
    act_as(db, account.user_id)
    user = db.get(User, account.user_id)
    assert user is not None
    if password_needs_rehash(user.password_hash):
        user.password_hash = hash_password(body.password)

    session, token, new_device = _open_session(db, user, body, request, response, ip)
    # A device the account has never used gets a security email with a
    # "This wasn't me" link (app/activity.py), sent after the reply, but only
    # when the account switched those emails on in Settings (the owner's
    # choice: off by default). Recent activity shows the new device either way.
    email_it = new_device and user.sign_in_emails and mail.available()
    not_me = activity.not_me_link(db, user.id, sent_to=user.email) if email_it else None
    db.commit()
    if not_me is not None:
        background.add_task(
            mail.send,
            emails.new_sign_in(user.email, user.display_name, session.device_name, ip, session.created_at, not_me),
        )

    if body.platform == "web":
        _set_cookie(response, token)
        return LoginOut(user=UserOut.model_validate(user), session_id=session.id)
    return LoginOut(user=UserOut.model_validate(user), session_id=session.id, token=token)


def _open_session(
    db: DbDep, user: User, body: LoginIn, request: Request, response: Response, ip: str
) -> tuple[AuthSession, str, bool]:
    """A new session for a sign-in whose password matched, recorded in Recent
    activity. Returns the session, its token (only its hash is stored) and
    whether this is a device the account has never signed in from. Commits
    nothing: the caller does, together with its own changes."""
    settings = get_settings()
    now = now_ms()
    # Housekeeping: forget sessions that ended more than 30 days ago.
    cutoff = now - 30 * DAY_MS
    db.execute(
        delete(AuthSession).where(
            AuthSession.user_id == user.id,
            (AuthSession.expires_at < cutoff) | (AuthSession.revoked_at < cutoff),
        )
    )

    # Is this a device the account has never signed in from? (app/activity.py)
    key = activity.device_key(request, response, body.platform, body.device_id, body.device_name)
    new_device = activity.is_new_device(db, user.id, key)

    user_agent = request.headers.get("user-agent", "")[:300]
    token, token_hash = new_session_token()
    session = AuthSession(
        id=str(uuid.uuid4()),
        user_id=user.id,
        token_hash=token_hash,
        device_name=body.device_name or activity.describe_device(user_agent),
        platform=body.platform,
        user_agent=user_agent,
        ip=ip,
        created_at=now,
        last_used_at=now,
        expires_at=now + settings.session_days * DAY_MS,
    )
    db.add(session)
    db.flush()
    # At most max_devices signed-in devices (default 16): the ones used least
    # recently beyond that are signed out (the new one was used just now).
    devices = settings.max_devices
    surplus = (
        select(AuthSession.id)
        .where(AuthSession.user_id == user.id, AuthSession.revoked_at.is_(None), AuthSession.expires_at > now)
        .order_by(AuthSession.last_used_at.desc(), AuthSession.created_at.desc(), AuthSession.id)
        .offset(devices)
    )
    db.execute(update(AuthSession).where(AuthSession.id.in_(surplus)).values(revoked_at=now))
    activity.record(
        db,
        user.id,
        "sign_in",
        device=session.device_name,
        platform=session.platform,
        ip=ip,
        session_id=session.id,
        detail="new" if new_device else "",
        device_key=key,
    )
    return session, token, new_device


@router.post("/logout", status_code=status.HTTP_204_NO_CONTENT)
def logout(auth: WriteAuthDep, request: Request, response: Response, db: DbDep) -> None:
    auth.session.revoked_at = now_ms()
    activity.record_by_session(db, auth.session, request, "signed_out", "this device")
    db.commit()
    clear_cookie(response)


@router.get("/me", response_model=UserOut)
def me(auth: AuthDep) -> UserOut:
    """The signed-in account."""
    return UserOut.model_validate(auth.user)


@router.patch("/me", response_model=UserOut)
def update_me(body: ProfileUpdate, auth: WriteAuthDep, db: DbDep) -> UserOut:
    """The name and the switch for new sign-in emails; a field left out keeps
    its value."""
    if body.display_name is not None:
        auth.user.display_name = body.display_name
    if body.sign_in_emails is not None:
        auth.user.sign_in_emails = body.sign_in_emails
    db.commit()
    return UserOut.model_validate(auth.user)


@router.post("/password", status_code=status.HTTP_204_NO_CONTENT)
def change_password(
    body: PasswordChangeIn, auth: WriteAuthDep, request: Request, background: BackgroundTasks, db: DbDep
) -> None:
    # Said first, so a weak new password doesn't count as a wrong guess.
    if problem := passwords.problem(body.new_password, auth.user.email):
        raise Refused(status.HTTP_422_UNPROCESSABLE_CONTENT, problem, "weak_password")
    # Someone holding a signed-in device can't guess the real password here
    # quickly either: growing delays after a few wrong ones (app/limits.py).
    key = [(limits.PASSWORD_CHECK, str(auth.user.id))]
    wait = limits.attempt(db, key)
    db.commit()
    if wait:
        raise limits.too_many(wait, "Too many wrong passwords. Try again in {wait}.")
    if not verify_password(auth.user.password_hash, body.current_password):
        raise HTTPException(status.HTTP_400_BAD_REQUEST, "Current password is incorrect")
    limits.forget(db, key)
    auth.user.password_hash = hash_password(body.new_password)
    # Cancels any open emailed link too, such as an email change someone else
    # started (the notice to the old address says so), while leaving open
    # "This wasn't me" links valid for their 7 days.
    db.execute(
        update(EmailLink)
        .where(
            EmailLink.user_id == auth.user.id,
            EmailLink.used_at.is_(None),
            EmailLink.purpose != LINK_NOT_ME,
        )
        .values(used_at=now_ms())
    )
    # A password change signs out every other device, AI apps and keys included.
    ai_connections.end_all(db, auth.user.id, now_ms())
    db.execute(
        update(AuthSession)
        .where(
            AuthSession.user_id == auth.user.id,
            AuthSession.id != auth.session.id,
            AuthSession.revoked_at.is_(None),
        )
        .values(revoked_at=now_ms())
    )
    activity.record_by_session(db, auth.session, request, "password_changed", "settings")
    not_me = activity.not_me_link(db, auth.user.id, sent_to=auth.user.email) if mail.available() else None
    db.commit()
    if not_me is not None:
        background.add_task(
            mail.send,
            emails.password_changed(auth.user.email, auth.user.display_name, now_ms(), False, not_me),
        )


@router.get("/activity", response_model=ActivityPage)
def list_activity(
    auth: AuthDep,
    db: DbDep,
    offset: Annotated[int, Query(ge=0, le=100_000)] = 0,
    limit: Annotated[int, Query(ge=1, le=100)] = 50,
) -> ActivityPage:
    """The account's Recent activity, newest first (app/activity.py)."""
    return ActivityPage.model_validate(activity.listed(db, auth.user.id, auth.session.id, offset, limit))


@router.get("/sessions", response_model=list[SessionOut])
def list_sessions(auth: AuthDep, db: DbDep) -> list[SessionOut]:
    sessions = db.scalars(
        select(AuthSession)
        .where(
            AuthSession.user_id == auth.user.id,
            AuthSession.revoked_at.is_(None),
            AuthSession.expires_at > now_ms(),
        )
        .order_by(AuthSession.last_used_at.desc(), AuthSession.id)
    ).all()
    return [
        SessionOut(
            id=s.id,
            device_name=s.device_name,
            platform=s.platform,
            ip=s.ip,
            created_at=s.created_at,
            last_used_at=s.last_used_at,
            current=s.id == auth.session.id,
        )
        for s in sessions
    ]


@router.post("/sessions/revoke-others", status_code=status.HTTP_204_NO_CONTENT)
def revoke_other_sessions(auth: WriteAuthDep, request: Request, db: DbDep) -> None:
    db.execute(
        update(AuthSession)
        .where(
            AuthSession.user_id == auth.user.id,
            AuthSession.id != auth.session.id,
            AuthSession.revoked_at.is_(None),
        )
        .values(revoked_at=now_ms())
    )
    activity.record_by_session(db, auth.session, request, "signed_out_others")
    db.commit()


@router.delete("/sessions/{session_id}", status_code=status.HTTP_204_NO_CONTENT)
def revoke_session(session_id: str, auth: WriteAuthDep, request: Request, response: Response, db: DbDep) -> None:
    session = db.get(AuthSession, session_id) if is_uuid(session_id) else None
    if session is None or session.user_id != auth.user.id:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "Session not found")
    if session.revoked_at is None:
        session.revoked_at = now_ms()
        which = "this device" if session.id == auth.session.id else session.device_name
        activity.record_by_session(db, auth.session, request, "signed_out", which)
        db.commit()
    if session.id == auth.session.id:
        clear_cookie(response)
