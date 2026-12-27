"""A copy of the production stack on this PC, for the load test and the attack pass.

    backend/.venv/Scripts/python scripts/launch_stack.py up [--skip-build] [--accounts N]
    backend/.venv/Scripts/python scripts/launch_stack.py down

scripts/test_load.py and scripts/test_attacks.py start it themselves. Never
point either at the live site: everything here talks to containers made here.

A throwaway "server" (Docker in Docker, like the rehearsal's) held to two CPU
cores and 8 GB of memory, like the VPS (the clients and MinIO get cores 2 to
11, or to the last one Docker has, so Docker needs at least 3), runs
deploy/docker-compose.yml with this tree's images (the production memory limits
come from that file) and a .env made by deploy/setup-server.sh. nginx 1.24 (the
server's version) runs on that server with the repo's four files, installed by deploy/nginx-install.sh
with a throwaway certificate where certbot keeps the real one, in front of
127.0.0.1:18000 and :13000, exactly as on the VPS: HTTPS, the limits, the
headers, the request ids. MinIO stands in for Backblaze, so the backups run
(and use the server's CPU) as in production.

The one difference from production: docker-compose.override.yml makes the
api write its emails to ~/habit-tracker/mail instead of sending them (the
production image only sends over TLS, to a real provider); the attack pass
reads the links from there.

Clients reach the site at https://web.habitspen.com through the
server's address on the Docker network "launch" (SERVER_IP). The client
container (LOADGEN, outside the server's two cores) gives itself many
addresses on that network (CLIENT_IPS), so nginx sees each visitor's own
address, as it would on the internet. k6 shares its network.

seed() fills the database straight through SQL (fast; the same rows the API
writes) and writes accounts.json to the scratch folder: each account's
habits, a browser session and a phone session (tokens made here, stored
hashed like real ones), and its password.
"""

import argparse
import functools
import hashlib
import json
import random
import secrets
import subprocess
import sys
import tempfile
import time
import uuid
from datetime import date, datetime, timedelta, timezone
from pathlib import Path

from test_nginx import OPTIONS_SSL
from tool_images import tool_image

ROOT = Path(__file__).resolve().parent.parent
SITE_DOMAIN = "habitspen.com"
DOMAIN = "web.habitspen.com"
REGISTRY = "ghcr.io/habitspen/habitspen"
TAG = "launch"
NETWORK = "launch"
SERVER, MINIO, LOADGEN = "launch-server", "launch-minio", "launch-loadgen"
# On what this script makes. It removes its containers with their volumes
# (docker rm -fv): Docker in Docker and MinIO each leave a volume otherwise.
LABEL = ("--label", "project=habit-tracker")
SERVER_IP, MINIO_IP, LOADGEN_IP = "10.77.0.10", "10.77.0.20", "10.77.0.50"
# The visitors' own addresses, on the client container.
CLIENT_IPS = [f"10.77.{1 + n // 250}.{1 + n % 250}" for n in range(500)]
# Two cores for the server (like the VPS); the clients and MinIO elsewhere (client_cpus).
SERVER_CPUS, SERVER_MEMORY = "0,1", "8g"
LAST_CLIENT_CPU = 11
BUCKET, BACKUP_KEY, BACKUP_SECRET = "habits-backups", "habits-backup-key", "backup-secret-0123456789"
ADMIN, ADMIN_SECRET = "admin", "admin-secret-0123456789"
SCRATCH = Path(tempfile.gettempdir()) / "habits-launch"
PASSWORD = "launch test password 1"
WEB_VERSION, PHONE_VERSION = "web/2.0.0", "android/4.0.0+19"

OVERRIDE = """# scripts/launch_stack.py only: emails go to a folder instead of a provider.
services:
  api-blue:
    environment:
      HABITS_MAIL_FOLDER: /mail
    volumes:
      - ./mail:/mail
"""


def say(message: str) -> None:
    print(f"\n=== {message}", flush=True)


def run(*args: str, input: str | bytes | None = None, check: bool = True) -> subprocess.CompletedProcess:
    """A command on this PC. Text in and out goes through as bytes, so
    Windows never turns the scripts' line endings into CRLF."""
    binary = isinstance(input, bytes)
    data = input.encode() if isinstance(input, str) else input
    result = subprocess.run(args, input=data, capture_output=True)
    if not binary:
        result.stdout = result.stdout.decode("utf-8", "replace")
        result.stderr = result.stderr.decode("utf-8", "replace")
    if check and result.returncode != 0:
        print(result.stdout, result.stderr, sep="\n")
        raise SystemExit(f"failed: {' '.join(str(a) for a in args[:8])}")
    return result


