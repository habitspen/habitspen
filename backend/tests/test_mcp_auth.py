"""OAuth 2.1 (discovery, DCR, PKCE S256, refresh rotation, revocation),
Personal Access Keys, MCP activity events, 'This wasn't me' revocation,
housekeeping boundaries, and migration 0016 upgrade/downgrade.
"""

import base64
import hashlib
import os
import subprocess
import sys
import uuid
from pathlib import Path
from urllib.parse import parse_qs, urlsplit

import devdb
import psycopg
import pytest
from sqlalchemy import select, text

from app import cli, housekeeping, limits, models
from app.config import get_settings
from app.main import app
from app.security import hash_token
from app.services.store import now_ms

from .conftest import EMAIL, PASSWORD, PHONE_APP, OwnerSession, reset_token, sent, user_id

DAY_MS = 24 * 60 * 60 * 1000
MINUTE_MS = 60 * 1000
NEW_PASSWORD = "another long password 1"
HOUR_MS = 60 * MINUTE_MS


def _pkce_pair(verifier: str = "verifier-" + "a" * 40) -> tuple[str, str]:
    digest = hashlib.sha256(verifier.encode("ascii")).digest()
    challenge = base64.urlsafe_b64encode(digest).rstrip(b"=").decode("ascii")
    return verifier, challenge


def _register(anon, name: str = "Claude Desktop", redirect_uri: str = "https://claude.ai/api/mcp/auth_callback"):
    resp = anon.post("/api/oauth/register", json={"client_name": name, "redirect_uris": [redirect_uri]})
    assert resp.status_code == 201, resp.text
    return resp.json()


# ---------------------------------------------------------------- OAuth 2.1 full lifecycle


