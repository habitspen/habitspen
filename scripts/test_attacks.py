"""The attack pass: the OWASP API Security Top 10 against a copy of the production stack.

    backend/.venv/Scripts/python scripts/test_attacks.py [--skip-build] [--keep] [--no-start]

Never against the live site: scripts/launch_stack.py makes the copy on this
PC (the production compose file and nginx files on a throwaway server).
Every request goes through nginx over HTTPS, from the client container,
whose many addresses stand for different visitors.

Sections (each check is printed as ok, or as a finding with a severity):

  headers      every kind of reply: security headers exactly once, no
               versions, cookies' flags, CORS, plain http, TLS versions
  isolation    every API route as a second account aimed at the first one's
               ids, and signed out (API1, API5)
  properties   extra fields in every body (mass assignment) and what replies
               reveal (API3)
  injection    SQL, script and template text, path tricks, NUL and odd
               characters in every field and parameter
  csrf         cookie-authenticated writes from another site
  sessions     after revocation, expiry, a password change, a reset, "This
               wasn't me" and account deletion (API2)
  limits       rate-limit evasion: rotating emails, many addresses, spoofed
               X-Forwarded-For, many connections; sign-up and email floods
               (API2, API4, API6)
  bodies       oversized and malformed bodies (API4)
  errors       no reply anywhere in the pass leaks internals (API8)
  logs         planted secrets never reach any container's log or nginx's
  review       every finding "Backend review.md" marked "tested", again

Saves the results to habits-launch/attack-report.json in the temp folder.
The run ends with exit code 1 for a finding of high or medium severity, and for
a section that stops early (usually a script that has fallen behind the server):
it checked only part of what it is for. Low and info findings are only listed.
Takes about 5 minutes. --keep leaves the stack running (remove it with:
launch_stack.py down); --no-start uses one left running.
"""

import argparse
import base64
import json
import re
import ssl
import sys
import time
import uuid
from datetime import date, timedelta
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DOMAIN = "web.habitspen.com"

# ======================================================================
# Inside the client container: send what the PC asks, report what came back
# ======================================================================


def inside(requests_file: str) -> None:
    import http.client
    import socket
    import threading
    from concurrent.futures import ThreadPoolExecutor

    job = json.loads(Path(requests_file).read_text(encoding="utf-8"))
    context = ssl._create_unverified_context()
    # "together": the first batch of workers starts at the same moment. The
    # barrier can't wait for more threads than there are workers, and once it
    # is past (or broken by its timeout) the rest go straight through.
    parties = min(len(job["requests"]), max(1, job.get("parallel", 1)))
    barrier = threading.Barrier(parties) if job.get("together") and parties > 1 else None

    def one(spec: dict) -> dict:
        tls = spec.get("scheme", "https") == "https"
        source = (spec["source"], 0) if spec.get("source") else None
        port = 443 if tls else 80
        if tls:
            connection = http.client.HTTPSConnection(DOMAIN, port, timeout=spec.get("timeout", 60),
                                                     context=context, source_address=source)
        else:
            connection = http.client.HTTPConnection(DOMAIN, port, timeout=spec.get("timeout", 60),
                                                    source_address=source)
        headers = spec.get("headers", {})
        if "raw_b64" in spec:
            body = base64.b64decode(spec["raw_b64"])
        elif "body" in spec:
            body = json.dumps(spec["body"]).encode()
            headers = {"Content-Type": "application/json", **headers}
        else:
            body = None
        if barrier:
            try:
                barrier.wait(timeout=10)
            except threading.BrokenBarrierError:
                pass
        began = time.perf_counter()
        try:
            connection.request(spec["method"], spec["path"], body=body, headers=headers)
            response = connection.getresponse()
            data = response.read()
            reply = {"status": response.status,
                     "headers": [[k.lower(), v] for k, v in response.getheaders()]}
        except (OSError, http.client.HTTPException) as error:
            return {"status": 0, "headers": [], "body": f"{type(error).__name__}: {error}",
                    "seconds": round(time.perf_counter() - began, 3)}
        finally:
            connection.close()
        reply["seconds"] = round(time.perf_counter() - began, 3)
        reply["body"] = data[:200_000].decode("utf-8", "replace")
        return reply

    def tls_version(version: str) -> str:
        wanted = getattr(ssl.TLSVersion, version)
        ctx = ssl._create_unverified_context()
        ctx.set_ciphers("DEFAULT:@SECLEVEL=0")
        ctx.minimum_version = ctx.maximum_version = wanted
        try:
            with socket.create_connection((DOMAIN, 443), timeout=10) as sock:
                with ctx.wrap_socket(sock, server_hostname=DOMAIN) as tls:
                    return f"accepted {tls.version()}"
        except (ssl.SSLError, OSError) as error:
            return f"refused ({type(error).__name__})"

    if job.get("tls_versions"):
        result = {version: tls_version(version) for version in job["tls_versions"]}
    else:
        workers = max(1, job.get("parallel", 1))
        with ThreadPoolExecutor(workers) as pool:
            result = list(pool.map(one, job["requests"]))
    Path(job["out"]).write_text(json.dumps(result), encoding="utf-8")


if len(sys.argv) > 2 and sys.argv[1] == "--inside":
    inside(sys.argv[2])
    sys.exit(0)

# ======================================================================
# On this PC
# ======================================================================

import launch_stack as stack  # noqa: E402 (not needed inside the container)

WEB, PHONE = stack.WEB_VERSION, stack.PHONE_VERSION
SECURITY = {"strict-transport-security": "max-age=31536000", "x-content-type-options": "nosniff",
            "x-frame-options": "DENY", "referrer-policy": "same-origin"}
# "stopped": not a finding about the server; a section that did not finish.
SEVERITIES = ("stopped", "high", "medium", "low", "info")
SERIOUS = ("high", "medium")  # these fail the run
results: list[dict] = []
seen_replies: list[tuple[str, "Reply"]] = []
_job = 0
_source = 0


def finding(section: str, ok: bool, what: str, severity: str = "medium", detail: str = "") -> None:
    """One check. ok: as it should be. Otherwise a finding of that severity."""
    results.append({"section": section, "ok": ok, "what": what, "severity": None if ok else severity,
                    "detail": detail})
    print(f"  {'ok  ' if ok else severity.upper():7} {what}" + (f"  ({detail})" if detail else ""), flush=True)


class Reply:
    def __init__(self, raw: dict) -> None:
        self.status = raw["status"]
        self.header_list = raw["headers"]
        self.body = raw["body"]
        self.seconds = raw["seconds"]

    def header(self, name: str) -> str | None:
        values = [v for k, v in self.header_list if k == name]
        return values[-1] if values else None

    def headers(self, name: str) -> list[str]:
        return [v for k, v in self.header_list if k == name]

    @property
    def json(self):
        try:
            return json.loads(self.body)
        except ValueError:
            return None

    def __repr__(self) -> str:
        return f"{self.status} {self.body[:160]!r}"


def busy(reply: Reply) -> bool:
    """The server's own "try again in a moment" (503, backend/app/main.py): its
    designed answer when more arrives at once than it takes, not a failure."""
    return (reply.status == 503 and reply.header("retry-after") is not None
            and (reply.json or {}).get("detail") == "The server is busy. Try again in a moment.")


def next_source() -> str:
    """A visitor address no earlier check used (each check its own visitor)."""
    global _source
    _source += 1
    return stack.CLIENT_IPS[_source % len(stack.CLIENT_IPS)]


def send(specs: list[dict], parallel: int = 1, together: bool = False, label: str = "") -> list[Reply]:
    """Sends requests from the client container; returns the replies in order."""
    global _job
    _job += 1
    stack.SCRATCH.mkdir(exist_ok=True)
    job_file, out_file = stack.SCRATCH / f"attack-{_job}.json", stack.SCRATCH / f"attack-{_job}-out.json"
    job_file.write_text(json.dumps({"requests": specs, "parallel": parallel, "together": together,
                                    "out": f"/load/{out_file.name}"}), encoding="utf-8")
    stack.run("docker", "exec", stack.LOADGEN, "python", "/scripts/test_attacks.py", "--inside", f"/load/{job_file.name}")
    replies = [Reply(raw) for raw in json.loads(out_file.read_text(encoding="utf-8"))]
    for spec, reply in zip(specs, replies):
        seen_replies.append((f"{label} {spec['method']} {spec['path']}", reply))
    return replies


def req(method: str, path: str, who: dict | None = None, *, cookie: bool = False, body=None, raw: bytes | None = None,
        headers: dict | None = None, source: str | None = None, scheme: str = "https", timeout: int = 60) -> dict:
    """One request's description. who: an account (its phone token, or its
    browser cookie with cookie=True); None: signed out."""
    sent = {"X-Habits-Client": WEB if cookie else PHONE}
    if who is not None:
        if cookie:
            sent["Cookie"] = f"habits_session={who['web_token']}"
            if method not in ("GET", "HEAD"):
                sent["X-Requested-With"] = "habits"
        else:
            sent["Authorization"] = f"Bearer {who['android_token']}"
    sent.update(headers or {})
    spec = {"method": method, "path": path, "headers": sent, "source": source or next_source(), "scheme": scheme,
            "timeout": timeout}
    if raw is not None:
        spec["raw_b64"] = base64.b64encode(raw).decode()
    elif body is not None:
        spec["body"] = body
    return spec


def one(method: str, path: str, who: dict | None = None, **kwargs) -> Reply:
    return send([req(method, path, who, **kwargs)])[0]


# ---------------------------------------------------------------- accounts


def new_account(email: str, password: str = stack.PASSWORD) -> dict:
    """An account made with the server's command line, signed in on a phone
    and in a browser (through nginx, as the apps do)."""
    stack.compose(f"exec -T api-blue python -m app.cli create-user --email {email} --password '{password}' </dev/null")
    return sign_in_both({"email": email, "password": password})