@functools.cache
def client_cpus() -> str:
    """The cores of the clients and MinIO: 2 to 11, or fewer where Docker has fewer."""
    count = int(run("docker", "info", "--format", "{{.NCPU}}").stdout.strip())
    if count < 3:
        raise SystemExit(f"Docker has {count} CPUs; this needs at least 3 (2 for the server, 1 for the clients)")
    return f"2-{min(count - 1, LAST_CLIENT_CPU)}"


def srv(command: str, input: str | bytes | None = None, check: bool = True) -> subprocess.CompletedProcess:
    """A shell command on the server, as the deploy user."""
    return run("docker", "exec", "-i", "-u", "deploy", "-w", "/home/deploy", "-e", "HOME=/home/deploy",
               SERVER, "bash", "-c", command, input=input, check=check)


def as_root(command: str, input: str | bytes | None = None, check: bool = True) -> subprocess.CompletedProcess:
    return run("docker", "exec", "-i", SERVER, "bash", "-c", command, input=input, check=check)


def compose(arguments: str, input: str | None = None, check: bool = True) -> subprocess.CompletedProcess:
    return srv(f"cd habit-tracker && docker compose {arguments}", input=input, check=check)


def psql(sql: str, check: bool = True) -> str:
    """SQL as the database's superuser (it sees every account)."""
    return compose("exec -T postgres psql -U habits -d habits -v ON_ERROR_STOP=1 -Atq", input=sql,
                   check=check).stdout.strip()


def env_value(name: str) -> str:
    return srv(f"grep '^{name}=' habit-tracker/.env | tail -n1 | cut -d= -f2-", check=False).stdout.strip()


def set_env(name: str, value: str) -> None:
    srv(f"cd habit-tracker && {{ grep -v '^{name}=' .env; echo '{name}={value}'; }} > .env.new && mv .env.new .env")


def image(name: str) -> str:
    return f"{REGISTRY}-{name}:{TAG}"


# ---------------------------------------------------------------- start


def build(skip: bool) -> None:
    if skip:
        say("Using the images built earlier (--skip-build)")
    else:
        say("Building the server, web app and database images from this tree")
        run("docker", "build", "-q", "-t", image("api"), str(ROOT / "backend"))
        run("docker", "build", "-q", "-t", image("web"), str(ROOT / "frontends" / "browser"))
        run("docker", "build", "-q", "-t", image("postgres"), str(ROOT / "deploy" / "postgres"))
    for tool in ("nginx", "minio", "dind"):
        run("docker", "pull", "-q", tool_image(tool))


def start_minio() -> None:
    say("MinIO in place of Backblaze B2 (outside the server's two cores)")
    run("docker", "run", "-d", *LABEL, "--name", MINIO, "--network", NETWORK, "--ip", MINIO_IP,
        "--cpuset-cpus", client_cpus(), "-e", f"MINIO_ROOT_USER={ADMIN}", "-e", f"MINIO_ROOT_PASSWORD={ADMIN_SECRET}",
        tool_image("minio"), "server", "/data")

    def mc(*args: str) -> subprocess.CompletedProcess:
        return run("docker", "exec", MINIO, "mc", *args)

    for _ in range(30):
        if run("docker", "exec", MINIO, "mc", "alias", "set", "local", "http://127.0.0.1:9000", ADMIN, ADMIN_SECRET,
               check=False).returncode == 0:
            break
        time.sleep(1)
    mc("mb", "--with-lock", f"local/{BUCKET}")
    mc("retention", "set", "--default", "GOVERNANCE", "30d", f"local/{BUCKET}")
    policy = json.dumps({"Version": "2012-10-17", "Statement": [
        {"Effect": "Allow", "Action": ["s3:ListBucket", "s3:GetBucketLocation"], "Resource": [f"arn:aws:s3:::{BUCKET}"]},
        {"Effect": "Allow", "Action": ["s3:GetObject", "s3:PutObject"], "Resource": [f"arn:aws:s3:::{BUCKET}/*"]},
    ]})
    run("docker", "exec", "-i", MINIO, "sh", "-c", "cat > /tmp/policy.json", input=policy)
    mc("admin", "user", "add", "local", BACKUP_KEY, BACKUP_SECRET)
    mc("admin", "policy", "create", "local", "backup-no-delete", "/tmp/policy.json")
    mc("admin", "policy", "attach", "local", "backup-no-delete", "--user", BACKUP_KEY)


