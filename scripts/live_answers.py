"""Record what the real server answers, for the Kotlin app's ShapesTest.

Used by `test_live_sync.py --kotlin --record`, against its throwaway server.
Writes one file per request. IDs and times stay as they came; the secrets of
the throwaway sign-in and access key are replaced, so none is ever committed.
"""

import json
import time
import urllib.error
import urllib.request
from pathlib import Path

HABIT = "a1000000-0000-4000-8000-000000000001"
ROUTINE = "a2000000-0000-4000-8000-000000000001"
GROUP = "a3000000-0000-4000-8000-000000000001"
JOURNAL = "a4000000-0000-4000-8000-000000000001"
SECRETS = {"token": "recorded-token", "secret": "recorded-secret"}


def ask(url: str, method: str, path: str, token: str | None = None, body: dict | None = None) -> dict | list | None:
    headers = {"Accept": "application/json", "X-Habits-Client": "android/5.0.0"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode()
    request = urllib.request.Request(f"{url}/api{path}", data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(request, timeout=20) as answer:
            text = answer.read()
    except urllib.error.HTTPError as refusal:
        text = refusal.read()
    return json.loads(text) if text else None


def without_secrets(value):
    if isinstance(value, dict):
        return {
            key: SECRETS[key] if key in SECRETS and isinstance(item, str) else without_secrets(item)
            for key, item in value.items()
        }
    if isinstance(value, list):
        return [without_secrets(item) for item in value]
    return value


def sample_changes(now: int, today: str) -> dict:
    """One row of every table with every field set, one habit with none, and one row the server refuses."""
    stamp = {"updated_at": now, "deleted": False}
    segment = {"start": today, "weekdays": 127}
    return {
        "categories": [
            {"id": ROUTINE, "name": "Morning", "color": "green", "position": 1, "start_time": "07:00",
             "end_time": "08:30", "icon": "", "weekdays": 31, "sound": "soft_bell", "vibration": "heartbeat", **stamp}
        ],
        "groups": [{"id": GROUP, "name": "Health", "position": 2, **stamp}],
        "habits": [
            {"id": HABIT, "category_id": ROUTINE, "category_ids": [ROUTINE], "group_id": GROUP, "name": "Read",
             "description": "Ten pages", "kind": "percent", "weight": 3, "schedule": [segment],
             "reminder_time": "21:15", "color": "teal", "icon": "", "tile_size": "wide", "position": 4,
             "start_date": today, "archived_on": None, **stamp},
            {"id": HABIT[:-1] + "2", "name": "Walk", "kind": "check", "schedule": [segment], "start_date": today,
             **stamp},
        ],
        "entries": [
            {"habit_id": HABIT, "day": today, "value": 40, "note": "Good \u2615", **stamp},
            {"habit_id": HABIT[:-1] + "9", "day": today, "value": 100, "note": "", **stamp},
        ],
        "day_notes": [{"day": today, "note": "Rain", **stamp}],
        "journals": [
            {"id": JOURNAL, "name": "Ideas", "color": "blue", "is_main": False, "position": 1, **stamp}
        ],
        "journal_prompts": [{"id": JOURNAL[:-1] + "5", "text": "What went well?", "position": 0, **stamp}],
        "journal_entries": [
            {"id": JOURNAL[:-1] + "6", "journal_id": JOURNAL, "day": today, "entry_at": now, "title": "A day",
             "body": "**Long** walk", "mood": "good", "tags": ["walk"], "habit_id": HABIT, "category_id": None,
             "prompt_text": "What went well?", "source_label": "", **stamp}
        ],
    }


def record(url: str, email: str, password: str, folder: Path) -> None:
    folder.mkdir(parents=True, exist_ok=True)

    def keep(name: str, answer):
        text = json.dumps(without_secrets(answer), indent=2, ensure_ascii=False)
        (folder / f"{name}.json").write_text(text + "\n", encoding="utf-8", newline="\n")
        return answer

    now, today = int(time.time() * 1000), time.strftime("%Y-%m-%d")
    login = {"email": email, "password": password, "device_name": "Android phone", "platform": "android",
             "device_id": "recorded_phone"}
    keep("features", ask(url, "GET", "/auth/features"))
    keep("log-in-wrong-password", ask(url, "POST", "/auth/login", body={**login, "password": "not-this-one"}))
    keep("sign-up-mistake", ask(url, "POST", "/auth/signup", body={"email": "nobody", "password": "short"}))
    token = keep("log-in", ask(url, "POST", "/auth/login", body=login))["token"]
    keep("forgot", ask(url, "POST", "/auth/password/forgot", body={"email": email}))
    keep("signed-out", ask(url, "GET", "/auth/me", "not-a-session"))
    keep("me", ask(url, "GET", "/auth/me", token))
    keep("rename", ask(url, "PATCH", "/auth/me", token, {"display_name": "Robin"}))
    keep("devices", ask(url, "GET", "/auth/sessions", token))
    keep("activity", ask(url, "GET", "/auth/activity?offset=0&limit=20", token))

    asks = {"can_log_habits": True, "can_write_habits": False, "can_read_journal": True, "can_write_journal": False,
            "can_archive_habits": False}
    key = keep("new-key", ask(url, "POST", "/mcp/keys", token, {"name": "Desk", "permissions": asks}))
    path = f"/mcp/connections/{key['connection']['id']}"
    keep("permission", ask(url, "PATCH", path, token, {"can_write_journal": True}))
    keep("connections", ask(url, "GET", "/mcp/connections", token))
    ask(url, "DELETE", path, token)

    first = keep("sync-first", ask(url, "POST", "/sync", token, {"cursor": 0, "changes": {}, "today": today}))
    changes = sample_changes(now, today)
    keep("sync-upload", ask(url, "POST", "/sync", token,
                            {"cursor": first["cursor"], "changes": changes, "today": today}))
    keep("sync-all", ask(url, "POST", "/sync", token, {"cursor": 0, "changes": {}, "today": today}))
    for name, path in (
        ("habits", "/habits"), ("routines", "/categories"), ("groups", "/groups"), ("journals", "/journals"),
        ("prompts", "/journal/prompts"), ("journal-page", f"/journal?start={today}&end={today}&offset=0&limit=200"),
    ):
        keep(name, ask(url, "GET", path, token))
    # The tests that follow expect the account empty.
    deleted = {
        table: [{**{k: row[k] for k in ("id", "habit_id", "day") if k in row}, **rest(table, row),
                 "updated_at": now + 1, "deleted": True} for row in rows if row.get("habit_id") != HABIT[:-1] + "9"]
        for table, rows in changes.items()
    }
    ask(url, "POST", "/sync", token, {"cursor": 0, "changes": deleted, "today": today})
    ask(url, "PATCH", "/auth/me", token, {"display_name": ""})
    ask(url, "POST", "/auth/logout", token)


def rest(table: str, row: dict) -> dict:
    """An entry is named by its habit and day; every other row only by its ID (a day note by its day)."""
    return {} if table in ("entries", "day_notes") else {"id": row["id"]}
