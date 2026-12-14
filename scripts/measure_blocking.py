"""Measure whether one account's heavy request makes another account wait.

Starts the API on a free port with an empty temporary database (like the other
runners here; your real data is never touched), creates two accounts, and fills
one with 1,500 habits whose history starts ten years back, plus a month of
entries. Then, several times, it asks for that account's habit statistics
(/api/stats/habits, the heaviest request) and, while that runs, checks the
other account's sign-in (/api/auth/me). It prints the times as JSON.

Run it from anywhere with the backend's Python:

    backend\\.venv\\Scripts\\python scripts\\measure_blocking.py      (Windows)
    backend/.venv/bin/python scripts/measure_blocking.py             (Linux/macOS)

Add `--workers N` to run the API as N processes (production runs two).

Results on the owner's PC, 17 November 2026 (the statistics take about 2.5 s):

    sign-in check while the statistics run     alone     during
    SQLite, one process (before)               0.016 s   2.2 s
    PostgreSQL, one process                    0.013 s   0.03 s
    PostgreSQL, two processes                  0.013 s   0.01 s
"""

import json
import os
import socket
import statistics
import subprocess
import sys
import threading
import time
import urllib.request
import uuid
from datetime import date, timedelta
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BACKEND = ROOT / "backend"

sys.path.insert(0, str(BACKEND))
import devdb  # noqa: E402

HEAVY = ("heavy@example.com", "heavy-password")
LIGHT = ("light@example.com", "light-password")
HABITS, YEARS, RECENT_DAYS, ROUNDS = 1500, 10, 30, 5
SCORE_DAYS = 800  # MAX_RANGE_DAYS in app/routers/stats.py


def call(url: str, method: str = "GET", body=None, token: str | None = None, timeout: float = 300):
    request = urllib.request.Request(url, method=method, data=json.dumps(body).encode() if body is not None else None)
    request.add_header("Content-Type", "application/json")
    if token:
        request.add_header("Authorization", f"Bearer {token}")
    with urllib.request.urlopen(request, timeout=timeout) as response:
        return json.loads(response.read() or b"null")


def timed(job) -> float:
    began = time.perf_counter()
    job()
    return time.perf_counter() - began


def seed(api: str, token: str) -> tuple[int, int]:
    today = date.today()
    start = (today - timedelta(days=365 * YEARS)).isoformat()
    now = int(time.time() * 1000) - 60_000
    habits = [
        {
            "id": str(uuid.uuid4()),
            "name": f"Habit {i:04d}",
            "kind": ("check", "percent", "avoid")[i % 3],
            "weight": 1 + i % 3,
            "schedule": [{"start": start, "weekdays": 127 if i % 2 else 0b0010101}],
            "start_date": start,
            "updated_at": now,
        }
        for i in range(HABITS)
    ]
    # The server takes at most 500 rows per upload (MAX_UPLOAD_ROWS).
    for first in range(0, len(habits), 500):
        call(f"{api}/api/sync", "POST", {"cursor": 0, "changes": {"habits": habits[first : first + 500]}}, token)
    entries = [
        {
            "habit_id": habit["id"],
            "day": (today - timedelta(days=d)).isoformat(),
            "value": 100 if habit["kind"] != "percent" else 50 + d,
            "updated_at": now,
        }
        for i, habit in enumerate(habits)
        for d in range(RECENT_DAYS)
        if (i + d) % 4  # some missed days
    ]
    for first in range(0, len(entries), 500):
        call(f"{api}/api/sync", "POST", {"cursor": 0, "changes": {"entries": entries[first : first + 500]}}, token)
    return len(habits), len(entries)


