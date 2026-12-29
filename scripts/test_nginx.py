"""The repo's nginx files, installed and checked the way the server runs them.

    backend/.venv/Scripts/python scripts/test_nginx.py [--skip-build] [--keep]

In an nginx 1.24 container laid out like Ubuntu's (conf.d plus
sites-available/sites-enabled, another site already there), with a throwaway
certificate where certbot keeps the real one:

  0. New files that pass "nginx -t" but that a running nginx refuses (a
     rate-limit zone in use gets another key): nginx-install.sh and
     habits-switch-slot say so and visitors keep the old version; after a
     restart of nginx both work. On 29 December 2026 they reported success, and
     the deploy stopped the version visitors were still sent to.
  1. deploy/nginx-install.sh installs the four files; "nginx -t" passes and
     nginx reloads. Running it again changes nothing. A broken file is put
     back and nginx keeps serving. deploy/habits-switch-slot changes from one
     version of the site to the other while visitors keep coming: none of them
     sees an error, and afterwards everybody gets the new one.
  2. The API and web app images built from this tree run behind it exactly as
     on the server (nginx reaches them on 127.0.0.1:18000 and :13000), with
     the production settings (API docs off).
  3. Every kind of reply (web pages, the API, an API error, nginx's own 429
     and 413 refusals, a missing page) carries each security header exactly
     once (HSTS, nosniff, no framing, same-origin referrers), "Server: nginx"
     without a version, and no "X-Powered-By". Plain http only redirects.
  4. /api/docs and /api/openapi.json are not served.
  5. Request ids: nginx makes one for every request (replacing any the caller
     sent), the API returns it and puts it in its error replies, nginx's own
     refusals carry it too, and its access log records it. The detailed health
     check is refused through nginx, and a stopped API gets a JSON 502.
  6. Bulk import (/api/import): reaches the API (401 when signed out), accepts
     bodies over 1 MB (up to 16 MB), refuses over 16 MB with 413, and caps
     requests with its own rate limit (6 a minute, bursts of 3).
  7. What follows the "?" in an address (the words searched for in the
     journal) is in neither the access log nor the error log.

Needs Docker Desktop. About a minute with images built before; --skip-build
reuses the images of an earlier run. --keep leaves the containers running
(remove them with: docker rm -fv nginxtest-nginx nginxtest-api nginxtest-web nginxtest-pg).
"""

import argparse
import contextlib
import http.client
import json
import re
import ssl
import subprocess
import sys
import time
from collections import Counter
from collections.abc import Callable, Iterator
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from tool_images import dev_postgres_image, pull, tool_image

ROOT = Path(__file__).resolve().parent.parent
SITE_DOMAIN = "habitspen.com"
WWW_DOMAIN = "www.habitspen.com"
DOMAIN = "web.habitspen.com"
NGINX, API, WEB, PG = "nginxtest-nginx", "nginxtest-api", "nginxtest-web", "nginxtest-pg"
# On what this script makes. It removes its containers with their volumes
# (docker rm -fv), so none is left behind.
LABEL = ("--label", "project=habit-tracker")
API_IMAGE, WEB_IMAGE = "habits-nginxtest-api:latest", "habits-nginxtest-web:latest"
SECURITY = {
    "Strict-Transport-Security": "max-age=31536000",
    "X-Content-Type-Options": "nosniff",
    "X-Frame-Options": "DENY",
    "Referrer-Policy": "same-origin",
    "Permissions-Policy": "camera=(), microphone=(), geolocation=(), payment=(), usb=()",
    "Cross-Origin-Opener-Policy": "same-origin",
    "Content-Security-Policy": (
        "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; "
        "img-src 'self' data: blob:; font-src 'self'; connect-src 'self'; object-src 'none'; "
        "base-uri 'self'; form-action 'self'; frame-ancestors 'none'; upgrade-insecure-requests"
    ),
}
# The certbot files the site includes, as certbot writes them.
OPTIONS_SSL = """ssl_session_cache shared:le_nginx_SSL:10m;
ssl_session_timeout 1440m;
ssl_session_tickets off;
ssl_protocols TLSv1.2 TLSv1.3;
ssl_prefer_server_ciphers off;
ssl_ciphers "ECDHE-ECDSA-AES128-GCM-SHA256:ECDHE-RSA-AES128-GCM-SHA256:ECDHE-ECDSA-AES256-GCM-SHA384:ECDHE-RSA-AES256-GCM-SHA384:ECDHE-ECDSA-CHACHA20-POLY1305:ECDHE-RSA-CHACHA20-POLY1305:DHE-RSA-AES128-GCM-SHA256:DHE-RSA-AES256-GCM-SHA384";
"""

