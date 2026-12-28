"""Nothing secret reaches the logs or the error reports, and every line and
every error reply carries its request id (app/logs.py, app/observe.py,
app/errortracking.py).

The main test runs real flows with planted values (passwords, a display name,
notes, email addresses) and the secrets the server makes (session tokens,
cookies, emailed links), with every logger turned up, including SQLAlchemy's
statement log, and a crash whose database error repeats a whole row. It then
searches every line written, as production formats them (JSON), and every
error report that would have gone to Sentry, for each of those values. Any
hit fails the test.
"""

import io
import json
import logging
import re
import uuid
from datetime import date, timedelta

import pytest
import sentry_sdk
from fastapi.testclient import TestClient
from sentry_sdk.transport import Transport
from sqlalchemy import text

from app import errortracking, logs
from app.main import app
from app.security import SESSION_COOKIE
from app.services import store

from .conftest import CSRF, EMAIL, PHONE_APP, WEB_APP, client_for, imports_idle, sent, user_id

TODAY = date.today().isoformat()
SIGN_UP_EMAIL = "planted.person@example.org"
NEW_EMAIL = "planted.new.address@example.net"
PASSWORDS = ["Planted-Password-7731", "Second-Planted-Pass-4410", "Third-Planted-Pass-9203"]
NAME = "Plantedname Zyx"
NOTE = "planted note text qqzx 8842"
DAY_NOTE = "planted day note wwvy 5521"
SYNC_NOTE = "planted sync note kkpo 1203"
HABIT = "Planted habit name jjqe"
JOURNAL_BODY = "planted journal body zzzx 9912"
JOURNAL_PROMPT = "planted journal prompt mmnp 4418"


class Captured(Transport):
    """Keeps what Sentry would send instead of sending it."""

    events: list[dict] = []

    def capture_envelope(self, envelope) -> None:
        for item in envelope.items:
            if item.type in ("event", "transaction"):
                Captured.events.append(json.loads(item.get_bytes()))


@pytest.fixture
def captured():
    """Every line logged during the test, in production's JSON format, with
    every logger turned up to where it says the most short of row dumps."""
    stream = io.StringIO()
    handler = logging.StreamHandler(stream)
    handler.setFormatter(logs.JsonFormatter())
    root = logging.getLogger()
    root.addHandler(handler)
    levels = {}
    for name in ("", "habits", "watchdog", "uvicorn", "uvicorn.error", "sqlalchemy.engine", "sentry_sdk", "httpx"):
        logger = logging.getLogger(name)
        levels[name] = logger.level
        # SQLAlchemy at INFO logs every statement (its values hidden, app/db.py).
        logger.setLevel(logging.INFO if name == "sqlalchemy.engine" else logging.DEBUG)
    Captured.events = []
    errortracking.init("api", dsn="https://public@sentry.invalid/1", transport=Captured)
    try:
        yield stream
    finally:
        sentry_sdk.get_client().close()
        errortracking._enabled = False
        root.removeHandler(handler)
        for name, level in levels.items():
            logging.getLogger(name).setLevel(level)


def _link_token(to: str, subject_word: str) -> str:
    found = [mail for mail in sent(to) if subject_word.lower() in mail.subject.lower()]
    assert found, [mail.subject for mail in sent(to)]
    return found[-1].token()


def _imported(client, body: str) -> str:
    """How an import in the background ends."""
    key = str(uuid.uuid4())
    headers = {"X-Import-Id": key, "content-type": "application/json"}
    assert client.post("/api/import", content=body, headers=headers).status_code == 202
    imports_idle()
    assert client.get("/api/imports/current").json()["id"] == key
    after = client.post(f"/api/imports/{key}/cancel").json()
    if after["state"] == "failed":
        assert after["message"].endswith("Nothing changed.")
    return after["state"]