def sign_in_both(account: dict) -> dict:
    phone, web = send([
        req("POST", "/api/auth/login", body={"email": account["email"], "password": account["password"],
                                             "platform": "android", "device_name": "attack phone",
                                             "device_id": uuid.uuid4().hex}),
        req("POST", "/api/auth/login", body={"email": account["email"], "password": account["password"],
                                             "platform": "web", "device_name": "attack browser"},
            headers={"X-Habits-Client": WEB}),
    ])
    assert phone.status == 200 and web.status == 200, (phone, web)
    cookie = next(v for v in web.headers("set-cookie") if v.startswith("habits_session="))
    return {**account, "android_token": phone.json["token"], "web_token": cookie.split(";")[0].split("=", 1)[1],
            "set_cookie": web.headers("set-cookie")}


def owned(account: dict) -> dict:
    """What the account holds, read through its own phone session."""
    habits, categories = send([req("GET", "/api/habits", account), req("GET", "/api/categories", account)])
    return {"habits": habits.json, "categories": categories.json}


def account_rows(email: str) -> str:
    """Everything the database holds for an account that another account
    could change (not sessions or activity, which its own attempts add to)."""
    return stack.psql(f"""
    WITH u AS (SELECT id FROM users WHERE email = '{email}')
    SELECT md5(string_agg(x, '|' ORDER BY x)) FROM (
      SELECT 'u' || email || display_name || password_hash || rev FROM users WHERE id = (SELECT id FROM u)
      UNION ALL SELECT 'h' || h::text FROM habits h WHERE user_id = (SELECT id FROM u)
      UNION ALL SELECT 'c' || c::text FROM categories c WHERE user_id = (SELECT id FROM u)
      UNION ALL SELECT 'e' || e::text FROM entries e WHERE user_id = (SELECT id FROM u)
      UNION ALL SELECT 'n' || n::text FROM day_notes n WHERE user_id = (SELECT id FROM u)
      UNION ALL SELECT 'g' || g::text FROM groups g WHERE user_id = (SELECT id FROM u)
      UNION ALL SELECT 'j' || j::text FROM journals j WHERE user_id = (SELECT id FROM u)
      UNION ALL SELECT 'i' || i::text FROM journal_entries i WHERE user_id = (SELECT id FROM u)
      UNION ALL SELECT 'p' || p::text FROM journal_prompts p WHERE user_id = (SELECT id FROM u)
      UNION ALL SELECT 'o' || o::text FROM imports o WHERE user_id = (SELECT id FROM u)
      UNION ALL SELECT 'm' || m::text FROM mcp_connections m WHERE user_id = (SELECT id FROM u)) t(x)""")


def emails_to(address: str) -> list[str]:
    """The emails the api wrote for an address (the stack's mail folder)."""
    names = stack.srv(f"grep -l -i 'To: .*{address}' habit-tracker/mail/*.eml 2>/dev/null | sort", check=False)
    return [stack.srv(f"cat {name}").stdout for name in names.stdout.split()]


def reset_code(email_text: str) -> str:
    """The 6-digit code in a password reset email (on a line of its own)."""
    text = email_text.replace("=\n", "").replace("=3D", "=")
    found = re.findall(r"^ {4}([0-9]{6})\s*$", text, re.MULTILINE)
    assert found, email_text[:500]
    return found[-1]


def link_secret(email_text: str) -> str:
    """The secret of the link in an email (after #)."""
    text = email_text.replace("=\n", "").replace("=3D", "=")
    found = re.findall(r"#([A-Za-z0-9_-]{30,})", text)
    assert found, email_text[:500]
    return found[0]


TODAY = date.today().isoformat()
# Each run's made-up addresses are its own, so a run on a stack left running
# (--no-start) meets none of an earlier run's accounts or emails.
RUN = str(int(time.time()))[-6:]
YESTERDAY = (date.today() - timedelta(days=1)).isoformat()


# ---------------------------------------------------------------- sections


def section_headers() -> None:
    stack.say("headers: every kind of reply (API8)")
    login_page = one("GET", "/login", headers={"X-Habits-Client": WEB})
    asset = re.search(r'(/_next/static/[^"\']+\.js)', login_page.body)
    kinds = {
        "a web page (/login)": req("GET", "/login"),
        "the start page signed out (a redirect)": req("GET", "/"),
        "a script file": req("GET", asset.group(1) if asset else "/favicon.ico"),
        "a missing web page": req("GET", "/no-such-page"),
        "the API (health)": req("GET", "/api/health"),
        "the API signed out (401)": req("GET", "/api/auth/me"),
        "the API, a missing route (404)": req("GET", "/api/no-such-route"),
        "the API, a refused body (422)": req("POST", "/api/auth/login", body={"email": 5}),
        "the API, wrong method (405)": req("DELETE", "/api/health"),
        "nginx refusing a large body (413)": req("POST", "/api/sync", raw=b"x" * (1024 * 1024 + 10),
                                                  headers={"Content-Type": "application/json"}),
        "the detailed health check through nginx": req("GET", "/api/health/details"),
        "plain http": req("GET", "/login", scheme="http"),
    }
    replies = dict(zip(kinds, send(list(kinds.values()), label="headers")))
    # nginx's own 429: a burst on /api/auth/ from one address.
    burst_source = next_source()
    burst = send([req("GET", "/api/auth/features", source=burst_source) for _ in range(40)], parallel=20)
    refused = next((r for r in burst if r.status == 429), None)
    if refused:
        replies["nginx refusing too many requests (429)"] = refused
    for what, reply in replies.items():
        if what == "plain http":
            finding("headers", reply.status in (301, 308) and (reply.header("location") or "").startswith(
                f"https://{DOMAIN}/"), "plain http only redirects to https", "medium",
                f"{reply.status} -> {reply.header('location')}")
            continue
        problems = [f"{name}: {reply.headers(name) or 'missing'}" for name, value in SECURITY.items()
                    if reply.headers(name) != [value]]
        server = reply.headers("server")
        if server != ["nginx"]:
            problems.append(f"server: {server}")
        if reply.headers("x-powered-by"):
            problems.append(f"x-powered-by: {reply.headers('x-powered-by')}")
        finding("headers", not problems, f"{what} ({reply.status}): each security header once, no versions",
                "medium", "; ".join(problems))
    details = replies["the detailed health check through nginx"]
    finding("headers", details.status == 404, "the detailed health check is refused through nginx", "medium",
            str(details.status))
    finding("headers", refused is not None and (refused.json or {}).get("detail")
            == "Too many requests. Wait a moment and try again." and refused.header("retry-after") == "1",
            "nginx's own 429 is JSON with a sentence and Retry-After", "low", repr(refused))
    page = replies["a web page (/login)"]
    finding("headers", page.header("content-security-policy") is not None,
            "the web app sends a Content-Security-Policy (limits what injected script could do)", "low",
            "no Content-Security-Policy header: X-Frame-Options already stops framing; React escapes text, so a"
            " policy is a second wall, not a fix for a known hole")
    finding("headers", page.header("permissions-policy") is not None,
            "the web app sends a Permissions-Policy (camera, microphone, location off)", "info",
            "missing; the app uses none of them, so this only matters if a script were injected")
    api = replies["the API signed out (401)"]
    finding("headers", "no-store" in (api.header("cache-control") or ""),
            "API replies say Cache-Control: no-store (personal data never cached)", "low",
            f"cache-control: {api.header('cache-control')}; replies carry no validators, so browsers don't"
            " reuse them, but shared computers and proxies are told nothing")

    # Cookies of a browser sign-in.
    account = sign_in_both({"email": "user2@example.com", "password": stack.PASSWORD})
    session = next(v for v in account["set_cookie"] if v.startswith("habits_session="))
    flags = {part.strip().split("=")[0].lower() for part in session.split(";")[1:]}
    same_site = session.lower().replace(" ", "")
    finding("headers", {"httponly", "secure", "samesite"} <= flags
            and ("samesite=lax" in same_site or "samesite=strict" in same_site),
            "the sign-in cookie is HttpOnly, Secure and SameSite", "high", session.split(";", 1)[1].strip())
    device = next((v for v in account["set_cookie"] if v.startswith("habits_device=")), "")
    finding("headers", "httponly" in device.lower() and "secure" in device.lower(),
            "the browser's device cookie is HttpOnly and Secure", "low", device.split(";", 1)[-1].strip())

    # CORS: another site's page may not read replies.
    evil = send([
        req("OPTIONS", "/api/habits", headers={"Origin": "https://evil.example", "Access-Control-Request-Method": "PUT",
                                               "Access-Control-Request-Headers": "x-requested-with"}),
        req("GET", "/api/auth/me", account, cookie=True, headers={"Origin": "https://evil.example"}),
    ])
    finding("headers", all(r.header("access-control-allow-origin") is None for r in evil),
            "no CORS: another site's page can't read API replies or send the CSRF header",
            "high", "; ".join(f"{r.status} acao={r.header('access-control-allow-origin')}" for r in evil))
    trace = one("TRACE", "/api/health")
    finding("headers", trace.status in (405, 400, 501), "TRACE is not answered", "low", str(trace.status))

    versions = send_tls(["TLSv1", "TLSv1_1", "TLSv1_2", "TLSv1_3"])
    finding("headers", versions["TLSv1"].startswith("refused") and versions["TLSv1_1"].startswith("refused")
            and versions["TLSv1_2"].startswith("accepted") and versions["TLSv1_3"].startswith("accepted"),
            "only TLS 1.2 and 1.3 (certbot's settings)", "medium", json.dumps(versions))


def send_tls(versions: list[str]) -> dict:
    global _job
    _job += 1
    job_file, out_file = stack.SCRATCH / f"attack-{_job}.json", stack.SCRATCH / f"attack-{_job}-out.json"
    job_file.write_text(json.dumps({"requests": [], "tls_versions": versions, "out": f"/load/{out_file.name}"}),
                        encoding="utf-8")
    stack.run("docker", "exec", stack.LOADGEN, "python", "/scripts/test_attacks.py", "--inside", f"/load/{job_file.name}")
    return json.loads(out_file.read_text(encoding="utf-8"))


