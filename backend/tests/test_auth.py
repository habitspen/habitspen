from fastapi.testclient import TestClient

from .conftest import CSRF, EMAIL, PASSWORD, without_id


def test_requires_login(anon):
    assert anon.get("/api/habits").status_code == 401
    assert anon.get("/api/auth/me").status_code == 401


def test_web_login_uses_httponly_cookie_and_hides_token(anon):
    response = anon.post("/api/auth/login", json={"email": EMAIL, "password": PASSWORD})
    assert response.status_code == 200
    assert response.json()["token"] is None
    cookie = response.headers["set-cookie"].lower()
    assert "habits_session=" in cookie and "httponly" in cookie and "samesite=lax" in cookie
    assert anon.get("/api/auth/me").json()["email"] == EMAIL


def test_email_is_case_insensitive(anon):
    response = anon.post("/api/auth/login", json={"email": EMAIL.upper(), "password": PASSWORD})
    assert response.status_code == 200


def test_wrong_password_and_unknown_email_look_the_same(anon):
    wrong = anon.post("/api/auth/login", json={"email": EMAIL, "password": "nope"})
    unknown = anon.post("/api/auth/login", json={"email": "x@example.com", "password": "nope"})
    assert wrong.status_code == unknown.status_code == 401
    assert without_id(wrong.json()) == without_id(unknown.json())


def test_login_is_throttled_after_repeated_failures(anon):
    for _ in range(5):
        assert anon.post("/api/auth/login", json={"email": EMAIL, "password": "x"}).status_code == 401
    blocked = anon.post("/api/auth/login", json={"email": EMAIL, "password": PASSWORD})
    assert blocked.status_code == 429
    assert int(blocked.headers["retry-after"]) > 0


def test_cookie_writes_need_the_csrf_header(web, _app):
    # Same cookie, but without the custom header a cross-site form could not add.
    forged = TestClient(_app, cookies=dict(web.cookies))
    body = {"name": "Read", "kind": "check", "start_date": "2026-01-01"}
    assert forged.post("/api/habits", json=body).status_code == 403
    assert forged.get("/api/habits").status_code == 200  # reads are fine
    assert web.post("/api/habits", json=body).status_code == 201


def test_phone_uses_bearer_token_without_csrf_header(phone):
    assert "set-cookie" not in phone.get("/api/auth/me").headers
    body = {"name": "Read", "kind": "check", "start_date": "2026-01-01"}
    assert phone.post("/api/habits", json=body).status_code == 201


def test_logout_ends_the_session(web):
    assert web.post("/api/auth/logout").status_code == 204
    assert web.get("/api/auth/me").status_code == 401


def test_device_list_and_signing_out_another_device(web, phone):
    sessions = web.get("/api/auth/sessions").json()
    assert len(sessions) == 2
    assert [s["current"] for s in sessions].count(True) == 1
    other = next(s for s in sessions if not s["current"])
    assert other["platform"] == "android" and other["device_name"] == "Pixel"

    assert web.delete(f"/api/auth/sessions/{other['id']}").status_code == 204
    assert phone.get("/api/auth/me").status_code == 401  # takes effect immediately
    assert web.get("/api/auth/me").status_code == 200
    assert len(web.get("/api/auth/sessions").json()) == 1


def test_sign_out_everywhere_else(web, phone):
    assert web.post("/api/auth/sessions/revoke-others").status_code == 204
    assert phone.get("/api/auth/me").status_code == 401
    assert web.get("/api/auth/me").status_code == 200


def test_password_change_signs_out_other_devices(web, phone, anon):
    bad = web.post("/api/auth/password", json={"current_password": "x", "new_password": "new password 1"})
    assert bad.status_code == 400
    ok = web.post(
        "/api/auth/password", json={"current_password": PASSWORD, "new_password": "new password 1"}
    )
    assert ok.status_code == 204
    assert phone.get("/api/auth/me").status_code == 401
    assert web.get("/api/auth/me").status_code == 200
    assert anon.post("/api/auth/login", json={"email": EMAIL, "password": PASSWORD}).status_code == 401
    assert (
        anon.post("/api/auth/login", json={"email": EMAIL, "password": "new password 1"}).status_code
        == 200
    )


