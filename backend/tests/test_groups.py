"""Groups (migration 0024): named, collapsible parts of the habit list.

A habit is in one group or none. The web app's routes enforce the name rules;
sync keeps every group a phone made, even one with a name already taken.
"""

import csv
import io
import os
import subprocess
import sys
import uuid
from pathlib import Path

import devdb
import psycopg
from sqlalchemy import text

from app import housekeeping
from app.services.store import now_ms

from .conftest import OwnerSession, add_account, client_for
from .test_mcp_protocol import _create_pat, _rpc
from .test_retention import age_deletions, all_revs, rows, user_rev

MON = "2026-03-02"


def habit(web, name="Read", **extra) -> dict:
    reply = web.post("/api/habits", json={"name": name, "kind": "check", "start_date": MON, **extra})
    assert reply.status_code == 201, reply.text
    return reply.json()


def group(web, name="Health", **extra) -> dict:
    reply = web.post("/api/groups", json={"name": name, **extra})
    assert reply.status_code == 201, reply.text
    return reply.json()


def groups_of(web) -> dict[str, str | None]:
    """Each habit's name and its group id, as the web app reads them."""
    return {h["name"]: h["group_id"] for h in web.get("/api/habits").json()}


def sync(client, cursor=0, **changes):
    reply = client.post("/api/sync", json={"cursor": cursor, "changes": changes})
    assert reply.status_code == 200, reply.text
    return reply.json()


def habit_row(name="Read", **extra) -> dict:
    return {
        "id": str(uuid.uuid4()),
        "name": name,
        "kind": "check",
        "schedule": [{"start": MON, "weekdays": 127}],
        "start_date": MON,
        "updated_at": now_ms() - 1000,
        **extra,
    }


def group_row(name="Health", **extra) -> dict:
    return {"id": str(uuid.uuid4()), "name": name, "updated_at": now_ms() - 1000, **extra}


# ---------------------------------------------------------------- the web app's routes


def test_create_list_rename_and_reorder(web):
    assert web.get("/api/groups").json() == []
    health = group(web, "Health")
    work = group(web, "  Work  ")
    assert (health["position"], work["position"], work["name"]) == (0, 1, "Work")
    # A new group goes to the end; the list comes back in the person's order.
    assert [g["name"] for g in web.get("/api/groups").json()] == ["Health", "Work"]

    renamed = web.patch(f"/api/groups/{health['id']}", json={"name": "Body"})
    assert renamed.status_code == 200 and renamed.json()["name"] == "Body"
    # Changing only the capitals of its own name is fine.
    assert web.patch(f"/api/groups/{work['id']}", json={"name": "WORK"}).status_code == 200

    assert web.post("/api/groups/reorder", json={"ids": [work["id"]]}).status_code == 204
    assert [(g["name"], g["position"]) for g in web.get("/api/groups").json()] == [("WORK", 0), ("Body", 1)]


def test_name_rules(web):
    group(web, "Health")
    taken = web.post("/api/groups", json={"name": "health"})
    assert taken.status_code == 409
    assert taken.json()["detail"] == "You already have a group called Health."
    for reserved in ("Completed", " completed ", "COMPLETED"):
        refused = web.post("/api/groups", json={"name": reserved})
        assert refused.status_code == 422, reserved
        assert "Completed" in refused.json()["detail"]
    assert web.post("/api/groups", json={"name": "x" * 41}).status_code == 422
    assert web.post("/api/groups", json={"name": "x" * 40}).status_code == 201
    assert web.post("/api/groups", json={"name": "   "}).status_code == 422
    other = group(web, "Mind")
    assert web.patch(f"/api/groups/{other['id']}", json={"name": "HEALTH"}).status_code == 409
    assert web.patch(f"/api/groups/{other['id']}", json={"name": "Completed"}).status_code == 422
    # A keyboard writes an accent as one character with its letter or as its own.
    group(web, "Caf\u00e9")
    assert web.post("/api/groups", json={"name": "cafe\u0301"}).status_code == 409
    assert web.patch(f"/api/groups/{other['id']}", json={"name": "CAFE\u0301"}).status_code == 409
    # A deleted group's name is free again.
    health = next(g for g in web.get("/api/groups").json() if g["name"] == "Health")
    assert web.delete(f"/api/groups/{health['id']}").status_code == 204
    assert web.post("/api/groups", json={"name": "Health"}).status_code == 201