def measure(api: str) -> dict:
    def login(email, password):
        body = {"email": email, "password": password, "platform": "other"}
        return call(f"{api}/api/auth/login", "POST", body)["token"]

    heavy, light = login(*HEAVY), login(*LIGHT)
    print("Filling the heavy account...", flush=True)
    habits, entries = seed(api, heavy)
    print(f"  {habits} habits starting {YEARS} years back, {entries} entries", flush=True)

    today = date.today().isoformat()

    # Each call asks for another day: the server keeps results until the data
    # changes (app/routers/stats.py), and this measures the work, not the cache.
    asked = iter(range(10_000))

    def stats():
        day = (date.today() - timedelta(days=next(asked))).isoformat()
        call(f"{api}/api/stats/habits?today={day}", token=heavy)

    def me():
        call(f"{api}/api/auth/me", token=light)

    def scores():
        # The longest range the server allows: about two years of daily scores.
        last = date.today() - timedelta(days=next(asked))
        first = (last - timedelta(days=SCORE_DAYS - 1)).isoformat()
        call(f"{api}/api/stats/scores?start={first}&end={last.isoformat()}", token=heavy)

    for _ in range(3):
        me()  # warm up
    me_alone = [timed(me) for _ in range(20)]
    stats_alone = [timed(stats) for _ in range(3)]
    scores_alone = [timed(scores) for _ in range(3)]

    me_during, stats_during = [], []
    for _ in range(ROUNDS):
        took = {}
        worker = threading.Thread(target=lambda: took.setdefault("stats", timed(stats)))
        worker.start()
        time.sleep(0.4)  # the statistics request is well under way
        me_during.append(timed(me))
        worker.join()
        stats_during.append(took["stats"])

    return {
        "auth_me_alone_median_s": round(statistics.median(me_alone), 4),
        "stats_alone_median_s": round(statistics.median(stats_alone), 2),
        "scores_alone_median_s": round(statistics.median(scores_alone), 2),
        "auth_me_during_stats_median_s": round(statistics.median(me_during), 4),
        "auth_me_during_stats_max_s": round(max(me_during), 4),
        "stats_during_median_s": round(statistics.median(stats_during), 2),
        "rounds": ROUNDS,
    }


def main() -> int:
    global HABITS
    workers = int(sys.argv[sys.argv.index("--workers") + 1]) if "--workers" in sys.argv else 1
    if "--habits" in sys.argv:
        HABITS = int(sys.argv[sys.argv.index("--habits") + 1])
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    api = f"http://127.0.0.1:{port}"
    with devdb.temporary_database("measure", migrated=True) as database:
        # This measures the work, not the limits: without these, the habit
        # quota (300) would cut the account short and the statistics budget
        # (20 s a minute, app/limits.py) would refuse the repeated requests.
        env = {
            **os.environ,
            **database.env,
            "HABITS_MAX_HABITS": str(max(HABITS, 300)),
            "HABITS_ACCOUNT_STATS_SECONDS_PER_MINUTE": "100000",
            "HABITS_ACCOUNT_HEAVY_REQUESTS_PER_MINUTE": "100000",
        }
        for email, password in (HEAVY, LIGHT):
            subprocess.run(
                [sys.executable, "-m", "app.cli", "create-user", "--email", email, "--password", password],
                cwd=BACKEND,
                env=env,
                check=True,
            )
        server = subprocess.Popen(
            [sys.executable, "-m", "uvicorn", "app.main:app", "--host", "127.0.0.1", "--port", str(port),
             "--log-level", "warning", "--workers", str(workers)],
            cwd=BACKEND,
            env=env,
        )
        try:
            deadline = time.monotonic() + 60
            while True:
                try:
                    call(f"{api}/api/health", timeout=2)
                    break
                except OSError:
                    if server.poll() is not None or time.monotonic() > deadline:
                        sys.exit("The backend did not start.")
                    time.sleep(0.3)
            print(json.dumps({"workers": workers, "habits": HABITS, **measure(api)}, indent=2))
        finally:
            if os.name == "nt":
                # With --workers, uvicorn starts child processes: take the whole tree down.
                subprocess.run(["taskkill", "/PID", str(server.pid), "/T", "/F"], capture_output=True)
            else:
                server.terminate()
            try:
                server.wait(timeout=10)
            except subprocess.TimeoutExpired:
                server.kill()
    return 0


if __name__ == "__main__":
    sys.exit(main())
