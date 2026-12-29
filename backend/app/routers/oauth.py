"""OAuth 2.1 discovery, Dynamic Client Registration (RFC 7591), PKCE S256, and token lifecycle."""

import base64
import hashlib
import hmac
import json
import secrets
import uuid
from typing import Annotated, Any
from urllib.parse import parse_qsl, parse_qs, urlencode, urlsplit, urlunsplit

from fastapi import APIRouter, Depends, HTTPException, Query, Request, status
from fastapi.responses import JSONResponse
from sqlalchemy import func, or_, select
from sqlalchemy.orm import Session

from .. import activity, gate, limits
from ..config import get_settings
from ..db import act_as
from ..deps import AuthDep, DbDep, WriteAuthDep, client_ip
from ..models import McpConnection, OAuthClient, OAuthCode, User
from ..schemas import (
    OAuthAuthorizeIn,
    OAuthAuthorizeOut,
    OAuthClientLookupOut,
    OAuthClientRegisterIn,
    OAuthClientRegisterOut,
    one_line,
)
from ..security import PREFIX_ACCESS, PREFIX_CODE, PREFIX_REFRESH, hash_token, new_prefixed_token
from ..services.store import lock_user, now_ms
from .mcp_settings import MCP_DISABLED, require_mcp_enabled

well_known_router = APIRouter(tags=["oauth"])
router = APIRouter(prefix="/oauth", tags=["oauth"])

MINUTE_MS = 60 * 1000
DAY_MS = 24 * 60 * MINUTE_MS


def _oauth_error(error: str, description: str, status_code: int = status.HTTP_400_BAD_REQUEST) -> JSONResponse:
    return JSONResponse({"error": error, "error_description": description}, status_code=status_code)


def _active_connections_count(db: Session, user_id: int) -> int:
    return int(
        db.scalar(
            select(func.count())
            .select_from(McpConnection)
            .where(McpConnection.user_id == user_id, McpConnection.revoked_at.is_(None))
        )
        or 0
    )


def _pkce_s256(verifier: str) -> str:
    digest = hashlib.sha256(verifier.encode("ascii")).digest()
    return base64.urlsafe_b64encode(digest).rstrip(b"=").decode("ascii")


async def _oauth_payload(request: Request) -> dict[str, Any]:
    raw = await request.body()
    if not raw:
        return {}
    ctype = request.headers.get("content-type", "").split(";", 1)[0].strip().lower()
    if ctype == "application/x-www-form-urlencoded":
        parsed = parse_qs(raw.decode("utf-8", errors="replace"), keep_blank_values=True)
        return {k: v[-1] if v else "" for k, v in parsed.items()}
    try:
        data = json.loads(raw)
        return data if isinstance(data, dict) else {}
    except (json.JSONDecodeError, UnicodeDecodeError):
        return {}


def _limit_ip(
    db: Session, policy: limits.Policy, request: Request, message: str
) -> tuple[list[tuple[limits.Policy, str]], dict[str, int]]:
    key = [(policy, limits.address(client_ip(request)))]
    wait, stamps = limits.attempt_stamped(db, key)
    if wait:
        db.commit()
        raise limits.too_many(wait, message)
    db.commit()
    return key, stamps


# ---------------------------------------------------------------- discovery (.well-known)


@well_known_router.get("/.well-known/oauth-protected-resource")
@well_known_router.get("/.well-known/oauth-protected-resource/mcp")
def oauth_protected_resource() -> dict[str, Any]:
    base = get_settings().public_url.rstrip("/")
    return {
        "resource": f"{base}/mcp",
        "authorization_servers": [base],
        "bearer_methods_supported": ["header"],
    }


@well_known_router.get("/.well-known/oauth-authorization-server")
def oauth_authorization_server() -> dict[str, Any]:
    base = get_settings().public_url.rstrip("/")
    return {
        "issuer": base,
        "authorization_endpoint": f"{base}/oauth/authorize",
        "token_endpoint": f"{base}/api/oauth/token",
        "registration_endpoint": f"{base}/api/oauth/register",
        "revocation_endpoint": f"{base}/api/oauth/revoke",
        "response_types_supported": ["code"],
        "grant_types_supported": ["authorization_code", "refresh_token"],
        "code_challenge_methods_supported": ["S256"],
        "token_endpoint_auth_methods_supported": ["none"],
    }


# ---------------------------------------------------------------- Dynamic Client Registration & Consent