def test_a_new_group_takes_the_chosen_habits(web):
    read, run, walk = habit(web, "Read"), habit(web, "Run"), habit(web, "Walk")
    health = group(web, "Health", habit_ids=[run["id"], walk["id"], walk["id"]])
    assert groups_of(web) == {"Read": None, "Run": health["id"], "Walk": health["id"]}
    # An unknown habit stops the whole request: nothing is made or moved.
    refused = web.post("/api/groups", json={"name": "Mind", "habit_ids": [read["id"], str(uuid.uuid4())]})
    assert refused.status_code == 404
    assert [g["name"] for g in web.get("/api/groups").json()] == ["Health"]
    assert groups_of(web)["Read"] is None


def test_moving_habits_between_groups(web):
    read, run = habit(web, "Read"), habit(web, "Run")
    archived = habit(web, "Old")
    assert web.patch(f"/api/habits/{archived['id']}", json={"archived_on": MON}).status_code == 200
    health, mind = group(web, "Health"), group(web, "Mind")

    body = {"habit_ids": [read["id"], run["id"], archived["id"]], "group_id": health["id"]}
    assert web.post("/api/groups/move", json=body).status_code == 204
    assert groups_of(web) == {"Read": health["id"], "Run": health["id"], "Old": health["id"]}
    # Selected habits may come from different groups.
    assert web.post("/api/groups/move", json={"habit_ids": [read["id"]], "group_id": mind["id"]}).status_code == 204
    assert web.post("/api/groups/move", json={"habit_ids": [run["id"]], "group_id": None}).status_code == 204
    assert groups_of(web) == {"Read": mind["id"], "Run": None, "Old": health["id"]}

    # Moving a habit to where it already is changes nothing (no new revision).
    rev = user_rev()[0]
    assert web.post("/api/groups/move", json={"habit_ids": [read["id"]], "group_id": mind["id"]}).status_code == 204
    assert user_rev()[0] == rev

    # Unknown group or habit: 404, and nothing moves.
    unknown = {"habit_ids": [read["id"]], "group_id": str(uuid.uuid4())}
    assert web.post("/api/groups/move", json=unknown).status_code == 404
    mixed = {"habit_ids": [read["id"], str(uuid.uuid4())], "group_id": None}
    assert web.post("/api/groups/move", json=mixed).status_code == 404
    assert groups_of(web)["Read"] == mind["id"]
    assert web.post("/api/groups/move", json={"habit_ids": [], "group_id": None}).status_code == 422
    assert web.post("/api/groups/move", json={"habit_ids": [read["id"]]}).status_code == 422


def test_deleting_a_group_keeps_its_habits_without_a_group(web, phone):
    read, old = habit(web, "Read"), habit(web, "Old")
    health = group(web, "Health", habit_ids=[read["id"], old["id"]])
    assert web.patch(f"/api/habits/{old['id']}", json={"archived_on": MON}).status_code == 200
    cursor = sync(phone)["cursor"]

    assert web.delete(f"/api/groups/{health['id']}").status_code == 204
    assert web.get("/api/groups").json() == []
    assert groups_of(web) == {"Read": None, "Old": None}
    # Deleting again, or a group that never existed: not found.
    assert web.delete(f"/api/groups/{health['id']}").status_code == 404
    assert web.patch(f"/api/groups/{health['id']}", json={"name": "Back"}).status_code == 404

    # The phone hears of the blank deletion and of both habits leaving it.
    changes = sync(phone, cursor)["changes"]
    assert [(g["id"], g["name"], g["deleted"]) for g in changes["groups"]] == [(health["id"], "", True)]
    assert {h["name"]: h["group_id"] for h in changes["habits"]} == {"Read": None, "Old": None}
    [stored] = rows("SELECT name, position, deleted FROM groups")
    assert stored == {"name": "", "position": 0, "deleted": True}
    revs = all_revs()
    assert len(revs) == len(set(revs)) and user_rev()[0] == max(revs)