def start_server() -> None:
    say(f"The server: Docker in Docker on cores {SERVER_CPUS} with {SERVER_MEMORY} of memory, like the VPS")
    run("docker", "run", "-d", *LABEL, "--privileged", "--name", SERVER, "--network", NETWORK, "--ip", SERVER_IP,
        "--cpuset-cpus", SERVER_CPUS, "--memory", SERVER_MEMORY, "-e", "DOCKER_TLS_CERTDIR=", tool_image("dind"))
    for _ in range(60):
        if run("docker", "exec", SERVER, "docker", "info", check=False).returncode == 0:
            break
        time.sleep(1)
    # sh: bash comes with these packages.
    run("docker", "exec", SERVER, "sh", "-c",
        "apk add --no-cache bash curl coreutils findutils grep python3 >/dev/null"
        " && (addgroup docker 2>/dev/null || true) && adduser -D -u 1000 -s /bin/bash deploy"
        " && addgroup deploy docker && chgrp docker /var/run/docker.sock && chmod 660 /var/run/docker.sock")
    images = [image("api"), image("web"), image("postgres"), tool_image("nginx")]
    saver = subprocess.Popen(["docker", "save", *images], stdout=subprocess.PIPE)
    subprocess.run(["docker", "exec", "-i", SERVER, "docker", "load", "-q"], stdin=saver.stdout, check=True,
                   capture_output=True)
    saver.wait()


def healthy() -> bool:
    return srv("curl -fsS -o /dev/null 127.0.0.1:18000/api/health && curl -fsS -o /dev/null 127.0.0.1:13000/login",
               check=False).returncode == 0


def start_stack() -> None:
    say("The production compose file, with a .env made by setup-server.sh")
    srv("mkdir -p habit-tracker && cat > habit-tracker/docker-compose.yml",
        input=(ROOT / "deploy" / "docker-compose.yml").read_bytes().replace(b"\r\n", b"\n"))
    srv("cat > habit-tracker/docker-compose.override.yml", input=OVERRIDE)
    srv("bash -s", input=(ROOT / "deploy" / "setup-server.sh").read_bytes().replace(b"\r\n", b"\n"))
    for name, value in (("IMAGE_TAG", TAG), ("BACKUP_S3_ENDPOINT", f"http://{MINIO_IP}:9000"),
                        ("BACKUP_S3_REGION", "us-east-1"), ("BACKUP_S3_BUCKET", BUCKET),
                        ("BACKUP_S3_KEY_ID", BACKUP_KEY), ("BACKUP_S3_SECRET", BACKUP_SECRET),
                        ("HABITS_MAIL_PROVIDER", "folder")):
        set_env(name, value)
    srv("mkdir -p habit-tracker/mail")
    # What remote-deploy.sh does: the database, the migrate step, then the rest.
    compose("up -d --quiet-pull postgres </dev/null")
    compose("--profile deploy run --rm -T migrate </dev/null 2>&1")
    compose("up -d --quiet-pull </dev/null")
    for _ in range(90):
        if healthy():
            break
        time.sleep(2)
    else:
        print(compose("ps -a", check=False).stdout)
        raise SystemExit("the stack never answered")


def start_nginx() -> None:
    say("nginx 1.24 on the server, the repo's files installed by nginx-install.sh")
    nginx = tool_image("nginx")
    as_root(f"docker run -d --name nginx --network host {nginx}")

    def write(path: str, data: str | bytes) -> None:
        as_root(f"docker exec -i nginx sh -c 'cat > {path}'", input=data)

    # Laid out like Ubuntu's nginx (test_nginx.py does the same), with a
    # throwaway certificate where certbot keeps the real one.
    as_root("docker exec -i nginx bash -s", input=(
        "set -e; sed -i 's|include /etc/nginx/conf.d/\\*.conf;|&\\n    include /etc/nginx/sites-enabled/*;|' "
        "/etc/nginx/nginx.conf; "
        f"mkdir -p /etc/letsencrypt/live/{SITE_DOMAIN} /etc/letsencrypt/live/{DOMAIN} /install; cd /etc/letsencrypt; "
        f"openssl req -x509 -newkey rsa:2048 -nodes -days 7 -subj /CN={SITE_DOMAIN} "
        f"-keyout live/{SITE_DOMAIN}/privkey.pem -out live/{SITE_DOMAIN}/fullchain.pem 2>/dev/null; "
        f"openssl req -x509 -newkey rsa:2048 -nodes -days 7 -subj /CN={DOMAIN} "
        f"-keyout live/{DOMAIN}/privkey.pem -out live/{DOMAIN}/fullchain.pem 2>/dev/null; "
        "openssl dhparam -dsaparam -out ssl-dhparams.pem 2048 2>/dev/null; nginx -s reload\n"))
    write("/etc/letsencrypt/options-ssl-nginx.conf", OPTIONS_SSL)
    for name in ("nginx-install.sh", "nginx-habits.conf", "nginx-habits-headers.conf", "nginx-habits-api.conf",
                 "nginx-habits-limits.conf", "nginx-habits-upstreams.conf"):
        write(f"/install/{name}", (ROOT / "deploy" / name).read_bytes().replace(b"\r\n", b"\n"))
    result = as_root("docker exec nginx bash /install/nginx-install.sh", check=False)
    if result.returncode != 0 or "test is successful" not in result.stdout + result.stderr:
        print(result.stdout, result.stderr)
        raise SystemExit("nginx-install.sh failed")


