"""MCP Streamable HTTP protocol, auth (401 + WWW-Authenticate), touch throttling,
rate limiting, JSON-RPC error handling, and end-to-end tool behavior tests.
"""

import base64
import hashlib
import json
from datetime import date, datetime, timedelta, timezone
from urllib.parse import parse_qs, urlsplit

import pytest
from sqlalchemy import select

from app import limits, models
from app.config import get_settings
from app.services.store import now_ms

from .conftest import EMAIL, OwnerSession, user_id


def _create_pat(web, name: str = "Claude PAT", permissions: dict | None = None) -> tuple[str, str]:
    payload: dict = {"name": name}
    if permissions is not None:
        payload["permissions"] = permissions
    resp = web.post("/api/mcp/keys", json=payload)
    assert resp.status_code == 201, resp.text
    data = resp.json()
    return data["secret"], data["connection"]["id"]


def _oauth_token(anon, web, name: str = "Claude OAuth", permissions: dict | None = None) -> tuple[str, str]:
    redirect_uri = "https://claude.ai/api/mcp/auth_callback"
    reg = anon.post("/api/oauth/register", json={"client_name": name, "redirect_uris": [redirect_uri]})
    assert reg.status_code == 201, reg.text
    cid = reg.json()["client_id"]
    verifier = "verifier-" + "k" * 40
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode("ascii")).digest()).rstrip(b"=").decode("ascii")
    auth_resp = web.post(
        "/api/oauth/authorize",
        json={
            "client_id": cid,
            "redirect_uri": redirect_uri,
            "code_challenge": challenge,
            "connection_name": name,
            "permissions": permissions or {},
        },
    )
    assert auth_resp.status_code == 200, auth_resp.text
    code = parse_qs(urlsplit(auth_resp.json()["redirect_to"]).query)["code"][0]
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
    access_token = tok_resp.json()["access_token"]
    conns = web.get("/api/mcp/connections").json()["connections"]
    conn_id = next(c["id"] for c in conns if c["name"] == name)
    return access_token, conn_id


def _rpc(anon, token: str, method: str, params: dict | None = None, req_id: int | str | None = 1):
    body: dict = {"jsonrpc": "2.0", "method": method}
    if req_id is not None:
        body["id"] = req_id
    if params is not None:
        body["params"] = params
    return anon.post("/mcp", headers={"Authorization": f"Bearer {token}"}, json=body)


def test_mcp_auth_rejects_missing_malformed_unknown_expired_revoked_and_session_tokens(anon, web, phone, monkeypatch):
    expected_www = 'Bearer resource_metadata="https://habits.test/.well-known/oauth-protected-resource"'

    # Missing, malformed, unknown, and regular mobile session token
    session_token = phone.headers["Authorization"].split(" ", 1)[1]
    bad_headers = [
        {},
        {"Authorization": "Basic dXNlcjpwYXNz"},
        {"Authorization": "Bearer"},
        {"Authorization": "Bearer hp_pat_unknown_token_12345"},
        {"Authorization": "Bearer hp_mcp_unknown_token_12345"},
        {"Authorization": f"Bearer {session_token}"},
    ]
    for headers in bad_headers:
        r = anon.post("/mcp", headers=headers, json={"jsonrpc": "2.0", "id": 1, "method": "ping"})
        assert r.status_code == 401
        assert r.headers.get("www-authenticate") == expected_www

    # Revoked PAT
    pat, pat_id = _create_pat(web, "ToRevoke")
    assert web.delete(f"/api/mcp/connections/{pat_id}").status_code == 204
    r_rev = anon.post("/mcp", headers={"Authorization": f"Bearer {pat}"}, json={"jsonrpc": "2.0", "id": 1, "method": "ping"})
    assert r_rev.status_code == 401
    assert r_rev.headers.get("www-authenticate") == expected_www

    # Expired OAuth token
    oauth_tok, _ = _oauth_token(anon, web, "ToExpire")
    future = now_ms() + 2 * 60 * 60 * 1000
    monkeypatch.setattr("app.mcp.auth.store.now_ms", lambda: future)
    r_exp = anon.post("/mcp", headers={"Authorization": f"Bearer {oauth_tok}"}, json={"jsonrpc": "2.0", "id": 1, "method": "ping"})
    assert r_exp.status_code == 401
    assert r_exp.headers.get("www-authenticate") == expected_www


def test_mcp_get_and_delete_return_405_no_store(anon):
    for method in ("GET", "DELETE"):
        r = anon.request(method, "/mcp")
        assert r.status_code == 405
        assert r.headers.get("cache-control") == "no-store"
        assert r.headers.get("allow") == "POST"