def test_a_habit_is_created_and_edited_with_its_group(web):
    health = group(web, "Health")
    read = habit(web, "Read", group_id=health["id"])
    assert read["group_id"] == health["id"]
    # Fields left out keep the habit's group.
    assert web.patch(f"/api/habits/{read['id']}", json={"name": "Read more"}).json()["group_id"] == health["id"]
    assert web.patch(f"/api/habits/{read['id']}", json={"group_id": None}).json()["group_id"] is None
    assert web.patch(f"/api/habits/{read['id']}", json={"group_id": health["id"]}).json()["group_id"] == health["id"]
    # A group that doesn't exist is "not found".
    ghost = str(uuid.uuid4())
    assert web.patch(f"/api/habits/{read['id']}", json={"group_id": ghost}).status_code == 404
    assert web.post("/api/habits", json={"name": "X", "kind": "check", "start_date": MON, "group_id": ghost}).status_code == 404
    # The day view carries it too.
    [item] = web.get(f"/api/days/{MON}").json()["items"]
    assert item["habit"]["group_id"] == health["id"]


def test_another_accounts_group_is_not_found(web):
    b = client_for(add_account("b@example.com", "correct horse battery", "B"), browser=True)
    theirs = group(b, "Theirs")
    read = habit(web, "Read")
    assert web.post("/api/groups/move", json={"habit_ids": [read["id"]], "group_id": theirs["id"]}).status_code == 404
    assert web.patch(f"/api/habits/{read['id']}", json={"group_id": theirs["id"]}).status_code == 404
    assert web.post("/api/groups", json={"id": theirs["id"], "name": "Mine"}).status_code == 404
    # Names are only compared within an account.
    assert web.post("/api/groups", json={"name": "Theirs"}).status_code == 201


def test_the_group_limit_holds_on_sync_and_the_web(web, phone, monkeypatch):
    from app.config import get_settings

    monkeypatch.setattr(get_settings(), "max_groups", 2)
    reply = sync(phone, groups=[group_row(f"G{i}") for i in range(3)])
    assert [(r["table"], r["index"], r["reason"], r["message"]) for r in reply["rejected"]] == [
        ("groups", 2, "quota", "You can have up to 2 groups. Delete a group to add a new one.")
    ]
    refused = web.post("/api/groups", json={"name": "One more"})
    assert refused.status_code == 422
    assert refused.json()["detail"] == "You can have up to 2 groups. Delete a group to add a new one."


# ---------------------------------------------------------------- sync


def test_groups_travel_both_ways(phone, web):
    health = group_row("Health")
    read = habit_row("Read", group_id=health["id"])
    result = sync(phone, groups=[health], habits=[read])
    assert result["rejected"] == []
    assert groups_of(web) == {"Read": health["id"]}
    assert [g["name"] for g in web.get("/api/groups").json()] == ["Health"]

    mind = group(web, "Mind")
    web.post("/api/groups/move", json={"habit_ids": [read["id"]], "group_id": mind["id"]})
    changes = sync(phone, result["cursor"])["changes"]
    assert [g["name"] for g in changes["groups"]] == ["Mind"]
    assert [(h["id"], h["group_id"]) for h in changes["habits"]] == [(read["id"], mind["id"])]


def test_an_older_app_never_erases_a_habits_group(phone, web):
    """Apps before 4.1.0 don't know groups: what they leave out keeps its value (G9)."""
    health = group(web, "Health")
    read = habit(web, "Read", group_id=health["id"])
    cursor = sync(phone)["cursor"]
    older = {k: v for k, v in sync(phone, 0)["changes"]["habits"][0].items() if k != "group_id"}
    result = sync(phone, cursor, habits=[{**older, "name": "Read daily", "updated_at": now_ms()}])
    assert result["rejected"] == []
    assert groups_of(web) == {"Read daily": health["id"]}
    assert read["id"] == older["id"]


