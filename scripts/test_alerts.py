"""Every alert, exactly once, then its fix once: the real watchdog, with fakes.

    backend/.venv/Scripts/python scripts/test_alerts.py

A throwaway server on this PC: a temporary database (backend/devdb.py), the
API (uvicorn), the backup container's status files in a temporary folder, and
the watchdog itself (python -m app.watchdog run), checking every 2 seconds.
Its alerts go to a fake Discord webhook run by this script and, as emails, to
a temporary folder: the two channels the owner chose.

One problem at a time, each held for at least five of the watchdog's rounds,
then fixed:

  1. a stale backup (the status file says the newest backup is 30 hours old)
  2. a failed monthly restore check (its status file says so)
  3. a burst of server errors (fake: 25 errors in 100 requests, written into
     the counts table the way the API writes them)
  4. a spike of failed sign-ins (real: 40 wrong passwords through the API)
  5. the API restarting again and again (real: stopped and started 3 times;
     the restart window is 1 minute here instead of 15, so its fix shows up
     without a 15-minute wait)
  6. the API not answering (real: stopped for 12 seconds)
  7. a full disk (fake threshold: the watchdog restarted with the line at 1%,
     then again at 99.9%; its restarts also show the alerts' state survives)

"Fixed" for the counts (3 and 4) is shown by moving their rows 20 minutes
back, as if time had passed. At the end it lists every message each channel
received and checks there is exactly one per problem and one per fix, and
nothing else. Never touches the database `pnpm dev` uses, or any real one.
Docker Desktop must be running. About 4 minutes.
"""

import email
import email.policy
import json
import os
import subprocess
import sys
import tempfile
import threading
import time
from datetime import UTC, datetime, timedelta
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path
from urllib import error, request

ROOT = Path(__file__).resolve().parent.parent
BACKEND = ROOT / "backend"
sys.path.insert(0, str(BACKEND))

import devdb  # noqa: E402
from sqlalchemy import create_engine, text  # noqa: E402

PYTHON = sys.executable
ROUND = 2  # seconds between the watchdog's checks
WEBHOOK_PATH = "/api/webhooks/4242/local-test-token"

received: list[tuple[str, str]] = []  # (channel, subject)
results: list[tuple[bool, str]] = []


def say(message: str) -> None:
    print(f"\n=== {message}", flush=True)


def check(ok: bool, what: str) -> None:
    results.append((ok, what))
    print(f"  {'PASS' if ok else 'FAIL'}  {what}", flush=True)


# ---------------------------------------------------------------- the fake Discord


class Discord(BaseHTTPRequestHandler):
    """Answers like a Discord webhook: 204 when posted, 404 for a wrong
    address, 403 for Python's default User-Agent (as Discord's front door does)."""

    def do_POST(self):
        body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        if self.path != WEBHOOK_PATH:
            status = 404
        elif self.headers.get("User-Agent", "").startswith("Python-urllib"):
            status = 403
        else:
            status = 204
            # The subject is the first line, in bold.
            received.append(("discord", body["content"].split("\n", 1)[0].removeprefix("**").removesuffix("**")))
        self.send_response(status)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def log_message(self, *_):
        pass


def emails(folder: Path) -> list[str]:
    found = []
    for path in sorted(folder.glob("*.eml")):
        message = email.message_from_bytes(path.read_bytes(), policy=email.policy.default)
        if str(message["To"]) == "owner@example.com":
            found.append(str(message["Subject"]))
    return found


# ---------------------------------------------------------------- processes


def stop(process: subprocess.Popen | None) -> None:
    if process is None or process.poll() is not None:
        return
    if os.name == "nt":
        subprocess.run(["taskkill", "/T", "/F", "/PID", str(process.pid)], capture_output=True)
    else:
        process.terminate()
    process.wait(timeout=20)


def free_port() -> int:
    import socket

    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


def iso(when: datetime) -> str:
    return when.astimezone(UTC).strftime("%Y-%m-%dT%H:%M:%SZ")


def write_status(folder: Path, backup_hours: float = 0.1, restore_ok: bool = True) -> None:
    now = datetime.now(UTC)
    last = iso(now - timedelta(hours=backup_hours))
    (folder / "backup.json").write_text(
        json.dumps(
            {
                "updated_at": iso(now),
                "started_at": iso(now - timedelta(days=2)),
                "ok": True,
                "problems": [],
                "last_good_backup_at": last,
                "newest_base_backup": {"name": "base_1", "finished_at": last},
            }
        )
    )
    (folder / "restore-check.json").write_text(
        json.dumps(
            {
                "checked_at": iso(now - timedelta(days=5)),
                "ok": restore_ok,
                "message": "counts match" if restore_ok else "row counts differ: entries 120 vs 118",
            }
        )
    )