def test_oauth_discovery_dcr_pkce_refresh_rotation_and_revoke(anon, web, monkeypatch):
    # 1. Discovery metadata
    pr = anon.get("/.well-known/oauth-protected-resource")
    assert pr.status_code == 200
    assert pr.json() == {
        "resource": "https://habits.test/mcp",
        "authorization_servers": ["https://habits.test"],
        "bearer_methods_supported": ["header"],
    }
    pr_mcp = anon.get("/.well-known/oauth-protected-resource/mcp")
    assert pr_mcp.status_code == 200 and pr_mcp.json() == pr.json()

    as_meta = anon.get("/.well-known/oauth-authorization-server")
    assert as_meta.status_code == 200
    assert as_meta.json() == {
        "issuer": "https://habits.test",
        "authorization_endpoint": "https://habits.test/oauth/authorize",
        "token_endpoint": "https://habits.test/api/oauth/token",
        "registration_endpoint": "https://habits.test/api/oauth/register",
        "revocation_endpoint": "https://habits.test/api/oauth/revoke",
        "response_types_supported": ["code"],
        "grant_types_supported": ["authorization_code", "refresh_token"],
        "code_challenge_methods_supported": ["S256"],
        "token_endpoint_auth_methods_supported": ["none"],
    }

    # 2. DCR registration (loopback http://127.0.0.1 and https://)
    redirect_uri = "http://127.0.0.1:54321/callback"
    client = _register(anon, "Cursor", redirect_uri)
    cid = client["client_id"]
    assert client["token_endpoint_auth_method"] == "none"

    # 3. Client lookup for consent screen
    lookup = web.get(f"/api/oauth/client/{cid}", params={"redirect_uri": redirect_uri})
    assert lookup.status_code == 200
    assert lookup.json() == {"client_id": cid, "client_name": "Cursor", "redirect_uri_valid": True}
    assert web.get(f"/api/oauth/client/{cid}", params={"redirect_uri": "https://evil.example/cb"}).status_code == 400

    # 4. Authorize (mint 5-min PKCE S256 code)
    verifier, challenge = _pkce_pair()
    auth_resp = web.post(
        "/api/oauth/authorize",
        json={
            "client_id": cid,
            "redirect_uri": redirect_uri,
            "code_challenge": challenge,
            "code_challenge_method": "S256",
            "state": "xyz-state",
            "connection_name": "Cursor Work",
            "permissions": {"can_read_journal": True},
        },
    )
    assert auth_resp.status_code == 200, auth_resp.text
    redirect_to = auth_resp.json()["redirect_to"]
    qs = parse_qs(urlsplit(redirect_to).query)
    assert qs["state"] == ["xyz-state"]
    code = qs["code"][0]
    assert code.startswith("hp_oc_")

    # 5. Token exchange (form-urlencoded per RFC 6749)
    t0 = now_ms()
    tok_resp = anon.post(
        "/api/oauth/token",
        data={
            "grant_type": "authorization_code",
            "code": code,
            "redirect_uri": redirect_uri,
            "client_id": cid,
            "code_verifier": verifier,
        },
    )
    assert tok_resp.status_code == 200, tok_resp.text
    tokens = tok_resp.json()
    assert tokens["token_type"] == "Bearer"
    assert tokens["expires_in"] == 3600
    assert tokens["access_token"].startswith("hp_mcp_")
    assert tokens["refresh_token"].startswith("hp_mrf_")

    # Verify DB state: 1h access expiry, 30d refresh expiry, hashes only
    with OwnerSession() as db:
        conn = db.scalar(select(models.McpConnection).where(models.McpConnection.user_id == user_id(EMAIL)))
        assert conn is not None
        assert conn.kind == "oauth" and conn.name == "Cursor Work"
        assert conn.can_log_habits is True and conn.can_write_habits is True
        assert conn.can_read_journal is True and conn.can_write_journal is False and conn.can_archive_habits is False
        assert conn.token_hash == hash_token(tokens["access_token"])
        assert conn.refresh_token_hash == hash_token(tokens["refresh_token"])
        assert 59 * MINUTE_MS <= conn.expires_at - conn.created_at <= 61 * MINUTE_MS
        assert 29 * DAY_MS <= conn.refresh_expires_at - conn.created_at <= 31 * DAY_MS

    # 6. Refresh token rotation (also accepts JSON body) & replay rejection
    later = t0 + 10 * DAY_MS
    monkeypatch.setattr("app.routers.oauth.now_ms", lambda: later)
    ref_resp = anon.post(
        "/api/oauth/token",
        json={"grant_type": "refresh_token", "refresh_token": tokens["refresh_token"], "client_id": cid},
    )
    assert ref_resp.status_code == 200, ref_resp.text
    rotated = ref_resp.json()
    assert rotated["access_token"] != tokens["access_token"]
    assert rotated["refresh_token"] != tokens["refresh_token"]

    # Replay of old refresh token fails
    replay = anon.post(
        "/api/oauth/token",
        data={"grant_type": "refresh_token", "refresh_token": tokens["refresh_token"], "client_id": cid},
    )
    assert replay.status_code == 400 and replay.json()["error"] == "invalid_grant"

    # Verify 30-day rolling refresh expiry extended from `later`
    with OwnerSession() as db:
        conn = db.scalar(select(models.McpConnection).where(models.McpConnection.user_id == user_id(EMAIL)))
        assert conn.refresh_expires_at == later + 30 * DAY_MS
        assert conn.expires_at == later + 60 * MINUTE_MS

    # 7. Revoke via /api/oauth/revoke
    rev = anon.post("/api/oauth/revoke", data={"token": rotated["access_token"]})
    assert rev.status_code == 200
    assert web.get("/api/mcp/connections").json()["connections"] == []
    # Refreshing after revoke fails
    after_rev = anon.post("/api/oauth/token", json={"grant_type": "refresh_token", "refresh_token": rotated["refresh_token"]})
    assert after_rev.status_code == 400


# ---------------------------------------------------------------- OAuth negative & boundary cases


@pytest.mark.parametrize(
    "bad_uri",
    [
        "http://example.com/cb",
        "javascript:alert(1)",
        "data:text/html,hi",
        "https://example.com/cb*",
        "https://example.com/cb#frag",
        "https://user:pass@example.com/cb",
        "https:///no-host",
        "ftp://example.com/cb",
    ],
)
def test_dcr_rejects_unsafe_redirect_uris(anon, bad_uri):
    resp = anon.post("/api/oauth/register", json={"client_name": "Bad", "redirect_uris": [bad_uri]})
    assert resp.status_code == 422


