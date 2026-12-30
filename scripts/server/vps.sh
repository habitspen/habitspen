#!/usr/bin/env bash
# One script to look after an Ubuntu server: Habits Pen's, or one with any
# other websites in Docker or PM2. It finds out by itself which one it is on
# (Habits Pen's has ~/habit-tracker). Not part of a deploy.
#
# Look (changes nothing):
#   ./vps audit [--hours N]  Updates, disk, open ports, SSH and fail2ban,
#                            websites, apps, attacks and errors (last N hours,
#                            default 24), signs of a break-in, what changed
#                            since the baseline. Ends with a summary.
#   ./vps logs [HOURS]       Only the attacks and errors part.
#   ./vps keys               Who can log in, with which key, last used when.
# Look after:
#   ./vps update [--yes]     Ubuntu's updates, certificates, nginx, old Docker
#                            images, PM2. Asks before anything that restarts a
#                            site or deletes images; --yes says yes.
#   ./vps baseline           Records what "normal" looks like, in
#                            ~/.vps-baseline. Run it after changes of your own.
# Secure:
#   ./vps secure             Repairs SSH, firewall, fail2ban, automatic updates
#                            and kernel settings, and tries out a real ban.
#   ./vps remove-key NAME    Removes one of your old keys (name or SHA256:...).
#   ./vps retire-runner      Stops a GitHub runner for good.
#
# "secure" can't lock you out: the SSH port in use is found and allowed first,
# passwords go only while you are logged in with a key, and a key goes only
# while you are logged in with another one.
#
# Copy it to a server:  scp scripts/server/vps.sh <server>:vps
# Run it as yourself, not with sudo: it asks for your sudo password once.
# It holds no address and no secret, and never prints one.
# Exit code (audit, logs): 0 all good, 1 warnings, 2 problems.
# Rehearsal: scripts/test_vps.py.

# -u: an unset variable is an error (catches typos). pipefail: a pipeline fails
# if any part fails. No -e: one failing check must not stop the whole report.
set -uo pipefail
export LC_ALL=C.UTF-8

APP_DIR="${HABITS_DIR:-$HOME/habit-tracker}"
BASE_DIR="$HOME/.vps-baseline"
# Used only on Habits Pen's server.
APP_HOST="web.habitspen.com"
HABITS_DOMAINS=(habitspen.com www.habitspen.com web.habitspen.com)
IMAGES="ghcr.io/habitspen/habitspen"     # + -api, -web, -postgres
API_SVC=api-blue                         # the live slot's services (set by need_user)
WEB_SVC=web-blue
UPSTREAMS=/etc/nginx/conf.d/habits-upstreams.conf
DEPLOY_LIB=/usr/local/lib/habits-deploy
LOG_HOURS=24
ASSUME_YES=no
SSH_PORT=22
PASSWORD_AUTH=""
STATUS=0
TMP_DIR=""
trap '[ -n "$TMP_DIR" ] && rm -rf "$TMP_DIR"' EXIT

# ------------------------------------------------------------------ output
if [ -t 1 ] && [ -z "${NO_COLOR:-}" ]; then
    GREEN=$'\033[0;32m' YELLOW=$'\033[1;33m' RED=$'\033[0;31m' CYAN=$'\033[0;36m'
    DIM=$'\033[2m' BOLD=$'\033[1m' NC=$'\033[0m'
else
    GREEN='' YELLOW='' RED='' CYAN='' DIM='' BOLD='' NC=''
fi
PROBLEMS=()
WARNINGS=()

header()  { printf '\n%s================================================================%s\n%s%s%s\n%s================================================================%s\n' "$CYAN" "$NC" "$CYAN$BOLD" "$1" "$NC" "$CYAN" "$NC"; }
explain() { printf '%s  [Why] %s%s\n' "$DIM" "$1" "$NC"; }
ok()      { printf '%s  [✓] %s%s\n' "$GREEN" "$1" "$NC"; }
info()    { printf '  [·] %s\n' "$1"; }
warn()    { printf '%s  [!] %s%s\n' "$YELLOW" "$1" "$NC"; WARNINGS+=("$1"); }
fail()    { printf '%s  [✗] %s%s\n' "$RED" "$1" "$NC"; PROBLEMS+=("$1"); }
fix()     { printf '%s      Fix: %s%s\n' "$DIM" "$1" "$NC"; }
indent()  { sed 's/^/      /'; }
have()    { command -v "$1" >/dev/null 2>&1; }
habits()  { [ -d "$APP_DIR" ]; } # is this Habits Pen's server?
# sshd's settings as they apply. It wants a folder that Ubuntu makes only when
# the first login after a restart comes in.
sshd_settings() { sudo sh -c 'mkdir -p /run/sshd && sshd -T' 2>/dev/null; }
# How to restart: Habits Pen's own command waits for a running deploy.
reboot_command() { if have habits-reboot || [ -e /usr/local/sbin/habits-reboot ]; then echo "sudo habits-reboot"; else echo "sudo reboot"; fi; }
# The system journal, without journalctl's "-- No entries --" line.
jctl()    { sudo journalctl -q --no-pager "$@" 2>/dev/null | grep -v '^-- No entries --$'; }
# Several lines as one short line, for messages that also go into the summary.
oneline() { paste -sd' ' - | cut -c1-"${1:-220}"; }

# Prints the "LEVEL<TAB>text" lines the Python helper writes, so its findings
# count in the summary like the shell's own.
emit() {
    local level text
    while IFS=$'\t' read -r level text; do
        case "$level" in
            OK) ok "$text" ;;
            WARN) warn "$text" ;;
            FAIL) fail "$text" ;;
            FIX) fix "$text" ;;
            LINE) printf '      %s\n' "$text" ;;
            INFO) info "$text" ;;
            *) [ -n "$level$text" ] && info "$level${text:+ $text}" ;;
        esac
    done
}

confirm() {
    [ "$ASSUME_YES" = yes ] && return 0
    [ -t 0 ] || return 1
    local answer
    read -r -p "  $1 [y/N] " answer
    [[ "$answer" =~ ^[Yy]([Ee][Ss])?$ ]]
}

# One value from ~/habit-tracker/.env, without sourcing it (nothing is printed).
env_value() {
    [ -r "$APP_DIR/.env" ] || return 0
    grep -E "^$1=" "$APP_DIR/.env" | tail -n 1 | cut -d= -f2- | tr -d '\r'
}

days_until() {
    local t
    t=$(date -d "$1" +%s 2>/dev/null) || return 0
    echo $(((t - $(date +%s)) / 86400))
}

# The container of one compose service of the app, running or not.
cid() {
    docker ps -aq --filter "label=com.docker.compose.project=habit-tracker" \
        --filter "label=com.docker.compose.service=$1" 2>/dev/null | head -n 1
}

# The live blue/green slot (deploy/README.md, "How it works"): COMPOSE_PROFILES in .env.
live_slot() {
    case "$(env_value COMPOSE_PROFILES)" in green) echo green ;; *) echo blue ;; esac
}
other_slot() { if [ "$1" = green ]; then echo blue; else echo green; fi; }
# The live slot's API port on 127.0.0.1.
live_api_port() {
    local p
    if [ "$(live_slot)" = green ]; then
        p=$(env_value API_GREEN_PORT)
        echo "${p:-18001}"
    else
        p=$(env_value API_PORT)
        echo "${p:-18000}"
    fi
}
# The slot nginx sends visitors to, from its upstream file (empty if none).
nginx_slot() {
    [ -r "$UPSTREAMS" ] || return 0
    if grep -q '127\.0\.0\.1:18001;' "$UPSTREAMS"; then
        echo green
    elif grep -q '127\.0\.0\.1:18000;' "$UPSTREAMS"; then
        echo blue
    fi
}
# The api and web services to check: the live slot's, or the single api/web of
# a server from before blue/green deploys.
resolve_services() {
    local s
    s=$(live_slot)
    API_SVC="api-$s"
    WEB_SVC="web-$s"
    if [ -z "$(cid "$API_SVC")" ] && [ -n "$(cid api)" ]; then
        API_SVC=api
        WEB_SVC=web
    fi
}

