"""Two accounts: account B must not be able to read, change or delete anything of A's.

Every route comes from the app itself (``app.routes``). A route without a case
in ``CASES`` fails ``test_every_route_has_a_case``, so a new route cannot be
forgotten: give it a case that aims it at A's ids.

Each case is called as B twice, once as B's browser (cookie) and once as B's
phone (bearer token), with A's ids filled into the path and the body. B's reply
must contain nothing of A's, and afterwards every row A owns must be exactly as
it was.
"""

import json
import uuid
from collections.abc import Callable
from dataclasses import dataclass, field
from typing import Any

import pytest
from fastapi.routing import APIRoute, iter_route_contexts
from fastapi.testclient import TestClient
from sqlalchemy import select

from app import limits, models
from app.config import get_settings
from app.main import app
from app.services.store import now_ms

from .conftest import CSRF, EMAIL, OwnerSession, add_account, client_for, user_id

B_EMAIL = "b@example.com"
B_PASSWORD = "b's own password"
MON = "2026-03-02"
# Every piece of A's text contains this, so a leak of any of it is easy to spot.
SECRET = "A-secret"
# A link secret that was never issued (they are 43 characters).
NO_LINK = "x" * 43


@dataclass
class Case:
    status: int
    body: dict | Callable[[dict], dict] | None = None
    query: dict | None = None
    # Path parameters to use instead of A's ids, e.g. B's own habit.
    path: dict = field(default_factory=dict)
    headers: dict | None = None
    # Routes that answer without signing in.
    public: bool = False


def _sync_over_a(ids: dict) -> dict:
    """A sync upload that tries to overwrite or delete everything of A's."""
    later = now_ms() + 60_000
    schedule = [{"start": MON, "weekdays": 127}]
    return {
        "cursor": 0,
        "changes": {
            "categories": [
                {"id": ids["category_id"], "name": "B hijack", "updated_at": later, "deleted": True}
            ],
            "groups": [{"id": ids["group_id"], "name": "B hijack", "updated_at": later, "deleted": True}],
            "habits": [
                {
                    "id": ids["habit_id"],
                    "name": "B hijack",
                    "kind": "check",
                    "schedule": schedule,
                    "start_date": MON,
                    "updated_at": later,
                    "deleted": True,
                },
                # B's own new habit, filed under A's category (via category_id and category_ids).
                {
                    "id": str(uuid.uuid4()),
                    "name": "B in A's category",
                    "kind": "check",
                    "category_id": ids["category_id"],
                    "category_ids": [ids["category_id"]],
                    "schedule": schedule,
                    "start_date": MON,
                    "updated_at": later,
                },
                # B's own new habit, put in A's group.
                {
                    "id": str(uuid.uuid4()),
                    "name": "B in A's group",
                    "kind": "check",
                    "group_id": ids["group_id"],
                    "schedule": schedule,
                    "start_date": MON,
                    "updated_at": later,
                },
            ],
            "entries": [
                {
                    "habit_id": ids["habit_id"],
                    "day": MON,
                    "value": 0,
                    "note": "B hijack",
                    "updated_at": later,
                    "deleted": True,
                }
            ],
            # Day notes are keyed by account and day, so this is B's own.
            "day_notes": [{"day": MON, "note": "B's own day note", "updated_at": later}],
            "journals": [
                {"id": ids["journal_id"], "name": "B hijack", "color": "red", "updated_at": later, "deleted": True}
            ],
            "journal_prompts": [
                {"id": ids["prompt_id"], "text": "B hijack", "updated_at": later, "deleted": True}
            ],
            "journal_entries": [
                {
                    "id": ids["entry_id"],
                    "day": MON,
                    "entry_at": later,
                    "body": "B hijack",
                    "updated_at": later,
                    "deleted": True,
                },
                {
                    "id": str(uuid.uuid4()),
                    "day": MON,
                    "entry_at": later,
                    "body": "B in A's habit",
                    "habit_id": ids["habit_id"],
                    "updated_at": later,
                },
                {
                    "id": str(uuid.uuid4()),
                    "journal_id": ids["journal_id"],
                    "day": MON,
                    "entry_at": later,
                    "body": "B in A's journal",
                    "updated_at": later,
                },
            ],
        },
    }