class Stack:
    def __init__(self, database, status: Path, mail: Path, discord: str) -> None:
        self.api_port = free_port()
        self.base = {
            **os.environ,
            **database.env,
            "HABITS_STATUS_DIR": str(status),
            "HABITS_MAIL_PROVIDER": "folder",
            "HABITS_MAIL_FOLDER": str(mail),
            "HABITS_PUBLIC_URL": "https://habits.local",
            "HABITS_LOG_FORMAT": "json",
            "HABITS_HOUSEKEEPING_EVERY_MINUTES": "0",
        }
        self.discord = discord
        self.api: subprocess.Popen | None = None
        self.dog: subprocess.Popen | None = None
        self.logs = Path(tempfile.mkdtemp(prefix="habits-alerts-logs-"))

    def start_api(self) -> None:
        log = open(self.logs / "api.log", "ab")  # noqa: SIM115
        self.api = subprocess.Popen(
            [PYTHON, "-m", "uvicorn", "app.main:app", "--host", "127.0.0.1", "--port", str(self.api_port)],
            cwd=BACKEND,
            env={**self.base, "HABITS_MONITOR_FLUSH_SECONDS": "2"},
            stdout=log,
            stderr=log,
        )
        for _ in range(100):
            try:
                with request.urlopen(f"http://127.0.0.1:{self.api_port}/api/health", timeout=2):
                    return
            except OSError:
                time.sleep(0.2)
        raise SystemExit("the API didn't start (see its log in " + str(self.logs) + ")")

    def stop_api(self) -> None:
        stop(self.api)

    def start_watchdog(self, disk_percent: float = 99.9) -> None:
        stop(self.dog)
        log = open(self.logs / "watchdog.log", "ab")  # noqa: SIM115
        self.dog = subprocess.Popen(
            [PYTHON, "-m", "app.watchdog", "run"],
            cwd=BACKEND,
            env={
                **self.base,
                "HABITS_WATCHDOG_EVERY_SECONDS": str(ROUND),
                "HABITS_WATCHDOG_API_URL": f"http://127.0.0.1:{self.api_port}/api/health",
                "HABITS_DISCORD_WEBHOOK_URL": self.discord,
                "HABITS_ALERT_EMAIL": "owner@example.com",
                "HABITS_ALERT_DISK_PERCENT": str(disk_percent),
                "HABITS_ALERT_RESTART_MINUTES": "1",
            },
            stdout=log,
            stderr=log,
        )

    def close(self) -> None:
        stop(self.dog)
        stop(self.api)


# ---------------------------------------------------------------- waiting for messages


def wait_for(subject: str, mail: Path, timeout: float = 60) -> bool:
    """Until both channels have a message with this subject."""
    deadline = time.time() + timeout
    while time.time() < deadline:
        posted = [s for channel, s in received if s == subject]
        if posted and subject in emails(mail):
            return True
        time.sleep(0.5)
    return False


def step(name: str, problem: str, mail: Path, cause, fix) -> None:
    say(name)
    before = (len(received), len(emails(mail)))
    cause()
    told = wait_for(f"Habits problem: {problem}", mail)
    time.sleep(5 * ROUND)  # it lasts: five more rounds
    after = (len(received), len(emails(mail)))
    check(told and after == (before[0] + 1, before[1] + 1),
          f"told once on each channel while it lasted ({after[0] - before[0]} Discord, {after[1] - before[1]} email)")
    fix()
    fixed = wait_for(f"Habits fixed: {problem}", mail)
    time.sleep(3 * ROUND)
    final = (len(received), len(emails(mail)))
    check(fixed and final == (before[0] + 2, before[1] + 2), "its fix told once on each channel")


