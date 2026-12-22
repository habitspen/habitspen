"""MCP hard safety guardrails: batch caps, append-only journal, zero-delete, and cross-account isolation."""

import pytest
import uuid
from datetime import date, timedelta

from sqlalchemy import select

from app import models
from app.mcp.tools import TOOLS

from .conftest import EMAIL, OwnerSession, add_account, client_for, user_id
from .test_mcp_protocol import _create_pat, _rpc
from .test_two_accounts import snapshot

TODAY = date.today().isoformat()


def _full_pat(web, name: str = "GuardrailBot") -> tuple[str, str]:
    return _create_pat(
        web,
        name,
        {
            "can_log_habits": True,
            "can_write_habits": True,
            "can_read_journal": True,
            "can_write_journal": True,
            "can_archive_habits": True,
        },
    )


def test_a_change_of_days_that_would_change_the_past_is_refused_whole(anon, web):
    token, _ = _full_pat(web)
    first = date(2025, 1, 6)
    parts = [{"start": (first + timedelta(weeks=i)).isoformat(), "weekdays": 1 + i % 2} for i in range(60)]
    gym = {"id": str(uuid.uuid4()), "name": "Gym", "kind": "check", "start_date": "2025-01-06", "schedule": parts}
    assert web.post("/api/import", json={"mode": "merge", "habits": [gym]}).status_code == 200
    web.post("/api/habits", json={"name": "Read", "kind": "check", "start_date": "2025-01-06"})
    before = web.get("/api/habits").json()
    ids = {h["name"]: h["id"] for h in before}

    result = _rpc(anon, token, "tools/call", {"name": "update_habits", "arguments": {"habits": [
        {"habit_id": ids["Read"], "weight": 3},
        {"habit_id": ids["Gym"], "weekdays": 127, "effective_from": "2026-03-10"},
    ]}}).json()["result"]
    assert result["isError"] is True
    assert "The days of Gym have changed too many times" in result["content"][0]["text"]
    assert web.get("/api/habits").json() == before  # Read's change went back too


def test_batch_cap_boundaries_enforced(anon, web):
    token, _ = _full_pat(web)

    # create_habits: 32 succeeds, 33 rejected
    habits_33 = [{"name": f"H{i}", "kind": "check"} for i in range(33)]
    assert _rpc(anon, token, "tools/call", {"name": "create_habits", "arguments": {"habits": habits_33}}).json()["result"]["isError"] is True

    habits_32 = [{"name": f"H{i}", "kind": "check"} for i in range(32)]
    res_32 = _rpc(anon, token, "tools/call", {"name": "create_habits", "arguments": {"habits": habits_32}}).json()["result"]
    assert res_32["isError"] is False
    habit_ids = [h["id"] for h in res_32["structuredContent"]["habits"]]
    assert len(habit_ids) == 32

    # update_habits: 32 succeeds, 33 rejected
    upd_32 = [{"habit_id": hid, "weight": 3} for hid in habit_ids]
    assert _rpc(anon, token, "tools/call", {"name": "update_habits", "arguments": {"habits": upd_32}}).json()["result"]["isError"] is False
    upd_33 = [*upd_32, {"habit_id": habit_ids[0], "weight": 1}]
    assert _rpc(anon, token, "tools/call", {"name": "update_habits", "arguments": {"habits": upd_33}}).json()["result"]["isError"] is True

    # log_habit_entries: 32 succeeds, 33 rejected
    log_32 = [{"habit_id": hid, "day": TODAY, "value": 100} for hid in habit_ids]
    assert _rpc(anon, token, "tools/call", {"name": "log_habit_entries", "arguments": {"entries": log_32}}).json()["result"]["isError"] is False
    log_33 = [*log_32, {"habit_id": habit_ids[0], "day": TODAY, "value": 0}]
    assert _rpc(anon, token, "tools/call", {"name": "log_habit_entries", "arguments": {"entries": log_33}}).json()["result"]["isError"] is True

    # archive_habits: 32 succeeds, 33 rejected
    arch_32 = [{"habit_id": hid, "archive": True} for hid in habit_ids]
    assert _rpc(anon, token, "tools/call", {"name": "archive_habits", "arguments": {"items": arch_32}}).json()["result"]["isError"] is False
    arch_33 = [*arch_32, {"habit_id": habit_ids[0], "archive": False}]
    assert _rpc(anon, token, "tools/call", {"name": "archive_habits", "arguments": {"items": arch_33}}).json()["result"]["isError"] is True

    # create_routines: 8 succeeds, 9 rejected
    rout_9 = [{"name": f"R{i}"} for i in range(9)]
    assert _rpc(anon, token, "tools/call", {"name": "create_routines", "arguments": {"routines": rout_9}}).json()["result"]["isError"] is True
    rout_8 = [{"name": f"R{i}"} for i in range(8)]
    r_res = _rpc(anon, token, "tools/call", {"name": "create_routines", "arguments": {"routines": rout_8}}).json()["result"]
    assert r_res["isError"] is False
    routine_ids = [r["id"] for r in r_res["structuredContent"]["routines"]]
    assert len(routine_ids) == 8

    # update_routines: 8 succeeds, 9 rejected
    rupd_8 = [{"routine_id": rid, "color": "orange"} for rid in routine_ids]
    assert _rpc(anon, token, "tools/call", {"name": "update_routines", "arguments": {"routines": rupd_8}}).json()["result"]["isError"] is False
    rupd_9 = [*rupd_8, {"routine_id": routine_ids[0], "color": "blue"}]
    assert _rpc(anon, token, "tools/call", {"name": "update_routines", "arguments": {"routines": rupd_9}}).json()["result"]["isError"] is True

    # add_journal_entries: 3 succeeds, 4 rejected
    j_4 = [{"body": f"Entry {i}"} for i in range(4)]
    assert _rpc(anon, token, "tools/call", {"name": "add_journal_entries", "arguments": {"entries": j_4}}).json()["result"]["isError"] is True
    j_3 = [{"body": f"Entry {i}"} for i in range(3)]
    j_res = _rpc(anon, token, "tools/call", {"name": "add_journal_entries", "arguments": {"entries": j_3}}).json()["result"]
    assert j_res["isError"] is False
    assert j_res["structuredContent"]["count"] == 3


