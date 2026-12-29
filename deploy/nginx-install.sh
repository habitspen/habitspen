#!/usr/bin/env bash
# Installs or updates the nginx files of habitspen.com and web.habitspen.com on
# the server (deploy/README.md, "nginx"). Run on the server, from the folder
# holding this script and the four files it installs:
#   sudo bash nginx-install.sh
#
# 1. Checks that both HTTPS certificates exist (certbot makes them; see README).
#    If certbot's shared TLS files (options-ssl-nginx.conf, ssl-dhparams.pem)
#    haven't been written yet on a fresh server, creates them once.
# 2. Keeps a copy of every file it replaces, as <file>.before-<date>.
# 3. Installs (removing Windows line endings, if the files came from Windows):
#      nginx-habits.conf            /etc/nginx/sites-available/habitspen.com
#                                   (and enables it in sites-enabled)
#      nginx-habits-headers.conf    /etc/nginx/snippets/habits-headers.conf
#      nginx-habits-api.conf        /etc/nginx/snippets/habits-api.conf
#      nginx-habits-limits.conf     /etc/nginx/conf.d/habits-limits.conf
#      nginx-habits-upstreams.conf  /etc/nginx/conf.d/habits-upstreams.conf
#                                   (only when missing, so the active blue/green
#                                    slot is never overwritten on re-runs)
# 4. Checks everything with "nginx -t" and reloads. If the check fails, it puts
#    every file back as it was and doesn't reload: the sites keep running.
# 5. Looks whether nginx really took the new settings. If it refuses them, it
#    says so and what to do: the files stay, for nginx to read when it restarts.
# Running it again is harmless. It touches no other site's files.
set -euo pipefail

SITE_DOMAIN=habitspen.com
APP_DOMAIN=web.habitspen.com
# The defaults are the server's; scripts/test_nginx.py points them elsewhere.
NGINX_DIR="${NGINX_DIR:-/etc/nginx}"
CERT_DIR="${CERT_DIR:-/etc/letsencrypt}"
HERE="$(cd "$(dirname "$0")" && pwd)"
SITE="$NGINX_DIR/sites-available/$SITE_DOMAIN"
ENABLED="$NGINX_DIR/sites-enabled/$SITE_DOMAIN"

say() { printf '[nginx] %s\n' "$*"; }
[ "$(id -u)" = 0 ] || { say "run it with sudo"; exit 1; }

# The same lines stand in habits-switch-slot, which is copied to the server by itself.
# Asking nginx to reload is not enough: the command succeeds at once, and nginx
# may still refuse the settings (after a passed "nginx -t" too, when a
# rate-limit zone in use gets another key) and go on with the old ones. On 29
# December 2026 visitors were so sent to a version that was already stopped.
# nginx took the settings when it has started new worker processes.
nginx_workers() {
    local file
    file="$(nginx -T 2>/dev/null | awk '$1 == "pid" && !found { sub(/;.*/, "", $2); print $2; found = 1 }' || true)"
    [ -n "$file" ] || file="$(nginx -V 2>&1 | tr ' ' '\n' | sed -n 's/^--pid-path=//p')"
    { grep -lE "^PPid:[[:space:]]+$(cat "$file")\$" /proc/[0-9]*/status 2>/dev/null || true; } | sort
}
# Reloads nginx; fails, with the reason in REFUSED, if it keeps its old settings.
reload_nginx() {
    local log=/var/log/nginx/error.log size=0 before until=$((SECONDS + 30))
    REFUSED=""
    before="$(nginx_workers)"
    if [ -z "$before" ]; then
        REFUSED="nginx is not running"
        return 1
    fi
    # (In a container the log can be a pipe, which must not be read.)
    if [ -f "$log" ]; then size="$(stat -Lc %s "$log")"; fi
    if command -v systemctl >/dev/null 2>&1 && systemctl is-active --quiet nginx; then
        systemctl reload nginx || true
    else
        nginx -s reload 2>/dev/null || true
    fi
    while [ -z "$(comm -13 <(printf '%s\n' "$before") <(nginx_workers))" ]; do
        if [ -z "$REFUSED" ] && [ -f "$log" ]; then
            REFUSED="$(tail -c "+$((size + 1))" "$log" | sed -n 's/^.*\[emerg\] [0-9#]*: //p' | tail -n 1)"
            # It said no: two more seconds, in case that was about something else.
            if [ -n "$REFUSED" ]; then until=$((SECONDS + 2)); fi
        fi
        if [ "$SECONDS" -ge "$until" ]; then
            REFUSED="${REFUSED:-no reason found in $log}"
            return 1
        fi
        sleep 0.2
    done
}
reload_or_explain() {
    reload_nginx && return
    say "NOT IN USE YET: nginx does not take the installed files:"
    say "  $REFUSED"
    say "Nothing changed for visitors, but no deploy works until nginx has restarted. Now run:"
    say "  sudo systemctl restart nginx"
    say "(\"nginx -t\" passed. Every site on this server is away for about a second.)"
    exit 1
}