CASES: dict[tuple[str, str], list[Case]] = {
    ("GET", "/api/health"): [Case(200, public=True)],
    # The detailed check answers anyone who reaches the API directly (only
    # the server itself: nginx refuses it), and holds no account's data.
    ("GET", "/api/health/details"): [Case(200, public=True)],
    # ---- auth
    ("POST", "/api/auth/login"): [
        Case(401, body={"email": EMAIL, "password": B_PASSWORD}, public=True),
    ],
    ("POST", "/api/auth/logout"): [Case(204)],
    ("GET", "/api/auth/me"): [Case(200)],
    ("PATCH", "/api/auth/me"): [
        Case(200, body={"display_name": "B renamed"}),
        Case(200, body={"sign_in_emails": True}),
    ],
    ("POST", "/api/auth/password"): [
        Case(400, body={"current_password": "correct horse battery", "new_password": "hijacked!"}),
        Case(204, body={"current_password": B_PASSWORD, "new_password": B_PASSWORD}),
    ],
    ("GET", "/api/auth/sessions"): [Case(200)],
    # B's own Recent activity only (tests/test_activity.py checks what A's holds).
    ("GET", "/api/auth/activity"): [Case(200)],
    # ---- accounts (routers/account.py). B, or anyone, aiming at A's address:
    # the same reply as for any address, and A's account is unchanged.
    ("GET", "/api/auth/features"): [Case(200, public=True)],
    ("POST", "/api/auth/signup"): [
        Case(409, body={"email": EMAIL, "password": "B takes over A"}, public=True),
    ],
    ("POST", "/api/auth/verify/resend"): [Case(202, body={"email": EMAIL}, public=True)],
    ("POST", "/api/auth/verify"): [Case(410, body={"token": NO_LINK}, public=True)],
    ("POST", "/api/auth/links/check"): [Case(410, body={"token": NO_LINK}, public=True)],
    ("POST", "/api/auth/verify/refuse"): [Case(410, body={"token": NO_LINK}, public=True)],
    ("POST", "/api/auth/password/forgot"): [Case(202, body={"email": EMAIL}, public=True)],
    # Guessing A's reset code: wrong, like any guess for any address.
    ("POST", "/api/auth/password/code"): [Case(400, body={"email": EMAIL, "code": "000000"}, public=True)],
    ("POST", "/api/auth/password/reset"): [
        Case(410, body={"token": NO_LINK, "new_password": "B takes over A"}, public=True),
    ],
    # B asks to move B's account to A's address: refused by email, not by the
    # reply, which is the same as for a free address.
    ("POST", "/api/auth/email"): [Case(202, body={"new_email": EMAIL, "password": B_PASSWORD})],
    ("POST", "/api/auth/email/confirm"): [Case(410, body={"token": NO_LINK}, public=True)],
    # Deleting needs the account's own password: A's doesn't delete B, or A.
    ("POST", "/api/auth/delete"): [Case(400, body={"password": "correct horse battery"})],
    ("POST", "/api/auth/delete/request"): [Case(202, body={"email": EMAIL}, public=True)],
    ("POST", "/api/auth/delete/confirm"): [Case(410, body={"token": NO_LINK}, public=True)],
    ("POST", "/api/auth/not-me"): [Case(410, body={"token": NO_LINK}, public=True)],
    ("POST", "/api/auth/sessions/revoke-others"): [Case(204)],
    ("DELETE", "/api/auth/sessions/{session_id}"): [Case(404)],
    # ---- categories
    ("GET", "/api/categories"): [Case(200)],
    # Another account's id gets the same "not found" as an id that can't exist:
    # never "already exists", which would confirm it does.
    ("POST", "/api/categories"): [
        Case(404, body={"id": "{category_id}", "name": "B hijack"}),
        Case(404, body={"name": "B's routine", "habit_ids": ["{habit_id}"]}),
    ],
    ("PATCH", "/api/categories/{category_id}"): [
        Case(404, body={"name": "B hijack"}),
        Case(404, body={"habit_ids": ["{habit_id}"]}, path={"category_id": "{b_category_id}"}),
    ],
    ("DELETE", "/api/categories/{category_id}"): [Case(404)],
    # ---- groups
    ("GET", "/api/groups"): [Case(200)],
    ("POST", "/api/groups"): [
        Case(404, body={"id": "{group_id}", "name": "B hijack"}),
        Case(404, body={"name": "B's group", "habit_ids": ["{habit_id}"]}),
    ],
    ("POST", "/api/groups/reorder"): [Case(404, body={"ids": ["{group_id}"]})],
    ("POST", "/api/groups/move"): [
        Case(404, body={"habit_ids": ["{habit_id}"], "group_id": None}),
        # B's own habit moved into A's group.
        Case(404, body={"habit_ids": ["{b_habit_id}"], "group_id": "{group_id}"}),
    ],
    ("PATCH", "/api/groups/{group_id}"): [Case(404, body={"name": "B hijack"})],
    ("DELETE", "/api/groups/{group_id}"): [Case(404)],
    # ---- habits
    ("GET", "/api/habits"): [Case(200)],
    ("POST", "/api/habits"): [
        Case(404, body={"id": "{habit_id}", "name": "B hijack", "kind": "check", "start_date": MON}),
        Case(
            404,
            body={"name": "B's own", "kind": "check", "start_date": MON, "category_id": "{category_id}"},
        ),
        Case(
            404,
            body={"name": "B's own", "kind": "check", "start_date": MON, "category_ids": ["{category_id}"]},
        ),
        Case(404, body={"name": "B's own", "kind": "check", "start_date": MON, "group_id": "{group_id}"}),
    ],
    ("POST", "/api/habits/reorder"): [Case(404, body={"ids": ["{habit_id}"]})],
    ("PATCH", "/api/habits/{habit_id}"): [
        Case(404, body={"name": "B hijack", "archived_on": MON}),
        # B's own habit moved into A's category.
        Case(404, body={"category_id": "{category_id}"}, path={"habit_id": "{b_habit_id}"}),
        Case(404, body={"category_ids": ["{category_id}"]}, path={"habit_id": "{b_habit_id}"}),
        Case(404, body={"group_id": "{group_id}"}, path={"habit_id": "{b_habit_id}"}),
    ],
    ("DELETE", "/api/habits/{habit_id}"): [Case(404)],
    ("GET", "/api/habits/{habit_id}/entries"): [Case(404)],
    # ---- entries and days
    ("PUT", "/api/entries/{habit_id}/{day}"): [Case(404, body={"value": 0, "note": "B hijack"})],
    ("DELETE", "/api/entries/{habit_id}/{day}"): [Case(404)],
    ("GET", "/api/days/{day}"): [Case(200)],
    ("PUT", "/api/days/{day}/note"): [Case(200, body={"note": "B's own day note"})],
    # ---- journal
    ("GET", "/api/journals"): [Case(200)],
    ("GET", "/api/journals/{journal_id}"): [Case(404)],
    ("POST", "/api/journals"): [Case(404, body={"id": "{journal_id}", "name": "B hijack"})],
    ("PATCH", "/api/journals/{journal_id}"): [Case(404, body={"name": "B hijack"})],
    ("DELETE", "/api/journals/{journal_id}"): [Case(404)],
    ("GET", "/api/journal"): [Case(200), Case(200, query={"journal_id": "{journal_id}"})],
    ("POST", "/api/journal"): [
        Case(404, body={"id": "{entry_id}", "day": MON, "body": "B hijack"}),
        Case(404, body={"day": MON, "body": "B's entry", "habit_id": "{habit_id}"}),
        Case(404, body={"day": MON, "body": "B's entry", "category_id": "{category_id}"}),
        Case(422, body={"day": MON, "body": "B's entry", "journal_id": "{journal_id}"}),
    ],
    ("PATCH", "/api/journal/{entry_id}"): [
        Case(404, body={"body": "B hijack"}),
        Case(404, body={"habit_id": "{habit_id}"}, path={"entry_id": "{b_entry_id}"}),
        Case(404, body={"category_id": "{category_id}"}, path={"entry_id": "{b_entry_id}"}),
        Case(422, body={"journal_id": "{journal_id}"}, path={"entry_id": "{b_entry_id}"}),
    ],
    ("DELETE", "/api/journal/{entry_id}"): [Case(404)],
    ("GET", "/api/journal/prompts"): [Case(200)],
    ("POST", "/api/journal/prompts"): [Case(404, body={"id": "{prompt_id}", "text": "B hijack"})],
    ("PATCH", "/api/journal/prompts/{prompt_id}"): [Case(404, body={"text": "B hijack"})],
    ("DELETE", "/api/journal/prompts/{prompt_id}"): [Case(404)],
    # ---- stats and export
    ("GET", "/api/stats/scores"): [Case(200, query={"start": MON, "end": MON})],
    ("GET", "/api/stats/habits"): [Case(200, query={"today": MON})],
    ("GET", "/api/stats/mood"): [
        Case(200, query={"days": 30, "today": MON}),
        Case(200, query={"days": 30, "today": MON, "journal_id": "{journal_id}"}),
    ],
    ("GET", "/api/export"): [Case(200)],
    ("GET", "/api/export/entries.csv"): [Case(200)],
    ("GET", "/api/export/journal.csv"): [Case(200)],
    ("GET", "/api/imports/current"): [Case(200)],
    ("GET", "/api/imports/{import_id}"): [Case(404)],
    ("POST", "/api/imports/{import_id}/cancel"): [Case(404)],
    ("POST", "/api/import"): [
        Case(200, body={}),
        # The id of an import of A's: an import of B's own from then on, and no word that the id is taken.
        Case(202, body={}, headers={"X-Import-Id": "{import_id}"}),
    ],
    # ---- sync
    ("POST", "/api/sync"): [Case(200, body=_sync_over_a), Case(200, body={"cursor": 0})],
    # ---- OAuth 2.1 & MCP
    ("GET", "/.well-known/oauth-protected-resource"): [Case(200, public=True)],
    ("GET", "/.well-known/oauth-protected-resource/mcp"): [Case(200, public=True)],
    ("GET", "/.well-known/oauth-authorization-server"): [Case(200, public=True)],
    ("POST", "/api/oauth/register"): [
        Case(201, body={"client_name": "B App", "redirect_uris": ["https://b.example.com/cb"]}, public=True)
    ],
    ("GET", "/api/oauth/client/{client_id}"): [Case(404, path={"client_id": "unknown-client"})],
    ("POST", "/api/oauth/authorize"): [
        Case(
            400,
            body={
                "client_id": "unknown-client",
                "redirect_uri": "https://b.example.com/cb",
                "code_challenge": "a" * 43,
            },
        )
    ],
    ("POST", "/api/oauth/token"): [
        Case(
            400,
            body={
                "grant_type": "authorization_code",
                "code": NO_LINK,
                "redirect_uri": "https://b.example.com/cb",
                "client_id": "unknown-client",
                "code_verifier": "a" * 43,
            },
            public=True,
        )
    ],
    ("POST", "/api/oauth/revoke"): [Case(200, body={"token": NO_LINK}, public=True)],
    ("GET", "/api/mcp/connections"): [Case(200)],
    ("POST", "/api/mcp/keys"): [Case(201, body={"name": "B key"})],
    ("PATCH", "/api/mcp/connections/{connection_id}"): [Case(404, body={"name": "B hijack"})],
    ("DELETE", "/api/mcp/connections/{connection_id}"): [Case(404)],
    ("POST", "/mcp"): [Case(401, body={"jsonrpc": "2.0", "id": 1, "method": "ping"})],
    ("GET", "/mcp"): [Case(405, public=True)],
    ("DELETE", "/mcp"): [Case(405, public=True)],
}


