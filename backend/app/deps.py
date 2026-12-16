from dataclasses import dataclass
from typing import Annotated

from fastapi import Depends, HTTPException, Request, status
from sqlalchemy import exists, select
from sqlalchemy.orm import Session

from . import gate, limits
from .config import get_settings
from .db import get_db
from .errors import Refused
from .models import AuthSession, DeletedAccountSession, User
from .security import CSRF_HEADER, CSRF_VALUE, SESSION_COOKIE, hash_token
from .services.store import lock_user, now_ms
from .versions import check as check_version

SAFE_METHODS = {"GET", "HEAD", "OPTIONS"}
# How often a session's "last used" time is refreshed.
TOUCH_INTERVAL_MS = 60_000
DAY_MS = 24 * 60 * 60 * 1000
ACCOUNT_DELETED = "This account was deleted, so its data was removed from the server."


@dataclass
class Auth:
    user: User
    session: AuthSession


def client_ip(request: Request) -> str:
    return request.client.host if request.client else ""


def get_auth(request: Request, db: Annotated[Session, Depends(get_db)]) -> Auth:
    """Identify the caller from a bearer token (mobile) or session cookie (browser)."""
    token: str | None = None
    via_cookie = False
    header = request.headers.get("authorization", "")
    if header.lower().startswith("bearer "):
        token = header[7:].strip()
    elif cookie := request.cookies.get(SESSION_COOKIE):
        token = cookie
        via_cookie = True

    settings = get_settings()
    secure_flag = "; Secure" if settings.cookie_secure else ""
    unauthorized = HTTPException(
        status.HTTP_401_UNAUTHORIZED,
        "Not signed in",
        headers={"Set-Cookie": f"{SESSION_COOKIE}=; Max-Age=0; Path=/; HttpOnly; SameSite=Lax{secure_flag}"}
        if via_cookie
        else None,
    )
    if not token:
        raise unauthorized
    if (
        via_cookie
        and request.method not in SAFE_METHODS
        and request.headers.get(CSRF_HEADER) != CSRF_VALUE
    ):
        raise HTTPException(status.HTTP_403_FORBIDDEN, "Missing request header")

    token_hash = hash_token(token)
    # The database shows the API only the current account's rows (app/db.py).
    # The token names it, through the one function that may look a session up
    # by its hash (app/gate.py); an ended session is refused just below, before
    # anything else happens.
    found = None
    if gate.act_as_session(db, token_hash) is not None:
        found = db.execute(
            select(AuthSession, User)
            .join(User, User.id == AuthSession.user_id)
            .where(AuthSession.token_hash == token_hash)
        ).one_or_none()
    if found is None and db.scalar(select(exists().where(DeletedAccountSession.token_hash == token_hash))):
        # The account was deleted (routers/account.py): the phone removes its
        # copy of the data instead of keeping it for the next sign-in.
        raise Refused(
            status.HTTP_401_UNAUTHORIZED, ACCOUNT_DELETED, "account_deleted", headers=unauthorized.headers
        )
    now = now_ms()
    if found is None:
        raise unauthorized
    session, user = found
    if (
        session.revoked_at is not None
        or session.expires_at <= now
        # Sessions from when they lasted 90 days end on the shorter rule too.
        or session.last_used_at + settings.session_days * DAY_MS <= now
    ):
        raise unauthorized
    # An app too old for this server gets 426 (app/versions.py).
    check_version(request, session.platform)

    # The per-account ceilings (app/limits.py). Their table is UNLOGGED, so
    # counting doesn't make this commit wait for the disk. Sign-out is exempt so
    # a browser at its ceiling can still switch or leave an account cleanly.
    if request.url.path != "/api/auth/logout":
        limits.count_request(db, limits.ACCOUNT_REQUESTS, str(user.id))
        if request.url.path.startswith(limits.HEAVY_PATHS):
            limits.count_request(db, limits.HEAVY_REQUESTS, str(user.id))
        limits.clean_up(db)

    if now - session.last_used_at > TOUCH_INTERVAL_MS:
        session.last_used_at = now
        session.expires_at = now + settings.session_days * DAY_MS
        session.ip = client_ip(request)
    # Ends the sign-in check's transaction (saving the touch above, if any), so
    # the route starts a fresh one.
    db.commit()
    if request.method in SAFE_METHODS:
        # A request that only reads sees the data as it was at one moment, even
        # if a change commits while it runs. Such requests must not write: a
        # write in a REPEATABLE READ transaction can fail when it collides.
        db.connection(execution_options={"isolation_level": "REPEATABLE READ"})
    return Auth(user=user, session=session)


def get_writer(auth: Annotated[Auth, Depends(get_auth)], db: Annotated[Session, Depends(get_db)]) -> Auth:
    """Sign-in check for routes that change the account's data.

    Takes the account's lock before the route reads anything, so a change can't
    be based on data that another request changes meanwhile (services/store.py).
    """
    lock_user(db, auth.user.id)
    return auth


AuthDep = Annotated[Auth, Depends(get_auth)]
WriteAuthDep = Annotated[Auth, Depends(get_writer)]
DbDep = Annotated[Session, Depends(get_db)]