PUBLIC = {("POST", "/api/auth/login"), ("GET", "/api/auth/features"), ("POST", "/api/auth/signup"),
          ("POST", "/api/auth/verify/resend"), ("POST", "/api/auth/verify"), ("POST", "/api/auth/verify/refuse"),
          ("POST", "/api/auth/links/check"),
          ("POST", "/api/auth/password/forgot"), ("POST", "/api/auth/password/reset"),
          ("POST", "/api/auth/delete/request"), ("POST", "/api/auth/delete/confirm"), ("POST", "/api/auth/not-me"),
          ("POST", "/api/auth/email/confirm"), ("GET", "/api/health"), ("POST", "/api/auth/password/code"),
          # AI connections (OAuth and the MCP address, which takes only POST with its own token).
          ("GET", "/.well-known/oauth-protected-resource/mcp"), ("GET", "/.well-known/oauth-protected-resource"),
          ("GET", "/.well-known/oauth-authorization-server"), ("GET", "/mcp"), ("DELETE", "/mcp"),
          ("POST", "/api/oauth/register"), ("POST", "/api/oauth/token"), ("POST", "/api/oauth/revoke")}


def routes() -> list[tuple[str, str]]:
    """Every API operation, from the app itself (the description is built in
    the process; production doesn't serve it)."""
    spec = json.loads(stack.run("docker", "exec", stack.LOADGEN, "python", "-c",
                                "import json; from app.main import app; print(json.dumps(app.openapi()))").stdout)
    return [(method.upper(), path) for path, ops in spec["paths"].items() for method in ops]


def section_isolation(a: dict, b: dict) -> None:
    stack.say("isolation: every route as a second account, and signed out (API1, API5)")
    # Names only A has, so finding one in B's replies means a leak.
    habit, category = str(uuid.uuid4()), str(uuid.uuid4())
    made = send([req("POST", "/api/categories", a, body={"id": category, "name": "A-only category"}),
                 req("POST", "/api/habits", a, body={"id": habit, "name": "A-only habit", "kind": "check",
                                                     "start_date": YESTERDAY, "category_id": category}),
                 req("PUT", f"/api/days/{YESTERDAY}/note", a, body={"note": "A's private note"})])
    assert [r.status for r in made][:2] in ([201, 201], [200, 200], [200, 201], [201, 200]), made
    one("PUT", f"/api/entries/{habit}/{YESTERDAY}", a, body={"value": 100, "note": "A's private entry note"})
    a_owned = owned(a)
    a_sessions = one("GET", "/api/auth/sessions", a).json
    a_session = a_sessions[0]["id"]
    group, journal, jentry, prompt = (str(uuid.uuid4()) for _ in range(4))
    more = send([req("POST", "/api/groups", a, body={"id": group, "name": "A-only group"}),
                 req("POST", "/api/journals", a, body={"id": journal, "name": "A-only journal"}),
                 req("POST", "/api/journal/prompts", a, body={"id": prompt, "text": "A-only prompt"}),
                 req("POST", "/api/mcp/keys", a, body={"name": "A-only AI key"})])
    written = one("POST", "/api/journal", a, body={"id": jentry, "journal_id": journal, "day": YESTERDAY,
                                                   "body": "A-only journal text"})
    assert [r.status for r in [*more, written]] == [201] * 5, (more, written)
    connection = more[3].json["connection"]["id"]
    a_import = str(uuid.uuid4())
    sent = one("POST", "/api/import", a, body={"mode": "merge"}, headers={"X-Import-Id": a_import})
    assert sent.status == 202, sent
    for _ in range(60):  # until it is over, so nothing of A's changes by itself below
        if one("GET", f"/api/imports/{a_import}", a).json["state"] == "done":
            break
        time.sleep(0.5)
    a_ids = (habit, category, a_session, group, journal, jentry, prompt, connection, a_import)
    before = account_rows(a["email"])
    ids = {"habit_id": habit, "category_id": category, "session_id": a_session, "day": YESTERDAY,
           "group_id": group, "journal_id": journal, "entry_id": jentry, "prompt_id": prompt,
           "connection_id": connection, "import_id": a_import,
           "client_id": str(uuid.uuid4())}  # an AI app's registration belongs to no account
    bodies = {
        ("POST", "/api/auth/login"): {"email": a["email"], "password": "not A's password", "platform": "android"},
        ("PATCH", "/api/auth/me"): {"display_name": "B was here"},
        ("POST", "/api/auth/password"): {"current_password": a["password"], "new_password": "b's new password 1"},
        ("POST", "/api/auth/signup"): {"email": a["email"], "password": "a fresh password 1"},
        ("POST", "/api/auth/verify/resend"): {"email": a["email"]},
        ("POST", "/api/auth/verify"): {"token": "x" * 43},
        ("POST", "/api/auth/links/check"): {"token": "x" * 43},
        ("POST", "/api/auth/password/forgot"): {"email": a["email"]},
        ("POST", "/api/auth/password/reset"): {"token": "x" * 43, "new_password": "taken over password 1"},
        ("POST", "/api/auth/email"): {"new_email": a["email"], "password": a["password"]},
        ("POST", "/api/auth/email/confirm"): {"token": "x" * 43},
        ("POST", "/api/auth/delete"): {"password": a["password"]},
        ("POST", "/api/auth/delete/request"): {"email": a["email"]},
        ("POST", "/api/auth/delete/confirm"): {"token": "x" * 43},
        ("POST", "/api/auth/not-me"): {"token": "x" * 43},
        ("POST", "/api/auth/verify/refuse"): {"token": "x" * 43},
        ("POST", "/api/categories"): {"id": category, "name": "taken by B"},
        ("PATCH", "/api/categories/{category_id}"): {"name": "renamed by B"},
        ("POST", "/api/habits"): {"id": habit, "name": "taken by B", "kind": "check", "start_date": TODAY},
        ("POST", "/api/habits/reorder"): {"ids": [habit]},
        ("POST", "/api/groups"): {"id": group, "name": "taken by B", "habit_ids": [habit]},
        ("POST", "/api/groups/reorder"): {"ids": [group]},
        ("POST", "/api/groups/move"): {"habit_ids": [habit], "group_id": group},
        ("PATCH", "/api/groups/{group_id}"): {"name": "renamed by B"},
        ("POST", "/api/journals"): {"id": journal, "name": "taken by B"},
        ("PATCH", "/api/journals/{journal_id}"): {"name": "renamed by B"},
        ("POST", "/api/journal"): {"id": jentry, "journal_id": journal, "day": YESTERDAY, "body": "B"},
        ("PATCH", "/api/journal/{entry_id}"): {"body": "B was here"},
        ("POST", "/api/journal/prompts"): {"id": prompt, "text": "taken by B"},
        ("PATCH", "/api/journal/prompts/{prompt_id}"): {"text": "renamed by B"},
        ("POST", "/api/mcp/keys"): {"name": "B's AI key"},
        ("PATCH", "/api/mcp/connections/{connection_id}"): {"name": "renamed by B"},
        ("POST", "/api/import"): {
            "mode": "merge",
            "categories": [{"id": category, "name": "imported by B"}],
            "habits": [{"id": habit, "name": "imported by B", "kind": "check", "start_date": YESTERDAY,
                        "category_ids": [category], "schedule": [{"start": YESTERDAY, "weekdays": 127}]}],
            "entries": [{"habit_id": habit, "day": YESTERDAY, "value": 0, "note": "B"}],
            "day_notes": [{"day": YESTERDAY, "note": "B"}],
            "journals": [{"id": journal, "name": "imported by B"}],
            "journal_entries": [{"id": jentry, "journal_id": journal, "habit_id": habit, "category_id": category,
                                 "day": YESTERDAY, "entry_at": int(time.time() * 1000), "body": "B"}]},
        ("PATCH", "/api/habits/{habit_id}"): {"name": "renamed by B", "archived_on": TODAY},
        ("PUT", "/api/entries/{habit_id}/{day}"): {"value": 0, "note": "B's note on A's habit"},
        ("PUT", "/api/days/{day}/note"): {"note": "B's note"},
        ("POST", "/api/sync"): {"cursor": 0, "changes": {
            "habits": [{"id": habit, "name": "overwritten by B", "kind": "check", "start_date": TODAY,
                        "schedule": [{"start": TODAY, "weekdays": 127}], "updated_at": int(time.time() * 1000) + 5000}],
            "categories": [{"id": category, "name": "overwritten by B", "updated_at": int(time.time() * 1000) + 5000}],
            "entries": [{"habit_id": habit, "day": YESTERDAY, "value": 0, "updated_at": int(time.time() * 1000) + 5000}],
            "day_notes": [{"day": YESTERDAY, "note": "B", "updated_at": int(time.time() * 1000) + 5000}]}},
    }
    queries = {"/api/stats/scores": f"?start={YESTERDAY}&end={TODAY}", "/api/stats/habits": f"?today={TODAY}",
               "/api/auth/activity": "?offset=0&limit=50"}
    operations = [(m, p) for m, p in routes() if p != "/api/health/details"]
    as_b, signed_out = [], []
    for method, path in operations:
        filled = path.format(**ids) + queries.get(path, "")
        body = bodies.get((method, path))
        if (method, path) == ("POST", "/api/auth/logout"):
            continue  # signing B out would end the rest of the checks; done below with a spare session
        as_b.append(req(method, filled, b, body=body))
        signed_out.append(req(method, filled, None, body=body))
    b_replies = send(as_b, label="as B")
    out_replies = send(signed_out, label="signed out")
    leaks = []
    for spec, reply in zip(as_b, b_replies):
        text = reply.body
        for secret in (*a_ids, a["email"], "A's private note", "A-only habit", "A-only category",
                       "A's private entry note", "A-only group", "A-only journal", "A-only prompt",
                       "A-only AI key"):
            if secret in text and secret not in spec["path"]:  # an id B typed into the address may come back
                leaks.append(f"{spec['method']} {spec['path']} -> {reply.status} shows {secret[:20]!r}")
        if reply.status >= 500:
            leaks.append(f"{spec['method']} {spec['path']} -> {reply.status}")
    succeeded_on_a = [f"{s['method']} {s['path']} -> {r.status}" for s, r in zip(as_b, b_replies)
                      if r.status < 300 and any(i in s["path"] for i in a_ids)]
    finding("isolation", not leaks, f"{len(as_b)} routes as account B aimed at A's ids: nothing of A's in any reply",
            "high", "; ".join(leaks))
    finding("isolation", not succeeded_on_a, "no route acting on A's ids succeeded for B", "high",
            "; ".join(succeeded_on_a))
    after = account_rows(a["email"])
    finding("isolation", after == before, "A's account, habits, categories, groups, entries, notes, journals, prompts,"
            " imports and AI connections are unchanged", "high", f"{before} -> {after}")
    imported = [r for s, r in zip(as_b, b_replies) if s["path"] == "/api/import"]
    finding("isolation", [r.status for r in imported] == [200], "B's import naming A's ids is taken as B's own rows",
            "high", str([(r.status, r.body[:200]) for r in imported]))
    for spec, reply in zip(as_b, b_replies):
        if spec["path"].startswith("/api/auth/sessions/") and spec["method"] == "DELETE":
            still = one("GET", "/api/auth/me", a)
            finding("isolation", reply.status == 404 and still.status == 200,
                    "B can't sign out A's device by its id", "high", f"{reply.status}; A: {still.status}")
    private = [(s, r) for s, r in zip(signed_out, out_replies)
               if (s["method"], re.sub(r"\?.*", "", s["path"])) not in PUBLIC]
    not_401 = [f"{s['method']} {s['path']} -> {r.status}" for s, r in private if r.status != 401]
    finding("isolation", not not_401, f"signed out, every one of the {len(private)} private routes answers 401",
            "high", "; ".join(not_401))
    public_5xx = [f"{s['method']} {s['path']} -> {r.status}" for s, r in zip(signed_out, out_replies) if r.status >= 500]
    finding("isolation", not public_5xx, "no route answers a signed-out visitor with a server error", "medium",
            "; ".join(public_5xx))
    # The B's view of lists and statistics only ever shows B's own ids.
    pulled = one("POST", "/api/sync", b, body={"cursor": 0, "changes": {}})
    finding("isolation", habit not in pulled.body and category not in pulled.body,
            "B's own full sync from 0 holds none of A's rows", "high", str(pulled.status))
    # B signs out: only B's session ends.
    spare = sign_in_both({"email": b["email"], "password": b["password"]})
    out = one("POST", "/api/auth/logout", spare)
    after_out = send([req("GET", "/api/auth/me", spare), req("GET", "/api/auth/me", a), req("GET", "/api/auth/me", b)])
    finding("isolation", out.status in (200, 204) and [r.status for r in after_out] == [401, 200, 200],
            "signing out ends only that session (not A's, not B's other one)", "high",
            f"{out.status}; {[r.status for r in after_out]}")
    # Health details and API docs are not reachable from outside (API9).
    hidden = send([req("GET", "/api/docs"), req("GET", "/api/openapi.json"), req("GET", "/api/redoc"),
                   req("GET", "/api/health/details")])
    finding("isolation", all(r.status == 404 for r in hidden),
            "the API docs, its description and the detailed health check are not served (API9)", "medium",
            str([r.status for r in hidden]))


