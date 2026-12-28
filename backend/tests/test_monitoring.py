"""Monitoring: the detailed health check, what the API counts, and the
watchdog's alerts (app/health.py, app/monitor.py, app/watchdog.py).

The watchdog runs here with fakes: a clock, the backup status files in a
temporary folder, a probe that fails on demand, a notifier that records what
it would send (and, in a few tests, the real one with a fake Discord server
and the mail folder). Each problem must be told exactly once, and its fix once.
"""

import json
import os
import threading
from datetime import UTC, datetime, timedelta
from http.server import BaseHTTPRequestHandler, HTTPServer

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine, text
from sqlalchemy.pool import NullPool

from app import health, monitor, watchdog
from app.services import store
from app.config import get_settings
from app.db import watchdog_engine
from app.main import app

from .conftest import EMAIL, PASSWORD, WEB_APP, OwnerSession, sent

MINUTE_MS = 60_000
HOUR_MS = 60 * MINUTE_MS


def iso(when: datetime) -> str:
    return when.astimezone(UTC).strftime("%Y-%m-%dT%H:%M:%SZ")


class Status:
    """The backup container's status files, in a temporary folder."""

    def __init__(self, folder) -> None:
        self.folder = folder

    def backup(self, hours_old: float = 0.2, status_minutes: float = 1, ok: bool = True, started: datetime | None = None):
        now = datetime.now(UTC)
        last = iso(now - timedelta(hours=hours_old))
        (self.folder / "backup.json").write_text(
            json.dumps(
                {
                    "updated_at": iso(now - timedelta(minutes=status_minutes)),
                    "started_at": iso(started or now - timedelta(days=3)),
                    "ok": ok,
                    "problems": [] if ok else ["sending WAL failed"],
                    "last_good_backup_at": last,
                    "newest_base_backup": {"name": "base_1", "finished_at": last},
                }
            )
        )

    def restore_check(self, ok: bool = True, days_old: float = 3):
        (self.folder / "restore-check.json").write_text(
            json.dumps(
                {
                    "checked_at": iso(datetime.now(UTC) - timedelta(days=days_old)),
                    "ok": ok,
                    "message": "counts match" if ok else "row counts differ: entries 10 vs 12",
                }
            )
        )


@pytest.fixture
def status(tmp_path, monkeypatch):
    monkeypatch.setattr(get_settings(), "status_dir", str(tmp_path))
    # This PC's own disk may well be over 80% full; the disk tests set their own line.
    monkeypatch.setattr(get_settings(), "alert_disk_percent", 99.9)
    found = Status(tmp_path)
    found.backup()
    found.restore_check()
    return found


class Recorder(watchdog.Notifier):
    """Records what would be sent; can be told to fail."""

    def __init__(self, settings) -> None:
        super().__init__(settings)
        self.failing = False

    def send(self, subject: str, body: str) -> bool:
        if self.failing:
            return False
        self.sent.append((subject, body))
        return True

    def subjects(self) -> list[str]:
        return [subject for subject, _ in self.sent]


class Probe:
    def __init__(self) -> None:
        self.down: set[str] = set()

    def __call__(self, url: str) -> str | None:
        return "ConnectionRefusedError" if any(part in url for part in self.down) else None


def make_dog(**changes) -> watchdog.Watchdog:
    settings = get_settings().model_copy(
        update={
            "watchdog_api_url": "http://api/api/health",
            "watchdog_web_url": "http://web/login",
            "alert_disk_percent": 99.9,
            **changes,
        }
    )
    dog = watchdog.Watchdog(settings=settings, engine=watchdog_engine(), notifier=Recorder(settings), probe=Probe())
    return dog


def problems(dog: watchdog.Watchdog) -> list[str]:
    return dog.notifier.subjects()  # type: ignore[union-attr]


def count(name: str, n: int, minutes_ago: int = 0) -> None:
    with OwnerSession() as db:
        minute = (int(datetime.now(UTC).timestamp() * 1000) - minutes_ago * MINUTE_MS) // MINUTE_MS
        db.execute(
            text(
                "INSERT INTO monitor_counts (minute, name, n) VALUES (:m, :name, :n)"
                " ON CONFLICT (minute, name) DO UPDATE SET n = monitor_counts.n + EXCLUDED.n"
            ),
            {"m": minute, "name": name, "n": n},
        )
        db.commit()


# ---------------------------------------------------------------- the detailed health check