def _flows(monkeypatch) -> list[str]:
    """Run every flow that handles a secret; return the secrets it made."""
    made: list[str] = []
    anon = TestClient(app, headers={**CSRF, **WEB_APP})
    # Sign up, confirm, sign in on the web and on a phone.
    assert anon.post(
        "/api/auth/signup", json={"email": SIGN_UP_EMAIL, "password": PASSWORDS[0], "display_name": NAME}
    ).status_code == 202
    verify = _link_token(SIGN_UP_EMAIL, "confirm")
    made.append(verify)
    assert anon.post("/api/auth/verify", json={"token": verify}).status_code == 200
    web = TestClient(app, headers={**CSRF, **WEB_APP})
    reply = web.post("/api/auth/login", json={"email": SIGN_UP_EMAIL, "password": PASSWORDS[0]})
    assert reply.status_code == 200
    made.append(web.cookies[SESSION_COOKIE])
    made.append(web.cookies["habits_device"])
    phone = TestClient(app, headers=PHONE_APP)
    reply = phone.post(
        "/api/auth/login",
        json={"email": SIGN_UP_EMAIL, "password": PASSWORDS[0], "platform": "android", "device_name": "Pixel",
              "device_id": "planted-device-id-77"},
    )
    token = reply.json()["token"]
    made.append(token)
    phone.headers["Authorization"] = f"Bearer {token}"
    # A wrong password, and one that is refused as malformed (422 repeats it in the reply, not the log).
    assert anon.post("/api/auth/login", json={"email": SIGN_UP_EMAIL, "password": PASSWORDS[1]}).status_code == 401
    assert anon.post("/api/auth/login", json={"email": SIGN_UP_EMAIL, "password": PASSWORDS[1], "x": 1}).status_code in (
        200, 401, 422)
    assert anon.post("/api/auth/login", json={"email": "", "password": PASSWORDS[1]}).status_code == 422
    # Text people write: through the web routes and through sync.
    habit = web.post("/api/habits", json={"name": HABIT, "kind": "check", "start_date": TODAY}).json()
    assert web.put(f"/api/entries/{habit['id']}/{TODAY}", json={"value": 100, "note": NOTE}).status_code == 200
    assert web.put(f"/api/days/{TODAY}/note", json={"note": DAY_NOTE}).status_code == 200
    assert web.post("/api/journal/prompts", json={"text": JOURNAL_PROMPT}).status_code == 201
    assert (
        web.post(
            "/api/journal",
            json={"day": TODAY, "body": JOURNAL_BODY, "mood": "good", "prompt_text": JOURNAL_PROMPT},
        ).status_code
        == 201
    )
    assert web.get("/api/export/journal.csv").status_code == 200
    assert web.get("/api/stats/mood").status_code == 200
    reply = phone.post(
        "/api/sync",
        json={"cursor": 0, "changes": {"day_notes": [{"day": TODAY, "note": SYNC_NOTE, "updated_at": store.now_ms()}]}},
    )
    assert reply.status_code == 200
    # A note too long to keep: refused, and the refusal isn't logged with it.
    assert web.put(f"/api/days/{TODAY}/note", json={"note": NOTE * 2000}).status_code == 422
    # Imports: one that works, one refused with the habit's name in the reason,
    # one that is no file, and one that crashes with a text of the file in the error.
    many = [{"start": (date(2025, 1, 6) + timedelta(weeks=i)).isoformat(), "weekdays": 1 + i % 2} for i in range(61)]
    gym = {"id": "1", "name": HABIT, "kind": "check", "start_date": "2025-01-06"}
    entry = {"habit_id": "1", "day": "2025-01-06", "value": 100, "note": NOTE}
    for habit_days, end in ((many[:1], "done"), (many, "failed")):
        file = {"mode": "merge", "habits": [{**gym, "schedule": habit_days}], "entries": [entry],
                "journal_entries": [{"day": "2025-01-06", "entry_at": 1_736_121_600_000, "body": JOURNAL_BODY}]}
        assert _imported(web, json.dumps(file)) == end
        assert web.post("/api/import", json=file).status_code == (200 if end == "done" else 422)
    assert _imported(web, f'{{"habits": [{{"name": "{HABIT}"') == "failed"
    with monkeypatch.context() as broken:
        broken.setattr(store, "new_entry", lambda kind, fields: {}[fields["note"]])
        assert _imported(web, json.dumps({"habits": [{**gym, "schedule": many[:1]}], "entries": [entry]})) == "failed"
    # Change the password (an email with a "This wasn't me" link), then reset it.
    assert web.post(
        "/api/auth/password", json={"current_password": PASSWORDS[0], "new_password": PASSWORDS[1]}
    ).status_code == 204
    made.append(_link_token(SIGN_UP_EMAIL, "password was changed"))
    assert anon.post("/api/auth/password/forgot", json={"email": SIGN_UP_EMAIL}).status_code == 202
    [code_mail] = [mail for mail in sent(SIGN_UP_EMAIL) if mail.subject.endswith("is your Habits Pen code")]
    swapped = anon.post("/api/auth/password/code", json={"email": SIGN_UP_EMAIL, "code": code_mail.code()})
    assert swapped.status_code == 200
    reset = swapped.json()["token"]
    made.append(reset)
    assert anon.post("/api/auth/links/check", json={"token": reset}).status_code == 200
    assert anon.post("/api/auth/password/reset", json={"token": reset, "new_password": PASSWORDS[2]}).status_code == 204
    # Change the email address.
    web = TestClient(app, headers={**CSRF, **WEB_APP})
    assert web.post("/api/auth/login", json={"email": SIGN_UP_EMAIL, "password": PASSWORDS[2]}).status_code == 200
    made.append(web.cookies[SESSION_COOKIE])
    assert web.post("/api/auth/email", json={"new_email": NEW_EMAIL, "password": PASSWORDS[2]}).status_code == 202
    change = _link_token(NEW_EMAIL, "new email")
    made.append(change)
    assert anon.post("/api/auth/email/confirm", json={"token": change}).status_code == 200
    made.append(_link_token(SIGN_UP_EMAIL, "was changed"))
    # A link that doesn't work, and the activity list and exports.
    assert anon.post("/api/auth/not-me", json={"token": "x" * 43}).status_code == 410
    assert web.get("/api/auth/activity").status_code == 200
    assert web.get("/api/export").status_code == 200
    assert web.get("/api/export/entries.csv").status_code == 200
    # MCP key & OAuth 2.1 PKCE flow: secrets must never leak to logs or Sentry.
    key_out = web.post("/api/mcp/keys", json={"name": "Planted MCP Key"}).json()
    made.append(key_out["secret"])
    reg = anon.post(
        "/api/oauth/register",
        json={"client_name": "Planted App", "redirect_uris": ["https://app.example.com/cb"]},
    ).json()
    verifier = "planted-code-verifier-" + "x" * 30
    import base64
    import hashlib
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode("ascii")).digest()).rstrip(b"=").decode("ascii")
    auth_resp = web.post(
        "/api/oauth/authorize",
        json={
            "client_id": reg["client_id"],
            "redirect_uri": "https://app.example.com/cb",
            "code_challenge": challenge,
        },
    ).json()
    auth_code = auth_resp["redirect_to"].split("code=")[1].split("&")[0]
    made.extend([verifier, auth_code])
    tok_resp = anon.post(
        "/api/oauth/token",
        data={
            "grant_type": "authorization_code",
            "code": auth_code,
            "redirect_uri": "https://app.example.com/cb",
            "client_id": reg["client_id"],
            "code_verifier": verifier,
        },
    ).json()
    made.extend([tok_resp["access_token"], tok_resp["refresh_token"]])

    # A crash whose database error repeats the whole row, note included.
    def broken_save(db, user_id, fields, **_):
        db.execute(
            text(
                "INSERT INTO entries (habit_id, day, user_id, value, note, updated_at, rev, deleted)"
                " VALUES (:h, :d, :u, 500, :note, 1, 1, false)"
            ),
            {"h": fields["habit_id"], "d": fields["day"], "u": user_id, "note": NOTE},
        )

    monkeypatch.setattr(store, "apply_entry", broken_save)
    crash = web.put(f"/api/entries/{habit['id']}/{TODAY}", json={"value": 50, "note": NOTE})
    assert crash.status_code == 500
    # Every link secret in every email sent (new-device notices included).
    for mail in sent():
        made += re.findall(r"#([A-Za-z0-9_-]{20,})", mail.text)
    made.append(crash.json()["request_id"])  # not a secret: checked to be present below
    return made