def test_dcr_allows_loopback_variants(anon):
    resp = anon.post(
        "/api/oauth/register",
        json={
            "client_name": "Local",
            "redirect_uris": [
                "http://localhost:8080/cb",
                "http://127.0.0.1:9000/cb",
                "http://[::1]:7777/cb",
            ],
        },
    )
    assert resp.status_code == 201


def test_oauth_pkce_negative_cases(anon, web, monkeypatch):
    redirect_uri = "https://app.example.com/cb"
    cid = _register(anon, "App", redirect_uri)["client_id"]
    verifier, challenge = _pkce_pair()

    def mint(v_challenge: str = challenge) -> str:
        r = web.post(
            "/api/oauth/authorize",
            json={"client_id": cid, "redirect_uri": redirect_uri, "code_challenge": v_challenge},
        )
        assert r.status_code == 200
        return parse_qs(urlsplit(r.json()["redirect_to"]).query)["code"][0]

    # Wrong code_verifier
    c1 = mint()
    bad_v = anon.post(
        "/api/oauth/token",
        data={
            "grant_type": "authorization_code",
            "code": c1,
            "redirect_uri": redirect_uri,
            "client_id": cid,
            "code_verifier": "wrong-" + "x" * 40,
        },
    )
    assert bad_v.status_code == 400 and bad_v.json()["error"] == "invalid_grant"

    # Tampered redirect_uri
    bad_r = anon.post(
        "/api/oauth/token",
        data={
            "grant_type": "authorization_code",
            "code": c1,
            "redirect_uri": "https://other.example.com/cb",
            "client_id": cid,
            "code_verifier": verifier,
        },
    )
    assert bad_r.status_code == 400 and bad_r.json()["error"] == "invalid_grant"

    # Valid exchange succeeds, then reusing the same code fails
    ok = anon.post(
        "/api/oauth/token",
        data={
            "grant_type": "authorization_code",
            "code": c1,
            "redirect_uri": redirect_uri,
            "client_id": cid,
            "code_verifier": verifier,
        },
    )
    assert ok.status_code == 200
    reused = anon.post(
        "/api/oauth/token",
        data={
            "grant_type": "authorization_code",
            "code": c1,
            "redirect_uri": redirect_uri,
            "client_id": cid,
            "code_verifier": verifier,
        },
    )
    assert reused.status_code == 400 and reused.json()["error"] == "invalid_grant"

    # Expired code fails
    c2 = mint()
    monkeypatch.setattr("app.routers.oauth.now_ms", lambda: now_ms() + 6 * MINUTE_MS)
    expired = anon.post(
        "/api/oauth/token",
        data={
            "grant_type": "authorization_code",
            "code": c2,
            "redirect_uri": redirect_uri,
            "client_id": cid,
            "code_verifier": verifier,
        },
    )
    assert expired.status_code == 400 and expired.json()["error"] == "invalid_grant"


def test_dcr_rate_limited_per_ip(anon):
    for _ in range(limits.OAUTH_REGISTER.free):
        assert anon.post(
            "/api/oauth/register",
            json={"client_name": "App", "redirect_uris": ["https://app.example.com/cb"]},
        ).status_code == 201
    limited = anon.post(
        "/api/oauth/register",
        json={"client_name": "App", "redirect_uris": ["https://app.example.com/cb"]},
    )
    assert limited.status_code == 429 and "Retry-After" in limited.headers


# ---------------------------------------------------------------- Personal Access Keys, caps & activity


