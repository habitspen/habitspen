#!/usr/bin/env bash
# Runs on the server during a deploy, as the deploy user:
#   remote-deploy.sh <image tag>
# It is installed, with the files next to it, in /usr/local/lib/habits-deploy/
# by deploy-install.sh (with sudo), and started by habits-deploy, the only
# command GitHub's deploy key may run. habits-deploy first puts the new
# docker-compose.yml from the pipeline into ~/habit-tracker/incoming/.
#
# True zero-downtime blue/green deploy:
# 1. Checks, changing nothing: the .env settings, the new compose file (first
#    against compose-policy.py: only what this app's stack needs), nginx
#    blue/green slot switching, the new images and the backup bucket. Anything
#    missing stops the deploy here, with a message, and the site keeps running.
# 2. Prepares & starts the inactive slot: keeps PostgreSQL running untouched
#    when its image fingerprint and settings did not change, runs migrations
#    with --no-deps, copies old SQLite data once if needed, and starts the new
#    version in the inactive blue/green slot alongside the running live slot.
# 3. Verifies & switches atomically: waits until the new slot's detailed API
#    health check and web app both answer; if either fails, removes only the
#    new slot while the previous slot keeps serving uninterrupted. Once healthy,
#    atomically reloads nginx onto the new slot via habits-switch-slot, drains
#    and stops the old slot, updates watchdog (and backup only if changed), and
#    prints the health summary.
set -euo pipefail

TAG="${1:?usage: remote-deploy.sh <image tag>}"
HERE="$(cd "$(dirname "$(readlink -f "$0")")" && pwd)"
DIR="$HOME/habit-tracker"
INCOMING="$DIR/incoming"
UPSTREAMS_FILE="/etc/nginx/conf.d/habits-upstreams.conf"
cd "$DIR"

say() { printf '[deploy] %s\n' "$*"; }
stop_unchanged() {
    printf '\n[deploy] STOPPED before changing anything: %s\n' "$*"
    say "The site keeps running the version it had."
    exit 1
}
env_value() { { grep -E "^$1=" .env 2>/dev/null || true; } | tail -n 1 | cut -d= -f2-; }
set_env() {
    { grep -v "^$1=" .env || true; if [ -n "$2" ]; then echo "$1=$2"; fi; } >.env.tmp
    chmod 600 .env.tmp
    mv .env.tmp .env
}
# Nothing here reads stdin. (When this script still arrived on stdin through
# "bash -s", "docker compose run" swallowed the rest of it and the deploy
# ended early without an error.)
compose() { docker compose "$@" </dev/null; }
# The new compose file, before it is put in place.
new_compose() {
    IMAGE_TAG="$TAG" docker compose --project-directory "$DIR" -f "$INCOMING/docker-compose.yml" "$@" </dev/null
}

slot_api_service() {
    if [ "$1" = green ]; then echo api-green; else echo api-blue; fi
}
slot_web_service() {
    if [ "$1" = green ]; then echo web-green; else echo web-blue; fi
}
slot_api_port() {
    local port
    if [ "$1" = green ]; then
        port="$(env_value API_GREEN_PORT)"
        echo "${port:-18001}"
    else
        port="$(env_value API_PORT)"
        echo "${port:-18000}"
    fi
}
slot_web_port() {
    local port
    if [ "$1" = green ]; then
        port="$(env_value WEB_GREEN_PORT)"
        echo "${port:-13001}"
    else
        port="$(env_value WEB_PORT)"
        echo "${port:-13000}"
    fi
}
current_nginx_slot() {
    local green_port
    green_port="$(slot_api_port green)"
    if [ -f "$UPSTREAMS_FILE" ] && grep -q "127\.0\.0\.1:${green_port};" "$UPSTREAMS_FILE"; then
        echo green
    else
        echo blue
    fi
}
any_api_running() {
    local name
    for name in habit-tracker-api-blue-1 habit-tracker-api-green-1 habit-tracker-api-1; do
        if [ "$(docker inspect --format '{{.State.Running}}' "$name" 2>/dev/null || true)" = "true" ]; then
            return 0
        fi
    done
    return 1
}