# ---------------------------------------------------------------- data


def seed(accounts: int, sign_in_accounts: int = 50) -> list[dict]:
    """``accounts`` people with realistic data (5 to 30 habits, up to a year of
    history), a browser and a phone signed in; and accounts only used to sign
    in and out (so sign-ins never push the others' sessions out)."""
    say(f"Seeding {accounts} accounts with habits and history, plus {sign_in_accounts} for signing in")
    hashed = srv(f"docker run --rm {image('api')} python -c "
                 f"\"from app.security import hash_password; print(hash_password('{PASSWORD}'))\"").stdout.strip()
    rng = random.Random(10)
    now = int(time.time() * 1000)
    today = datetime.now(timezone.utc).date()
    people: list[dict] = []
    user_rows, session_rows, habit_rows = [], [], []
    for n in range(accounts + sign_in_accounts):
        email = f"user{n}@example.com"
        user_rows.append(f'{email},"{hashed}",Person {n},{now - 400 * 86_400_000}')
        person = {"email": email, "password": PASSWORD, "signs_in_only": n >= accounts, "habits": []}
        if n < accounts:
            for platform in ("web", "android"):
                token = secrets.token_urlsafe(32)
                person[f"{platform}_token"] = token
                session_rows.append(f"{uuid.uuid4()},{email},{hashlib.sha256(token.encode()).hexdigest()},"
                                    f"load {platform},{platform},{now},{now},{now + 14 * 86_400_000}")
            started = today - timedelta(days=rng.choice((30, 90, 180, 365)))
            for position in range(rng.randint(5, 30)):
                kind = rng.choice(("check", "check", "percent", "avoid"))
                habit_id = str(uuid.uuid4())
                weekdays = rng.choice((127, 127, 127, 31, 21, 96))
                person["habits"].append({"id": habit_id, "kind": kind})
                schedule = json.dumps([{"start": started.isoformat(), "weekdays": weekdays}]).replace('"', '""')
                habit_rows.append(f"{habit_id},{email},Habit {position},{kind},{1 + position % 3},\"{schedule}\","
                                  f"{position},{started.isoformat()},{now}")
        people.append(person)

    def copy(table: str, columns: str, rows: list[str], staging: str) -> None:
        compose(f"exec -T postgres psql -U habits -d habits -v ON_ERROR_STOP=1 -q -c "
                f"\"CREATE UNLOGGED TABLE IF NOT EXISTS {staging} ({columns})\" "
                f"-c \"\\copy {staging} from stdin with (format csv)\"", input="\n".join(rows) + "\n")

    copy("users", "email text, password_hash text, display_name text, created_at bigint", user_rows, "seed_users")
    copy("sessions", "id uuid, email text, token_hash text, device_name text, platform text, created_at bigint,"
         " last_used_at bigint, expires_at bigint", session_rows, "seed_sessions")
    copy("habits", "id uuid, email text, name text, kind text, weight int, schedule jsonb, position bigint,"
         " start_date date, updated_at bigint", habit_rows, "seed_habits")
    psql(f"""
    INSERT INTO users (email, password_hash, display_name, created_at, rev)
      SELECT email, password_hash, display_name, created_at, 0 FROM seed_users;
    INSERT INTO sessions (id, user_id, token_hash, device_name, platform, user_agent, ip, created_at, last_used_at,
                          expires_at)
      SELECT s.id, u.id, s.token_hash, s.device_name, s.platform, '', '', s.created_at, s.last_used_at, s.expires_at
      FROM seed_sessions s JOIN users u USING (email);
    INSERT INTO habits (id, user_id, name, description, kind, weight, schedule, color, position, start_date,
                        updated_at, rev, deleted)
      SELECT h.id, u.id, h.name, '', h.kind, h.weight, h.schedule, 'blue', h.position, h.start_date, h.updated_at,
             row_number() OVER (PARTITION BY u.id ORDER BY h.position), false
      FROM seed_habits h JOIN users u USING (email);
    -- About 70% of the due days logged, from the start date to yesterday.
    INSERT INTO entries (habit_id, day, user_id, value, note, updated_at, rev, deleted)
      SELECT h.id, d::date, h.user_id,
             CASE WHEN h.kind = 'percent' THEN 10 + (hashtext(h.id::text || d::text) & 7) * 12 ELSE 100 END,
             '', h.updated_at,
             1000 + row_number() OVER (PARTITION BY h.user_id ORDER BY h.position, d), false
      FROM habits h, generate_series(h.start_date, current_date - 1, interval '1 day') d
      WHERE (hashtext(h.id::text || d::text) & 1023) < 717;
    UPDATE users u SET rev = coalesce((SELECT max(rev) FROM entries e WHERE e.user_id = u.id), 1000);
    DROP TABLE seed_users, seed_sessions, seed_habits;
    ANALYZE;
    """)
    revs = dict(line.split("|") for line in psql("SELECT email, rev FROM users").splitlines())
    for person in people:
        person["rev"] = int(revs[person["email"]])
    counts = psql("SELECT (SELECT count(*) FROM users) || ' accounts, ' || (SELECT count(*) FROM habits)"
                  " || ' habits, ' || (SELECT count(*) FROM entries) || ' logged days'")
    print(f"  {counts}")
    SCRATCH.mkdir(exist_ok=True)
    (SCRATCH / "accounts.json").write_text(json.dumps(people), encoding="utf-8")
    return people