@router.post("/register", response_model=OAuthClientRegisterOut, status_code=status.HTTP_201_CREATED)
def register_client(body: OAuthClientRegisterIn, request: Request, db: DbDep) -> OAuthClientRegisterOut:
    ip = client_ip(request)
    _limit_ip(db, limits.OAUTH_REGISTER, request, "Too many client registrations. Try again in {wait}.")
    limits.count_request(
        db,
        limits.OAUTH_REGISTERS_PER_DAY,
        limits.address(ip),
        sentence="Too many client registrations today. Try again in {wait}.",
    )
    settings = get_settings()
    total_clients = int(db.scalar(select(func.count()).select_from(OAuthClient)) or 0)
    if total_clients >= settings.max_oauth_clients:
        raise HTTPException(
            status.HTTP_503_SERVICE_UNAVAILABLE,
            "Client registration is temporarily unavailable. Try again later.",
        )
    now = now_ms()
    client_id = f"hp_client_{secrets.token_urlsafe(18)}"
    client = OAuthClient(
        client_id=client_id,
        client_name=body.client_name,
        redirect_uris=body.redirect_uris,
        created_at=now,
        last_used_at=now,
        created_ip=ip[:64],
    )
    db.add(client)
    db.commit()
    return OAuthClientRegisterOut(
        client_id=client_id,
        client_name=body.client_name,
        redirect_uris=body.redirect_uris,
        grant_types=["authorization_code", "refresh_token"],
        response_types=["code"],
        client_id_issued_at=now // 1000,
    )


@router.get("/client/{client_id}", response_model=OAuthClientLookupOut)
def lookup_client(
    client_id: str,
    auth: AuthDep,
    db: DbDep,
    redirect_uri: Annotated[str | None, Query(max_length=500)] = None,
) -> OAuthClientLookupOut:
    client = db.get(OAuthClient, client_id)
    if client is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "Unknown OAuth client")
    valid = True if redirect_uri is None else redirect_uri in (client.redirect_uris or [])
    if redirect_uri is not None and not valid:
        raise HTTPException(status.HTTP_400_BAD_REQUEST, "redirect_uri does not match registered client")
    return OAuthClientLookupOut(client_id=client.client_id, client_name=client.client_name, redirect_uri_valid=valid)


@router.post("/authorize", response_model=OAuthAuthorizeOut)
def authorize(body: OAuthAuthorizeIn, auth: WriteAuthDep, db: DbDep) -> OAuthAuthorizeOut:
    require_mcp_enabled()
    settings = get_settings()
    client = db.get(OAuthClient, body.client_id)
    if client is None or body.redirect_uri not in (client.redirect_uris or []):
        raise HTTPException(status.HTTP_400_BAD_REQUEST, "Invalid client_id or redirect_uri")
    if _active_connections_count(db, auth.user.id) >= settings.max_mcp_connections:
        raise HTTPException(
            status.HTTP_422_UNPROCESSABLE_CONTENT,
            f"You can have at most {settings.max_mcp_connections} active AI connections and access keys.",
        )

    now = now_ms()
    raw_code, code_hash, _ = new_prefixed_token(PREFIX_CODE)
    conn_name = one_line(body.connection_name or client.client_name)[:60].strip() or "AI App"
    db.add(
        OAuthCode(
            code_hash=code_hash,
            user_id=auth.user.id,
            client_id=client.client_id,
            redirect_uri=body.redirect_uri,
            code_challenge=body.code_challenge,
            code_challenge_method=body.code_challenge_method,
            connection_name=conn_name,
            permissions=body.permissions.model_dump(),
            created_at=now,
            expires_at=now + settings.oauth_code_minutes * MINUTE_MS,
        )
    )
    client.last_used_at = now
    db.commit()

    parts = urlsplit(body.redirect_uri)
    params = parse_qsl(parts.query, keep_blank_values=True)
    params.append(("code", raw_code))
    if body.state is not None:
        params.append(("state", body.state))
    redirect_to = urlunsplit((parts.scheme, parts.netloc, parts.path, urlencode(params), ""))
    return OAuthAuthorizeOut(redirect_to=redirect_to)


# ---------------------------------------------------------------- token & revocation


