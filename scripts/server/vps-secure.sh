#!/usr/bin/env bash
# Secures an Ubuntu server the same way each time. Not part of a deploy: the
# owner copies it to a server and runs it there. It holds no address or secret.
#
#   sudo bash vps-secure.sh check           looks, and changes nothing
#   sudo bash vps-secure.sh apply           repairs what "check" reports
#   sudo bash vps-secure.sh keys            who can log in, and with which key
#   sudo bash vps-secure.sh remove-key KEY  removes one of your own keys, by its
#                                           name or its SHA256:... fingerprint
#   sudo bash vps-secure.sh retire-runner   stops a GitHub runner for good
#
# It can't lock you out: the SSH port in use is found and allowed first,
# passwords go only when you have a key, and a key goes only when another one
# of yours has already logged in. Rehearsal: scripts/test_vps_secure.py.
set -euo pipefail
export LC_ALL=C PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin

SSHD_CONF=/etc/ssh/sshd_config.d/00-vps-secure.conf # sshd keeps the first value it reads
JAIL_CONF=/etc/fail2ban/jail.d/zz-vps-secure.local  # fail2ban keeps the last one
SYSCTL_CONF=/etc/sysctl.d/99-vps-secure.conf
RUNNER=github-runner
TEST_ADDRESS=192.0.2.1 # reserved for examples: nobody has it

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

WARNINGS=0
title() { printf '\n%s\n' "== $*"; }
ok() { printf '  [ok] %s\n' "$*"; }
note() { printf '  [ - ] %s\n' "$*"; }
warn() { printf '  [ ! ] %s\n' "$*"; WARNINGS=$((WARNINGS + 1)); }
stop() { printf '\nSTOPPED: %s\n' "$*" >&2; exit 1; }
have() { command -v "$1" >/dev/null 2>&1; }
# grep -q stops reading at the first match, which pipefail then calls a failure
# of the program before it. So searches after a pipe read to the end.
finds() { grep "$@" >/dev/null; }

[ "$(id -u)" = 0 ] || stop "run it with sudo"
OWNER="${SUDO_USER:-}"
[ -n "$OWNER" ] && [ "$OWNER" != root ] || stop "log in as yourself and use sudo; root has no keys of yours"

# ---------------------------------------------------------------- what is there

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
    local home file line print
    home="$(getent passwd "$1" | cut -d: -f6)"
    for file in "$home/.ssh/authorized_keys" "$home/.ssh/authorized_keys2"; do
        [ -f "$file" ] || continue
        while IFS= read -r line || [ -n "$line" ]; do
            print="$(ssh-keygen -lf - <<<"$line" 2>/dev/null)" || continue
            case "$line" in *command=*) kind=limited ;; *) kind=shell ;; esac
            printf '%s|%s|%s|%s\n' "$file" "$kind" "$(cut -d' ' -f2 <<<"$print")" \
                "$(cut -d' ' -f3- <<<"$print" | sed -E 's/ \([A-Z0-9-]+\)$//')"
        done <"$file"
    done
}
logged_in_with() { # user, fingerprint: when it last did, in the last 30 days
    journalctl -t sshd -t sshd-session --since -30d --no-pager -o short-iso 2>/dev/null |
        grep -F "Accepted publickey for $1 " | grep -F -- "$2" | tail -1 | cut -c1-16
}
login_users() { awk -F: '$7 !~ /(nologin|false|sync)$/ {print $1}' /etc/passwd; }
runner_units() { systemctl list-unit-files --no-legend 'actions.runner*' 2>/dev/null | awk '{print $1}'; }
f2b_ports() { # the ports the sshd jail blocks
    local action
    for action in $(fail2ban-client get sshd actions 2>/dev/null | tail -n +2 | tr -d ,); do
        fail2ban-client get sshd action "$action" port 2>/dev/null || true
    done | tr -s ', ' '\n' | grep -v '^$' | sort -u
}

# ---------------------------------------------------------------- check