def test_append_only_journal_and_server_stamped_source_label(anon, web):
    token, _ = _full_pat(web, "Claude Desktop")
    existing = web.post("/api/journal", json={"day": TODAY, "body": "User original"}).json()

    # Passing id is forbidden (append-only, cannot overwrite existing)
    overwrite_attempt = _rpc(
        anon,
        token,
        "tools/call",
        {"name": "add_journal_entries", "arguments": {"entries": [{"id": existing["id"], "body": "Overwrite"}]}},
    ).json()["result"]
    assert overwrite_attempt["isError"] is True

    # Passing source_label: "" or "Fake" is ignored; server stamps connection.name
    added = _rpc(
        anon,
        token,
        "tools/call",
        {
            "name": "add_journal_entries",
            "arguments": {
                "entries": [
                    {"body": "First AI note", "source_label": ""},
                    {"body": "Second AI note", "source_label": "Fake"},
                ]
            },
        },
    ).json()["result"]
    assert added["isError"] is False
    items = added["structuredContent"]["entries"]
    assert len({item["id"] for item in items} | {existing["id"]}) == 3
    assert all(item["source_label"] == "Claude Desktop" for item in items)

    with OwnerSession() as db:
        orig = db.get(models.JournalEntry, existing["id"])
        assert orig.body == "User original" and orig.source_label == ""


def test_zero_delete_invariant_and_immutable_kind(anon, web):
    forbidden_words = ("delete", "remove", "purge", "wipe")
    for name, spec in TOOLS.items():
        assert not any(word in name.lower() for word in forbidden_words), name
        assert spec.to_mcp_definition()["annotations"]["destructiveHint"] is False
        assert name not in {"create_journal", "create_journals", "rename_journal", "update_journal", "delete_journal"}

    token, _ = _full_pat(web)
    habit = web.post("/api/habits", json={"name": "Immutable", "kind": "check", "start_date": TODAY}).json()

    # deleted: true and kind changes are rejected on write tools
    for tool_name, args in (
        ("update_habits", {"habits": [{"habit_id": habit["id"], "deleted": True}]}),
        ("update_habits", {"habits": [{"habit_id": habit["id"], "kind": "percent"}]}),
        ("log_habit_entries", {"entries": [{"habit_id": habit["id"], "day": TODAY, "value": 100, "deleted": True}]}),
        ("add_journal_entries", {"entries": [{"body": "hi", "deleted": True}]}),
    ):
        res = _rpc(anon, token, "tools/call", {"name": tool_name, "arguments": args}).json()["result"]
        assert res["isError"] is True