@pytest.mark.parametrize("token_kind", ["oauth", "pat"])
def test_mcp_full_handshake_and_tool_call_with_both_token_types(anon, web, token_kind):
    token, _ = _oauth_token(anon, web) if token_kind == "oauth" else _create_pat(web)

    for version in ("2025-06-18", "2025-03-26"):
        init = _rpc(anon, token, "initialize", {"protocolVersion": version, "capabilities": {}, "clientInfo": {"name": "Test", "version": "1"}})
        assert init.status_code == 200
        assert init.headers.get("cache-control") == "no-store"
        res = init.json()["result"]
        assert res["protocolVersion"] == version
        assert res["capabilities"] == {"tools": {"listChanged": False}}
        assert res["serverInfo"] == {"name": "Habits Pen", "version": "1.0.0"}
        assert "32" in res["instructions"] and "8" in res["instructions"] and "3" in res["instructions"]

    notif = _rpc(anon, token, "notifications/initialized", req_id=None)
    assert notif.status_code == 202
    assert notif.content == b""

    ping = _rpc(anon, token, "ping")
    assert ping.status_code == 200
    assert ping.json()["result"] == {}

    listed = _rpc(anon, token, "tools/list")
    assert listed.status_code == 200
    tools = listed.json()["result"]["tools"]
    assert len(tools) == 9
    assert all(t["annotations"]["destructiveHint"] is False for t in tools)

    today = _rpc(anon, token, "tools/call", {"name": "get_today", "arguments": {}})
    assert today.status_code == 200
    call_res = today.json()["result"]
    assert call_res["isError"] is False
    assert call_res["structuredContent"]["due"] == 0
    assert json.loads(call_res["content"][0]["text"]) == call_res["structuredContent"]


def test_mcp_jsonrpc_and_validation_errors_never_500(anon, web):
    token, _ = _create_pat(web)
    headers = {"Authorization": f"Bearer {token}"}

    # Invalid JSON
    bad_json = anon.post("/mcp", headers=headers, content=b"{not-json")
    assert bad_json.status_code == 200
    assert bad_json.json()["error"]["code"] == -32700

    # Invalid JSON-RPC envelope
    bad_rpc = anon.post("/mcp", headers=headers, json={"id": 1, "method": "ping"})
    assert bad_rpc.status_code == 200
    assert bad_rpc.json()["error"]["code"] == -32600

    # Unknown method
    unk_method = _rpc(anon, token, "resources/list")
    assert unk_method.status_code == 200
    assert unk_method.json()["error"]["code"] == -32601

    # Unknown tool
    unk_tool = _rpc(anon, token, "tools/call", {"name": "no_such_tool", "arguments": {}})
    assert unk_tool.status_code == 200
    assert unk_tool.json()["error"]["code"] == -32602

    # Malformed arguments -> isError: True (never 500)
    bad_args = _rpc(anon, token, "tools/call", {"name": "get_today", "arguments": {"day": "not-a-date"}})
    assert bad_args.status_code == 200
    assert bad_args.json()["result"]["isError"] is True


def test_mcp_touch_throttled_to_60s_and_rate_limited(anon, web, monkeypatch):
    token, conn_id = _create_pat(web, "ThrottleTest")
    t0 = 1_800_000_000_000
    monkeypatch.setattr("app.mcp.auth.store.now_ms", lambda: t0)
    assert _rpc(anon, token, "ping").status_code == 200

    with OwnerSession() as db:
        conn = db.get(models.McpConnection, conn_id)
        assert conn.last_used_at == t0

    # 30s later: not updated
    monkeypatch.setattr("app.mcp.auth.store.now_ms", lambda: t0 + 30_000)
    assert _rpc(anon, token, "ping").status_code == 200
    with OwnerSession() as db:
        assert db.get(models.McpConnection, conn_id).last_used_at == t0

    # 60s later: updated
    monkeypatch.setattr("app.mcp.auth.store.now_ms", lambda: t0 + 60_000)
    assert _rpc(anon, token, "ping").status_code == 200
    with OwnerSession() as db:
        assert db.get(models.McpConnection, conn_id).last_used_at == t0 + 60_000

    # Rate limit enforcement
    monkeypatch.setattr(get_settings(), "account_requests_per_minute", 2)
    with OwnerSession() as db:
        limits.forget(db, [(limits.ACCOUNT_REQUESTS, str(user_id(EMAIL)))])
        db.commit()
    assert _rpc(anon, token, "ping").status_code == 200
    assert _rpc(anon, token, "ping").status_code == 200
    limited = _rpc(anon, token, "ping")
    assert limited.status_code == 429


