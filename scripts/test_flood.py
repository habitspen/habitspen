"""The review's flood and password-guessing attacks, against a throwaway stack on this PC.

    backend/.venv/Scripts/python scripts/test_flood.py [--only before|after] [--keep]

Builds two versions and runs the same attacks on each:

  before  the code and nginx file of the branch "main" (git), as they were
  after   this working tree: the API with its limits, nginx with deploy/'s files

Each stack is PostgreSQL, the API container (built from backend/, run read-only,
with no capabilities and the production memory limit) and nginx 1.24 (the
server's version) with the repo's config; the three share two CPU cores, like
the server. An attacker container on the same Docker network gives itself 100
addresses, so "many addresses" are real, different source addresses. A normal
user (the owner's phone, at home) keeps syncing and opening the day through
nginx during every attack, and its replies and waiting times are reported.

Attacks (from "Backend review.md", items 2 and 3, plus floods):
  emails        20 sign-ins from one address, each with another email
  addresses     50 addresses guessing one account's password, one try each
  password      8 wrong current passwords in "change password" (a stolen session)
  simultaneous  40 sign-ins at the same moment from one address (+ API memory)
  huge-upload   one 4.5 MB sync upload (25,000 habits), and a real 500-row one
  spoofing      X-Forwarded-For through nginx, and straight to the API
  flood         2,000 requests from one address, 50 at a time
  heavy         a 300-habit account asking for statistics nonstop for 30 s
  exports       the same account downloading its full export nonstop for 20 s
Normal use (must never be refused): a phone's sync after a week offline, a
300-habit account's whole first sync, a web page load (24 requests at once).
Then API capacity with one process and with two.

Never run against the live site: everything here talks to containers it made.
Needs Docker Desktop and internet access the first time (nginx and Python
images). Takes about 15 minutes. --keep leaves the last stack running
(remove it with: docker rm -fv flood-pg flood-api flood-nginx flood-client;
docker network rm flood-net).
"""

import argparse
import http.client
import itertools
import json
import socket
import statistics
import subprocess
import sys
import tempfile
import threading
import time
import uuid
from concurrent.futures import ThreadPoolExecutor
from datetime import date, timedelta
from pathlib import Path

from tool_images import dev_postgres_image, tool_image

ROOT = Path(__file__).resolve().parent.parent
NETWORK, SUBNET = "flood-net", "10.89.99"
PG, API, NGINX, CLIENT = "flood-pg", "flood-api", "flood-nginx", "flood-client"
# On what this script makes. It removes its containers with their volumes
# (docker rm -fv), so none is left behind.
LABEL = ("--label", "project=habit-tracker")
PG_IP, API_IP, NGINX_IP, CLIENT_IP = f"{SUBNET}.10", f"{SUBNET}.20", f"{SUBNET}.2", f"{SUBNET}.50"
HOME_IP = f"{SUBNET}.60"  # the owner's phone, at home
ATTACKER_IPS = [f"{SUBNET}.{i}" for i in range(100, 200)]
# The same PostgreSQL as local development, and nginx as the server runs it.
# Looked up when used: inside the attacker container only scripts/ is there.
def pg_image() -> str:
    return dev_postgres_image()


def nginx_image() -> str:
    return tool_image("nginx")


# Both versions log in as in production (main has had the roles since
# prompt 8): the roles of backend/app/db_roles.py, with local passwords. The
# superuser only sets them up. A role a version doesn't know yet (the
# watchdog's, for main before prompt 9) is simply not used by it.
DATABASE_URL = f"postgresql+psycopg://habits:habits@{PG_IP}:5432/habits"


# Letters and digits, at least 24, as the roles step demands (setup-server.sh
# makes such passwords on the server).
PASSWORDS = {role: role.replace("_", "") + "FloodTest0123456789"
             for role in ("habits_owner", "habits_app", "habits_housekeeping", "habits_backup", "habits_watchdog")}


def login(role: str) -> str:
    return f"postgresql+psycopg://{role}:{PASSWORDS[role]}@{PG_IP}:5432/habits"


def database_env(version: str) -> list[str]:
    """The API's database settings (both versions), as docker run -e flags."""
    return ["-e", f"HABITS_DATABASE_URL={login('habits_app')}",
            "-e", f"HABITS_HOUSEKEEPING_DATABASE_URL={login('habits_housekeeping')}"]