# The other version of the site, which runs next to the first one during a
# deploy: here something that answers 203 to everything, so an answer tells
# which version it came from.
BLUE, GREEN = "200", "203"
GREEN_VERSION = b"server { listen 127.0.0.1:18001; listen 127.0.0.1:13001; return 203; }\n"
# Stands in for the version visitors have, before the real one is started.
BLUE_VERSION = b"server { listen 127.0.0.1:18000; listen 127.0.0.1:13000; return 200; }\n"
# Visitors who ask again as soon as they have an answer, always as somebody new
# (another address), so the limits per visitor don't stop them.
VISITORS = f"""
visit() {{
    n=0
    while [ ! -e /tmp/enough ]; do
        n=$((n + 1))
        curl -sk -o /dev/null -w '%{{http_code}}\\n' --max-time 30 --interface "127.$1.$((n / 250)).$((n % 250 + 1))" \\
            --resolve "{DOMAIN}:443:127.0.0.1" "https://{DOMAIN}$2"
    done
}}
visit 1 /api/health & visit 2 /login & visit 3 /api/health & visit 4 /login & wait
"""

results: list[tuple[bool, str]] = []


def check(ok: bool, what: str) -> None:
    results.append((ok, what))
    print(f"  {'PASS' if ok else 'FAIL'}  {what}", flush=True)


def say(message: str) -> None:
    print(f"\n=== {message}", flush=True)


def run(*args: str, input: bytes | None = None, check_rc: bool = True) -> subprocess.CompletedProcess:
    result = subprocess.run(args, input=input, capture_output=True)
    result.stdout = result.stdout.decode("utf-8", "replace")
    result.stderr = result.stderr.decode("utf-8", "replace")
    if check_rc and result.returncode != 0:
        print(result.stdout, result.stderr, sep="\n")
        raise SystemExit(f"failed: {' '.join(args)}")
    return result


def in_nginx(command: str, input: bytes | None = None, check_rc: bool = True) -> subprocess.CompletedProcess:
    return run("docker", "exec", "-i", NGINX, "bash", "-c", command, input=input, check_rc=check_rc)


def eventually(happened: Callable[[], bool], seconds: int = 60) -> bool:
    """Whether it happens at all: the limit is for "never", not a measure of speed."""
    until = time.monotonic() + seconds
    while not happened():
        if time.monotonic() > until:
            return False
        time.sleep(0.1)
    return True


def workers() -> set[str]:
    """The processes of nginx that answer visitors (its first one, number 1, starts them)."""
    return set(in_nginx("grep -lE '^PPid:[[:space:]]+1$' /proc/[0-9]*/status 2>/dev/null || true").stdout.split())


@contextlib.contextmanager
def changeover() -> Iterator[None]:
    """For what makes nginx read its settings again. Afterwards they hold for every visitor.

    "nginx -s reload" only asks for it and returns at once: for about a tenth
    of a second more, the processes with the old settings answer visitors next
    to the new ones. On the server that is harmless, because the old version
    keeps running meanwhile. A check that comes so early meets either of them
    (28 December 2026: six 502s on GitHub, none on a slower PC).
    """
    old = workers()
    yield
    if not eventually(lambda: not old & workers()):
        raise SystemExit("a minute later nginx still answers with its old settings: it never took the new ones")


@contextlib.contextmanager
def visitors() -> Iterator[Counter[str]]:
    """Visitors all the while; afterwards, how often they got which answer."""
    seen: Counter[str] = Counter()
    in_nginx("rm -f /tmp/enough")
    people = subprocess.Popen(["docker", "exec", NGINX, "bash", "-c", VISITORS], stdout=subprocess.PIPE, text=True)
    assert people.stdout is not None
    # They are there before anything changes.
    seen.update(people.stdout.readline().strip() for _ in range(20))
    try:
        yield seen
    finally:
        in_nginx("touch /tmp/enough")
        seen.update(people.communicate(timeout=120)[0].split())


def cleanup() -> None:
    run("docker", "rm", "-fv", NGINX, API, WEB, PG, check_rc=False)


def build(skip: bool) -> None:
    if skip:
        say("Using the images built earlier (--skip-build)")
        return
    say("Building the API and web app images from this tree")
    run("docker", "build", "-q", "-t", API_IMAGE, str(ROOT / "backend"))
    run("docker", "build", "-q", "-t", WEB_IMAGE, str(ROOT / "frontends" / "browser"))