def test_mcp_all_14_tools_end_to_end_and_stats_isolation(anon, web):
    token, _ = _create_pat(
        web,
        "FullAccess",
        {
            "can_log_habits": True,
            "can_write_habits": True,
            "can_read_journal": True,
            "can_write_journal": True,
            "can_archive_habits": True,
        },
    )
    today = datetime.now(timezone.utc).date()
    yesterday = today - timedelta(days=1)

    # 1. Create routine + habits
    r_res = _rpc(
        anon,
        token,
        "tools/call",
        {"name": "create_routines", "arguments": {"routines": [{"name": "Morning", "start_time": "07:00"}]}},
    ).json()["result"]
    assert r_res["isError"] is False
    routine_id = r_res["structuredContent"]["routines"][0]["id"]

    h_res = _rpc(
        anon,
        token,
        "tools/call",
        {
            "name": "create_habits",
            "arguments": {
                "habits": [
                    {"name": "Run", "kind": "check", "start_date": yesterday.isoformat(), "category_ids": [routine_id]},
                    {"name": "Read", "kind": "percent", "start_date": yesterday.isoformat()},
                ]
            },
        },
    ).json()["result"]
    assert h_res["isError"] is False
    run_id = h_res["structuredContent"]["habits"][0]["id"]
    read_id = h_res["structuredContent"]["habits"][1]["id"]

    # 2. Update routine membership and habit
    assert _rpc(
        anon,
        token,
        "tools/call",
        {"name": "update_routines", "arguments": {"routines": [{"routine_id": routine_id, "habit_ids": [run_id, read_id]}]}},
    ).json()["result"]["isError"] is False
    assert _rpc(
        anon,
        token,
        "tools/call",
        {"name": "update_habits", "arguments": {"habits": [{"habit_id": run_id, "weight": 3}]}},
    ).json()["result"]["isError"] is False

    # 3. Log entries for yesterday and today, then clear one
    log_res = _rpc(
        anon,
        token,
        "tools/call",
        {
            "name": "log_habit_entries",
            "arguments": {
                "entries": [
                    {"habit_id": run_id, "day": yesterday.isoformat(), "value": 100, "note": "5k"},
                    {"habit_id": read_id, "day": yesterday.isoformat(), "value": 100},
                    {"habit_id": run_id, "day": today.isoformat(), "value": 100},
                    {"habit_id": read_id, "day": today.isoformat(), "value": 50},
                ]
            },
        },
    ).json()["result"]
    assert log_res["isError"] is False

    # 4. get_today counts
    today_res = _rpc(anon, token, "tools/call", {"name": "get_today", "arguments": {"day": today.isoformat()}}).json()["result"]["structuredContent"]
    assert today_res["counts"] == {"done": 1, "in_progress": 1, "slipped": 0, "to_go": 0}
    assert today_res["score"] == 80.0

    # Clear read_id today
    assert _rpc(
        anon,
        token,
        "tools/call",
        {"name": "log_habit_entries", "arguments": {"entries": [{"habit_id": read_id, "day": today.isoformat(), "clear": True}]}},
    ).json()["result"]["isError"] is False
    today_after = _rpc(anon, token, "tools/call", {"name": "get_today", "arguments": {}}).json()["result"]["structuredContent"]
    assert today_after["counts"] == {"done": 1, "in_progress": 0, "slipped": 0, "to_go": 1}

    # 5. list_routines & list_habits & archive_habits
    routines_out = _rpc(anon, token, "tools/call", {"name": "list_routines", "arguments": {}}).json()["result"]["structuredContent"]
    assert len(routines_out["routines"][0]["habit_ids"]) == 2

    assert _rpc(
        anon,
        token,
        "tools/call",
        {"name": "archive_habits", "arguments": {"items": [{"habit_id": read_id, "archive": True}]}},
    ).json()["result"]["isError"] is False
    assert _rpc(anon, token, "tools/call", {"name": "list_habits", "arguments": {}}).json()["result"]["structuredContent"]["count"] == 1
    assert _rpc(anon, token, "tools/call", {"name": "list_habits", "arguments": {"include_archived": True}}).json()["result"]["structuredContent"]["count"] == 2

    # 6. Journal tools + get_mood_stats parity + get_stats never leaks journal/mood
    assert web.post("/api/journal/prompts", json={"text": "Custom prompt?"}).status_code == 201
    prompts_out = _rpc(anon, token, "tools/call", {"name": "list_journal_prompts", "arguments": {}}).json()["result"]["structuredContent"]
    assert len(prompts_out["curated"]) == 24
    assert [p["text"] for p in prompts_out["custom"]] == ["Custom prompt?"]

    j_add = _rpc(
        anon,
        token,
        "tools/call",
        {
            "name": "add_journal_entries",
            "arguments": {
                "entries": [
                    {
                        "day": yesterday.isoformat(),
                        "body": "Felt great after running",
                        "mood": "great",
                        "tags": ["#Run", "morning"],
                        "habit_id": run_id,
                    }
                ]
            },
        },
    ).json()["result"]
    assert j_add["isError"] is False
    assert j_add["structuredContent"]["entries"][0]["source_label"] == "FullAccess"

    j_list = _rpc(
        anon,
        token,
        "tools/call",
        {"name": "list_journal_entries", "arguments": {"mood": "great", "tag": "run"}},
    ).json()["result"]["structuredContent"]
    assert j_list["total"] == 1

    mcp_mood = _rpc(
        anon,
        token,
        "tools/call",
        {"name": "get_mood_stats", "arguments": {"days": 30, "today": today.isoformat()}},
    ).json()["result"]["structuredContent"]
    rest_mood = web.get("/api/stats/mood", params={"days": 30, "today": today.isoformat()}).json()
    assert mcp_mood == rest_mood

    stats_out = _rpc(anon, token, "tools/call", {"name": "get_stats", "arguments": {"days": 7, "today": today.isoformat()}}).json()["result"]["structuredContent"]
    assert "mood" not in json.dumps(stats_out).lower()
    assert "journal" not in json.dumps(stats_out).lower()
    assert stats_out["perfect_day_streak"]["best"] >= 1