# ------------------------------------------------------------------ 1. checks

[ -f "$INCOMING/docker-compose.yml" ] ||
    stop_unchanged "the new deploy files are missing from $INCOMING (the pipeline copies them there first)."
[ -f .env ] || stop_unchanged "$DIR/.env is missing. Run setup-server.sh (deploy/README.md)."
command -v python3 >/dev/null || stop_unchanged "python3 is missing; the deploy needs it to check the compose file."

missing=()
for name in APP_UID APP_GID POSTGRES_PASSWORD BACKUP_ENCRYPTION_KEY \
    BACKUP_S3_ENDPOINT BACKUP_S3_REGION BACKUP_S3_BUCKET BACKUP_S3_KEY_ID BACKUP_S3_SECRET; do
    [ -n "$(env_value "$name")" ] || missing+=("$name")
done
[ ${#missing[@]} -eq 0 ] || stop_unchanged "the server's .env has no ${missing[*]}.
This version runs on PostgreSQL with off-site backups, which need a one-time setup first:
deploy/README.md, 'Moving to PostgreSQL'. Then re-run this deploy."
[[ "$(env_value POSTGRES_PASSWORD)" =~ ^[A-Za-z0-9]{24,}$ ]] ||
    stop_unchanged "POSTGRES_PASSWORD in .env must be at least 24 letters and digits (setup-server.sh makes one)."
[[ "$(env_value BACKUP_ENCRYPTION_KEY)" =~ ^[0-9a-f]{64}$ ]] ||
    stop_unchanged "BACKUP_ENCRYPTION_KEY in .env must be 64 characters 0-9 a-f (setup-server.sh makes one)."
# Each part of the app logs in to the database with its own role
# (backend/app/db_roles.py); the deploy's migrate step sets their passwords.
missing=()
for name in DB_OWNER_PASSWORD DB_APP_PASSWORD DB_HOUSEKEEPING_PASSWORD DB_BACKUP_PASSWORD DB_WATCHDOG_PASSWORD; do
    [[ "$(env_value "$name")" =~ ^[A-Za-z0-9]{24,}$ ]] || missing+=("$name")
done
[ ${#missing[@]} -eq 0 ] || stop_unchanged "the server's .env has no ${missing[*]} (or one shorter than 24 letters and digits).
This version gives each part of the app its own database login. Run the new setup-server.sh
on the server once, which adds them (deploy/README.md, 'Database roles'), then re-run this deploy."
APP_UID="$(env_value APP_UID)"
[ "$APP_UID" = "$(id -u)" ] ||
    stop_unchanged "APP_UID in .env is $APP_UID but this user is $(id -u). The containers run as APP_UID and must own the data folders."
for folder in postgres backup; do
    if [ -e "$folder" ] && [ "$(stat -c %u "$folder")" != "$APP_UID" ]; then
        stop_unchanged "$DIR/$folder belongs to user $(stat -c %u "$folder"), not $APP_UID."
    fi
done

if ! problem="$(new_compose --profile blue --profile green --profile deploy --profile tools config --quiet 2>&1)"; then
    stop_unchanged "the new docker-compose.yml doesn't work with this server's .env: $problem"
fi
# Only what this app's stack needs: its own images at this tag, its own data
# folders, no privileges, ports on 127.0.0.1 (compose-policy.py says why).
say "Checking what the new compose file asks for"
python3 "$HERE/compose-policy.py" "$INCOMING/docker-compose.yml" "$DIR" "$TAG" ||
    stop_unchanged "the new docker-compose.yml asks for something deploys don't allow (listed above).
If that is intended, change deploy/compose-policy.py and install it on the server first
(deploy/README.md, 'Updating the deploy scripts')."

say "Checking nginx blue/green slot switching"
if ! sudo -n "$HERE/habits-switch-slot" check; then
    stop_unchanged "nginx blue/green slot switching is not ready on this server.
Install the updated deploy scripts and nginx files first (deploy/README.md,
'Updating the deploy scripts' and 'nginx'), then re-run this deploy."
fi

# The stack's network has a fixed address range (docker-compose.yml, "networks"):
# the api believes forwarded visitor addresses only from its gateway. Make sure
# the range is free before anything changes.
NETWORK=habit-tracker-net
PREFIX="$(env_value HABITS_SUBNET_PREFIX)"
SUBNET="${PREFIX:-10.89.47}.0/24"
ip_number() {
    local a b c d
    IFS=. read -r a b c d <<<"$1"
    echo $(((a << 24) + (b << 16) + (c << 8) + d))
}
overlaps() { # two IPv4 ranges like 10.0.0.0/8
    local l1="${1#*/}" l2="${2#*/}" s1 s2
    s1=$(($(ip_number "${1%/*}") & ((0xFFFFFFFF << (32 - l1)) & 0xFFFFFFFF)))
    s2=$(($(ip_number "${2%/*}") & ((0xFFFFFFFF << (32 - l2)) & 0xFFFFFFFF)))
    [ "$s1" -le $((s2 + (1 << (32 - l2)) - 1)) ] && [ "$s2" -le $((s1 + (1 << (32 - l1)) - 1)) ]
}
if existing="$(docker network inspect "$NETWORK" --format '{{range .IPAM.Config}}{{.Subnet}}{{end}}' 2>/dev/null)"; then
    [ "$existing" = "$SUBNET" ] ||
        stop_unchanged "the network $NETWORK exists with $existing, not $SUBNET. Remove it (docker network rm $NETWORK) or set HABITS_SUBNET_PREFIX in .env to match."
else
    taken="$(docker network ls -q | xargs -r docker network inspect --format '{{.Name}} {{range .IPAM.Config}}{{.Subnet}} {{end}}' 2>/dev/null || true)
$(ip -4 -o addr show 2>/dev/null | awk '{print $2, $4}' || true)"
    while read -r name ranges; do
        for range in $ranges; do
            if [[ "$range" =~ ^[0-9.]+/[0-9]+$ ]] && overlaps "$range" "$SUBNET"; then
                stop_unchanged "the address range $SUBNET for the habit tracker's network is already used by $name ($range).
Pick a free one: set HABITS_SUBNET_PREFIX in .env to three numbers like 10.89.48 (deploy/README.md)."
            fi
        done
    done <<<"$taken"
fi
# Retry transient ghcr.io/network resets (tracker P25); Docker resumes layers
# that already finished downloading.
say "Downloading the new images ($TAG)"
pull_ok=0
for attempt in 1 2 3; do
    if new_compose --profile blue --profile green --profile deploy --profile tools pull --policy missing --quiet; then
        pull_ok=1
        break
    fi
    if [ "$attempt" -lt 3 ]; then
        wait_s=$((attempt * 5))
        say "Image download failed (attempt $attempt of 3); retrying in ${wait_s}s..."
        sleep "$wait_s"
    fi
done
[ "$pull_ok" -eq 1 ] || stop_unchanged "the new images could not be downloaded after 3 attempts."

# New, empty folders, made by this user so the containers (running as this
# user) can write them. Docker would otherwise create them owned by root.
mkdir -p postgres backup/status backup/scratch

say "Checking the backup storage"
set +e
new_compose run --rm --no-deps backup habits-backup check-storage
storage=$?
set -e
RESTORE=""
case "$storage" in
    0) ;;
    4)
        RESTORE="$(env_value RESTORE_FROM_BACKUP)"
        [ -n "$RESTORE" ] || stop_unchanged "this server has no database yet, but the backup bucket already holds backups.
To restore them here, add the line RESTORE_FROM_BACKUP=latest to .env and re-run this deploy
(deploy/README.md, 'After losing the server'). To start with an empty database instead,
set BACKUP_S3_FOLDER in .env to a new folder name."
        ;;
    *) stop_unchanged "the backup storage check failed (see the messages above): either the BACKUP_ lines in .env,
or Docker couldn't start the check container (a message from Docker above)." ;;
esac

# ------------------------------------------------------------------ 2. switch

PREVIOUS="$(env_value IMAGE_TAG)"
PREVIOUS_PROFILES="$(env_value COMPOSE_PROFILES)"
ACTIVE_SLOT="$(current_nginx_slot)"
if any_api_running; then
    if [ "$ACTIVE_SLOT" = blue ]; then TARGET_SLOT=green; else TARGET_SLOT=blue; fi
else
    TARGET_SLOT="$ACTIVE_SLOT"
fi
ACTIVE_API_PORT="$(slot_api_port "$ACTIVE_SLOT")"
ACTIVE_WEB_PORT="$(slot_web_port "$ACTIVE_SLOT")"
TARGET_API_SVC="$(slot_api_service "$TARGET_SLOT")"
TARGET_WEB_SVC="$(slot_web_service "$TARGET_SLOT")"
TARGET_API_PORT="$(slot_api_port "$TARGET_SLOT")"
TARGET_WEB_PORT="$(slot_web_port "$TARGET_SLOT")"
SWITCHED=0
OLD_STOPPED=0

if [ -f docker-compose.yml ]; then
    cp docker-compose.yml docker-compose.previous.yml
fi
cp "$INCOMING/docker-compose.yml" docker-compose.yml
# The backups tool you run by hand: the copy installed with these scripts
# (never one sent by the pipeline, since you run it yourself).
install -m 755 "$HERE/backups.sh" backups.sh
set_env IMAGE_TAG "$TAG"

# The API's detailed health check answers 200 while the database answers
# (503 when it doesn't). Only this server can reach it: nginx refuses it. A
# version from before it (going back to one) answers 404, and its plain
# /api/health is used instead.
api_healthy() {
    local port="$1" code
    code="$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:${port}/api/health/details" 2>/dev/null || true)"
    case "$code" in
        200) return 0 ;;
        404) curl -fsS "http://127.0.0.1:${port}/api/health" >/dev/null 2>&1 ;;
        *) return 1 ;;
    esac
}

