#!/usr/bin/env bash
# Prepares the server. Run it on the server as the user that deploys (not
# root):   bash setup-server.sh
# Safe to run again at any time: it only adds what is missing and never
# changes or overwrites a value that is already in ~/habit-tracker/.env.
set -euo pipefail

DIR="$HOME/habit-tracker"

command -v docker >/dev/null || { echo "Docker is not installed."; exit 1; }
docker compose version >/dev/null 2>&1 || { echo "Docker Compose (the 'docker compose' command) is not installed."; exit 1; }
docker ps >/dev/null 2>&1 || { echo "This user can't use Docker. Add them to the docker group: sudo usermod -aG docker \$USER, then log in again."; exit 1; }

# data: the old SQLite database (read once by the move to PostgreSQL, then kept)
# postgres: the PostgreSQL database; backup: backup status and restore scratch
mkdir -p "$DIR/data" "$DIR/postgres" "$DIR/backup/status" "$DIR/backup/scratch"
cd "$DIR"
touch .env
chmod 600 .env

has() { grep -qE "^$1=" .env; }
add() {
    if ! has "$1"; then
        printf '%s=%s\n' "$1" "$2" >>.env
        added+=("$1")
    fi
}
random_hex() { od -An -N"$1" -tx1 /dev/urandom | tr -d ' \n'; }
added=()

if [ ! -s .env ]; then
    cat >.env <<'EOF'
# Settings of the habit tracker on this server. Never commit or share this file.
EOF
fi
if ! has API_PORT; then
    printf '\n# Local ports the stack listens on (127.0.0.1 only). Keep in step with the nginx site.\n' >>.env
fi
add API_PORT 18000
add WEB_PORT 13000
add COMPOSE_PROFILES blue
if ! has APP_UID; then
    printf '\n# The containers run as this user, so the data folders belong to you.\n' >>.env
fi
add APP_UID "$(id -u)"
add APP_GID "$(id -g)"
if ! has IMAGE_TAG; then
    printf '\n# The version running here. Set by every deploy; empty until the first one,\n' >>.env
    printf '# so a failed first deploy has nothing to go back to and starts nothing.\n' >>.env
fi
add IMAGE_TAG ""

if ! has POSTGRES_PASSWORD; then
    printf '\n# The database password. Made here once; keep a copy in your password manager.\n' >>.env
fi
add POSTGRES_PASSWORD "$(random_hex 24)"

if ! has DB_OWNER_PASSWORD; then
    cat >>.env <<'EOF'

# The database's own logins, one per part of the app (deploy/README.md,
# "Database roles"). Each deploy sets them in the database; no need to keep a
# copy: after losing the server, new ones work as well.
EOF
fi
add DB_OWNER_PASSWORD "$(random_hex 24)"
add DB_APP_PASSWORD "$(random_hex 24)"
add DB_HOUSEKEEPING_PASSWORD "$(random_hex 24)"
add DB_BACKUP_PASSWORD "$(random_hex 24)"
add DB_WATCHDOG_PASSWORD "$(random_hex 24)"

if ! has BACKUP_ENCRYPTION_KEY; then
    cat >>.env <<'EOF'

# Off-site backups (deploy/README.md, "Backups").
# BACKUP_ENCRYPTION_KEY encrypts every backup before it leaves this server.
# Without it the backups can't be read: keep a copy OUTSIDE this server
# (password manager) or losing the server means losing the backups too.
EOF
fi
add BACKUP_ENCRYPTION_KEY "$(random_hex 32)"
if ! has BACKUP_S3_ENDPOINT; then
    printf '# The bucket and its key: fill these in from Backblaze (deploy/README.md).\n' >>.env
fi
add BACKUP_S3_ENDPOINT ""
add BACKUP_S3_REGION ""
add BACKUP_S3_BUCKET ""
add BACKUP_S3_FOLDER habits
add BACKUP_S3_KEY_ID ""
add BACKUP_S3_SECRET ""

if ! has HABITS_SENTRY_DSN; then
    cat >>.env <<'EOF'

# Monitoring (deploy/README.md, "Monitoring and alerts"). Fill in what you set
# up; an empty value switches that part off. HABITS_SENTRY_DSN: error reports
# to Sentry. The watchdog's alerts: HABITS_DISCORD_WEBHOOK_URL (your Discord
# channel's webhook link: a secret, anyone with it can post there),
# HABITS_ALERT_EMAIL (your address; needs the email setup, deploy/README.md
# "Email").
EOF
fi
add HABITS_SENTRY_DSN ""
add HABITS_DISCORD_WEBHOOK_URL ""
add HABITS_ALERT_EMAIL ""

if [ ${#added[@]} -gt 0 ]; then
    echo "Added to $DIR/.env: ${added[*]}"
else
    echo "$DIR/.env already has every setting; nothing changed."
fi

set -a
# shellcheck source=/dev/null
. ./.env
set +a
for port in "$API_PORT" "$((API_PORT + 1))" "$WEB_PORT" "$((WEB_PORT + 1))"; do
    if ss -ltn 2>/dev/null | awk '{print $4}' | grep -q ":$port\$"; then
        if ! docker ps --format '{{.Names}}' | grep -q '^habit-tracker-'; then
            echo "WARNING: port $port is already in use on this server. Pick other numbers in $DIR/.env"
            echo "         (and in the nginx site) before the first deploy."
        fi
    fi
done

empty=()
for name in BACKUP_S3_ENDPOINT BACKUP_S3_REGION BACKUP_S3_BUCKET BACKUP_S3_KEY_ID BACKUP_S3_SECRET; do
    [ -n "${!name:-}" ] || empty+=("$name")
done
if [ ${#empty[@]} -gt 0 ]; then
    echo
    echo "Still to fill in (deploy/README.md, 'Backups'): ${empty[*]}"
    echo "Edit with:  nano $DIR/.env"
    echo "Deploys stop, without changing anything, until they are filled in."
fi
echo
echo "Copy these two lines into your password manager now:"
grep -E '^(POSTGRES_PASSWORD|BACKUP_ENCRYPTION_KEY)=' .env
echo
echo "Ready: $DIR"
