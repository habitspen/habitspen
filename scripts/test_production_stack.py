"""The production deploy, end to end, on this PC: no server, no GitHub, no Backblaze.

    backend/.venv/Scripts/python scripts/test_production_stack.py [--keep] [--skip-build] [--live COMMIT]

A throwaway "server" (a Docker-in-Docker container with a "deploy" user and an
SSH server, like the VPS) runs the real deploy/ files, and MinIO stands in for
Backblaze B2: a bucket with object lock and a key that can't delete, behind
an nginx front that refuses conditional uploads as B2 does (WAL-G 3.0.10
needs them for every base backup). The deploy scripts are installed with
deploy-install.sh, which ties a "GitHub" key to habits-deploy, and every
deploy is one SSH call with that key, as in CI.

It rehearses what the next push will meet. The server is a new, empty one that
first gets the live version: the commit of GitHub's last successful
"production" deployment (read with gh; origin/main if that can't be read;
--live names another), with that commit's images, deploy scripts, nginx files
and setup-server.sh, as the owner installed them. Then this working tree
deploys over it. In order:

  0. the GitHub key can only deploy: no shell, no other command; the owner's
     own key still works; the scripts belong to root;
  1. a deploy before the server is set up, or with a wrong bucket key, stops
     without changing anything;
  2. a first deploy whose version fails its health check leaves nothing
     serving;
  3. the live version goes live on the empty database and is filled through
     its API: two accounts, habits, history, routines, deletions;
  4. this working tree over it while it runs: if it changes the deploy
     scripts, a deploy before the owner installs them stops before changing
     anything; one whose new version fails its health check goes back, and the
     live version, restarted on the migrated tables, still starts, writes and
     reads (habits, routines, groups, journal, sync, statistics, export,
     clean-up job, watchdog); then this version takes over with the server's
     .env as it was: same data, setup-server.sh has nothing to add, the
     watchdog is the new one with its own login, the deploy waits on the
     detailed health check (reachable from the server only) and prints its
     summary, the logs are JSON lines with request ids, the API's two processes
     count as one start, each login is refused what isn't its job;
  4a. the API believes a forwarded visitor address only from the server itself
     (where nginx runs), never from a container;
  4b. a second deploy changes nothing, not even with imports arriving all the
     time: each file is imported once; the API docs are off and every
     container's log is capped;
  4c. a compose file asking for more than the stack needs (mounting /, a
     privileged container), and a version whose deploy scripts the server
     doesn't have yet, both stop before anything changes; so does any deploy
     while nginx refuses new settings, and no visitor notices;
  5. backups reach MinIO encrypted, the backup key can't delete them, and a
     base backup and a restore check work as the backup role;
  5b. the backup container asks the bucket for its list once, not every round,
     a WAL file costs only its upload, and a quiet server sends no WAL file
     a minute (an account without a card gets about 2,500 lookups a day);
  6. a point-in-time restore to a moment before this deploy brings back a
     habit deleted afterwards, and the restored database gets this version's
     roles and tables before the site starts; phones are told the database
     was restored to an earlier time;
  7. a later deploy that fails its health check rolls back cleanly;
  7b. the server loses its power in the middle of a deploy, before and just
     after the switch: it comes back by itself, with the data, on the version
     nginx points to, and the next deploy works;
  8. after "losing the server", a new one restores everything from the bucket,
     and phones are told to send everything they hold; a file that was
     waiting for its import doesn't come back with it.

Needs Docker Desktop, internet access (images, Alpine packages) and gh signed
in (else it takes origin/main as live). Takes 10-20 minutes, most of it
building images the first time. Never touches the real server, real data or
Backblaze. --keep leaves the containers running for a look around (remove them
with: docker rm -fv prodtest-server prodtest-b2front prodtest-minio).
"""

import argparse
import hashlib
import json
import secrets
import subprocess
import sys
import threading
import time
import uuid
from datetime import datetime, timezone
from pathlib import Path

from test_nginx import OPTIONS_SSL
from tool_images import tool_image

ROOT = Path(__file__).resolve().parent.parent
SITE_DOMAIN = "habitspen.com"
DOMAIN = "web.habitspen.com"
REGISTRY = "ghcr.io/habitspen/habitspen"
SERVER = "prodtest-server"
MINIO = "prodtest-minio"
B2_FRONT = "prodtest-b2front"
NETWORK = "prodtest"
# On what this script makes. It removes its containers with their volumes
# (docker rm -fv): Docker in Docker and MinIO each leave a volume otherwise.
LABEL = ("--label", "project=habit-tracker")
MINIO_IMAGE = tool_image("minio")
NGINX_IMAGE = tool_image("nginx")
DIND_IMAGE = tool_image("dind")
# The deploy scripts deploy-install.sh puts in /usr/local/lib/habits-deploy;
# CI sends their checksum with every deploy.
SCRIPTS = ("habits-deploy", "remote-deploy.sh", "compose-policy.py", "backups.sh", "habits-switch-slot")
# What the owner copies to the server for nginx-install.sh.
NGINX_FILES = ("nginx-install.sh", "nginx-habits.conf", "nginx-habits-headers.conf",
               "nginx-habits-api.conf", "nginx-habits-limits.conf", "nginx-habits-upstreams.conf")
# The image label that says which commit the "prev" images were built from.
LIVE_LABEL = "habits.rehearsal.live"
SSH = "ssh -o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null -o LogLevel=ERROR -o BatchMode=yes"
BUCKET = "habits-backups"
BACKUP_KEY, BACKUP_SECRET = "habits-backup-key", "backup-secret-0123456789"
ADMIN, ADMIN_SECRET = "admin", "admin-secret-0123456789"
CLIENT = (ROOT / "scripts" / "production_stack_client.py").read_text(encoding="utf-8")
# The oldest phone app the server serves (app/config.py, min_android_version),
# as production_stack_client.py names itself.
PHONE_APP = "android/5.0.0"

results: list[tuple[bool, str]] = []


def say(message: str) -> None:
    print(f"\n=== {message}", flush=True)


def check(ok: bool, what: str) -> None:
    results.append((ok, what))
    print(f"  {'PASS' if ok else 'FAIL'}  {what}", flush=True)


def run(*args: str, input: str | bytes | None = None, check_rc: bool = True):
    """A command on this PC. Bytes in means bytes out. Text goes through as
    bytes too: Windows' text pipes would turn the scripts' line endings into
    CRLF, which bash on the server can't read."""
    binary = isinstance(input, bytes)
    data = input.encode() if isinstance(input, str) else input
    result = subprocess.run(args, input=data, capture_output=True)
    if not binary:
        result.stdout = result.stdout.decode("utf-8", "replace")
        result.stderr = result.stderr.decode("utf-8", "replace")
    if check_rc and result.returncode != 0:
        print(result.stdout, result.stderr, sep="\n")
        raise SystemExit(f"failed: {' '.join(args)}")
    return result


def srv(command: str, input: str | None = None, check_rc: bool = True) -> subprocess.CompletedProcess:
    """A shell command on the simulated server, as the deploy user."""
    return run(
        "docker", "exec", "-i", "-u", "deploy", "-w", "/home/deploy", "-e", "HOME=/home/deploy",
        SERVER, "bash", "-c", command, input=input, check_rc=check_rc,
    )


def active_slot() -> str:
    """Which blue/green slot nginx currently routes to (blue before nginx is installed)."""
    out = as_root("cat /etc/nginx/conf.d/habits-upstreams.conf 2>/dev/null || true", check_rc=False).stdout
    return "green" if "127.0.0.1:18001;" in out else "blue"


def active_ports() -> tuple[int, int]:
    return (18001, 13001) if active_slot() == "green" else (18000, 13000)


def active_api_service() -> str:
    running = containers()
    for name in ("api-green", "api-blue", "api"):
        if name in running:
            return name
    return "api-blue"


def client_run(*args: str, check_rc: bool = True) -> subprocess.CompletedProcess:
    """production_stack_client.py, run on the server against the active API."""
    api_port = active_ports()[0]
    return srv(
        f"docker run --rm -i --network host -e HABITS_TEST_API=http://127.0.0.1:{api_port}/api "
        f"{REGISTRY}-api:new python - {' '.join(args)}",
        input=CLIENT, check_rc=check_rc,
    )


def client(*args: str) -> str:
    return client_run(*args).stdout.strip()


def summary(token: str) -> dict:
    return json.loads(client("summary", token))


def scripts_sha(files: dict[str, str] | None = None) -> str:
    """The checksum CI sends: deploy/'s scripts as git stores them (LF). With
    files, those of another version (deploy_files)."""
    if files is not None:
        data = b"".join(files[name].replace("\r\n", "\n").encode() for name in SCRIPTS)
    else:
        data = b"".join((ROOT / "deploy" / name).read_bytes().replace(b"\r\n", b"\n") for name in SCRIPTS)
    return hashlib.sha256(data).hexdigest()


def deploy_files(version: str, names: tuple[str, ...]) -> dict[str, str]:
    """deploy/'s files as a commit has them."""
    files = {}
    for name in names:
        result = run("git", "-C", str(ROOT), "show", f"{version}:deploy/{name}", check_rc=False)
        if result.returncode != 0:
            raise SystemExit(f"{version} has no deploy/{name}: the rehearsal can't set up a server with it")
        files[name] = result.stdout
    return files


def nginx_changed() -> bool:
    """Whether this working tree's nginx files differ from the live version's."""
    return any((ROOT / "deploy" / name).read_bytes().decode().replace("\r\n", "\n") != PREV[name]
               for name in NGINX_FILES)


def deployed_commit() -> str | None:
    """The commit of GitHub's newest "production" deployment that succeeded, or
    None if gh can't say (not installed, not signed in, no network)."""

    def gh(url: str):
        out = subprocess.run(["gh", "api", url], cwd=ROOT, capture_output=True, timeout=60)
        out.check_returncode()
        return json.loads(out.stdout)

    try:
        for found in gh("repos/{owner}/{repo}/deployments?environment=production&per_page=20"):
            if any(status["state"] == "success" for status in gh(found["statuses_url"])):
                return found["sha"]
    except (OSError, ValueError, KeyError, subprocess.SubprocessError) as error:
        print(f"  gh could not list the deployments: {error}")
    return None


def live_commit(asked: str | None) -> tuple[str, str]:
    """(the commit the server runs now, where that answer came from)."""
    if asked:
        name, source = asked, "--live"
    elif found := deployed_commit():
        name, source = found, "GitHub's last successful production deployment"
    else:
        name = "origin/main"
        source = "origin/main, because GitHub could not be asked: CHECK that the server runs it"
    result = run("git", "-C", str(ROOT), "rev-parse", "--verify", "--quiet", f"{name}^{{commit}}", check_rc=False)
    if result.returncode != 0:
        raise SystemExit(f"the commit {name} ({source}) is not in this clone: run git fetch origin")
    return result.stdout.strip(), source


def as_root(command: str, input: str | None = None, check_rc: bool = True) -> subprocess.CompletedProcess:
    """A command on the simulated server as root (what the owner does with sudo)."""
    return run("docker", "exec", "-i", SERVER, "bash", "-c", command, input=input, check_rc=check_rc)