slot_healthy_once() {
    local port_api="$1" port_web="$2"
    api_healthy "$port_api" && curl -fsS -o /dev/null "http://127.0.0.1:${port_web}/login" >/dev/null 2>&1
}

wait_until_healthy() {
    local port_api="$1" port_web="$2" _
    for _ in $(seq 1 60); do
        if slot_healthy_once "$port_api" "$port_web"; then
            return 0
        fi
        sleep 1
    done
    return 1
}

# Deterministic fingerprint of the postgres image's packages, WAL-G and backup
# script, plus a hash of a service's resolved non-image compose settings. When
# both match the running container, we keep PostgreSQL / backup running instead
# of interrupting the database on routine app deploys.
postgres_image_fingerprint() {
    docker run --rm --user "$(id -u):$(id -g)" --entrypoint cat \
        "ghcr.io/habitspen/habitspen-postgres:$TAG" /etc/habits-postgres-fingerprint 2>/dev/null || true
}

container_fingerprint() {
    docker exec "$1" cat /etc/habits-postgres-fingerprint 2>/dev/null || true
}

service_config_hash() {
    local svc="$1"
    COMPOSE_PROFILES="" compose config --format json 2>/dev/null | python3 -c '
import hashlib, json, sys
svc = sys.argv[1]
data = json.load(sys.stdin).get("services", {}).get(svc, {})
data.pop("image", None)
data.pop("pull_policy", None)
print(hashlib.sha256(json.dumps(data, sort_keys=True).encode()).hexdigest())
' "$svc"
}