def app_routes() -> list[tuple[str, str]]:
    """Every (method, path) the app answers, taken from the app itself."""
    found = []
    for route in iter_route_contexts(app.routes):
        if isinstance(route.original_route, APIRoute):
            found.extend((method, route.path) for method in route.methods if method != "HEAD")
    return sorted(found)


def fill(value: Any, ids: dict) -> Any:
    """Replace "{name}" placeholders in a path or body with real ids."""
    if isinstance(value, str):
        for name, real in ids.items():
            value = value.replace("{" + name + "}", real)
        return value
    if isinstance(value, dict):
        return {k: fill(v, ids) for k, v in value.items()}
    if isinstance(value, list):
        return [fill(v, ids) for v in value]
    return value


def call(client: TestClient, method: str, path: str, case: Case, ids: dict, path_ids: dict | None = None):
    path_ids = path_ids if path_ids is not None else {**ids, **fill(case.path, ids)}
    body = case.body(ids) if callable(case.body) else fill(case.body, ids)
    return client.request(
        method, fill(path, path_ids), json=body, params=fill(case.query, ids), headers=fill(case.headers, ids)
    )


def snapshot(user_id: int) -> dict[str, list[str]]:
    """Every row the account owns, column by column."""
    tables = {}
    with OwnerSession() as db:
        for model in (
            models.User,
            models.AuthSession,
            models.Category,
            models.Group,
            models.Habit,
            models.Entry,
            models.DayNote,
            models.Journal,
            models.JournalEntry,
            models.JournalPrompt,
            models.McpConnection,
            models.OAuthCode,
            models.Import,
            models.ImportFile,
        ):
            owner = model.id if model is models.User else model.user_id
            rows = db.scalars(select(model).where(owner == user_id)).all()
            tables[model.__tablename__] = sorted(
                json.dumps(
                    {c.key: getattr(row, c.key) for c in model.__table__.columns},
                    default=str,
                    sort_keys=True,
                )
                for row in rows
            )
    return tables