def test_mcp_cross_account_isolation(anon, web):
    # Account A data
    a_cat = web.post("/api/categories", json={"name": "A Routine"}).json()
    a_habit = web.post(
        "/api/habits",
        json={"name": "A Habit", "kind": "check", "start_date": TODAY, "category_ids": [a_cat["id"]]},
    ).json()
    web.put(f"/api/entries/{a_habit['id']}/{TODAY}", json={"value": 100, "note": "A secret note"})
    a_work = web.post("/api/journals", json={"name": "A Work", "color": "blue"}).json()
    a_journal = web.post("/api/journal", json={"day": TODAY, "body": "A secret journal", "habit_id": a_habit["id"]}).json()
    a_id = user_id(EMAIL)
    before = snapshot(a_id)

    # Account B with full MCP permissions
    b_id = add_account("b-mcp@example.com", "b's strong password", "B")
    b_web = client_for(b_id, browser=True)
    b_token, _ = _full_pat(b_web, "B Bot")

    # B's read tools never see A's data
    for read_tool in ("get_today", "list_habits", "list_routines", "get_stats", "list_journals", "list_journal_entries", "get_mood_stats"):
        res = _rpc(anon, b_token, "tools/call", {"name": read_tool, "arguments": {}}).json()["result"]
        assert res["isError"] is False
        text_out = res["content"][0]["text"]
        for secret in (a_cat["id"], a_habit["id"], a_journal["id"], "A Routine", "A Habit", "A secret"):
            assert secret not in text_out

    # B cannot log, update, archive, or link to A's UUIDs
    blocked_calls = [
        ("log_habit_entries", {"entries": [{"habit_id": a_habit["id"], "day": TODAY, "value": 0}]}),
        ("create_habits", {"habits": [{"name": "B Hijack", "kind": "check", "category_ids": [a_cat["id"]]}]}),
        ("update_habits", {"habits": [{"habit_id": a_habit["id"], "name": "Hijacked"}]}),
        ("create_routines", {"routines": [{"name": "B Routine", "habit_ids": [a_habit["id"]]}]}),
        ("update_routines", {"routines": [{"routine_id": a_cat["id"], "name": "Hijacked"}]}),
        ("archive_habits", {"items": [{"habit_id": a_habit["id"], "archive": True}]}),
        ("add_journal_entries", {"entries": [{"body": "B link A habit", "habit_id": a_habit["id"]}]}),
        ("add_journal_entries", {"entries": [{"body": "B link A routine", "category_id": a_cat["id"]}]}),
        ("add_journal_entries", {"entries": [{"body": "B in A journal", "journal_id": a_work["id"]}]}),
    ]
    for tool_name, args in blocked_calls:
        res = _rpc(anon, b_token, "tools/call", {"name": tool_name, "arguments": args}).json()["result"]
        assert res["isError"] is True, (tool_name, res)

    assert snapshot(a_id) == before


def test_mcp_journals_list_filter_and_add_into_chosen_journal(anon, web):
    token, _ = _full_pat(web, "JournalBot")
    work = web.post("/api/journals", json={"name": "Work", "color": "blue"}).json()
    gone = web.post("/api/journals", json={"name": "Gone", "color": "red"}).json()
    web.delete(f"/api/journals/{gone['id']}")

    listed = _rpc(anon, token, "tools/call", {"name": "list_journals", "arguments": {}}).json()["result"]
    assert listed["isError"] is False
    journals = listed["structuredContent"]["journals"]
    assert [j["name"] for j in journals] == ["Journal", "Work"]

    added = _rpc(
        anon,
        token,
        "tools/call",
        {
            "name": "add_journal_entries",
            "arguments": {
                "entries": [
                    {"body": "Main entry"},
                    {"body": "Work entry", "journal_id": work["id"]},
                ]
            },
        },
    ).json()["result"]
    assert added["isError"] is False
    entries = added["structuredContent"]["entries"]
    assert entries[0]["journal_id"] == journals[0]["id"]
    assert entries[1]["journal_id"] == work["id"]

    filtered = _rpc(
        anon,
        token,
        "tools/call",
        {"name": "list_journal_entries", "arguments": {"journal_id": work["id"]}},
    ).json()["result"]
    assert filtered["isError"] is False
    assert [e["body"] for e in filtered["structuredContent"]["items"]] == ["Work entry"]

    for bad_jid in (gone["id"], str(uuid.uuid4())):
        err = _rpc(
            anon,
            token,
            "tools/call",
            {"name": "add_journal_entries", "arguments": {"entries": [{"body": "Bad", "journal_id": bad_jid}]}},
        ).json()["result"]
        assert err["isError"] is True
        assert "deleted" in err["content"][0]["text"].lower()