def test_two_offline_phones_may_both_make_the_same_name(phone, web):
    """Sync keeps both groups: nothing a phone made offline is lost (G27)."""
    first, second = group_row("Health"), group_row("health")
    assert sync(phone, groups=[first, second])["rejected"] == []
    assert sorted(g["name"] for g in web.get("/api/groups").json()) == ["Health", "health"]
    # Up to 60 characters arrive by sync (a phone counts an emoji as one).
    assert sync(phone, groups=[group_row("x" * 60)])["rejected"] == []
    [too_long] = sync(phone, groups=[group_row("x" * 61)])["rejected"]
    assert too_long["reason"] == "invalid"


def test_a_habit_in_a_missing_or_foreign_group_reads_as_ungrouped(phone, web):
    b = client_for(add_account("b@example.com", "correct horse battery", "B"), browser=True)
    theirs = group(b, "Theirs")
    ghost = habit_row("Ghost", group_id=str(uuid.uuid4()))
    foreign = habit_row("Foreign", group_id=theirs["id"])
    result = sync(phone, habits=[ghost, foreign])
    assert result["rejected"] == []
    assert groups_of(web) == {"Ghost": None, "Foreign": None}
    # Stored without one, not only shown without one.
    assert rows("SELECT group_id FROM habits") == [{"group_id": None}, {"group_id": None}]


def test_deleting_a_group_from_a_phone_ungroups_its_habits(phone, web):
    health = group_row("Health")
    read = habit_row("Read", group_id=health["id"])
    cursor = sync(phone, groups=[health], habits=[read])["cursor"]
    result = sync(phone, cursor, groups=[{**health, "deleted": True, "updated_at": now_ms()}])
    assert result["rejected"] == []
    [back] = result["changes"]["groups"]
    assert back["deleted"] and back["name"] == ""
    assert [(h["id"], h["group_id"]) for h in result["changes"]["habits"]] == [(read["id"], None)]
    assert groups_of(web) == {"Read": None}


def test_a_phone_that_missed_the_deletion_cannot_put_a_habit_back_in_it(phone, web):
    health = group(web, "Health")
    read = habit(web, "Read")
    cursor = sync(phone)["cursor"]
    web.delete(f"/api/groups/{health['id']}")
    server_read = next(h for h in sync(phone, 0)["changes"]["habits"] if h["id"] == read["id"])
    moved = {**server_read, "group_id": health["id"], "updated_at": now_ms() + 1000}
    assert sync(phone, cursor, habits=[moved])["rejected"] == []
    assert groups_of(web) == {"Read": None}


def test_a_deleted_habit_forgets_its_group(phone, web):
    health = group(web, "Health")
    read = habit(web, "Read", group_id=health["id"])
    assert web.delete(f"/api/habits/{read['id']}").status_code == 204
    assert rows("SELECT group_id, deleted FROM habits") == [{"group_id": None, "deleted": True}]


# ---------------------------------------------------------------- housekeeping


def test_old_group_markers_are_removed_and_stray_text_is_blanked(web):
    health, mind = group(web, "Health"), group(web, "Mind")
    web.delete(f"/api/groups/{health['id']}")
    age_deletions(91)
    assert housekeeping.run()["deletion_markers"]["groups"] == 1
    assert [r["id"] for r in rows("SELECT id::text FROM groups")] == [mind["id"]]

    # A marker that somehow kept its text (or a habit its group) is blanked.
    read = habit(web, "Read", group_id=mind["id"])
    with OwnerSession() as db:
        db.execute(text("UPDATE groups SET deleted = true, rev = 1000"))
        db.execute(text("UPDATE habits SET deleted = true, rev = 1001"))
        db.execute(text("UPDATE users SET rev = 1001"))
        db.commit()
    assert housekeeping.run()["blanked"] == 2
    assert rows("SELECT name, position FROM groups") == [{"name": "", "position": 0}]
    assert rows("SELECT group_id FROM habits WHERE id = :i", i=read["id"]) == [{"group_id": None}]


# ---------------------------------------------------------------- exports, imports and AI


