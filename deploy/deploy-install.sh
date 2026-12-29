#!/usr/bin/env bash
# Installs the deploy scripts on the server and ties GitHub's deploy key to
# them (deploy/README.md, "The deploy key"). Run it on the server, with sudo,
# from the folder holding it and the six files it installs:
#   sudo bash deploy-install.sh [--key habits_deploy.pub] [--user NAME]
#
# 1. Installs habits-deploy, remote-deploy.sh, compose-policy.py, backups.sh
#    and habits-switch-slot into /usr/local/lib/habits-deploy/, owned by root
#    (so nothing but sudo can change what the key runs), and links
#    /usr/local/bin/habits-deploy to the first. Windows line endings are removed.
#    Also habits-reboot ("sudo habits-reboot": a restart that waits for a
#    running deploy), linked in /usr/local/sbin, and the lock both use. The
#    deploy key can't run it, and it isn't part of the checksum.
# 2. In the deploy user's ~/.ssh/authorized_keys, puts
#      restrict,command="/usr/local/bin/habits-deploy"
#    in front of the deploy key: from then on that key can only deploy (no
#    shell, no other command, no forwarding). The key is the one whose
#    comment is "habits-deploy" (as deploy/README.md makes it), or the one in
#    the file given with --key; every line holding it is restricted (the SSH
#    server uses the first line that matches). Your other keys are left as they are, and a
#    copy of the file is kept. It refuses if the deploy key is your only key,
#    so you can't lock yourself out.
# 3. Installs /etc/sudoers.d/habits-deploy (checked with visudo) so the deploy
#    user can run ONLY the root-owned habits-switch-slot helper (blue, green, or
#    check) to reload nginx atomically during zero-downtime deploys.
#
# --user: the deploy user (default: the one who ran sudo).
# Run it again after any change to those five files (the deploy says so).
set -euo pipefail

LIB=/usr/local/lib/habits-deploy
LINK=/usr/local/bin/habits-deploy
FILES=(habits-deploy remote-deploy.sh compose-policy.py backups.sh habits-switch-slot)
REBOOT_LINK=/usr/local/sbin/habits-reboot
LOCK=/var/lib/habits-deploy/lock
FORCED="restrict,command=\"$LINK\""
HERE="$(cd "$(dirname "$0")" && pwd)"

say() { printf '[deploy-install] %s\n' "$*"; }
fail() { say "$*"; exit 1; }

USER_NAME="${SUDO_USER:-}"
KEY_FILE=""
while [ $# -gt 0 ]; do
    case "$1" in
        --user) USER_NAME="${2:?--user needs a name}"; shift 2 ;;
        --key) KEY_FILE="${2:?--key needs a file}"; shift 2 ;;
        *) fail "unknown option $1 (see the top of this script)" ;;
    esac
done

[ "$(id -u)" = 0 ] || fail "run it with sudo"
[ -n "$USER_NAME" ] && [ "$USER_NAME" != root ] || fail "name the deploy user: --user NAME (not root)"
HOME_DIR="$(getent passwd "$USER_NAME" | cut -d: -f6)"
[ -n "$HOME_DIR" ] || fail "there is no user $USER_NAME"
command -v python3 >/dev/null || fail "python3 is missing (sudo apt install python3)"
for file in "${FILES[@]}" habits-reboot; do
    [ -f "$HERE/$file" ] || fail "$file must be next to this script"
done

# ---------------------------------------------------------------- 1. scripts

mkdir -p "$LIB.new"
for file in "${FILES[@]}" habits-reboot; do
    tr -d '\r' <"$HERE/$file" >"$LIB.new/$file"