def test_nothing_secret_reaches_the_logs_or_error_reports(captured, monkeypatch):
    made = _flows(monkeypatch)
    crash_id = made.pop()
    sentry_sdk.flush()
    output = captured.getvalue()
    reports = json.dumps(Captured.events)
    planted = [
        *PASSWORDS,
        NAME,
        NOTE,
        DAY_NOTE,
        SYNC_NOTE,
        HABIT,
        JOURNAL_BODY,
        JOURNAL_PROMPT,
        SIGN_UP_EMAIL,
        NEW_EMAIL,
        "planted-device-id-77",
    ]
    for secret in [*planted, *made]:
        assert secret not in output, f"{secret!r} reached the logs"
        assert secret not in reports, f"{secret!r} reached an error report"
    # It did log, and the crash is there: in the log with its stack, and as one report.
    lines = [json.loads(line) for line in output.splitlines()]
    assert any(line.get("message") == "request" for line in lines)
    crash = [line for line in lines if line.get("message", "").startswith("unhandled error")]
    assert crash and crash[0]["request_id"] == crash_id and "CheckViolation" in crash[0]["error"]
    # The constraint is named; the row and the statement's values are not.
    assert "ck_entries_value" in crash[0]["error"] and "parameters hidden" in crash[0]["error"]
    crash_reports = [event for event in Captured.events if event.get("exception")]
    assert len(crash_reports) == 1
    report = crash_reports[0]
    assert report["tags"]["request_id"] == crash_id and report["tags"]["part"] == "api"
    assert "user" not in report and set(report.get("request", {})) <= {"method", "url"}
    frames = report["exception"]["values"][-1]["stacktrace"]["frames"]
    assert all("vars" not in frame for frame in frames)