def show(result: subprocess.CompletedProcess) -> None:
    print("\n".join("    | " + line for line in (result.stdout + result.stderr).strip().splitlines()[-60:]))


def ssh(key: str, command: str, input: str = "", check_rc: bool = False) -> subprocess.CompletedProcess:
    """SSH to the server as the deploy user with one of the two keys ("github" or "owner")."""
    return as_root(f"{SSH} -i /root/{key}_key deploy@127.0.0.1 {command}", input=input, check_rc=check_rc)


def deploy(tag: str, compose: str | None = None, sha: str | None = None) -> subprocess.CompletedProcess:
    """What the GitHub pipeline does: one SSH call with the deploy key, which
    the server lets run habits-deploy only. On its input: the registry token
    (the rehearsal's images are already on the server), then the compose file."""
    text = compose if compose is not None else (ROOT / "deploy" / "docker-compose.yml").read_text(encoding="utf-8")
    result = ssh("github", f"'habits-deploy {tag} {sha or scripts_sha()} github-actions'",
                 input="no-registry-login\n" + text)
    show(result)
    return result


def deploy_prev(tag: str) -> subprocess.CompletedProcess:
    """A deploy of the live version: its compose file and the checksum of its
    deploy scripts."""
    return deploy(tag, compose=PREV["docker-compose.yml"], sha=scripts_sha(PREV))


def psql(query: str, role: str | None = None) -> str:
    """A query on the server's database: as the superuser (over the
    container's socket), or as one of the app's roles with its password from
    .env (over the network, as the app does)."""
    target = "-U habits -d habits"
    if role is not None:
        target = f"'postgresql://{role}:{env_value(ROLE_PASSWORDS[role])}@127.0.0.1/habits'"
    return srv(f"cd habit-tracker && docker compose exec -T postgres psql {target} -XAtc \"{query}\" 2>&1",
               check_rc=False).stdout.strip()


def migrations() -> list[str]:
    """This version's migrations (backend/alembic/versions/NNNN_*.py), oldest first."""
    return sorted(path.stem for path in (ROOT / "backend" / "alembic" / "versions").glob("[0-9][0-9][0-9][0-9]_*.py"))


def alembic_head() -> str:
    return migrations()[-1][:4]


def table_owners() -> set[str]:
    return set(psql("SELECT DISTINCT pg_get_userbyid(relowner) FROM pg_class"
                    " WHERE relnamespace = 'public'::regnamespace AND relkind = 'r'").split())


def api_logins() -> set[str]:
    """Who the api's database connections log in as."""
    return set(psql("SELECT DISTINCT usename FROM pg_stat_activity WHERE application_name = 'habits-api'").split())


def env_value(name: str) -> str:
    return srv(f"grep '^{name}=' habit-tracker/.env | tail -n1 | cut -d= -f2-", check_rc=False).stdout.strip()


def set_env(name: str, value: str) -> None:
    srv(f"cd habit-tracker && {{ grep -v '^{name}=' .env; echo '{name}={value}'; }} > .env.new && mv .env.new .env")


def healthy() -> bool:
    api_port, web_port = active_ports()
    return srv(f"curl -fsS 127.0.0.1:{api_port}/api/health && curl -fsS -o /dev/null 127.0.0.1:{web_port}/login",
               check_rc=False).returncode == 0


def postgres_identity() -> tuple[str, str]:
    cid = srv("docker inspect habit-tracker-postgres-1 --format '{{.Id}}'", check_rc=False).stdout.strip()
    started = psql("SELECT pg_postmaster_start_time()::text")
    return cid, started


# Runs inside prodtest-server during a deploy, sending continuous HTTPS requests
# through real nginx so even a brief 502/500 blip or dropped connection is caught.
TRAFFIC_PROBE = """
import http.client, json, os, ssl, sys, time

stop_file, token, check_db = sys.argv[1], sys.argv[2], sys.argv[3] == "1"
ctx = ssl.create_default_context()
ctx.check_hostname = False
ctx.verify_mode = ssl.CERT_NONE

targets = [
    ("web.habitspen.com", "/api/health", {}),
    ("web.habitspen.com", "/login", {}),
    ("habitspen.com", "/", {}),
]
if check_db:
    targets.append(("web.habitspen.com", "/api/habits", {"Authorization": f"Bearer {token}", "X-Habits-Client": sys.argv[4]}))

counts = {}
failures = []
total = 0

while not os.path.exists(stop_file):
    for host, path, extra in targets:
        if os.path.exists(stop_file):
            break
        total += 1
        conn = http.client.HTTPSConnection("127.0.0.1", 443, context=ctx, timeout=10)
        try:
            conn.request("GET", path, headers={"Host": host, **extra})
            resp = conn.getresponse()
            resp.read()
            code = resp.status
            counts[str(code)] = counts.get(str(code), 0) + 1
            if code != 200:
                failures.append(f"{host}{path} -> {code}")
        except Exception as err:
            counts["error"] = counts.get("error", 0) + 1
            failures.append(f"{host}{path} -> {type(err).__name__}: {err}")
        finally:
            conn.close()
    time.sleep(0.15)

print(json.dumps({"total": total, "counts": counts, "failures": failures[:20]}))
"""


class LiveTraffic:
    """Hammers the server through live HTTPS nginx while a deploy runs."""

    def __init__(self, token: str, *, check_db: bool = True) -> None:
        self.token = token
        self.check_db = check_db
        self.stop_file = f"/tmp/probe-stop-{int(time.time() * 1000)}"
        self.proc: subprocess.Popen | None = None
        self.report: dict = {}

    def __enter__(self):
        as_root(f"rm -f {self.stop_file}")
        self.proc = subprocess.Popen(
            ["docker", "exec", "-i", SERVER, "python3", "-", self.stop_file, self.token, "1" if self.check_db else "0",
             PHONE_APP],
            stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
        )
        assert self.proc.stdin is not None
        self.proc.stdin.write(TRAFFIC_PROBE.encode())
        self.proc.stdin.close()
        time.sleep(0.5)
        return self

    def __exit__(self, *_):
        as_root(f"touch {self.stop_file}", check_rc=False)
        assert self.proc is not None
        out, err = self.proc.communicate(timeout=30)
        as_root(f"rm -f {self.stop_file}", check_rc=False)
        text = out.decode("utf-8", "replace").strip()
        try:
            self.report = json.loads(text)
        except ValueError:
            self.report = {"total": 0, "counts": {}, "failures": [f"probe output unreadable: {text!r} {err.decode('utf-8', 'replace')!r}"]}


def containers() -> set[str]:
    out = srv("docker ps --format '{{.Names}}'").stdout
    return {line.removeprefix("habit-tracker-").removesuffix("-1") for line in out.split()}


def mc(*args: str, check_rc: bool = True) -> subprocess.CompletedProcess:
    return run("docker", "exec", MINIO, "mc", *args, check_rc=check_rc)


# ---------------------------------------------------------------- setup


# The live version's deploy and nginx files, read from git (main() fills it in).
PREV: dict[str, str] = {}
# Each part of the app's own database login (backend/app/db_roles.py), and
# the .env setting with its password.
ROLE_PASSWORDS = {"habits_owner": "DB_OWNER_PASSWORD", "habits_app": "DB_APP_PASSWORD",
                  "habits_housekeeping": "DB_HOUSEKEEPING_PASSWORD", "habits_backup": "DB_BACKUP_PASSWORD",
                  "habits_watchdog": "DB_WATCHDOG_PASSWORD"}


# git archive of a folder (backend, deploy/postgres) misses the repository's
# .gitattributes, and with core.autocrlf on Windows would turn the scripts'
# line endings into CRLF ("bash: No such file", with a CR). As stored: LF.
GIT_ARCHIVE = ("git", "-C", str(ROOT), "-c", "core.autocrlf=false", "archive")


def build_images(live: str, skip: bool) -> None:
    if skip:
        built = run("docker", "image", "inspect", "-f", f'{{{{index .Config.Labels "{LIVE_LABEL}"}}}}',
                    f"{REGISTRY}-api:prev", check_rc=False).stdout.strip()
        if built != live:
            raise SystemExit(f"--skip-build: the images from the earlier run are not of {live}; run without it")
        say("Using the images built earlier (--skip-build)")
        return
    folders = (("api", "backend"), ("postgres", "deploy/postgres"), ("web", "frontends/browser"))
    say("Building the images (new = this working tree)")
    for name, folder in folders:
        run("docker", "build", "-q", "-t", f"{REGISTRY}-{name}:new", str(ROOT / folder))
    say(f"Building the live version's images (prev = {live[:9]})")
    for name, folder in folders:
        context = run(*GIT_ARCHIVE, "--format=tar", f"{live}:{folder}", input=b"").stdout
        run("docker", "build", "-q", "--label", f"{LIVE_LABEL}={live}", "-t", f"{REGISTRY}-{name}:prev", "-",
            input=context)
    # Versions whose api never answers: their health check fails.
    for broken, base in (("broken", "new"), ("prevbroken", "prev")):
        dockerfile = f'FROM {REGISTRY}-api:{base}\nCMD ["python", "-c", "import time; time.sleep(100000)"]\n'
        run("docker", "build", "-q", "-t", f"{REGISTRY}-api:{broken}", "-", input=dockerfile)
    for tag in ("broken", "new2"):
        for name in ("web", "postgres"):
            run("docker", "tag", f"{REGISTRY}-{name}:new", f"{REGISTRY}-{name}:{tag}")
    for name in ("web", "postgres"):
        run("docker", "tag", f"{REGISTRY}-{name}:prev", f"{REGISTRY}-{name}:prevbroken")
    run("docker", "tag", f"{REGISTRY}-api:new", f"{REGISTRY}-api:new2")


def start_minio() -> str:
    say("Starting MinIO in place of Backblaze B2")
    run("docker", "run", "-d", *LABEL, "--name", MINIO, "--network", NETWORK, "-e", f"MINIO_ROOT_USER={ADMIN}",
        "-e", f"MINIO_ROOT_PASSWORD={ADMIN_SECRET}", MINIO_IMAGE, "server", "/data")
    for _ in range(30):
        if mc("alias", "set", "local", "http://127.0.0.1:9000", ADMIN, ADMIN_SECRET, check_rc=False).returncode == 0:
            break
        time.sleep(1)
    # As deploy/README.md sets up B2: object lock (which also keeps old
    # versions), 30 days of retention, a lifecycle that removes files after
    # that, and a key that can list, read and write but not delete.
    mc("mb", "--with-lock", f"local/{BUCKET}")
    mc("retention", "set", "--default", "GOVERNANCE", "30d", f"local/{BUCKET}")
    mc("ilm", "rule", "add", "--expire-days", "31", "--noncurrent-expire-days", "1", f"local/{BUCKET}")
    policy = json.dumps({"Version": "2012-10-17", "Statement": [
        {"Effect": "Allow", "Action": ["s3:ListBucket", "s3:GetBucketLocation"], "Resource": [f"arn:aws:s3:::{BUCKET}"]},
        {"Effect": "Allow", "Action": ["s3:GetObject", "s3:PutObject"], "Resource": [f"arn:aws:s3:::{BUCKET}/*"]},
    ]})
    run("docker", "exec", "-i", MINIO, "sh", "-c", "cat > /tmp/policy.json", input=policy)
    mc("admin", "user", "add", "local", BACKUP_KEY, BACKUP_SECRET)
    mc("admin", "policy", "create", "local", "backup-no-delete", "/tmp/policy.json")
    mc("admin", "policy", "attach", "local", "backup-no-delete", "--user", BACKUP_KEY)
    mc("alias", "set", "backupkey", "http://127.0.0.1:9000", BACKUP_KEY, BACKUP_SECRET)
    ip = run("docker", "inspect", "-f", f"{{{{.NetworkSettings.Networks.{NETWORK}.IPAddress}}}}", MINIO).stdout.strip()
    return start_b2_front(ip)