check_ssh() {
    title "SSH"
    local wanted key value now
    now="$(sshd_now)" || true
    note "answers on port $(ssh_ports | paste -sd' ')"
    while read -r key value; do
        # OpenSSH prints the names in small letters.
        if grep -qix -- "$key $value" <<<"$now"; then ok "$key $value"; else
            warn "$key is '$(awk -v k="${key,,}" '$1 == k {print $2; exit}' <<<"$now")', should be '$value'"
        fi
    done <<<"$SSHD_WANTED"
}

check_keys() {
    title "Who can log in"
    local user file kind print name last shells members
    for user in $(login_users); do
        shells=0
        while IFS='|' read -r file kind print name; do
            [ -n "$file" ] || continue
            last="$(logged_in_with "$user" "$print")" || true
            if [ "$kind" = shell ]; then
                shells=$((shells + 1))
                note "$user: '$name' opens a shell; last used: ${last:-not in 30 days}; $print"
            else
                ok "$user: '$name' may only run its one command; last used: ${last:-not in 30 days}; $print"
            fi
        done < <(keys_of "$user")
        [ "$shells" -le 1 ] || warn "$user has $shells keys that open a shell; remove the old ones with remove-key"
        case "$user" in
            root) [ "$shells" = 0 ] || note "root's keys can't be used while PermitRootLogin is no" ;;
            "$OWNER") [ "$shells" -gt 0 ] || warn "$OWNER has no key of their own" ;;
            *) warn "account '$user' can log in too; lock it if it isn't needed" ;;
        esac
    done
    members="$(getent group docker | cut -d: -f4)" || true
    case ",$members," in ,,) ;; ",$OWNER,") ok "only $OWNER controls Docker" ;;
        *) warn "these accounts control Docker, which is as good as root: $members" ;; esac
}

check_runner() {
    title "GitHub runner"
    if [ -n "$(runner_units)" ] || pgrep -f 'Runner\.Listener' >/dev/null; then
        warn "a GitHub runner is still installed or running; stop it with retire-runner"
    else ok "none runs here"; fi
}

check_firewall() {
    title "Firewall"
    local port state
    if ! have ufw; then warn "ufw isn't installed"; return; fi
    state="$(ufw status verbose)"
    if ! grep -q '^Status: active' <<<"$state"; then warn "ufw is off"; return; fi
    ok "ufw is on"
    if grep -q 'deny (incoming)\|reject (incoming)' <<<"$state"; then ok "everything not allowed is refused"
    else warn "ufw lets everything in by default"; fi
    for port in $(ssh_ports); do
        if grep -qE "^$port(/tcp)? +(ALLOW|LIMIT)" <<<"$state"; then ok "the SSH port $port is allowed"
        else note "no rule names port $port; it may be allowed by an app rule"; fi
    done
    # Docker's published ports pass ufw by, so look at what really listens.
    while read -r port; do
        warn "port $port is open to every address (only SSH, 80 and 443 should be)"
    done < <(ss -Hltn | awk '$4 !~ /^(127\.|\[::1\]|\[::ffff:127\.)/ {sub(/.*:/, "", $4); print $4}' | sort -nu |
        grep -vxE "80|443|$(ssh_ports | paste -sd'|')")
}

check_fail2ban() {
    title "fail2ban"
    local port blocked state
    if ! have fail2ban-client || ! fail2ban-client ping >/dev/null 2>&1; then warn "fail2ban isn't running"; return; fi
    state="$(fail2ban-client status sshd 2>/dev/null)" || { warn "fail2ban doesn't watch SSH"; return; }
    ok "it watches SSH: $(sed -nE 's/.*(Currently banned|Total banned):[[:space:]]*/\1 /p' <<<"$state" | paste -sd, | sed 's/,/, /')"
    if systemctl is-enabled -q fail2ban; then ok "it starts with the server"; else warn "it doesn't start with the server"; fi
    blocked="$(f2b_ports)"
    [ "$blocked" != ssh ] || blocked=22
    for port in $(ssh_ports); do
        if grep -qxE "$port|0:65535" <<<"$blocked"; then ok "its bans block the SSH port $port"
        else warn "its bans block port $(paste -sd' ' <<<"$blocked"), not the SSH port $port"; fi
    done
    if fail2ban-client get recidive logpath 2>/dev/null | finds -F /var/log/fail2ban.log; then
        ok "whoever keeps coming back is banned for a week"
    elif fail2ban-client status recidive >/dev/null 2>&1; then
        warn "the longer ban for repeat offenders is on, but doesn't read fail2ban's log, so it never acts"
    else warn "repeat offenders get no longer ban (recidive is off)"; fi
}

