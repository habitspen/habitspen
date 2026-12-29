#!/usr/bin/env bash
# Looks at the server and changes nothing (stage-4-vps.md in this folder).
# Run it on the server, from the folder it was copied to:
#   sudo bash server-look.sh
#
# What it sees goes to server-look.txt next to it. It prints no passwords, keys,
# email addresses, internet addresses or values from .env: it never asks for
# them, and hide() at the end takes out anything that still looks like one.
# Checksums are cut to 12 characters: enough to compare with the project's files.
set -u # and no -e: a tool that is missing must not end the look
export LC_ALL=C PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin

[ "$(id -u)" = 0 ] || { echo "Run it with sudo:  sudo bash server-look.sh"; exit 1; }
OWNER="${SUDO_USER:-root}"
HOME_DIR="$(getent passwd "$OWNER" | cut -d: -f6)"
APP="$HOME_DIR/habit-tracker"
OUT="$(cd "$(dirname "$0")" && pwd)/server-look.txt"

title() { printf '\n## %s\n' "$*"; }
have() { command -v "$1" >/dev/null 2>&1 || { echo "($1 isn't installed)"; return 1; }; }
rights() { stat -c '%A %U:%G %n' "$@" 2>/dev/null; }
sum() { for file in "$@"; do [ -f "$file" ] && echo "$(sha256sum <"$file" | cut -c1-12) $(rights "$file")"; done; }

hide() {
    sed -E \
        -e 's/[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+\.[A-Za-z0-9.-]+/(email)/g' \
        -e 's#s3://[^ ]+#(bucket)#g' \
        -e 's/[A-Za-z0-9+_=-]{40,}/(long text)/g' \
        -e 's/\b(0\.0\.0\.0|127\.[0-9.]+|10\.[0-9.]+|192\.168\.[0-9.]+|172\.(1[6-9]|2[0-9]|3[01])\.[0-9.]+)/<\1>/g' \
        -e 's/(^|[^<0-9.])[0-9]{1,3}(\.[0-9]{1,3}){3}/\1(address)/g' \
        -e 's/\b[23][0-9a-f]{3}:[0-9a-f:]{4,}/(address)/g' \
        -e 's/<([0-9][0-9.]*)>/\1/g'
}

system() {
    title "1 System"
    # shellcheck source=/dev/null
    (. /etc/os-release && echo "$PRETTY_NAME, kernel $(uname -r)")
    echo "running since: $(uptime -s 2>/dev/null)"
    if [ -e /var/run/reboot-required ]; then echo "A RESTART IS WAITING"; else echo "no restart waiting"; fi
    have apt-get && apt-get -s dist-upgrade 2>/dev/null |
        awk '/^Inst/ {n++} /^Inst.*security/ {s++} END {print n + 0 " updates waiting, " s + 0 " for security"}'
    rights /var/lib/apt/periodic/update-success-stamp >/dev/null &&
        echo "last looked for updates: $(date -r /var/lib/apt/periodic/update-success-stamp '+%F %R')"
    have apt-config && apt-config dump | grep -E 'APT::Periodic::(Update-Package-Lists|Unattended-Upgrade) '
    echo "unattended-upgrades: $(systemctl is-enabled unattended-upgrades 2>&1)"
    free -h | sed -n 1,3p
    df -h / | tail -1
    df -i / | tail -1
    echo "ended for lack of memory, last 30 days: $(journalctl -k --since -30d --no-pager 2>/dev/null | grep -ciE 'out of memory|oom-kill')"
}