# What MinIO does and Backblaze B2 doesn't, taken away again: B2 answers a
# conditional upload (If-None-Match: *) with "501 NotImplemented". WAL-G 3.0.10
# reserves each base backup's name with one, so on B2 it couldn't make a single
# base backup (tracker P12), while every check here passed against MinIO. This
# nginx front refuses those uploads the way B2 does and passes everything else
# to MinIO unchanged (the URI and the Host header, which the signature covers).
B2_FRONT_CONF = r"""worker_processes 1;
events {}
http {
    map "$request_method:$http_if_none_match" $refused {
        "~^(PUT|POST):." 1;
        default 0;
    }
    server {
        listen 9000;
        default_type application/xml;
        client_max_body_size 0;
        proxy_request_buffering off;
        proxy_buffering off;
        proxy_http_version 1.1;
        proxy_read_timeout 600s;
        proxy_send_timeout 600s;
        location / {
            if ($refused) {
                return 501 '<?xml version="1.0" encoding="UTF-8"?><Error><Code>NotImplemented</Code><Message>A header you provided implies functionality that is not implemented</Message></Error>';
            }
            proxy_set_header Host $http_host;
            proxy_pass http://MINIO_ADDRESS:9000;
        }
    }
}
"""
# Two uploads without a key: with If-None-Match (B2: 501) and without (MinIO: 403).
FRONT_PROBE = """
import sys, urllib.error, urllib.request
def put(headers):
    request = urllib.request.Request(sys.argv[1], data=b"{}", method="PUT", headers=headers)
    try:
        return urllib.request.urlopen(request, timeout=10).status
    except urllib.error.HTTPError as error:
        return error.code
print(put({"If-None-Match": "*"}), put({}))
"""


def start_b2_front(minio_ip: str) -> str:
    say("Putting an nginx front on MinIO: it refuses conditional uploads, as Backblaze B2 does")
    conf = B2_FRONT_CONF.replace("MINIO_ADDRESS", minio_ip)
    run("docker", "run", "-d", *LABEL, "--name", B2_FRONT, "--network", NETWORK, "-e", f"FRONT_CONF={conf}",
        NGINX_IMAGE, "sh", "-c", 'printf "%s" "$FRONT_CONF" > /etc/nginx/nginx.conf && exec nginx -g "daemon off;"')
    ip = run("docker", "inspect", "-f", f"{{{{.NetworkSettings.Networks.{NETWORK}.IPAddress}}}}", B2_FRONT).stdout.strip()
    endpoint = f"http://{ip}:9000"
    codes = ""
    for _ in range(20):
        codes = run("docker", "run", "--rm", "--network", NETWORK, f"{REGISTRY}-api:new", "python", "-c",
                    FRONT_PROBE, f"{endpoint}/{BUCKET}/front-probe.json", check_rc=False).stdout.strip()
        if codes == "501 403":
            break
        time.sleep(1)
    check(codes == "501 403", "the stand-in for Backblaze refuses a conditional upload (501, as B2 does) and"
          f" passes the rest to MinIO (403 without a key): {codes or 'no answer'}")
    return endpoint


def start_server() -> None:
    say("Starting the simulated server (Docker in Docker, SSH, user 'deploy' in the docker group)")
    run("docker", "run", "-d", *LABEL, "--privileged", "--name", SERVER, "--network", NETWORK,
        "-e", "DOCKER_TLS_CERTDIR=", DIND_IMAGE)
    for _ in range(60):
        if run("docker", "exec", SERVER, "docker", "info", check_rc=False).returncode == 0:
            break
        time.sleep(1)
    # Two keys for the deploy user, as on the VPS: the owner's own, and the
    # one GitHub deploys with (comment "habits-deploy", as deploy/README.md
    # makes it). python3, like Ubuntu's, runs compose-policy.py; nginx + sudo
    # match the real VPS so zero-downtime blue/green switching is rehearsed live.
    run("docker", "exec", SERVER, "sh", "-c",
        "apk add --no-cache bash curl coreutils iproute2 findutils grep python3 musl-utils"
        " openssh-server openssh-client sudo nginx openssl >/dev/null"
        " && (addgroup docker 2>/dev/null || true) && adduser -D -u 1000 -s /bin/bash deploy"
        " && sed -i 's/^deploy:!/deploy:*/' /etc/shadow"
        " && addgroup deploy docker && chgrp docker /var/run/docker.sock && chmod 660 /var/run/docker.sock"
        # Ubuntu's SSH server allows tunnels unless a key says otherwise;
        # Alpine's doesn't, which would hide whether "restrict" works.
        " && sed -i -E 's/^#?AllowTcpForwarding.*/AllowTcpForwarding yes/' /etc/ssh/sshd_config"
        " && ssh-keygen -A >/dev/null && /usr/sbin/sshd"
        " && ssh-keygen -q -t ed25519 -N '' -C habits-deploy -f /root/github_key"
        " && ssh-keygen -q -t ed25519 -N '' -C owner-laptop -f /root/owner_key"
        " && mkdir -p /home/deploy/.ssh && cat /root/owner_key.pub /root/github_key.pub > /home/deploy/.ssh/authorized_keys"
        " && chown -R deploy:deploy /home/deploy/.ssh && chmod 700 /home/deploy/.ssh"
        " && chmod 600 /home/deploy/.ssh/authorized_keys"
        " && mkdir -p /etc/nginx/conf.d /etc/nginx/snippets /etc/nginx/sites-available /etc/nginx/sites-enabled /var/log/nginx /run/nginx"
        f" /etc/letsencrypt/live/{SITE_DOMAIN} /etc/letsencrypt/live/{DOMAIN}"
        f" && openssl req -x509 -newkey rsa:2048 -nodes -days 2 -subj /CN={SITE_DOMAIN}"
        f" -keyout /etc/letsencrypt/live/{SITE_DOMAIN}/privkey.pem -out /etc/letsencrypt/live/{SITE_DOMAIN}/fullchain.pem 2>/dev/null"
        f" && openssl req -x509 -newkey rsa:2048 -nodes -days 2 -subj /CN={DOMAIN}"
        f" -keyout /etc/letsencrypt/live/{DOMAIN}/privkey.pem -out /etc/letsencrypt/live/{DOMAIN}/fullchain.pem 2>/dev/null"
        " && openssl dhparam -dsaparam -out /etc/letsencrypt/ssl-dhparams.pem 2048 2>/dev/null")
    as_root("cat > /etc/nginx/nginx.conf", input=(
        "worker_processes 1;\n"
        "pid /run/nginx/nginx.pid;\n"
        "error_log /var/log/nginx/error.log warn;\n"
        "events { worker_connections 1024; }\n"
        "http {\n"
        "    include /etc/nginx/mime.types;\n"
        "    default_type application/octet-stream;\n"
        "    include /etc/nginx/conf.d/*.conf;\n"
        "    include /etc/nginx/sites-enabled/*;\n"
        "}\n"
    ))
    as_root("cat > /etc/letsencrypt/options-ssl-nginx.conf", input=OPTIONS_SSL)
    as_root("nginx")
    images = [f"{REGISTRY}-{name}:{tag}" for name in ("api", "web", "postgres")
              for tag in ("new", "new2", "broken", "prev", "prevbroken")]
    saver = subprocess.Popen(["docker", "save", *images], stdout=subprocess.PIPE)
    subprocess.run(["docker", "exec", "-i", SERVER, "docker", "load", "-q"], stdin=saver.stdout, check=True,
                   capture_output=True)
    saver.wait()


def install_nginx(files: dict[str, str] | None = None) -> subprocess.CompletedProcess:
    """What the owner runs on the server (sudo bash nginx-install.sh), with
    files those of another version (deploy_files)."""
    as_root("rm -rf /root/nginx-files && mkdir -p /root/nginx-files")
    for name in NGINX_FILES:
        text = files[name] if files is not None else (ROOT / "deploy" / name).read_bytes().decode()
        text = text.replace("\r\n", "\n")
        if name != "nginx-install.sh":
            text = text.replace("\n", "\r\n")
        as_root(f"cat > /root/nginx-files/{name}", input=text)
    return as_root("cd /root/nginx-files && bash nginx-install.sh", check_rc=False)


def install_deploy_scripts(files: dict[str, str] | None = None) -> subprocess.CompletedProcess:
    """What the owner does once, and after any change to the scripts: copy
    deploy/'s files to the server and run deploy-install.sh with sudo. They are
    sent with Windows line endings, as from the owner's PC. With files, those
    of another version (deploy_files) instead of this working tree's."""
    as_root("rm -rf /root/deploy-files && mkdir -p /root/deploy-files")
    names = [*SCRIPTS, "deploy-install.sh"]
    if files is None or "habits-reboot" in files:
        names.append("habits-reboot")
    for name in names:
        text = files[name] if files is not None else (ROOT / "deploy" / name).read_bytes().decode()
        text = text.replace("\r\n", "\n")
        if name != "deploy-install.sh":
            text = text.replace("\n", "\r\n")
        as_root(f"cat > /root/deploy-files/{name}", input=text)
    return as_root("cd /root/deploy-files && SUDO_USER=deploy bash deploy-install.sh", check_rc=False)