SERVER_CPUS = "0,1"  # postgres, the API and nginx share these, like the 2-core server
CLIENT_CPUS = "2-7"

OWNER = ("owner@example.com", "owner password 1")
FRIEND = ("friend@example.com", "friend password 1")
BIG = ("big@example.com", "big account password 1")
LOAD_ACCOUNTS = [(f"load{i}@example.com", "load password 1") for i in range(8)]
PHONE = {"X-Habits-Client": "android/4.0.0+19"}


# ======================================================================
# Inside the attacker container (python /flood/test_flood.py --inside ...)
# ======================================================================


def add_addresses(addresses: list[str]) -> None:
    """Give eth0 more IPv4 addresses (needs root and NET_ADMIN)."""
    import fcntl
    import struct

    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    for n, address in enumerate(addresses):
        name = f"eth0:{n}".encode()
        for request, value in ((0x8916, address), (0x891C, "255.255.255.0")):  # SIOCSIFADDR, SIOCSIFNETMASK
            fcntl.ioctl(sock, request, struct.pack("16sH2s4s8s", name, socket.AF_INET, b"\0\0",
                                                   socket.inet_aton(value), b"\0" * 8))


def call(method: str, path: str, *, source: str, body=None, token: str | None = None, headers=None,
         raw: bytes | None = None, host: str = NGINX_IP, port: int = 80):
    """One request from ``source``; returns (status, parsed body, headers, seconds)."""
    sent = {"Content-Type": "application/json", **PHONE, **(headers or {})}
    if token:
        sent["Authorization"] = f"Bearer {token}"
    data = raw if raw is not None else (json.dumps(body).encode() if body is not None else None)
    began = time.perf_counter()
    connection = http.client.HTTPConnection(host, port, timeout=120, source_address=(source, 0))
    try:
        connection.request(method, path, body=data, headers=sent)
        response = connection.getresponse()
        payload = response.read()
        status, reply_headers = response.status, {k.lower(): v for k, v in response.getheaders()}
    except OSError as error:
        return 0, str(error), {}, time.perf_counter() - began
    finally:
        connection.close()
    try:
        parsed = json.loads(payload) if payload else None
    except ValueError:
        parsed = payload[:200].decode("utf-8", "replace")
    return status, parsed, reply_headers, time.perf_counter() - began


def sign_in(account, source: str, platform: str = "android", **kwargs):
    return call("POST", "/api/auth/login", source=source, body={
        "email": account[0], "password": account[1], "platform": platform, "device_name": "flood"}, **kwargs)


def who_refused(reply) -> str:
    """'nginx' or 'api' for a 429, from the wording of its detail."""
    detail = reply[1].get("detail", "") if isinstance(reply[1], dict) else ""
    return "nginx" if detail.startswith("Too many requests. Wait a moment") else "api"


def tally(replies) -> dict:
    counts: dict[str, int] = {}
    for reply in replies:
        key = str(reply[0]) + (f" ({who_refused(reply)})" if reply[0] == 429 else "")
        counts[key] = counts.get(key, 0) + 1
    return dict(sorted(counts.items()))


class NormalUser:
    """The owner's phone at home: syncs, opens the day, looks at statistics."""

    def __init__(self, token: str) -> None:
        self.token, self.replies, self._stop = token, [], threading.Event()
        self._thread = threading.Thread(target=self._run, daemon=True)

    def _run(self) -> None:
        cursor = 0
        today = date.today().isoformat()
        while not self._stop.is_set():
            for method, path, body in (
                ("POST", "/api/sync", {"cursor": cursor, "changes": {}}),
                ("GET", f"/api/days/{today}", None),
                ("GET", f"/api/stats/habits?today={today}", None),
            ):
                reply = call(method, path, source=HOME_IP, token=self.token, body=body)
                self.replies.append((reply[0], reply[3], path))
                if path == "/api/sync" and reply[0] == 200:
                    cursor = reply[1]["cursor"]
            self._stop.wait(0.3)

    def __enter__(self):
        self._thread.start()
        return self

    def __exit__(self, *_):
        self._stop.set()
        self._thread.join()

    def report(self) -> dict:
        seconds = sorted(r[1] for r in self.replies)
        bad = [r for r in self.replies if r[0] != 200]
        return {
            "requests": len(self.replies),
            "refused_or_failed": len(bad),
            "statuses_not_200": tally((r[0], {}, {}, 0) for r in bad),
            "median_s": round(statistics.median(seconds), 3) if seconds else None,
            "p95_s": round(seconds[int(len(seconds) * 0.95) - 1], 3) if len(seconds) >= 20 else None,
            "max_s": round(seconds[-1], 3) if seconds else None,
        }