def main() -> int:
    started = time.time()
    status = Path(tempfile.mkdtemp(prefix="habits-alerts-status-"))
    mail = Path(tempfile.mkdtemp(prefix="habits-alerts-mail-"))
    server = HTTPServer(("127.0.0.1", 0), Discord)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    discord = f"http://127.0.0.1:{server.server_address[1]}{WEBHOOK_PATH}"
    write_status(status)

    with devdb.temporary_database("alerts", migrated=True) as database:
        owner = create_engine(database.owner_url)
        stack = Stack(database, status, mail, discord)

        def counts(sql: str, **values) -> None:
            with owner.begin() as conn:
                conn.execute(text(sql), values)

        try:
            say("Starting the API and the watchdog (a check every 2 seconds)")
            stack.start_api()
            stack.start_watchdog()
            time.sleep(6 * ROUND)
            check(received == [] and emails(mail) == [], "a healthy server: no messages at all")

            step("1. A stale backup", "Backups are behind", mail,
                 lambda: write_status(status, backup_hours=30), lambda: write_status(status))
            step("2. The monthly restore check failed", "The monthly restore check failed", mail,
                 lambda: write_status(status, restore_ok=False), lambda: write_status(status))

            minute = int(time.time() // 60)
            step(
                "3. A burst of server errors (fake: written into the counts)",
                "Server errors jumped",
                mail,
                lambda: counts(
                    "INSERT INTO monitor_counts (minute, name, n) VALUES (:m, 'requests', 100), (:m, 'server_errors', 25)"
                    " ON CONFLICT (minute, name) DO UPDATE SET n = monitor_counts.n + EXCLUDED.n", m=minute),
                lambda: counts("UPDATE monitor_counts SET minute = minute - 20 WHERE name IN ('requests', 'server_errors')"),
            )

            def guess() -> None:
                for n in range(40):
                    body = json.dumps({"email": f"someone{n % 4}@example.com", "password": "a wrong guess"}).encode()
                    req = request.Request(f"http://127.0.0.1:{stack.api_port}/api/auth/login", body,
                                          {"Content-Type": "application/json", "X-Habits-Client": "web/2.0.0"})
                    try:
                        request.urlopen(req, timeout=10)
                    except error.HTTPError:
                        pass

            step("4. A spike of failed sign-ins (real: 40 wrong passwords)", "Failed sign-ins spiked", mail, guess,
                 lambda: counts("UPDATE monitor_counts SET minute = minute - 20"
                                " WHERE name IN ('sign_ins_failed', 'sign_ins_limited')"))

            def restart_three_times() -> None:
                for _ in range(3):
                    stack.stop_api()
                    stack.start_api()
                    time.sleep(ROUND)

            step("5. The API keeps restarting (real: 3 restarts)", "A part keeps restarting", mail,
                 restart_three_times, lambda: time.sleep(55))

            def api_down() -> None:
                stack.stop_api()
                time.sleep(12)

            step("6. The API not answering (real: stopped)", "The API isn't answering", mail, api_down, stack.start_api)

            say("7. A full disk (fake threshold: the watchdog restarted with its line at 1%)")
            before = (len(received), len(emails(mail)))
            stack.start_watchdog(disk_percent=1)
            told = next((s for _, s in received[before[0]:] if s.startswith("Habits problem: Disk ")), None)
            for _ in range(60):
                told = next((s for _, s in received[before[0]:] if s.startswith("Habits problem: Disk ")), None)
                if told and told in emails(mail):
                    break
                time.sleep(0.5)
            time.sleep(5 * ROUND)
            after = (len(received), len(emails(mail)))
            check(told is not None and after == (before[0] + 1, before[1] + 1),
                  f"told once on each channel ({told}); nothing else sent again by the restarted watchdog")
            stack.start_watchdog(disk_percent=99.9)
            fixed = told and wait_for(told.replace("problem", "fixed"), mail)
            time.sleep(3 * ROUND)
            final = (len(received), len(emails(mail)))
            check(bool(fixed) and final == (before[0] + 2, before[1] + 2), "its fix told once on each channel")
        finally:
            stack.close()
            owner.dispose()
            server.shutdown()

    say("Every message received")
    mailed = emails(mail)
    discord_subjects = [s for channel, s in received if channel == "discord"]
    for n, subject in enumerate(discord_subjects, 1):
        print(f"  {n:2}. {subject}")
    check(discord_subjects == mailed, "Discord and email got the same messages, in the same order")
    problems = [s for s in discord_subjects if s.startswith("Habits problem: ")]
    fixes = [s for s in discord_subjects if s.startswith("Habits fixed: ")]
    check(len(problems) == len(set(problems)) == 7 and len(fixes) == len(set(fixes)) == 7
          and len(discord_subjects) == 14,
          f"exactly one message per problem ({len(problems)}) and one per fix ({len(fixes)}), nothing else")
    failed = [what for ok, what in results if not ok]
    say(f"{len(results) - len(failed)} of {len(results)} checks passed in {time.time() - started:.0f} s"
        f" (logs: {stack.logs})")
    for what in failed:
        print(f"  FAILED: {what}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