def start() -> tuple[int, int]:
    say("Starting nginx 1.24 laid out like the server's, then the stack behind it")
    image = tool_image("nginx")
    pull(image)
    run("docker", "run", "-d", *LABEL, "--name", NGINX, "-p", "127.0.0.1:0:443", "-p", "127.0.0.1:0:80", image)
    if not eventually(lambda: bool(workers())):
        raise SystemExit("nginx never started")
    # Ubuntu's nginx.conf also reads sites-enabled; the image's own default
    # site stays, standing in for the server's other sites.
    in_nginx(
        "set -e; sed -i 's|include /etc/nginx/conf.d/\\*.conf;|&\\n    include /etc/nginx/sites-enabled/*;|' "
        "/etc/nginx/nginx.conf; grep -q sites-enabled /etc/nginx/nginx.conf; "
        f"mkdir -p /etc/letsencrypt/live/{SITE_DOMAIN} /etc/letsencrypt/live/{DOMAIN} /install; cd /etc/letsencrypt; "
        f"openssl req -x509 -newkey rsa:2048 -nodes -days 2 -subj /CN={SITE_DOMAIN} "
        f"-keyout live/{SITE_DOMAIN}/privkey.pem -out live/{SITE_DOMAIN}/fullchain.pem 2>/dev/null; "
        f"openssl req -x509 -newkey rsa:2048 -nodes -days 2 -subj /CN={DOMAIN} "
        f"-keyout live/{DOMAIN}/privkey.pem -out live/{DOMAIN}/fullchain.pem 2>/dev/null; "
        "openssl dhparam -dsaparam -out ssl-dhparams.pem 2048 2>/dev/null"
    )
    in_nginx("cat > /etc/letsencrypt/options-ssl-nginx.conf", input=OPTIONS_SSL.encode())
    in_nginx("cat > /etc/nginx/conf.d/green-version.conf", input=GREEN_VERSION)
    with changeover():
        in_nginx("nginx -s reload")
    refused_settings()
    # The database, the API and the web app share nginx's network, so nginx
    # reaches them on 127.0.0.1:18000 and :13000, exactly as on the server.
    shared = [*LABEL, "--network", f"container:{NGINX}"]
    pull(dev_postgres_image())
    run("docker", "run", "-d", "--name", PG, *shared, "-e", "POSTGRES_USER=habits", "-e", "POSTGRES_PASSWORD=habits",
        "-e", "POSTGRES_DB=habits", "--tmpfs", "/var/lib/postgresql", dev_postgres_image())
    # As on the server (deploy/docker-compose.yml): the API waits for the database.
    ready = ("docker", "exec", PG, "pg_isready", "-q", "-h", "127.0.0.1", "-U", "habits")
    if not eventually(lambda: run(*ready, check_rc=False).returncode == 0, 180):
        raise SystemExit("PostgreSQL never started")
    run("docker", "run", "-d", "--name", API, *shared, "--read-only", "--tmpfs", "/tmp", "--cap-drop", "ALL",
        "-e", "HABITS_DATABASE_URL=postgresql+psycopg://habits:habits@127.0.0.1:5432/habits",
        "-e", "HABITS_COOKIE_SECURE=true", API_IMAGE,
        "uvicorn", "app.main:app", "--host", "127.0.0.1", "--port", "18000", "--proxy-headers")
    run("docker", "run", "-d", "--name", WEB, *shared, "--read-only", "--tmpfs", "/tmp",
        "--tmpfs", "/app/.next/cache:uid=1000,gid=1000", "--cap-drop", "ALL", "-e", "PORT=13000", WEB_IMAGE)
    ports = json.loads(run("docker", "inspect", "-f", "{{json .NetworkSettings.Ports}}", NGINX).stdout)
    https, plain = int(ports["443/tcp"][0]["HostPort"]), int(ports["80/tcp"][0]["HostPort"])
    if not eventually(lambda: answers("127.0.0.1:18000/api/health") and answers("127.0.0.1:13000/login"), 180):
        raise SystemExit("the API or the web app never answered")
    return https, plain


def answers(address: str) -> bool:
    return in_nginx(f"curl -fsS -o /dev/null {address}", check_rc=False).returncode == 0


def copy_files() -> None:
    for name in ("nginx-install.sh", "nginx-habits.conf", "nginx-habits-headers.conf", "nginx-habits-api.conf",
                 "nginx-habits-limits.conf", "nginx-habits-upstreams.conf", "habits-switch-slot"):
        # As copied from Windows: CRLF line endings, which the script removes.
        text = (ROOT / "deploy" / name).read_bytes().replace(b"\r\n", b"\n")
        if name not in ("nginx-install.sh", "habits-switch-slot"):
            text = text.replace(b"\n", b"\r\n")
        in_nginx(f"cat > /install/{name}", input=text)