def test_the_detailed_check_answers_only_the_server_itself(anon, status):
    for header in ({"X-Forwarded-For": "203.0.113.9"}, {"X-Real-IP": "203.0.113.9"}):
        reply = anon.get("/api/health/details", headers=header)
        assert reply.status_code == 404 and reply.json()["detail"] == "Not Found"
    reply = anon.get("/api/health/details")
    assert reply.status_code == 200
    body = reply.json()
    assert body["status"] == "ok" and body["problems"] == [] and body["database"]["ok"]
    assert body["backups"]["last_good_hours"] == pytest.approx(0.2, abs=0.05)
    assert body["restore_check"]["ok"] and 0 < body["disk"]["used_percent"] < 100
    assert any(line.startswith("database ok") for line in body["summary"])
    assert any(line.startswith("newest backup 12 minutes ago") for line in body["summary"])
    # The public one stays minimal.
    assert anon.get("/api/health").json() == {"status": "ok"}


def test_the_detailed_check_lists_what_is_wrong(anon, status, monkeypatch):
    status.backup(hours_old=30)
    status.restore_check(ok=False)
    monkeypatch.setattr(get_settings(), "alert_disk_percent", 0.1)
    with OwnerSession() as db:
        db.execute(text("INSERT INTO housekeeping (id, last_finished_at) VALUES (1, :at)"
                        " ON CONFLICT (id) DO UPDATE SET last_finished_at = :at"),
                   {"at": int(datetime.now(UTC).timestamp() * 1000) - 5 * HOUR_MS})
        db.commit()
    body = anon.get("/api/health/details").json()
    assert body["status"] == "degraded"
    assert body["problems"] == ["disk", "backups", "restore_check", "housekeeping"]
    assert any("restore check" in line and "FAILED" in line for line in body["summary"])


def test_the_detailed_check_is_down_without_the_database(anon, monkeypatch):
    monkeypatch.setattr(health, "database", lambda db: {"ok": False, "error": "OperationalError"})
    reply = anon.get("/api/health/details")
    assert reply.status_code == 503 and reply.json()["status"] == "down"


# ---------------------------------------------------------------- what the API counts


def test_requests_errors_and_failed_sign_ins_are_counted(anon, web, monkeypatch):
    for _ in range(3):
        anon.post("/api/auth/login", json={"email": EMAIL, "password": "wrong"})
    web.get("/api/habits")
    monkeypatch.setattr(store, "apply_entry", lambda *a, **k: 1 / 0)
    habit = web.post("/api/habits", json={"name": "x", "kind": "check", "start_date": "2026-03-02"}).json()
    assert web.put(f"/api/entries/{habit['id']}/2026-03-02", json={"value": 100}).status_code == 500
    anon.get("/api/health")  # not counted
    monitor.flush()
    with OwnerSession() as db:
        counted = dict(db.execute(text("SELECT name, sum(n) FROM monitor_counts GROUP BY name")).all())
    assert counted["sign_ins_failed"] == 3 and counted["server_errors"] == 1
    assert counted["requests"] >= 6 and "busy" not in counted


def test_each_api_process_records_its_start():
    monitor.record_start("api")
    monitor.record_start("api")  # another process of the same start
    with OwnerSession() as db:
        rows = db.execute(text("SELECT instance FROM process_starts WHERE part = 'api'")).all()
    assert len(rows) == 2 and rows[0] == rows[1] and rows[0].instance.startswith(f"{os.getpid()}:")


def test_counts_wait_for_the_database_and_are_not_lost(monkeypatch):
    monitor.count("requests", 5)

    class Down:
        def __enter__(self):
            raise OSError("no database")

        def __exit__(self, *_):
            return False

    monkeypatch.setattr(monitor, "SessionLocal", lambda: Down())
    assert monitor.flush() == 0
    monkeypatch.undo()
    assert monitor.flush() == 1


# ---------------------------------------------------------------- the watchdog


def test_a_healthy_server_raises_nothing(status):
    dog = make_dog()
    found = {f.key: f.problem for f in dog.check()}
    assert found["database"] is False and found["disk"] is False and found["backup"] is False
    assert problems(dog) == [] and dog.open_problems() == []
    with OwnerSession() as db:
        assert db.scalar(text("SELECT last_check_at FROM watchdog")) is not None
        parts = set(db.scalars(text("SELECT part FROM process_starts")))
    assert {"watchdog", "postgres", "backup"} <= parts


def test_a_stale_backup_is_told_once_then_its_fix_once(status):
    dog = make_dog()
    status.backup(hours_old=27)
    for _ in range(3):
        dog.check()
    assert problems(dog) == ["Habits problem: Backups are behind"]
    body = dog.notifier.sent[0][1]  # type: ignore[union-attr]
    assert "27 hours old" in body and "backups.sh status" in body and "UTC" in body
    status.backup()
    dog.check()
    dog.check()
    assert problems(dog) == ["Habits problem: Backups are behind", "Habits fixed: Backups are behind"]