def test_personal_access_keys_crud_cap_and_activity(web, anon):
    # Invalid permission key rejected (422)
    assert web.post(
        "/api/mcp/keys",
        json={"name": "Bad", "permissions": {"can_delete_all": True}},
    ).status_code == 422

    # Create key: secret returned once, default M3 permissions
    created = web.post("/api/mcp/keys", json={"name": "My Script"})
    assert created.status_code == 201, created.text
    body = created.json()
    assert body["secret"].startswith("hp_pat_")
    conn = body["connection"]
    assert conn["kind"] == "key" and conn["name"] == "My Script"
    assert conn["permissions"] == {
        "can_log_habits": True,
        "can_write_habits": True,
        "can_read_journal": False,
        "can_write_journal": False,
        "can_archive_habits": False,
    }

    # GET omits secret and hashes
    listed = web.get("/api/mcp/connections")
    assert listed.status_code == 200
    assert listed.json()["server_url"] == "https://habits.test/mcp"
    assert listed.json()["max_connections"] == 20
    assert len(listed.json()["connections"]) == 1
    assert body["secret"] not in listed.text

    # PATCH updates name and permissions; invalid key rejected
    assert web.patch(f"/api/mcp/connections/{conn['id']}", json={"can_delete": True}).status_code == 422
    patched = web.patch(
        f"/api/mcp/connections/{conn['id']}",
        json={"name": "Renamed Script", "can_read_journal": True},
    )
    assert patched.status_code == 200
    assert patched.json()["name"] == "Renamed Script"
    assert patched.json()["permissions"]["can_read_journal"] is True

    # Enforce max_mcp_connections = 20
    for i in range(19):
        assert web.post("/api/mcp/keys", json={"name": f"Key {i}"}).status_code == 201
    assert web.post("/api/mcp/keys", json={"name": "Key 21"}).status_code == 422

    # OAuth authorize also respects the 20-connection cap
    cid = _register(anon, "App2", "https://app.example.com/cb")["client_id"]
    _, challenge = _pkce_pair()
    assert web.post(
        "/api/oauth/authorize",
        json={"client_id": cid, "redirect_uri": "https://app.example.com/cb", "code_challenge": challenge},
    ).status_code == 422

    # DELETE revokes immediately
    assert web.delete(f"/api/mcp/connections/{conn['id']}").status_code == 204
    assert len(web.get("/api/mcp/connections").json()["connections"]) == 19

    # OAuth connect adds mcp_connected
    verifier, challenge = _pkce_pair()
    auth_r = web.post(
        "/api/oauth/authorize",
        json={"client_id": cid, "redirect_uri": "https://app.example.com/cb", "code_challenge": challenge},
    ).json()
    code = parse_qs(urlsplit(auth_r["redirect_to"]).query)["code"][0]
    assert anon.post(
        "/api/oauth/token",
        data={
            "grant_type": "authorization_code",
            "code": code,
            "redirect_uri": "https://app.example.com/cb",
            "client_id": cid,
            "code_verifier": verifier,
        },
    ).status_code == 200

    # All 4 MCP activity events appear with plain-English titles
    titles = [item["title"] for item in web.get("/api/auth/activity", params={"limit": 50}).json()["items"]]
    assert "Connected AI app (App2)" in titles
    assert "Revoked AI access (Renamed Script)" in titles
    assert "Changed AI permissions (Renamed Script)" in titles
    assert "Created AI access key (My Script)" in titles


# ---------------------------------------------------------------- "This wasn't me" & housekeeping


def test_not_me_revokes_mcp_connections_and_open_codes(web, anon):
    # Enable sign-in emails and trigger a new-device not_me link
    web.patch("/api/auth/me", json={"sign_in_emails": True})
    assert anon.post(
        "/api/auth/login",
        headers=PHONE_APP,
        json={"email": EMAIL, "password": PASSWORD, "platform": "android", "device_name": "Pixel", "device_id": "d1"},
    ).status_code == 200
    not_me_token = sent(EMAIL)[-1].token()

    # Create a PAT and an open OAuth code
    assert web.post("/api/mcp/keys", json={"name": "Key to revoke"}).status_code == 201
    cid = _register(anon, "App", "https://app.example.com/cb")["client_id"]
    _, challenge = _pkce_pair()
    assert web.post(
        "/api/oauth/authorize",
        json={"client_id": cid, "redirect_uri": "https://app.example.com/cb", "code_challenge": challenge},
    ).status_code == 200

    # Trigger "This wasn't me"
    assert anon.post("/api/auth/not-me", json={"token": not_me_token}).status_code == 200

    with OwnerSession() as db:
        uid = user_id(EMAIL)
        active_conns = db.scalars(
            select(models.McpConnection).where(models.McpConnection.user_id == uid, models.McpConnection.revoked_at.is_(None))
        ).all()
        open_codes = db.scalars(
            select(models.OAuthCode).where(models.OAuthCode.user_id == uid, models.OAuthCode.used_at.is_(None))
        ).all()
        assert active_conns == []
        assert open_codes == []