def refused_settings() -> None:
    say("0. Settings that pass nginx -t, but that a running nginx refuses")

    def restart() -> None:
        run("docker", "restart", NGINX)
        if not eventually(lambda: bool(workers())):
            raise SystemExit("nginx never started again")

    def visitors_get() -> str:
        return in_nginx(f"for path in /api/health /login; do curl -sk -o /dev/null -w '%{{http_code}} ' --max-time 30 "
                        f"--resolve {DOMAIN}:443:127.0.0.1 https://{DOMAIN}$path; done").stdout.strip()

    copy_files()
    in_nginx("cat > /etc/nginx/conf.d/blue-version.conf", input=BLUE_VERSION)
    # A log that is a file, as on the server; the image's own is a pipe.
    in_nginx("rm /var/log/nginx/error.log && touch /var/log/nginx/error.log")
    in_nginx("cp /install/nginx-habits-limits.conf /tmp/limits && "
             r"sed -i -E 's/^(limit_[a-z]+_zone) \$habits_limit_key/\1 $binary_remote_addr/' /install/nginx-habits-limits.conf")
    with changeover():
        earlier = in_nginx("bash /install/nginx-install.sh", check_rc=False)
    in_nginx("cp /tmp/limits /install/nginx-habits-limits.conf")
    check(earlier.returncode == 0 and visitors_get() == f"{BLUE} {BLUE}", "with other rate-limit keys, nginx runs")

    reason = 'uses the "$habits_limit_key" key while previously it used the "$binary_remote_addr" key'
    for what in ("the new files", "running it again"):
        result = in_nginx("bash /install/nginx-install.sh", check_rc=False)
        check(result.returncode != 0 and "NOT IN USE YET" in result.stdout and reason in result.stdout
              and "sudo systemctl restart nginx" in result.stdout and "nginx reloaded" not in result.stdout,
              f"nginx-install.sh, {what}: says that nginx refuses them, why, and what to do")
    in_nginx("nginx -t")
    result = in_nginx("bash /install/habits-switch-slot check", check_rc=False)
    check(result.returncode != 0 and reason in result.stderr and "sudo systemctl restart nginx" in result.stderr,
          "habits-switch-slot check fails, so a deploy stops before it changes anything")
    result = in_nginx("bash /install/habits-switch-slot green", check_rc=False)
    conf = in_nginx("cat /etc/nginx/conf.d/habits-upstreams.conf").stdout
    check(result.returncode != 0 and reason in result.stderr and "switched" not in result.stdout
          and "127.0.0.1:18000;" in conf and visitors_get() == f"{BLUE} {BLUE}",
          "a switch that nginx refuses fails and is taken back; visitors keep the old version")

    restart()
    ready = in_nginx("bash /install/nginx-install.sh && bash /install/habits-switch-slot check", check_rc=False)
    check(ready.returncode == 0 and "nginx uses them" in ready.stdout, "after a restart of nginx it takes them")
    with changeover():
        result = in_nginx("bash /install/habits-switch-slot green", check_rc=False)
    check(result.returncode == 0 and visitors_get() == f"{GREEN} {GREEN}", "and the switch reaches the visitors")

    # As it was before, for the checks that follow.
    in_nginx("rm -rf /etc/nginx/conf.d/habits-*.conf /etc/nginx/conf.d/blue-version.conf /etc/nginx/snippets "
             "/etc/nginx/sites-available /etc/nginx/sites-enabled/* "
             "&& ln -sf /dev/stderr /var/log/nginx/error.log")
    restart()


def install(https: int) -> None:
    say("1. deploy/nginx-install.sh installs the files; nginx -t passes")
    copy_files()
    with changeover():
        result = in_nginx("bash /install/nginx-install.sh", check_rc=False)
        out = result.stdout + result.stderr
        print("\n".join("    | " + line for line in out.strip().splitlines()))
        if result.returncode != 0:
            raise SystemExit("nginx-install.sh failed")
    check(result.returncode == 0 and "test is successful" in out and "nginx reloaded" in out,
          "installed; nginx -t passes; nginx reloaded")
    site = in_nginx(f"cat /etc/nginx/sites-available/{SITE_DOMAIN}").stdout
    upstreams = in_nginx("cat /etc/nginx/conf.d/habits-upstreams.conf").stdout
    check("\r" not in site and "127.0.0.1:18000;" in upstreams and "127.0.0.1:13000;" in upstreams
          and in_nginx(f"test -L /etc/nginx/sites-enabled/{SITE_DOMAIN}", check_rc=False).returncode == 0,
          "Windows line endings removed; default blue upstreams created; the site is enabled")
    again = in_nginx("bash /install/nginx-install.sh", check_rc=False)
    check(again.returncode == 0 and "nothing changed" in again.stdout, "running it again changes nothing")

    # Blue/green slot switcher: check, switch green (preserved across nginx-install.sh), switch back blue, refuse invalid.
    chk = in_nginx("bash /install/habits-switch-slot check", check_rc=False)
    check(chk.returncode == 0, "habits-switch-slot check succeeds")
    green_conf = switch(https, "green", GREEN, "18001", "13001")
    reinstall = in_nginx("bash /install/nginx-install.sh", check_rc=False)
    still_green = in_nginx("cat /etc/nginx/conf.d/habits-upstreams.conf").stdout
    check(reinstall.returncode == 0 and "nothing changed" in reinstall.stdout and still_green == green_conf,
          "re-running nginx-install.sh keeps green intact")
    bad = in_nginx("bash /install/habits-switch-slot invalid", check_rc=False)
    check(bad.returncode != 0, "habits-switch-slot refuses invalid arguments")
    switch(https, "blue", BLUE, "18000", "13000")