def test_every_line_of_a_request_has_its_id(captured, web):
    reply = web.get("/api/habits", headers={"X-Request-ID": "abc123def456abc123def456abc123de"})
    assert reply.headers["X-Request-ID"] == "abc123def456abc123def456abc123de"
    lines = [json.loads(line) for line in captured.getvalue().splitlines()]
    request = [line for line in lines if line.get("message") == "request" and line.get("path") == "/api/habits"]
    assert request and request[-1]["request_id"] == "abc123def456abc123def456abc123de"
    assert request[-1]["status"] == 200 and request[-1]["method"] == "GET" and "ms" in request[-1]
    # A request without one (not through nginx) gets one made here; nonsense is replaced.
    own = web.get("/api/habits")
    assert re.fullmatch(r"[0-9a-f]{32}", own.headers["X-Request-ID"])
    odd = web.get("/api/habits", headers={"X-Request-ID": "bad id " + "x" * 80})
    assert re.fullmatch(r"[0-9a-f]{32}", odd.headers["X-Request-ID"])


def test_every_error_reply_names_its_request(anon, web):
    """Error replies carry the id in the body as well as the header, without
    changing what the apps read (detail, code)."""
    rid = "0123456789abcdef0123456789abcdef"
    for reply, status in (
        (anon.get("/api/habits", headers={"X-Request-ID": rid}), 401),
        (web.delete(f"/api/habits/{uuid.uuid4()}", headers={"X-Request-ID": rid}), 404),
        (web.get("/api/no-such-route", headers={"X-Request-ID": rid}), 404),
        (web.post("/api/habits", json={"name": ""}, headers={"X-Request-ID": rid}), 422),
        (web.get("/api/habits", headers={"X-Request-ID": rid, "X-Habits-Client": "web/0.1.0"}), 426),
        (anon.post("/api/auth/verify", json={"token": "x" * 43}, headers={"X-Request-ID": rid}), 410),
    ):
        assert reply.status_code == status, reply.text
        body = reply.json()
        assert body["request_id"] == rid and reply.headers["X-Request-ID"] == rid, (status, body)
        assert "detail" in body
    # Successful replies carry the header only.
    ok = web.get("/api/habits", headers={"X-Request-ID": rid})
    assert ok.headers["X-Request-ID"] == rid and isinstance(ok.json(), list)