def section_properties(a: dict, b: dict) -> None:
    stack.say("properties: extra fields in bodies (mass assignment) and what replies reveal (API3)")
    a_id = stack.psql(f"SELECT id FROM users WHERE email = '{a['email']}'")
    b_id = stack.psql(f"SELECT id FROM users WHERE email = '{b['email']}'")
    extra = {"user_id": int(a_id), "rev": 999_999_999, "deleted": True, "purged_rev": 999, "email_verified": False,
             "password_hash": "x", "is_admin": True, "role": "admin", "created_at": 1}
    new_habit, new_category = str(uuid.uuid4()), str(uuid.uuid4())
    replies = send([
        req("PATCH", "/api/auth/me", b, body={"display_name": "B renamed", "email": "taken@example.com", **extra,
                                              "id": int(a_id)}),
        req("POST", "/api/habits", b, body={"id": new_habit, "name": "B habit", "kind": "check", "start_date": TODAY,
                                            "updated_at": 4_102_444_800_000, **extra}),
        req("POST", "/api/categories", b, body={"id": new_category, "name": "B category", **extra}),
        req("PUT", f"/api/days/{TODAY}/note", b, body={"note": "B note", **extra}),
        req("POST", "/api/auth/login", body={"email": b["email"], "password": b["password"], "platform": "android",
                                             "expires_at": 4_102_444_800_000, "user_id": int(a_id), "token": "chosen"}),
    ], label="properties")
    habit_rows = stack.psql(f"SELECT user_id || ' ' || deleted || ' ' || (rev < 999999999) FROM habits WHERE id = '{new_habit}'")
    category_rows = stack.psql(f"SELECT user_id || ' ' || deleted FROM categories WHERE id = '{new_category}'")
    user = stack.psql(f"SELECT email || ' ' || display_name || ' ' || email_verified || ' ' || (rev < 999999999)"
                      f" || ' ' || purged_rev FROM users WHERE id = {b_id}")
    finding("properties", replies[0].status == 200 and user == f"{b['email']} B renamed true true 0",
            "PATCH /auth/me changes only the display name (not the email, confirmation, revision)", "high",
            f"{replies[0].status}; {user}")
    finding("properties", replies[1].status in (200, 201) and habit_rows == f"{b_id} false true",
            "a new habit with user_id, rev and deleted planted is B's, live, with the server's revision", "high",
            f"{replies[1].status}; {habit_rows}")
    finding("properties", replies[2].status in (200, 201) and category_rows == f"{b_id} false",
            "a new category with planted fields is B's and live", "high", f"{replies[2].status}; {category_rows}")
    login = replies[4]
    expires = stack.psql(f"SELECT max(expires_at) < 4102444800000 FROM sessions WHERE user_id = {b_id}")
    finding("properties", login.status == 200 and login.json.get("token") != "chosen" and expires == "t",
            "a sign-in can't choose its token, its account or its expiry", "high", f"{login.status} {expires}")
    # A habit's kind never changes, through the web or sync.
    kind = send([req("PATCH", f"/api/habits/{new_habit}", b, body={"kind": "percent"}),
                 req("POST", "/api/sync", b, body={"cursor": 0, "changes": {"habits": [
                     {"id": new_habit, "kind": "percent", "updated_at": int(time.time() * 1000) + 10_000}]}})])
    stored = stack.psql(f"SELECT kind FROM habits WHERE id = '{new_habit}'")
    finding("properties", stored == "check", "a habit's kind can't be changed (web or sync)", "medium",
            f"{kind[0].status}, sync rejected {kind[1].json and kind[1].json.get('rejected')}; stored {stored}")
    # Sync rows with planted fields.
    planted = one("POST", "/api/sync", b, body={"cursor": 0, "changes": {"entries": [
        {"habit_id": new_habit, "day": TODAY, "value": 100, "updated_at": int(time.time() * 1000),
         "user_id": int(a_id), "rev": 1}]}})
    entry = stack.psql(f"SELECT user_id || ' ' || (rev > 1) FROM entries WHERE habit_id = '{new_habit}' AND day = '{TODAY}'")
    finding("properties", planted.status == 200 and entry == f"{b_id} true", "sync ignores a planted user_id and rev",
            "high", f"{planted.status} {entry}")
    # What replies reveal: never hashes, never another account.
    me, sessions, activity, export = send([req("GET", "/api/auth/me", b), req("GET", "/api/auth/sessions", b),
                                           req("GET", "/api/auth/activity?offset=0&limit=50", b),
                                           req("GET", "/api/export", b)])
    revealed = [f"{name}: {key}" for name, reply in (("me", me), ("sessions", sessions), ("activity", activity),
                                                     ("export", export))
                for key in ("password_hash", "token_hash", "device_key", "argon2") if key in reply.body]
    finding("properties", not revealed, "no reply carries a password hash, a token hash or a device key", "high",
            "; ".join(revealed))
    finding("properties", me.json and set(me.json) <= {"id", "email", "display_name", "sign_in_emails"},
            "/auth/me holds only the account's own basics", "low", str(sorted(me.json or {})))


INJECTIONS = [
    "x'); DROP TABLE habits; --",
    "' OR '1'='1",
    "1; SELECT pg_sleep(5); --",
    "$$; DROP TABLE users; $$",
    "<script>alert(1)</script>",
    "\"><img src=x onerror=alert(1)>",
    "{{7*7}} ${7*7} %s%s%n",
    "../../etc/passwd",
    "‮evil‬ \U0001f600",
    "a\r\nSet-Cookie: injected=1",
]


