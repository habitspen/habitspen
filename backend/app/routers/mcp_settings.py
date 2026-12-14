"""Settings REST API for managing AI connections and Personal Access Keys (/api/mcp)."""

import uuid

from fastapi import APIRouter, HTTPException, Request, status
from sqlalchemy import func, select
from sqlalchemy.orm import Session

from .. import activity
from ..config import get_settings
from ..deps import AuthDep, DbDep, WriteAuthDep, client_ip
from ..errors import Refused
from ..models import McpConnection
from ..schemas import (
    McpConnectionOut,
    McpConnectionPatchIn,
    McpConnectionsListOut,
    McpKeyCreateIn,
    McpKeyCreateOut,
    McpPermissionsOut,
    is_uuid,
)
from ..security import PREFIX_PAT, new_prefixed_token
from ..services.store import now_ms

router = APIRouter(prefix="/mcp", tags=["mcp"])

PERMISSION_FIELDS = (
    "can_log_habits",
    "can_write_habits",
    "can_read_journal",
    "can_write_journal",
    "can_archive_habits",
)


MCP_DISABLED = "AI connections are disabled on this server."


def require_mcp_enabled() -> None:
    """Refuse AI connection management when a self-hosted server disables MCP."""
    if not get_settings().mcp_enabled:
        raise Refused(status.HTTP_403_FORBIDDEN, MCP_DISABLED, "mcp_disabled")


def _to_out(conn: McpConnection) -> McpConnectionOut:
    return McpConnectionOut(
        id=conn.id,
        kind=conn.kind,  # type: ignore[arg-type]
        name=conn.name,
        client_id=conn.client_id,
        token_prefix=conn.token_prefix,
        permissions=McpPermissionsOut(
            can_log_habits=conn.can_log_habits,
            can_write_habits=conn.can_write_habits,
            can_read_journal=conn.can_read_journal,
            can_write_journal=conn.can_write_journal,
            can_archive_habits=conn.can_archive_habits,
        ),
        created_at=conn.created_at,
        last_used_at=conn.last_used_at,
        last_ip=conn.last_ip,
        expires_at=conn.expires_at,
    )


def _get_active(db: Session, user_id: int, connection_id: str) -> McpConnection:
    if not is_uuid(connection_id):
        raise HTTPException(status.HTTP_404_NOT_FOUND, "AI connection not found")
    conn = db.scalar(
        select(McpConnection).where(
            McpConnection.id == connection_id,
            McpConnection.user_id == user_id,
            McpConnection.revoked_at.is_(None),
        )
    )
    if conn is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "AI connection not found")
    return conn


@router.get("/connections", response_model=McpConnectionsListOut)
def list_connections(auth: AuthDep, db: DbDep) -> McpConnectionsListOut:
    settings = get_settings()
    rows = db.scalars(
        select(McpConnection)
        .where(McpConnection.user_id == auth.user.id, McpConnection.revoked_at.is_(None))
        .order_by(McpConnection.created_at.desc(), McpConnection.id.desc())
    ).all()
    return McpConnectionsListOut(
        server_url=f"{settings.public_url.rstrip('/')}/mcp",
        max_connections=settings.max_mcp_connections,
        connections=[_to_out(row) for row in rows],
    )


@router.post("/keys", response_model=McpKeyCreateOut, status_code=status.HTTP_201_CREATED)
def create_key(body: McpKeyCreateIn, auth: WriteAuthDep, request: Request, db: DbDep) -> McpKeyCreateOut:
    require_mcp_enabled()
    settings = get_settings()
    active_count = int(
        db.scalar(
            select(func.count())
            .select_from(McpConnection)
            .where(McpConnection.user_id == auth.user.id, McpConnection.revoked_at.is_(None))
        )
        or 0
    )
    if active_count >= settings.max_mcp_connections:
        raise HTTPException(
            status.HTTP_422_UNPROCESSABLE_CONTENT,
            f"You can have at most {settings.max_mcp_connections} active AI connections and access keys.",
        )
    raw_secret, secret_hash, secret_prefix = new_prefixed_token(PREFIX_PAT)
    now = now_ms()
    conn = McpConnection(
        id=str(uuid.uuid4()),
        user_id=auth.user.id,
        kind="key",
        name=body.name,
        client_id=None,
        token_prefix=secret_prefix,
        token_hash=secret_hash,
        refresh_token_hash=None,
        expires_at=None,
        refresh_expires_at=None,
        can_log_habits=body.permissions.can_log_habits,
        can_write_habits=body.permissions.can_write_habits,
        can_read_journal=body.permissions.can_read_journal,
        can_write_journal=body.permissions.can_write_journal,
        can_archive_habits=body.permissions.can_archive_habits,
        created_at=now,
        last_used_at=None,
        last_ip="",
    )
    db.add(conn)
    activity.record_by_session(db, auth.session, request, "mcp_key_created", body.name)
    db.commit()
    return McpKeyCreateOut(connection=_to_out(conn), secret=raw_secret)


@router.patch("/connections/{connection_id}", response_model=McpConnectionOut)
def update_connection(
    connection_id: str,
    body: McpConnectionPatchIn,
    auth: WriteAuthDep,
    request: Request,
    db: DbDep,
) -> McpConnectionOut:
    conn = _get_active(db, auth.user.id, connection_id)
    fields = body.model_fields_set
    if "name" in fields:
        conn.name = body.name
    perms_changed = False
    for field in PERMISSION_FIELDS:
        if field in fields:
            new_val = getattr(body, field)
            if getattr(conn, field) != new_val:
                setattr(conn, field, new_val)
                perms_changed = True
    if perms_changed:
        activity.record_by_session(db, auth.session, request, "mcp_permissions_changed", conn.name)
    db.commit()
    return _to_out(conn)


@router.delete("/connections/{connection_id}", status_code=status.HTTP_204_NO_CONTENT)
def revoke_connection(connection_id: str, auth: WriteAuthDep, request: Request, db: DbDep) -> None:
    conn = _get_active(db, auth.user.id, connection_id)
    conn.revoked_at = now_ms()
    activity.record_by_session(db, auth.session, request, "mcp_revoked", conn.name)
    db.commit()