def step_deploy_key() -> None:
    say("0. The GitHub key can only deploy")
    result = install_deploy_scripts()
    show(result)
    keys = as_root("cat /home/deploy/.ssh/authorized_keys").stdout.splitlines()
    check(result.returncode == 0 and "can now only run habits-deploy" in result.stdout
          and keys[1].startswith('restrict,command="/usr/local/bin/habits-deploy" ssh-ed25519 ')
          and not keys[0].startswith("restrict"),
          "deploy-install.sh restricts the GitHub key, and only that key")
    check(srv("test -w /usr/local/lib/habits-deploy/remote-deploy.sh || test -w /usr/local/lib/habits-deploy",
              check_rc=False).returncode != 0, "the deploy user can't change the deploy scripts (root's)")
    check(srv("sudo -n id", check_rc=False).returncode != 0
          and srv("sudo -n /usr/local/lib/habits-deploy/habits-switch-slot invalid", check_rc=False).returncode != 0,
          "the deploy user's sudoers rule refuses everything except habits-switch-slot blue|green|check")
    sums = as_root("cd /usr/local/lib/habits-deploy && cat " + " ".join(SCRIPTS) + " | sha256sum").stdout.split()[0]
    check(sums == scripts_sha(), "installed byte for byte as git has them (Windows line endings removed)")
    refused = {
        "a shell command": ssh("github", "id"),
        "no command (a login shell)": ssh("github", ""),
        "a deploy with something added": ssh("github", "'habits-deploy new " + "0" * 64 + " x; id'"),
        "a deploy with a bad tag": ssh("github", "'habits-deploy $(id) " + "0" * 64 + " x'"),
    }
    for what, result in refused.items():
        check(result.returncode != 0 and "REFUSED" in result.stderr and "uid=" not in result.stdout,
              f"the GitHub key is refused {what}")
    # A web server only the server itself can reach, and a tunnel to it
    # through each key: the owner's key may tunnel (so the check can tell),
    # the GitHub key may not.
    def tunnel(key: str, port: int) -> str:
        return as_root(
            "python3 -m http.server 18999 --bind 127.0.0.1 >/dev/null 2>&1 & web=$!; sleep 1;"
            f" {SSH} -i /root/{key}_key -N -L 127.0.0.1:{port}:127.0.0.1:18999 deploy@127.0.0.1 & tun=$!; sleep 2;"
            f" curl -s -m 2 -o /dev/null 127.0.0.1:{port} && echo through || echo blocked; kill $tun $web 2>/dev/null; true",
            check_rc=False).stdout.split()[-1]
    owner_tunnel, github_tunnel = tunnel("owner", 19998), tunnel("github", 19999)
    check(owner_tunnel == "through" and github_tunnel == "blocked",
          f"the GitHub key can't tunnel into the server (owner's key: {owner_tunnel}, GitHub key: {github_tunnel})")
    owner = ssh("owner", "id")
    check(owner.returncode == 0 and "uid=1000(deploy)" in owner.stdout, "the owner's own key still opens a shell")
    again = install_deploy_scripts()
    check(again.returncode == 0 and "already restricted" in again.stdout, "running deploy-install.sh again is harmless")
    # A user whose only key is the deploy key: restricting it would lock them out.
    as_root("adduser -D -s /bin/bash lonely && mkdir -p /home/lonely/.ssh"
            " && cp /root/github_key.pub /home/lonely/.ssh/authorized_keys")
    lonely = as_root("cd /root/deploy-files && bash deploy-install.sh --user lonely", check_rc=False)
    check(lonely.returncode != 0 and "lock you out" in lonely.stdout
          and not as_root("cat /home/lonely/.ssh/authorized_keys").stdout.startswith("restrict"),
          "it refuses to restrict a key that is the user's only way in")


def step_not_set_up() -> None:
    say("1. Deploying before the server is set up stops without changing anything")
    # From here until step 4 the server is set up, and deploys, as the live one
    # did: with the live version's files.
    check(install_deploy_scripts(PREV).returncode == 0, "the live version's deploy scripts install")
    nginx = install_nginx(PREV)
    check(nginx.returncode == 0 and active_slot() == "blue", "the live version's nginx config installs")
    result = deploy_prev("prev")
    check(result.returncode != 0 and "STOPPED before changing anything" in result.stdout
          and ".env is missing" in result.stdout and not containers(),
          "with no settings on the server yet, the deploy stops; nothing is started")
    srv("bash -s", input=PREV["setup-server.sh"])
    password, key = env_value("POSTGRES_PASSWORD"), env_value("BACKUP_ENCRYPTION_KEY")
    srv("bash -s", input=PREV["setup-server.sh"])
    check(len(password) == 48 and len(key) == 64 and env_value("POSTGRES_PASSWORD") == password
          and env_value("BACKUP_ENCRYPTION_KEY") == key,
          "setup-server.sh makes a password and an encryption key, and running it again keeps them")
    result = deploy_prev("prev")
    check(result.returncode != 0 and "BACKUP_S3_ENDPOINT" in result.stdout and not containers(),
          "with the bucket settings still empty, the deploy stops again; nothing is started")


def fill_bucket_settings(endpoint: str, secret: str = BACKUP_SECRET) -> None:
    for name, value in (("BACKUP_S3_ENDPOINT", endpoint), ("BACKUP_S3_REGION", "us-east-1"),
                        ("BACKUP_S3_BUCKET", BUCKET), ("BACKUP_S3_KEY_ID", BACKUP_KEY), ("BACKUP_S3_SECRET", secret)):
        set_env(name, value)


def step_wrong_key(endpoint: str) -> None:
    say("1b. A wrong bucket key stops the deploy before anything changes")
    fill_bucket_settings(endpoint, secret="wrong-secret")
    result = deploy_prev("prev")
    out = result.stdout + result.stderr
    check(result.returncode != 0 and "backup storage check failed" in out
          and env_value("IMAGE_TAG") == "" and not containers(), "stopped at the storage check; nothing is started")
    # For the right reason: the bucket refused the key. (A Docker error, such
    # as a network it couldn't change, once stopped it here unnoticed.)
    check("can't read the bucket" in out and "Error response from daemon" not in out,
          "it was the bucket refusing the key, not Docker failing")
    fill_bucket_settings(endpoint)


def step_failed_first_deploy() -> None:
    say("2. A first deploy whose version fails its health check leaves nothing serving")
    result = deploy_prev("prevbroken")
    check(result.returncode != 0 and "There is no earlier version to go back to" in result.stdout,
          "the database starts, the health check fails, and there is nothing to go back to")
    left = containers()
    check(not any(name.startswith(("api", "web")) for name in left),
          f"no api or web container is left ({', '.join(sorted(left)) or 'nothing'} still running)")


def step_first_deploy() -> dict:
    say("3. The live version goes live on the empty database and is used")
    result = deploy_prev("prev")
    check(result.returncode == 0 and "Deployed prev" in result.stdout and healthy(), "the live version deploys")
    check({"postgres", "api-blue", "web-blue", "backup", "watchdog"} <= containers() and active_slot() == "blue",
          "postgres, api, web, backup and watchdog are running")
    check(table_owners() == {"habits_owner"} and api_logins() == {"habits_app"},
          "the tables belong to the owner role; the api logs in as habits_app")
    for email, password in (("owner@example.com", "owner password 1"), ("friend@example.com", "friend password 1")):
        srv(f"cd habit-tracker && docker compose exec -T api-blue python -m app.cli create-user --email {email}"
            f" --name Someone --password '{password}'")
    tokens = json.loads(client("seed"))
    held = summary(tokens["phone_token"])
    print(f"  the owner's account: {json.dumps(held, ensure_ascii=False)}")
    check(len(held["habits"]) >= 5 and held["rows"].get("entries", 0) > 100 and held["deleted_habits"],
          "two accounts are filled through the live version's API")
    inspect = srv("docker inspect habit-tracker-postgres-1 --format "
                  "'{{.HostConfig.ReadonlyRootfs}} {{.HostConfig.CapDrop}} {{.HostConfig.CapAdd}} "
                  "{{.HostConfig.SecurityOpt}} {{.Config.User}} {{.HostConfig.Memory}} {{.HostConfig.PortBindings}}'").stdout
    print(f"  postgres container: {inspect.strip()}")
    check(inspect.startswith("true [ALL] [] [no-new-privileges:true] 1000:1000") and "map[]" in inspect,
          "postgres: read-only, no capabilities, no new privileges, server user, no published port")
    auth = srv("cd habit-tracker && docker compose exec -T postgres psql -U habits -d habits -Atc "
               "\"SELECT type || ' ' || auth_method FROM pg_hba_file_rules WHERE type = 'host' \"").stdout.split()
    locale = srv("cd habit-tracker && docker compose exec -T postgres psql -U habits -d habits -Atc "
                 "\"SELECT datlocprovider::text || ' ' || datlocale FROM pg_database WHERE datname = 'habits'\"").stdout
    check(set(auth[1::2]) == {"scram-sha-256"} and locale.strip() == "b C.UTF-8",
          "network logins need scram-sha-256; locale is PostgreSQL's own C.UTF-8")
    return tokens


# Tries to open a connection to each HOST:PORT given; prints the ones it reached.
PROBE = """
import socket, sys
for target in sys.argv[1:]:
    host, port = target.rsplit(":", 1)
    try:
        socket.create_connection((host, int(port)), timeout=3).close()
        print("reached", target)
    except OSError:
        pass
"""


def step_forwarded_address() -> None:
    """Only nginx, on the server itself, may tell the API who the visitor is."""
    say("4a. Only nginx, on the server itself, may tell the API who the visitor is")
    api_port = active_ports()[0]
    api_svc = active_api_service()
    fake = "203.0.113.9"
    host = client("seen-address", f"http://127.0.0.1:{api_port}/api", fake)
    check(host == fake, f"from the server itself (where nginx runs) the forwarded address is used ({host})")
    on_network = srv(
        f"docker run --rm -i --network habit-tracker-net {REGISTRY}-api:new python - "
        f"seen-address http://api:8000/api {fake}", input=CLIENT).stdout.strip()
    check(on_network.startswith("10.89.47.") and on_network != fake,
          f"a container next to the api can't claim another address (alias 'api' reaches {api_svc}): seen as {on_network}")
    api_ip = srv(f"docker inspect habit-tracker-{api_svc}-1 --format "
                 "'{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}'").stdout.strip()
    # A container of another app on the server: its own network, like the
    # owner's other apps. It tries the api's address and the published port.
    other = srv(f"docker run --rm -i --network bridge {REGISTRY}-api:new python - "
                f"{api_ip}:8000 172.17.0.1:{api_port}", input=PROBE).stdout.strip()
    check(other == "", f"a container of another app can't reach the api at all ({other or 'nothing reached'})")


def live_version_still_works(tokens: dict) -> None:
    """After going back: the live version's api against the tables this
    version's migrations left, started afresh (as after a server reboot), then
    everything it can do with them."""
    api = active_api_service()
    srv(f"cd habit-tracker && docker compose restart {api} 2>&1")
    for _ in range(60):
        if healthy():
            break
        time.sleep(1)
    check(healthy(), "the live version's api starts again on the migrated tables")
    result = client_run("exercise", tokens["phone_token"], check_rc=False)
    if result.returncode != 0:
        show(result)
        done = []
    else:
        done = json.loads(result.stdout)
    check(result.returncode == 0 and len(done) >= 6,
          f"the live version writes and reads on the migrated tables: {', '.join(done) or 'FAILED (above)'}")
    cleaned = srv(f"cd habit-tracker && docker compose exec -T {api} python -m app.cli housekeeping", check_rc=False)
    once = srv("cd habit-tracker && docker compose exec -T watchdog python -m app.watchdog once", check_rc=False)
    if cleaned.returncode != 0 or once.returncode != 0:
        show(cleaned)
        show(once)
    check(cleaned.returncode == 0 and "Housekeeping done" in cleaned.stdout and once.returncode == 0
          and "database       ok" in once.stdout,
          "the live version's clean-up job and watchdog run on the migrated tables")