def parallel(jobs, workers: int) -> list:
    with ThreadPoolExecutor(workers) as pool:
        return list(pool.map(lambda job: job(), jobs))


def inside(command: str, args: list[str]) -> dict:
    owner_token = args[0] if args else ""
    if command == "setup":
        add_addresses([HOME_IP, *ATTACKER_IPS])
        deadline = time.time() + 120
        while call("GET", "/api/health", source=HOME_IP)[0] != 200:
            if time.time() > deadline:
                raise SystemExit("nginx/API never answered")
            time.sleep(1)
        tokens = {name: sign_in(account, HOME_IP)[1]["token"] for name, account in
                  (("owner", OWNER), ("friend", FRIEND), ("big", BIG))}
        # Only used straight against the API (capacity), so signed in there.
        tokens["load"] = [sign_in(a, HOME_IP, host=API_IP, port=8000)[1]["token"] for a in LOAD_ACCOUNTS]
        return tokens

    if command == "normal-use":
        return normal_use(owner_token, args[1])

    if command == "capacity":
        return capacity(json.loads(args[1]))

    user = NormalUser(owner_token)
    with user:
        time.sleep(1)
        result = attack(command, owner_token, args[1:])
        time.sleep(1)
    return {"attack": result, "normal_user": user.report()}