def test_exports_carry_the_groups(web):
    health = group(web, "Health")
    read = habit(web, "Read", group_id=health["id"])
    habit(web, "Run")
    for name, value in (("Read", 100), ("Run", 100)):
        hid = next(h["id"] for h in web.get("/api/habits").json() if h["name"] == name)
        assert web.put(f"/api/entries/{hid}/{MON}", json={"value": value}).status_code == 200

    data = web.get("/api/export").json()
    assert [(g["id"], g["name"]) for g in data["groups"]] == [(health["id"], "Health")]
    assert {h["name"]: h["group_id"] for h in data["habits"]} == {"Read": health["id"], "Run": None}

    reply = web.get("/api/export/entries.csv")
    table = list(csv.reader(io.StringIO(reply.text.lstrip("\ufeff"))))
    assert table[0][-1] == "group"
    assert {row[1]: row[-1] for row in table[1:]} == {"Read": "Health", "Run": ""}
    assert read["group_id"] == health["id"]


def bring(web, mode="merge", **file) -> dict:
    """Import a file; what was brought in, by kind."""
    reply = web.post("/api/import", json={"mode": mode, **file})
    assert reply.status_code == 200, reply.text
    return reply.json()["imported"]


def filed(web) -> tuple[list[str], dict[str, str | None]]:
    """The groups' names in their order, and each habit's group (archived habits too)."""
    names = {g["id"]: g["name"] for g in web.get("/api/groups").json()}
    return list(names.values()), {
        h["name"]: names.get(h["group_id"]) for h in web.get("/api/export").json()["habits"]
    }


def test_a_backup_brings_its_groups_back(web):
    """There and back: every group in its place, empty ones too, and every habit
    in its group, archived ones too (G6, G14, G15)."""
    health, work = group(web, "Health"), group(web, "Work")
    group(web, "Empty")
    assert web.post("/api/groups/reorder", json={"ids": [work["id"], health["id"]]}).status_code == 204
    habit(web, "Read", group_id=health["id"])
    old = habit(web, "Old", group_id=health["id"])
    assert web.patch(f"/api/habits/{old['id']}", json={"archived_on": "2026-03-05"}).status_code == 200
    habit(web, "Report", group_id=work["id"])
    habit(web, "Run")
    was = filed(web)
    assert was == (["Work", "Health", "Empty"], {"Read": "Health", "Old": "Health", "Report": "Work", "Run": None})

    backup = web.get("/api/export").json()
    other = client_for(add_account("b@example.com", "correct horse battery", "B"), browser=True)
    for client, mode in ((web, "replace"), (web, "replace"), (other, "merge")):
        assert bring(client, **(backup | {"mode": mode}))["groups"] == 3
        assert filed(client) == was


def test_a_merged_group_whose_name_the_account_has_becomes_that_one(web):
    """As when a guest's data moves into an account (G27): none is doubled, and
    two of the file with one name both stay."""
    health, cafe = group(web, "Health"), group(web, "Caf\u00e9")
    habit(web, "Kept", group_id=health["id"])
    names = {"a": " HEALTH ", "b": "cafe\u0301", "c": "Mind", "d": "mind"}
    brought = bring(
        web,
        groups=[{"id": key, "name": name, "position": 7} for key, name in names.items()],
        habits=[habit_row(f"in {key}", group_id=key) for key in [*names, "none of the file"]],
    )
    assert brought["groups"] == 4
    assert [(g["name"], g["position"]) for g in web.get("/api/groups").json()] == [
        ("Health", 0), ("Caf\u00e9", 1), ("Mind", 7), ("mind", 7),
    ]
    found = groups_of(web)
    assert found["in a"] == found["Kept"] == health["id"] and found["in b"] == cafe["id"]
    assert found["in c"] != found["in d"] and None not in (found["in c"], found["in d"])
    assert found["in none of the file"] is None


def test_a_file_that_knows_no_groups_brings_habits_without_one(web):
    """Loop, a CSV file without groups, and every app before this could be done."""
    health = group(web, "Health")
    kept = habit(web, "Kept", group_id=health["id"])
    assert bring(web, habits=[habit_row("New", group_id=health["id"])])["groups"] == 0
    assert groups_of(web) == {"Kept": kept["group_id"], "New": None}
    bring(web, "replace", habits=[habit_row("New", group_id=health["id"])])
    assert web.get("/api/groups").json() == [] and groups_of(web) == {"New": None}