def test_no_reply_may_be_cached(anon, web, monkeypatch):
    """Every reply, a crash's too, says Cache-Control: no-store, so no browser,
    shared computer or proxy keeps a copy of an account's data (prompt 10)."""
    replies = [web.get("/api/habits"), web.get("/api/auth/me"), web.get("/api/export"),
               web.get("/api/export/entries.csv"), anon.get("/api/habits"), anon.get("/api/health"),
               web.get("/api/no-such-route")]
    assert [r.headers.get("cache-control") for r in replies] == ["no-store"] * len(replies)

    def broken(*_args, **_kwargs):
        raise RuntimeError("something unexpected")

    monkeypatch.setattr(store, "apply_entry", broken)
    habit = web.post("/api/habits", json={"name": "Crash", "kind": "check", "start_date": TODAY}).json()
    crash = web.put(f"/api/entries/{habit['id']}/{TODAY}", json={"value": 100})
    assert crash.status_code == 500 and crash.headers.get("cache-control") == "no-store"


def test_a_crash_is_a_json_reply_with_a_reference(web, monkeypatch):
    def broken(*_args, **_kwargs):
        raise RuntimeError("something unexpected")

    monkeypatch.setattr(store, "apply_entry", broken)
    habit = web.post("/api/habits", json={"name": "Crash", "kind": "check", "start_date": TODAY}).json()
    reply = web.put(f"/api/entries/{habit['id']}/{TODAY}", json={"value": 100})
    assert reply.status_code == 500 and reply.headers["content-type"] == "application/json"
    body = reply.json()
    assert body["detail"] == f"Something went wrong on the server. Reference: {body['request_id'][:8]}."
    assert reply.headers["X-Request-ID"] == body["request_id"]


@pytest.mark.parametrize(
    ("line", "hidden"),
    [
        ('DETAIL:  Failing row contains (1, 2026-01-01, my secret note, 4).', "my secret note"),
        ('Key (email)=(someone@example.com) already exists.', "someone@example.com"),
        ("[SQL: INSERT ...] [parameters: {'note': 'my note'}]", "my note"),
        ("Authorization: Bearer abcDEF123", "abcDEF123"),
        ('{"password": "hunter2hunter2"}', "hunter2hunter2"),
        ("password=hunter2hunter2&x=1", "hunter2hunter2"),
        ("https://habits.test/reset-password#AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-abcd", "AbCdEfGhIjKlMnOpQrSt"),
        ("token AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-abcdef", "AbCdEfGhIjKlMnOpQrSt"),
        ("habits_session=AbCdEfGhIjKl; Path=/", "AbCdEfGhIjKl"),
        ("hp_pat_AbCdEfGhIjKlMnOpQrSt1234", "hp_pat_AbCdEfGhIjKlMnOpQrSt1234"),
        ("hp_mcp_AbCdEfGhIjKlMnOpQrSt1234", "hp_mcp_AbCdEfGhIjKlMnOpQrSt1234"),
        ("hp_mrf_AbCdEfGhIjKlMnOpQrSt1234", "hp_mrf_AbCdEfGhIjKlMnOpQrSt1234"),
        ("hp_oc_AbCdEfGhIjKlMnOpQrSt1234", "hp_oc_AbCdEfGhIjKlMnOpQrSt1234"),
        ("code_verifier=SecretVerifierValue1234567890&grant_type=authorization_code", "SecretVerifierValue1234567890"),
        # A token in a URL path; a JWT; a private key; a long base64 setting.
        ("GET https://example.com/x/tokens/short-planted:check", "short-planted"),
        ("eyJhbGciOiJSUzI1NiJ9.eyJpc3MiOiJhIn0.c2lnbmF0dXJl", "eyJpc3MiOiJhIn0"),
        ('{"private_key": "-----BEGIN PRIVATE KEY-----\nMIIEvQIBADAN\n-----END PRIVATE KEY-----\n"}', "MIIEvQIBADAN"),
        ("HABITS_SERVICE_ACCOUNT_JSON=" + "eyJ0eXBlIjoic2VydmljZV9hY2NvdW50In0+/" * 3, "c2VydmljZV9hY2NvdW50"),
    ],
)
def test_scrub_hides_what_looks_secret(line, hidden):
    assert hidden not in logs.scrub(line)
