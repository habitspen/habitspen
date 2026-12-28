"""The repo's nginx files, installed and checked the way the server runs them.

    backend/.venv/Scripts/python scripts/test_nginx.py [--skip-build] [--keep]

In an nginx 1.24 container laid out like Ubuntu's (conf.d plus
sites-available/sites-enabled, another site already there), with a throwaway
certificate where certbot keeps the real one:

  1. deploy/nginx-install.sh installs the four files; "nginx -t" passes and
     nginx reloads. Running it again changes nothing. A broken file is put
     back and nginx keeps serving.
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

Needs Docker Desktop. About a minute with images built before; --skip-build
reuses the images of an earlier run. --keep leaves the containers running
(remove them with: docker rm -fv nginxtest-nginx nginxtest-api nginxtest-web nginxtest-pg).
"""

import argparse
import http.client
import json
import re
import ssl
import subprocess
import sys
import time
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
        "openssl dhparam -dsaparam -out ssl-dhparams.pem 2048 2>/dev/null; nginx -s reload"
    )
    in_nginx("cat > /etc/letsencrypt/options-ssl-nginx.conf", input=OPTIONS_SSL.encode())
    # The database, the API and the web app share nginx's network, so nginx
    # reaches them on 127.0.0.1:18000 and :13000, exactly as on the server.
    shared = [*LABEL, "--network", f"container:{NGINX}"]
    pull(dev_postgres_image())
    run("docker", "run", "-d", "--name", PG, *shared, "-e", "POSTGRES_USER=habits", "-e", "POSTGRES_PASSWORD=habits",
        "-e", "POSTGRES_DB=habits", "--tmpfs", "/var/lib/postgresql", dev_postgres_image())
    run("docker", "run", "-d", "--name", API, *shared, "--read-only", "--tmpfs", "/tmp", "--cap-drop", "ALL",
        "-e", "HABITS_DATABASE_URL=postgresql+psycopg://habits:habits@127.0.0.1:5432/habits",
        "-e", "HABITS_COOKIE_SECURE=true", API_IMAGE,
        "uvicorn", "app.main:app", "--host", "127.0.0.1", "--port", "18000", "--proxy-headers")
    run("docker", "run", "-d", "--name", WEB, *shared, "--read-only", "--tmpfs", "/tmp",
        "--tmpfs", "/app/.next/cache:uid=1000,gid=1000", "--cap-drop", "ALL", "-e", "PORT=13000", WEB_IMAGE)
    ports = json.loads(run("docker", "inspect", "-f", "{{json .NetworkSettings.Ports}}", NGINX).stdout)
    https, plain = int(ports["443/tcp"][0]["HostPort"]), int(ports["80/tcp"][0]["HostPort"])
    for _ in range(180):
        ready = in_nginx("curl -fsS -o /dev/null 127.0.0.1:18000/api/health && curl -fsS -o /dev/null 127.0.0.1:13000/login",
                         check_rc=False)
        if ready.returncode == 0:
            break
        time.sleep(1)
    else:
        raise SystemExit("the API or the web app never answered")
    return https, plain


def install() -> None:
    say("1. deploy/nginx-install.sh installs the files; nginx -t passes")
    for name in ("nginx-install.sh", "nginx-habits.conf", "nginx-habits-headers.conf", "nginx-habits-api.conf",
                 "nginx-habits-limits.conf", "nginx-habits-upstreams.conf", "habits-switch-slot"):
        # As copied from Windows: CRLF line endings, which the script removes.
        text = (ROOT / "deploy" / name).read_bytes().replace(b"\r\n", b"\n")
        if name not in ("nginx-install.sh", "habits-switch-slot"):
            text = text.replace(b"\n", b"\r\n")
        in_nginx(f"cat > /install/{name}", input=text)
    result = in_nginx("bash /install/nginx-install.sh", check_rc=False)
    out = result.stdout + result.stderr
    print("\n".join("    | " + line for line in out.strip().splitlines()))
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
    to_green = in_nginx("bash /install/habits-switch-slot green", check_rc=False)
    green_conf = in_nginx("cat /etc/nginx/conf.d/habits-upstreams.conf").stdout
    reinstall = in_nginx("bash /install/nginx-install.sh", check_rc=False)
    still_green = in_nginx("cat /etc/nginx/conf.d/habits-upstreams.conf").stdout
    check(to_green.returncode == 0 and "127.0.0.1:18001;" in green_conf and "127.0.0.1:13001;" in green_conf
          and reinstall.returncode == 0 and "nothing changed" in reinstall.stdout and still_green == green_conf,
          "habits-switch-slot switches to green (18001/13001), and re-running nginx-install.sh keeps green intact")
    bad = in_nginx("bash /install/habits-switch-slot invalid", check_rc=False)
    to_blue = in_nginx("bash /install/habits-switch-slot blue", check_rc=False)
    blue_conf = in_nginx("cat /etc/nginx/conf.d/habits-upstreams.conf").stdout
    check(bad.returncode != 0 and to_blue.returncode == 0
          and "127.0.0.1:18000;" in blue_conf and "127.0.0.1:13000;" in blue_conf,
          "habits-switch-slot refuses invalid arguments and switches cleanly back to blue (18000/13000)")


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
        connection = http.client.HTTPSConnection("127.0.0.1", port, context=context, timeout=20)
    else:
        connection = http.client.HTTPConnection("127.0.0.1", port, timeout=20)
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
    logged = run("docker", "logs", NGINX).stdout + run("docker", "logs", NGINX).stderr
    check(f"request_id={rid}" in logged, "nginx's access log records the id next to the visitor's address")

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
        for _ in range(60):
            if in_nginx("curl -fsS -o /dev/null 127.0.0.1:18000/api/health", check_rc=False).returncode == 0:
                break
            time.sleep(1)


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
        install()
        replies(https, plain)
        import_route(https)
        request_ids(https)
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