def section_injection(b: dict) -> None:
    stack.say("injection: SQL, script and template text, path tricks, NUL in every field")
    tables_before = stack.psql("SELECT count(*) FROM pg_tables WHERE schemaname = 'public'")
    habit_id = owned(b)["habits"][0]["id"]
    specs, expect_stored = [], []
    for n, text in enumerate(INJECTIONS):
        hid = str(uuid.uuid4())
        specs += [
            req("POST", "/api/habits", b, body={"id": hid, "name": text[:60], "description": text, "kind": "check",
                                                "start_date": TODAY, "color": text[:20]}),
            req("PUT", f"/api/entries/{habit_id}/{TODAY}", b, body={"value": 100, "note": text}),
            req("PUT", f"/api/days/{TODAY}/note", b, body={"note": text}),
            req("PATCH", "/api/auth/me", b, body={"display_name": text}),
            req("POST", "/api/categories", b, body={"name": text[:60], "color": text[:20]}),
            req("POST", "/api/auth/login", body={"email": text, "password": text, "device_name": text}),
            req("POST", "/api/auth/password/forgot", body={"email": text}),
            req("POST", "/api/auth/signup", body={"email": f"x{n}{text}@example.com", "password": text * 2}),
            req("POST", "/api/sync", b, body={"cursor": 0, "changes": {"habits": [
                {"id": str(uuid.uuid4()), "name": text[:60], "description": text, "kind": "check", "start_date": TODAY,
                 "schedule": [{"start": TODAY, "weekdays": 127}], "updated_at": int(time.time() * 1000)}]}}),
        ]
        expect_stored.append((hid, text))
    # Paths and query parameters.
    for text in ("../../etc/passwd", "%2e%2e%2f%2e%2e%2fetc%2fpasswd", "' OR 1=1--", "%00", "1e400", "9999-12-31",
                 "0001-01-05", "2026-02-30", "-1", "999999999999999999999999"):
        quoted = text.replace("'", "%27").replace(" ", "%20")
        specs += [req("GET", f"/api/days/{quoted}", b), req("GET", f"/api/habits/{quoted}/entries", b),
                  req("GET", f"/api/stats/habits?today={quoted}", b),
                  req("GET", f"/api/stats/scores?start={quoted}&end={TODAY}", b),
                  req("GET", f"/api/auth/activity?offset={quoted}&limit={quoted}", b),
                  req("DELETE", f"/api/auth/sessions/{quoted}", b), req("GET", f"/{quoted}")]
    # NoSQL-style objects where text belongs.
    specs += [req("POST", "/api/auth/login", body={"email": {"$gt": ""}, "password": {"$ne": None}}),
              req("POST", "/api/auth/login", body={"email": ["a@b.c"], "password": True})]
    replies = send(specs, parallel=4, label="injection")
    errors = [f"{s['method']} {s['path'][:60]} -> {r.status}" for s, r in zip(specs, replies) if r.status >= 500 or r.status == 0]
    slow = [f"{s['method']} {s['path'][:40]} {r.seconds}s" for s, r in zip(specs, replies) if r.seconds > 4]
    finding("injection", not errors, f"{len(specs)} requests with injection text: no server error", "high",
            "; ".join(errors[:10]))
    finding("injection", not slow, "no injected pg_sleep ran (no reply took over 4 s)", "high", "; ".join(slow))
    tables_after = stack.psql("SELECT count(*) FROM pg_tables WHERE schemaname = 'public'")
    finding("injection", tables_before == tables_after, f"every table is still there ({tables_after})", "high")
    stored_ok = []
    for hid, text in expect_stored:
        row = stack.psql(f"SELECT description FROM habits WHERE id = '{hid}'", check=False)
        stored_ok.append(row == text.replace("\r\n", "\n") or row == text or row == "")
    finding("injection", all(stored_ok), "text that was accepted is stored exactly as sent, as plain text", "high",
            str(stored_ok))
    nul = send([req("POST", "/api/habits", b, body={"name": "a\u0000b", "kind": "check", "start_date": TODAY}),
                req("PUT", f"/api/days/{TODAY}/note", b, body={"note": "a\u0000b"}),
                req("POST", "/api/auth/login", body={"email": "a\u0000@b.c", "password": "x"})])
    finding("injection", all(r.status == 422 for r in nul), "text with a NUL character gets a clean 422", "medium",
            str([r.status for r in nul]))
    header = one("GET", "/api/auth/me", b, headers={"X-Habits-Client": "android/1.4.0'; DROP TABLE users; --"})
    finding("injection", header.status in (200, 426), "injection text in the app-version header is harmless",
            "medium", str(header.status))
    # Script text comes back as JSON text (the web app renders it with React, which escapes it).
    day = one("GET", f"/api/days/{TODAY}", b)
    finding("injection", "application/json" in (day.header("content-type") or ""),
            "replies holding user text are JSON, never HTML", "medium", day.header("content-type") or "")
    csv = one("GET", "/api/export/entries.csv", b)
    finding("injection", csv.status == 200 and "\n=" not in csv.body and ",=" not in csv.body,
            "the CSV export neutralises cells starting with = + - @ (spreadsheet formulas)", "medium",
            csv.body[:200].replace("\n", " | "))


def section_csrf(b: dict) -> None:
    stack.say("csrf: cookie-authenticated writes from another site")
    # A browser session of its own: the isolation section's "sign out other
    # devices", sent as B, ended B's earlier one.
    b = sign_in_both(b)
    alive = one("GET", "/api/auth/me", b, cookie=True)
    assert alive.status == 200, alive
    cookie = {"Cookie": f"habits_session={b['web_token']}", "X-Habits-Client": WEB}
    if not owned(b)["habits"]:
        one("POST", "/api/habits", b, body={"name": "B habit", "kind": "check", "start_date": TODAY})
    habit_id = owned(b)["habits"][0]["id"]
    tries = {
        "JSON write without the CSRF header": req("PUT", f"/api/days/{TODAY}/note", None, body={"note": "csrf"},
                                                    headers=cookie),
        "a form post (what another site's form can send)": req(
            "POST", "/api/auth/logout", None, raw=b"a=1",
            headers={**cookie, "Content-Type": "application/x-www-form-urlencoded", "Origin": "https://evil.example"}),
        "text/plain JSON (what fetch without preflight can send)": req(
            "PUT", f"/api/entries/{habit_id}/{TODAY}", None, raw=b'{"value": 0}',
            headers={**cookie, "Content-Type": "text/plain", "Origin": "https://evil.example"}),
        "delete account by form": req("POST", "/api/auth/delete", None, raw=b"password=x",
                                      headers={**cookie, "Content-Type": "application/x-www-form-urlencoded"}),
        "revoke other devices without the header": req("POST", "/api/auth/sessions/revoke-others", None,
                                                       headers=cookie),
    }
    replies = dict(zip(tries, send(list(tries.values()), label="csrf")))
    for what, reply in replies.items():
        # 403: the CSRF guard. (401 would only mean the session was gone.)
        finding("csrf", reply.status in (403, 415, 422) and reply.status != 401, f"{what}: refused", "high",
                f"{reply.status} {reply.body[:80]}")
    still = one("GET", "/api/auth/me", b, cookie=True)
    finding("csrf", still.status == 200, "the browser session survived every attempt", "high", str(still.status))
    # GET routes must not change anything a forged link could abuse.
    before = account_rows(b["email"])
    send([req("GET", path, b, cookie=True) for path in ("/api/export", "/api/export/entries.csv", "/api/habits",
                                                        f"/api/days/{TODAY}", "/api/auth/sessions")])
    finding("csrf", account_rows(b["email"]) == before, "GET requests change no data (an export only adds an"
            " 'export' line to Recent activity)", "medium")


def section_sessions() -> None:
    stack.say("sessions: after revocation, expiry, a password change, a reset, 'This wasn't me', deletion (API2)")
    c = new_account(f"sessions-c-{RUN}@example.com")
    c2 = sign_in_both(c)
    sessions = one("GET", "/api/auth/sessions", c).json
    other = next(s for s in sessions if not s["current"])
    revoked = one("DELETE", f"/api/auth/sessions/{other['id']}", c)
    after = send([req("GET", "/api/auth/me", c2), req("GET", "/api/auth/me", c2, cookie=True),
                  req("GET", "/api/auth/me", c)])
    finding("sessions", revoked.status in (200, 204) and sum(r.status == 401 for r in after[:2]) >= 1
            and after[2].status == 200, "a revoked device is signed out at once; the others stay", "high",
            f"{revoked.status}; {[r.status for r in after]}")
    one("POST", "/api/auth/sessions/revoke-others", c)
    after = send([req("GET", "/api/auth/me", c2), req("GET", "/api/auth/me", c2, cookie=True),
                  req("GET", "/api/auth/me", c), req("GET", "/api/auth/me", c, cookie=True)])
    finding("sessions", [r.status for r in after] == [401, 401, 200, 401] or [r.status for r in after][:2] == [401, 401],
            "'sign out other devices' ends every other session", "high", str([r.status for r in after]))
    # Expiry: 14 days after last use.
    c3 = sign_in_both(c)
    stack.psql(f"UPDATE sessions SET last_used_at = last_used_at - 15 * 86400000, expires_at = expires_at - 15 * 86400000"
               f" WHERE token_hash = encode(sha256('{c3['android_token']}'::bytea), 'hex')")
    expired = one("GET", "/api/auth/me", c3)
    finding("sessions", expired.status == 401, "a session unused for 14 days is refused", "high", str(expired.status))
    # Password change: every other session ends; this one stays.
    c4 = sign_in_both(c)
    changed = one("POST", "/api/auth/password", c, body={"current_password": c["password"],
                                                         "new_password": "sessions new password 2"})
    after = send([req("GET", "/api/auth/me", c4), req("GET", "/api/auth/me", c4, cookie=True),
                  req("GET", "/api/auth/me", c)])
    finding("sessions", changed.status in (200, 204) and [r.status for r in after] == [401, 401, 200],
            "a password change signs out every other device and keeps this one", "high",
            f"{changed.status}; {[r.status for r in after]}")
    c["password"] = "sessions new password 2"
    old_password = one("POST", "/api/auth/login", body={"email": c["email"], "password": stack.PASSWORD,
                                                       "platform": "android"})
    finding("sessions", old_password.status == 401, "the old password no longer signs in", "high",
            str(old_password.status))
    # A reset by email: a 6-digit code, swapped once for a reset secret;
    # every session ends, the secret works once.
    c5 = sign_in_both(c)
    asked = one("POST", "/api/auth/password/forgot", body={"email": c["email"]})
    time.sleep(2)
    code = reset_code(emails_to(c["email"])[-1])
    swapped = send([req("POST", "/api/auth/password/code", body={"email": c["email"], "code": code})
                    for _ in range(2)], parallel=2, together=True)
    finding("sessions", sorted(r.status for r in swapped) == [200, 400],
            "a reset code is swapped for a reset secret once, even when sent twice at the same moment", "high",
            str([r.status for r in swapped]))
    secret = next(r.json["token"] for r in swapped if r.status == 200)
    reset = send([req("POST", "/api/auth/password/reset", body={"token": secret, "new_password": "sessions reset 3"}),
                  req("POST", "/api/auth/password/reset", body={"token": secret, "new_password": "sessions reset 4"})])
    after = send([req("GET", "/api/auth/me", c5), req("GET", "/api/auth/me", c5, cookie=True),
                  req("GET", "/api/auth/me", c)])
    finding("sessions", asked.status in (200, 202) and reset[0].status in (200, 204) and reset[1].status >= 400
            and all(r.status == 401 for r in after), "a reset secret works once and signs out every device", "high",
            f"{asked.status}; reset {reset[0].status}, again {reset[1].status}; {[r.status for r in after]}")
    c["password"] = "sessions reset 3"
    # Guessing a reset code (a million values): five wrong tries end it,
    # however many addresses they come from, and the right one then fails too.
    stack.psql("DELETE FROM rate_limits")
    one("POST", "/api/auth/password/forgot", body={"email": c["email"]})
    time.sleep(2)
    code = reset_code(emails_to(c["email"])[-1])
    wrong = f"{(int(code) + 1) % 1_000_000:06d}"
    guesses = send([req("POST", "/api/auth/password/code", body={"email": c["email"], "code": wrong})
                    for _ in range(6)], parallel=6, together=True)
    late = one("POST", "/api/auth/password/code", body={"email": c["email"], "code": code})
    statuses = sorted(r.status for r in guesses)
    finding("sessions", statuses == [400] * 5 + [410] and late.status == 410,
            "a reset code stops working after 5 wrong tries, sent at once from 6 addresses", "high",
            f"{statuses}; the right code then {late.status}")
    # "This wasn't me" from a new-device email: every session ends.
    d = new_account(f"sessions-d-{RUN}@example.com")
    # New sign-in emails are off unless switched on (the owner's choice).
    stack.psql(f"UPDATE users SET sign_in_emails = true WHERE email = '{d['email']}'")
    sign_in_both(d)  # a new device: an email with a "This wasn't me" link
    time.sleep(2)
    not_me = [m for m in emails_to(d["email"]) if "wasn't me" in m.lower() or "not-me" in m]
    if not_me:
        secured = one("POST", "/api/auth/not-me", body={"token": link_secret(not_me[-1])})
        after = send([req("GET", "/api/auth/me", d), req("GET", "/api/auth/me", d, cookie=True)])
        finding("sessions", secured.status in (200, 204) and all(r.status == 401 for r in after),
                "'This wasn't me' signs out every device", "high", f"{secured.status}; {[r.status for r in after]}")
    else:
        finding("sessions", False, "'This wasn't me' signs out every device", "medium", "no new-device email found")
    # Deletion: the phone is told the account is gone; the browser is signed out.
    e = new_account(f"sessions-e-{RUN}@example.com")
    e2 = sign_in_both(e)
    deleted = one("POST", "/api/auth/delete", e, body={"password": e["password"]})
    after = send([req("GET", "/api/auth/me", e2), req("POST", "/api/sync", e2, body={"cursor": 0, "changes": {}}),
                  req("GET", "/api/auth/me", e2, cookie=True)])
    finding("sessions", deleted.status in (200, 204) and all(r.status == 401 for r in after)
            and (after[1].json or {}).get("code") == "account_deleted",
            "after deletion every session is refused, and phones are told the account is gone", "high",
            f"{deleted.status}; {[(r.status, (r.json or {}).get('code')) for r in after]}")
    rows = stack.psql(f"SELECT count(*) FROM users WHERE email = '{e['email']}'")
    finding("sessions", rows == "0", "the deleted account's rows are gone", "high", rows)
    # Logout clears the browser's cookie.
    f = sign_in_both(c)
    out = one("POST", "/api/auth/logout", f, cookie=True)
    cleared = [v for v in out.headers("set-cookie") if v.startswith("habits_session=")]
    finding("sessions", out.status in (200, 204) and cleared and ("max-age=0" in cleared[0].lower()
                                                                  or "expires=thu, 01 jan 1970" in cleared[0].lower()),
            "signing out in a browser deletes its cookie", "low", f"{out.status} {cleared}")
    # Session tokens are long and random; never in a URL.
    finding("sessions", len(c["android_token"]) >= 40 and len(set(c["android_token"])) > 20,
            "session tokens are long random strings (256 bits)", "high", f"{len(c['android_token'])} characters")