def _change(anon, web):
    body = {"current_password": PASSWORD, "new_password": NEW_PASSWORD}
    assert web.post("/api/auth/password", json=body).status_code == 204


def _reset(anon, web):
    assert anon.post("/api/auth/password/forgot", json={"email": EMAIL}).status_code == 202
    body = {"token": reset_token(anon, EMAIL), "new_password": NEW_PASSWORD}
    assert anon.post("/api/auth/password/reset", json=body).status_code == 204


def _on_the_server(anon, web):
    cli.set_password(EMAIL, NEW_PASSWORD)


@pytest.mark.parametrize("new_password", [_change, _reset, _on_the_server])
def test_a_new_password_disconnects_every_ai_app_and_key(web, anon, new_password):
    """The owner's choice (29 December 2026): however the password is set."""
    from .test_mcp_protocol import _create_pat, _oauth_token, _rpc

    key, _ = _create_pat(web, "Old key")
    access, refresh = _oauth_token(anon, web)
    cid = _register(anon, "Half connected", "https://app.example.com/cb")["client_id"]
    verifier, challenge = _pkce_pair()
    consent = {"client_id": cid, "redirect_uri": "https://app.example.com/cb", "code_challenge": challenge}
    redirect = web.post("/api/oauth/authorize", json=consent).json()["redirect_to"]
    assert [_rpc(anon, token, "ping").status_code for token in (key, access)] == [200, 200]

    new_password(anon, web)

    assert [_rpc(anon, token, "ping").status_code for token in (key, access)] == [401, 401]
    renewed = anon.post("/api/oauth/token", data={"grant_type": "refresh_token", "refresh_token": refresh})
    assert renewed.status_code == 400 and renewed.json()["error"] == "invalid_grant"
    exchanged = anon.post(
        "/api/oauth/token",
        data={
            "grant_type": "authorization_code",
            "code": parse_qs(urlsplit(redirect).query)["code"][0],
            "redirect_uri": "https://app.example.com/cb",
            "client_id": cid,
            "code_verifier": verifier,
        },
    )
    assert exchanged.status_code == 400 and exchanged.json()["error"] == "invalid_grant"
    if new_password is not _on_the_server:
        assert "AI apps and access keys were disconnected" in sent(EMAIL)[-1].text


def test_housekeeping_purges_revoked_mcp_expired_codes_and_stale_clients(web, anon):
    uid = user_id(EMAIL)
    now = now_ms()
    with OwnerSession() as db:
        # Revoked 91d ago (purged) vs 89d ago (kept) vs active (kept)
        for idx, rev_at in enumerate((now - 91 * DAY_MS, now - 89 * DAY_MS, None)):
            db.add(
                models.McpConnection(
                    id=str(uuid.uuid4()),
                    user_id=uid,
                    kind="key",
                    name=f"K{idx}",
                    token_prefix="hp_pat_x",
                    token_hash=f"{idx}" * 64,
                    created_at=now - 100 * DAY_MS,
                    revoked_at=rev_at,
                )
            )
        # Codes: expired 2d ago (purged), used 2d ago (purged), fresh (kept)
        db.add(
            models.OAuthCode(
                code_hash="a" * 64,
                user_id=uid,
                client_id="c1",
                redirect_uri="https://a.test/cb",
                code_challenge="x" * 43,
                code_challenge_method="S256",
                connection_name="App",
                permissions={},
                created_at=now - 3 * DAY_MS,
                expires_at=now - 2 * DAY_MS,
            )
        )
        db.add(
            models.OAuthCode(
                code_hash="b" * 64,
                user_id=uid,
                client_id="c1",
                redirect_uri="https://a.test/cb",
                code_challenge="x" * 43,
                code_challenge_method="S256",
                connection_name="App",
                permissions={},
                created_at=now - 3 * DAY_MS,
                expires_at=now + DAY_MS,
                used_at=now - 2 * DAY_MS,
            )
        )
        db.add(
            models.OAuthCode(
                code_hash="c" * 64,
                user_id=uid,
                client_id="c1",
                redirect_uri="https://a.test/cb",
                code_challenge="x" * 43,
                code_challenge_method="S256",
                connection_name="App",
                permissions={},
                created_at=now,
                expires_at=now + 5 * MINUTE_MS,
            )
        )
        # Clients: unused 91d (purged) vs 89d (kept)
        db.add(
            models.OAuthClient(
                client_id="old-client",
                client_name="Old",
                redirect_uris=["https://a.test/cb"],
                created_at=now - 100 * DAY_MS,
                last_used_at=now - 91 * DAY_MS,
            )
        )
        db.add(
            models.OAuthClient(
                client_id="fresh-client",
                client_name="Fresh",
                redirect_uris=["https://a.test/cb"],
                created_at=now - 95 * DAY_MS,
                last_used_at=now - 89 * DAY_MS,
            )
        )
        db.commit()

    counts = housekeeping.run(now=now)
    assert counts["mcp_connections"] == 1
    assert counts["oauth_codes"] == 2
    assert counts["oauth_clients"] == 1
    with OwnerSession() as db:
        assert db.scalar(text("SELECT count(*) FROM mcp_connections")) == 2
        assert db.scalar(text("SELECT count(*) FROM oauth_codes")) == 1
        assert db.scalars(text("SELECT client_id FROM oauth_clients")).all() == ["fresh-client"]