def test_the_group_limit_holds_for_an_import(web, monkeypatch):
    from app.config import get_settings

    monkeypatch.setattr(get_settings(), "max_groups", 2)
    group(web, "Health")

    def called(*names):
        return [{"id": name, "name": name} for name in names]

    refused = web.post("/api/import", json={"groups": called("Health", "Mind", "Work")})
    assert refused.status_code == 422
    assert refused.json()["detail"].startswith("Import exceeds the maximum of 2 groups.")
    assert [g["name"] for g in web.get("/api/groups").json()] == ["Health"]
    # One the account has already takes no room, and Replace all makes room first.
    bring(web, groups=called("health", "Mind"))
    assert sorted(g["name"] for g in web.get("/api/groups").json()) == ["Health", "Mind"]
    bring(web, "replace", groups=called("A", "B"))
    assert [g["name"] for g in web.get("/api/groups").json()] == ["A", "B"]


def test_a_file_with_a_broken_group_changes_nothing(web):
    for broken in ({"id": "a"}, {"name": " "}, {"name": 5}, {"name": "x" * 61}, {"name": "Mind", "position": -1}):
        refused = web.post("/api/import", json={"groups": [{"name": "Fine"}, broken]})
        assert refused.status_code == 422, broken
        assert web.get("/api/groups").json() == []
    # A name from before names had to stand on one line is put on one.
    bring(web, groups=[{"name": "Morning\nand evening"}])
    assert [g["name"] for g in web.get("/api/groups").json()] == ["Morning and evening"]


def test_ai_connections_see_each_habits_group(anon, web):
    token, _ = _create_pat(web, "GroupBot", {})
    health = group(web, "Health")
    habit(web, "Read", group_id=health["id"])
    habit(web, "Run")

    listed = _rpc(anon, token, "tools/call", {"name": "list_habits", "arguments": {}}).json()["result"]
    assert listed["isError"] is False
    assert {h["name"]: (h["group_id"], h["group_name"]) for h in listed["structuredContent"]["habits"]} == {
        "Read": (health["id"], "Health"),
        "Run": (None, None),
    }
    today = _rpc(anon, token, "tools/call", {"name": "get_today", "arguments": {"day": MON}}).json()["result"]
    assert {h["name"]: h["group_name"] for h in today["structuredContent"]["habits"]} == {
        "Read": "Health",
        "Run": None,
    }


# ---------------------------------------------------------------- migration 0024


def test_migration_0024_adds_groups_and_downgrades():
    with devdb.temporary_database("mig0024") as target:
        env = {**os.environ, **target.env}
        url = target.owner_url.replace("postgresql+psycopg://", "postgresql://")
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

        alembic("upgrade", "0023")
        hid = str(uuid.uuid4())
        with psycopg.connect(url) as conn:
            conn.execute(
                "INSERT INTO users (email, password_hash, display_name, created_at, rev) VALUES"
                " ('u1@example.com', 'x', 'U1', 0, 1)"
            )
            conn.execute(
                "INSERT INTO habits (id, user_id, name, description, kind, weight, schedule, color, position,"
                " start_date, updated_at, rev, deleted) VALUES (%s, 1, 'Read', '', 'check', 2,"
                " '[{\"start\": \"2026-03-02\", \"weekdays\": 127}]', 'blue', 0, '2026-03-02', 1, 1, false)",
                (hid,),
            )

        alembic("upgrade", "head")
        with psycopg.connect(url) as conn:
            assert conn.execute("SELECT group_id FROM habits").fetchall() == [(None,)]
            assert conn.execute("SELECT relrowsecurity, relforcerowsecurity FROM pg_class WHERE relname = 'groups'").fetchone() == (True, True)

        alembic("downgrade", "0023")
        with psycopg.connect(url) as conn:
            assert conn.execute("SELECT to_regclass('groups')").fetchone() == (None,)
            assert conn.execute("SELECT id::text FROM habits").fetchall() == [(hid,)]
        alembic("upgrade", "head")