def attack(command: str, owner_token: str, args: list[str]) -> dict:
    source = ATTACKER_IPS[0]
    if command == "emails":
        replies = [sign_in((f"guess{i}@example.com", "Password1"), source) for i in range(20)]
        return {"statuses_in_order": [r[0] for r in replies], "tally": tally(replies)}

    if command == "addresses":
        replies = [sign_in((OWNER[0], f"guess {i}"), ip) for i, ip in enumerate(ATTACKER_IPS[1:51])]
        # The owner, at home, signs in with the right password right afterwards.
        owner = sign_in(OWNER, HOME_IP)
        return {"statuses_in_order": [r[0] for r in replies], "tally": tally(replies),
                "owner_signs_in_at_home": owner[0]}

    if command == "password":
        replies = [call("POST", "/api/auth/password", source=ATTACKER_IPS[51], token=owner_token,
                        body={"current_password": f"guess {i}", "new_password": "a new password 1"})
                   for i in range(8)]
        return {"statuses_in_order": [r[0] for r in replies], "tally": tally(replies),
                "last_reply": replies[-1][1], "retry_after": replies[-1][2].get("retry-after")}

    if command == "simultaneous":
        barrier = threading.Barrier(40)

        def one():
            barrier.wait()
            return sign_in((FRIEND[0], "wrong password"), ATTACKER_IPS[52])

        replies = parallel([one] * 40, 40)
        return {"tally": tally(replies), "slowest_s": round(max(r[3] for r in replies), 2)}

    if command == "huge-upload":
        start = (date.today() - timedelta(days=30)).isoformat()
        now = int(time.time() * 1000)

        def rows(n: int, description: str) -> list[dict]:
            return [{"id": str(uuid.uuid4()), "name": f"Flood {i}", "kind": "check", "description": description,
                     "schedule": [{"start": start, "weekdays": 127}], "start_date": start, "updated_at": now}
                    for i in range(n)]

        huge = json.dumps({"cursor": 0, "changes": {"habits": rows(25_000, "")}}).encode()
        reply = call("POST", "/api/sync", source=ATTACKER_IPS[53], token=args[0], raw=huge)
        # What the phone really sends at most: 500 rows, about 512 KB.
        real = json.dumps({"cursor": 0, "changes": {"habits": rows(250, "d" * 1900)}}).encode()
        real_reply = call("POST", "/api/sync", source=ATTACKER_IPS[53], token=args[0], raw=real)
        return {"huge_bytes": len(huge), "huge_status": huge_status(reply), "huge_seconds": round(reply[3], 2),
                "real_bytes": len(real), "real_status": real_reply[0]}

    if command == "spoofing":
        def seen(source: str, fake: str, direct: bool) -> str:
            where = {"host": API_IP, "port": 8000} if direct else {}
            token = sign_in(FRIEND, source, platform="other", headers={"X-Forwarded-For": fake}, **where)[1]["token"]
            sessions = call("GET", "/api/auth/sessions", source=source, token=token, **where)[1]
            return next(s["ip"] for s in sessions if s["current"])

        via_nginx = seen(ATTACKER_IPS[54], "198.51.100.77", direct=False)
        direct = seen(ATTACKER_IPS[55], "198.51.100.78", direct=True)
        # Getting around the per-address sign-in limit by claiming a new address each time.
        rotating = [sign_in((f"spray{i}@example.com", "Password1"), ATTACKER_IPS[56], host=API_IP, port=8000,
                            headers={"X-Forwarded-For": f"203.0.113.{i}"}) for i in range(30)]
        return {"through_nginx_claiming_198.51.100.77_recorded_as": via_nginx,
                "straight_to_api_claiming_198.51.100.78_recorded_as": direct,
                "30_sign_ins_each_claiming_a_new_address": tally(rotating)}

    if command == "flood":
        began = time.perf_counter()
        replies = parallel([lambda: call("GET", "/api/habits", source=ATTACKER_IPS[57], token=args[0])] * 2000, 50)
        return {"tally": tally(replies), "seconds": round(time.perf_counter() - began, 1)}

    if command == "heavy":
        big_token = args[0]
        asked = itertools.count()
        lock = threading.Lock()
        replies: list = []
        stop = time.time() + 30

        def worker():
            while time.time() < stop:
                with lock:
                    day = (date.today() - timedelta(days=next(asked) % 3000)).isoformat()
                replies.append(call("GET", f"/api/stats/habits?today={day}", source=ATTACKER_IPS[58], token=big_token))

        parallel([worker] * 4, 4)
        computed = [r for r in replies if r[0] == 200]
        return {"tally": tally(replies), "computed": len(computed),
                "median_computing_s": round(statistics.median(r[3] for r in computed), 2) if computed else None}

    if command == "exports":
        replies: list = []
        stop = time.time() + 20

        def downloader():
            while time.time() < stop:
                replies.append(call("GET", "/api/export", source=ATTACKER_IPS[59], token=args[0]))

        parallel([downloader] * 4, 4)
        done = [r for r in replies if r[0] == 200]
        return {"tally": tally(replies), "exports_made": len(done),
                "export_mb": round(len(json.dumps(done[0][1])) / 2**20, 1) if done else None,
                "median_s": round(statistics.median(r[3] for r in done), 2) if done else None}
    raise SystemExit(f"unknown attack {command}")


def huge_status(reply) -> str:
    detail = reply[1].get("detail") if isinstance(reply[1], dict) else reply[1]
    text = detail if isinstance(detail, str) else json.dumps(detail)[:120]
    return f"{reply[0]} {text[:120]}"