done
chown -R root:root "$LIB.new"
chmod 755 "$LIB.new" "$LIB.new"/*
rm -rf "$LIB.old"
if [ -d "$LIB" ]; then mv "$LIB" "$LIB.old"; fi
mv "$LIB.new" "$LIB"
rm -rf "$LIB.old"
ln -sfn "$LIB/habits-deploy" "$LINK"
ln -sfn "$LIB/habits-reboot" "$REBOOT_LINK"
# Never replaced: a deploy running now may hold it.
install -d -m 755 "$(dirname "$LOCK")"
[ -f "$LOCK" ] || install -m 644 /dev/null "$LOCK"
say "installed ${FILES[*]} habits-reboot into $LIB (owned by root)"
say "scripts checksum: $(cd "$LIB" && cat "${FILES[@]}" | sha256sum | cut -d' ' -f1)"

# ---------------------------------------------------------------- 2. the key

KEYS="$HOME_DIR/.ssh/authorized_keys"
[ -f "$KEYS" ] || fail "$KEYS doesn't exist"
blob=""
if [ -n "$KEY_FILE" ]; then
    blob="$(awk '{for (i = 1; i <= NF; i++) if ($i ~ /^AAAA/) { print $i; exit }}' "$KEY_FILE")"
    [ -n "$blob" ] || fail "$KEY_FILE holds no public key"
fi

# The key fields of each line, whatever options come first: an options field
# never starts with a key type, so find the field that does.
python3 - "$KEYS" "$FORCED" "$blob" <<'PY'
import os, re, shutil, sys, time
path, forced, wanted = sys.argv[1], sys.argv[2], sys.argv[3]
lines = open(path, encoding="utf-8").read().splitlines()
TYPE = re.compile(r"^(ssh-(ed25519|rsa|dss)|ecdsa-sha2-\S+|sk-\S+)$")

def parse(line):
    fields = line.split()
    for i, field in enumerate(fields):
        if TYPE.match(field) and i + 1 < len(fields):
            return i, fields
    return None

keys = []  # (line number, where the key type is, fields)
for n, line in enumerate(lines):
    parsed = None if line.strip().startswith("#") else parse(line)
    if parsed:
        keys.append((n, *parsed))

say = lambda message: print(f"[deploy-install] {message}")
# Which key: the one in --key, or the one whose comment is "habits-deploy".
if not wanted:
    found = {fields[i + 1] for n, i, fields in keys if " ".join(fields[i + 2:]) == "habits-deploy"}
    if len(found) > 1:
        say("lines with the comment 'habits-deploy' hold different keys; name the deploy key with --key FILE.")
        sys.exit(1)
    wanted = found.pop() if found else ""
# Every line holding that key, whatever its comment: the SSH server uses the
# first line that matches a key, so one unrestricted copy would undo the rest.
targets = [(n, i, fields) for n, i, fields in keys if fields[i + 1] == wanted]
others = sum(1 for n, i, fields in keys
             if fields[i + 1] != wanted and "command=" not in " ".join(fields[:i]))
if not targets:
    say("no deploy key found in " + path + (" matching that file." if sys.argv[3] else " with the comment 'habits-deploy'."))
    say("Copy the key's public half to the server and name it: --key habits_deploy.pub (deploy/README.md).")
    sys.exit(1)
if others == 0:
    say("the deploy key is the only unrestricted key in " + path + ": restricting it would lock you out.")
    say("Add your own key first (a separate one for logging in), then run this again.")
    sys.exit(1)
changes = {n: " ".join([forced, *fields[i:]]) for n, i, fields in targets}
if all(lines[n] == new for n, new in changes.items()):
    say("the deploy key was already restricted to habits-deploy; nothing changed")
    sys.exit(0)
backup = f"{path}.before-deploy-install-{time.strftime('%Y%m%d-%H%M%S')}"
shutil.copy2(path, backup)
for n, new in changes.items():
    lines[n] = new
n, i, fields = targets[0]
temporary = path + ".new"
with open(temporary, "w", encoding="utf-8") as out:
    out.write("\n".join(lines) + "\n")
stat = os.stat(path)
os.chown(temporary, stat.st_uid, stat.st_gid)
os.chmod(temporary, 0o600)
os.replace(temporary, path)
say(f"the deploy key can now only run habits-deploy ({len(targets)} line(s) holding it); "
    f"the old file is kept as {backup}")
PY

# ---------------------------------------------------------------- 3. sudoers for slot switching

if [ -d /etc/sudoers.d ]; then
    SUDOERS=/etc/sudoers.d/habits-deploy
    SUDOERS_TMP=/etc/sudoers.d/.habits-deploy.tmp
    cat >"$SUDOERS_TMP" <<EOF
# Managed by deploy-install.sh: allow the deploy user to switch nginx between
# the blue and green slots only (no arbitrary arguments, root-owned script).
${USER_NAME} ALL=(root) NOPASSWD: ${LIB}/habits-switch-slot blue, ${LIB}/habits-switch-slot green, ${LIB}/habits-switch-slot check
EOF
    chown root:root "$SUDOERS_TMP"
    chmod 440 "$SUDOERS_TMP"
    if command -v visudo >/dev/null 2>&1; then
        if ! visudo -cf "$SUDOERS_TMP" >/dev/null; then
            rm -f "$SUDOERS_TMP"
            fail "generated sudoers rule failed visudo validation"
        fi
    fi
    mv -f "$SUDOERS_TMP" "$SUDOERS"
    say "installed $SUDOERS (restricted to habits-switch-slot blue|green|check)"
else
    fail "/etc/sudoers.d is missing; install sudo so zero-downtime deploys can switch nginx slots"
fi

say "done. Check from your PC that the key can't open a shell (deploy/README.md)."