def test_expired_session_is_rejected(web):
    from sqlalchemy import update

    from .conftest import OwnerSession
    from app.models import AuthSession

    with OwnerSession() as db:
        db.execute(update(AuthSession).values(expires_at=1))
        db.commit()
    assert web.get("/api/auth/me").status_code == 401


def test_sign_up_is_the_only_way_in_from_outside(anon):
    # Sign-up lives at /api/auth/signup (tests/test_accounts.py); no other
    # path creates accounts.
    for path in ("/api/auth/register", "/api/users"):
        assert anon.post(path, json={"email": "a@b.co", "password": "password123"}, headers=CSRF).status_code in (404, 405)


def test_stale_cookie_is_cleared_with_the_401(web):
    web.post("/api/auth/sessions/revoke-others")  # keeps this session
    token_cookie = dict(web.cookies)
    web.post("/api/auth/logout")
    from fastapi.testclient import TestClient as Client

    stale = Client(web.app, cookies=token_cookie)
    response = stale.get("/api/auth/me")
    assert response.status_code == 401
    assert "habits_session=;" in response.headers["set-cookie"]
    assert "max-age=0" in response.headers["set-cookie"].lower()


def test_cookie_deletion_emits_security_flags(web, monkeypatch):
    from app.config import get_settings

    monkeypatch.setattr(get_settings(), "cookie_secure", True)
    token_cookie = dict(web.cookies)
    logout_res = web.post("/api/auth/logout")
    assert logout_res.status_code == 204
    logout_cookie = logout_res.headers["set-cookie"].lower()
    for flag in ("httponly", "samesite=lax", "path=/", "secure"):
        assert flag in logout_cookie, logout_cookie

    stale = TestClient(web.app, cookies=token_cookie)
    stale_res = stale.get("/api/auth/me")
    assert stale_res.status_code == 401
    stale_cookie = stale_res.headers["set-cookie"].lower()
    for flag in ("httponly", "samesite=lax", "path=/", "secure"):
        assert flag in stale_cookie, stale_cookie


def test_android_version_enforcement_on_login_signup_and_spoofed_header(_app):
    from sqlalchemy import select
    from app.models import AuthSession
    from .conftest import OwnerSession, PHONE_APP, without_id

    outdated = TestClient(_app, headers={"X-Habits-Client": "android/3.9.9+18"}).post(
        "/api/auth/login",
        json={"email": EMAIL, "password": PASSWORD, "platform": "android", "device_name": "Pixel"},
    )
    assert outdated.status_code == 426
    assert without_id(outdated.json())["code"] == "app_outdated"
    assert outdated.json()["min_version"] == "4.0.0"
    with OwnerSession() as db:
        assert db.scalars(select(AuthSession)).all() == []

    signup_outdated = TestClient(_app, headers={"X-Habits-Client": "android/3.9.9+18"}).post(
        "/api/auth/signup",
        json={"email": "newuser@example.com", "password": "a brand new password"},
    )
    assert signup_outdated.status_code == 426
    assert signup_outdated.json()["code"] == "app_outdated"

    ok = TestClient(_app, headers={"X-Habits-Client": "android/4.0.0+19"}).post(
        "/api/auth/login",
        json={"email": EMAIL, "password": PASSWORD, "platform": "android", "device_name": "Pixel"},
    )
    assert ok.status_code == 200
    token = ok.json()["token"]
    for spoofed in ("other/1.0.0", "web/2.0.0"):
        res = TestClient(_app, headers={"Authorization": f"Bearer {token}", "X-Habits-Client": spoofed}).get(
            "/api/auth/me"
        )
        assert res.status_code == 426, spoofed
        sync_res = TestClient(_app, headers={"Authorization": f"Bearer {token}", "X-Habits-Client": spoofed}).post(
            "/api/sync", json={}
        )
        assert sync_res.status_code == 426, spoofed


# ---------------------------------------------------------------- signed-in devices ceiling (app/config.py)


def _devices(uid: int, n: int) -> list[str]:
    """``n`` signed-in devices, the first used most recently."""
    import uuid

    from app import models
    from app.services.store import now_ms

    from .conftest import OwnerSession

    now = now_ms()
    ids = [str(uuid.uuid4()) for _ in range(n)]
    with OwnerSession() as db:
        for i, sid in enumerate(ids):
            db.add(models.AuthSession(
                id=sid, user_id=uid, token_hash=uuid.uuid4().hex * 2, device_name=f"Device {i}", platform="android",
                created_at=now - 86_400_000, last_used_at=now - (i + 1) * 60_000, expires_at=now + 86_400_000,
            ))
        db.commit()
    return ids