def normal_use(owner_token: str, big_token: str) -> dict:
    today = date.today()
    # A phone back after a week offline: a week of entries for its 30 habits.
    habits = call("GET", "/api/habits", source=HOME_IP, token=owner_token)[1]
    now = int(time.time() * 1000)
    week = [{"habit_id": h["id"], "day": (today - timedelta(days=d)).isoformat(), "value": 100, "updated_at": now}
            for h in habits for d in range(7)]
    notes = [{"day": (today - timedelta(days=d)).isoformat(), "note": "offline day", "updated_at": now}
             for d in range(7)]
    replies, cursor, more, began = [], 0, True, time.perf_counter()
    uploads = [week[i:i + 500] for i in range(0, len(week), 500)]
    while uploads or more:
        changes = {"entries": uploads.pop(0)} if uploads else {}
        if not uploads and notes:
            changes["day_notes"], notes = notes, []
        reply = call("POST", "/api/sync", source=HOME_IP, token=owner_token, body={"cursor": cursor, "changes": changes})
        replies.append(reply)
        if reply[0] != 200:
            break
        cursor, more = reply[1]["cursor"], reply[1]["more"]
    week_offline = {"rows_sent": len(week) + 7, "requests": len(replies), "tally": tally(replies),
                    "seconds": round(time.perf_counter() - began, 2)}

    # A 300-habit account's first sync on a new phone: every page, one after another.
    replies, cursor, more, rows, began = [], 0, True, 0, time.perf_counter()
    while more:
        reply = call("POST", "/api/sync", source=HOME_IP, token=big_token, body={"cursor": cursor, "changes": {}})
        replies.append(reply)
        if reply[0] != 200:
            break
        cursor, more = reply[1]["cursor"], reply[1]["more"]
        rows += sum(len(v) for v in reply[1]["changes"].values())
    took = time.perf_counter() - began
    first_sync = {"rows": rows, "requests": len(replies), "tally": tally(replies), "seconds": round(took, 1),
                  "requests_per_second": round(len(replies) / took, 1)}

    # A web page load: about 24 requests at once (measured with the browser test).
    paths = [f"/api/days/{(today - timedelta(days=d)).isoformat()}" for d in range(16)] + [
        "/api/habits", "/api/categories", "/api/auth/me", f"/api/stats/habits?today={today}",
        f"/api/stats/scores?start={today - timedelta(days=59)}&end={today}",
        f"/api/stats/scores?start={today - timedelta(days=364)}&end={today}",
        f"/api/stats/scores?start={today.replace(day=1)}&end={today}", "/api/auth/sessions"]
    burst = parallel([lambda p=p: call("GET", p, source=HOME_IP, token=owner_token) for p in paths], 24)
    return {"week_offline_sync": week_offline, "first_sync_300_habits": first_sync,
            "page_load_24_at_once": {"tally": tally(burst), "slowest_s": round(max(r[3] for r in burst), 2)}}


def capacity(tokens: list[str]) -> dict:
    """Light requests from 8 accounts, 16 at a time, straight to the API, for 15 s."""
    today = date.today().isoformat()
    replies: list = []
    stop = time.time() + 15

    def worker(token: str):
        while time.time() < stop:
            replies.append(call("GET", f"/api/days/{today}", source=HOME_IP, token=token, host=API_IP, port=8000))

    parallel([lambda t=t: worker(t) for t in tokens * 2], 16)
    seconds = sorted(r[3] for r in replies)
    return {"requests_per_second": round(len(replies) / 15, 1), "tally": tally(replies),
            "median_s": round(statistics.median(seconds), 3), "p95_s": round(seconds[int(len(seconds) * 0.95)], 3)}


# ======================================================================
# On this PC: build, start, run, compare
# ======================================================================


def run(*args: str, input: bytes | None = None, check: bool = True) -> subprocess.CompletedProcess:
    result = subprocess.run(args, input=input, capture_output=True)
    if check and result.returncode != 0:
        print(result.stdout.decode("utf-8", "replace"), result.stderr.decode("utf-8", "replace"), sep="\n")
        raise SystemExit(f"failed: {' '.join(args[:6])}")
    return result


def out(*args: str, input: bytes | None = None) -> str:
    return run(*args, input=input).stdout.decode("utf-8", "replace").strip()


def say(message: str) -> None:
    print(f"\n=== {message}", flush=True)


def cleanup() -> None:
    run("docker", "rm", "-fv", PG, API, NGINX, CLIENT, check=False)
    run("docker", "network", "rm", NETWORK, check=False)


def build(version: str) -> str:
    image = f"habits-flood-api:{version}"
    if version == "after":
        run("docker", "build", "-q", "-t", image, str(ROOT / "backend"))
    else:
        context = run("git", "-C", str(ROOT), "archive", "--format=tar", "main:backend").stdout
        run("docker", "build", "-q", "-t", image, "-", input=context)
    return image


def plain_http(site: str) -> str:
    """The site's HTTPS server block as plain http on port 80, so the attacks
    need no certificate: certbot's lines and the http-to-https redirect go,
    everything else (limits, headers) stays. A file without them is kept."""
    blocks = site.split("\nserver {")
    kept = blocks[0] + "\nserver {" + blocks[1] if len(blocks) > 1 else site
    lines = [line for line in kept.splitlines() if "# managed by Certbot" not in line]
    if not any(line.strip().startswith("listen ") for line in lines):
        at = next(i for i, line in enumerate(lines) if line.startswith("server {"))
        lines.insert(at + 1, "    listen 80;")
    return "\n".join(lines) + "\n"