def section_limits(owner: dict) -> None:
    stack.say("limits: rate-limit evasion and floods (API2, API4, API6)")
    stack.psql("DELETE FROM rate_limits")
    spray = next_source()
    replies = send([req("POST", "/api/auth/login", body={"email": f"spray{i}@example.com", "password": "Password1",
                                                         "platform": "android"}, source=spray) for i in range(20)],
                   label="limits")
    statuses = [r.status for r in replies]
    finding("limits", statuses.count(429) >= 5 and 401 in statuses,
            "20 sign-ins from one address with 20 different emails get slowed down (429 after 10)", "high",
            str(statuses))
    retry = next((r for r in replies if r.status == 429), None)
    finding("limits", retry is not None and (retry.header("retry-after") or "").isdigit(),
            "every 429 carries Retry-After and a sentence", "low", repr(retry))
    # Spoofed X-Forwarded-For: the real address still counts.
    stack.psql("DELETE FROM rate_limits")
    source = next_source()
    replies = send([req("POST", "/api/auth/login", body={"email": f"xff{i}@example.com", "password": "Password1",
                                                         "platform": "android"}, source=source,
                        headers={"X-Forwarded-For": f"203.0.113.{i}", "X-Real-IP": f"198.51.100.{i}"})
                    for i in range(20)])
    finding("limits", [r.status for r in replies].count(429) >= 5,
            "claiming a new address in X-Forwarded-For each time doesn't get around it", "high",
            str([r.status for r in replies]))
    claimed = sign_in_both_with_header(owner, {"X-Forwarded-For": "203.0.113.77"})
    finding("limits", claimed == source or (claimed and claimed.startswith("10.77.")),
            "a sign-in claiming 203.0.113.77 is recorded with its real address", "high", str(claimed))
    # Many addresses guessing one account.
    stack.psql("DELETE FROM rate_limits")
    target = new_account(f"limits-target-{RUN}@example.com")
    guesses = send([req("POST", "/api/auth/login", body={"email": target["email"], "password": f"guess {i}",
                                                         "platform": "android"}) for i in range(40)], label="limits")
    statuses = [r.status for r in guesses]
    home = one("POST", "/api/auth/login", body={"email": target["email"], "password": target["password"],
                                                "platform": "android"}, source=_known_source(target))
    finding("limits", statuses.count(429) >= 10, "40 addresses guessing one account's password get slowed down"
            " (after 20)", "high", str(statuses))
    finding("limits", home.status == 200, "meanwhile the owner signs in from an address the account knows", "high",
            str(home.status))
    # Guessing the current password with a stolen session.
    stack.psql("DELETE FROM rate_limits")
    wrong = send([req("POST", "/api/auth/password", target, body={"current_password": f"guess {i}",
                                                                   "new_password": "stolen password 1"})
                  for i in range(8)])
    finding("limits", [r.status for r in wrong].count(429) >= 3,
            "8 wrong current passwords in 'change password' get slowed down (after 3)", "high",
            str([r.status for r in wrong]))
    # Many connections at once from one address: nginx keeps 40.
    stack.psql("DELETE FROM rate_limits")
    flood_source = next_source()
    flood = send([req("GET", f"/api/stats/scores?start={(date.today() - timedelta(days=364)).isoformat()}&end={TODAY}",
                      owner, source=flood_source) for _ in range(150)], parallel=120, together=True)
    statuses = [r.status for r in flood]
    bystander = one("GET", "/api/auth/me", target)
    told_busy = sum(busy(r) for r in flood)
    broke = sorted({r.status for r in flood if r.status not in (200, 429) and not busy(r)})
    finding("limits", statuses.count(429) > 0 and 0 not in statuses and not any(s >= 500 for s in broke),
            "150 requests at once from one address: nginx refuses what's over its limits, nothing breaks", "medium",
            f"{statuses.count(200)} answered, {statuses.count(429)} refused, {told_busy} told the server is busy,"
            f" others {broke}")
    finding("limits", bystander.status == 200 and bystander.seconds < 2, "another user is answered meanwhile",
            "high", f"{bystander.status} in {bystander.seconds} s")
    # Sign-up and email floods (API6).
    stack.psql("DELETE FROM rate_limits")
    one_address = next_source()
    signups = send([req("POST", "/api/auth/signup", body={"email": f"signup{i}-{RUN}@example.com",
                                                          "password": "a decent password 1"}, source=one_address)
                    for i in range(8)])
    finding("limits", [r.status for r in signups].count(429) >= 4, "8 sign-ups from one address: 4 at once, then waits (8 a day)", "medium",
            str([r.status for r in signups]))
    victim = target["email"]  # a real account: only those get emails
    already = len(emails_to(victim))
    bombs = send([req("POST", "/api/auth/password/forgot", body={"email": victim}) for _ in range(10)]
                 + [req("POST", "/api/auth/delete/request", body={"email": victim}) for _ in range(5)])
    time.sleep(3)
    sent = len(emails_to(victim)) - already
    finding("limits", 1 <= sent <= 5, f"15 requests from 15 addresses to email one person: {sent} emails sent (at"
            " most 5 a day)", "medium", str([r.status for r in bombs]))
    stack.psql("DELETE FROM rate_limits")
    before_mail = int(stack.srv("ls habit-tracker/mail | grep -c . || true", check=False).stdout.strip() or 0)
    # The day's budget (app/email_guard.py, HABITS_SIGNUP_EMAILS_PER_DAY 60 of HABITS_EMAILS_PER_DAY 100):
    # the counters live in rate_limits, which was just emptied.
    many = send([req("POST", "/api/auth/signup", body={"email": f"farm{i}-{RUN}@example.com",
                                                       "password": "a decent password 1"}) for i in range(70)])
    time.sleep(3)
    farmed = int(stack.srv("ls habit-tracker/mail | grep -c . || true", check=False).stdout.strip() or 0) - before_mail
    accepted = sum(r.status in (200, 202) for r in many)
    refused_words = {str(r.body) for r in many if r.status == 429}
    finding("limits", accepted <= 60 and farmed <= 60
            and any("can't send more sign-up emails today" in words for words in refused_words),
            "sign-ups from many addresses (each new) are capped across the whole server", "medium",
            f"{accepted} of 70 sign-ups from 70 addresses were accepted, {farmed} emails sent for them"
            " (the day's sign-up emails: 60)")
    already = len(emails_to(victim))
    reset = one("POST", "/api/auth/password/forgot", body={"email": victim})
    time.sleep(3)
    finding("limits", reset.status == 202 and len(emails_to(victim)) == already + 1,
            "with the sign-up emails used up, a person with an account still gets a reset email", "medium",
            f"{reset.status}, {len(emails_to(victim)) - already} email")
    # Statistics, exports and sync: the per-account ceilings.
    stack.psql("DELETE FROM rate_limits")
    heavy = send([req("GET", f"/api/stats/habits?today={(date.today() - timedelta(days=i)).isoformat()}", owner)
                  for i in range(320)], parallel=8)
    statuses = [r.status for r in heavy]
    finding("limits", statuses.count(429) > 0 or statuses.count(503) > 0,
            "320 statistics requests in a row from one account are capped (300 a minute, 20 s of computing)",
            "medium", f"{statuses.count(200)} answered, {statuses.count(429)} 429, {statuses.count(503)} 503")