def test_a_stopped_backup_container_is_a_backup_problem(status):
    status.backup(status_minutes=45)
    dog = make_dog()
    dog.check()
    assert problems(dog) == ["Habits problem: Backups are behind"]
    assert "hasn't written its status for 45 minutes" in dog.notifier.sent[0][1]  # type: ignore[union-attr]


def test_a_full_disk_is_told_once(status):
    dog = make_dog(alert_disk_percent=0.5)
    dog.check()
    dog.check()
    [told] = problems(dog)
    assert told.startswith("Habits problem: Disk ") and told.endswith("% full")
    dog.settings = dog.settings.model_copy(update={"alert_disk_percent": 99.9})
    dog.check()
    assert problems(dog)[1].startswith("Habits fixed: Disk ")


def test_a_burst_of_errors_is_told_once(status):
    dog = make_dog()
    count("requests", 100)
    count("server_errors", 4)
    dog.check()
    assert problems(dog) == []  # 4 errors: below 10
    count("server_errors", 8, minutes_ago=3)
    count("busy", 3, minutes_ago=3)
    dog.check()
    dog.check()
    assert problems(dog) == ["Habits problem: Server errors jumped"]
    assert "12 server errors in the last 10 minutes, 12.0% of 100 requests (3 of them" in dog.notifier.sent[0][1]  # type: ignore[union-attr]
    # Old errors leave the 10-minute window: fixed.
    with OwnerSession() as db:
        db.execute(text("UPDATE monitor_counts SET minute = minute - 20"))
        db.commit()
    dog.check()
    assert problems(dog)[-1] == "Habits fixed: Server errors jumped"


def test_many_errors_among_many_more_requests_are_not_a_jump(status):
    dog = make_dog()
    count("requests", 5000)
    count("server_errors", 20)  # 0.4 %
    dog.check()
    assert problems(dog) == []


def test_a_spike_of_failed_sign_ins_is_told_once(status, anon):
    dog = make_dog(alert_failed_sign_ins=8)
    for _ in range(12):  # wrong passwords; after 10 the limits slow them down (counted too)
        anon.post("/api/auth/login", json={"email": EMAIL, "password": "guess"})
    monitor.flush()
    dog.check()
    dog.check()
    assert problems(dog) == ["Habits problem: Failed sign-ins spiked"]
    assert "12 failed sign-ins in the last 10 minutes" in dog.notifier.sent[0][1]  # type: ignore[union-attr]


def test_a_failed_or_overdue_restore_check_is_told_once(status):
    dog = make_dog()
    status.restore_check(ok=False)
    dog.check()
    dog.check()
    assert problems(dog) == ["Habits problem: The monthly restore check failed"]
    assert "row counts differ" in dog.notifier.sent[0][1]  # type: ignore[union-attr]
    status.restore_check(ok=True, days_old=40)  # passed, but long ago: still a problem
    dog.check()
    assert problems(dog) == ["Habits problem: The monthly restore check failed"]
    status.restore_check(ok=True, days_old=1)
    dog.check()
    assert problems(dog)[-1] == "Habits fixed: The monthly restore check failed"


def test_a_part_that_keeps_restarting_is_told_once(status):
    dog = make_dog()
    now = dog.now()
    with OwnerSession() as db:
        # The API's two processes of one start share its instance: one start.
        # Then two more, seconds apart, as a crash loop does.
        for at, instance in ((now - 10_000, "1:500"), (now - 9_800, "1:500"), (now - 6_000, "1:900"),
                             (now - 2_000, "1:1300")):
            db.execute(text("INSERT INTO process_starts (part, at, instance) VALUES ('api', :at, :i)"),
                       {"at": at, "i": instance})
        db.commit()
    dog.check()
    dog.check()
    assert problems(dog) == ["Habits problem: A part keeps restarting"]
    assert "api 3 times" in dog.notifier.sent[0][1]  # type: ignore[union-attr]


def test_a_deploy_is_not_a_restart_loop(status):
    dog = make_dog()
    now = dog.now()
    with OwnerSession() as db:
        for part in ("api", "api", "postgres", "backup"):
            db.execute(text("INSERT INTO process_starts (part, at, instance) VALUES (:p, :at, '1:42')"),
                       {"p": part, "at": now - MINUTE_MS})
        db.commit()
    dog.check()
    assert problems(dog) == []