def nginx_files(version: str, folder: Path) -> list[str]:
    """The nginx files of "main" (before) or of this tree (after), as plain
    http, pointed at the containers instead of 127.0.0.1."""
    def fix(text: str) -> str:
        return text.replace("127.0.0.1:18000", f"{API_IP}:8000").replace("127.0.0.1:13000", f"{SUBNET}.30:3000")

    def source(name: str) -> str | None:
        if version == "after":
            path = ROOT / "deploy" / name
            return path.read_text(encoding="utf-8") if path.exists() else None
        shown = run("git", "-C", str(ROOT), "show", f"main:deploy/{name}", check=False)
        return shown.stdout.decode() if shown.returncode == 0 else None

    files = {"conf.d/00-habits-limits.conf": "nginx-habits-limits.conf",
             "conf.d/01-habits-upstreams.conf": "nginx-habits-upstreams.conf",
             "conf.d/default.conf": "nginx-habits.conf",
             "snippets/habits-api.conf": "nginx-habits-api.conf",
             "snippets/habits-headers.conf": "nginx-habits-headers.conf"}
    texts = {target: text for target, name in files.items() if (text := source(name)) is not None}
    texts["conf.d/default.conf"] = plain_http(texts["conf.d/default.conf"])
    mounts = []
    for target, text in texts.items():
        path = folder / target.replace("/", "_")
        path.write_text(fix(text), encoding="utf-8", newline="\n")
        mounts += ["-v", f"{path}:/etc/nginx/{target}:ro"]
    return mounts


def psql(sql: str) -> str:
    return out("docker", "exec", "-i", PG, "psql", "-U", "habits", "-d", "habits", "-v", "ON_ERROR_STOP=1", "-Atq",
               input=sql.encode())


def seed(version: str, image: str) -> None:
    for account in (OWNER, FRIEND, BIG, *LOAD_ACCOUNTS):
        run("docker", "run", "--rm", "--network", NETWORK, *database_env(version), image,
            "python", "-m", "app.cli", "create-user", "--email", account[0], "--password", account[1])

    def fill(email: str, habits: int, days: int) -> None:
        # Straight into the tables (fast); the same shape the API writes.
        psql(f"""
        WITH u AS (SELECT id FROM users WHERE email = '{email}')
        INSERT INTO habits (id, user_id, name, description, kind, weight, schedule, color, position,
                            start_date, updated_at, rev, deleted)
        SELECT gen_random_uuid(), u.id, 'Habit ' || g, '', (ARRAY['check','percent','avoid'])[1 + g % 3], 1 + g % 3,
               jsonb_build_array(jsonb_build_object('start', (current_date - {days})::text,
                                                    'weekdays', CASE WHEN g % 2 = 0 THEN 127 ELSE 21 END)),
               'blue', g, current_date - {days}, 1700000000000, g, false
        FROM u, generate_series(1, {habits}) g;
        INSERT INTO entries (habit_id, day, user_id, value, note, updated_at, rev, deleted)
        SELECT h.id, current_date - d - 7, h.user_id, CASE WHEN h.kind = 'percent' THEN 60 ELSE 100 END, '',
               1700000000000, {habits} + row_number() OVER (), false
        FROM habits h, generate_series(0, {days} - 8) d
        WHERE h.user_id = (SELECT id FROM users WHERE email = '{email}') AND (h.position + d) % 4 <> 0;
        UPDATE users SET rev = (SELECT coalesce(max(rev), {habits}) FROM entries
                                WHERE user_id = users.id) WHERE email = '{email}';
        """)

    fill(OWNER[0], 30, 365)
    fill(BIG[0], 300, 1200)
    for account in LOAD_ACCOUNTS:
        fill(account[0], 20, 120)
    counts = psql(f"SELECT count(*) FROM entries WHERE user_id = (SELECT id FROM users WHERE email = '{BIG[0]}')")
    print(f"  seeded: the owner (30 habits, a year), a 300-habit account ({counts} entries), 8 small accounts")