postgres_unchanged() {
    local want_fp="$1" want_hash="$2" state cur_fp cur_hash
    [ -n "$want_fp" ] && [ -n "$want_hash" ] && [ -f .postgres-config-hash ] || return 1
    state="$(docker inspect --format '{{.State.Running}} {{if .State.Health}}{{.State.Health.Status}}{{end}}' habit-tracker-postgres-1 2>/dev/null || true)"
    [ "$state" = "true healthy" ] || return 1
    cur_fp="$(container_fingerprint habit-tracker-postgres-1)"
    cur_hash="$(cat .postgres-config-hash 2>/dev/null || true)"
    [ "$cur_fp" = "$want_fp" ] && [ "$cur_hash" = "$want_hash" ]
}

backup_unchanged() {
    local want_fp="$1" want_hash="$2" state cur_fp cur_hash
    [ -n "$want_fp" ] && [ -n "$want_hash" ] && [ -f .backup-config-hash ] || return 1
    state="$(docker inspect --format '{{.State.Running}}' habit-tracker-backup-1 2>/dev/null || true)"
    [ "$state" = "true" ] || return 1
    cur_fp="$(container_fingerprint habit-tracker-backup-1)"
    cur_hash="$(cat .backup-config-hash 2>/dev/null || true)"
    [ "$cur_fp" = "$want_fp" ] && [ "$cur_hash" = "$want_hash" ]
}