def test_mcp_routine_ui_fields_and_journal_title_inline_tags(anon, web):
    token, _ = _create_pat(
        web,
        "UIFieldsBot",
        {
            "can_log_habits": True,
            "can_write_habits": True,
            "can_read_journal": True,
            "can_write_journal": True,
        },
    )

    # Create overnight routine with end_time and icon
    c_res = _rpc(
        anon,
        token,
        "tools/call",
        {
            "name": "create_routines",
            "arguments": {
                "routines": [{"name": "Night", "start_time": "22:30", "end_time": "00:30", "icon": "moon"}]
            },
        },
    ).json()["result"]
    assert c_res["isError"] is False
    routine = c_res["structuredContent"]["routines"][0]
    assert (routine["start_time"], routine["end_time"], routine["icon"]) == ("22:30", "00:30", "moon")

    # Invalid icon / end_time rejected
    assert (
        _rpc(
            anon,
            token,
            "tools/call",
            {"name": "create_routines", "arguments": {"routines": [{"name": "Bad", "icon": "star"}]}},
        ).json()["result"]["isError"]
        is True
    )
    assert (
        _rpc(
            anon,
            token,
            "tools/call",
            {"name": "update_routines", "arguments": {"routines": [{"routine_id": routine["id"], "end_time": "25:00"}]}},
        ).json()["result"]["isError"]
        is True
    )

    # Clearing start_time clears end_time
    u_res = _rpc(
        anon,
        token,
        "tools/call",
        {"name": "update_routines", "arguments": {"routines": [{"routine_id": routine["id"], "start_time": None}]}},
    ).json()["result"]
    assert u_res["isError"] is False
    assert u_res["structuredContent"]["routines"][0]["end_time"] is None
    assert u_res["structuredContent"]["routines"][0]["icon"] == "moon"

    # get_today & list_routines expose end_time and icon
    today_routines = _rpc(anon, token, "tools/call", {"name": "get_today", "arguments": {}}).json()["result"]["structuredContent"]["routines"]
    assert today_routines[0]["icon"] == "moon" and today_routines[0]["end_time"] is None
    listed_routines = _rpc(anon, token, "tools/call", {"name": "list_routines", "arguments": {}}).json()["result"]["structuredContent"]["routines"]
    assert listed_routines[0]["icon"] == "moon" and listed_routines[0]["end_time"] is None

    # add_journal_entries accepts optional title & extracts inline #tags when tags omitted
    j_res = _rpc(
        anon,
        token,
        "tools/call",
        {
            "name": "add_journal_entries",
            "arguments": {"entries": [{"title": "  Night Wind-Down  ", "body": "Felt #Calm and #Ready."}]},
        },
    ).json()["result"]
    assert j_res["isError"] is False
    entry = j_res["structuredContent"]["entries"][0]
    assert entry["title"] == "Night Wind-Down" and entry["tags"] == ["calm", "ready"]

    # Rejects NUL byte or >120 chars on title
    for bad_title in ("bad\x00title", "x" * 121):
        err = _rpc(
            anon,
            token,
            "tools/call",
            {"name": "add_journal_entries", "arguments": {"entries": [{"title": bad_title, "body": "Body"}]}},
        ).json()["result"]
        assert err["isError"] is True

    # list_journal_entries returns title and matches q on title and tags
    by_title = _rpc(
        anon,
        token,
        "tools/call",
        {"name": "list_journal_entries", "arguments": {"q": "wind-down"}},
    ).json()["result"]["structuredContent"]
    assert len(by_title["items"]) == 1 and by_title["items"][0]["title"] == "Night Wind-Down"
    by_tag = _rpc(
        anon,
        token,
        "tools/call",
        {"name": "list_journal_entries", "arguments": {"q": "#ready"}},
    ).json()["result"]["structuredContent"]
    assert len(by_tag["items"]) == 1 and by_tag["items"][0]["id"] == entry["id"]