def start(version: str, image: str, workers: int, folder: Path) -> None:
    cleanup()
    run("docker", "network", "create", *LABEL, "--subnet", f"{SUBNET}.0/24", "--gateway", f"{SUBNET}.1", NETWORK)
    run("docker", "run", "-d", *LABEL, "--name", PG, "--network", NETWORK, "--ip", PG_IP, "--cpuset-cpus", SERVER_CPUS,
        "-e", "POSTGRES_USER=habits", "-e", "POSTGRES_PASSWORD=habits", "-e", "POSTGRES_DB=habits",
        "-e", "POSTGRES_INITDB_ARGS=--locale-provider=builtin --builtin-locale=C.UTF-8",
        "--tmpfs", "/var/lib/postgresql", pg_image())
    deadline = time.time() + 60
    while run("docker", "exec", PG, "pg_isready", "-h", "127.0.0.1", "-U", "habits", check=False).returncode:
        if time.time() > deadline:
            raise SystemExit("PostgreSQL did not start")
        time.sleep(1)
    # The deploy's migrate step: the roles, then the migrations as the owner.
    passwords = [arg for role, password in PASSWORDS.items()
                 for arg in ("-e", f"DB_{role.removeprefix('habits_').upper()}_PASSWORD={password}")]
    run("docker", "run", "--rm", "--network", NETWORK, "-e", f"HABITS_ADMIN_DATABASE_URL={DATABASE_URL}",
        *passwords, "-e", f"HABITS_OWNER_DATABASE_URL={login('habits_owner')}",
        image, "sh", "-c", "python -m app.db_roles && exec python -m alembic upgrade head")
    seed(version, image)
    start_api(version, image, workers, {})
    run("docker", "run", "-d", *LABEL, "--name", NGINX, "--network", NETWORK, "--ip", NGINX_IP,
        "--cpuset-cpus", SERVER_CPUS,
        *nginx_files(version, folder), nginx_image())
    run("docker", "run", "-d", *LABEL, "--name", CLIENT, "--network", NETWORK, "--ip", CLIENT_IP,
        "--cpuset-cpus", CLIENT_CPUS,
        "--user", "0", "--cap-add", "NET_ADMIN", "-v", f"{ROOT / 'scripts'}:/flood:ro",
        "--entrypoint", "sleep", build("after") if version == "before" else image, "infinity")


def start_api(version: str, image: str, workers: int, extra_env: dict) -> None:
    """Like production (deploy/docker-compose.yml): read-only, no capabilities, memory limit."""
    env = [*database_env(version), "-e", f"WEB_CONCURRENCY={workers}",
           "-e", f"FORWARDED_ALLOW_IPS={NGINX_IP}"]  # nginx's address here
    for name, value in extra_env.items():
        env += ["-e", f"{name}={value}"]
    run("docker", "run", "-d", *LABEL, "--name", API, "--network", NETWORK, "--ip", API_IP,
        "--cpuset-cpus", SERVER_CPUS,
        "--read-only", "--tmpfs", "/tmp", "--cap-drop", "ALL", "--security-opt", "no-new-privileges:true",
        "--memory", "768m", "--pids-limit", "200", *env, image)


def inside_client(*args: str) -> dict:
    text = out("docker", "exec", CLIENT, "python", "/flood/test_flood.py", "--inside", *args)
    return json.loads(text.splitlines()[-1])


def memory_peak() -> int:
    """The API container's highest memory use so far, in MB (cgroup v2)."""
    text = run("docker", "exec", API, "cat", "/sys/fs/cgroup/memory.peak", check=False).stdout.decode().strip()
    return round(int(text) / 2**20) if text.isdigit() else -1


class MemoryWatch:
    """Samples the API processes' own memory (cgroup "anon", without the file
    cache that memory.peak also counts) during an attack; keeps the highest."""

    def __init__(self) -> None:
        self.highest_mb = 0
        self._stop = threading.Event()
        self._thread = threading.Thread(target=self._run, daemon=True)

    def _run(self) -> None:
        while not self._stop.is_set():
            text = run("docker", "exec", API, "cat", "/sys/fs/cgroup/memory.stat", check=False).stdout.decode()
            for line in text.splitlines():
                if line.startswith("anon "):
                    self.highest_mb = max(self.highest_mb, round(int(line.split()[1]) / 2**20))
            self._stop.wait(0.3)

    def __enter__(self):
        self._thread.start()
        return self

    def __exit__(self, *_):
        self._stop.set()
        self._thread.join()