def switch(https: int, slot: str, answer: str, api_port: str, web_port: str) -> str:
    """What a deploy does once the new version is healthy, both versions running."""
    with visitors() as seen, changeover():
        switched = in_nginx(f"bash /install/habits-switch-slot {slot}", check_rc=False)
        if switched.returncode != 0:
            raise SystemExit(f"habits-switch-slot {slot} failed: {switched.stderr}")
    conf = in_nginx("cat /etc/nginx/conf.d/habits-upstreams.conf").stdout
    check(f"127.0.0.1:{api_port};" in conf and f"127.0.0.1:{web_port};" in conf,
          f"habits-switch-slot switches to {slot} ({api_port}/{web_port})")
    check(set(seen) <= {BLUE, GREEN} and sum(seen.values()) >= 20,
          f"no visitor sees an error meanwhile ({seen[BLUE]} answers from blue, {seen[GREEN]} from green"
          + "".join(f", {count} times {status}" for status, count in seen.items() if status not in (BLUE, GREEN)) + ")")
    afterwards = {str(fetch(https, "GET", path)[0]) for path in ("/api/health", "/login") for _ in range(5)}
    check(afterwards == {answer}, f"afterwards everybody gets {slot} (answers: {', '.join(sorted(afterwards))})")
    return conf


def broken_install(https: int) -> None:
    say("1b. A broken file is put back, and nginx keeps serving")
    before = in_nginx("cat /etc/nginx/snippets/habits-headers.conf").stdout
    in_nginx("cp /install/nginx-habits-headers.conf /tmp/good && echo 'add_header Broken' >> /install/nginx-habits-headers.conf")
    result = in_nginx("bash /install/nginx-install.sh", check_rc=False)
    out = result.stdout + result.stderr
    in_nginx("cp /tmp/good /install/nginx-habits-headers.conf")
    after = in_nginx("cat /etc/nginx/snippets/habits-headers.conf").stdout
    check(result.returncode != 0 and "putting everything back" in out and after == before,
          "nginx -t failed, every file went back as it was")
    check(fetch(https, "GET", "/api/health")[0] == 200, "nginx still serves")


def fetch(port: int, method: str, path: str, body: bytes | None = None, tls: bool = True,
          headers: dict | None = None, host: str = DOMAIN) -> tuple[int, http.client.HTTPMessage, bytes]:
    if tls:
        context = ssl.create_default_context()
        context.check_hostname = False
        context.verify_mode = ssl.CERT_NONE
        connection = http.client.HTTPSConnection("127.0.0.1", port, context=context, timeout=60)
    else:
        connection = http.client.HTTPConnection("127.0.0.1", port, timeout=60)
    try:
        connection.request(method, path, body=body, headers={"Host": host, **(headers or {})})
        reply = connection.getresponse()
        return reply.status, reply.msg, reply.read()
    finally:
        connection.close()


def headers_right(what: str, status: int, msg: http.client.HTTPMessage, expected_status: set[int]) -> None:
    wrong = []
    for name, value in SECURITY.items():
        got = msg.get_all(name) or []
        if got != [value]:
            wrong.append(f"{name}={got}")
    if msg.get_all("Server") != ["nginx"]:
        wrong.append(f"Server={msg.get_all('Server')}")
    if msg.get_all("X-Powered-By"):
        wrong.append(f"X-Powered-By={msg.get_all('X-Powered-By')}")
    check(status in expected_status and not wrong,
          f"{what}: {status}, each security header once, Server: nginx, no X-Powered-By"
          + (f"  [wrong: {', '.join(wrong)}]" if wrong else ""))