# Runs inside prodtest-server during a deploy: eight accounts import one file
# after another, through nginx, so the switch always meets one that is being
# imported and others that wait. Like the website will, it sends a file again
# with the same id when the answer didn't arrive, and asks how it went.
IMPORT_PROBE = """
import http.client, json, os, ssl, sys, threading, time, uuid
from datetime import date, timedelta

stop_file, client, old_port, tokens = sys.argv[1], sys.argv[2], int(sys.argv[3]), sys.argv[4:]
ctx = ssl._create_unverified_context()
days = [(date.today() - timedelta(days=n)).isoformat() for n in range(3500)]
sent, problems, old_answered = [], [], [0]

def ask(n, method, path, body=None, headers={}):
    # An address of its own per account: nginx lets each send 6 files a minute.
    conn = http.client.HTTPSConnection("127.0.0.1", 443, context=ctx, timeout=60, source_address=(f"127.0.0.{10 + n}", 0))
    try:
        conn.request(method, path, body=body, headers={"Host": "web.habitspen.com", "X-Habits-Client": client,
                     "Authorization": f"Bearer {tokens[n]}", "Content-Type": "application/json", **headers})
        reply = conn.getresponse()
        return reply.status, reply.read().decode()
    finally:
        conn.close()

def patiently(n, *request):
    give_up = time.time() + 180
    while time.time() < give_up:
        try:
            status, text = ask(n, *request)
            if status in (200, 202):
                return json.loads(text)
            if status != 429:
                problems.append(f"{request[1]} -> {status}")
        except Exception as error:
            problems.append(f"{request[1]} -> {type(error).__name__}")
        time.sleep(1)
    raise SystemExit("no answer")

def person(n):
    while not os.path.exists(stop_file):
        habits = [str(uuid.uuid4()) for _ in range(10)]
        file = json.dumps({"mode": "merge",
            "habits": [{"id": h, "name": f"Imported {i}", "kind": "check", "start_date": days[-1],
                        "schedule": [{"start": days[-1], "weekdays": 127}]} for i, h in enumerate(habits)],
            "entries": [{"habit_id": h, "day": d, "value": 100, "note": "imported"} for h in habits for d in days]})
        key = str(uuid.uuid4())
        next_one = time.time() + 10.5  # 6 a minute are allowed
        now = patiently(n, "POST", "/api/import", file, {"X-Import-Id": key})
        while now["state"] in ("waiting", "running", "saving"):
            time.sleep(1)
            now = patiently(n, "GET", f"/api/imports/{key}")
        sent.append(now)
        while time.time() < next_one and not os.path.exists(stop_file):
            time.sleep(0.2)

def watch_old():
    while not os.path.exists(stop_file):
        try:
            conn = http.client.HTTPConnection("127.0.0.1", old_port, timeout=5)
            conn.request("GET", "/api/health")
            if conn.getresponse().status == 200:
                old_answered[0] = int(time.time() * 1000)
            conn.close()
        except Exception:
            pass
        time.sleep(0.1)

threads = [threading.Thread(target=person, args=(n,)) for n in range(len(tokens))] + [threading.Thread(target=watch_old)]
for thread in threads: thread.start()
for thread in threads: thread.join()
print(json.dumps({"sent": sent, "problems": problems, "old_answered": old_answered[0]}))
"""
IMPORTED_HABITS, IMPORTED_DAYS = 10, 3500  # per file above