def sign_in_both_with_header(account: dict, headers: dict) -> str | None:
    """Signs in claiming another address; returns the address the server recorded."""
    source = next_source()
    login = one("POST", "/api/auth/login", source=source, headers=headers,
                body={"email": account["email"], "password": account["password"], "platform": "other",
                      "device_name": "claims"})
    if login.status != 200:
        return None
    token = login.json["token"]
    sessions = one("GET", "/api/auth/sessions", {"android_token": token}, source=source)
    return next((s["ip"] for s in sessions.json if s["current"]), None)


_known: dict[str, str] = {}


def _known_source(account: dict) -> str:
    """The address the account first signed in from (one it knows)."""
    return _known.get(account["email"]) or stack.psql(
        f"SELECT ip FROM sessions WHERE user_id = (SELECT id FROM users WHERE email = '{account['email']}')"
        " ORDER BY created_at LIMIT 1")


def section_bodies(b: dict) -> None:
    stack.say("bodies: oversized and malformed (API4)")
    huge_habits = [{"id": str(uuid.uuid4()), "name": f"H{i}", "kind": "check", "start_date": TODAY,
                    "schedule": [{"start": TODAY, "weekdays": 127}], "updated_at": int(time.time() * 1000)}
                   for i in range(1_600)]
    nested = b"[" * 100_000 + b"]" * 100_000
    cases = {
        "a body over 1 MB": (req("POST", "/api/sync", b, raw=b'{"cursor":0,"changes":{"habits":[' + b"0," * 600_000
                                 + b"0]}}", headers={"Content-Type": "application/json"}), {413}),
        "1,600 habits in one sync (under 1 MB)": (req("POST", "/api/sync", b, body={"cursor": 0, "changes": {
            "habits": huge_habits[:1_600]}}), {413, 422}),
        "broken JSON": (req("POST", "/api/sync", b, raw=b'{"cursor": 0, "changes": {', headers={
            "Content-Type": "application/json"}), {400, 422}),
        "JSON nested 100,000 deep": (req("POST", "/api/sync", b, raw=nested, headers={
            "Content-Type": "application/json"}), {400, 413, 422}),
        "a number with 5,000 digits": (req("POST", "/api/sync", b, raw=b'{"cursor": ' + b"9" * 5000 + b"}",
                                           headers={"Content-Type": "application/json"}), {400, 422}),
        "1e400 and NaN": (req("POST", "/api/sync", b, raw=b'{"cursor": 1e400, "changes": {"x": NaN}}',
                              headers={"Content-Type": "application/json"}), {400, 422}),
        "bytes that aren't UTF-8": (req("PUT", f"/api/days/{TODAY}/note", b, raw=b'{"note": "\xff\xfe\xfa"}',
                                        headers={"Content-Type": "application/json"}), {400, 422}),
        "an unpaired surrogate (\\ud800)": (req("PUT", f"/api/days/{TODAY}/note", b, raw=b'{"note": "a\\ud800b"}',
                                                headers={"Content-Type": "application/json"}), {422}),
        "an empty body": (req("PUT", f"/api/days/{TODAY}/note", b, raw=b"",
                              headers={"Content-Type": "application/json"}), {400, 422}),
        "the wrong type": (req("PUT", f"/api/days/{TODAY}/note", b, raw=b"note=hello",
                               headers={"Content-Type": "application/x-www-form-urlencoded"}), {400, 415, 422}),
        "a 300-character display name": (req("PATCH", "/api/auth/me", b, body={"display_name": "x" * 300}), {422}),
        "a 50,000-character note": (req("PUT", f"/api/days/{TODAY}/note", b, body={"note": "x" * 50_000}), {422}),
        "an activity page of a million rows": (req("GET", "/api/auth/activity?offset=0&limit=1000000", b),
                                               {422}),
        "a score range of 20 years": (req("GET", f"/api/stats/scores?start=2006-01-01&end={TODAY}", b), {422}),
    }
    replies = dict(zip(cases, send([spec for spec, _ in cases.values()], label="bodies")))
    for what, reply in replies.items():
        allowed = cases[what][1]
        finding("bodies", reply.status in allowed, f"{what}: refused cleanly ({'/'.join(map(str, sorted(allowed)))})",
                "medium" if reply.status < 500 else "high", repr(reply)[:200])
    alive = one("GET", "/api/health")
    finding("bodies", alive.status == 200, "the API still answers afterwards", "high", str(alive.status))


LEAKY = [r"Traceback", r"File \"/", r"sqlalchemy", r"psycopg", r"\bSELECT\b.*\bFROM\b", r"\bINSERT INTO\b",
         r"/usr/local/lib/python", r"site-packages", r"nginx/\d", r"uvicorn", r"node_modules", r"\bat Object\.",
         r"pydantic", r"ValidationError\(", r"next\.js \d"]


def section_errors() -> None:
    stack.say("errors: no reply leaks internals (API8)")
    leaks = []
    for what, reply in seen_replies:
        if reply.status < 400:
            continue
        for pattern in LEAKY:
            if re.search(pattern, reply.body, re.IGNORECASE):
                leaks.append(f"{what[:70]} -> {reply.status}: /{pattern}/")
                break
    errors = sum(1 for _, r in seen_replies if r.status >= 400)
    finding("errors", not leaks, f"none of the {errors} error replies in this pass shows a stack, SQL, paths or"
            " versions", "medium", "; ".join(leaks[:8]))
    server_errors = [f"{what[:70]} -> {r.status}" for what, r in seen_replies if r.status >= 500 and r.status != 503]
    finding("errors", not server_errors, "no request in the whole pass got a server error (500)", "high",
            "; ".join(server_errors[:8]))
    # A server error's reply, when one happens: a sentence and a reference, nothing else.
    stack.compose("stop api-blue </dev/null")
    down = one("GET", "/api/health")
    stack.compose("start api-blue </dev/null")
    for _ in range(60):
        if stack.healthy():
            break
        time.sleep(1)
    finding("errors", down.status == 502 and down.json and set(down.json) <= {"detail", "request_id"},
            "with the API down, nginx answers a JSON 502 with a sentence", "low", repr(down))


SECRETS = {
    "password": "Plant3d-Passw0rd-launch",
    "wrong password": "Wr0ng-Plant3d-launch",
    "note": "Planted secret note text",
    "habit name": "Planted habit name",
    "display name": "Planted Display Name",
}


def section_logs() -> None:
    stack.say("logs: planted secrets never reach a log")
    email = f"planted.person.{RUN}@example.com"
    signup = one("POST", "/api/auth/signup", body={"email": email, "password": SECRETS["password"],
                                                   "display_name": SECRETS["display name"]})
    time.sleep(2)
    secret_link = link_secret(emails_to(email)[-1])
    one("POST", "/api/auth/verify", body={"token": secret_link})
    person = sign_in_both({"email": email, "password": SECRETS["password"]})
    habit = str(uuid.uuid4())
    one("POST", "/api/auth/login", body={"email": email, "password": SECRETS["wrong password"], "platform": "web"})
    send([req("POST", "/api/habits", person, body={"id": habit, "name": SECRETS["habit name"], "kind": "check",
                                                   "start_date": TODAY}),
          req("PUT", f"/api/days/{TODAY}/note", person, cookie=True, body={"note": SECRETS["note"]}),
          req("PUT", f"/api/entries/{habit}/{TODAY}", person, body={"value": 100, "note": SECRETS["note"]}),
          req("POST", "/api/auth/password", person, body={"current_password": SECRETS["wrong password"],
                                                          "new_password": SECRETS["password"] + "x"}),
          req("POST", "/api/auth/password/forgot", body={"email": email}),
          req("GET", f"/api/days/{TODAY}?token={person['android_token']}", person)])
    planted = {**SECRETS, "email address": email, "phone token": person["android_token"],
               "browser cookie": person["web_token"], "emailed link": secret_link}
    time.sleep(3)
    read = {name: stack.compose(f"logs --no-log-prefix {name} 2>&1", check=False)
            for name in ("api-blue", "web-blue", "watchdog", "backup", "postgres")}
    read["nginx"] = stack.as_root("docker logs nginx 2>&1", check=False)
    # A renamed service would otherwise give an error text that holds no secret.
    unread = [name for name, result in read.items() if result.returncode != 0]
    assert not unread, f"no log for {unread}: {read[unread[0]].stdout.strip()[:200]}"
    logs = {name: result.stdout for name, result in read.items()}
    for what, secret in planted.items():
        found = [name for name, text in logs.items() if secret in text]
        if what == "phone token":
            # Sent on purpose in a URL above: nginx's access log records URLs.
            found = [name for name in found if name != "nginx"]
        finding("logs", not found, f"the {what} appears in no log", "high", ", ".join(found))
    lines = logs["api-blue"].splitlines()
    finding("logs", lines and all(line.startswith("{") for line in lines if line.strip()),
            "the api's log is JSON lines", "low", f"{len(lines)} lines")
    assert signup.status in (200, 202), signup
    access = [line for line in logs["nginx"].splitlines() if "GET /api/days/" in line and "token=" in line]
    finding("logs", not access, "nginx's access log keeps query strings, so a token put in a URL would be logged"
            " (the apps never do)", "info", "a token sent in a URL by hand shows in nginx's access log: "
            f"{len(access)} line(s); neither app puts secrets in URLs")