need_user() {
    if [ "$(id -u)" -eq 0 ]; then
        echo "Run this as yourself, not as root or with sudo: it asks for sudo by itself."
        exit 2
    fi
    have python3 || { echo "python3 is missing (sudo apt install python3)."; exit 2; }
    sudo -v || { echo "This needs sudo (your password)."; exit 2; }
    local p
    p=$(sshd_settings | awk '$1 == "port" {print $2; exit}')
    [ -n "$p" ] || p=$(sudo grep -hsE '^[[:space:]]*Port[[:space:]]+[0-9]+' /etc/ssh/sshd_config /etc/ssh/sshd_config.d/*.conf | awk '{print $2; exit}')
    SSH_PORT=${p:-22}
    if habits; then resolve_services; fi
    SECONDS=0 # count the work, not the typing of the password
}

# ------------------------------------------------------------------ python helper
# Log parsing that would be painful in awk. Mode in argv[1]; prints
# "LEVEL<TAB>text" lines for emit().
IFS= read -r -d '' PY <<'PYEOF' || true
import collections, datetime as dt, json, os, re, sys

C = collections.Counter
mode, args = sys.argv[1], sys.argv[2:]


def out(level, text):
    print(f"{level}\t{text}")


def top(counter, n=5):
    return ", ".join(f"{k} ({v})" for k, v in counter.most_common(n))


UUID = re.compile(r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", re.I)


def norm(path):
    path = UUID.sub("{id}", path.split("?", 1)[0])
    return re.sub(r"/\d{3,}(?=/|$)", "/{n}", path)[:70]


def lines():
    for raw in sys.stdin.buffer:
        yield raw.decode("utf-8", "replace").rstrip("\r\n")


def hours():
    try:
        return float(args[0])
    except (IndexError, ValueError):
        return 24.0


def parse_iso(text):
    text = re.sub(r"([+-]\d\d)(\d\d)$", r"\1:\2", text)
    try:
        t = dt.datetime.fromisoformat(text)
    except ValueError:
        return None
    return t if t.tzinfo else t.replace(tzinfo=dt.timezone.utc)


if mode == "nginx":
    cut = dt.datetime.now(dt.timezone.utc) - dt.timedelta(hours=hours())
    own = set(args[1].split()) if len(args) > 1 else set()
    habits = len(args) > 2 and args[2] == "yes"
    rx = re.compile(r'^(\S+) \S+ \S+ \[([^\]]+)\] "([^"]*)" (\d{3}) \S+ "[^"]*" "([^"]*)"')
    probe = re.compile(
        r"\.env\b|\.git/|\.aws/|\.ssh/|id_rsa|wp-(admin|login|content|includes)|xmlrpc|phpmyadmin"
        r"|\.php\b|cgi-bin|/etc/passwd|\.\./|%2e%2e|actuator|server-status|boaform|HNAP1|phpunit"
        r"|/solr/|autodiscover|\$\{jndi|<script|union(\s|%20|\+)+select|\.DS_Store|\.sql\b|\.bak\b",
        re.I,
    )
    secret = re.compile(r"/\.env\b|/\.git/(config|HEAD)|/\.aws/credentials|id_rsa|/etc/passwd|\.sql\b", re.I)
    scanner = re.compile(
        r"sqlmap|nikto|nuclei|masscan|zgrab|nmap|wpscan|dirbuster|gobuster|feroxbuster|ffuf|httpx"
        r"|censys|shodan|expanse|l9explore|python-requests|aiohttp|go-http-client|curl/|wget/"
        r"|libwww|scrapy|zmeu|internet-measurement",
        re.I,
    )
    total = bad = 0
    status, ips, limited, s5, logins, signups, probe_ips, probe_paths, scanners = (C() for _ in range(9))
    hits = []
    for line in lines():
        m = rx.match(line)
        if not m:
            continue
        ip, ts, req, st, ua = m.groups()
        if ip in own:
            continue
        try:
            t = dt.datetime.strptime(ts, "%d/%b/%Y:%H:%M:%S %z")
        except ValueError:
            continue
        if t < cut:
            continue
        total += 1
        st = int(st)
        status[st // 100] += 1
        ips[ip] += 1
        parts = req.split()
        method, path = (parts[0], parts[1]) if len(parts) >= 2 else ("?", req)
        p = norm(path)
        if st == 429:
            limited[ip] += 1
        if st >= 500:
            s5[f"{method} {p} {st}"] += 1
        if method == "POST" and p == "/api/auth/login" and st == 401:
            logins[ip] += 1
        if method == "POST" and p == "/api/auth/signup":
            signups[ip] += 1
        if st == 400 or method not in ("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"):
            bad += 1
        if probe.search(path):
            probe_ips[ip] += 1
            probe_paths[p[:50]] += 1
            if st in (200, 206) and secret.search(path):
                hits.append(f"{ip} {method} {path[:80]} answered {st}")
        if scanner.search(ua):
            scanners[ua[:40]] += 1
    h = f"{hours():g}"
    if not total:
        out("INFO", f"No requests from outside in nginx's log in the last {h} h.")
        sys.exit()
    out("INFO", f"{total} requests from {len(ips)} addresses: 2xx {status[2]}, 3xx {status[3]}, 4xx {status[4]}, 5xx {status[5]}.")
    out("INFO", f"Busiest addresses: {top(ips)}")
    ip, n = ips.most_common(1)[0]
    if n > 2000 and n > total * 0.4:
        out("WARN", f"{ip} sent {n} of the {total} requests ({n * 100 // total}%): a script or scraper? sudo grep '^{ip} ' /var/log/nginx/access.log | tail")
    fails = sum(logins.values())
    if not habits:
        pass  # other sites have sign-in addresses of their own
    elif fails >= 50:
        out("WARN", f"{fails} failed sign-ins (wrong password) from {len(logins)} address(es): someone may be guessing passwords. Most: {top(logins, 3)}")
    elif fails:
        out("INFO", f"{fails} failed sign-in(s) (wrong password): {top(logins, 3)}")
    else:
        out("OK", "No failed sign-ins.")
    if signups and habits:
        n = sum(signups.values())
        out("INFO", f"{n} sign-up request(s) from {len(signups)} address(es)" + (f"; most: {top(signups, 3)}" if n > 5 else "."))
    lim = sum(limited.values())
    if lim:
        out("WARN" if lim >= 300 else "INFO", f"{lim} request(s) refused by the rate limits (429) from {len(limited)} address(es): {top(limited, 3)}")
    errs = sum(s5.values())
    if errs:
        note = " (a few 502s during a deploy are normal)" if all(k.endswith(" 502") for k in s5) else ""
        out("WARN" if errs >= 10 else "INFO", f"{errs} server error(s) (5xx){note}: {top(s5, 4)}")
    else:
        out("OK", "No server errors (5xx) in nginx's log.")
    if probe_ips:
        out("INFO", f"{sum(probe_ips.values())} probe(s) for files and exploits from {len(probe_ips)} address(es), the internet's usual background noise. Most tried: {top(probe_paths, 4)}")
    for hit in hits[:5]:
        out("WARN", f"A probe for a secret file got a success reply: {hit}. Check what that address returns.")
    if scanners:
        out("INFO", f"{sum(scanners.values())} request(s) from scanners and scripts: {top(scanners, 3)}")
    if bad:
        out("INFO", f"{bad} malformed request(s) (scanners talking nonsense to the server).")

elif mode == "nginx-error":
    cut = dt.datetime.now() - dt.timedelta(hours=hours())
    rx = re.compile(r"^(\d{4}/\d\d/\d\d \d\d:\d\d:\d\d) \[(\w+)\] (.*)")
    kinds, serious = C(), C()
    for line in lines():
        m = rx.match(line)
        if not m:
            continue
        try:
            t = dt.datetime.strptime(m.group(1), "%Y/%m/%d %H:%M:%S")
        except ValueError:
            continue
        if t < cut:
            continue
        level, msg = m.group(2), m.group(3)
        if "SSL_do_handshake" in msg or "SSL_read" in msg or ("SSL" in msg and "handshake" in msg):
            kinds["broken TLS handshakes (scanners)"] += 1
            continue
        if "limiting requests" in msg:
            kinds["rate-limited"] += 1
        elif "limiting connections" in msg:
            kinds["too many connections"] += 1
        elif "upstream timed out" in msg:
            kinds["app too slow (timeout)"] += 1
        elif "connect() failed" in msg or "no live upstreams" in msg:
            kinds["app not answering"] += 1
        elif "too large body" in msg:
            kinds["upload too large"] += 1
        if level in ("crit", "alert", "emerg"):
            serious[re.sub(r"\d+", "N", re.sub(r"client: \S+", "client: ...", msg))[:110]] += 1
    if kinds:
        out("INFO", "nginx error log: " + ", ".join(f"{k} {v}" for k, v in kinds.most_common()))
    down = kinds["app not answering"] + kinds["app too slow (timeout)"]
    if down >= 20:
        out("WARN", f"nginx couldn't get an answer from the app {down} times (a deploy causes a few).")
    for msg, n in serious.most_common(3):
        out("WARN", f"nginx, {n}x: {msg}")

elif mode == "applog":
    name = args[0] if args else "api"
    label = "API" if name == "api" else name.capitalize()
    reqs = slow_n = busy = 0
    s5, slow, errs = C(), C(), C()
    last = []
    for line in lines():
        i = line.find("{")
        if i < 0:
            continue
        try:
            d = json.loads(line[i:])
        except ValueError:
            continue
        if not isinstance(d, dict):
            continue
        level = str(d.get("level", "")).lower()
        if d.get("message") == "request":
            reqs += 1
            try:
                st, ms = int(d.get("status") or 0), float(d.get("ms") or 0)
            except (TypeError, ValueError):
                st, ms = 0, 0.0
            where = f'{d.get("method", "?")} {norm(str(d.get("path", "")))}'
            if st == 503:
                busy += 1
            elif st >= 500:
                s5[f"{where} {st}"] += 1
            if ms >= 2000:
                slow_n += 1
                slow[where] += 1
        elif level in ("error", "critical"):
            msg = str(d.get("message", ""))[:100]
            errs[msg] += 1
            last.append((str(d.get("time", ""))[:16].replace("T", " "), str(d.get("request_id") or "")[:8], msg))
    if name == "api":
        out("INFO", f"API: {reqs} requests in its log.")
    if errs:
        out("WARN", f"{label}: {sum(errs.values())} error line(s): {top(errs, 3)}")
        for t, ref, msg in last[-3:]:
            out("LINE", f"{t} UTC  ref {ref or '-'}  {msg}")
        out("FIX", f"cd ~/habit-tracker && docker compose logs --no-log-prefix {name} | grep <ref>   (and Sentry)")
    else:
        out("OK", f"{label}: no errors in its log.")
    if s5:
        out("WARN", f"API server errors (500s): {sum(s5.values())}: {top(s5, 3)}")
    if busy:
        out("WARN" if busy >= 20 else "INFO", f"API 'server busy' replies (503): {busy}. Statistics and exports queue up; many of them means the server is too small for the load.")
    if slow_n:
        out("WARN" if slow_n >= 20 else "INFO", f"Slow API requests (2 s or more): {slow_n}: {top(slow, 3)}")

elif mode == "weblog":
    rx = re.compile(r"⨯|\bError\b|TypeError|ReferenceError|ECONNREFUSED|Unhandled|FATAL", re.I)
    label, look = args[0], args[1]
    errs = C()
    for line in lines():
        # "uvicorn.error" is only the name of a log, also for good news.
        if rx.search(line.replace("uvicorn.error", "")):
            errs[re.sub(r"\d+", "N", line.strip())[:100]] += 1
    if errs:
        out("WARN", f"{label}: {sum(errs.values())} error line(s): {top(errs, 2)}")
        out("FIX", look)
    else:
        out("OK", f"{label}: no errors in its log.")

elif mode == "pm2":
    # Only names and numbers: the list also holds every app's secrets.
    text = sys.stdin.read()
    try:
        apps = json.loads(text[text.index("["):])
    except ValueError:
        out("WARN", "PM2 runs, but its list couldn't be read (pm2 status).")
        sys.exit()
    for a in apps:
        env = a.get("pm2_env") or {}
        name, state = a.get("name", "?"), env.get("status", "?")
        n, mem = env.get("restart_time") or 0, (a.get("monit") or {}).get("memory") or 0
        if state == "online":
            out("OK", f"PM2 app {name}: online, {mem // 1048576} MB, {n} restart(s) so far.")
        else:
            out("FAIL", f"PM2 app {name} is {state}.")
            out("FIX", f"pm2 logs {name} --lines 50")
        if env.get("unstable_restarts"):
            out("WARN", f"PM2 app {name} keeps crashing right after its start.")
    if not apps:
        out("INFO", "PM2 runs, but has no apps.")

elif mode == "postgres":
    rx = re.compile(r"\b(WARNING|ERROR|FATAL|PANIC):\s+(.*)")
    quiet = re.compile(
        r"the database system is (starting up|shutting down|in recovery mode|not yet accepting connections)"
        r"|terminating connection due to administrator command|canceling statement due to user request"
    )
    sev, msgs = C(), C()
    text, archive_failed = [], 0
    for line in lines():
        if "archive command failed" in line:
            archive_failed += 1
        m = rx.search(line)
        if not m:
            continue
        level, msg = m.groups()
        if quiet.search(msg):
            continue
        sev[level] += 1
        msgs[f"{level}: " + re.sub(r"\d+", "N", re.sub(r'"[^"]*"', '"..."', msg))[:90]] += 1
        text.append(msg)
    joined = "\n".join(text)
    if archive_failed:
        out("WARN", f"PostgreSQL couldn't send changes (WAL) to Backblaze {archive_failed} time(s). Check: bash ~/habit-tracker/backups.sh status")
    if not sev:
        out("OK", "PostgreSQL: no errors in its log.")
        sys.exit()
    out("INFO", "PostgreSQL: " + ", ".join(f"{k} {v}" for k, v in sev.items()) + f". Most common: {top(msgs, 3)}")
    if "password authentication failed" in joined:
        out("WARN", "PostgreSQL: wrong passwords were tried. Only the app's own containers can reach it, so this is a misconfiguration or something inside the stack.")
    if re.search(r"No space left|could not (write|extend|fsync)", joined):
        out("FAIL", "PostgreSQL couldn't write to disk.")
    if sev["PANIC"]:
        out("FAIL", "PostgreSQL crashed (PANIC).")
    if re.search(r"too many clients|remaining connection slots", joined):
        out("WARN", "PostgreSQL ran out of connections.")
    if "deadlock detected" in joined:
        out("WARN", "PostgreSQL found a deadlock: a bug in how the app takes locks.")
    n = joined.count("statement timeout")
    if n:
        out("INFO", f"PostgreSQL: {n} query(ies) cancelled after 10 s (slow statistics or exports?).")

elif mode == "ssh":
    window = hours()
    fpmap = {}
    for row in os.environ.get("VPS_FPMAP", "").splitlines():
        if "\t" in row:
            fp, label = row.split("\t", 1)
            fpmap[fp] = label
    now = dt.datetime.now(dt.timezone.utc)
    accepted = re.compile(r"Accepted (\S+) for (\S+) from (\S+) port \d+(?: ssh2)?(?:: \S+ (SHA256:\S+))?")
    failed = [re.compile(p) for p in (
        r"Invalid user (?P<u>\S*) from (?P<ip>\S+) port (?P<port>\d+)",
        r"Failed \S+ for (?:invalid user )?(?P<u>\S+) from (?P<ip>\S+) port (?P<port>\d+)",
        r"(?:Connection closed|Disconnected) (?:by|from) (?:authenticating|invalid) user (?P<u>\S*) (?P<ip>\S+) port (?P<port>\d+)",
        r"maximum authentication attempts exceeded for (?:invalid user )?(?P<u>\S+) from (?P<ip>\S+) port (?P<port>\d+)",
    )]
    logins, seen, fail_ips, fail_users = {}, set(), C(), C()
    for line in lines():
        t = parse_iso(line.split(" ", 1)[0])
        m = accepted.search(line)
        if m:
            method, user, ip, fp = m.groups()
            entry = logins.setdefault((user, ip, method, fp or ""), [0, t, t])
            entry[0] += 1
            if t:
                entry[1] = min(entry[1] or t, t)
                entry[2] = max(entry[2] or t, t)
            continue
        if t and (now - t).total_seconds() > window * 3600:
            continue
        for r in failed:
            m = r.search(line)
            if m:
                key = (m["ip"], m["port"])
                if key not in seen:
                    seen.add(key)
                    fail_ips[m["ip"]] += 1
                    fail_users[m["u"] or "(empty)"] += 1
                break

    def when(t):
        return t.strftime("%d %b %H:%M") if t else "?"

    rows = sorted(logins.items(), key=lambda kv: kv[1][2] or now, reverse=True)
    if rows:
        out("INFO", f"SSH logins in the last 7 days ({sum(v[0] for v in logins.values())}), newest first:")
        for (user, ip, method, fp), (n, first, last) in rows[:12]:
            label = fpmap.get(fp, f"unknown key {fp[:24]}") if method == "publickey" else method
            out("LINE", f"{when(last)}  {user} from {ip}  key: {label}  ({n}x since {when(first)})")
        if len(rows) > 12:
            out("LINE", f"... and {len(rows) - 12} more")
    else:
        out("INFO", "No SSH logins in the journal for the last 7 days.")
    for (user, ip, method, fp), (n, first, last) in rows:
        if method in ("password", "keyboard-interactive"):
            if os.environ.get("VPS_PWAUTH") == "no":
                out("WARN", f"{user} logged in with a {method} from {ip} ({when(last)}), back when SSH still accepted passwords (it doesn't now). If that wasn't you, treat it as a break-in.")
            else:
                out("FAIL", f"{user} logged in with a {method} from {ip} ({when(last)}): passwords should be off.")
        elif method == "publickey" and fp not in fpmap:
            out("WARN", f"{user} logged in from {ip} ({when(last)}) with a key that isn't in authorized_keys now ({fp}).")
        if user == "root":
            out("WARN", f"root logged in over SSH from {ip} ({when(last)}).")
    nf = sum(fail_ips.values())
    if nf:
        out("INFO", f"{nf} failed SSH login attempt(s) in the last {window:g} h from {len(fail_ips)} address(es). Most: {top(fail_ips, 4)}. Usernames tried: {top(fail_users, 6)}")
    else:
        out("OK", f"No failed SSH logins in the last {window:g} h.")

elif mode == "health":
    try:
        d = json.loads(sys.stdin.read())
    except ValueError:
        out("FAIL", f"The API's detailed health check didn't answer on 127.0.0.1:{args[0] if args else '18000'}.")
        out("FIX", "cd ~/habit-tracker && docker compose ps && docker compose logs --tail 50 api-blue api-green")
        sys.exit()
    for s in d.get("summary") or []:
        out("INFO", s)
    st, probs = d.get("status"), d.get("problems") or []
    if st == "ok":
        out("OK", f"App health: ok (version {d.get('version') or '?'}).")
    elif st == "degraded":
        out("WARN", "App health: degraded (" + ", ".join(probs) + ").")
    else:
        out("FAIL", f"App health: {st} (" + ", ".join(probs) + ").")
    for a in (d.get("watchdog") or {}).get("open_alerts") or []:
        out("LINE", f"open alert: {a.get('summary') or a.get('key')}")
    if "backups" in probs or "restore_check" in probs:
        out("FIX", "bash ~/habit-tracker/backups.sh status")
PYEOF

# ================================================================== 1. system
section_system() {
    header "1. SYSTEM, PATCHES & REBOOTS"
    explain "Unpatched software is still the usual way in. Free Ubuntu updates cover 'main'; tools from 'universe' (fail2ban, certbot) only get security fixes with Ubuntu Pro."
    local name ver
    # shellcheck source=/dev/null
    name=$(. /etc/os-release 2>/dev/null; echo "${PRETTY_NAME:-unknown}")
    # shellcheck source=/dev/null
    ver=$(. /etc/os-release 2>/dev/null; echo "${VERSION_ID:-}")
    info "OS: $name | Kernel: $(uname -r) | $(uptime -p) | $(nproc) cores, $(free -h | awk '/^Mem:/{print $2}') RAM"
    case "$ver" in
        26.04) ok "Ubuntu 26.04 LTS: security updates until 2031." ;;
        24.04) ok "Ubuntu 24.04 LTS: security updates until 2029." ;;
        22.04) warn "Ubuntu 22.04: free security updates end in 2027. Plan the move to 24.04 or 26.04 (sudo do-release-upgrade), or attach Ubuntu Pro." ;;
        *) fail "$name is not a supported Ubuntu LTS release (see ubuntu.com/about/release-cycle)." ;;
    esac

    if [ -f /var/run/reboot-required ]; then
        warn "A reboot is pending (since $(date -r /var/run/reboot-required '+%d %b %H:%M'))."
        [ -f /var/run/reboot-required.pkgs ] && sort -u /var/run/reboot-required.pkgs | indent
        fix "$(reboot_command) at a quiet time. The containers start again by themselves; then run ./vps audit."
    else
        ok "No reboot pending."
    fi

    if have needrestart; then
        local nr ksta svcs
        nr=$(sudo needrestart -b -r l 2>/dev/null)
        ksta=$(awk -F': ' '/^NEEDRESTART-KSTA/ {print $2}' <<<"$nr")
        svcs=$(awk -F': ' '/^NEEDRESTART-SVC/ {print $2}' <<<"$nr" | paste -sd' ' -)
        case "$ksta" in
            2 | 3) warn "The running kernel is older than the installed one: only a reboot loads the patched kernel." ;;
        esac
        if [ -n "$svcs" ]; then
            warn "Services still run old copies of updated libraries: $svcs"
            fix "sudo systemctl restart <service>  (or: $(reboot_command))"
        fi
    fi

    local stamp age_h="" sim total sec held
    for stamp in /var/lib/apt/periodic/update-success-stamp /var/cache/apt/pkgcache.bin; do
        if [ -f "$stamp" ]; then
            age_h=$((($(date +%s) - $(stat -c %Y "$stamp")) / 3600))
            break
        fi
    done
    sim=$(apt-get -s -o Debug::NoLocking=1 --with-new-pkgs upgrade 2>/dev/null)
    total=$(grep -c '^Inst ' <<<"$sim")
    sec=$(grep '^Inst ' <<<"$sim" | grep -c -- '-security')
    if [ "$sec" -gt 0 ]; then
        warn "$sec security update(s) waiting, $total in all (package lists ${age_h:-?} h old)."
        fix "./vps update"
    elif [ "$total" -gt 0 ]; then
        info "$total update(s) waiting, none of them security fixes (package lists ${age_h:-?} h old)."
    else
        ok "No updates waiting (package lists ${age_h:-?} h old)."
    fi
    if [ -n "$age_h" ] && [ "$age_h" -gt 48 ]; then
        warn "apt's package lists are $age_h hours old, so the count above may be stale: the daily apt timers may not be running."
    fi
    held=$(apt-mark showhold 2>/dev/null | paste -sd' ' -)
    [ -n "$held" ] && warn "Packages on hold, so never updated: $held (sudo apt-mark unhold <name>)"

    local uu last
    uu=$(apt-config shell UU APT::Periodic::Unattended-Upgrade 2>/dev/null | sed -nE "s/^UU='([0-9]+)'$/\1/p")
    if [ "$uu" = 1 ] && [[ "$(dpkg-query -W -f='${Status}' unattended-upgrades 2>/dev/null)" == *"ok installed"* ]]; then
        last=$(sudo grep -h 'Starting unattended upgrades script' /var/log/unattended-upgrades/unattended-upgrades.log 2>/dev/null | tail -n 1 | cut -c1-16)
        ok "Automatic security updates are on (last run: ${last:-not in the log yet})."
    else
        warn "Automatic security updates (unattended-upgrades) are off."
        fix "./vps secure"
    fi

    if have pro; then
        if timeout 20 pro status --format json 2>/dev/null | python3 -c 'import json,sys; sys.exit(0 if json.load(sys.stdin).get("attached") else 1)' 2>/dev/null; then
            ok "Ubuntu Pro is attached (security fixes for universe packages, kernel Livepatch)."
        else
            warn "Ubuntu Pro isn't attached, so fail2ban, certbot and other 'universe' programs get no security fixes. It's free for up to 5 personal machines."
            fix "sudo pro attach <token from ubuntu.com/pro>"
        fi
    fi

    if [ "$(timedatectl show -p NTPSynchronized --value 2>/dev/null)" = yes ]; then
        ok "The clock is synchronised (NTP)."
    else
        warn "The clock isn't NTP-synchronised: certificates, log times, backup restore points and the rate limits depend on it."
        fix "sudo timedatectl set-ntp true; timedatectl timesync-status"
    fi
}

# ================================================================== 2. resources
section_resources() {
    header "2. DISK, MEMORY & STABILITY"
    explain "A full disk stops databases and backups; memory pressure gets processes killed. Crashes and kernel errors in the last 7 days point at bugs or failing hardware."
    local use iuse
    use=$(df -P / | awk 'NR == 2 {gsub("%", "", $5); print $5}')
    iuse=$(df -iP / | awk 'NR == 2 {gsub("%", "", $5); print $5}')
    df -hP / /boot 2>/dev/null | awk 'NR > 1 && !seen[$6]++ {printf "      %-8s size %-6s used %-6s free %-6s %s\n", $6, $2, $3, $4, $5}'
    if [ "${use:-0}" -ge 90 ]; then
        fail "The disk is ${use}% full."
    elif [ "${use:-0}" -ge 80 ]; then
        warn "The disk is ${use}% full."
    else
        ok "Disk ${use}% used."
    fi
    if [[ "$iuse" =~ ^[0-9]+$ ]] && [ "$iuse" -ge 80 ]; then warn "Inodes are ${iuse}% used (too many small files)."; fi
    [ "${use:-0}" -ge 80 ] && fix "docker system df; sudo du -xh --max-depth=2 / 2>/dev/null | sort -rh | head -n 15; ./vps update offers to remove old Docker images"

    local pg big
    pg=""
    if habits; then pg=$(sudo du -sh "$APP_DIR/postgres" 2>/dev/null | cut -f1); fi
    info "${pg:+Database folder: $pg | }System journal: $(sudo journalctl --disk-usage 2>/dev/null | grep -oE '[0-9.]+[KMGT]' | head -n 1)"
    if docker info >/dev/null 2>&1; then docker system df 2>/dev/null | indent; fi
    big=$(sudo find /var/log -type f -size +500M -printf '%s %p\n' 2>/dev/null | sort -rn | awk '{printf "%s (%d MB)\n", $2, $1 / 1048576}')
    [ -n "$big" ] && warn "Very large log files: $(oneline <<<"$big")"

    local avail swap_total swap_free swap_pct
    free -h | awk '/^Mem:/ {printf "      Memory  total %-7s used %-7s available %s\n", $2, $3, $7} /^Swap:/ {printf "      Swap    total %-7s used %s\n", $2, $3}'
    avail=$(awk '/^MemTotal/ {t = $2} /^MemAvailable/ {a = $2} END {if (t) printf "%d", a * 100 / t}' /proc/meminfo)
    swap_total=$(awk '/^SwapTotal/ {print $2}' /proc/meminfo)
    swap_free=$(awk '/^SwapFree/ {print $2}' /proc/meminfo)
    if [ "${avail:-100}" -lt 10 ]; then
        fail "Only ${avail}% of memory is available."
    elif [ "${avail:-100}" -lt 20 ]; then
        warn "Only ${avail}% of memory is available."
    else
        ok "${avail}% of memory available."
    fi
    if [ "${swap_total:-0}" -eq 0 ]; then
        info "No swap. When memory runs out the kernel kills a process (often PostgreSQL or the API) instead of slowing down; a 2 GB swap file is cheap insurance."
    else
        swap_pct=$(((swap_total - swap_free) * 100 / swap_total))
        [ "$swap_pct" -ge 50 ] && warn "Swap is ${swap_pct}% used: memory is short."
    fi

    local l1 l5 l15 cores
    read -r l1 l5 l15 _ </proc/loadavg
    cores=$(nproc)
    if awk -v l="$l15" -v c="$cores" 'BEGIN {exit !(l > c * 1.5)}'; then
        warn "The 15-minute load average is $l15 on $cores cores: something is busy (see the top processes in section 9)."
    else
        ok "Load: $l1 / $l5 / $l15 (1 / 5 / 15 min) on $cores cores."
    fi

    local klog oom diskerr segv failed
    klog=$(jctl -k --since "7 days ago" -o short-iso)
    oom=$(grep -iE 'out of memory|oom-kill|killed process' <<<"$klog")
    if [ -n "$oom" ]; then
        warn "Processes were killed for lack of memory in the last 7 days ($(grep -ciE 'killed process' <<<"$oom") time(s)):"
        grep -iE 'killed process|memory cgroup out of memory' <<<"$oom" | tail -n 3 | cut -c1-160 | indent
        fix "'Memory cgroup' means a container hit its own limit. Check: docker stats --no-stream"
    else
        ok "No out-of-memory kills in the last 7 days."
    fi
    diskerr=$(grep -E 'EXT4-fs error|I/O error|Remounting filesystem read-only|blk_update_request' <<<"$klog")
    if [ -n "$diskerr" ]; then
        fail "Disk or filesystem errors in the kernel log (last 7 days):"
        tail -n 3 <<<"$diskerr" | cut -c1-160 | indent
        fix "Send these lines to the hosting company's support, and check your backups$(habits && echo ": bash ~/habit-tracker/backups.sh status")"
    fi
    segv=$(grep -E 'segfault at|general protection fault' <<<"$klog")
    if [ -n "$segv" ]; then
        warn "Programs crashed (segfault) $(wc -l <<<"$segv") time(s) in the last 7 days:"
        tail -n 3 <<<"$segv" | cut -c1-160 | indent
    fi
    failed=$(systemctl --failed --no-legend --plain 2>/dev/null | awk '{print $1}' | paste -sd' ' -)
    if [ -n "$failed" ]; then
        warn "Failed systemd services: $failed"
        fix "systemctl status <unit>; sudo journalctl -u <unit> -n 50"
    else
        ok "No failed systemd services."
    fi
}

# ================================================================== 3. network
section_network() {
    header "3. OPEN PORTS & FIREWALL"
    explain "From the internet only nginx (80, 443) and SSH ($SSH_PORT) should answer. Ports that Docker publishes skip UFW completely, so apps must stay on 127.0.0.1."
    local proto local_ proc port addr name exposed=0
    while read -r proto _ _ _ local_ _ proc; do
        [ -n "$local_" ] || continue
        port=${local_##*:}
        addr=${local_%:*}
        addr=${addr#[}
        addr=${addr%]}
        addr=${addr%%\%*}
        name=$(sed -nE 's/^users:\(\("([^"]+)".*/\1/p' <<<"$proc")
        case "$addr" in 127.* | ::1) continue ;; esac
        if [ "$proto" = udp ] && { [ "$port" = 68 ] || [ "$port" = 546 ]; }; then continue; fi # DHCP client
        case "$port" in
            80 | 443 | "$SSH_PORT") info "Open to the internet: $port/$proto on $addr (${name:-?})" ;;
            *)
                fail "Port $port/$proto is open to the internet (${name:-unknown process}, address $addr)."
                exposed=1
                ;;
        esac
    done < <(sudo ss -H -tulnp 2>/dev/null)
    [ "$exposed" = 0 ] && ok "Nothing else listens on a public address."

    if docker info >/dev/null 2>&1; then
        local pub
        pub=$(docker ps --format '{{.Names}}  {{.Ports}}' | grep -E '(0\.0\.0\.0|\[::\]|:::):[0-9]')
        if [ -n "$pub" ]; then
            fail "A container publishes a port on every address, which bypasses UFW: $(oneline <<<"$pub")"
            fix "Publish it as 127.0.0.1:PORT:PORT in its compose file."
        else
            ok "Containers publish ports on 127.0.0.1 only."
        fi
    fi

    if ! have ufw; then
        fail "UFW isn't installed."
        fix "./vps secure"
        return
    fi
    local st rules r target p ssh_ok=no unknown=""
    st=$(sudo ufw status verbose 2>/dev/null)
    if ! grep -q '^Status: active' <<<"$st"; then
        fail "The UFW firewall is not active."
        fix "./vps secure"
        return
    fi
    ok "UFW is active."
    grep -qE 'Default: (deny|reject) \(incoming\)' <<<"$st" || fail "UFW lets incoming traffic in by default (want: deny)."
    rules=$(sudo ufw status 2>/dev/null | grep -E ' (ALLOW|LIMIT|DENY|REJECT)( IN)? ')
    [ -n "$rules" ] && indent <<<"$rules"
    while IFS= read -r r; do
        [[ "$r" =~ (ALLOW|LIMIT) ]] || continue
        target=$(sed -E 's/ +(ALLOW|LIMIT).*//; s/ \(v6\)//' <<<"$r")
        case "$target" in
            "Nginx Full" | "Nginx HTTP" | "Nginx HTTPS") continue ;;
            OpenSSH)
                if [ "$SSH_PORT" = 22 ]; then ssh_ok=yes; else unknown+=" 22(OpenSSH)"; fi
                continue
                ;;
        esac
        for p in $(tr ',' ' ' <<<"${target%%/*}"); do
            case "$p" in
                80 | 443) ;;
                "$SSH_PORT") ssh_ok=yes ;;
                *) unknown+=" $p" ;;
            esac
        done
    done <<<"$rules"
    [ "$ssh_ok" = yes ] || warn "No UFW rule visibly allows SSH port $SSH_PORT. Be careful with firewall changes: you could lock yourself out (the hosting company's web console is the way back)."
    if [ -n "$unknown" ]; then
        unknown=$(tr ' ' '\n' <<<"$unknown" | grep -v '^$' | sort -u | paste -sd' ' -)
        warn "UFW allows more than nginx and SSH: $unknown. Remove rules nothing should be reachable on (sudo ufw status numbered; sudo ufw delete N)."
    fi
    if ip -6 addr show scope global 2>/dev/null | grep -q inet6 && ! grep -q '^IPV6=yes' /etc/default/ufw 2>/dev/null; then
        fail "The server has a public IPv6 address but UFW doesn't filter IPv6 (IPV6=yes missing in /etc/default/ufw)."
    fi
}

