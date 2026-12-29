"""MCP per-connection permission toggles, immediate enforcement, and instant revocation."""

import json

from app.config import get_settings

from .conftest import without_id
from .test_mcp_protocol import _create_pat, _oauth_token, _rpc

ALWAYS_ON_TOOLS = {"get_today", "list_habits", "list_routines", "get_stats"}
LOG_TOOLS = {"log_habit_entries"}
WRITE_HABIT_TOOLS = {"create_habits", "update_habits", "create_routines", "update_routines"}
ARCHIVE_TOOLS = {"archive_habits"}
READ_JOURNAL_TOOLS = {"list_journals", "list_journal_entries", "get_mood_stats", "list_journal_prompts"}
WRITE_JOURNAL_TOOLS = {"add_journal_entries"}

DEFAULT_TOOLS = ALWAYS_ON_TOOLS | LOG_TOOLS | WRITE_HABIT_TOOLS
HIDDEN_BY_DEFAULT = ARCHIVE_TOOLS | READ_JOURNAL_TOOLS | WRITE_JOURNAL_TOOLS


def _tool_names(anon, token: str) -> set[str]:
    r = _rpc(anon, token, "tools/list")
    assert r.status_code == 200
    return {t["name"] for t in r.json()["result"]["tools"]}


def test_default_permissions_expose_read_log_write_and_hide_opt_in_tools(anon, web):
    token, _ = _create_pat(web, "DefaultPerms")
    names = _tool_names(anon, token)
    assert names == DEFAULT_TOOLS

    # Calling any disabled tool directly by name fails with a permission error
    sample_args = {
        "archive_habits": {"items": [{"habit_id": "00000000-0000-0000-0000-000000000000", "archive": True}]},
        "list_journals": {},
        "list_journal_entries": {},
        "get_mood_stats": {},
        "list_journal_prompts": {},
        "add_journal_entries": {"entries": [{"body": "Should be blocked"}]},
    }
    for tool_name in HIDDEN_BY_DEFAULT:
        res = _rpc(anon, token, "tools/call", {"name": tool_name, "arguments": sample_args[tool_name]}).json()["result"]
        assert res["isError"] is True
        assert "permission denied" in res["content"][0]["text"].lower()


def test_live_permission_toggle_takes_effect_immediately_and_revoke_blocks_with_401(anon, web):
    token, conn_id = _create_pat(web, "LiveToggle")

    # Toggle each opt-in permission ON then back OFF
    toggles = [
        ("can_archive_habits", ARCHIVE_TOOLS, "archive_habits", {"items": [{"habit_id": "00000000-0000-0000-0000-000000000000", "archive": True}]}),
        ("can_read_journal", READ_JOURNAL_TOOLS, "list_journal_entries", {}),
        ("can_write_journal", WRITE_JOURNAL_TOOLS, "add_journal_entries", {"entries": [{"body": "Allowed now"}]}),
    ]
    for field, tool_set, probe_tool, probe_args in toggles:
        assert web.patch(f"/api/mcp/connections/{conn_id}", json={field: True}).status_code == 200
        assert tool_set <= _tool_names(anon, token)
        on_res = _rpc(anon, token, "tools/call", {"name": probe_tool, "arguments": probe_args}).json()["result"]
        assert "permission denied" not in on_res["content"][0]["text"].lower()

        assert web.patch(f"/api/mcp/connections/{conn_id}", json={field: False}).status_code == 200
        assert not (tool_set & _tool_names(anon, token))
        off_res = _rpc(anon, token, "tools/call", {"name": probe_tool, "arguments": probe_args}).json()["result"]
        assert off_res["isError"] is True
        assert "permission denied" in off_res["content"][0]["text"].lower()

    # Toggle default-ON permissions OFF -> always-on read tools remain available
    assert web.patch(
        f"/api/mcp/connections/{conn_id}",
        json={"can_log_habits": False, "can_write_habits": False},
    ).status_code == 200
    assert _tool_names(anon, token) == ALWAYS_ON_TOOLS
    for blocked in LOG_TOOLS | WRITE_HABIT_TOOLS:
        res = _rpc(anon, token, "tools/call", {"name": blocked, "arguments": {}}).json()["result"]
        assert res["isError"] is True
        assert "permission denied" in res["content"][0]["text"].lower()

    # Always-on read tools still succeed
    assert _rpc(anon, token, "tools/call", {"name": "get_today", "arguments": {}}).json()["result"]["isError"] is False

    # Revoking via DELETE /api/mcp/connections/{id} turns next /mcp call into 401
    assert web.delete(f"/api/mcp/connections/{conn_id}").status_code == 204
    revoked = _rpc(anon, token, "tools/list")
    assert revoked.status_code == 401
    assert "WWW-Authenticate" in revoked.headers