def _signed_in(uid: int) -> list[str]:
    from sqlalchemy import select

    from app import models
    from app.services.store import now_ms

    from .conftest import OwnerSession

    with OwnerSession() as db:
        return list(db.scalars(
            select(models.AuthSession.device_name)
            .where(models.AuthSession.user_id == uid, models.AuthSession.revoked_at.is_(None),
                   models.AuthSession.expires_at > now_ms())
            .order_by(models.AuthSession.last_used_at.desc())
        ))


def _sign_in(app, address: str):
    client = TestClient(app, client=(address, 50000))
    reply = client.post("/api/auth/login", json={"email": EMAIL, "password": PASSWORD, "device_name": "New phone",
                                                 "platform": "android"}, headers={"X-Habits-Client": "android/4.0.0+19"})
    assert reply.status_code == 200, reply.text


def test_a_17th_sign_in_signs_out_the_least_recently_used(_app):
    from .conftest import user_id

    me = user_id(EMAIL)
    _devices(me, 16)
    _sign_in(_app, "198.51.100.22")
    assert _signed_in(me) == ["New phone"] + [f"Device {i}" for i in range(15)]


def test_housekeeping_signs_out_devices_beyond_max_devices_and_says_so(_app, monkeypatch):
    from app import housekeeping
    from app.config import get_settings

    from .conftest import client_for, user_id

    me = user_id(EMAIL)
    _devices(me, 5)
    assert housekeeping.run()["devices_signed_out"] == 0  # default 16 allowed
    assert len(_signed_in(me)) == 5
    monkeypatch.setattr(get_settings(), "max_devices", 2)
    assert housekeeping.run()["devices_signed_out"] == 3
    assert _signed_in(me) == ["Device 0", "Device 1"]  # the most recently used stay
    web = client_for(me, browser=True)
    [item] = [i for i in web.get("/api/auth/activity").json()["items"] if i["kind"] == "signed_out"]
    assert item["title"] == "Signed out 3 devices: up to 2 signed-in devices are allowed"


def test_housekeeping_writes_nothing_for_devices_when_no_account_is_over(_app):
    from sqlalchemy import text

    from app import housekeeping

    from .conftest import OwnerSession, add_account, user_id

    me = user_id(EMAIL)
    other = add_account("other@example.com", "a long enough password", "Other")
    _devices(me, 2)
    _devices(other, 8)

    def state():
        with OwnerSession() as db:
            return (
                db.execute(text("SELECT id, xmin::text, revoked_at FROM sessions ORDER BY id")).all(),
                db.execute(text("SELECT id, xmin::text, xmax::text FROM users ORDER BY id")).all(),
                db.scalar(text("SELECT count(*) FROM activity")),
            )

    before = state()
    assert housekeeping.run()["devices_signed_out"] == 0
    # Not a row written or even locked (a lock would change users.xmax).
    assert state() == before


def test_web_login_revokes_prior_cookie_session(_app):
    from fastapi.testclient import TestClient

    from .conftest import CSRF, WEB_APP, add_account, user_id

    other_email = "other@example.com"
    other_pw = "a long enough password"
    add_account(other_email, other_pw, "Other")
    me_id = user_id(EMAIL)

    browser = TestClient(_app, headers={**CSRF, **WEB_APP})
    assert browser.post("/api/auth/login", json={"email": EMAIL, "password": PASSWORD}).status_code == 200
    assert len(_signed_in(me_id)) == 1

    # Signing in to another account in the same browser revokes the previous session.
    assert browser.post("/api/auth/login", json={"email": other_email, "password": other_pw}).status_code == 200
    assert _signed_in(me_id) == []
    assert browser.get("/api/auth/me").json()["email"] == other_email


def test_logout_works_even_at_account_request_ceiling(web, monkeypatch):
    from app.config import get_settings

    monkeypatch.setattr(get_settings(), "account_requests_per_minute", 1)
    assert web.get("/api/auth/me").status_code == 200
    assert web.get("/api/auth/me").status_code == 429
    assert web.post("/api/auth/logout").status_code == 204