check_system() {
    title "Updates and kernel"
    local waiting key value rest left=0
    if [ "$(apt-config dump APT::Periodic::Unattended-Upgrade 2>/dev/null)" = 'APT::Periodic::Unattended-Upgrade "1";' ] &&
        dpkg -s unattended-upgrades >/dev/null 2>&1; then ok "security updates install themselves"
    else warn "security updates don't install themselves"; fi
    waiting="$(apt-get -s dist-upgrade 2>/dev/null | grep -c '^Inst')" || true
    if [ "$waiting" = 0 ]; then ok "no updates waiting"
    else warn "$waiting update(s) waiting: sudo apt update && sudo apt upgrade"; fi
    if [ -e /var/run/reboot-required ]; then warn "a restart is waiting"; else ok "no restart waiting"; fi
    if have pro; then
        if pro status --format json 2>/dev/null | finds '"attached": true'; then ok "Ubuntu Pro is on"
        else warn "Ubuntu Pro is off, so fail2ban and other 'universe' programs get no security updates (free for 5 computers)"; fi
    fi
    while read -r key _ value rest; do
        [ "$(sysctl -n "$key" 2>/dev/null)" = "$value" ] || { left=$((left + 1)); note "$key should be $value"; }
    done <<<"$SYSCTL_WANTED"
    if [ "$left" = 0 ]; then ok "the kernel's network settings are safe"
    else warn "$left kernel network setting(s) are loose"; fi
}

check() {
    check_ssh; check_keys; check_runner; check_firewall; check_fail2ban; check_system
    title "Result"
    if [ "$WARNINGS" = 0 ]; then ok "nothing to repair"; else printf '  %s point(s) marked [ ! ]\n' "$WARNINGS"; fi
}

# ---------------------------------------------------------------- apply

install_missing() {
    local package missing=()
    for package in ufw fail2ban unattended-upgrades python3-systemd; do
        dpkg -s "$package" >/dev/null 2>&1 || missing+=("$package")
    done
    [ "${#missing[@]}" = 0 ] && return
    echo "installing ${missing[*]}"
    apt-get update -qq
    DEBIAN_FRONTEND=noninteractive apt-get install -y -qq "${missing[@]}" >/dev/null
}

apply_firewall() { # adds what is missing, and never removes a rule of yours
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
}

apply_ssh() {
    local before="" key value now
    keys_of "$OWNER" | finds '|shell|' || stop "$OWNER has no key yet, so passwords stay on. Add your key first"
    [ ! -f "$SSHD_CONF" ] || before="$(cat "$SSHD_CONF")"
    printf '# Written by vps-secure.sh\n%s\n' "$SSHD_WANTED" >"$SSHD_CONF"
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
}

apply_fail2ban() { # its SSH ports
    local ports try rules port
    ports="$(paste -sd, <<<"$(printf '%s\n' "$@")")"
    cat >"$JAIL_CONF" <<JAIL
# Written by vps-secure.sh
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
    fail2ban-client -t >/dev/null || stop "fail2ban refuses its settings (look at $JAIL_CONF)"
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
    echo "tried a ban: it reaches the firewall, on port $ports"
}