def test_the_api_or_web_app_not_answering_is_told_after_three_minutes(status):
    dog = make_dog()
    dog.probe.down.add("web")  # type: ignore[attr-defined]
    dog.check()
    dog.check()
    assert problems(dog) == []
    dog.check()
    assert problems(dog) == ["Habits problem: The web app isn't answering"]
    dog.check()
    dog.probe.down.clear()  # type: ignore[attr-defined]
    dog.check()
    assert problems(dog) == ["Habits problem: The web app isn't answering", "Habits fixed: The web app isn't answering"]


def test_a_stuck_clean_up_job_is_told(status):
    with OwnerSession() as db:
        db.execute(text("INSERT INTO housekeeping (id, last_finished_at) VALUES (1, :at)"),
                   {"at": int(datetime.now(UTC).timestamp() * 1000) - 4 * HOUR_MS})
        db.commit()
    dog = make_dog()
    dog.check()
    assert problems(dog) == ["Habits problem: The clean-up job isn't running"]


def test_the_database_down_is_told_once_and_remembered(status):
    dog = make_dog()
    dog.check()
    working = dog.engine
    dog.engine = create_engine(
        "postgresql+psycopg://habits_watchdog:wrong@127.0.0.1:1/habits", poolclass=NullPool,
        connect_args={"connect_timeout": 2},
    )
    status.backup(hours_old=30)  # also broken meanwhile: files still work without the database
    for _ in range(3):
        found = {f.key: f.problem for f in dog.check()}
    assert found["database"] is True and found["errors"] is None
    # The backups' files are read without the database: that one is told at once.
    assert problems(dog) == ["Habits problem: Backups are behind", "Habits problem: The database isn't answering"]
    dog.engine = working
    dog.check()
    assert problems(dog)[-1] == "Habits fixed: The database isn't answering"
    with OwnerSession() as db:
        saved = dict(db.execute(text("SELECT key, resolved_at IS NULL FROM alerts")).all())
    assert saved == {"database": False, "backup": True}  # written back once the database answered


def test_a_database_restart_during_a_deploy_is_not_told(status):
    # A deploy restarts PostgreSQL for a few seconds, and then replaces the
    # watchdog: an alert opened meanwhile would never get its "fixed" message.
    dog = make_dog()
    dog.check()
    working = dog.engine
    away = create_engine(
        "postgresql+psycopg://habits_watchdog:wrong@127.0.0.1:1/habits", poolclass=NullPool,
        connect_args={"connect_timeout": 2},
    )
    for misses in (1, 2):
        dog.engine = away
        for _ in range(misses):
            found = {f.key: f.problem for f in dog.check()}
            assert found["database"] is None  # not known yet
        dog.engine = working
        assert {f.key: f.problem for f in dog.check()}["database"] is False
    assert problems(dog) == []
    dog.engine = away
    for _ in range(3):
        dog.check()
    assert problems(dog) == ["Habits problem: The database isn't answering"]
    assert "for 3 minutes in a row" in dog.notifier.sent[-1][1]  # type: ignore[union-attr]
    dog.engine = working
    dog.check()
    assert problems(dog)[-1] == "Habits fixed: The database isn't answering"


def test_a_restarted_watchdog_does_not_tell_again(status):
    status.backup(hours_old=30)
    first = make_dog()
    first.check()
    second = make_dog()
    second.check()
    second.check()
    assert problems(first) == ["Habits problem: Backups are behind"] and problems(second) == []
    status.backup()
    second.check()
    assert problems(second) == ["Habits fixed: Backups are behind"]


def test_a_message_that_could_not_go_out_is_tried_again(status):
    status.backup(hours_old=30)
    dog = make_dog()
    dog.notifier.failing = True  # type: ignore[union-attr]
    dog.check()
    dog.check()
    assert problems(dog) == []
    dog.notifier.failing = False  # type: ignore[union-attr]
    dog.check()
    dog.check()
    assert problems(dog) == ["Habits problem: Backups are behind"]


# ---------------------------------------------------------------- the real channels


class FakeDiscord(BaseHTTPRequestHandler):
    received: list[tuple[str, str, dict]] = []  # (path, User-Agent, message)
    status = 204  # Discord's "posted", with no body

    def do_POST(self):
        body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        FakeDiscord.received.append((self.path, self.headers.get("User-Agent", ""), body))
        self.send_response(FakeDiscord.status)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def log_message(self, *_):
        pass


@pytest.fixture
def discord():
    FakeDiscord.received = []
    FakeDiscord.status = 204
    server = HTTPServer(("127.0.0.1", 0), FakeDiscord)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    yield f"http://127.0.0.1:{server.server_address[1]}/api/webhooks/4242/SECRET-webhook-token"
    server.shutdown()