# ================================================================== 4. ssh
sshd_val() { awk -v k="$1" '$1 == k {print $2; exit}' <<<"$SSHD_CFG"; }

# options<TAB>type<TAB>key<TAB>comment for each key line of an authorized_keys file (stdin)
ak_parse() {
    awk '
        { sub(/\r$/, "") } # a line pasted from Windows
        /^[[:space:]]*(#|$)/ { next }
        {
            for (i = 1; i <= NF; i++) if ($i ~ /^(ssh-(ed25519|rsa|dss)|ecdsa-sha2-[^ ]+|sk-[^ ]+)$/) break
            if (i >= NF) next
            o = ""; for (j = 1; j < i; j++) o = o (j > 1 ? " " : "") $j
            c = ""; for (j = i + 2; j <= NF; j++) c = c (j > i + 2 ? " " : "") $j
            printf "%s\t%s\t%s\t%s\n", (o == "" ? "-" : o), $i, $(i + 1), (c == "" ? "(no comment)" : c)
        }'
}

# fingerprint<TAB>label for each key of an authorized_keys file (stdin)
fp_labels() {
    tr -d '\r' | ssh-keygen -lf /dev/stdin 2>/dev/null | awk -v pre="$1" '{c = ""; for (i = 3; i < NF; i++) c = c (c == "" ? "" : " ") $i; print $2 "\t" pre (c == "" ? "(no comment)" : c)}'
}

section_ssh() {
    header "4. SSH ACCESS"
    explain "Keys only, no root, no passwords. Every login of the last 7 days is listed with the key it used, so one you don't recognise stands out."
    info "SSH port $SSH_PORT | $(ssh -V 2>&1 | cut -d, -f1)"
    SSHD_CFG=$(sshd_settings)
    if [ -z "$SSHD_CFG" ]; then
        warn "Couldn't read sshd's settings (sudo sshd -T)."
    else
        local kbd root pk empty kex pen
        PASSWORD_AUTH=$(sshd_val passwordauthentication)
        kbd=$(sshd_val kbdinteractiveauthentication)
        root=$(sshd_val permitrootlogin)
        pk=$(sshd_val pubkeyauthentication)
        empty=$(sshd_val permitemptypasswords)
        kex=$(sshd_val kexalgorithms)
        pen=$(sshd_val persourcepenalties)
        if [ "$PASSWORD_AUTH" = no ]; then
            ok "Password logins are off."
        else
            fail "SSH accepts passwords (PasswordAuthentication $PASSWORD_AUTH)."
            fix "./vps secure"
        fi
        [ "$kbd" = no ] || fail "Keyboard-interactive logins are on (KbdInteractiveAuthentication $kbd): another way in with a password."
        case "$root" in
            no) ok "root can't log in over SSH." ;;
            prohibit-password | without-password) warn "root may log in over SSH with a key (PermitRootLogin $root). Use your own account and sudo: ./vps secure" ;;
            *) fail "root may log in over SSH with a password (PermitRootLogin $root): ./vps secure" ;;
        esac
        [ "$empty" = no ] || fail "Empty passwords are allowed (PermitEmptyPasswords $empty)."
        [ "$pk" = yes ] || warn "Key logins look switched off (PubkeyAuthentication $pk)."
        if grep -qE 'mlkem768|sntrup761' <<<"$kex"; then
            ok "Post-quantum key exchange is offered ($(tr ',' '\n' <<<"$kex" | grep -E 'mlkem768|sntrup761' | paste -sd' ' -))."
        else
            info "No post-quantum key exchange offered (OpenSSH 9.0 and later have one)."
        fi
        if [ -n "$pen" ] && [ "$pen" != no ]; then ok "OpenSSH's own penalties for repeated failed logins are on (PerSourcePenalties)."; fi
        [ "$(sshd_val x11forwarding)" = yes ] && info "X11Forwarding is on; nothing here needs it (./vps secure turns it off)."
        [ -z "$(sshd_val allowusers)" ] && info "Optional: 'AllowUsers $USER' in sshd's config limits SSH to your user."
    fi

    local akf="$HOME/.ssh/authorized_keys"
    if [ ! -f "$akf" ]; then
        warn "There is no ~/.ssh/authorized_keys."
    else
        local mode_dir mode_file opts type blob comment fp shells=() r_blobs="" u_blobs="" deploy_seen=no b
        mode_dir=$(stat -c '%a' "$HOME/.ssh")
        mode_file=$(stat -c '%a' "$akf")
        if ((8#$mode_dir & 8#022)) || ((8#$mode_file & 8#022)); then
            # shellcheck disable=SC2088 # a path shown to the reader, not expanded
            fail "~/.ssh or authorized_keys can be changed by other users (modes $mode_dir / $mode_file)."
            fix "chmod 700 ~/.ssh && chmod 600 ~/.ssh/authorized_keys"
        fi
        while IFS=$'\t' read -r opts type blob comment; do
            fp=$(printf '%s %s\n' "$type" "$blob" | ssh-keygen -lf /dev/stdin 2>/dev/null | awk '{print $2}')
            if [[ "$opts" == *'command="/usr/local/bin/habits-deploy"'* && "$opts" == *restrict* ]]; then
                info "Key '$comment' ($fp): can only deploy (restricted to habits-deploy)."
                r_blobs+="$blob"$'\n'
            elif [[ "$opts" == *command=* ]]; then
                info "Key '$comment' ($fp): tied to a command ($opts)."
                r_blobs+="$blob"$'\n'
            else
                info "Key '$comment' ($fp): can open a shell."
                shells+=("$comment")
                u_blobs+="$blob"$'\n'
                [ "$comment" = habits-deploy ] && fail "The deploy key (habits-deploy) can open a shell: its restriction is missing."
            fi
            [ "$comment" = habits-deploy ] && deploy_seen=yes
        done < <(ak_parse <"$akf")
        while IFS= read -r b; do
            [ -n "$b" ] && grep -qxF "$b" <<<"$u_blobs" && fail "A restricted key also appears without its restriction, which undoes it (sshd uses the first matching line)."
        done <<<"$r_blobs"
        if [ ${#shells[@]} -gt 1 ]; then
            warn "${#shells[@]} keys can open a shell as $USER: $(printf '%s\n' "${shells[@]}" | paste -sd, - | sed 's/,/, /g'). Remove old ones: ./vps remove-key NAME"
        elif [ ${#shells[@]} -eq 1 ]; then
            ok "Exactly one key can open a shell as $USER ('${shells[0]}')."
        fi
        [ "$deploy_seen" = yes ] || ! habits || info "No deploy key (comment habits-deploy) found: GitHub can't deploy unless it's there under another name."
    fi

    # authorized_keys files of other accounts that sshd would read
    local files home rel f n
    files=$(sshd_val_all authorizedkeysfile)
    for home in /root /home/*; do
        for rel in ${files:-.ssh/authorized_keys .ssh/authorized_keys2}; do
            case "$rel" in /* | *%*) continue ;; esac
            f="$home/$rel"
            [ "$f" = "$akf" ] && continue
            sudo test -s "$f" || continue
            n=$(sudo grep -cvE '^[[:space:]]*(#|$)' "$f")
            if [ "$home" = /root ] && [ "$(sshd_val permitrootlogin)" = no ]; then
                info "root has $n key(s) in $f, unused while root can't log in (hosting companies put the install key there). Remove them if you don't need them."
            elif [ "$home" = /root ]; then
                warn "root has $n key(s) in $f and may log in with them."
            else
                warn "Another SSH key file: $f ($n key(s))."
            fi
        done
    done

    local fpmap jl
    fpmap=$(fp_labels "" <"$akf" 2>/dev/null)
    if sudo test -s /root/.ssh/authorized_keys; then
        fpmap+=$'\n'$(sudo cat /root/.ssh/authorized_keys | fp_labels "root: ")
    fi
    jl=$(jctl -t sshd -t sshd-session --since "7 days ago" -o short-iso)
    [ -n "$jl" ] || jl=$(sudo cat /var/log/auth.log 2>/dev/null)
    emit < <(VPS_FPMAP="$fpmap" VPS_PWAUTH="$PASSWORD_AUTH" python3 -c "$PY" ssh "$LOG_HOURS" <<<"$jl")
    local now_in
    now_in=$(who | awk '{print $1 " from " $NF}' | tr -d '()' | sort | uniq -c |
        awk '{n = $1; $1 = ""; sub(/^ /, ""); print $0 (n > 1 ? " (" n " sessions)" : "")}' | paste -sd',' - | sed 's/,/, /g')
    info "Logged in right now: ${now_in:-no one}"
}
sshd_val_all() { awk -v k="$1" '$1 == k {$1 = ""; sub(/^ /, ""); print; exit}' <<<"$SSHD_CFG"; }

# ================================================================== 5. fail2ban
section_fail2ban() {
    header "5. FAIL2BAN (BANS FOR REPEATED FAILED LOGINS)"
    explain "With keys-only SSH, guessing can't get in, but bans cut the noise and protect you if a setting ever slips. A ban must block the real SSH port ($SSH_PORT); fail2ban's default blocks only 22."
    if ! have fail2ban-client; then
        if [ "$PASSWORD_AUTH" = no ]; then
            warn "fail2ban is not installed."
        else
            fail "fail2ban is not installed, and SSH accepts passwords."
        fi
        fix "./vps secure"
        return
    fi
    if ! systemctl is-active --quiet fail2ban 2>/dev/null; then
        fail "fail2ban is installed but not running."
        fix "sudo systemctl enable --now fail2ban; if it stops again: sudo journalctl -u fail2ban -n 30"
        return
    fi
    local jails st total_failed cur_banned total_banned acts a p covered=no seen_port="" since jfail
    jails=$(sudo fail2ban-client status 2>/dev/null | sed -nE 's/.*Jail list:[[:space:]]*//p' | tr -d ' ' | tr ',' ' ')
    ok "fail2ban is running (jails: ${jails:-none})."
    if [[ " $jails " != *" sshd "* ]]; then
        fail "fail2ban has no sshd jail, so nothing watches SSH."
        fix "./vps secure"
        return
    fi
    st=$(sudo fail2ban-client status sshd 2>/dev/null)
    total_failed=$(sed -nE 's/.*Total failed:[[:space:]]*([0-9]+).*/\1/p' <<<"$st")
    cur_banned=$(sed -nE 's/.*Currently banned:[[:space:]]*([0-9]+).*/\1/p' <<<"$st")
    total_banned=$(sed -nE 's/.*Total banned:[[:space:]]*([0-9]+).*/\1/p' <<<"$st")
    info "sshd jail: ${total_failed:-?} failed logins seen, ${cur_banned:-?} address(es) banned now, ${total_banned:-?} banned since fail2ban started."
    acts=$(sudo fail2ban-client get sshd actions 2>/dev/null | tail -n +2 | tr ',' '\n' | sed 's/^[[:space:]]*//; s/[[:space:]]*$//' | grep -v '^$')
    for a in $acts; do
        case "$a" in *allports*)
            covered=yes
            continue
            ;;
        esac
        p=$(sudo fail2ban-client get sshd action "$a" port 2>/dev/null | tr -d '[:space:]')
        seen_port+="${p:-?} "
        if [[ ",$p," == *",$SSH_PORT,"* || "$p" == 0:65535 || "$p" == 1:65535 ]]; then covered=yes; fi
    done
    if [ "$covered" = yes ]; then
        ok "Its bans block SSH port $SSH_PORT."
    elif [ -z "$acts" ]; then
        warn "Couldn't read the sshd jail's ban action: sudo fail2ban-client get sshd actions"
    else
        fail "The sshd jail bans on port(s) '${seen_port% }', but SSH listens on $SSH_PORT: its bans block nothing."
        fix "./vps secure"
    fi
    since=$(systemctl show fail2ban -p ActiveEnterTimestamp --value 2>/dev/null)
    if [ -n "$since" ]; then
        jfail=$(jctl -t sshd -t sshd-session --since "$since" |
            grep -cE 'Invalid user|Failed (password|publickey)|authentication failure|maximum authentication attempts|(Connection closed|Disconnected) (by|from) (authenticating|invalid) user')
        if [ "${jfail:-0}" -gt 20 ] && [ "${total_failed:-0}" -eq 0 ]; then
            fail "SSH logged $jfail failed attempts since fail2ban started, but the jail counted none: it isn't reading SSH's log."
            fix "Set 'backend = systemd' in the [sshd] section; check: sudo fail2ban-client get sshd journalmatch (OpenSSH 9.8+ logs as sshd-session)"
        fi
    fi
    if [[ " $jails " != *" recidive "* ]]; then
        warn "Whoever keeps coming back gets no longer ban (the recidive jail is off)."
        fix "./vps secure"
    elif sudo fail2ban-client get recidive logpath 2>/dev/null | grep -F /var/log/fail2ban.log >/dev/null; then
        ok "Whoever keeps coming back is banned for longer (recidive)."
    else
        warn "The longer ban for repeat offenders (recidive) is on, but doesn't read fail2ban's own log, so it never acts."
        fix "./vps secure"
    fi
}

# ================================================================== 6. tls, dns, public face
# The certificates and the names in them say which sites this server has.
cert_names() { sudo find /etc/letsencrypt/live -mindepth 1 -maxdepth 1 -type d -printf '%f\n' 2>/dev/null | sort; }
cert_hosts() { # certificate folder -> the host names in it (no wildcards)
    sudo openssl x509 -noout -ext subjectAltName -in "/etc/letsencrypt/live/$1/fullchain.pem" 2>/dev/null |
        tr ',' '\n' | sed -nE 's/^ *DNS:([^* ]+)$/\1/p'
}

section_web() {
    header "6. CERTIFICATES, DNS & WHAT THE INTERNET SEES"
    explain "Let's Encrypt no longer emails before a certificate expires and keeps shortening lifetimes, so renewal must work unattended. These checks go through nginx and public DNS, like a visitor."
    if ! have nginx; then
        info "No nginx here, so no websites to check."
        return
    fi
    local certs=() domains=() here=() name d
    mapfile -t certs < <(cert_names)
    # Each name once, even if two certificates hold it.
    mapfile -t domains < <(for name in "${certs[@]}"; do cert_hosts "$name"; done | awk '!seen[$0]++')
    if habits; then
        for d in "${HABITS_DOMAINS[@]}"; do
            printf '%s\n' "${domains[@]}" | grep -xF "$d" >/dev/null || fail "No certificate on this server covers $d."
        done
    fi
    if [ ${#certs[@]} -eq 0 ]; then
        warn "No Let's Encrypt certificates found (/etc/letsencrypt/live)."
        return
    fi
    if systemctl is-active --quiet certbot.timer 2>/dev/null || systemctl is-active --quiet snap.certbot.renew.timer 2>/dev/null; then
        ok "certbot's renewal timer is active."
    else
        fail "No certbot renewal timer is active: the certificates will expire."
        fix "sudo systemctl enable --now certbot.timer   (certbot from snap: snap.certbot.renew.timer)"
    fi
    for name in "${certs[@]}"; do web_certificate "$name"; done

    if timeout 10 openssl s_client -connect 127.0.0.1:443 -servername "${domains[0]:-}" -tls1_1 -cipher 'DEFAULT:@SECLEVEL=0' </dev/null >/dev/null 2>&1; then
        warn "nginx still accepts TLS 1.1 (only 1.2 and 1.3 should be on)."
    else
        ok "Old TLS versions (1.0, 1.1) are refused."
    fi
    if timeout 10 openssl s_client -connect 127.0.0.1:443 -servername "${domains[0]:-}" -tls1_3 -groups X25519MLKEM768 </dev/null >/dev/null 2>&1; then
        ok "Post-quantum TLS key exchange (X25519MLKEM768) works: recorded traffic stays safe from future quantum computers."
    else
        info "No post-quantum TLS key exchange yet (needs OpenSSL 3.5+, i.e. Ubuntu 26.04's nginx). Browsers use it by themselves once the server offers it."
    fi

    local my4 my6 v4 v6 x bad6
    my4=$(ip -4 route get 1.1.1.1 2>/dev/null | sed -nE 's/.* src ([0-9.]+).*/\1/p')
    my6=$(ip -6 addr show scope global 2>/dev/null | awk '/inet6/ {sub(/\/.*/, "", $2); print $2}')
    for d in "${domains[@]}"; do
        v4=$(getent ahostsv4 "$d" 2>/dev/null | awk '{print $1}' | sort -u | paste -sd' ' -)
        v6=$(getent ahostsv6 "$d" 2>/dev/null | awk '$1 !~ /^::ffff:/ {print $1}' | sort -u | paste -sd' ' -)
        if [ -n "$v4" ] && [ "$v4" = "$my4" ]; then
            ok "$d points to this server ($v4)."
            here+=("$d")
        elif habits; then
            fail "$d points to '${v4:-nothing}', not to this server ($my4). Check its A record."
        else
            warn "$d points to '${v4:-nothing}', not to this server ($my4). Unless a proxy such as Cloudflare stands in front, the certificate that holds this name can't be renewed."
        fi
        bad6=""
        for x in $v6; do grep -qxF "$x" <<<"$my6" || bad6+=" $x"; done
        if [ -n "$bad6" ] && [ "$v4" = "$my4" ]; then fail "$d has an IPv6 (AAAA) record that isn't this server:$bad6. IPv6 visitors end up elsewhere."; fi
    done
    TELL_VERSION="" NO_HSTS=""
    for d in "${here[@]}"; do web_site "$d"; done
    if [ -n "$TELL_VERSION" ]; then
        warn "nginx tells visitors its version:$TELL_VERSION"
        fix "Add 'server_tokens off;' to the http part of /etc/nginx/nginx.conf, then: sudo nginx -t && sudo systemctl reload nginx"
    fi
    if [ -n "$NO_HSTS" ]; then info "These don't tell browsers to use https only (no Strict-Transport-Security header):$NO_HSTS"; fi
    if habits; then web_habits; fi
}

web_certificate() {
    local name=$1 host pem end days disk_end h covered=no lost=""
    host=$(cert_hosts "$name" | sed -n 1p)
    host=${host:-$name}
    pem=$(timeout 10 openssl s_client -connect 127.0.0.1:443 -servername "$host" </dev/null 2>/dev/null | sed -n '/BEGIN CERTIFICATE/,/END CERTIFICATE/p')
    if [ -z "$pem" ]; then
        fail "nginx presented no certificate for $host."
        return
    fi
    for h in $(cert_hosts "$name"); do
        openssl x509 -noout -checkhost "$h" <<<"$pem" 2>/dev/null | grep 'does match' >/dev/null && covered=yes || lost+=" $h"
    done
    if [ "$covered" = no ]; then
        warn "The certificate '$name' is on this server, but nginx doesn't use it: its site seems to be gone."
        fix "If you don't need the site any more: sudo certbot delete --cert-name $name"
        return
    fi
    if [ -n "$lost" ]; then warn "nginx has no site with a fitting certificate for:$lost"; fi
    end=$(openssl x509 -noout -enddate <<<"$pem" | cut -d= -f2)
    days=$(days_until "$end")
    if [ -z "$days" ]; then
        warn "Couldn't read the expiry date of $name's certificate."
    elif [ "$days" -lt 7 ]; then
        fail "$name's certificate expires in $days day(s) ($end)."
        fix "sudo certbot renew && sudo systemctl reload nginx; then: sudo tail -n 50 /var/log/letsencrypt/letsencrypt.log"
    elif [ "$days" -lt 14 ]; then
        warn "$name's certificate expires in $days days: renewal should have happened by now."
        fix "sudo certbot renew --dry-run"
    else
        ok "$name: certificate valid for $days more days."
    fi
    disk_end=$(sudo openssl x509 -noout -enddate -in "/etc/letsencrypt/live/$name/fullchain.pem" 2>/dev/null | cut -d= -f2)
    if [ -n "$disk_end" ] && [ "$disk_end" != "$end" ]; then
        warn "The certificate for $name on disk (until $disk_end) isn't the one nginx serves."
        fix "sudo systemctl reload nginx. So it happens by itself: printf '#!/bin/sh\nsystemctl reload nginx\n' | sudo tee /etc/letsencrypt/renewal-hooks/deploy/reload-nginx && sudo chmod +x /etc/letsencrypt/renewal-hooks/deploy/reload-nginx"
    fi
}

web_site() { # one website, seen from outside
    local d=$1 code hdrs path body leaked=no
    code=$(curl -s -o /dev/null -w '%{http_code}' --max-time 10 "https://$d/")
    if [[ "$code" =~ ^[234] ]]; then ok "https://$d answers ($code)."; else fail "https://$d doesn't answer properly (${code/000/no reply})."; fi
    code=$(curl -s -o /dev/null -w '%{http_code} %{redirect_url}' --max-time 10 "http://$d/")
    [[ "$code" =~ ^30[1278]\ https:// ]] || warn "http://$d/ answers '$code' instead of a redirect to https."
    hdrs=$(curl -sSI --max-time 10 "https://$d/" 2>/dev/null | tr -d '\r')
    grep -qi '^strict-transport-security:' <<<"$hdrs" || NO_HSTS+=" $d"
    if grep -qiE '^server: nginx/[0-9]' <<<"$hdrs"; then TELL_VERSION+=" $d"; fi
    if grep -qi '^x-powered-by:' <<<"$hdrs"; then info "$d says what software runs it: $(grep -i '^x-powered-by:' <<<"$hdrs" | oneline 80)"; fi
    for path in /.env /.git/config /api/.env; do
        body=$(curl -s --max-time 10 "https://$d$path" | head -c 2000 | tr -d '\0')
        if grep -qE '^[A-Z][A-Z0-9_]+=|\[core\]|repositoryformatversion' <<<"$body"; then
            fail "https://$d$path serves what looks like a secrets or git file!"
            leaked=yes
        fi
    done
    if [ "$leaked" = no ]; then ok "$d serves no .env or .git files."; fi
}

web_habits() {
    local caa body code hdrs
    if have dig; then
        caa=$(dig +short CAA habitspen.com 2>/dev/null | paste -sd' ' -)
        if [ -n "$caa" ]; then
            ok "CAA record: $caa"
        else
            info "No CAA record, so any certificate authority may issue for habitspen.com. Optional: CAA 0 issue \"letsencrypt.org\" (deploy/README.md, checklist item 5)."
        fi
    fi
    body=$(curl -sS --max-time 10 "https://$APP_HOST/api/health" 2>&1)
    if grep -qE '"status": ?"ok"' <<<"$body"; then
        ok "https://$APP_HOST/api/health answers ok through nginx."
    else
        fail "https://$APP_HOST/api/health doesn't answer ok: $(head -c 150 <<<"$body")"
    fi
    code=$(curl -s -o /dev/null -w '%{http_code}' --max-time 10 "https://$APP_HOST/api/health/details")
    if [ "$code" = 404 ]; then
        ok "The detailed health check is hidden from the internet."
    else
        fail "https://$APP_HOST/api/health/details answers $code to the internet (should be 404)."
    fi
    hdrs=$(curl -sSI --max-time 10 "https://$APP_HOST/login" 2>/dev/null | tr -d '\r')
    if grep -qi '^strict-transport-security:' <<<"$hdrs"; then ok "Browsers are told to use HTTPS only (HSTS)."; else warn "No Strict-Transport-Security header on https://$APP_HOST/login."; fi
}

# ================================================================== 7. websites and other apps
# On a server without Habits Pen: whatever runs in Docker and PM2.
section_apps() {
    header "7. WEBSITES & APPS (DOCKER AND PM2)"
    explain "Every container should run and be healthy, and every PM2 app be online and come back after a restart of the server."
    if docker info >/dev/null 2>&1; then
        any_containers
        risky_containers
    elif have docker; then
        fail "Docker isn't answering (or $USER can't use it)."
    fi
    pm2_apps
    app_secrets
}

any_containers() {
    local n state health restarts oom policy bad=0 count=0
    while IFS='|' read -r n state health restarts oom policy; do
        [ -n "$n" ] || continue
        n=${n#/}
        count=$((count + 1))
        if [ "$state" != running ]; then
            # One that never restarts by itself did its job once: not a fault.
            if [ "$policy" = no ] || [ -z "$policy" ]; then
                info "$n is $state (it isn't set to start by itself)."
            else
                fail "$n is $state."
                fix "docker logs --tail 50 $n"
                bad=1
            fi
            continue
        fi
        if [ "$health" = unhealthy ]; then
            fail "$n is running but unhealthy."
            fix "docker logs --tail 50 $n"
            bad=1
        fi
        if [ "${restarts:-0}" -gt 0 ]; then warn "Docker restarted $n $restarts time(s) after it stopped by itself (a crash)."; fi
        if [ "$oom" = true ]; then fail "$n was killed for using too much memory."; fi
        if [ "$policy" = no ] || [ -z "$policy" ]; then warn "$n won't come back after a restart of the server (docker update --restart unless-stopped $n)."; fi
    done < <(docker ps -aq | xargs -r docker inspect -f '{{.Name}}|{{.State.Status}}|{{if .State.Health}}{{.State.Health.Status}}{{else}}-{{end}}|{{.RestartCount}}|{{.State.OOMKilled}}|{{.HostConfig.RestartPolicy.Name}}' 2>/dev/null)
    docker ps --format '{{.Names}}: {{.Status}}' | indent
    if [ "$bad" = 0 ] && [ "$count" -gt 0 ]; then ok "All containers that should run do."; fi
}

# PM2 lives in nvm's folder, which only an interactive shell knows. Asking PM2
# anything while it isn't running would start it, so look for it first.
find_pm2() {
    local p
    pgrep -u "$(id -u)" -f 'PM2 .*God Daemon' >/dev/null || return 1
    have pm2 && return 0
    p=$(find "$HOME/.nvm/versions/node" -path '*/bin/pm2' 2>/dev/null | sort -V | tail -n 1)
    [ -n "$p" ] || return 1
    PATH="$(dirname "$p"):$PATH"
}

pm2_apps() {
    if ! find_pm2; then
        if [ -d "$HOME/.pm2" ]; then warn "PM2 has been used here, but it isn't running."; fi
        return 0
    fi
    emit < <(pm2 jlist 2>/dev/null | python3 -c "$PY" pm2)
    if systemctl is-enabled --quiet "pm2-$USER" 2>/dev/null; then
        ok "PM2 starts with the server."
    else
        warn "PM2 doesn't start with the server, so its apps would stay away after a restart."
        fix "pm2 startup   (then run the line it prints), and: pm2 save"
    fi
}

# ================================================================== shared: secrets lying around, Docker rights
app_secrets() {
    local open dg who
    open=$(find "$HOME" -maxdepth 5 \( -name node_modules -o -name .git -o -name .nvm -o -name .cache \) -prune -o \
        -type f \( -name '.env' -o -name '.env.*' \) ! -name '*.example' ! -name '*.sample' ! -name '*.template' -perm /077 -print 2>/dev/null)
    if [ -n "$open" ]; then
        warn "Files with secrets that other accounts and programs may read: $(oneline <<<"$open")"
        fix "chmod 600 <file> (check afterwards that the app still starts: a container may read it as another user)"
    else
        ok "No .env file is readable by others."
    fi
    if have gh && timeout 15 gh auth status >/dev/null 2>&1; then
        warn "The GitHub CLI is logged in here: whoever gets into this server can change your code. Log out: gh auth logout --hostname github.com"
    fi
    dg=$(getent group docker | cut -d: -f4)
    who=$(tr ',' '\n' <<<"$dg" | grep -vxF "$USER" | paste -sd' ' -)
    if [ -n "$who" ]; then warn "These accounts control Docker too, which is as good as root: $who"; fi
}

# ================================================================== 7. Habits Pen itself
section_app() {
    header "7. THE HABITS PEN STACK, BACKUPS & SECRETS"
    explain "The five containers of ~/habit-tracker, the API's own detailed health check (database, disk, backups, restore check, clean-up job, watchdog alerts), the deploy plumbing, and places where secrets could leak."
    local tag port slot ns
    [ -d "$APP_DIR" ] || fail "$APP_DIR doesn't exist."
    tag=$(env_value IMAGE_TAG)
    port=$(live_api_port)
    slot=$(live_slot)
    ns=$(nginx_slot)
    info "Version in .env (IMAGE_TAG): ${tag:-empty} | live slot: $slot (api 127.0.0.1:$port)${ns:+ | nginx sends visitors to: $ns}"
    if [ -n "$ns" ] && [ "$ns" != "$slot" ]; then
        warn "nginx sends visitors to the $ns slot, but .env says $slot is live (COMPOSE_PROFILES). The next deploy follows nginx; check: cat $UPSTREAMS"
    fi
    if docker info >/dev/null 2>&1; then
        app_containers "$tag"
        app_slots "$slot"
    else
        fail "Docker isn't answering (or $USER can't use it)."
    fi
    app_health_and_secrets "$port"
}

# The containers: running, healthy, crash restarts, memory kills, the version,
# image age, strangers and risky settings.
app_containers() {
    local tag=$1 svc id state health restarts oom started image created age
    for svc in postgres "$API_SVC" "$WEB_SVC" backup watchdog; do
        id=$(cid "$svc")
        if [ -z "$id" ]; then
            fail "$svc: no container."
            continue
        fi
        IFS='|' read -r state health restarts oom started image < <(docker inspect -f '{{.State.Status}}|{{if .State.Health}}{{.State.Health.Status}}{{else}}-{{end}}|{{.RestartCount}}|{{.State.OOMKilled}}|{{.State.StartedAt}}|{{.Config.Image}}' "$id" 2>/dev/null)
        [ "$health" = - ] && health=""
        started=$(date -d "$started" '+%d %b %H:%M' 2>/dev/null || echo "?")
        if [ "$state" != running ]; then
            fail "$svc is $state."
            fix "cd ~/habit-tracker && docker compose ps && docker compose logs --tail 50 $svc"
        elif [ "$health" = unhealthy ]; then
            fail "$svc is running but unhealthy."
            fix "cd ~/habit-tracker && docker compose logs --tail 50 $svc"
        elif [ "$health" = starting ]; then
            warn "$svc is still starting."
        else
            ok "$svc: running${health:+, $health}, since $started."
        fi
        [ "${restarts:-0}" -gt 0 ] && warn "Docker restarted $svc $restarts time(s) after it stopped by itself (a crash) since its last deploy."
        [ "$oom" = true ] && fail "$svc was killed for going over its memory limit."
        if [ -n "$tag" ] && [ "${image##*:}" != "$tag" ]; then
            case "$svc" in
                # Deploys leave these running when their image's contents didn't change.
                postgres | backup) info "$svc still runs the image of version ${image##*:} (its contents didn't change since, so deploys leave it running)." ;;
                *) warn "$svc runs $image, but .env says IMAGE_TAG=$tag (started by hand?)." ;;
            esac
        fi
    done
    id=$(cid "$API_SVC")
    if [ -n "$id" ]; then
        created=$(docker image inspect -f '{{.Created}}' "$(docker inspect -f '{{.Image}}' "$id")" 2>/dev/null)
        if [ -n "$created" ]; then
            age=$((($(date +%s) - $(date -d "$created" +%s)) / 86400))
            if [ "$age" -gt 30 ]; then
                warn "The app's images were built $age days ago. Their Debian security fixes only arrive with a new build: push to main (or re-run the latest run on main) about once a month."
            else
                ok "The app's images were built $age day(s) ago."
            fi
        fi
    fi

    local others
    others=$(docker ps -a --format '{{.Names}} ({{.Image}}, {{.Status}})' | grep -v '^habit-tracker-')
    [ -n "$others" ] && warn "Containers that aren't part of the app: $(oneline <<<"$others")"
    risky_containers
}

risky_containers() {
    local risky="" n priv net pid mounts caps
    while IFS='|' read -r n priv net pid mounts caps; do
        [ "$priv" = true ] && risky+="$n privileged; "
        [ "$net" = host ] && risky+="$n on the host network; "
        [ "$pid" = host ] && risky+="$n sees the host's processes; "
        [[ "$mounts" == *docker.sock* ]] && risky+="$n holds the Docker socket; "
        [[ -n "$caps" && "$caps" != "[]" && "$caps" != "<no value>" ]] && risky+="$n adds capabilities $caps; "
    done < <(docker ps -q | xargs -r docker inspect -f '{{.Name}}|{{.HostConfig.Privileged}}|{{.HostConfig.NetworkMode}}|{{.HostConfig.PidMode}}|{{range .Mounts}}{{.Source}},{{end}}|{{.HostConfig.CapAdd}}' 2>/dev/null)
    if [ -n "$risky" ]; then
        fail "Containers with root-level powers: $risky"
    else
        ok "No container is privileged, on the host network or holding the Docker socket."
    fi
}

# Blue/green leftovers: the other slot, or the single api/web from before.
app_slots() {
    local other running="" c
    [ "$API_SVC" = api ] && return 0
    other=$(other_slot "$1")
    for c in "api-$other" "web-$other" api web; do
        [ "$(docker inspect -f '{{.State.Running}}' "habit-tracker-$c-1" 2>/dev/null)" = true ] && running+=" $c"
    done
    if [ -n "$running" ]; then
        warn "Still running next to the live $1 slot:$running (left by an interrupted deploy?). The next deploy replaces them; to stop them now: cd ~/habit-tracker && docker compose --profile $other rm -sf$running"
    else
        ok "Only the live $1 slot runs (nothing left over from the other slot)."
    fi
}

# The API's detailed health check, alert channels, deploy scripts, secrets.
app_health_and_secrets() {
    local port=$1
    emit < <(curl -s --max-time 15 "http://127.0.0.1:$port/api/health/details" | python3 -c "$PY" health "$port")

    local channels=() missing=()
    if [ -n "$(env_value HABITS_DISCORD_WEBHOOK_URL)" ]; then channels+=(Discord); else missing+=(Discord); fi
    if [ -n "$(env_value HABITS_ALERT_EMAIL)" ]; then channels+=(email); else missing+=("email (HABITS_ALERT_EMAIL)"); fi
    if [ -n "$(env_value HABITS_SENTRY_DSN)" ]; then channels+=(Sentry); else missing+=("Sentry (HABITS_SENTRY_DSN)"); fi
    if [ ${#channels[@]} -eq 0 ]; then
        warn "The watchdog has no alert channel: problems only reach its log."
    else
        ok "Alerts and error reports go to: $(printf '%s\n' "${channels[@]}" | paste -sd',' - | sed 's/,/, /g')."
    fi
    [ ${#missing[@]} -gt 0 ] && info "Not set up: $(printf '%s\n' "${missing[@]}" | paste -sd',' - | sed 's/,/, /g') (deploy/README.md, Monitoring and alerts)."
    if [ "$(env_value HABITS_MAIL_PROVIDER)" = smtp ]; then
        ok "Email sending is set up (sign-up, password reset codes)."
    else
        warn "Email isn't set up: nobody can sign up or reset a password (deploy/README.md, Email)."
    fi

    if [ -d "$DEPLOY_LIB" ]; then
        local bad sum
        bad=$(find "$DEPLOY_LIB" \( ! -user root -o -perm /022 \) -print 2>/dev/null)
        # In deploy-install.sh's order; habits-switch-slot since blue/green deploys.
        local files=(habits-deploy remote-deploy.sh compose-policy.py backups.sh)
        [ -f "$DEPLOY_LIB/habits-switch-slot" ] && files+=(habits-switch-slot)
        sum=$(cd "$DEPLOY_LIB" && cat "${files[@]}" 2>/dev/null | sha256sum | cut -c1-12)
        if [ -n "$bad" ]; then
            fail "Deploy scripts that aren't root-only: $(paste -sd' ' - <<<"$bad")"
            fix "sudo bash deploy-install.sh (deploy/README.md, The deploy key)"
        else
            ok "Deploy scripts are root-owned and locked (checksum $sum..., as deploy-install.sh printed)."
        fi
        [ "$(readlink -f /usr/local/bin/habits-deploy)" = "$DEPLOY_LIB/habits-deploy" ] || fail "/usr/local/bin/habits-deploy doesn't point to the installed deploy script."
        if sudo test -f /etc/sudoers.d/habits-deploy; then
            local rules extra
            rules=$(sudo grep -vE '^[[:space:]]*(#|$)' /etc/sudoers.d/habits-deploy)
            extra=$(grep -vxE "[^ ]+ ALL=\(root\) NOPASSWD: ($DEPLOY_LIB/habits-switch-slot (blue|green|check)(, )?)+" <<<"$rules")
            if [ -n "$extra" ]; then
                fail "/etc/sudoers.d/habits-deploy allows more than switching the nginx slot: $(oneline <<<"$extra")"
                fix "sudo bash deploy-install.sh rewrites it (deploy/README.md, The deploy key)"
            else
                ok "The deploy may run only one thing as root: habits-switch-slot blue, green or check."
            fi
        fi
        if [ -f "$APP_DIR/backups.sh" ] && ! cmp -s "$DEPLOY_LIB/backups.sh" "$APP_DIR/backups.sh"; then
            # shellcheck disable=SC2088 # a path shown to the reader, not expanded
            warn "~/habit-tracker/backups.sh differs from the installed copy (each deploy copies it; was it edited?)."
        fi
    else
        warn "$DEPLOY_LIB is missing: GitHub's deploys can't run."
    fi

    local envf="$APP_DIR/.env" mode owner copies d dg
    if [ -f "$envf" ]; then
        read -r mode owner < <(stat -c '%a %U' "$envf")
        if [ "$mode" = 600 ] && [ "$owner" = "$USER" ]; then
            ok ".env is private (600, $owner)."
        else
            fail ".env has mode $mode and owner $owner (want 600 and $USER)."
            fix "chmod 600 $envf"
        fi
    else
        fail "$envf is missing."
    fi
    copies=$(find "$APP_DIR" "$HOME" -maxdepth 1 -type f \( -name '.env.*' -o -name '*.env' -o -name 'env-backup*' \) 2>/dev/null | grep -vxF "$envf")
    if [ -n "$copies" ]; then
        warn "Extra copies of secrets lying around: $(oneline <<<"$copies")"
        fix "Delete them once you don't need them: shred -u <file>"
    fi
    for d in "$APP_DIR"/postgres-before-restore-*; do
        [ -d "$d" ] && warn "A restore kept the old database in $d ($(du -sh "$d" 2>/dev/null | cut -f1)): a full copy of every account. Delete it once you're sure: rm -rf $d"
    done
    if have gh && timeout 15 gh auth status >/dev/null 2>&1; then
        warn "The GitHub CLI is logged in here. That login can push to main, which deploys. Log out: gh auth logout --hostname github.com"
    fi
    if [ -f "$HOME/.docker/config.json" ] && grep -q 'ghcr.io' "$HOME/.docker/config.json"; then
        warn "A ghcr.io login is stored in ~/.docker/config.json (deploys log out when they finish; this one stayed). Remove it: docker logout ghcr.io"
    fi
    dg=$(getent group docker | cut -d: -f4)
    if [ -n "$dg" ] && [ "$dg" != "$USER" ]; then warn "Members of the docker group (each one is effectively root): $dg"; fi
}

# ================================================================== 8. logs
section_logs() {
    local hours=$1 files=() own
    header "8. TRAFFIC, ATTACKS & APP ERRORS (last $hours h)"
    explain "nginx's access log shows password guessing, scanners probing for files, rate-limit hits and server errors; the containers' logs show crashes, slow requests and database trouble (bugs)."
    own=$(hostname -I 2>/dev/null)
    mapfile -t files < <(sudo find /var/log/nginx -maxdepth 2 -type f -name '*access*' -mmin "-$(((hours + 24) * 60))" 2>/dev/null)
    if [ ${#files[@]} -eq 0 ]; then
        warn "No nginx access log found for the last $hours h."
    else
        emit < <(sudo zcat -f "${files[@]}" 2>/dev/null | python3 -c "$PY" nginx "$hours" "$own" "$(habits && echo yes)")
    fi
    mapfile -t files < <(sudo find /var/log/nginx -maxdepth 2 -type f -name '*error*' -mmin "-$(((hours + 24) * 60))" 2>/dev/null)
    [ ${#files[@]} -gt 0 ] && emit < <(sudo zcat -f "${files[@]}" 2>/dev/null | python3 -c "$PY" nginx-error "$hours")

    if habits; then logs_habits "$hours"; else logs_apps "$hours"; fi
}

# The errors of whatever runs here in Docker and PM2.
logs_apps() {
    local hours=$1 n f
    if docker info >/dev/null 2>&1; then
        while read -r n; do
            [ -n "$n" ] || continue
            emit < <(docker logs --since "${hours}h" "$n" 2>&1 | python3 -c "$PY" weblog "$n" "docker logs --tail 100 $n")
        done < <(docker ps --format '{{.Names}}' | sort)
    fi
    # PM2 writes no times, so only say which error logs grew.
    while read -r f; do
        [ -n "$f" ] && info "PM2 wrote to $(basename "$f") in the last $hours h. Look: tail -n 50 $f"
    done < <(find "$HOME/.pm2/logs" -name '*error*.log' -size +0 -mmin "-$((hours * 60))" 2>/dev/null | sort)
}

logs_habits() {
    local hours=$1 id blog probs lastok
    docker info >/dev/null 2>&1 || return 0
    id=$(cid "$API_SVC")
    [ -n "$id" ] && emit < <(docker logs --since "${hours}h" "$id" 2>&1 | python3 -c "$PY" applog api)
    id=$(cid watchdog)
    [ -n "$id" ] && emit < <(docker logs --since "${hours}h" "$id" 2>&1 | python3 -c "$PY" applog watchdog)
    id=$(cid "$WEB_SVC")
    [ -n "$id" ] && emit < <(docker logs --since "${hours}h" "$id" 2>&1 | python3 -c "$PY" weblog "Web app" "cd ~/habit-tracker && docker compose logs --tail 100 $WEB_SVC")
    id=$(cid postgres)
    [ -n "$id" ] && emit < <(docker logs --since "${hours}h" "$id" 2>&1 | python3 -c "$PY" postgres)
    id=$(cid backup)
    if [ -n "$id" ]; then
        blog=$(docker logs --since "${hours}h" "$id" 2>&1)
        probs=$(grep -c 'PROBLEM:' <<<"$blog")
        lastok=$(grep 'OK: last good backup' <<<"$blog" | tail -n 1)
        if [ "$probs" -gt 0 ]; then
            warn "The backup container reported a problem in $probs round(s): $(grep 'PROBLEM:' <<<"$blog" | tail -n 1 | cut -c1-150)"
            fix "bash ~/habit-tracker/backups.sh status"
        elif [ -n "$lastok" ]; then
            ok "Backups: $(sed -E 's/.*(OK: )/\1/' <<<"$lastok" | cut -c1-120)"
        else
            info "No backup status lines in the last $hours h."
        fi
    fi
}

# ================================================================== baseline snapshot
# Writes what "normal" looks like into folder $1. Used by ./vps baseline and
# compared by every audit (section 9).
snapshot() {
    local d=$1
    getent passwd | awk -F: '{print $1 ":" $3 ":" $4 ":" $6 ":" $7}' | sort >"$d/users"
    getent group | awk -F: '$1 ~ /^(root|sudo|admin|wheel|adm|docker|shadow|disk|lxd|systemd-journal)$/ {print $1 ":" $4}' | sort >"$d/groups"
    {
        local f
        while IFS= read -r f; do
            printf '## %s %s\n' "$f" "$(sudo sha256sum "$f" | cut -c1-16)"
            sudo ssh-keygen -lf "$f" 2>/dev/null
        done < <(sudo find /root /home -maxdepth 3 -path '*/.ssh/*' \( -name authorized_keys -o -name authorized_keys2 \) -type f 2>/dev/null | sort)
    } >"$d/ssh_keys"
    sudo ss -H -tulnp 2>/dev/null | awk '{
        s = $7; names = ""; delete seen
        while (match(s, /\("[^"]+"/)) {
            n = substr(s, RSTART + 2, RLENGTH - 3)
            if (!(n in seen)) { seen[n] = 1; names = names (names == "" ? "" : ",") n }
            s = substr(s, RSTART + RLENGTH)
        }
        print $1, $5, names }' | sed -E 's/:(1800|1300)[01] /:\1x /' | sort -u >"$d/listening"
    sudo find / -xdev \( -path /proc -o -path /sys -o -path /var/lib/docker -o -path /var/lib/containerd -o -path /snap -o -path "$APP_DIR/postgres" \) -prune \
        -o -type f \( -perm -4000 -o -perm -2000 \) -print 2>/dev/null | sort >"$d/suid"
    sudo find /etc/crontab /etc/cron.d /etc/cron.hourly /etc/cron.daily /etc/cron.weekly /etc/cron.monthly /var/spool/cron/crontabs \
        -type f -exec sha256sum {} + 2>/dev/null | awk '{print substr($1, 1, 16), $2}' | sort -k2 >"$d/cron"
    {
        sudo find /etc/systemd/system /etc/systemd/user "$HOME/.config/systemd" -type l -printf '%p -> %l\n' 2>/dev/null
        sudo find /etc/systemd/system /etc/systemd/user "$HOME/.config/systemd" -type f -exec sha256sum {} + 2>/dev/null | awk '{print substr($1, 1, 16), $2}'
        systemctl list-unit-files --state=enabled --no-legend --no-pager 2>/dev/null | awk '{print "enabled", $1}'
    } | grep -vE 'snap-[^ /]*\.mount' | sort >"$d/systemd"
    # Root reads the files; the list is written as you, into your own folder.
    # shellcheck disable=SC2016,SC2024
    sudo sh -c '
        for f in /etc/ssh/sshd_config /etc/ssh/sshd_config.d/* /etc/ssh/sshrc /etc/sudoers /etc/sudoers.d/* /etc/pam.d/* \
                 /etc/ld.so.preload /etc/ld.so.conf /etc/ld.so.conf.d/* /etc/hosts /etc/environment \
                 /etc/profile /etc/profile.d/* /etc/bash.bashrc /root/.bashrc /root/.profile /root/.ssh/rc \
                 /etc/nginx/nginx.conf /etc/nginx/sites-enabled/* /etc/nginx/conf.d/* /etc/nginx/snippets/* \
                 /etc/fail2ban/jail.local /etc/fail2ban/jail.d/* /etc/docker/daemon.json /etc/default/ufw \
                 /etc/apt/sources.list /etc/apt/sources.list.d/* /usr/local/bin/* /usr/local/sbin/* \
                 /usr/local/lib/habits-deploy/* "$1/.bashrc" "$1/.profile" "$1/.ssh/rc"; do
            case "$f" in */habits-upstreams.conf | *.before-*) continue ;; esac  # switched by every deploy; old copies
            [ -f "$f" ] && printf "%s %s\n" "$(sha256sum <"$f" | cut -c1-16)" "$f"
        done' _ "$HOME" >"$d/configs"
    sudo ufw status 2>/dev/null | grep -E ' (ALLOW|LIMIT|DENY|REJECT)( IN)? ' | tr -s ' ' >"$d/firewall"
    apt-mark showmanual 2>/dev/null | sort >"$d/packages"
    docker ps --format '{{.Names}} {{.Image}}' 2>/dev/null | sed -E 's/:[^:/ ]+$//; s/-(blue|green)-([0-9]+) /-slot-\2 /' | sort >"$d/containers"
}

baseline_label() {
    case "$1" in
        users) echo "user accounts" ;;
        groups) echo "admin groups (sudo, docker, ...)" ;;
        ssh_keys) echo "SSH keys" ;;
        listening) echo "listening ports" ;;
        suid) echo "SUID/SGID programs (they run with extra rights)" ;;
        cron) echo "cron jobs" ;;
        systemd) echo "systemd services" ;;
        configs) echo "system config files and scripts" ;;
        firewall) echo "firewall rules" ;;
        packages) echo "manually installed packages" ;;
        containers) echo "running containers" ;;
        *) echo "$1" ;;
    esac
}

# Shows what differs between baseline folder $1 and snapshot $2 ($3: warn or info).
DRIFT_CHANGED=0
drift() {
    local f n d count
    DRIFT_CHANGED=0
    for f in "$2"/*; do
        n=$(basename "$f")
        d=$(diff -uN "$1/$n" "$f" 2>/dev/null | tail -n +3 | grep -E '^[-+]')
        [ -n "$d" ] || continue
        DRIFT_CHANGED=1
        if [ "${3:-info}" = warn ]; then warn "Changed since the baseline: $(baseline_label "$n")"; else info "Changed: $(baseline_label "$n")"; fi
        head -n 12 <<<"$d" | cut -c1-150 | indent
        count=$(wc -l <<<"$d")
        [ "$count" -gt 12 ] && printf '      ... and %d more line(s)\n' $((count - 12))
    done
}

# ================================================================== 9. compromise
section_compromise() {
    header "9. SIGNS OF COMPROMISE"
    explain "What intruders leave behind: programs running from /tmp, cryptominers, unknown cron jobs or services, changed system programs, LD_PRELOAD tricks, extra accounts, odd outgoing connections."
    local before=${#PROBLEMS[@]}
    info "Busiest processes right now:"
    ps -eo pid,user:12,pcpu,pmem,etime,comm --sort=-pcpu | awk 'NR == 1 || $NF != "ps"' | head -n 6 | indent

    local miners exes tmp_exe memfd deleted tmpbin
    miners=$(pgrep -a -i -f 'xmrig|kinsing|kdevtmpfsi|minerd|cpuminer|xmr-stak|nbminer|lolminer|stratum\+(tcp|ssl)|c3pool|nanopool|supportxmr' 2>/dev/null)
    if [ -n "$miners" ]; then
        fail "Cryptominer-like processes are running:"
        indent <<<"$miners"
    else
        ok "No known cryptominer processes."
    fi
    # shellcheck disable=SC2016
    exes=$(sudo sh -c 'for p in /proc/[0-9]*; do e=$(readlink "$p/exe" 2>/dev/null) && printf "%s %s\n" "${p#/proc/}" "$e"; done')
    tmp_exe=$(grep -E '^[0-9]+ (/tmp|/var/tmp|/dev/shm|/run/user)/' <<<"$exes")
    if [ -n "$tmp_exe" ]; then
        fail "Processes running from a temporary folder:"
        ps -o pid,user,etime,args -p "$(awk '{print $1}' <<<"$tmp_exe" | paste -sd, -)" | cut -c1-150 | indent
    else
        ok "No process runs from /tmp, /var/tmp or /dev/shm."
    fi
    memfd=$(grep -E '^[0-9]+ /memfd:' <<<"$exes" | grep -v 'runc')
    if [ -n "$memfd" ]; then
        warn "Processes running from memory only (no file on disk), a trick of fileless malware:"
        ps -o pid,user,etime,args -p "$(awk '{print $1}' <<<"$memfd" | paste -sd, -)" | cut -c1-150 | indent
    fi
    deleted=$(grep -E ' \(deleted\)$' <<<"$exes" | grep -vE ' (/tmp|/var/tmp|/dev/shm|/run/user|/memfd:)')
    if [ -n "$deleted" ]; then
        info "$(wc -l <<<"$deleted") process(es) run program files an update has since replaced (normal until they restart): $(awk '{print $2}' <<<"$deleted" | xargs -r -n1 basename | sort -u | paste -sd' ' -)"
    fi
    tmpbin=$(sudo find /tmp /var/tmp /dev/shm -xdev -type f -perm /111 2>/dev/null | head -n 10)
    if [ -n "$tmpbin" ]; then
        warn "Executable files in temporary folders (malware likes these places): $(oneline <<<"$tmpbin")"
    else
        ok "No executable files in /tmp, /var/tmp or /dev/shm."
    fi
    if [ -s /etc/ld.so.preload ]; then
        fail "/etc/ld.so.preload loads $(paste -sd' ' /etc/ld.so.preload) into every program: a classic rootkit trick."
    else
        ok "Nothing is force-loaded into every program (/etc/ld.so.preload)."
    fi

    local uid0 shells extra empty admins nopw
    uid0=$(awk -F: '$3 == 0 && $1 != "root" {print $1}' /etc/passwd | paste -sd' ' -)
    [ -n "$uid0" ] && fail "Accounts with root's powers (UID 0): $uid0"
    shells=$(awk -F: '$7 !~ /(nologin|false|sync|halt|shutdown)$/ {print $1}' /etc/passwd | paste -sd' ' -)
    extra=$(tr ' ' '\n' <<<"$shells" | grep -vxE "root|$USER" | paste -sd' ' -)
    if [ -n "$extra" ]; then
        warn "Accounts besides root and $USER that can log in: $extra. Lock any you don't use: sudo usermod -s /usr/sbin/nologin <name>"
    else
        ok "Only root and $USER have a login shell."
    fi
    empty=$(sudo awk -F: '$2 == "" {print $1}' /etc/shadow | paste -sd' ' -)
    [ -n "$empty" ] && fail "Accounts without a password: $empty"
    admins=$(getent group sudo admin wheel 2>/dev/null | cut -d: -f4 | tr ',' '\n' | grep -v '^$' | sort -u | grep -vx "$USER" | paste -sd' ' -)
    [ -n "$admins" ] && warn "Other users with sudo: $admins"
    # Not root's own rules, nor the deploy's rule for switching the nginx slot (section 7 checks that one).
    nopw=$(sudo grep -rhsE '^[^#]*NOPASSWD' /etc/sudoers /etc/sudoers.d | grep -vE '^[[:space:]]*root[[:space:]]' |
        grep -vxE "[^ ]+ ALL=\(root\) NOPASSWD: ($DEPLOY_LIB/habits-switch-slot (blue|green|check)(, )?)+")
    [ -n "$nopw" ] && warn "Passwordless sudo, so whoever gets that shell gets root without a password: $(tr -s ' \t' ' ' <<<"$nopw" | oneline)"

    local cronfiles=() susp recent crontabs units rc
    mapfile -t cronfiles < <(sudo find /etc/crontab /etc/cron.d /etc/cron.hourly /etc/cron.daily /etc/cron.weekly /etc/cron.monthly /var/spool/cron/crontabs -type f 2>/dev/null)
    if [ ${#cronfiles[@]} -gt 0 ]; then
        susp=$(sudo grep -sHnE '(curl|wget)[^#|]*\|[[:space:]]*(ba|da|z)?sh|base64[[:space:]]+(-d|--decode)|/dev/tcp/|/dev/shm/' "${cronfiles[@]}")
        if [ -n "$susp" ]; then
            fail "$(wc -l <<<"$susp") cron line(s) download and run code, or hide it ($(cut -d: -f1 <<<"$susp" | sort -u | oneline 120)):"
            cut -c1-150 <<<"$susp" | indent
        else
            ok "No suspicious cron jobs."
        fi
        recent=$(sudo find "${cronfiles[@]}" -mtime -7 2>/dev/null | paste -sd' ' -)
        [ -n "$recent" ] && info "Cron files changed in the last 7 days: $recent"
    fi
    crontabs=$(sudo ls /var/spool/cron/crontabs 2>/dev/null | paste -sd' ' -)
    [ -n "$crontabs" ] && info "Personal crontabs: $crontabs (see them with: sudo crontab -l -u <name>)"
    units=$(sudo grep -rsHE '^Exec(Start|StartPre|StartPost|Stop)=.*((curl|wget)[^#]*\|[[:space:]]*(ba)?sh|base64[[:space:]]+-d|/dev/tcp/|/tmp/|/dev/shm/)' /etc/systemd/system /etc/systemd/user "$HOME/.config/systemd")
    if [ -n "$units" ]; then
        fail "systemd services that run code from temporary folders or straight from the internet:"
        cut -c1-150 <<<"$units" | indent
    else
        ok "No suspicious systemd services."
    fi
    recent=$(sudo find /etc/systemd/system /etc/systemd/user "$HOME/.config/systemd" -type f -mtime -14 2>/dev/null | paste -sd' ' -)
    [ -n "$recent" ] && info "systemd unit files changed in the last 14 days: $recent"
    rc=$(sudo grep -sHnE '(curl|wget)[^#|]*\|[[:space:]]*(ba)?sh|/dev/tcp/|base64[[:space:]]+(-d|--decode)|LD_PRELOAD=' \
        "$HOME/.bashrc" "$HOME/.profile" "$HOME/.bash_profile" "$HOME/.bash_login" /root/.bashrc /root/.profile \
        /etc/profile /etc/bash.bashrc /etc/environment /etc/profile.d/*.sh)
    if [ -n "$rc" ]; then
        warn "Login scripts that run downloaded or hidden code:"
        cut -c1-150 <<<"$rc" | indent
    fi

    local pkgs=() p bad
    for p in openssh-server openssh-client openssh-sftp-server sudo passwd login util-linux coreutils procps iproute2 findutils grep sed bash \
        systemd libc-bin libpam-modules libpam-runtime cron nginx nginx-core nginx-common docker-ce containerd.io; do
        [[ "$(dpkg-query -W -f='${Status}' "$p" 2>/dev/null)" == *"ok installed"* ]] && pkgs+=("$p")
    done
    bad=$(sudo dpkg --verify "${pkgs[@]}" 2>/dev/null | awk '($1 ~ /^..5/ && $2 != "c") || ($1 == "missing" && $NF ~ /^\/(usr\/)?(s?bin|lib)\//) {print $NF}')
    if [ -n "$bad" ]; then
        fail "System programs differ from what Ubuntu shipped (replaced or tampered with):"
        indent <<<"$bad"
        fix "sudo apt install --reinstall <package> (dpkg -S <file> names it); if they change again, treat the server as compromised"
    else
        ok "Core system programs match Ubuntu's checksums (${#pkgs[@]} packages: SSH, sudo, PAM, coreutils, nginx, Docker...)."
    fi

    local conns flagged
    conns=$(sudo ss -H -tnp state established 2>/dev/null | awk -v sp="$SSH_PORT" '{
            lp = $3; sub(/.*:/, "", lp); pp = $4; sub(/.*:/, "", pp)
            pa = $4; sub(/:[^:]*$/, "", pa); gsub(/[\[\]]/, "", pa)
            if (pa ~ /^(127\.|::1$|::ffff:127\.)/ || lp == "80" || lp == "443" || lp == sp) next
            name = $5; sub(/^users:\(\("/, "", name); sub(/".*/, "", name)
            print name, pa ":" pp }' | sort | uniq -c | sort -rn)
    flagged=$(awk '{n = split($3, a, ":"); p = a[n]} p ~ /^(3333|4444|5555|6666|7777|8888|9999|14433|14444|45560|45700|6667|1080|9050)$/' <<<"$conns")
    if [ -n "$flagged" ]; then
        fail "Outgoing connections to ports used by miners, IRC bots or proxies:"
        indent <<<"$flagged"
    elif [ -n "$conns" ]; then
        info "Outgoing connections of the server itself (the containers' own traffic isn't shown):"
        head -n 8 <<<"$conns" | indent
    else
        ok "No outgoing connections from the server itself right now."
    fi

    if pgrep -f 'Runner\.Listener' >/dev/null || systemctl list-unit-files --no-legend 'actions.runner*' 2>/dev/null | grep . >/dev/null; then
        warn "A GitHub runner is installed or running here. Whatever GitHub hands it runs on this server."
        fix "./vps retire-runner"
    fi

    if [ -f "$BASE_DIR/taken" ]; then
        TMP_DIR=$(mktemp -d)
        snapshot "$TMP_DIR"
        drift "$BASE_DIR" "$TMP_DIR" warn
        if [ "$DRIFT_CHANGED" = 0 ]; then
            ok "Nothing changed since the baseline of $(cat "$BASE_DIR/taken") (users, keys, ports, SUID programs, cron, services, configs)."
        else
            fix "If these were your own changes (an update, a new key, deploy-install.sh, nginx-install.sh), accept them: ./vps baseline"
        fi
        rm -rf "$TMP_DIR"
        TMP_DIR=""
    else
        warn "No baseline yet, so new keys, users, ports, cron jobs or services can't be spotted. Run ./vps baseline once while the server is known to be fine."
    fi

    if [ ${#PROBLEMS[@]} -gt "$before" ]; then
        printf '%s  If this looks like an intrusion, do not just delete things: stop the server in the hosting panel (or take a snapshot first), rebuild on a fresh server from your backups%s, and change every secret.%s\n' "$RED" "$(habits && echo ' (deploy/README.md, "After losing the server")')" "$NC"
    fi
}

# ================================================================== 10. kernel
section_kernel() {
    header "10. KERNEL & DOCKER HARDENING"
    explain "Defaults that make exploits harder. Ubuntu ships most of them; a different value usually means something loosened it."
    if [ "$(cat /sys/module/apparmor/parameters/enabled 2>/dev/null)" = Y ]; then
        ok "AppArmor is on."
    else
        warn "AppArmor is off, so Docker's default container profile isn't applied."
    fi
    local key op want val loose=()
    while read -r key op want; do
        val=$(sysctl -n "$key" 2>/dev/null) || continue
        case "$op" in
            eq) [ "$val" = "$want" ] || loose+=("$key=$val (want $want)") ;;
            ge) [ "$val" -ge "$want" ] 2>/dev/null || loose+=("$key=$val (want $want or more)") ;;
        esac
    done <<'EOF'
kernel.randomize_va_space eq 2
fs.protected_symlinks eq 1
fs.protected_hardlinks eq 1
fs.protected_regular ge 1
fs.protected_fifos ge 1
kernel.kptr_restrict ge 1
kernel.dmesg_restrict eq 1
kernel.yama.ptrace_scope ge 1
kernel.unprivileged_bpf_disabled ge 1
net.ipv4.tcp_syncookies eq 1
net.ipv4.conf.all.accept_source_route eq 0
net.ipv4.conf.all.rp_filter ge 1
net.ipv4.icmp_echo_ignore_broadcasts eq 1
EOF
    if [ ${#loose[@]} -eq 0 ]; then
        ok "Kernel hardening settings are at safe values."
    else
        warn "Loosened kernel settings: ${loose[*]}"
        fix "./vps secure sets the network ones (net.*). For others, put the wanted value in /etc/sysctl.d/99-hardening.conf, then: sudo sysctl --system"
    fi
    [ "$(sysctl -n net.ipv4.conf.all.accept_redirects 2>/dev/null)" = 1 ] && info "ICMP redirects are accepted (net.ipv4.conf.all.accept_redirects=1): ./vps secure turns that off."
    if docker info >/dev/null 2>&1; then
        local so
        so=$(docker info --format '{{join .SecurityOptions " "}}' 2>/dev/null)
        if grep -q seccomp <<<"$so"; then
            ok "Docker confines containers ($(grep -oE 'apparmor|seccomp|userns|rootless|selinux' <<<"$so" | sort -u | paste -sd', ' -)); Docker $(docker version --format '{{.Server.Version}}' 2>/dev/null)."
        else
            warn "Docker runs containers without seccomp."
        fi
    fi
}

# ================================================================== summary
print_summary() {
    local p
    header "SUMMARY"
    if [ ${#PROBLEMS[@]} -eq 0 ] && [ ${#WARNINGS[@]} -eq 0 ]; then
        ok "Everything checked out."
        STATUS=0
        return
    fi
    if [ ${#PROBLEMS[@]} -gt 0 ]; then
        printf '%s  %d problem(s), fix these first:%s\n' "$RED$BOLD" "${#PROBLEMS[@]}" "$NC"
        for p in "${PROBLEMS[@]}"; do printf '%s    ✗ %s%s\n' "$RED" "$p" "$NC"; done
    fi
    if [ ${#WARNINGS[@]} -gt 0 ]; then
        printf '%s  %d warning(s):%s\n' "$YELLOW$BOLD" "${#WARNINGS[@]}" "$NC"
        for p in "${WARNINGS[@]}"; do printf '%s    ! %s%s\n' "$YELLOW" "$p" "$NC"; done
    fi
    STATUS=1
    [ ${#PROBLEMS[@]} -gt 0 ] && STATUS=2
}

# ================================================================== commands
cmd_audit() {
    need_user
    printf '%sRead-only audit of %s, %s%s\n' "$CYAN$BOLD" "$(hostname)" "$(date '+%d %b %Y %H:%M %Z')" "$NC"
    section_system
    section_resources
    section_network
    section_ssh
    section_fail2ban
    section_web
    if habits; then section_app; else section_apps; fi
    section_logs "$LOG_HOURS"
    section_compromise
    section_kernel
    print_summary
    printf '\n%sAudit finished in %d s.%s\n' "$DIM" "$SECONDS" "$NC"
}

cmd_logs() {
    need_user
    section_logs "$LOG_HOURS"
    print_summary
}

cmd_baseline() {
    need_user
    printf '%sRecording what this server looks like now (up to a minute)...%s\n' "$CYAN" "$NC"
    TMP_DIR=$(mktemp -d)
    snapshot "$TMP_DIR"
    if [ -f "$BASE_DIR/taken" ]; then
        drift "$BASE_DIR" "$TMP_DIR" info
        if [ "$DRIFT_CHANGED" = 0 ]; then
            ok "Nothing changed since the baseline of $(cat "$BASE_DIR/taken"); kept it."
            return 0
        fi
        if ! confirm "Accept these changes as the new normal?"; then
            info "Kept the old baseline."
            STATUS=1
            return 1
        fi
    fi
    rm -rf "$BASE_DIR"
    mkdir -m 700 "$BASE_DIR"
    cp -p "$TMP_DIR"/* "$BASE_DIR"/
    date -u '+%d %b %Y %H:%M UTC' >"$BASE_DIR/taken"
    ok "Baseline saved in $BASE_DIR: $(wc -l <"$BASE_DIR/users") accounts, $(grep -c '^##' "$BASE_DIR/ssh_keys") authorized_keys file(s), $(wc -l <"$BASE_DIR/listening") listening sockets, $(wc -l <"$BASE_DIR/suid") SUID programs, $(wc -l <"$BASE_DIR/configs") config files."
    info "Every ./vps audit now compares against it (section 9)."
}

cmd_update() {
    need_user
    printf '%sMaintenance of %s, %s%s\n' "$CYAN$BOLD" "$(hostname)" "$(date '+%d %b %Y %H:%M %Z')" "$NC"
    local port up engine engine_ok=yes left rest=() inuse
    local apt_opts=(-y -q -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold)
    port=""
    if habits; then port=$(live_api_port); fi

    header "1/5 UBUNTU PACKAGES (security fixes, kernels)"
    explain "Installs updates including new kernels and keeps your own edits of config files (sshd, nginx...). A Docker engine update restarts every container, so it asks first."
    if ! sudo apt-get update -q; then
        fail "apt-get update failed."
        fix "Check the network and DNS, then: sudo apt-get update"
        print_summary
        return
    fi
    up=$(apt list --upgradable 2>/dev/null | awk -F/ 'NR > 1 && NF > 1 {print $1}')
    if [ -z "$up" ]; then
        ok "Everything is up to date."
    else
        info "$(wc -l <<<"$up") package(s) to update:"
        paste -sd' ' - <<<"$up" | fold -s -w 88 | indent
        engine=$(grep -xE 'docker-ce|containerd\.io|docker\.io|containerd' <<<"$up")
        if [ -n "$engine" ]; then
            warn "This includes the Docker engine ($(paste -sd' ' - <<<"$engine")): every container restarts, so the sites are down for about a minute."
            confirm "Update the Docker engine now?" || engine_ok=no
        fi
        if [ "$engine_ok" = yes ]; then
            if sudo env DEBIAN_FRONTEND=noninteractive apt-get "${apt_opts[@]}" --with-new-pkgs upgrade; then ok "Packages updated."; else fail "apt-get upgrade failed."; fix "sudo dpkg --configure -a; sudo apt-get -f install"; fi
        else
            mapfile -t rest < <(grep -vxE 'docker-ce|docker-ce-cli|containerd\.io|docker\.io|containerd|docker-buildx-plugin|docker-compose-plugin|docker-ce-rootless-extras' <<<"$up")
            if [ ${#rest[@]} -gt 0 ]; then
                if sudo env DEBIAN_FRONTEND=noninteractive apt-get "${apt_opts[@]}" install --only-upgrade "${rest[@]}"; then ok "Packages updated (Docker left alone)."; else fail "apt-get failed."; fix "sudo dpkg --configure -a; sudo apt-get -f install"; fi
            fi
            info "The Docker engine stays as it is; run ./vps update again at a quiet time."
        fi
        sudo env DEBIAN_FRONTEND=noninteractive apt-get -y -q autoremove >/dev/null && sudo apt-get -q autoclean >/dev/null && ok "Removed packages nothing needs any more (old kernels included)."
        left=$(apt list --upgradable 2>/dev/null | awk -F/ 'NR > 1 && NF > 1 {print $1}' | paste -sd' ' -)
        [ -n "$left" ] && info "Not updated yet: $left (held back, or 'phased': Ubuntu hands some updates to a share of machines at a time)."
    fi

    header "2/5 CERTIFICATES"
    explain "certbot renews a certificate when it's within 30 days of expiry and skips the others."
    if ! have certbot; then
        if habits; then fail "certbot isn't installed."; else info "No certbot here."; fi
    elif sudo certbot renew -q; then
        ok "Certificates checked (renewed if due)."
    else
        fail "certbot renew failed."
        fix "sudo certbot renew --dry-run; sudo tail -n 50 /var/log/letsencrypt/letsencrypt.log"
    fi

    header "3/5 NGINX"
    explain "Tests the config before reloading, so a bad file never takes the site down; the reload also picks up renewed certificates."
    if ! have nginx; then
        info "No nginx here."
    elif sudo nginx -t -q 2>/dev/null; then
        if sudo systemctl reload nginx; then ok "nginx's config is valid; reloaded."; else fail "nginx didn't reload."; fi
    else
        fail "nginx's config test failed: not reloaded, the site keeps its current config."
        fix "sudo nginx -t"
    fi

    header "4/5 DOCKER IMAGES & PM2"
    update_docker
    update_pm2

    header "5/5 AFTER THE UPDATE"
    after_update "$port"
    if [ -f /var/run/reboot-required ]; then
        warn "A reboot is needed to finish the update (new kernel or core library)."
        [ -f /var/run/reboot-required.pkgs ] && sort -u /var/run/reboot-required.pkgs | indent
        fix "$(reboot_command) at a quiet time (the containers start again by themselves), then: ./vps audit"
    else
        ok "No reboot needed."
    fi
    info "If the next audit lists changes this update made (section 9), accept them with: ./vps baseline"
    print_summary
}

update_docker() {
    docker info >/dev/null 2>&1 || { info "No Docker here."; return; }
    local cache unused
    docker image prune -f >/dev/null 2>&1 && ok "Removed unused untagged images."
    if habits; then
        explain "Each deploy pulls three new images (api, web, postgres) and leaves the old ones. The running version and the two before it stay for a manual rollback (deploy/README.md, Day to day); everything older or foreign is offered for removal."
        old_versions
        foreign_images
        # GitHub builds the images, so nothing here needs a build cache.
        cache=$(docker system df --format '{{.Type}}|{{.Size}}' 2>/dev/null | sed -n 's/^Build Cache|//p')
        if [ -n "$cache" ] && [ "$cache" != 0B ]; then
            if confirm "Remove the build cache ($cache)? Nothing is built on this server."; then
                if docker builder prune -af >/dev/null 2>&1; then ok "Removed the build cache."; else warn "The build cache couldn't be removed."; fi
            fi
        fi
    else
        explain "Removes what a week of builds left behind. Images and what the running sites need stay."
        if docker builder prune --filter until=168h -f >/dev/null 2>&1; then ok "Removed build leftovers older than a week."; fi
    fi
    unused=$(docker volume ls -qf dangling=true 2>/dev/null | wc -l)
    if [ "$unused" -gt 0 ]; then info "$unused Docker volume(s) belong to no container. They may hold data, so this script leaves them alone: docker volume ls -f dangling=true"; fi
    docker system df 2>/dev/null | indent
}

# Images on Habits Pen's server that aren't the app's and that no container uses:
# those of a runner, or from before the project's name changed.
foreign_images() {
    local inuse refs=() r
    inuse=$(docker ps -a --format '{{.Image}}')
    while read -r r; do
        case "$r" in "" | *"<none>"* | "$IMAGES"-*) continue ;; esac
        grep -qxF "$r" <<<"$inuse" || refs+=("$r")
    done < <(docker images --format '{{.Repository}}:{{.Tag}}' | sort -u)
    if [ ${#refs[@]} -eq 0 ]; then
        ok "No foreign images."
        return
    fi
    info "${#refs[@]} image(s) aren't the app's of today, and no container uses them:"
    printf '%s\n' "${refs[@]}" | sed 's/:[^:]*$//' | sort | uniq -c | sort -rn | head -n 15 | indent
    if confirm "Remove these ${#refs[@]} images?"; then
        if docker rmi "${refs[@]}" >/dev/null 2>&1; then ok "Removed ${#refs[@]} foreign images."; else warn "Some foreign images couldn't be removed (still in use?)."; fi
    else
        info "Kept them."
    fi
}

old_versions() {
    local current t n=0 keep=() old=() refs=() r
    current=$(env_value IMAGE_TAG)
    if [ -z "$current" ]; then
        info "IMAGE_TAG is empty in .env (no deploy yet?): leaving the app's images alone."
    else
        while IFS= read -r t; do
            [ "$t" = "$current" ] && continue
            if [ "$n" -lt 2 ]; then
                keep+=("$t")
                n=$((n + 1))
            else
                old+=("$t")
            fi
        done < <(docker images --format '{{.CreatedAt}}|{{.Tag}}' "$IMAGES-api" 2>/dev/null | sort -r | cut -d'|' -f2 | grep -vx '<none>' | awk '!seen[$0]++')
        info "Running: $current. Kept for a rollback: ${keep[*]:-none}."
        if [ ${#old[@]} -eq 0 ]; then
            ok "No older app versions to remove."
        else
            # PostgreSQL and the backup container may still run an older version's
            # image (deploys leave them running when it didn't change): keep those.
            inuse=$(docker ps -a --format '{{.Image}}')
            for t in "${old[@]}"; do
                for r in api web postgres; do
                    grep -qxF "$IMAGES-$r:$t" <<<"$inuse" && continue
                    docker image inspect "$IMAGES-$r:$t" >/dev/null 2>&1 && refs+=("$IMAGES-$r:$t")
                done
            done
            info "Older versions: ${old[*]} (${#refs[@]} images not in use)."
            if [ ${#refs[@]} -eq 0 ]; then
                ok "Nothing to remove: the older versions' images that are left are still in use."
            elif confirm "Remove these ${#refs[@]} old images?"; then
                if docker rmi "${refs[@]}" >/dev/null; then ok "Removed ${#refs[@]} old images."; else warn "Some old images couldn't be removed (still in use?)."; fi
            else
                info "Kept them."
            fi
        fi
    fi
}

update_pm2() {
    find_pm2 || return 0
    local now new
    now=$(pm2 -v 2>/dev/null | tail -n 1)
    new=$(npm view pm2 version 2>/dev/null | tail -n 1)
    if [ -z "$new" ] || [ "$now" = "$new" ]; then
        ok "PM2 ${now:-?} is the newest."
        return
    fi
    if ! confirm "Update PM2 from $now to $new? Its sites restart, a few seconds each."; then
        info "PM2 stays at $now ($new is out)."
        return
    fi
    if npm install -g "pm2@$new" --silent >/dev/null 2>&1 && pm2 update >/dev/null 2>&1 && pm2 save >/dev/null 2>&1; then
        ok "PM2 updated to $new."
    else
        fail "Updating PM2 failed."
        fix "npm install -g pm2@$new && pm2 update && pm2 save"
    fi
}

after_update() { # the port of Habits Pen's API, on its server
    if ! habits; then
        sleep 5
        if docker info >/dev/null 2>&1; then any_containers; fi
        pm2_apps
        return
    fi
    for _ in $(seq 1 30); do
        curl -fsS --max-time 5 "http://127.0.0.1:$1/api/health" >/dev/null 2>&1 && break
        sleep 3
    done
    if curl -fsS --max-time 5 "http://127.0.0.1:$1/api/health" >/dev/null 2>&1; then
        ok "The app answers."
    else
        fail "The app doesn't answer on 127.0.0.1:$1."
        fix "cd ~/habit-tracker && docker compose ps && docker compose up -d"
    fi
}

cmd_secure() {
    need_user
    as_root secure || exit 1
    section_network
    section_ssh
    section_fail2ban
    print_summary
    printf '\n%sNow open a SECOND window and log in, before you close this one.%s\n' "$BOLD" "$NC"
}

usage() {
    cat <<'EOF'
Usage: ./vps COMMAND
  audit [--hours N]  look at everything, change nothing
  logs [HOURS]       only the attacks and errors (default: the last 24 hours)
  keys               who can log in, and with which key
  update [--yes]     updates, certificates, nginx, old Docker images, PM2 (asks first)
  baseline           record what normal looks like, so audits show what changed
  secure             repair SSH, firewall, fail2ban and automatic updates
  remove-key NAME    remove one of your old SSH keys
  retire-runner      stop a GitHub runner for good
EOF
    exit 2
}

# ================================================================== securing (as root)
# These functions change the server. They run in a second copy of this script
# that sudo starts (see as_root), and stop at the first error.
SSHD_CONF=/etc/ssh/sshd_config.d/00-vps-secure.conf # sshd keeps the first value it reads
JAIL_CONF=/etc/fail2ban/jail.d/zz-vps-secure.local  # fail2ban keeps the last one
SYSCTL_CONF=/etc/sysctl.d/99-vps-secure.conf
RUNNER=github-runner
TEST_ADDRESS=192.0.2.1 # reserved for examples: nobody has it
OWNER="${SUDO_USER:-}"

SSHD_WANTED="PermitRootLogin no
PasswordAuthentication no
KbdInteractiveAuthentication no
PermitEmptyPasswords no
PubkeyAuthentication yes
MaxAuthTries 3
LoginGraceTime 30
X11Forwarding no
AllowAgentForwarding no"
# rp_filter 2 (loose) keeps Docker's networks working.
SYSCTL_WANTED="net.ipv4.tcp_syncookies = 1
net.ipv4.conf.all.rp_filter = 2
net.ipv4.conf.default.rp_filter = 2
net.ipv4.conf.all.accept_redirects = 0
net.ipv4.conf.default.accept_redirects = 0
net.ipv6.conf.all.accept_redirects = 0
net.ipv6.conf.default.accept_redirects = 0
net.ipv4.conf.all.send_redirects = 0
net.ipv4.conf.default.send_redirects = 0
net.ipv4.conf.all.accept_source_route = 0
net.ipv6.conf.all.accept_source_route = 0"

stop() { printf '\n%sSTOPPED: %s%s\n' "$RED" "$*" "$NC" >&2; exit 1; }
# grep -q stops reading at the first match, which pipefail then calls a failure
# of the program before it. So searches after a pipe read to the end.
finds() { grep "$@" >/dev/null; }

# The ports SSH really answers on. Loopback ones are tunnels, not SSH itself.
ssh_ports() {
    local ports
    ports="$(ss -Hltnp | awk '/"sshd"/ && $4 !~ /^(127\.|\[::1\])/ {sub(/.*:/, "", $4); print $4}' | sort -nu)"
    if [ -z "$ports" ] && systemctl is-active -q ssh.socket 2>/dev/null; then
        ports="$(systemctl show ssh.socket -p Listen | grep -oE '[0-9]+ \(Stream\)' | cut -d' ' -f1 | sort -nu)"
    fi
    [ -n "$ports" ] || ports="$(sshd_now | awk '$1 == "port" {print $2}' | sort -nu)"
    printf '%s' "$ports"
}
sshd_now() { mkdir -p /run/sshd; sshd -T -C "user=$OWNER,host=example.com,addr=$TEST_ADDRESS" 2>/dev/null; }

# "file|kind|fingerprint|name" for each key of a user; kind: shell or limited.
keys_of() {
    local home file line print kind
    home="$(getent passwd "$1" | cut -d: -f6)"
    for file in "$home/.ssh/authorized_keys" "$home/.ssh/authorized_keys2"; do
        [ -f "$file" ] || continue
        while IFS= read -r line || [ -n "$line" ]; do
            print="$(ssh-keygen -lf - <<<"$line" 2>/dev/null)" || continue
            case "$line" in *command=*) kind=limited ;; *) kind=shell ;; esac
            printf '%s|%s|%s|%s\n' "$file" "$kind" "$(cut -d' ' -f2 <<<"$print")" \
                "$(cut -d' ' -f3- <<<"$print" | tr -d '\r' | sed -E 's/ \([A-Z0-9-]+\)$//')"
        done <"$file"
    done
}
logged_in_with() { # user, fingerprint: when it last did, in the last 30 days
    journalctl -t sshd -t sshd-session --since -30d --no-pager -o short-iso 2>/dev/null |
        grep -F "Accepted publickey for $1 " | grep -F -- "$2" | tail -1 | cut -c1-16
}
# The key that the login running this script used: the only proof that its owner
# really holds it. A key that logged in some time ago may be anyone's.
session_key() {
    [ -n "${VPS_SESSION:-}" ] || return 0
    journalctl -t sshd -t sshd-session --no-pager -o cat 2>/dev/null |
        grep -F "Accepted publickey for $OWNER from $VPS_SESSION " | tail -1 | grep -oE 'SHA256:[^ ]+' || true
}
# "name" of the owner's key in use now, if it opens a shell; else empty.
key_in_use() {
    local now kind print name
    now="$(session_key)"
    [ -n "$now" ] || return 0
    while IFS='|' read -r _ kind print name; do
        if [ "$kind" = shell ] && [ "$print" = "$now" ]; then printf '%s|%s' "$print" "$name"; return; fi
    done < <(keys_of "$OWNER")
}

root_keys() {
    local user kind print name last now mark
    now="$(session_key)"
    header "WHO CAN LOG IN, AND WITH WHICH KEY"
    while read -r user; do
        while IFS='|' read -r _ kind print name; do
            [ -n "$kind" ] || continue
            last="$(logged_in_with "$user" "$print")" || true
            if [ "$kind" = shell ]; then kind="opens a shell"; else kind="may only run its one command"; fi
            mark=""
            if [ "$user" = "$OWNER" ] && [ "$print" = "$now" ]; then mark=" (you are logged in with it now)"; fi
            info "$user: '$name' $kind; last used: ${last:-not in 30 days}$mark; $print"
        done < <(keys_of "$user")
    done < <(awk -F: '$7 !~ /(nologin|false|sync)$/ {print $1}' /etc/passwd)
}

install_missing() {
    local package missing=()
    for package in ufw fail2ban unattended-upgrades python3-systemd; do
        dpkg -s "$package" >/dev/null 2>&1 || missing+=("$package")
    done
    [ "${#missing[@]}" = 0 ] && return
    info "Installing ${missing[*]}"
    apt-get update -qq
    DEBIAN_FRONTEND=noninteractive apt-get install -y -qq "${missing[@]}" >/dev/null
}

secure_firewall() { # adds what is missing, and never removes a rule of yours
    local port
    for port in "$@"; do ufw allow "$port/tcp" >/dev/null; done
    if ! ufw status | finds '^Status: active'; then
        for port in 80 443; do
            if ss -Hltn "sport = :$port" | finds .; then ufw allow "$port/tcp" >/dev/null; fi
        done
    fi
    ufw default deny incoming >/dev/null
    ufw default allow outgoing >/dev/null
    ufw --force enable >/dev/null
    ok "The firewall is on and lets SSH in on port $*."
}

secure_ssh() {
    local before="" key value now
    [ ! -f "$SSHD_CONF" ] || before="$(cat "$SSHD_CONF")"
    printf '# Written by the vps script (./vps secure)\n%s\n' "$SSHD_WANTED" >"$SSHD_CONF"
    undo() {
        if [ -n "$before" ]; then printf '%s\n' "$before" >"$SSHD_CONF"; else rm -f "$SSHD_CONF"; fi
        stop "$1. SSH was left as it was"
    }
    mkdir -p /run/sshd
    sshd -t || undo "sshd refuses the new settings"
    now="$(sshd_now)" || undo "sshd can't show its settings"
    while read -r key value; do
        grep -qix -- "$key $value" <<<"$now" || undo "another file sets $key (look in /etc/ssh)"
    done <<<"$SSHD_WANTED"
    systemctl try-reload-or-restart ssh
    ok "SSH takes keys only, and never root."
}

secure_fail2ban() { # its SSH ports
    local ports try rules="" port
    ports="$(paste -sd, <<<"$(printf '%s\n' "$@")")"
    cat >"$JAIL_CONF" <<JAIL
# Written by the vps script (./vps secure)
[sshd]
enabled = true
backend = systemd
port = $ports
findtime = 10m
maxretry = 5
bantime = 1h

# Banned three times in a day: a week, on every port. fail2ban writes its bans
# to a file, so this jail must read that file and not the journal.
[recidive]
enabled = true
backend = polling
logpath = /var/log/fail2ban.log
banaction = %(banaction_allports)s
findtime = 1d
maxretry = 3
bantime = 1w
JAIL
    touch /var/log/fail2ban.log
    fail2ban-client -t >/dev/null 2>&1 || stop "fail2ban refuses its settings (look at $JAIL_CONF)"
    systemctl enable -q fail2ban
    systemctl restart fail2ban
    for try in $(seq 1 60); do
        fail2ban-client status recidive >/dev/null 2>&1 && break
        [ "$try" -lt 60 ] || stop "fail2ban doesn't start (journalctl -u fail2ban)"
        sleep 0.5
    done
    # The proof: ban an address nobody has, and look for it in the firewall.
    fail2ban-client set sshd banip "$TEST_ADDRESS" >/dev/null
    for try in $(seq 1 40); do
        rules="$( (nft list ruleset; iptables-save) 2>/dev/null)" || true
        grep -qF "$TEST_ADDRESS" <<<"$rules" && break
        sleep 0.25
    done
    fail2ban-client set sshd unbanip "$TEST_ADDRESS" >/dev/null
    grep -qF "$TEST_ADDRESS" <<<"$rules" || stop "fail2ban runs, but a ban doesn't reach the firewall"
    for port in "$@"; do
        grep -E 'dports? ' <<<"$rules" | grep -E 'sshd' | finds -wF "$port" ||
            stop "fail2ban's bans don't cover the SSH port $port"
    done
    ok "Tried a ban: it reaches the firewall, on port $ports."
}

root_secure() {
    local ports
    header "SECURING THIS SERVER"
    mapfile -t ports < <(ssh_ports)
    [ -n "${ports[0]:-}" ] || stop "can't find the port SSH answers on"
    [ -n "$(key_in_use)" ] || stop "you aren't logged in with a key that ~/.ssh/authorized_keys lists now, so you could lock yourself out. Log in with your key, then try again"
    install_missing
    secure_firewall "${ports[@]}"
    secure_ssh
    printf '# Written by the vps script (./vps secure)\n%s\n' "$SYSCTL_WANTED" >"$SYSCTL_CONF"
    sysctl -q -p "$SYSCTL_CONF"
    ok "The kernel's network settings are safe."
    printf 'APT::Periodic::Update-Package-Lists "1";\nAPT::Periodic::Unattended-Upgrade "1";\n' >/etc/apt/apt.conf.d/20auto-upgrades
    ok "Security updates install themselves."
    secure_fail2ban "${ports[@]}"
}

root_remove_key() {
    local wanted="${1:-}" file kind print name found="" files=() using line own copy
    [ -n "$wanted" ] || stop "name the key: ./vps remove-key NAME (see: ./vps keys)"
    while IFS='|' read -r file kind print name; do
        [ "$wanted" = "$name" ] || [ "$wanted" = "$print" ] || continue
        [ -z "$found" ] || [ "$found" = "$print" ] || stop "several keys are called '$wanted'; give the SHA256:... one"
        [ "$kind" = shell ] || [ "$wanted" = "$print" ] ||
            stop "'$name' may only run one command (GitHub's deploys use it). To remove it all the same, give its SHA256:... one"
        found="$print"
        files+=("$file")
    done < <(keys_of "$OWNER")
    [ -n "$found" ] || stop "$OWNER has no key '$wanted'"
    using="$(key_in_use)"
    [ -n "$using" ] || stop "you aren't logged in with a key that ~/.ssh/authorized_keys lists now, so you could lock yourself out. Log in with the key you want to keep, then try again"
    [ "${using%%|*}" != "$found" ] || stop "you are logged in with this very key. Log in with the one you want to keep, then try again"
    while read -r file; do
        copy="$file.before-$(date +%Y%m%d-%H%M%S)"
        cp -p "$file" "$copy"
        cp -p "$file" "$file.new"
        while IFS= read -r line || [ -n "$line" ]; do
            own="$(ssh-keygen -lf - <<<"$line" 2>/dev/null | cut -d' ' -f2)" || true
            [ "$own" = "$found" ] || printf '%s\n' "$line"
        done <"$file" >"$file.new"
        mv "$file.new" "$file"
        ok "Removed from $file (the old file is kept as $copy)."
    done < <(printf '%s\n' "${files[@]}" | sort -u)
    ok "You still get in with '${using#*|}', the key you are logged in with now."
}

root_retire_runner() {
    local unit group pid
    while read -r unit; do
        [ -n "$unit" ] || continue
        systemctl disable -q --now "$unit" || true
        rm -f "/etc/systemd/system/$unit"
        ok "Stopped and removed the service $unit."
    done < <(systemctl list-unit-files --no-legend 'actions.runner*' 2>/dev/null | awk '{print $1}')
    systemctl daemon-reload
    if getent passwd "$RUNNER" >/dev/null && [ "$OWNER" != "$RUNNER" ]; then
        for group in docker sudo; do gpasswd -d "$RUNNER" "$group" >/dev/null 2>&1 || true; done
        crontab -r -u "$RUNNER" 2>/dev/null || true
        usermod -L -e 1 -s /usr/sbin/nologin "$RUNNER"
        # Only the server's own programs: one in a container can have the same
        # user number (1001 is common) without being the runner's.
        while read -r pid; do
            if [ "$(readlink "/proc/$pid/ns/pid")" = "$(readlink /proc/1/ns/pid)" ]; then kill -KILL "$pid" 2>/dev/null || true; fi
        done < <(pgrep -u "$RUNNER")
        ok "Locked the account $RUNNER. Its files are still in $(getent passwd "$RUNNER" | cut -d: -f6)."
        grep -rl "$RUNNER" /etc/sudoers /etc/sudoers.d 2>/dev/null | sed 's/^/      Look at this rule for sudo: /' || true
        fix "To delete the account and its files: sudo deluser --remove-home $RUNNER"
    fi
    sleep 1
    if pgrep -af 'Runner\.(Listener|Worker)'; then stop "the runner above still runs, under another account"; fi
    ok "No GitHub runner runs here any more."
}

as_root() { # one of the functions above, in a copy of this script run by sudo
    # Which login this is: "address port number", as SSH's log writes it.
    sudo env VPS_SESSION="$(awk '{print $1 " port " $2}' <<<"${SSH_CONNECTION:-}")" \
        bash "$(readlink -f "${BASH_SOURCE[0]}")" as-root "$@"
}

# ================================================================== entry point
case "${1:-}" in
    as-root) # started by as_root, never by hand
        [ "$(id -u)" -eq 0 ] && [ -n "$OWNER" ] && [ "$OWNER" != root ] || stop "log in as yourself and run ./vps without sudo"
        set -e
        case "${2:-}" in
            secure) root_secure ;;
            keys) root_keys ;;
            remove-key) root_remove_key "${3:-}" ;;
            retire-runner) root_retire_runner ;;
            *) usage ;;
        esac
        ;;
    secure) cmd_secure ;;
    keys | retire-runner)
        need_user
        as_root "$1"
        STATUS=$?
        ;;
    remove-key)
        need_user
        as_root remove-key "${2:-}"
        STATUS=$?
        ;;
    audit)
        shift
        while [ $# -gt 0 ]; do
            case "$1" in
                --hours)
                    LOG_HOURS="${2:-}"
                    shift 2 || usage
                    ;;
                *) usage ;;
            esac
        done
        [[ "$LOG_HOURS" =~ ^[0-9]+$ ]] || usage
        cmd_audit
        ;;
    logs)
        LOG_HOURS="${2:-24}"
        [[ "$LOG_HOURS" =~ ^[0-9]+$ ]] || usage
        cmd_logs
        ;;
    baseline) cmd_baseline ;;
    update)
        [ "${2:-}" = --yes ] && ASSUME_YES=yes
        cmd_update
        ;;
    *) usage ;;
esac
exit "$STATUS"