@router.post("/token")
def token_endpoint(
    request: Request,
    db: DbDep,
    payload: Annotated[dict[str, Any], Depends(_oauth_payload)],
):
    key, stamps = _limit_ip(db, limits.OAUTH_TOKEN, request, "Too many token requests. Try again in {wait}.")
    grant_type = str(payload.get("grant_type") or "")
    settings = get_settings()
    ip = client_ip(request)
    now = now_ms()

    if grant_type == "authorization_code":
        code = payload.get("code")
        redirect_uri = payload.get("redirect_uri")
        client_id = payload.get("client_id")
        code_verifier = payload.get("code_verifier")
        if not all(isinstance(v, str) and v for v in (code, redirect_uri, client_id, code_verifier)):
            return _oauth_error("invalid_request", "Missing required parameters")
        if not (43 <= len(code_verifier) <= 128) or not code_verifier.isascii():
            return _oauth_error("invalid_grant", "Invalid code_verifier")

        owner = gate.oauth_code_account(db, hash_token(code))
        if owner is None:
            return _oauth_error("invalid_grant", "Authorization code is invalid or expired")
        act_as(db, owner)
        lock_user(db, owner)
        code_row = db.scalar(
            select(OAuthCode).where(OAuthCode.code_hash == hash_token(code)).with_for_update()
        )
        if (
            code_row is None
            or code_row.used_at is not None
            or code_row.expires_at <= now
            or code_row.client_id != client_id
            or code_row.redirect_uri != redirect_uri
        ):
            return _oauth_error("invalid_grant", "Authorization code is invalid, expired, or already used")
        if not hmac.compare_digest(_pkce_s256(code_verifier), code_row.code_challenge):
            return _oauth_error("invalid_grant", "PKCE verification failed")
        account = db.get(User, owner)
        if account is None or not settings.mcp_enabled:
            return _oauth_error("access_denied", MCP_DISABLED, status.HTTP_403_FORBIDDEN)

        if _active_connections_count(db, owner) >= settings.max_mcp_connections:
            raise HTTPException(
                status.HTTP_422_UNPROCESSABLE_CONTENT,
                f"You can have at most {settings.max_mcp_connections} active AI connections and access keys.",
            )

        code_row.used_at = now
        access_raw, access_hash, access_prefix = new_prefixed_token(PREFIX_ACCESS)
        refresh_raw, refresh_hash, _ = new_prefixed_token(PREFIX_REFRESH)
        perms = code_row.permissions or {}
        db.add(
            McpConnection(
                id=str(uuid.uuid4()),
                user_id=owner,
                kind="oauth",
                name=code_row.connection_name,
                client_id=client_id,
                token_prefix=access_prefix,
                token_hash=access_hash,
                refresh_token_hash=refresh_hash,
                expires_at=now + settings.mcp_access_token_minutes * MINUTE_MS,
                refresh_expires_at=now + settings.mcp_refresh_token_days * DAY_MS,
                can_log_habits=bool(perms.get("can_log_habits", True)),
                can_write_habits=bool(perms.get("can_write_habits", True)),
                can_read_journal=bool(perms.get("can_read_journal", False)),
                can_write_journal=bool(perms.get("can_write_journal", False)),
                can_archive_habits=bool(perms.get("can_archive_habits", False)),
                created_at=now,
                last_used_at=now,
                last_ip=ip[:64],
            )
        )
        activity.record(db, owner, "mcp_connected", ip=ip, detail=code_row.connection_name)
        limits.give_back(db, key, stamps)
        db.commit()
        return {
            "access_token": access_raw,
            "token_type": "Bearer",
            "expires_in": settings.mcp_access_token_minutes * 60,
            "refresh_token": refresh_raw,
        }

    if grant_type == "refresh_token":
        refresh_token = payload.get("refresh_token")
        client_id = payload.get("client_id")
        if not isinstance(refresh_token, str) or not refresh_token:
            return _oauth_error("invalid_request", "Missing refresh_token")
        r_hash = hash_token(refresh_token)
        owner = gate.mcp_refresh_account(db, r_hash)
        if owner is None:
            return _oauth_error("invalid_grant", "Refresh token is invalid or expired")
        act_as(db, owner)
        lock_user(db, owner)
        conn = db.scalar(
            select(McpConnection).where(McpConnection.refresh_token_hash == r_hash).with_for_update()
        )
        if (
            conn is None
            or conn.kind != "oauth"
            or conn.revoked_at is not None
            or conn.refresh_expires_at is None
            or conn.refresh_expires_at <= now
            or (isinstance(client_id, str) and client_id and conn.client_id != client_id)
        ):
            return _oauth_error("invalid_grant", "Refresh token is invalid, expired, or revoked")

        access_raw, access_hash, access_prefix = new_prefixed_token(PREFIX_ACCESS)
        refresh_raw, new_refresh_hash, _ = new_prefixed_token(PREFIX_REFRESH)
        conn.token_prefix = access_prefix
        conn.token_hash = access_hash
        conn.refresh_token_hash = new_refresh_hash
        conn.expires_at = now + settings.mcp_access_token_minutes * MINUTE_MS
        conn.refresh_expires_at = now + settings.mcp_refresh_token_days * DAY_MS
        conn.last_used_at = now
        conn.last_ip = ip[:64]
        limits.give_back(db, key, stamps)
        db.commit()
        return {
            "access_token": access_raw,
            "token_type": "Bearer",
            "expires_in": settings.mcp_access_token_minutes * 60,
            "refresh_token": refresh_raw,
        }

    return _oauth_error("unsupported_grant_type", "Supported grant types are authorization_code and refresh_token")


@router.post("/revoke")
def revoke_token(
    request: Request,
    db: DbDep,
    payload: Annotated[dict[str, Any], Depends(_oauth_payload)],
) -> dict[str, Any]:
    key, stamps = _limit_ip(db, limits.OAUTH_TOKEN, request, "Too many revocation requests. Try again in {wait}.")
    token = payload.get("token")
    revoked = False
    if isinstance(token, str) and token:
        t_hash = hash_token(token)
        owner = gate.mcp_token_account(db, t_hash) or gate.mcp_refresh_account(db, t_hash)
        if owner is not None:
            act_as(db, owner)
            lock_user(db, owner)
            conn = db.scalar(
                select(McpConnection)
                .where(or_(McpConnection.token_hash == t_hash, McpConnection.refresh_token_hash == t_hash))
                .with_for_update()
            )
            if conn is not None and conn.revoked_at is None:
                conn.revoked_at = now_ms()
                activity.record(db, owner, "mcp_revoked", ip=client_ip(request), detail=conn.name)
                revoked = True
    if revoked:
        limits.give_back(db, key, stamps)
    db.commit()
    return {}