people() {
    title "2 Who can log in"
    awk -F: '$3 == 0 {print "administrator (uid 0): " $1}' /etc/passwd
    getent group sudo docker adm
    awk -F: '$7 !~ /(nologin|false|sync)$/ {print $1 ":" $6}' /etc/passwd | while IFS=: read -r user home; do
        echo "$user: password state $(passwd -S "$user" 2>/dev/null | awk '{print $2}') (L locked, P set, NP none)"
        keys="$home/.ssh/authorized_keys"
        [ -f "$keys" ] || continue
        rights "$home/.ssh" "$keys"
        grep -vE '^[[:space:]]*(#|$)' "$keys" | while IFS= read -r line; do
            kind="a full shell"
            case "$line" in *command=*) kind="only $(sed -E 's/.*command="([^"]*)".*/\1/' <<<"$line")" ;; esac
            echo "  key $(ssh-keygen -lf /dev/stdin <<<"$line" 2>/dev/null | awk '{print $1, $NF}'): $kind"
        done
    done
    echo "rules for sudo:"
    grep -rhE '^[^#]' /etc/sudoers.d/ 2>/dev/null | grep -v '^Defaults'
}

ssh_server() {
    title "3 SSH"
    have sshd || return
    sshd -T -C "user=$OWNER,host=example.com,addr=192.0.2.1" 2>/dev/null | grep -E \
        '^(port|permitrootlogin|passwordauthentication|kbdinteractiveauthentication|pubkeyauthentication|permitemptypasswords|maxauthtries|x11forwarding|allowtcpforwarding|allowagentforwarding|allowusers|allowgroups|logingracetime) '
    echo "refused in the last day: $(journalctl -u ssh --since -24h --no-pager 2>/dev/null | grep -cE 'Failed|Invalid user')"
    echo "accepted in the last 14 days:"
    journalctl -u ssh --since -14d --no-pager 2>/dev/null | grep -oE 'Accepted [a-z/-]+' | sort | uniq -c
}

doors() {
    title "4 Open doors"
    have ss && ss -tulnpH | awk '{print $1, $5, $7}' | sed -E 's/users:\(\("([^"]+)".*/\1/' | sort -u
    have ufw && ufw status verbose
    have iptables && echo "Docker's own firewall list:" && iptables -S DOCKER-USER 2>&1
    have fail2ban-client || return
    fail2ban-client ping >/dev/null 2>&1 || { echo "(fail2ban is installed and isn't running)"; return; }
    for jail in $(fail2ban-client status 2>/dev/null | sed -n 's/.*Jail list:[[:space:]]*//p' | tr -d ,); do
        echo "fail2ban $jail: $(fail2ban-client status "$jail" | grep -E 'Currently banned|Total banned' | sed -E 's/^[^A-Z]*//' | paste -sd' ')"
    done
}

kernel() {
    title "5 Network settings of the kernel (vps-hardening.md, part 5)"
    while read -r name wanted; do
        value="$(sysctl -n "$name" 2>/dev/null)"
        if [ "$value" = "$wanted" ]; then echo "ok   $name = $value"; else echo "DIFFERENT  $name = $value, wanted $wanted"; fi
    done <<'EOF'
net.ipv4.tcp_syncookies 1
net.ipv4.conf.all.rp_filter 2
net.ipv4.conf.default.rp_filter 2
net.ipv4.conf.all.accept_redirects 0
net.ipv4.conf.default.accept_redirects 0
net.ipv6.conf.all.accept_redirects 0
net.ipv6.conf.default.accept_redirects 0
net.ipv4.conf.all.send_redirects 0
net.ipv4.conf.default.send_redirects 0
net.ipv4.conf.all.accept_source_route 0
net.ipv6.conf.all.accept_source_route 0
EOF
}

containers() {
    title "6 Docker"
    have docker || return
    docker version --format 'Docker {{.Server.Version}}' 2>&1
    rights /var/run/docker.sock
    docker ps -a --format '{{.Names}} | {{.Status}} | {{.Ports}}'
    # shellcheck disable=SC2016 # $name is Docker's
    docker ps -q | xargs -r docker inspect --format '{{.Name}} user={{.Config.User}} read-only={{.HostConfig.ReadonlyRootfs}} privileged={{.HostConfig.Privileged}} drop={{.HostConfig.CapDrop}} add={{.HostConfig.CapAdd}} {{.HostConfig.SecurityOpt}} memory={{.HostConfig.Memory}} pids={{.HostConfig.PidsLimit}} log={{.HostConfig.LogConfig.Type}} restarts={{.RestartCount}} networks={{range $name, $_ := .NetworkSettings.Networks}}{{$name}} {{end}}mounts={{range .Mounts}}{{.Source}}(writable={{.RW}}) {{end}}'
    [ -f /etc/docker/daemon.json ] && echo "daemon.json sets: $(grep -oE '"[a-z-]+"[[:space:]]*:' /etc/docker/daemon.json | tr -d '":\n')"
    docker system df
}

app() {
    title "7 The app's folder and the installed files"
    rights "$HOME_DIR" "$APP" "$APP"/* "$APP/.env"
    [ -f "$APP/.env" ] && awk -F= '/^[A-Z][A-Z0-9_]*=/ {printf "%s %s\n", $1, (length($0) > length($1) + 1 ? "set" : "EMPTY")}' "$APP/.env"
    echo "checksums (compare with: git show HEAD:deploy/<file> | sha256sum | cut -c1-12):"
    sum /usr/local/lib/habits-deploy/* "$APP/docker-compose.yml" "$APP/backups.sh"
    sum /etc/nginx/sites-available/habitspen.com /etc/nginx/snippets/habits-*.conf /etc/nginx/conf.d/habits-*.conf
}

web_server() {
    title "8 nginx and certificates"
    have nginx || return
    nginx -v 2>&1
    echo "sites and settings: $(find /etc/nginx/sites-enabled /etc/nginx/conf.d ! -type d -printf '%f ')"
    nginx -T 2>/dev/null | grep -E '^[[:space:]]*(listen|server_name|ssl_protocols|server_tokens|access_log|error_log) ' | sort | uniq -c
    echo "logs kept:"
    grep -E '^[[:space:]]*(daily|weekly|monthly|rotate |create |maxage )' /etc/logrotate.d/nginx 2>/dev/null
    find /var/log/nginx -type f -printf '%M %u:%g %s bytes, %TY-%Tm-%Td %f\n' 2>/dev/null | sort -k5
    for folder in /etc/letsencrypt/live/*/; do
        [ -f "$folder/cert.pem" ] || continue
        echo "$folder $(openssl x509 -noout -enddate -in "$folder/cert.pem") key: $(stat -Lc '%A %U:%G' "$folder/privkey.pem")"
    done
}

database() {
    title "9 The database's own protection (its rules, never its contents)"
    local container
    container="$(docker ps --format '{{.Names}}' 2>/dev/null | grep -E '^habit-tracker-postgres' | head -1)"
    [ -n "$container" ] || { echo "(the database isn't running)"; return; }
    docker exec -i -e PGOPTIONS='-c default_transaction_read_only=on' "$container" psql -U habits -d habits -At <<'EOF'
SELECT 'version of the tables: ' || version_num FROM alembic_version;
SELECT 'role ' || rolname || ': superuser=' || rolsuper || ' bypasses row rules=' || rolbypassrls || ' creates roles=' || rolcreaterole || ' connections=' || rolconnlimit
  FROM pg_roles WHERE rolname LIKE 'habits%' ORDER BY 1;
SELECT 'table ' || relname || ': row rules=' || relrowsecurity || ' forced=' || relforcerowsecurity || ' owner=' || pg_get_userbyid(relowner)
       || ' rules=' || (SELECT count(*) FROM pg_policy WHERE polrelid = c.oid)
  FROM pg_class c WHERE relkind = 'r' AND relnamespace = 'public'::regnamespace ORDER BY 1;
SELECT 'setting ' || name || ' = ' || setting FROM pg_settings WHERE name IN ('server_version', 'archive_mode', 'password_encryption', 'ssl', 'log_statement', 'log_min_duration_statement');
EOF
}

regular() {
    title "10 Backups and regular work"
    [ -f "$APP/backups.sh" ] && sudo -u "$OWNER" -H bash "$APP/backups.sh" status 2>&1 | tail -40
    find "$APP" -maxdepth 1 -name 'postgres-before-restore-*' -printf 'an old copy of the database is still here: %f\n' 2>/dev/null
    echo "timers: $(systemctl list-timers --all --no-pager 2>/dev/null | grep -oE '[a-z0-9@.-]+\.timer' | sort -u | paste -sd' ')"
    echo "cron: $(find /etc/cron.d /etc/cron.daily -type f -printf '%f ' 2>/dev/null)"
}

umask 077
{
    echo "Server look of $(date -u '+%F %R') UTC"
    system
    people
    ssh_server
    doors
    kernel
    containers
    app
    web_server
    database
    regular
} 2>&1 | hide >"$OUT"
chown "$OWNER" "$OUT"
echo "Done, and nothing was changed. Read it through, then copy it to your PC: $OUT"
