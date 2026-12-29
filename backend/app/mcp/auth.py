"""Bearer token authentication, forced RLS scoping, and rate limiting for /mcp."""

from dataclasses import dataclass

from fastapi import HTTPException, Request, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from .. import gate, limits, security
from ..config import get_settings
from ..deps import client_ip
from ..models import McpConnection, User
from ..services import store

TOUCH_INTERVAL_MS = 60_000
_MAX_TOKEN_LEN = 256


@dataclass(frozen=True)
class McpAuth:
    user_id: int
    connection_id: str
    connection_name: str
    kind: str
    can_log_habits: bool
    can_write_habits: bool
    can_read_journal: bool
    can_write_journal: bool
    can_archive_habits: bool
    # True only if the server administrator disabled HABITS_MCP_ENABLED.
    disabled: bool = False

    def has_permission(self, perm: str | None) -> bool:
        if perm is None:
            return True
        return bool(getattr(self, perm, False))


def _unauthorized() -> HTTPException:
    base = get_settings().public_url.rstrip("/")
    return HTTPException(
        status_code=status.HTTP_401_UNAUTHORIZED,
        detail="Missing or invalid MCP access token",
        headers={"WWW-Authenticate": f'Bearer resource_metadata="{base}/.well-known/oauth-protected-resource"'},
    )


def _extract_bearer(request: Request) -> str:
    header = request.headers.get("authorization", "")
    parts = header.split(None, 1)
    if len(parts) != 2 or parts[0].lower() != "bearer":
        raise _unauthorized()
    token = parts[1].strip()
    if not token or len(token) > _MAX_TOKEN_LEN or not token.isascii():
        raise _unauthorized()
    if not (token.startswith(security.PREFIX_ACCESS) or token.startswith(security.PREFIX_PAT)):
        raise _unauthorized()
    return token


def authenticate_mcp(request: Request, db: Session) -> McpAuth:
    """Authenticate an MCP Bearer token, scope DB RLS to the owning user, and throttle touches."""
    token = _extract_bearer(request)
    token_hash = security.hash_token(token)

    user_id = gate.act_as_mcp_token(db, token_hash)
    if user_id is None:
        raise _unauthorized()

    conn = db.scalar(select(McpConnection).where(McpConnection.token_hash == token_hash))
    now = store.now_ms()
    if (
        conn is None
        or conn.user_id != user_id
        or conn.revoked_at is not None
        or (conn.expires_at is not None and conn.expires_at <= now)
    ):
        raise _unauthorized()

    user = db.get(User, user_id)
    if user is None:
        raise _unauthorized()
    disabled = not get_settings().mcp_enabled

    limits.count_request(db, limits.ACCOUNT_REQUESTS, str(user_id))
    limits.clean_up(db)

    if conn.last_used_at is None or (now - conn.last_used_at) >= TOUCH_INTERVAL_MS:
        conn.last_used_at = now
        conn.last_ip = client_ip(request)[:64]

    auth = McpAuth(
        user_id=user_id,
        connection_id=conn.id,
        connection_name=conn.name,
        kind=conn.kind,
        can_log_habits=conn.can_log_habits,
        can_write_habits=conn.can_write_habits,
        can_read_journal=conn.can_read_journal,
        can_write_journal=conn.can_write_journal,
        can_archive_habits=conn.can_archive_habits,
        disabled=disabled,
    )
    db.commit()
    return auth


def check_still_connected(db: Session, auth: McpAuth) -> None:
    """Refuse a call whose connection ended after ``authenticate_mcp``, while
    the call waited."""
    row = db.execute(select(McpConnection.revoked_at).where(McpConnection.id == auth.connection_id)).one_or_none()
    if row is None or row.revoked_at is not None:
        raise _unauthorized()