def replies(https: int, plain: int) -> None:
    say("2-4. Every kind of reply carries the right headers, once")
    for what, method, path, body, expected in (
        ("web: login page", "GET", "/login", None, {200}),
        ("web: home (signed out)", "GET", "/", None, {200, 307}),
        ("web: unknown page (signed out: to the login)", "GET", "/no-such-page", None, {307, 404}),
        ("API: health", "GET", "/api/health", None, {200}),
        ("API: not signed in", "GET", "/api/habits", None, {401}),
        ("API: docs (off in production)", "GET", "/api/docs", None, {404}),
        ("API: description (off in production)", "GET", "/api/openapi.json", None, {404}),
        ("OAuth: protected resource metadata", "GET", "/.well-known/oauth-protected-resource", None, {200}),
        ("OAuth: protected resource /mcp metadata", "GET", "/.well-known/oauth-protected-resource/mcp", None, {200}),
        ("OAuth: authorization server metadata", "GET", "/.well-known/oauth-authorization-server", None, {200}),
        ("nginx: upload over 1 MB", "POST", "/api/sync", b"x" * 1_200_000, {413}),
    ):
        status, msg, _ = fetch(https, method, path, body, headers={"Content-Type": "application/json"} if body else None)
        headers_right(what, status, msg, expected)

    # /mcp routes to the API upstream (JSON reply with X-Request-ID and Cache-Control: no-store).
    mcp_status, mcp_msg, mcp_body = fetch(https, "POST", "/mcp", b"{}", headers={"Content-Type": "application/json"})
    headers_right("MCP: /mcp routed to API", mcp_status, mcp_msg, {200, 401, 404, 405})
    check(
        mcp_msg.get("Cache-Control") == "no-store"
        and bool(mcp_msg.get("X-Request-ID"))
        and mcp_body.startswith(b"{"),
        "/mcp reaches API upstream with X-Request-ID and Cache-Control: no-store",
    )

    # Sensitive public auth writes hit the strict zone (6 a minute, bursts of 5),
    # separate from normal /api/auth/ reads. Send invalid JSON so the API answers
    # 422 when nginx lets a request through and nginx answers 429 beyond the burst.
    def flood_login() -> list:
        with ThreadPoolExecutor(6) as pool:
            return list(
                pool.map(
                    lambda _: fetch(https, "POST", "/api/auth/login", b'{"email": 5}',
                                    headers={"Content-Type": "application/json"}),
                    range(12),
                )
            )

    began = time.monotonic()
    strict_tries = flood_login()
    # One more may pass for every 10 seconds this took (a busy computer).
    allowed = 6 + int((time.monotonic() - began) / 10)
    strict_passed = [t for t in strict_tries if t[0] == 422]
    strict_refused = [t for t in strict_tries if t[0] == 429]
    check(1 <= len(strict_passed) <= allowed and len(strict_refused) == 12 - len(strict_passed),
          f"nginx strict auth zone caps /api/auth/login ({len(strict_passed)} passed, {len(strict_refused)} of 12 refused)")
    if strict_refused:
        status, msg, body = strict_refused[0]
        headers_right("nginx: strict auth too many requests", status, msg, {429})
        check(msg.get("Retry-After") == "10" and msg.get("Cache-Control") == "no-store"
              and json.loads(body).get("detail", "").startswith("Too many requests"),
              "strict auth refusal is JSON with Retry-After=10 and Cache-Control: no-store")

    # /api/auth/logout has its own zone (60/min, burst 20) separate from /api/auth/ and strict auth.
    logout_status, _, _ = fetch(https, "POST", "/api/auth/logout")
    check(logout_status in {401, 403},
          f"/api/auth/logout stays isolated from strict auth and auth-read zones (status={logout_status})")

    # Argon2-heavy authenticated writes (e.g. /api/auth/password) share habits_auth_strict.
    # Right after a flood of the other one: 10 seconds later one may pass again.
    for _ in range(5):
        began = time.monotonic()
        flood_login()
        pw_status, pw_msg, _ = fetch(https, "POST", "/api/auth/password", b"{}",
                                     headers={"Content-Type": "application/json"})
        if time.monotonic() - began < 8:
            break
    check(pw_status == 429 and pw_msg.get("Cache-Control") == "no-store",
          f"Argon2 write /api/auth/password shares strict auth zone (status={pw_status})")

    # Normal auth reads (/api/auth/me) live in their own zone (30 a minute, bursts of 10),
    # so flooding /api/auth/login must not block /api/auth/me.
    me_status, _, _ = fetch(https, "GET", "/api/auth/me")
    check(me_status == 401, f"auth reads stay separate from the strict login zone (/api/auth/me answered {me_status})")

    # Flooding /api/auth/me still hits the normal /api/auth/ limit (30 a minute, bursts of 10).
    with ThreadPoolExecutor(8) as pool:
        tries = list(pool.map(lambda _: fetch(https, "GET", "/api/auth/me"), range(30)))
    refused = [t for t in tries if t[0] == 429]
    check(len(refused) > 0, f"nginx refuses auth-read floods ({len(refused)} of 30 refused)")
    if refused:
        status, msg, body = refused[0]
        headers_right("nginx: too many requests", status, msg, {429})
        check(msg.get("Retry-After") == "1" and msg.get("Cache-Control") == "no-store"
              and json.loads(body).get("detail", "").startswith("Too many requests"),
              "the refusal is JSON with Retry-After and Cache-Control: no-store")

    status, msg, _ = fetch(plain, "GET", "/today?x=1", tls=False)
    check(status == 301 and msg.get("Location") == f"https://{DOMAIN}/today?x=1" and msg.get_all("Server") == ["nginx"]
          and not msg.get_all("Strict-Transport-Security"),
          f"plain http ({DOMAIN}): {status} to https, Server: nginx, no HSTS (browsers ignore it over http)")

    # Main website (habitspen.com) and www redirect.
    for what, path, expected in (
        ("site: home", "/", {200}),
        ("site: privacy policy", "/privacy", {200}),
        ("site: API blocked on apex", "/api/health", {404}),
        ("site: MCP blocked on apex", "/mcp", {404}),
        ("site: OAuth discovery blocked on apex", "/.well-known/oauth-protected-resource", {404}),
        ("site: OAuth auth server blocked on apex", "/.well-known/oauth-authorization-server", {404}),
    ):
        status, msg, _ = fetch(https, "GET", path, host=SITE_DOMAIN)
        headers_right(what, status, msg, expected)

    status, msg, _ = fetch(https, "GET", "/login", host=SITE_DOMAIN)
    headers_right("site: /login redirects to web.", status, msg, {307, 308})
    check(msg.get("Location") == f"https://{DOMAIN}/login", f"site /login goes to https://{DOMAIN}/login")

    status, msg, _ = fetch(https, "GET", "/privacy", host=WWW_DOMAIN)
    headers_right("www: redirects to apex over https", status, msg, {301})
    check(msg.get("Location") == f"https://{SITE_DOMAIN}/privacy", f"https www goes to https://{SITE_DOMAIN}/privacy")

    for host in (SITE_DOMAIN, WWW_DOMAIN):
        status, msg, _ = fetch(plain, "GET", "/privacy", tls=False, host=host)
        check(status == 301 and msg.get("Location") == f"https://{SITE_DOMAIN}/privacy"
              and msg.get_all("Server") == ["nginx"] and not msg.get_all("Strict-Transport-Security"),
              f"plain http ({host}): {status} to https://{SITE_DOMAIN}/privacy")