@pytest.fixture(autouse=True)
def _many_emails(monkeypatch):
    """Every case is called several times with A's address; the limit on
    emails to one address (tested in test_accounts.py) would refuse the later ones."""
    monkeypatch.setattr(limits, "EMAILS_TO", limits.Policy("emails to address", 1000, 1000, 1000, 1000))
    monkeypatch.setattr(get_settings(), "emails_to_address_per_day", 1000)


@pytest.fixture
def accounts(web, phone):
    """A's data (made through A's browser and phone) and account B with a habit of its own."""
    a_id = user_id(EMAIL)
    category = web.post(
        "/api/categories",
        json={"name": f"{SECRET} category", "color": "red", "start_time": "07:00", "end_time": "08:00", "icon": "sunrise"},
    ).json()
    a_group = web.post("/api/groups", json={"name": f"{SECRET} group"}).json()
    habit = web.post(
        "/api/habits",
        json={
            "name": f"{SECRET} habit",
            "description": f"{SECRET} description",
            "kind": "percent",
            "weight": 3,
            "reminder_time": "07:00",
            "color": "sky",
            "category_id": category["id"],
            "group_id": a_group["id"],
            "start_date": MON,
        },
    ).json()
    assert web.put(f"/api/entries/{habit['id']}/{MON}", json={"value": 40, "note": f"{SECRET} entry"}).status_code == 200
    assert web.put(f"/api/days/{MON}/note", json={"note": f"{SECRET} day note"}).status_code == 200
    j_prompt = web.post("/api/journal/prompts", json={"text": f"{SECRET} prompt"}).json()
    j_journal = web.post("/api/journals", json={"name": f"{SECRET} journal", "color": "blue"}).json()
    j_entry = web.post(
        "/api/journal",
        json={
            "day": MON,
            "title": f"{SECRET} title",
            "body": f"{SECRET} journal",
            "journal_id": j_journal["id"],
            "habit_id": habit["id"],
            "tags": ["secret"],
        },
    ).json()
    mcp_key = web.post("/api/mcp/keys", json={"name": f"{SECRET} key"}).json()
    sessions = web.get("/api/auth/sessions").json()
    assert len(sessions) == 2  # A's browser and A's phone
    import_id = str(uuid.uuid4())
    with OwnerSession() as db:
        a_import = {"user_id": user_id(EMAIL), "size": 1, "created_at": now_ms(), "device": f"{SECRET} device"}
        db.add(models.Import(id=import_id, state="failed", message=f"{SECRET} message", finished_at=now_ms(), **a_import))
        db.flush()
        db.add(models.ImportFile(user_id=user_id(EMAIL), import_id=import_id, content=f"{SECRET} file".encode()))
        db.commit()

    b_id = add_account(B_EMAIL, B_PASSWORD, "B")
    b_client = client_for(b_id, browser=True)
    b_category = b_client.post("/api/categories", json={"name": "B's routine"})
    assert b_category.status_code == 201
    b_habit = b_client.post(
        "/api/habits", json={"name": "B's habit", "kind": "check", "start_date": MON}
    )
    assert b_habit.status_code == 201
    b_entry = b_client.post("/api/journal", json={"day": MON, "body": "B's journal"})
    assert b_entry.status_code == 201

    ids = {
        "category_id": category["id"],
        "group_id": a_group["id"],
        "habit_id": habit["id"],
        "journal_id": j_journal["id"],
        "entry_id": j_entry["id"],
        "prompt_id": j_prompt["id"],
        "connection_id": mcp_key["connection"]["id"],
        "import_id": import_id,
        "session_id": next(s["id"] for s in sessions if s["platform"] == "android"),
        "day": MON,
        "b_category_id": b_category.json()["id"],
        "b_habit_id": b_habit.json()["id"],
        "b_entry_id": b_entry.json()["id"],
    }
    # Anything of A's that must never appear in a reply to B.
    secrets = [
        SECRET,
        EMAIL,
        category["id"],
        a_group["id"],
        habit["id"],
        j_journal["id"],
        j_entry["id"],
        j_prompt["id"],
        mcp_key["connection"]["id"],
        mcp_key["secret"],
        *(s["id"] for s in sessions),
    ]
    return {"a_id": user_id(EMAIL), "b_id": b_id, "ids": ids, "secrets": secrets}