# ---------------------------------------------------------------- server-wide HABITS_MCP_ENABLED=false

DISABLED = "AI connections are disabled on this server."


def test_disabling_mcp_on_server_blocks_tools_and_re_enabling_resumes(anon, web, monkeypatch):
    key, _ = _create_pat(web, "Key")
    oauth, _ = _oauth_token(anon, web, "OAuth app")
    monkeypatch.setattr(get_settings(), "mcp_enabled", False)

    for token in (key, oauth):
        assert _rpc(anon, token, "initialize", {"protocolVersion": "2025-06-18"}).json()["result"]["serverInfo"]
        assert _rpc(anon, token, "tools/list").json()["result"]["tools"] == []
        for tool, args in (("get_today", {}), ("create_habits", {"habits": [{"name": "X", "kind": "check"}]})):
            result = _rpc(anon, token, "tools/call", {"name": tool, "arguments": args}).json()["result"]
            assert result == {"content": [{"type": "text", "text": DISABLED}], "isError": True}
    assert web.get("/api/habits").json() == []

    monkeypatch.setattr(get_settings(), "mcp_enabled", True)
    for token in (key, oauth):
        assert _tool_names(anon, token) == DEFAULT_TOOLS
        assert _rpc(anon, token, "tools/call", {"name": "get_today", "arguments": {}}).json()["result"]["isError"] is False


def test_disabling_mcp_blocks_creating_new_keys_or_oauth_consent(anon, web, monkeypatch):
    monkeypatch.setattr(get_settings(), "mcp_enabled", False)
    refused = web.post("/api/mcp/keys", json={"name": "Disabled"})
    assert refused.status_code == 403
    assert without_id(refused.json()) == {"detail": DISABLED, "code": "mcp_disabled"}
    reg = anon.post("/api/oauth/register", json={"client_name": "App", "redirect_uris": ["https://claude.ai/cb"]}).json()
    consent = web.post(
        "/api/oauth/authorize",
        json={"client_id": reg["client_id"], "redirect_uri": "https://claude.ai/cb", "code_challenge": "c" * 43},
    )
    assert consent.status_code == 403 and consent.json()["code"] == "mcp_disabled"
    assert web.get("/api/mcp/connections").json()["connections"] == []


def test_notes_need_the_journal_permission(anon, web):
    """The consent page promises "habits, routines & stats" without it, so
    notes on days and habits stay out of every answer. The fields stay."""
    day = "2026-12-20"
    habit = {"name": "Run", "kind": "check", "color": "orange", "icon": "star", "start_date": day}
    hid = web.post("/api/habits", json=habit).json()["id"]
    assert web.put(f"/api/entries/{hid}/{day}", json={"value": 100, "note": "MARKER-HABIT"}).status_code == 200
    assert web.put(f"/api/days/{day}/note", json={"note": "MARKER-DAY"}).status_code == 200

    def call(token: str, name: str, arguments: dict) -> dict:
        return _rpc(anon, token, "tools/call", {"name": name, "arguments": arguments}).json()["result"]

    def log(token: str, **entry) -> dict:
        arguments = {"entries": [{"habit_id": hid, "day": day, "value": 100, **entry}]}
        return call(token, "log_habit_entries", arguments)["structuredContent"]["logged"][0]

    everything_else = {
        "can_log_habits": True, "can_write_habits": True, "can_write_journal": True, "can_archive_habits": True,
    }
    without, _ = _create_pat(web, "No journal", {**everything_else, "can_read_journal": False})
    today = call(without, "get_today", {"day": day})
    assert "MARKER" not in json.dumps(today)
    assert today["structuredContent"]["day_note"] == "" and today["structuredContent"]["habits"][0]["note"] == ""
    for name, arguments in (
        ("list_habits", {}),
        ("list_routines", {}),
        ("get_stats", {"today": day}),
        ("update_habits", {"habits": [{"habit_id": hid, "name": "Run far"}]}),
        ("archive_habits", {"items": [{"habit_id": hid, "archive": False}]}),
    ):
        answer = call(without, name, arguments)
        assert answer["isError"] is False and "MARKER" not in json.dumps(answer), name

    # Logging a value keeps the note, and says nothing about it.
    assert log(without)["note"] == ""
    reader, _ = _create_pat(web, "Reads the journal", {"can_log_habits": True, "can_read_journal": True})
    today = call(reader, "get_today", {"day": day})["structuredContent"]
    assert today["day_note"] == "MARKER-DAY" and today["habits"][0]["note"] == "MARKER-HABIT"
    assert log(reader)["note"] == "MARKER-HABIT"
    # A note the call itself wrote comes back as before.
    assert log(without, note="its own")["note"] == "its own"