def import_route(https: int) -> None:
    say("6. Bulk import (/api/import): 16 MB body limit and rate limit")
    json_body = {"Content-Type": "application/json"}
    status, msg, body = fetch(https, "POST", "/api/import", b"{}", headers=json_body)
    headers_right("import: not signed in", status, msg, {401})
    check(body.startswith(b"{") and msg.get("Cache-Control") == "no-store", "/api/import reaches the API")
    # Over the normal 1 MB cap, under 16 MB: reaches the API (401, not 413).
    status, msg, _ = fetch(https, "POST", "/api/import", b"{}" + b" " * 2_000_000, headers=json_body)
    headers_right("import: 2 MB body allowed through nginx", status, msg, {401})
    # Over 16 MB: refused by nginx with 413.
    status, msg, _ = fetch(https, "POST", "/api/import", b"x" * 17_000_000, headers=json_body)
    headers_right("import: over 16 MB refused", status, msg, {413})

    # 6 a minute, bursts of 3 -> 4 pass at most, rest 429.
    with ThreadPoolExecutor(8) as pool:
        tries = list(pool.map(
            lambda _: fetch(https, "POST", "/api/import", b"{}", headers=json_body),
            range(10),
        ))
    refused = [t for t in tries if t[0] == 429]
    if refused:
        status, msg, _ = refused[0]
        headers_right("nginx: too many to /api/import", status, msg, {429})
    passed = len(tries) - len(refused)
    check(passed <= 5 and len(refused) >= 5, f"nginx caps /api/import ({passed} passed, {len(refused)} of 10 refused)")