def test_every_route_has_a_case():
    missing = [route for route in app_routes() if route not in CASES]
    assert not missing, f"Add a case for each new route to CASES in this file: {missing}"
    gone = [route for route in CASES if route not in app_routes()]
    assert not gone, f"These routes no longer exist; remove their cases: {gone}"


def test_b_can_neither_see_nor_touch_a(accounts, web, phone):
    a_id, b_id, ids = accounts["a_id"], accounts["b_id"], accounts["ids"]
    before = snapshot(a_id)
    a_views = {
        path: web.get(path).json() for path in ("/api/habits", "/api/categories", "/api/groups", f"/api/days/{MON}")
    }

    seq = 0
    for (method, path), cases in CASES.items():
        for case in cases:
            for browser in (True, False):
                seq += 1
                # A fresh session (and IP for public routes) for every call:
                # some cases sign it out, and per-IP limits are tested in
                # test_accounts.py / test_limits.py.
                client = (
                    TestClient(app, client=(f"198.51.100.{seq}", 50000), headers=CSRF)
                    if case.public
                    else client_for(b_id, browser)
                )
                response = call(client, method, path, case, ids)
                where = f"{method} {path} as B's {'browser' if browser else 'phone'}"
                assert response.status_code == case.status, f"{where}: {response.status_code} {response.text}"
                for secret in accounts["secrets"]:
                    assert secret not in response.text, f"{where} revealed {secret!r}: {response.text}"

    assert snapshot(a_id) == before
    # A still sees exactly what it saw before, through the API too.
    for path, seen in a_views.items():
        assert web.get(path).json() == seen, path
    assert phone.get("/api/auth/me").json()["email"] == EMAIL