class Imports:
    """Eight accounts of their own that import files while a deploy runs."""

    def __init__(self) -> None:
        self.people = [f"importer{n}@example.com" for n in range(8)]
        self.stop_file = f"/tmp/imports-stop-{int(time.time() * 1000)}"
        self.report: dict = {}

    def __enter__(self):
        tokens = [secrets.token_urlsafe(32) for _ in self.people]
        now = int(time.time() * 1000)
        for email, token in zip(self.people, tokens):
            psql("INSERT INTO users (email, password_hash, display_name, created_at, rev, email_verified)"
                 f" VALUES ('{email}', 'none', 'Importer', {now}, 0, true)")
            psql("INSERT INTO sessions (id, user_id, token_hash, device_name, platform, user_agent, ip, created_at,"
                 f" last_used_at, expires_at) SELECT '{uuid.uuid4()}', id, '{hashlib.sha256(token.encode()).hexdigest()}',"
                 f" 'Importer', 'android', '', '', {now}, {now}, {now + 86_400_000} FROM users WHERE email = '{email}'")
        self.proc = subprocess.Popen(
            ["docker", "exec", "-i", SERVER, "python3", "-", self.stop_file, PHONE_APP, str(active_ports()[0]), *tokens],
            stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        self.proc.stdin.write(IMPORT_PROBE.encode())
        self.proc.stdin.close()
        self.proc.stdin = None
        time.sleep(3)
        return self

    def __exit__(self, *_):
        as_root(f"touch {self.stop_file}", check_rc=False)
        out, err = self.proc.communicate(timeout=300)
        text = out.decode("utf-8", "replace").strip()
        try:
            self.report = json.loads(text)
        except ValueError:
            self.report = {"sent": [], "problems": [text[-500:], err.decode("utf-8", "replace")[-1500:]], "old_answered": 0}

    def saved(self) -> list[int]:
        """Of them together: habits, logged days, "Data imported" rows, files left."""
        theirs = "user_id IN (SELECT id FROM users WHERE email LIKE 'importer%')"
        return [int(psql(f"SELECT count(*) FROM {table} WHERE {theirs}{also}")) for table, also in
                (("habits", ""), ("entries", ""), ("activity", " AND kind = 'import'"), ("import_files", ""))]


def step_upgrade(tokens: dict, live: str) -> tuple[dict, tuple[str, str]]:
    """This working tree over the live version, as the owner merges it: first
    the deploy scripts and nginx files, if they changed (deploy/README.md,
    "Updating the deploy scripts"), with the server's .env as it is. Returns the
    data afterwards, and a habit made just before, with the moment, for the
    restore in step 6."""
    say(f"4. This working tree over the live version ({live[:9]}) while it runs")
    # The clean-up job's first run (1-3 minutes after any api start) changes
    # what it finds due, which moves the sync cursor. Run it now, so the
    # comparisons below see only what the deploys change.
    srv(f"cd habit-tracker && docker compose exec -T {active_api_service()} python -m app.cli housekeeping")
    # Made with the live version; step 6 restores the database to this moment.
    habit = client("add-habit", tokens["phone_token"], "Precious-habit")
    time.sleep(3)
    moment = datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M:%SZ")
    time.sleep(3)
    expected = summary(tokens["phone_token"])
    friend = summary(tokens["friend_token"])
    before_version = psql("SELECT version_num FROM alembic_version")
    added = [name for name in migrations() if name[:4] > before_version]
    print(f"  migrations this deploy adds: {', '.join(added) or 'none (the live version has the same tables)'}")
    compose_before = srv("sha256sum habit-tracker/docker-compose.yml").stdout

    def unchanged() -> bool:
        return (srv("sha256sum habit-tracker/docker-compose.yml").stdout == compose_before
                and env_value("IMAGE_TAG") == "prev" and healthy() and summary(tokens["phone_token"]) == expected)

    if scripts_sha(PREV) != scripts_sha():
        result = deploy("new")
        check(result.returncode != 0 and "deploy scripts on the server are not the ones" in result.stdout
              and unchanged(), "this version changes the deploy scripts: merged before installing them, the deploy"
              " stops and nothing changes")
        check(install_deploy_scripts().returncode == 0, "the owner installs this version's deploy scripts")
    else:
        installed = as_root("cd /usr/local/lib/habits-deploy && cat " + " ".join(SCRIPTS) + " | sha256sum")
        check(installed.stdout.split()[0] == scripts_sha(),
              "this version's deploy scripts are the live version's: nothing to install on the server")
    if nginx_changed():
        nginx = install_nginx()
        show(nginx)
        check(nginx.returncode == 0 and active_slot() == "blue",
              "this version changes the nginx files: the owner installs them, and the slot stays")

    with LiveTraffic(tokens["phone_token"], check_db=False) as broken_probe:
        result = deploy("broken")
    out = result.stdout
    print(f"  live traffic during broken upgrade deploy: {broken_probe.report}")
    check(result.returncode != 0 and "Going back to prev" in out and "Back on prev, and it answers" in out,
          "a deploy whose new version fails: migrated, then back to the live version")
    check(broken_probe.report["total"] >= 10 and not broken_probe.report["failures"],
          f"zero nginx errors during the failed deploy ({broken_probe.report['counts']})")
    version = psql("SELECT version_num FROM alembic_version")
    check(env_value("IMAGE_TAG") == "prev" and version == alembic_head() and "watchdog" in containers(),
          f"the live version serves on the migrated database (now at {version})")
    # A migration that itself writes to accounts (as 0017 did) shows up here:
    # make sure the change is meant, then allow for it.
    now = summary(tokens["phone_token"])
    check(now == expected and summary(tokens["friend_token"]) == friend,
          "both accounts read the same data after the migrations" + ("" if now == expected else f": {now}"))
    live_version_still_works(tokens)
    expected = summary(tokens["phone_token"])

    # With the server's .env as the live version left it: a version that
    # needs a new setting there stops here, naming it (rewrite this step then).
    with LiveTraffic(tokens["phone_token"], check_db=False) as upgrade_probe:
        result = deploy("new")
    out = result.stdout
    print(f"  live traffic during upgrade deploy (blue -> green): {upgrade_probe.report}")
    check(result.returncode == 0 and "Deployed new" in out and healthy(),
          "the deploy succeeds with the server's .env as it was (this version needs no new setting)")
    check(active_slot() == "green" and {"postgres", "api-green", "web-green", "backup", "watchdog"} <= containers()
          and "api-blue" not in containers() and "web-blue" not in containers(),
          "nginx switched atomically to green (18001/13001) and the blue containers are gone")
    check(upgrade_probe.report["total"] >= 10 and not upgrade_probe.report["failures"],
          f"zero nginx 502s during upgrade deploy blue -> green ({upgrade_probe.report['counts']})")
    check("[deploy] Health: " in out and "[deploy]   database ok" in out and "[deploy]   newest backup" in out,
          "the deploy waited on the detailed health check and printed its summary")
    check(summary(tokens["phone_token"]) == expected and summary(tokens["friend_token"]) == friend,
          "both accounts' data unchanged through the new API")
    check(table_owners() == {"habits_owner"} and api_logins() == {"habits_app"},
          "the tables still belong to the owner role; the api logs in as habits_app")
    env_before = srv("cat habit-tracker/.env").stdout
    added = srv("bash -s", input=(ROOT / "deploy" / "setup-server.sh").read_text(encoding="utf-8")).stdout
    check("nothing changed" in added and srv("cat habit-tracker/.env").stdout == env_before,
          "this version's setup-server.sh finds nothing to add and changes nothing")

    api_port = active_ports()[0]
    api_svc = active_api_service()
    check({"postgres", api_svc, "web-green", "backup", "watchdog"} <= containers(), "the watchdog runs next to the rest")
    image = srv("docker inspect habit-tracker-watchdog-1 --format '{{.Config.Image}}'").stdout.strip()
    watchdog_logins = set(psql("SELECT DISTINCT usename FROM pg_stat_activity"
                               " WHERE application_name = 'habits-watchdog'").split())
    once = srv("cd habit-tracker && docker compose exec -T watchdog python -m app.watchdog once", check_rc=False)
    print("\n".join("    | " + line for line in once.stdout.strip().splitlines()))
    check(image.endswith("-api:new") and once.returncode == 0 and "database       ok" in once.stdout
          and "api            ok" in once.stdout and "web            ok" in once.stdout
          and watchdog_logins <= {"habits_watchdog"},
          f"the watchdog is this version's ({image}) and probes active green slot via api/web aliases (habits_watchdog)")
    inspect = srv("docker inspect habit-tracker-watchdog-1 --format "
                  "'{{.HostConfig.ReadonlyRootfs}} {{.HostConfig.CapDrop}} {{.HostConfig.SecurityOpt}} "
                  "{{.Config.User}} {{.HostConfig.PortBindings}} {{range .Mounts}}{{.Source}}:{{.RW}} {{end}}'").stdout
    print(f"  watchdog container: {inspect.strip()}")
    check(inspect.startswith("true [ALL] [no-new-privileges:true] 1000:1000 map[]")
          and inspect.strip().endswith("/home/deploy/habit-tracker/backup/status:false"),
          "the watchdog: read-only, no capabilities, no ports, and only the backup status folder, read-only")

    details = srv(f"curl -s -w ' %{{http_code}}' 127.0.0.1:{api_port}/api/health/details", check_rc=False).stdout
    body, _, code = details.rpartition(" ")
    found = json.loads(body) if code == "200" else {}
    print(f"  detailed check: {json.dumps(found.get('summary'))}")
    check(code == "200" and found["database"]["ok"] and found["backups"]["found"] and found["disk"]["used_percent"] > 0,
          "the detailed health check answers on the server: database, disk, backups")
    forwarded = srv(f"curl -s -o /dev/null -w '%{{http_code}}' -H 'X-Forwarded-For: 203.0.113.9'"
                    f" 127.0.0.1:{api_port}/api/health/details", check_rc=False).stdout
    check(forwarded == "404", f"through nginx (with its X-Forwarded-For) it is refused ({forwarded})")

    starts = psql("SELECT count(*) FROM process_starts WHERE part = 'api' AND instance ="
                  " (SELECT instance FROM process_starts WHERE part = 'api' ORDER BY at DESC LIMIT 1)")
    check(starts == "2", f"the new api's two processes record one start between them ({starts} rows, one instance)")
    reply = srv(f"curl -s -D - -o /dev/null -H 'X-Request-ID: 0123456789abcdef0123456789abcdef'"
                f" 127.0.0.1:{api_port}/api/habits", check_rc=False).stdout.lower()
    lines = srv(f"cd habit-tracker && docker compose logs --no-log-prefix {api_svc}", check_rc=False).stdout.splitlines()
    parsed = [json.loads(line) for line in lines if line.startswith("{")]
    ours = [line for line in parsed if line.get("request_id") == "0123456789abcdef0123456789abcdef"]
    check("x-request-id: 0123456789abcdef0123456789abcdef" in reply and parsed and len(parsed) == len(lines)
          and ours and ours[-1]["status"] == 401,
          f"the api's logs are JSON lines ({len(parsed)} of {len(lines)}), each request's with its id, as in its reply")

    forced = set(psql("SELECT relname FROM pg_class WHERE relrowsecurity AND relforcerowsecurity"
                      " AND relnamespace = 'public'::regnamespace").split())
    with_account = set(psql("SELECT table_name FROM information_schema.columns"
                            " WHERE table_schema = 'public' AND column_name = 'user_id'").split()) | {"users"}
    check(len(with_account) > 10 and forced == with_account,
          f"row-level security is on and forced for every table with account data ({len(forced)} tables"
          + ("" if forced == with_account else f"; differs: {sorted(forced ^ with_account)}") + ")")
    refused = {
        "the api's login creates a table": psql("CREATE TABLE planted (x integer)", "habits_app"),
        "the api's login reads another account's rows without naming one": psql("SELECT count(*) FROM habits", "habits_app"),
        "the housekeeping login reads email addresses": psql("SELECT email FROM users", "habits_housekeeping"),
        "the backup login deletes": psql("DELETE FROM day_notes", "habits_backup"),
        "the watchdog login reads email addresses": psql("SELECT email FROM users", "habits_watchdog"),
        "the watchdog login reads activity": psql("SELECT count(*) FROM activity", "habits_watchdog"),
    }
    print("  " + "; ".join(f"{what}: {answer}" for what, answer in refused.items()))
    check(all("permission denied" in answer for what, answer in refused.items() if "reads another" not in what)
          and refused["the api's login reads another account's rows without naming one"] == "0",
          "each login is refused what isn't its job (and the api sees no rows without an account)")
    cleaned = srv(f"cd habit-tracker && docker compose exec -T {api_svc} python -m app.cli housekeeping", check_rc=False)
    check(cleaned.returncode == 0 and "Housekeeping done" in cleaned.stdout,
          "the clean-up job runs with its own login (habits_housekeeping)")
    return summary(tokens["phone_token"]), (habit, moment)


def step_second_deploy(tokens: dict, expected: dict) -> None:
    say("4b. A second deploy switches green -> blue with true zero downtime and keeps PostgreSQL untouched")
    pg_before = postgres_identity()
    backup_before = srv("docker inspect habit-tracker-backup-1 --format '{{.Id}}'").stdout.strip()
    with Imports() as imports:
        with LiveTraffic(tokens["phone_token"], check_db=True) as live_probe:
            result = deploy("new2")
    print(f"  live traffic during green -> blue deploy (including DB-backed /api/habits): {live_probe.report}")
    sent, stopped = imports.report["sent"], imports.report["old_answered"]
    across = [one for one in sent if one["created_at"] <= stopped <= (one["finished_at"] or 0)]
    again = psql("SELECT count(*) FROM imports WHERE attempts > 1")
    print(f"  imports during the deploy: {len(sent)}, {len(across)} of them under way when the old version stopped,"
          f" {again} begun again by the new one; answers that had to be asked for again: {imports.report['problems']}")
    check(len(sent) >= 6 and across and {one["state"] for one in sent} == {"done"},
          "files sent before, during and after the switch are all imported")
    saved = imports.saved()
    check(saved == [len(sent) * IMPORTED_HABITS, len(sent) * IMPORTED_HABITS * IMPORTED_DAYS, len(sent), 0],
          f"each of them exactly once, and no file is left on the server ({saved})")
    pg_after = postgres_identity()
    backup_after = srv("docker inspect habit-tracker-backup-1 --format '{{.Id}}'").stdout.strip()
    check(result.returncode == 0 and "now owned by" not in result.stdout,
          "the deploy succeeds, and no table changes hands")
    check(active_slot() == "blue" and {"postgres", "api-blue", "web-blue", "backup", "watchdog"} <= containers()
          and "api-green" not in containers() and "web-green" not in containers(),
          "nginx switched atomically from green to blue (18000/13000) and drained/removed green")
    check(live_probe.report["total"] >= 12 and not live_probe.report["failures"],
          f"TRUE ZERO DOWNTIME: 0 errors across {live_probe.report['total']} live HTTPS requests ({live_probe.report['counts']})")
    check(pg_before == pg_after and "keeping PostgreSQL running" in result.stdout,
          "PostgreSQL stayed running with zero restart when the database image fingerprint did not change")
    check(backup_before == backup_after and "Backup container unchanged" in result.stdout,
          "backup container stayed running unchanged")
    check(summary(tokens["phone_token"]) == expected, "data unchanged")
    check(api_logins() == {"habits_app"}, "the api still logs in as habits_app")
    api_port = active_ports()[0]
    codes = srv("for path in docs openapi.json health; do"
                f" curl -s -o /dev/null -w '%{{http_code}} ' 127.0.0.1:{api_port}/api/$path; done").stdout.split()
    check(codes == ["404", "404", "200"], f"/api/docs and /api/openapi.json are not served ({' '.join(codes)})")
    logs = srv("docker ps --format '{{.Names}}' | xargs docker inspect --format "
               "'{{.Name}} {{.HostConfig.LogConfig.Type}} {{index .HostConfig.LogConfig.Config \"max-size\"}} "
               "{{index .HostConfig.LogConfig.Config \"max-file\"}}'").stdout.splitlines()
    print("  logs: " + "; ".join(logs))
    check(len(logs) >= 4 and all(line.split()[1:] == ["local", "10m", "5"] for line in logs),
          "every running container's log is capped (5 files of 10 MB)")


def step_refused_deploys(tokens: dict, expected: dict) -> None:
    say("4c. Deploys that ask for too much, or need newer scripts, stop before changing anything")
    compose_before = srv("sha256sum habit-tracker/docker-compose.yml").stdout
    base = (ROOT / "deploy" / "docker-compose.yml").read_text(encoding="utf-8")
    api = "  api-blue:\n    <<: *api-service\n"
    # The web service has no volumes of its own (a second "volumes:" key would
    # only make the file unreadable, a different refusal).
    web = "  web-blue:\n    <<: *web-service\n"
    for what, text in (
        ("mounting the server's /", base.replace(web, web + "    volumes: ['/:/host']\n")),
        ("mounting the backup status folder writable", base.replace(web, web + "    volumes: ['./backup/status:/status']\n")),
        ("a privileged container", base.replace(api, api + "    privileged: true\n")),
        ("another image", base.replace("ghcr.io/habitspen/habitspen-web:", "docker.io/library/nginx:")),
    ):
        result = deploy("new", compose=text)
        check(result.returncode != 0 and "STOPPED before changing anything" in result.stdout
              and "deploys don't allow" in result.stdout, f"a compose file {what} is refused")
    result = deploy("new", sha="0" * 64)
    check(result.returncode != 0 and "deploy scripts on the server are not the ones" in result.stdout,
          "a version needing other deploy scripts stops, asking to install them")
    check(srv("sha256sum habit-tracker/docker-compose.yml").stdout == compose_before
          and env_value("IMAGE_TAG") == "new2" and healthy(), "compose file and version unchanged; the site serves")
    # 29 December 2026: "nginx -t" passed, but the running nginx refused every
    # reload, and the deploy stopped the version visitors were still sent to.
    zone = "/etc/nginx/conf.d/another-site.conf"
    as_root(f"echo 'limit_req_zone $binary_remote_addr zone=another:1m rate=1r/s;' > {zone} && nginx -s reload && sleep 2"
            f" && echo 'limit_req_zone $remote_addr zone=another:1m rate=1r/s;' > {zone} && nginx -t")
    running = containers()
    with LiveTraffic(tokens["phone_token"], check_db=True) as probe:
        result = deploy("new")
    check(result.returncode != 0 and "STOPPED before changing anything" in result.stdout
          and "while previously it used" in result.stdout + result.stderr
          and containers() == running and env_value("IMAGE_TAG") == "new2",
          "an nginx that refuses new settings stops the deploy, with nginx's reason")
    check(probe.report["total"] >= 10 and not probe.report["failures"],
          f"and no visitor notices ({probe.report['counts']})")
    as_root(f"rm {zone} && nginx -s reload")
    check(summary(tokens["phone_token"]) == expected, "data unchanged")


def objects() -> list[dict]:
    out = mc("ls", "--recursive", "--json", f"local/{BUCKET}").stdout
    return [json.loads(line) for line in out.splitlines() if line.strip()]


def step_backups() -> None:
    say("5. Backups reach MinIO, encrypted, and can't be deleted with the server's key")
    status = restore = {}
    for _ in range(90):
        status = json.loads(srv("cat habit-tracker/backup/status/backup.json 2>/dev/null || echo {}").stdout)
        restore = json.loads(srv("cat habit-tracker/backup/status/restore-check.json 2>/dev/null || echo {}").stdout)
        if status.get("ok") and restore.get("checked_at"):
            break
        time.sleep(5)
    print(f"  backup.json: {json.dumps(status)}")
    print(f"  restore-check.json: {json.dumps({k: restore.get(k) for k in ('checked_at', 'ok', 'message')})}")
    check(status.get("ok") is True and status.get("last_good_backup_at") is not None,
          "the status file has the time of the last good backup")
    check(restore.get("ok") is True, "the first restore check restored the backup and matched the live database")
    logs = srv("cd habit-tracker && docker compose logs backup").stdout
    check("OK: last good backup at" in logs, "the backup container logs the last good backup")
    # The first restore check above ran on the live version's first start.
    # Now both again, with this version, as the backup role (habits_backup).
    backup = srv("bash habit-tracker/backups.sh backup-now", check_rc=False)
    check(backup.returncode == 0 and "OK: last good backup" in backup.stderr,
          "a base backup works as the backup role")
    restore = srv("bash habit-tracker/backups.sh check", check_rc=False)
    print("\n".join("    | " + line for line in restore.stderr.strip().splitlines()[-12:]))
    check(restore.returncode == 0 and "restore check passed" in restore.stderr,
          "a restore check as the backup role restores the latest backup and matches the live database exactly")
    # P16: running backups.sh check with a different key in the environment must
    # not restart the live PostgreSQL container (backups.sh passes --no-deps).
    pg_before_p16 = postgres_identity()
    srv(f"BACKUP_ENCRYPTION_KEY={'0' * 64} bash habit-tracker/backups.sh check 'not-a-time'", check_rc=False)
    check(postgres_identity() == pg_before_p16,
          "backups.sh check with another BACKUP_ENCRYPTION_KEY leaves the live database untouched (P16)")
    # Sending the latest changes on a database that wrote nothing since the
    # last WAL switch: the switch alone would name an empty file that is never
    # sent (a restore on a quiet night once stopped at this step).
    flushes = [srv("cd habit-tracker && docker compose run --rm --no-deps backup habits-backup flush", check_rc=False)
               for _ in range(2)]
    check(all(f.returncode == 0 and "every change so far is in the bucket" in f.stderr for f in flushes),
          "sending the latest changes works twice in a row, the second time with nothing new written")

    listing = objects()
    data = [o["key"] for o in listing if o["key"].endswith((".zst", ".br", ".lz4"))]
    wal = [k for k in data if k.startswith("habits/wal_005/")]
    base = [k for k in data if k.startswith("habits/basebackups_005/")]
    print(f"  in the bucket: {len(listing)} files, {len(wal)} WAL files, {len(base)} base backup parts")
    check(len(wal) > 0 and len(base) > 0, "WAL files and base backups are in the bucket")
    plain = []
    for key in data:
        raw = run("docker", "exec", MINIO, "mc", "cat", f"local/{BUCKET}/{key}", input=b"").stdout
        if raw[:4] == b"\x28\xb5\x2f\xfd" or b"owner@example.com" in raw or b"Walk 8,000" in raw:
            plain.append(key)
    check(not plain, f"all {len(data)} data files are encrypted (no compression header, no readable data)")

    victim = f"local/{BUCKET}/{wal[0]}".replace("local/", "backupkey/", 1)
    denied = mc("rm", victim, check_rc=False)
    check(denied.returncode != 0 and "Access Denied" in denied.stderr + denied.stdout,
          "the server's key is refused when it tries to delete a backup")
    versions = json.loads(mc("ls", "--versions", "--json", f"local/{BUCKET}/{wal[0]}").stdout.splitlines()[0])
    locked = mc("rm", "--version-id", versions["versionId"], f"local/{BUCKET}/{wal[0]}", check_rc=False)
    check(locked.returncode != 0, "even the bucket's owner key can't delete a locked version within 30 days")


# A Backblaze account without a card, per day: about 2,500 "Class B" requests (reading a file or
# its details) and 2,500 "Class C" ones (listing, and most others); uploads
# and deletions ("Class A") are free. Over the limit, Backblaze answers 403
# until midnight UTC (it stopped prompt 9's first deploy). The S3 calls of
# each class, as MinIO's trace names them:
CLASS_A = {"PutObject", "DeleteObject", "DeleteMultipleObjects", "CopyObject", "NewMultipartUpload",
           "PutObjectPart", "CompleteMultipartUpload", "AbortMultipartUpload"}
CLASS_B = {"GetObject", "HeadObject"}


def bucket_calls(seconds: int, during) -> list[tuple[float, str]]:
    """Every S3 call MinIO answers for `seconds`, as (time, call), while
    `during()` runs."""
    traced: dict[str, str] = {}

    def trace() -> None:
        traced["out"] = run("docker", "exec", MINIO, "timeout", str(seconds), "mc", "admin", "trace", "--json",
                            "local", check_rc=False).stdout

    thread = threading.Thread(target=trace)
    thread.start()
    time.sleep(3)  # listening
    during()
    thread.join()
    calls = []
    for line in traced.get("out", "").splitlines():
        try:
            call = json.loads(line)
            at = datetime.strptime(call["time"][:19], "%Y-%m-%dT%H:%M:%S").replace(tzinfo=timezone.utc)
        except (ValueError, KeyError, TypeError):
            continue
        calls.append((at.timestamp(), str(call.get("api", "")).removeprefix("s3.")))
    return calls


def by_class(calls: list[tuple[float, str]]) -> tuple[int, int]:
    """(Class B, Class C) requests among `calls`."""
    b = sum(1 for _, api in calls if api in CLASS_B)
    c = sum(1 for _, api in calls if api and api not in CLASS_B and api not in CLASS_A)
    return b, c


def step_bucket_requests() -> None:
    say("5b. What the backups ask of the bucket stays far inside the daily allowance of an account without a card")
    # A new backup container (nothing kept from before) with a round every
    # 5 seconds instead of every 5 minutes, and every call MinIO answers
    # traced: 75 s of starting up (its one listing; the watchdog notices the
    # new container), then 150 s of a quiet server, with one WAL file sent on
    # purpose in the middle to see what a WAL file costs.
    settle, quiet = 75, 150
    set_env("BACKUP_LOOP_SECONDS", "5")
    since = srv("date -u +%Y-%m-%dT%H:%M:%SZ").stdout.strip()
    marks: dict[str, int] = {}

    def archived() -> int:
        return int(psql("SELECT archived_count FROM pg_stat_archiver") or 0)

    def meanwhile() -> None:
        srv("cd habit-tracker && docker compose up -d backup 2>&1")
        time.sleep(settle)
        marks["quiet"] = int(srv("date +%s").stdout.strip())  # MinIO's clock: the same machine
        before = archived()
        time.sleep(quiet / 2)
        psql("SELECT pg_create_restore_point('rehearsal-5b'), pg_switch_wal()")
        time.sleep(quiet / 2)
        marks["sent"] = archived() - before

    calls = bucket_calls(settle + quiet + 45, meanwhile)
    logs = srv(f"cd habit-tracker && docker compose logs --no-log-prefix --since {since} backup").stdout
    rounds = logs.count("OK: last good backup at") + logs.count("PROBLEM: ")
    listings = logs.count("asked the bucket for its list of base backups")
    start = [call for call in calls if call[0] < marks["quiet"]]
    quiet_calls = [call for call in calls if call[0] >= marks["quiet"]]
    start_b, start_c = by_class(start)
    quiet_b, quiet_c = by_class(quiet_calls)
    uploads = sum(1 for _, api in quiet_calls if api == "PutObject")
    sent = marks["sent"]
    print(f"  {rounds} rounds, {listings} listing(s). Starting up: {start_b} Class B, {start_c} Class C."
          f" The quiet {quiet} s: {sent} WAL files sent ({uploads} uploads), {quiet_b} Class B, {quiet_c} Class C")
    check(listings == 1 and rounds >= 30,
          f"the backup container asked the bucket for its list once in {rounds} rounds (it used to ask"
          " three times a round)")
    check(sent >= 1 and uploads >= 1 and quiet_b + quiet_c == 0,
          f"sending WAL files costs only uploads, which are free ({sent} sent, no other request; each used to"
          " cost about 8 lookups)")
    check(sent <= 2, f"a quiet server sent {sent} WAL files in {quiet} s, one of them on purpose (nothing writes"
          " to the database every minute: the watchdog saves its time every 10 minutes)")
    # Production: a round every 5 minutes, and a listing after each start,
    # after the daily base backup and every 6 hours: about 6 a day.
    per_day = (6 * start_b, 6 * start_c)
    check(max(per_day) < 1000, f"a day of rounds costs about {per_day[0]} Class B and {per_day[1]} Class C"
          " requests (an account without a card: about 2,500 of each)")
    set_env("BACKUP_LOOP_SECONDS", "300")
    srv("cd habit-tracker && docker compose up -d backup 2>&1")


def step_point_in_time(tokens: dict, point: tuple[str, str]) -> dict:
    say("6. A point-in-time restore to before this deploy brings back a habit deleted afterwards")
    habit, moment = point
    identity_before = json.loads(client("identity", tokens["phone_token"]))
    client("delete-habit", tokens["phone_token"], habit)
    gone = summary(tokens["phone_token"])
    check("Precious-habit" not in gone["habits"] and gone["deleted_habits"].get(habit) == "",
          f"the habit was deleted after {moment}, and its name went with it")
    result = srv(f"bash habit-tracker/backups.sh check '{moment}'", check_rc=False)
    print("\n".join("    | " + line for line in result.stderr.strip().splitlines()[-14:]))
    check(result.returncode == 0 and "worked" in result.stderr,
          "a throwaway restore as of that moment works (a copy without the app's roles, read as its superuser)")
    result = srv(f"bash habit-tracker/backups.sh restore '{moment}' --yes", check_rc=False)
    print("\n".join("    | " + line for line in (result.stdout + result.stderr).strip().splitlines()[-14:]))
    back = summary(tokens["phone_token"])
    check(result.returncode == 0 and "Precious-habit" in back["habits"] and habit not in back["deleted_habits"],
          "after the restore, the deleted habit is back")
    out = result.stdout + result.stderr
    check("Bringing the restored database up to this version" in out and table_owners() == {"habits_owner"}
          and api_logins() == {"habits_app"} and psql("SELECT version_num FROM alembic_version") == alembic_head()
          and psql("SELECT count(*) FROM pg_roles WHERE rolname = 'habits_watchdog'") == "1",
          "the restored database (from before this deploy) got this version's roles and tables before the site started")
    check(srv("ls -d habit-tracker/postgres-before-restore-*", check_rc=False).returncode == 0,
          "the replaced database is kept aside")
    identity = json.loads(client("identity", tokens["phone_token"]))
    print(f"  database identity: {identity_before} -> {identity}")
    check(identity["id"] != identity_before["id"] and identity["after_restore"] == "discard",
          "sync replies name a new database: phones keep only changes they never sent")
    client("add-habit", tokens["phone_token"], "Made-after-the-restore")
    time.sleep(2)
    flushed = srv("cd habit-tracker && docker compose run --rm backup habits-backup flush", check_rc=False)
    check(flushed.returncode == 0, "the restored database keeps sending its changes to the bucket")
    return summary(tokens["phone_token"])


def step_failed_later_deploy(tokens: dict, expected: dict) -> None:
    say("7. A later deploy that fails its health check rolls back with zero downtime")
    slot_before = active_slot()
    with LiveTraffic(tokens["phone_token"], check_db=True) as live_probe:
        result = deploy("broken")
    print(f"  live traffic during broken later deploy: {live_probe.report}")
    check(result.returncode != 0 and "Going back to new2" in result.stdout and "Back on new2, and it answers" in result.stdout,
          "went back to the previous version")
    check(live_probe.report["total"] >= 10 and not live_probe.report["failures"],
          f"zero downtime during broken deploy & rollback ({live_probe.report['counts']})")
    check(healthy() and env_value("IMAGE_TAG") == "new2" and active_slot() == slot_before,
          f"the previous version still serves on the {slot_before} slot")
    check(summary(tokens["phone_token"]) == expected, "data unchanged")


def power_cut_during(tag: str, moment: str) -> None:
    """Starts a deploy, takes the server's power away when it says ``moment``, and
    starts the server again, with what starts by itself on the real one."""
    sending = subprocess.Popen(
        ["docker", "exec", "-i", SERVER, "bash", "-c",
         f"{SSH} -i /root/github_key deploy@127.0.0.1 'habits-deploy {tag} {scripts_sha()} github-actions' 2>&1"],
        stdin=subprocess.PIPE, stdout=subprocess.PIPE)
    assert sending.stdin is not None and sending.stdout is not None
    sending.stdin.write(b"no-registry-login\n" + (ROOT / "deploy" / "docker-compose.yml").read_bytes())
    sending.stdin.close()
    said = ""
    for line in sending.stdout:
        said += line.decode("utf-8", "replace")
        if moment in said:
            break
    else:
        raise SystemExit(f"the deploy never said {moment!r}:\n{said}")
    run("docker", "kill", SERVER)
    sending.wait(timeout=60)
    run("docker", "start", SERVER)
    for _ in range(120):
        if run("docker", "exec", SERVER, "docker", "info", check_rc=False).returncode == 0:
            break
        time.sleep(1)
    as_root("chgrp docker /var/run/docker.sock && chmod 660 /var/run/docker.sock && /usr/sbin/sshd && nginx")


def comes_back() -> str:
    """The version visitors get through nginx once the server answers again, or ""."""
    ask = " && ".join(f"curl -fsSk -o /dev/null --max-time 5 --resolve {DOMAIN}:443:127.0.0.1 https://{DOMAIN}{path}"
                      for path in ("/api/health", "/login"))
    until = time.monotonic() + 180
    while as_root(ask, check_rc=False).returncode != 0:
        if time.monotonic() > until:
            return ""
        time.sleep(1)
    image = srv(f"docker inspect habit-tracker-api-{active_slot()}-1 --format '{{{{.Config.Image}}}}'").stdout
    return image.strip().rsplit(":", 1)[-1]


def step_power_cut(tokens: dict, expected: dict) -> None:
    say("7b. The server loses its power in the middle of a deploy")
    slot = active_slot()
    power_cut_during("broken", "Waiting for the")
    back = comes_back()
    check(back == "new2" and active_slot() == slot,
          f"before the switch: it starts again by itself with the earlier version ({back or 'never answered'})")
    check(summary(tokens["phone_token"]) == expected, "data unchanged")
    power_cut_during("new", "Draining and stopping")
    back = comes_back()
    check(back == "new" and active_slot() != slot,
          f"just after the switch: it starts again by itself with the new version ({back or 'never answered'})")
    check(summary(tokens["phone_token"]) == expected, "data unchanged")
    with LiveTraffic(tokens["phone_token"], check_db=True) as probe:
        result = deploy("new2")
    check(result.returncode == 0 and comes_back() == "new2" and not probe.report["failures"]
          and len([name for name in containers() if name.startswith("api-")]) == 1,
          f"the next deploy works, tidies up, and no visitor notices ({probe.report['counts']})")


def step_server_lost(tokens: dict, expected: dict) -> None:
    say("8. The server is lost: a new one restores everything from the bucket")
    identity_before = json.loads(client("identity", tokens["phone_token"]))
    # It is lost while a file waits for its import, and the last backup was
    # made just then (the api is stopped, or it would import the file).
    srv(f"cd habit-tracker && docker compose stop {active_api_service()}")
    waiting, now = str(uuid.uuid4()), int(time.time() * 1000)
    psql("WITH one AS (INSERT INTO imports (user_id, id, state, size, attempts, created_at)"
         f" SELECT id, '{waiting}', 'waiting', 12, 0, {now} FROM users WHERE email = 'friend@example.com' RETURNING *)"
         " SELECT count(*) FROM one")
    psql(f"INSERT INTO import_files (user_id, import_id, content) SELECT user_id, id, 'planted file' FROM imports WHERE id = '{waiting}'")
    planted = psql("SELECT count(*) FROM import_files")
    backup = srv("bash habit-tracker/backups.sh backup-now", check_rc=False)
    check(planted == "1" and backup.returncode == 0, "a backup is made while a file waits for its import")
    srv("cd habit-tracker && docker compose run --rm --no-deps backup habits-backup flush")
    # The saved settings come over without IMAGE_TAG, as deploy/README.md says
    # ("After losing the server"): nothing has run on the new server yet.
    srv("cd habit-tracker && docker compose --profile blue --profile green down && cd && mv habit-tracker habit-tracker-lost"
        " && mkdir habit-tracker && grep -vE '^(IMAGE_TAG|COMPOSE_PROFILES)=' habit-tracker-lost/.env > habit-tracker/.env")
    added = srv("bash -s", input=(ROOT / "deploy" / "setup-server.sh").read_text(encoding="utf-8")).stdout
    check("IMAGE_TAG" in added and env_value("IMAGE_TAG") == "",
          "on a new server, setup-server.sh leaves the version empty: nothing has run there yet")
    result = deploy("new2")
    check(result.returncode != 0 and "RESTORE_FROM_BACKUP=latest" in result.stdout and not containers(),
          "without being told to restore, the deploy stops before starting an empty database")
    # A time without its zone can't be read, so the restore fails after the
    # switch (tracker P24): with no earlier version here, nothing may start.
    set_env("RESTORE_FROM_BACKUP", "2026-11-20 14:05")
    result = deploy("new2")
    show(result)
    check(result.returncode != 0 and "There is no earlier version to go back to" in result.stdout + result.stderr
          and not containers() and env_value("RESTORE_FROM_BACKUP") == "2026-11-20 14:05",
          "a restore that fails on a new server starts nothing and keeps the restore setting")
    set_env("RESTORE_FROM_BACKUP", "latest")
    result = deploy("new2")
    check(result.returncode == 0 and "Restoring the database from the backups" in result.stdout,
          "with RESTORE_FROM_BACKUP=latest, the deploy restores and starts")
    check(summary(tokens["phone_token"]) == expected, "everything is back, including the latest change")
    check(env_value("RESTORE_FROM_BACKUP") == "", "the restore setting removed itself")
    ended = ""
    for _ in range(45):
        ended = psql(f"SELECT state || ': ' || coalesce(message, '') FROM imports WHERE id = '{waiting}'")
        if not ended.startswith("waiting"):
            break
        time.sleep(2)
    check(psql("SELECT count(*) FROM import_files") == "0"
          and ended == "failed: The import was interrupted. Nothing changed.",
          f"the file that waited isn't in the backup, and its import says so ({ended})")
    identity = json.loads(client("identity", tokens["phone_token"]))
    print(f"  database identity: {identity_before} -> {identity}")
    check(identity["id"] != identity_before["id"] and identity["after_restore"] == "resend",
          "sync replies name a new database: phones send everything they hold")


def cleanup() -> None:
    run("docker", "rm", "-fv", SERVER, B2_FRONT, MINIO, check_rc=False)
    run("docker", "network", "rm", NETWORK, check_rc=False)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--keep", action="store_true", help="leave the containers running afterwards")
    parser.add_argument("--skip-build", action="store_true", help="reuse the images from an earlier run")
    parser.add_argument("--live", metavar="COMMIT", help="rehearse from this commit, not the one deployed last")
    args = parser.parse_args()
    # Docker Compose prints characters like "✓"; Windows' default encoding for
    # output sent to a file can't write them.
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    live, source = live_commit(args.live)
    say(f"The live version: {live[:9]} ({source})")
    PREV.update(deploy_files(live, (*SCRIPTS, "deploy-install.sh", "docker-compose.yml", "setup-server.sh",
                                    *NGINX_FILES)))
    # Versions from before 29 December 2026 don't have it.
    if run("git", "-C", str(ROOT), "cat-file", "-e", f"{live}:deploy/habits-reboot", check_rc=False).returncode == 0:
        PREV.update(deploy_files(live, ("habits-reboot",)))
    cleanup()
    run("docker", "network", "create", *LABEL, NETWORK)
    started = time.time()
    try:
        build_images(live, args.skip_build)
        endpoint = start_minio()
        start_server()
        step_deploy_key()
        step_not_set_up()
        step_wrong_key(endpoint)
        step_failed_first_deploy()
        tokens = step_first_deploy()
        expected, point = step_upgrade(tokens, live)
        step_forwarded_address()
        step_second_deploy(tokens, expected)
        step_refused_deploys(tokens, expected)
        step_backups()
        step_bucket_requests()
        expected = step_point_in_time(tokens, point)
        step_failed_later_deploy(tokens, expected)
        step_power_cut(tokens, expected)
        step_server_lost(tokens, expected)
    finally:
        if not args.keep:
            cleanup()
    failed = [what for ok, what in results if not ok]
    say(f"{len(results) - len(failed)} of {len(results)} checks passed in {(time.time() - started) / 60:.1f} min"
        f" (from the live version {live[:9]})")
    for what in failed:
        print(f"  FAILED: {what}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