def test_migration_0016_mcp_tables_upgrade_and_downgrade():
    with devdb.temporary_database("mig0016") as target:
        env = {**os.environ, **target.env}
        url = target.owner_url
        backend = Path(__file__).parent.parent

        def alembic(*args):
            result = subprocess.run(
                [sys.executable, "-m", "alembic", *args],
                cwd=backend,
                env=env,
                capture_output=True,
                text=True,
            )
            assert result.returncode == 0, result.stderr

        alembic("upgrade", "0015")
        alembic("upgrade", "head")
        with psycopg.connect(url.replace("postgresql+psycopg://", "postgresql://")) as conn:
            tables = {
                r[0]
                for r in conn.execute(
                    "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'"
                ).fetchall()
            }
            assert {"mcp_connections", "oauth_clients", "oauth_codes"} <= tables
        alembic("downgrade", "0015")
        with psycopg.connect(url.replace("postgresql+psycopg://", "postgresql://")) as conn:
            tables = {
                r[0]
                for r in conn.execute(
                    "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'"
                ).fetchall()
            }
            assert not ({"mcp_connections", "oauth_clients", "oauth_codes"} & tables)
        alembic("upgrade", "head")


# ---------------------------------------------------------------- HABITS_MCP_ENABLED=false (self-hosting toggle)


def test_a_consent_is_not_exchanged_when_mcp_is_disabled_on_server(anon, web, monkeypatch):
    from .test_mcp_protocol import _oauth_token

    _oauth_token(anon, web, "Kept")
    redirect_uri = "https://claude.ai/api/mcp/auth_callback"
    cid = anon.post("/api/oauth/register", json={"client_name": "Late", "redirect_uris": [redirect_uri]}).json()["client_id"]
    verifier = "verifier-" + "z" * 40
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).rstrip(b"=").decode()
    consent = web.post(
        "/api/oauth/authorize", json={"client_id": cid, "redirect_uri": redirect_uri, "code_challenge": challenge}
    )
    code = parse_qs(urlsplit(consent.json()["redirect_to"]).query)["code"][0]
    monkeypatch.setattr(get_settings(), "mcp_enabled", False)
    exchange = anon.post(
        "/api/oauth/token",
        data={"grant_type": "authorization_code", "code": code, "redirect_uri": redirect_uri, "client_id": cid,
              "code_verifier": verifier},
    )
    assert exchange.status_code == 403
    assert exchange.json() == {"error": "access_denied", "error_description": "AI connections are disabled on this server."}
    assert [c["name"] for c in web.get("/api/mcp/connections").json()["connections"]] == ["Kept"]