apply() {
    local ports
    mapfile -t ports < <(ssh_ports)
    [ -n "${ports[0]:-}" ] || stop "can't find the port SSH answers on"
    echo "SSH port: ${ports[*]}"
    install_missing
    apply_firewall "${ports[@]}"
    apply_ssh
    printf '# Written by vps-secure.sh\n%s\n' "$SYSCTL_WANTED" >"$SYSCTL_CONF"
    sysctl -q -p "$SYSCTL_CONF"
    printf 'APT::Periodic::Update-Package-Lists "1";\nAPT::Periodic::Unattended-Upgrade "1";\n' >/etc/apt/apt.conf.d/20auto-upgrades
    apply_fail2ban "${ports[@]}"
    check
    printf '\nNow open a SECOND window and log in, before you close this one.\n'
}

# ---------------------------------------------------------------- keys and runner

remove_key() {
    local wanted="${1:-}" file kind print name found="" files=() proven="" last line own copy
    [ -n "$wanted" ] || stop "name the key: remove-key NAME (see: keys)"
    while IFS='|' read -r file kind print name; do
        [ "$wanted" = "$name" ] || [ "$wanted" = "$print" ] || continue
        [ -z "$found" ] || [ "$found" = "$print" ] || stop "several keys are called '$wanted'; give the SHA256:... one"
        [ "$kind" = shell ] || [ "$wanted" = "$print" ] ||
            stop "'$name' may only run one command (GitHub's deploys use it). To remove it all the same, give its SHA256:... one"
        found="$print"
        files+=("$file")
    done < <(keys_of "$OWNER")
    [ -n "$found" ] || stop "$OWNER has no key '$wanted'"
    while IFS='|' read -r file kind print name; do
        [ "$kind" = shell ] && [ "$print" != "$found" ] || continue
        last="$(logged_in_with "$OWNER" "$print")" || true
        [ -z "$last" ] || proven="'$name' (last login $last)"
    done < <(keys_of "$OWNER")
    [ -n "$proven" ] || stop "no other key of yours has logged in yet, so you could lock yourself out. Log in with the new key once, then try again"
    while read -r file; do
        copy="$file.before-$(date +%Y%m%d-%H%M%S)"
        cp -p "$file" "$copy"
        cp -p "$file" "$file.new"
        while IFS= read -r line || [ -n "$line" ]; do
            own="$(ssh-keygen -lf - <<<"$line" 2>/dev/null | cut -d' ' -f2)" || true
            [ "$own" = "$found" ] || printf '%s\n' "$line"
        done <"$file" >"$file.new"
        mv "$file.new" "$file"
        echo "removed from $file (the old file is kept as $copy)"
    done < <(printf '%s\n' "${files[@]}" | sort -u)
    echo "you still get in with $proven"
}

retire_runner() {
    local unit user
    for unit in $(runner_units); do
        systemctl disable -q --now "$unit" || true
        rm -f "/etc/systemd/system/$unit"
        echo "stopped and removed the service $unit"
    done
    systemctl daemon-reload
    if getent passwd "$RUNNER" >/dev/null && [ "$OWNER" != "$RUNNER" ]; then
        for user in docker sudo; do gpasswd -d "$RUNNER" "$user" >/dev/null 2>&1 || true; done
        crontab -r -u "$RUNNER" 2>/dev/null || true
        usermod -L -e 1 -s /usr/sbin/nologin "$RUNNER"
        pkill -KILL -u "$RUNNER" || true
        echo "locked the account $RUNNER; its files are still in $(getent passwd "$RUNNER" | cut -d: -f6)"
        grep -rl "$RUNNER" /etc/sudoers /etc/sudoers.d 2>/dev/null | sed 's/^/look at this rule for sudo: /' || true
        echo "to delete the account and its files: sudo deluser --remove-home $RUNNER"
    fi
    sleep 1
    if pgrep -af 'Runner\.(Listener|Worker)'; then stop "the runner above still runs, under another account"; fi
    echo "no GitHub runner runs here any more"
}

case "${1:-check}" in
    check) check ;;
    apply) apply ;;
    keys) check_keys ;;
    remove-key) remove_key "${2:-}" ;;
    retire-runner) retire_runner ;;
    *) stop "unknown command '$1' (the commands stand at the top of this file)" ;;
esac
