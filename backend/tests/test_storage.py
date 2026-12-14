"""What the database stores and how it sorts: the same answers as before the move to PostgreSQL."""

import uuid

import pytest
from sqlalchemy import update

from app import models
from app.cli import create_user, set_password
from app.services.store import now_ms

from .conftest import EMAIL, PASSWORD, OwnerSession

MON = "2026-03-02"


def habit_row(name: str, **extra) -> dict:
    return {
        "id": str(uuid.uuid4()),
        "name": name,
        "kind": "check",
        "schedule": [{"start": MON, "weekdays": 127}],
        "start_date": MON,
        "updated_at": now_ms() - 1000,
        **extra,
    }


def test_names_sort_by_their_bytes(web, phone):
    """Case-insensitive secondary tie-break (lower(name), name), deterministic across locales."""
    names = ["apple", "Banana", "Éclair", "cherry", "Apple"]
    rows = [habit_row(name, position=0) for name in names]
    categories = [{"id": str(uuid.uuid4()), "name": name, "updated_at": now_ms()} for name in names]
    response = phone.post("/api/sync", json={"cursor": 0, "changes": {"habits": rows, "categories": categories}})
    assert response.status_code == 200
    expected = ["Apple", "apple", "Banana", "cherry", "Éclair"]
    assert [h["name"] for h in web.get("/api/habits").json()] == expected
    assert [c["name"] for c in web.get("/api/categories").json()] == expected


def test_old_large_positions_are_kept_until_the_habit_changes(phone, web):
    """The old SQLite data may hold any 64-bit position. It is shown as it is,
    and brought into range (at most 100,000) the next time the habit changes.
    New changes can't send such positions (test_validation.py)."""
    habit = web.post("/api/habits", json={"name": "Far down", "kind": "check", "start_date": MON}).json()
    with OwnerSession() as db:
        db.execute(update(models.Habit).where(models.Habit.id == habit["id"]).values(position=2**40))
        db.commit()
    assert web.get("/api/habits").json()[0]["position"] == 2**40
    renamed = web.patch(f"/api/habits/{habit['id']}", json={"name": "Still far down"})
    assert renamed.status_code == 200, renamed.text
    assert renamed.json()["position"] == 100_000


def test_text_with_a_nul_character_is_refused(web, anon):
    """PostgreSQL can't store it, so it is a clean 422 instead of an error."""
    nul = "bad\x00text"
    habit = web.post("/api/habits", json={"name": "Read", "kind": "check", "start_date": MON}).json()
    refused = [
        web.post("/api/habits", json={"name": nul, "kind": "check", "start_date": MON}),
        web.post("/api/habits", json={"name": "x", "description": nul, "kind": "check", "start_date": MON}),
        web.post("/api/categories", json={"name": nul}),
        web.put(f"/api/entries/{habit['id']}/{MON}", json={"value": 100, "note": nul}),
        web.put(f"/api/days/{MON}/note", json={"note": nul}),
        web.patch("/api/auth/me", json={"display_name": nul}),
        anon.post("/api/auth/login", json={"email": f"{EMAIL}{nul}", "password": PASSWORD}),
        anon.post("/api/auth/login", json={"email": EMAIL, "password": PASSWORD, "device_name": nul}),
    ]
    assert [r.status_code for r in refused] == [422] * len(refused)
    # Sync refuses that row alone and says why.
    synced = web.post("/api/sync", json={"cursor": 0, "changes": {"habits": [habit_row(nul)]}}).json()
    assert [(r["reason"], r["message"]) for r in synced["rejected"]] == [
        ("invalid", "name: Text must not contain the NUL character")
    ]
    assert [h["name"] for h in web.get("/api/habits").json()] == ["Read"]


def test_cli_creates_an_account_and_resets_its_password(anon, phone):
    create_user("New@Example.com", "New Person", "first password")
    signed_in = anon.post("/api/auth/login", json={"email": "new@example.com", "password": "first password"})
    assert signed_in.status_code == 200
    assert signed_in.json()["user"]["display_name"] == "New Person"
    with pytest.raises(SystemExit, match="already exists"):
        create_user("new@example.com", "", "another password")

    set_password(EMAIL, "a brand new password")
    assert phone.get("/api/auth/me").status_code == 401  # every device is signed out
    assert anon.post("/api/auth/login", json={"email": EMAIL, "password": PASSWORD}).status_code == 401
    login = anon.post("/api/auth/login", json={"email": EMAIL, "password": "a brand new password"})
    assert login.status_code == 200
    with pytest.raises(SystemExit, match="No account"):
        set_password("nobody@example.com", "whatever password")