# The detailed check's summary, for the deploy's log: database, disk,
# backups, restore check, clean-up job, watchdog and its open alerts.
health_summary() {
    local port="$1"
    curl -s "http://127.0.0.1:${port}/api/health/details" 2>/dev/null | python3 -c '
import json, sys
try:
    found = json.load(sys.stdin)
except ValueError:
    sys.exit(0)
print("[deploy] Health: " + str(found.get("status", "unknown")))
for line in found.get("summary", []):
    print("[deploy]   " + str(line))
' || true
}

go_back() {
    say "FAILED: $1"
    compose --profile "$TARGET_SLOT" logs --tail 30 postgres "$TARGET_API_SVC" "$TARGET_WEB_SVC" 2>/dev/null || true
    if [ -z "$PREVIOUS" ] || [ "$PREVIOUS" = "$TAG" ]; then
        compose --profile "$TARGET_SLOT" rm -sf "$TARGET_API_SVC" "$TARGET_WEB_SVC" >/dev/null 2>&1 || true
        say "There is no earlier version to go back to."
        exit 1
    fi
    say "Going back to $PREVIOUS"
    if [ "$SWITCHED" = 1 ]; then
        sudo -n "$HERE/habits-switch-slot" "$ACTIVE_SLOT" || true
    fi
    if [ "$TARGET_SLOT" != "$ACTIVE_SLOT" ] || [ "$OLD_STOPPED" = 1 ]; then
        compose --profile "$TARGET_SLOT" rm -sf "$TARGET_API_SVC" "$TARGET_WEB_SVC" >/dev/null 2>&1 || true
    fi
    if [ -f docker-compose.previous.yml ]; then
        cp docker-compose.previous.yml docker-compose.yml
    fi
    set_env IMAGE_TAG "$PREVIOUS"
    set_env COMPOSE_PROFILES "$PREVIOUS_PROFILES"
    if [ "$OLD_STOPPED" = 0 ] && slot_healthy_once "$ACTIVE_API_PORT" "$ACTIVE_WEB_PORT"; then
        say "Back on $PREVIOUS, and it answers."
        exit 1
    fi
    compose up -d --remove-orphans || true
    if wait_until_healthy "$ACTIVE_API_PORT" "$ACTIVE_WEB_PORT"; then
        say "Back on $PREVIOUS, and it answers."
    else
        say "Back on $PREVIOUS, but it does not answer either. Check: docker compose ps; docker compose logs"
    fi
    exit 1
}
step() {
    local what="$1"
    shift
    say "$what"
    "$@" || go_back "$what"
}

if [ -n "$RESTORE" ]; then
    # Into a side folder first, so a failed restore never leaves half a database.
    rm -rf postgres/18/restoring
    step "Restoring the database from the backups ($RESTORE)" \
        compose --profile tools run --rm --no-deps restore habits-backup restore-into /var/lib/postgresql/18/restoring "$RESTORE"
    mv postgres/18/restoring postgres/18/docker
    set_env RESTORE_FROM_BACKUP ""
fi

PG_FINGERPRINT="$(postgres_image_fingerprint)"
PG_CONFIG_HASH="$(service_config_hash postgres)"
if postgres_unchanged "$PG_FINGERPRINT" "$PG_CONFIG_HASH"; then
    say "Database image and settings unchanged; keeping PostgreSQL running (zero interruption)"
else
    step "Starting the database" compose up -d --wait --wait-timeout 300 postgres
    printf '%s\n' "$PG_CONFIG_HASH" >.postgres-config-hash
