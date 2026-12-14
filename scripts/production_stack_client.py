"""A tiny API client for scripts/test_production_stack.py (standard library only).

It runs inside the API image on the simulated server, against the API on
127.0.0.1:18000, so it works the same against the old (SQLite) and the new
(PostgreSQL) version:

    python - seed                  sign in as a phone and a browser, fill two accounts
    python - summary TOKEN         what the account holds, as JSON
    python - add-habit TOKEN NAME  create a habit, print its id
    python - delete-habit TOKEN ID
    python - identity TOKEN        the database identity sync reports (new version only)
    python - seen-address API FAKE sign in at API claiming to be FAKE (X-Forwarded-For);
                                   print the address the server recorded for the device
"""

import json
import os
import sys
import urllib.error
import urllib.request
import uuid
from datetime import date, timedelta

API = os.environ.get("HABITS_TEST_API", "http://127.0.0.1:18000/api")
OWNER = ("owner@example.com", "owner password 1")
FRIEND = ("friend@example.com", "friend password 1")
# The phone app's version header (backend/app/versions.py). The old version ignores it.
PHONE_APP = "android/3.0.0+15"


def call(method: str, path: str, token: str | None = None, body=None, cookie: str | None = None, phone=False):
    headers = {"Content-Type": "application/json"}
    if token or phone:
        headers["X-Habits-Client"] = PHONE_APP
    if token:
        headers["Authorization"] = f"Bearer {token}"
    if cookie:
        headers["Cookie"] = cookie
        headers["X-Requested-With"] = "habits"
    data = json.dumps(body).encode() if body is not None else None
    request = urllib.request.Request(API + path, data=data, method=method, headers=headers)
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            raw = response.read()
            return response.status, (json.loads(raw) if raw else None), response.headers
    except urllib.error.HTTPError as error:
        return error.code, error.read().decode(), error.headers


def login(account, platform: str, device: str):
    status, body, headers = call(
        "POST", "/auth/login",
        body={"email": account[0], "password": account[1], "device_name": device, "platform": platform},
        phone=platform == "android",
    )
    assert status == 200, (status, body)
    cookie = (headers.get("Set-Cookie") or "").split(";")[0]
    return body.get("token"), cookie


def ok(result, *expected):
    status, body, _ = result
    assert status in (expected or (200, 201, 204)), (status, body)
    return body


def seed() -> None:
    today = date.today()
    phone, _ = login(OWNER, "android", "Pixel 7")
    _, web_cookie = login(OWNER, "web", "Chrome on Windows")
    # The browser makes the categories and some habits; the phone the rest.
    health = ok(call("POST", "/categories", cookie=web_cookie, body={"name": "Health", "color": "green"}))
    mind = ok(call("POST", "/categories", cookie=web_cookie, body={"name": "Mind", "color": "purple"}))
    ok(call("POST", "/categories", token=phone, body={"name": "Work", "color": "orange"}))
    start = (today - timedelta(days=120)).isoformat()
    specs = [
        ("Walk 8,000 steps", "check", health["id"], 127, "07:30", 3),
        ("Read 20 pages", "percent", mind["id"], 127, "21:00", 2),
        ("No sugar", "avoid", health["id"], 127, None, 3),
        ("Gym", "check", health["id"], 0b0010101, "18:00", 2),
        ("Meditate", "percent", mind["id"], 127, None, 1),
        ("Journal — ünïcode ✓", "check", None, 0b1111100, None, 2),
        ("Old habit", "check", None, 127, None, 2),
    ]
    habits = {}
    for i, (name, kind, category, weekdays, reminder, weight) in enumerate(specs):
        who = {"cookie": web_cookie} if i % 2 else {"token": phone}
        habits[name] = ok(call("POST", "/habits", **who, body={
            "name": name, "kind": kind, "category_id": category, "weekdays": weekdays,
            "reminder_time": reminder, "weight": weight, "start_date": start,
            "description": f"Why: {name.lower()}",
        }))
    # 90 days of history, uploaded by the phone's sync in one go.
    entries = []
    for back in range(1, 91):
        day = (today - timedelta(days=back)).isoformat()
        for n, (name, habit) in enumerate(habits.items()):
            if name == "Old habit" or (back + n) % 4 == 0:
                continue
            value = 100 if habit["kind"] != "percent" else (back * 7 + n * 13) % 101
            entries.append({
                "habit_id": habit["id"], "day": day, "value": value,
                "note": f"day -{back}" if back % 9 == 0 else "", "updated_at": 1_700_000_000_000 + back,
            })
    notes = [{"day": (today - timedelta(days=back)).isoformat(), "note": f"Note {back}",
              "updated_at": 1_700_000_000_000} for back in (2, 5, 30)]
    ok(call("POST", "/sync", token=phone, body={"cursor": 0, "changes": {"entries": entries, "day_notes": notes}}))
    # Edits after the fact: a changed schedule, an archive, a deletion.
    ok(call("PATCH", f"/habits/{habits['Gym']['id']}", cookie=web_cookie, body={
        "weekdays": 0b0011111, "effective_from": (today - timedelta(days=30)).isoformat()}))
    ok(call("PATCH", f"/habits/{habits['Meditate']['id']}", token=phone, body={
        "archived_on": (today - timedelta(days=10)).isoformat()}))
    ok(call("DELETE", f"/habits/{habits['Old habit']['id']}", token=phone))
    ok(call("PUT", f"/entries/{habits['No sugar']['id']}/{today.isoformat()}", token=phone,
            body={"value": 100, "note": "first day of the month"}))

    friend, _ = login(FRIEND, "android", "Friend's phone")
    friend_habit = ok(call("POST", "/habits", token=friend, body={
        "name": "Stretch", "kind": "check", "start_date": start}))
    ok(call("PUT", f"/entries/{friend_habit['id']}/{(today - timedelta(days=1)).isoformat()}", token=friend,
            body={"value": 100}))
    print(json.dumps({"phone_token": phone, "friend_token": friend}))