# source file in this folder -> where it goes
FILES=(
    "nginx-habits.conf:$SITE"
    "nginx-habits-headers.conf:$NGINX_DIR/snippets/habits-headers.conf"
    "nginx-habits-api.conf:$NGINX_DIR/snippets/habits-api.conf"
    "nginx-habits-limits.conf:$NGINX_DIR/conf.d/habits-limits.conf"
)
UPSTREAMS_SRC="$HERE/nginx-habits-upstreams.conf"
UPSTREAMS_DST="$NGINX_DIR/conf.d/habits-upstreams.conf"
for pair in "${FILES[@]}"; do
    [ -f "$HERE/${pair%%:*}" ] || { say "${pair%%:*} must be next to this script"; exit 1; }
done
[ -f "$UPSTREAMS_SRC" ] || { say "nginx-habits-upstreams.conf must be next to this script"; exit 1; }
for domain in "$SITE_DOMAIN" "$APP_DOMAIN"; do
    for file in fullchain.pem privkey.pem; do
        [ -e "$CERT_DIR/live/$domain/$file" ] || {
            say "$CERT_DIR/live/$domain/$file is missing: both sites need HTTPS certificates first."
            say "Get them with:"
            say "  sudo certbot certonly --nginx -d $SITE_DOMAIN -d www.$SITE_DOMAIN"
            say "  sudo certbot certonly --nginx -d $APP_DOMAIN"
            say "Then run this again. Nothing changed."
            exit 1
        }
    done
done

# certbot certonly doesn't always write certbot-nginx's two shared TLS files on
# a brand-new server; copy them from the installed certbot-nginx package if so.
if [ ! -e "$CERT_DIR/options-ssl-nginx.conf" ]; then
    src="/usr/lib/python3/dist-packages/certbot_nginx/_internal/tls_configs/options-ssl-nginx.conf"
    if [ -f "$src" ]; then
        cp "$src" "$CERT_DIR/options-ssl-nginx.conf"
        chmod 644 "$CERT_DIR/options-ssl-nginx.conf"
        say "installed $CERT_DIR/options-ssl-nginx.conf"
    else
        say "$CERT_DIR/options-ssl-nginx.conf is missing (install python3-certbot-nginx). Nothing changed."
        exit 1
    fi
fi
if [ ! -e "$CERT_DIR/ssl-dhparams.pem" ]; then
    src="/usr/lib/python3/dist-packages/certbot/ssl-dhparams.pem"
    if [ -f "$src" ]; then
        cp "$src" "$CERT_DIR/ssl-dhparams.pem"
        chmod 644 "$CERT_DIR/ssl-dhparams.pem"
        say "installed $CERT_DIR/ssl-dhparams.pem"
    elif command -v openssl >/dev/null 2>&1; then
        openssl dhparam -out "$CERT_DIR/ssl-dhparams.pem" 2048
        chmod 644 "$CERT_DIR/ssl-dhparams.pem"
        say "generated $CERT_DIR/ssl-dhparams.pem"
    else
        say "$CERT_DIR/ssl-dhparams.pem is missing. Nothing changed."
        exit 1
    fi
fi

STAMP="$(date +%Y%m%d-%H%M%S)"
CHANGED=()
put_back() {
    say "$1: putting everything back as it was"
    for target in "${CHANGED[@]}"; do
        if [ -e "$target.before-$STAMP" ] || [ -L "$target.before-$STAMP" ]; then
            mv -f "$target.before-$STAMP" "$target"
        else
            rm -f "$target"
        fi
    done
    say "restored; nginx was not reloaded, the sites run as before"
    exit 1
}

mkdir -p "$NGINX_DIR/snippets" "$NGINX_DIR/conf.d" "$NGINX_DIR/sites-available" "$NGINX_DIR/sites-enabled"
for pair in "${FILES[@]}"; do
    source="$HERE/${pair%%:*}"
    target="${pair#*:}"
    if [ -f "$target" ] && cmp -s <(tr -d '\r' <"$source") "$target"; then
        continue
    fi
    [ -f "$target" ] && cp -p "$target" "$target.before-$STAMP"
    CHANGED+=("$target")
    tr -d '\r' <"$source" >"$target.new"
    chmod 644 "$target.new"
    mv -f "$target.new" "$target"
    say "installed $target"
done
if [ ! -f "$UPSTREAMS_DST" ]; then
    CHANGED+=("$UPSTREAMS_DST")
    tr -d '\r' <"$UPSTREAMS_SRC" >"$UPSTREAMS_DST.new"
    chmod 644 "$UPSTREAMS_DST.new"
    mv -f "$UPSTREAMS_DST.new" "$UPSTREAMS_DST"
    say "installed $UPSTREAMS_DST (default slot: blue)"
fi
if [ ! -e "$ENABLED" ]; then
    CHANGED+=("$ENABLED")
    ln -s "$SITE" "$ENABLED"
    say "enabled the site ($ENABLED)"
fi

if [ ${#CHANGED[@]} -eq 0 ]; then
    say "every file was already up to date; nothing changed"
    nginx -t 2>/dev/null || { say "but \"nginx -t\" fails: run it to see why"; exit 1; }
    reload_or_explain
    say "nginx uses them"
    exit 0
fi

nginx -t || put_back "nginx -t failed"
reload_or_explain
say "nginx reloaded. The replaced files are kept next to them as *.before-$STAMP"