fi

# --no-deps: postgres is already healthy above, and without --no-deps Compose
# would recreate postgres whenever IMAGE_TAG changed even if nothing changed.
step "Updating the tables (migrations)" compose --profile deploy run --rm --no-deps migrate

if [ -f data/habits.db ]; then
    set +e
    compose --profile deploy run --rm --no-deps import-sqlite python -m app.sqlite_import status
    copy=$?
    set -e
    case "$copy" in
        0) ;;
        3)
            # The old version must not write to SQLite during or after the copy.
            OLD_STOPPED=1
            step "Stopping the old version for the copy" compose -f docker-compose.previous.yml stop api web
            step "Copying the SQLite data into PostgreSQL" compose --profile deploy run --rm --no-deps import-sqlite
            TARGET_SLOT=blue
            TARGET_API_SVC="$(slot_api_service "$TARGET_SLOT")"
            TARGET_WEB_SVC="$(slot_web_service "$TARGET_SLOT")"
            TARGET_API_PORT="$(slot_api_port "$TARGET_SLOT")"
            TARGET_WEB_PORT="$(slot_web_port "$TARGET_SLOT")"
            ;;
        *) go_back "checking whether the SQLite data needs copying" ;;
    esac
fi

step "Starting the new version in the $TARGET_SLOT slot" \
    compose --profile "$TARGET_SLOT" up -d --no-deps "$TARGET_API_SVC" "$TARGET_WEB_SVC"

# ------------------------------------------------------------------ 3. check & switch

say "Waiting for the $TARGET_SLOT slot (api :$TARGET_API_PORT, web :$TARGET_WEB_PORT) to become healthy"
if ! wait_until_healthy "$TARGET_API_PORT" "$TARGET_WEB_PORT"; then
    go_back "the new version did not become healthy"
fi

step "Switching nginx to the $TARGET_SLOT slot" sudo -n "$HERE/habits-switch-slot" "$TARGET_SLOT"
SWITCHED=1
set_env COMPOSE_PROFILES "$TARGET_SLOT"

if [ "$ACTIVE_SLOT" != "$TARGET_SLOT" ]; then
    OLD_API_SVC="$(slot_api_service "$ACTIVE_SLOT")"
    OLD_WEB_SVC="$(slot_web_service "$ACTIVE_SLOT")"
    say "Draining and stopping the previous $ACTIVE_SLOT slot"
    # Give old nginx workers a brief moment to finish in-flight requests, then
    # send SIGTERM so Uvicorn/Node exit gracefully before removal.
    sleep 3
    compose --profile "$ACTIVE_SLOT" stop -t 15 "$OLD_API_SVC" "$OLD_WEB_SVC" >/dev/null 2>&1 || true
    compose --profile "$ACTIVE_SLOT" rm -f "$OLD_API_SVC" "$OLD_WEB_SVC" >/dev/null 2>&1 || true
fi

# Clean up any legacy pre-blue/green api/web containers left over from an older release.
for legacy in habit-tracker-api-1 habit-tracker-web-1; do
    if docker inspect "$legacy" >/dev/null 2>&1; then
        docker stop -t 15 "$legacy" >/dev/null 2>&1 || true
        docker rm -f "$legacy" >/dev/null 2>&1 || true
    fi
done

BACKUP_CONFIG_HASH="$(service_config_hash backup)"
if backup_unchanged "$PG_FINGERPRINT" "$BACKUP_CONFIG_HASH"; then
    say "Backup container unchanged; keeping it running"
else
    step "Updating the backup container" compose up -d --no-deps backup
    printf '%s\n' "$BACKUP_CONFIG_HASH" >.backup-config-hash
fi

step "Updating the watchdog" compose up -d --no-deps watchdog

if [ -f data/habits.db ]; then
    compose --profile deploy run --rm --no-deps import-sqlite python -m app.sqlite_import confirm ||
        say "Warning: could not record that the copy went live; the next deploy does it."
fi
docker image prune -f >/dev/null
say "Deployed $TAG (active slot: $TARGET_SLOT)"
health_summary "$TARGET_API_PORT"
compose ps