# ---------------------------------------------------------------- clients


def start_clients() -> None:
    """The client container: outside the server's cores, with CLIENT_IPS as
    its own addresses (k6 and the attack pass run in its network)."""
    run("docker", "rm", "-fv", LOADGEN, check=False)
    SCRATCH.mkdir(exist_ok=True)
    run("docker", "run", "-d", *LABEL, "--name", LOADGEN, "--network", NETWORK, "--ip", LOADGEN_IP,
        "--cpuset-cpus", client_cpus(), "--add-host", f"{DOMAIN}:{SERVER_IP}", "--user", "0", "--cap-add", "NET_ADMIN",
        "-v", f"{ROOT / 'scripts'}:/scripts:ro", "-v", f"{SCRATCH}:/load", "--entrypoint", "sleep", image("api"),
        "infinity")
    run("docker", "exec", "-i", LOADGEN, "python", "-", *CLIENT_IPS, input=ADD_ADDRESSES)


# Gives eth0 more IPv4 addresses (needs root and NET_ADMIN; the image has no "ip").
ADD_ADDRESSES = """
import fcntl, socket, struct, sys
sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
for n, address in enumerate(sys.argv[1:]):
    name = f"eth0:{n}".encode()
    for request, value in ((0x8916, address), (0x891C, "255.255.0.0")):  # SIOCSIFADDR, SIOCSIFNETMASK
        fcntl.ioctl(sock, request, struct.pack("16sH2s4s8s", name, socket.AF_INET, b"\\0\\0",
                                               socket.inet_aton(value), b"\\0" * 8))
"""


# ---------------------------------------------------------------- whole


def up(skip_build: bool = False, accounts: int = 1000) -> list[dict]:
    client_cpus()  # a PC too small for the test is refused before anything is built
    down()
    run("docker", "network", "create", *LABEL, "--subnet", "10.77.0.0/16", "--gateway", "10.77.0.1", NETWORK)
    build(skip_build)
    start_minio()
    start_server()
    start_stack()
    start_nginx()
    people = seed(accounts)
    start_clients()
    reply = run("docker", "exec", LOADGEN, "python", "-c",
                "import ssl, urllib.request; c = ssl._create_unverified_context(); "
                f"print(urllib.request.urlopen('https://{DOMAIN}/api/health', context=c).read().decode())")
    print(f"  https://{DOMAIN}/api/health through nginx: {reply.stdout.strip()}")
    return people


def down() -> None:
    run("docker", "rm", "-fv", LOADGEN, SERVER, MINIO, check=False)
    run("docker", "network", "rm", NETWORK, check=False)


def main() -> int:
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("action", choices=["up", "down"])
    parser.add_argument("--skip-build", action="store_true", help="reuse the images of an earlier run")
    parser.add_argument("--accounts", type=int, default=1000)
    options = parser.parse_args()
    if options.action == "up":
        up(options.skip_build, options.accounts)
        say(f"Up. Accounts in {SCRATCH / 'accounts.json'}; remove everything with: launch_stack.py down")
    else:
        down()
    return 0


if __name__ == "__main__":
    sys.exit(main())