def test_alerts_go_to_discord_and_email(status, discord, caplog):
    settings = get_settings().model_copy(
        update={"discord_webhook_url": discord, "alert_email": "owner@example.com", "alert_disk_percent": 99.9}
    )
    dog = watchdog.Watchdog(settings=settings, engine=watchdog_engine(), probe=Probe())
    status.backup(hours_old=30)
    dog.check()
    dog.check()
    [(path, agent, message)] = FakeDiscord.received
    assert path == "/api/webhooks/4242/SECRET-webhook-token"
    assert agent == watchdog.USER_AGENT  # Discord refuses Python's default one
    assert message["content"].startswith("**Habits problem: Backups are behind**\nThe newest backup is 30 hours old")
    assert "backups.sh status" in message["content"]
    assert message["allowed_mentions"] == {"parse": []}
    [mail] = sent("owner@example.com")
    assert mail.subject == "Habits problem: Backups are behind" and "backups.sh status" in mail.text
    # The webhook's address is its secret, and is never logged.
    assert "SECRET-webhook" not in caplog.text
    assert dog.notifier.channels() == ["discord", "email"]  # type: ignore[union-attr]


def test_a_refused_discord_message_is_tried_again(status, discord, caplog):
    settings = get_settings().model_copy(update={"discord_webhook_url": discord, "alert_disk_percent": 99.9})
    dog = watchdog.Watchdog(settings=settings, engine=watchdog_engine(), probe=Probe())
    FakeDiscord.status = 429  # too many messages
    status.backup(hours_old=30)
    dog.check()
    assert len(FakeDiscord.received) == 1 and "discord refused the message" in caplog.text
    assert "SECRET-webhook" not in caplog.text
    FakeDiscord.status = 204
    dog.check()  # the next round tries again
    dog.check()  # and, once it went through, stays quiet
    assert [m["content"].split("\n")[0] for _, _, m in FakeDiscord.received] == [
        "**Habits problem: Backups are behind**"
    ] * 2


def test_the_last_check_is_saved_every_ten_minutes_or_with_an_alert(status):
    # Each saved change makes the database send a WAL file to the backups
    # within a minute (archive_timeout), and each costs Backblaze requests:
    # saving every minute would send 1,440 a day while nobody uses the app.
    clock = {"now": datetime.now(UTC).timestamp()}
    dog = make_dog()
    dog.clock = lambda: clock["now"]

    def saved() -> int | None:
        with OwnerSession() as db:
            return db.scalar(text("SELECT last_check_at FROM watchdog"))

    def tick(minutes: int) -> None:
        clock["now"] += minutes * 60
        dog.check()

    tick(0)
    first = saved()
    assert first == dog.now()
    tick(1)
    tick(1)
    assert saved() == first  # quiet minutes write nothing
    status.backup(hours_old=30)
    tick(1)
    assert problems(dog) == ["Habits problem: Backups are behind"]
    opened = saved()
    assert opened == dog.now()  # saved with the alert
    tick(1)
    tick(8)
    assert saved() == opened
    tick(1)
    assert saved() == dog.now()  # ten minutes after the last save


def test_discord_shows_the_text_as_written():
    content = watchdog.discord_content("Habits problem: x", "grep '*_error_*' | tail ~~ `a`")
    assert content == "**Habits problem: x**\n" + r"grep '\*\_error\_\*' \| tail \~\~ \`a\`"
    assert len(watchdog.discord_content("s", "x" * 5000)) == watchdog.DISCORD_LIMIT


def test_the_test_command_says_when_no_channel_is_set_up(capsys, monkeypatch):
    monkeypatch.setattr(watchdog.logs, "setup", lambda: None)  # keep pytest's own log capture
    for name in ("discord_webhook_url", "alert_email"):
        monkeypatch.setattr(get_settings(), name, "")
    assert watchdog.main(["watchdog", "test"]) == 1
    assert "No channel is set up" in capsys.readouterr().out


def test_watchdog_loop_exits_promptly_when_stopped(status):
    dog = make_dog(watchdog_every_seconds=60)
    stop = threading.Event()
    ran = threading.Event()
    real_check = dog.check

    def check_once():
        ran.set()
        return real_check()

    dog.check = check_once  # type: ignore[method-assign]
    thread = threading.Thread(target=watchdog._run, args=(dog, stop), daemon=True)
    thread.start()
    assert ran.wait(timeout=30)
    stop.set()
    thread.join(timeout=30)  # the next look is a minute away
    assert not thread.is_alive()