def searched_words(https: int, plain: int) -> None:
    say("7. What follows the \"?\" in an address stays out of nginx's logs")
    word = "PRIVATEWORD"
    query = f"q={word}&tag={word}"
    status, msg, _ = fetch(https, "GET", f"/api/journal?{query}",
                           headers={"Referer": f"https://{DOMAIN}/journal?{query}"})
    rid = msg.get("X-Request-ID") or "none"
    check(status == 401, "a journal search reaches the API")
    fetch(https, "GET", f"/oauth/authorize?state={word}")
    fetch(https, "GET", f"/privacy?{query}", host=SITE_DOMAIN)
    fetch(https, "GET", f"/privacy?{query}", host=WWW_DOMAIN)
    fetch(plain, "GET", f"/api/journal?{query}", tls=False)
    # A search nginx can't pass on: it writes that to its error log as well.
    run("docker", "stop", API)
    try:
        status = fetch(https, "GET", f"/api/journal?{query}")[0]
        fetch(https, "GET", "/api/habits")
    finally:
        run("docker", "start", API)
        if not eventually(lambda: answers("127.0.0.1:18000/api/health"), 180):
            raise SystemExit("the API never answered again after its restart")
    check(status == 502, "a search while the API is stopped gets nginx's own answer")
    # Its last line comes after all the others.
    last = fetch(https, "GET", "/api/health")[1].get("X-Request-ID") or "none"

    def logs() -> str:
        written = run("docker", "logs", NGINX)
        return written.stdout + written.stderr

    check(eventually(lambda: f"request_id={last}" in logs()), "nginx's log is complete")
    lines = logs().splitlines()
    check(any("connect() failed" in line and "GET /api/habits " in line for line in lines),
          "the error log is there, and names other requests nginx couldn't pass on")
    search = next((line for line in lines if f"request_id={rid}" in line), "")
    check('"GET /api/journal HTTP/1.1" 401' in search and f'"https://{DOMAIN}/journal"' in search,
          "the search is logged with its path, status and the page it came from")
    leaks = [line for line in lines if word in line]
    check(not leaks, "no searched word in the access log or the error log"
          + (f"  [{len(leaks)} lines, such as: {leaks[0][:300]}]" if leaks else ""))


def request_ids(https: int) -> None:
    say("5. Request ids, the detailed check, and a stopped API")
    hexid = re.compile(r"[0-9a-f]{32}")
    status, msg, body = fetch(https, "GET", "/api/habits", headers={"X-Request-ID": "chosen-by-the-caller-123"})
    rid = msg.get("X-Request-ID") or ""
    check(status == 401 and hexid.fullmatch(rid) is not None and json.loads(body).get("request_id") == rid,
          f"nginx makes the id (the caller's is replaced), the API's error reply carries it ({rid})")
    status, msg, body = fetch(https, "GET", "/api/health")
    check(status == 200 and hexid.fullmatch(msg.get("X-Request-ID") or "") is not None
          and json.loads(body) == {"status": "ok"},
          "a successful reply carries the id in its header; the public health check stays minimal")
    status, msg, body = fetch(https, "POST", "/api/sync", b"x" * 1_200_000, headers={"Content-Type": "application/json"})
    parsed = json.loads(body)
    check(status == 413 and msg.get("Cache-Control") == "no-store"
          and parsed.get("request_id") == msg.get("X-Request-ID") and hexid.fullmatch(parsed["request_id"]),
          "nginx's own refusal (too large) carries the id and Cache-Control: no-store")
    headers_right("nginx: too large, with its id", status, msg, {413})
    status, msg, body = fetch(https, "GET", "/api/health/details")
    check(status == 404 and msg.get("Cache-Control") == "no-store"
          and json.loads(body).get("detail") == "Not Found" and msg.get("X-Request-ID"),
          "the detailed health check is refused through nginx with Cache-Control: no-store")
    headers_right("nginx: the detailed check refused", status, msg, {404})
    # nginx writes the line after it has answered, and Docker passes it on a little later.
    check(eventually(lambda: f"request_id={rid}" in run("docker", "logs", NGINX).stdout),
          "nginx's access log records the id next to the visitor's address")

    run("docker", "stop", API)
    try:
        status, msg, body = fetch(https, "GET", "/api/habits")
        parsed = json.loads(body) if body.startswith(b"{") else {}
        check(status == 502 and msg.get("Cache-Control") == "no-store"
              and parsed.get("detail", "").startswith("The server is not answering")
              and parsed.get("request_id") == msg.get("X-Request-ID"),
              "a stopped API gets a JSON reply with Cache-Control: no-store and the id")
        headers_right("nginx: the API down", status, msg, {502})
    finally:
        run("docker", "start", API)
        if not eventually(lambda: answers("127.0.0.1:18000/api/health"), 180):
            raise SystemExit("the API never answered again after its restart")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--keep", action="store_true", help="leave the containers running afterwards")
    parser.add_argument("--skip-build", action="store_true", help="reuse the images from an earlier run")
    args = parser.parse_args()
    cleanup()
    started = time.time()
    try:
        build(args.skip_build)
        https, plain = start()
        install(https)
        replies(https, plain)
        import_route(https)
        request_ids(https)
        searched_words(https, plain)
        broken_install(https)
    finally:
        if not args.keep:
            cleanup()
    failed = [what for ok, what in results if not ok]
    say(f"{len(results) - len(failed)} of {len(results)} checks passed in {time.time() - started:.0f} s")
    for what in failed:
        print(f"  FAILED: {what}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