def oom_kills() -> int:
    """How many of the API container's processes the kernel killed for memory (cgroup v2)."""
    text = run("docker", "exec", API, "cat", "/sys/fs/cgroup/memory.events", check=False).stdout.decode()
    return next((int(line.split()[1]) for line in text.splitlines() if line.startswith("oom_kill ")), -1)


def run_version(version: str, folder: Path) -> dict:
    say(f"{version}: building and starting the stack")
    image = build(version)
    workers = 2  # both run two processes, as production has since prompt 4
    start(version, image, workers, folder)
    tokens = inside_client("setup")
    owner, friend, big = tokens["owner"], tokens["friend"], tokens["big"]
    results: dict = {}
    say(f"{version}: normal use")
    results["normal use"] = inside_client("normal-use", owner, big)
    print(json.dumps(results["normal use"], indent=2))
    plan = [("emails", []), ("addresses", []), ("password", []), ("simultaneous", []),
            ("huge-upload", [friend]), ("spoofing", []), ("flood", [friend]), ("heavy", [big]), ("exports", [big])]
    for name, extra in plan:
        say(f"{version}: {name}")
        psql("DELETE FROM rate_limits")  # each attack on its own, not after the previous one
        before_mb = memory_peak()
        with MemoryWatch() as watch:
            results[name] = inside_client(name, owner, *extra)
        results[name]["attack"]["api_memory_peak_mb"] = {"before": before_mb, "after": memory_peak()}
        results[name]["attack"]["api_processes_memory_highest_mb"] = watch.highest_mb
        results[name]["attack"]["api_processes_killed_for_memory_so_far"] = oom_kills()
        print(json.dumps(results[name], indent=2))
    say(f"{version}: API capacity (light requests from 8 accounts, ceilings lifted), 1 and 2 processes")
    no_ceilings = {"HABITS_ACCOUNT_REQUESTS_PER_MINUTE": "1000000"}
    results["capacity"] = {}
    for n in (2, 1):
        restart_api(version, image, n, no_ceilings)
        results["capacity"][f"{n} process(es)"] = inside_client("capacity", owner, json.dumps(tokens["load"]))
    print(json.dumps(results["capacity"], indent=2))
    if version == "after":
        say("after, with ONE process: the heavy attack again, for comparison")
        psql("DELETE FROM rate_limits")
        restart_api(version, image, 1, {})
        results["heavy, one process"] = inside_client("heavy", owner, big)
        print(json.dumps(results["heavy, one process"], indent=2))
    return results


def restart_api(version: str, image: str, workers: int, extra_env: dict) -> None:
    run("docker", "rm", "-fv", API)
    start_api(version, image, workers, extra_env)
    deadline = time.time() + 60
    while run("docker", "exec", API, "python", "-c",
              "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8000/api/health', timeout=2)",
              check=False).returncode:
        if time.time() > deadline:
            raise SystemExit("the API did not start")
        time.sleep(1)


def main() -> int:
    if len(sys.argv) > 2 and sys.argv[1] == "--inside":
        print(json.dumps(inside(sys.argv[2], sys.argv[3:])))
        return 0
    # Docker's messages can hold characters Windows' default encoding for
    # output sent to a file can't write.
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--only", choices=["before", "after"])
    parser.add_argument("--keep", action="store_true", help="leave the last stack running")
    options = parser.parse_args()
    run("docker", "pull", "-q", nginx_image())
    run("docker", "pull", "-q", pg_image())
    started = time.time()
    report: dict = {}
    with tempfile.TemporaryDirectory(prefix="flood-") as folder:
        try:
            for version in ("before", "after"):
                if options.only in (None, version):
                    report[version] = run_version(version, Path(folder))
        finally:
            if not options.keep:
                cleanup()
    path = Path(tempfile.gettempdir()) / "habits-flood-report.json"
    path.write_text(json.dumps(report, indent=2), encoding="utf-8")
    say(f"done in {(time.time() - started) / 60:.1f} min; full results in {path}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