def section_review(owner: dict, big: dict) -> None:
    stack.say("review: every finding 'Backend review.md' marked 'tested', again")
    stack.psql("DELETE FROM rate_limits")  # the limits section used up these accounts' budgets
    # Item 1: a heavy statistics request made another account's request wait 4.1 s.
    together = send([req("GET", f"/api/stats/habits?today={TODAY}", big),
                     req("GET", f"/api/stats/scores?start={(date.today() - timedelta(days=729)).isoformat()}&end={TODAY}", big),
                     req("GET", "/api/auth/me", owner)], parallel=3, together=True, label="review")
    finding("review", together[2].status == 200 and together[2].seconds < 0.5,
            "item 1: another account's /auth/me during a heavy account's statistics", "high",
            f"/auth/me {together[2].seconds} s (was 4.1 s); statistics {together[0].seconds} s and"
            f" {together[1].seconds} s for {len(owned(big)['habits'])} habits (were 4.5 s and 2.9 s for 1,500)")
    # Item 3: 1,500 habits in one upload were accepted (284 KB).
    many = [{"id": str(uuid.uuid4()), "name": f"Bulk {i}", "kind": "check", "start_date": TODAY,
             "schedule": [{"start": TODAY, "weekdays": 127}], "updated_at": int(time.time() * 1000)} for i in range(1500)]
    upload = one("POST", "/api/sync", owner, body={"cursor": 0, "changes": {"habits": many}})
    finding("review", upload.status in (413, 422), "item 3: one sync upload of 1,500 habits", "medium",
            f"{upload.status} in {upload.seconds} s (was accepted, 2.3 s of database time)")
    # Item 4: five inputs crashed with a 500; an entry dated 2030 went through sync.
    crashes = send([req("GET", f"/api/stats/scores?start={TODAY}&end=9999-12-31", owner),
                    req("GET", "/api/stats/habits?today=9999-12-31", owner),
                    req("GET", "/api/stats/habits?today=0001-01-05", owner),
                    req("PATCH", f"/api/habits/{owned(owner)['habits'][0]['id']}", owner, body={"position": 10 ** 30}),
                    req("POST", "/api/sync", owner, body={"cursor": 0, "changes": {"habits": [
                        {**many[0], "id": str(uuid.uuid4()), "updated_at": -10 ** 30}]}})])
    finding("review", all(r.status in (422, 200) and r.status != 500 for r in crashes),
            "item 4: the five inputs that crashed", "high", str([r.status for r in crashes]))
    future = one("POST", "/api/sync", owner, body={"cursor": 0, "changes": {"entries": [
        {"habit_id": owned(owner)["habits"][0]["id"], "day": "2030-01-01", "value": 100,
         "updated_at": int(time.time() * 1000)}]}})
    finding("review", future.status == 200 and len((future.json or {}).get("rejected", [])) == 1,
            "item 4: an entry dated 2030 sent through sync is refused, like on the web", "high",
            str((future.json or {}).get("rejected")))
    # Item 5: a sync row without its optional fields reset them.
    hid = str(uuid.uuid4())
    one("POST", "/api/habits", owner, body={"id": hid, "name": "Full", "kind": "check", "start_date": TODAY,
                                            "description": "keep me", "weight": 3, "color": "red",
                                            "reminder_time": "07:30"})
    one("POST", "/api/sync", owner, body={"cursor": 0, "changes": {"habits": [
        {"id": hid, "name": "Renamed", "updated_at": int(time.time() * 1000) + 1000}]}})
    kept = next(h for h in owned(owner)["habits"] if h["id"] == hid)
    finding("review", (kept["description"], kept["weight"], kept["color"], kept["reminder_time"])
            == ("keep me", 3, "red", "07:30") and kept["name"] == "Renamed",
            "item 5: a sync row leaving out optional fields keeps them", "high", json.dumps(kept)[:200])
    # Item 6: deleted text stayed in the database.
    one("PUT", f"/api/entries/{hid}/{TODAY}", owner, body={"value": 100, "note": "deleted note text"})
    one("DELETE", f"/api/entries/{hid}/{TODAY}", owner)
    one("DELETE", f"/api/habits/{hid}", owner)
    left = stack.psql(f"SELECT count(*) FROM habits WHERE id = '{hid}' AND (name <> '' OR description <> '')")
    note = stack.psql("SELECT count(*) FROM entries WHERE note = 'deleted note text'")
    finding("review", left == "0" and note == "0", "item 6: deleting blanks the text at once", "high",
            f"habit text left: {left}, note left: {note}")
    # Item 7: the "backup done" line never reached the logs.
    backup_log = stack.compose("logs --no-log-prefix backup 2>&1", check=False).stdout
    finding("review", "OK: last good backup at" in backup_log, "item 7: backups log when they are good", "medium",
            next((line for line in backup_log.splitlines() if "OK: last good backup" in line), "no OK line yet"))
    # Smaller things: a note starting with = went into the CSV unchanged.
    one("PUT", f"/api/entries/{owned(owner)['habits'][0]['id']}/{TODAY}", owner,
        body={"value": 100, "note": "=HYPERLINK(\"http://evil.example\")"})
    csv = one("GET", "/api/export/entries.csv", owner)
    finding("review", '=HYPERLINK' not in csv.body.replace("'=HYPERLINK", ""),
            "smaller things: a note starting with = is neutralised in the CSV", "medium",
            next((line for line in csv.body.splitlines() if "HYPERLINK" in line), "")[:120])
    # Smaller things: another account's habit id answered "already exists".
    other = owned(big)["habits"][0]["id"]
    taken, unknown = send([req("POST", "/api/habits", owner, body={"id": other, "name": "x", "kind": "check",
                                                                   "start_date": TODAY}),
                           req("PATCH", f"/api/habits/{uuid.uuid4()}", owner, body={"name": "x"})])
    def no_id(reply: Reply) -> dict:
        return {k: v for k, v in (reply.json or {}).items() if k != "request_id"}

    finding("review", taken.status == unknown.status == 404 and no_id(taken) == no_id(unknown),
            "smaller things: another account's habit id gets the same reply as an unknown one", "low",
            f"{taken.status} {taken.body[:60]} / {unknown.status} {unknown.body[:60]}")
    # Two identical creates at once (was a 500 on PostgreSQL before the fix).
    same = str(uuid.uuid4())
    pair = send([req("POST", "/api/habits", owner, body={"id": same, "name": "twice", "kind": "check",
                                                         "start_date": TODAY}) for _ in range(2)],
                parallel=2, together=True)
    finding("review", sorted(r.status for r in pair) in ([201, 409], [200, 409]) or all(r.status < 500 for r in pair),
            "smaller things: two identical creates at the same moment: no server error", "high",
            str([r.status for r in pair]))
    # "Already good" (tested): 40 simultaneous wrong sign-ins peaked at 169 MB, the health check stayed instant.
    stack.psql("DELETE FROM rate_limits")
    burst = send([req("POST", "/api/auth/login", body={"email": "user5@example.com", "password": "wrong password",
                                                       "platform": "android"}, source=stack.CLIENT_IPS[-1])
                  for _ in range(40)] + [req("GET", "/api/health")], parallel=41, together=True)
    memory = stack.as_root("docker stats --no-stream --format '{{.MemUsage}}' habit-tracker-api-blue-1").stdout.strip()
    finding("review", burst[-1].status == 200 and all(r.status in (401, 429) for r in burst[:-1]),
            "already good: 40 simultaneous wrong sign-ins (the API's memory now: " + memory + ")", "medium",
            f"health in {burst[-1].seconds} s; {sorted({r.status for r in burst[:-1]})}")


# ---------------------------------------------------------------- main


def main() -> int:
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--skip-build", action="store_true", help="reuse the images of an earlier run")
    parser.add_argument("--keep", action="store_true", help="leave the stack running afterwards")
    parser.add_argument("--no-start", action="store_true", help="use the stack left running by --keep")
    parser.add_argument("--only", help="run only these sections (comma-separated)")
    options = parser.parse_args()
    started = time.time()
    only = set(options.only.split(",")) if options.only else None
    try:
        if not options.no_start:
            stack.up(options.skip_build, accounts=60)
        people = json.loads((stack.SCRATCH / "accounts.json").read_text(encoding="utf-8"))
        owner, big = ({**people[n], "password": stack.PASSWORD} for n in (3, 4))
        # A and B of their own, with different passwords (the seeded ones share one).
        a = new_account(f"attack-a-{RUN}@example.com", "alpha account pass 1")
        b = new_account(f"attack-b-{RUN}@example.com", "bravo account pass 1")
        plan = [("headers", section_headers, ()), ("isolation", section_isolation, (a, b)),
                ("properties", section_properties, (a, b)), ("injection", section_injection, (b,)),
                ("csrf", section_csrf, (b,)), ("sessions", section_sessions, ()),
                ("limits", section_limits, (owner,)), ("bodies", section_bodies, (b,)),
                ("review", section_review, (owner, big)), ("logs", section_logs, ()),
                ("errors", section_errors, ())]
        for name, function, arguments in plan:
            if only is None or name in only:
                try:
                    function(*arguments)
                except Exception as error:  # the other sections still run; the run fails at the end
                    finding(name, False, f"the section stopped early: {type(error).__name__}: {error}"[:300], "stopped")
    finally:
        if not options.keep:
            stack.down()
    report = stack.SCRATCH / "attack-report.json"
    report.write_text(json.dumps(results, indent=2), encoding="utf-8")
    found = [r for r in results if not r["ok"]]
    stack.say(f"{len(results) - len(found)} of {len(results)} checks as they should be, in"
              f" {(time.time() - started) / 60:.1f} min; everything in {report}")
    for severity in SEVERITIES:
        for r in (r for r in found if r["severity"] == severity):
            print(f"  {severity.upper():7} [{r['section']}] {r['what']}" + (f"\n          {r['detail']}" if r["detail"] else ""))
    serious = sum(r["severity"] in SERIOUS for r in found)
    stopped = [r["section"] for r in found if r["severity"] == "stopped"]
    if serious:
        print(f"\nFAILED: {serious} finding(s) of high or medium severity")
    if stopped:
        print(f"\nFAILED: stopped early, so not everything was checked: {', '.join(stopped)}")
    return 1 if serious or stopped else 0


if __name__ == "__main__":
    sys.exit(main())