def summary(token: str) -> None:
    me = ok(call("GET", "/auth/me", token=token))
    habits = ok(call("GET", "/habits", token=token))
    pulled = ok(call("POST", "/sync", token=token, body={"cursor": 0, "changes": {}}))
    changes = pulled["changes"]
    print(json.dumps({
        "account": me["email"],
        "habits": sorted(h["name"] for h in habits),
        "cursor": pulled["cursor"],
        "rows": {kind: len(changes.get(kind, [])) for kind in ("categories", "habits", "entries", "day_notes")},
        # By id: a deletion keeps no name (backend/app/services/store.py, "Deleting").
        "deleted_habits": {h["id"]: h["name"] for h in changes.get("habits", []) if h["deleted"]},
    }, ensure_ascii=False))


def identity(token: str) -> None:
    pulled = ok(call("POST", "/sync", token=token, body={"cursor": 0, "changes": {}}))
    print(json.dumps(pulled["database"]))


def add_habit(token: str, name: str) -> None:
    habit = ok(call("POST", "/habits", token=token, body={
        "id": str(uuid.uuid4()), "name": name, "kind": "check", "start_date": date.today().isoformat()}))
    print(habit["id"])


def delete_habit(token: str, habit_id: str) -> None:
    ok(call("DELETE", f"/habits/{habit_id}", token=token))


def seen_address(api: str, fake: str) -> None:
    def send(method: str, path: str, token: str | None = None, body=None):
        headers = {"Content-Type": "application/json", "X-Forwarded-For": fake}
        if token:
            headers["Authorization"] = f"Bearer {token}"
        data = json.dumps(body).encode() if body is not None else None
        request = urllib.request.Request(api + path, data=data, method=method, headers=headers)
        with urllib.request.urlopen(request, timeout=30) as response:
            raw = response.read()
            return json.loads(raw) if raw else None

    # Use FRIEND (1 session from seed) and sign out afterwards so the Free
    # plan's 2-device limit never evicts OWNER's phone_token.
    token = send("POST", "/auth/login", body={"email": FRIEND[0], "password": FRIEND[1], "platform": "other"})["token"]
    try:
        print(next(s["ip"] for s in send("GET", "/auth/sessions", token=token) if s["current"]))
    finally:
        send("POST", "/auth/logout", token=token)


if __name__ == "__main__":
    command, *args = sys.argv[1:]
    commands = {"seed": seed, "summary": summary, "add-habit": add_habit, "delete-habit": delete_habit,
                "identity": identity, "seen-address": seen_address}
    commands[command](*args)