def test_signed_out_callers_get_nothing(accounts):
    ids = accounts["ids"]
    anonymous = TestClient(app, headers=CSRF)
    for (method, path), cases in CASES.items():
        for case in cases:
            response = call(anonymous, method, path, case, ids)
            expected = case.status if case.public else 401
            assert response.status_code == expected, f"{method} {path}: {response.text}"
            for secret in accounts["secrets"]:
                assert secret not in response.text, f"{method} {path} revealed {secret!r}"


@pytest.mark.parametrize(
    "bad_id",
    ["not-a-uuid", "00000000-0000-0000-0000-00000000000g", "", "%00"],
    ids=["word", "bad-hex", "empty", "nul"],
)
def test_malformed_ids_read_as_unknown(accounts, web, bad_id):
    """An id that is not a lowercase UUID is "not found", like an unknown one, never a crash."""
    ids = accounts["ids"]
    for (method, path), cases in CASES.items():
        params = [
            p
            for p in (
                "habit_id",
                "category_id",
                "group_id",
                "journal_id",
                "entry_id",
                "prompt_id",
                "session_id",
                "connection_id",
                "import_id",
            )
            if "{" + p + "}" in path
        ]
        if not params:
            continue
        for param in params:
            response = call(web, method, path, cases[0], ids, path_ids={**ids, param: bad_id})
            # An empty id leaves a path that may belong to another route (e.g. GET /api/journals/).
            expected = {200, 404, 405} if bad_id == "" and (method, path) == ("GET", "/api/journals/{journal_id}") else ({404, 405} if bad_id == "" else {404})
            assert response.status_code in expected, f"{method} {path} with {param}={bad_id!r}: {response.text}"


def test_ids_are_case_sensitive(accounts, web):
    """A's own ids in capitals are not A's ids: the API only knows lowercase ones."""
    ids = accounts["ids"]
    upper = {k: v.upper() for k, v in ids.items() if k.endswith("_id")}
    for (method, path), cases in CASES.items():
        if not any("{" + p + "}" in path for p in upper):
            continue
        response = call(web, method, path, cases[0], ids, path_ids={**ids, **upper})
        assert response.status_code == 404, f"{method} {path}: {response.text}"
