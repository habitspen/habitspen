#!/usr/bin/env bash
# Backups of the habit tracker's database, by hand. Every deploy copies this
# file to ~/habit-tracker/backups.sh on the server. Run it there:
#
#   bash ~/habit-tracker/backups.sh status
#       Time of the last good backup, problems, the last restore check, and
#       the base backups in the bucket.
#   bash ~/habit-tracker/backups.sh backup-now
#       Take a base backup now (one is taken every day anyway).
#   bash ~/habit-tracker/backups.sh check [TIME]
#       Restore the latest backup (or the one as of TIME) into a throwaway
#       container, start it, compare the row counts with the live database,
#       and throw it away. The site keeps running.
#   bash ~/habit-tracker/backups.sh restore TIME|latest
#       Replace the live database with the backup as of TIME: undoes everything
#       after TIME. The site is down for a minute or two. The database it
#       replaces is kept in ~/habit-tracker/postgres-before-restore-<date>/.
#       The restored database then gets this version's roles and tables (the
#       deploy's migrate step) before the site starts.
#
# TIME needs its time zone, e.g. "2026-11-20 14:05:00+05:00" or
# "2026-11-20 09:05:00Z". See deploy/README.md, "Restoring".
set -euo pipefail

DIR="$HOME/habit-tracker"
cd "$DIR"

say() { printf '[backups] %s\n' "$*"; }
usage() { sed -n '2,22p' "$0" | sed 's/^# \{0,1\}//'; exit 2; }
env_value() { { grep -E "^$1=" .env 2>/dev/null || true; } | tail -n 1 | cut -d= -f2-; }

active_api_port() {
    local profile port
    profile="$(env_value COMPOSE_PROFILES)"
    if [ "$profile" = green ]; then
        port="$(env_value API_GREEN_PORT)"
        echo "${port:-18001}"
    else
        port="$(env_value API_PORT)"
        echo "${port:-18000}"
    fi
}

wait_until_healthy() {
    local port _
    port="$(active_api_port)"
    for _ in $(seq 1 60); do
        curl -fsS "http://127.0.0.1:${port}/api/health" >/dev/null 2>&1 && return 0
        sleep 1
    done
    return 1
}

start_active_stack() {
    local profile
    profile="$(env_value COMPOSE_PROFILES)"
    COMPOSE_PROFILES="${profile:-blue}" docker compose up -d
}

restore() {
    local when="$1" answer stamp aside
    if [ "${2:-}" != "--yes" ]; then
        say "This replaces the live database with the backup as of: $when"
        say "Every change after that moment is undone. The site is down meanwhile."
        read -r -p "[backups] Type yes to go on: " answer
        [ "$answer" = yes ] || { say "Nothing changed."; exit 1; }
    fi
    stamp="$(date -u +%Y%m%d-%H%M%S)"
    aside="postgres-before-restore-$stamp"

    say "Stopping the site"
    docker compose --profile blue --profile green stop web-blue api-blue web-green api-green backup >/dev/null 2>&1 || true
    for legacy in habit-tracker-api-1 habit-tracker-web-1; do
        docker stop "$legacy" >/dev/null 2>&1 || true
    done
    # The newest changes are in a WAL file the database hasn't sent yet.
    say "Sending the last changes to the bucket"
    if ! docker compose run --rm --no-deps backup habits-backup flush; then
        say "That failed, so a restore could miss the newest changes. Nothing changed; starting the site again."
        start_active_stack
        exit 1
    fi
    say "Stopping the database"
    docker compose stop postgres
    mkdir -p "$aside"
    mv postgres/18 "$aside/18"
    mkdir -p postgres/18
    say "Restoring (this replays the changes up to the chosen time)"
    if ! docker compose --profile tools run --rm --no-deps restore habits-backup restore-into /var/lib/postgresql/18/restoring "$when"; then
        say "The restore failed. Putting the database back as it was."
        rm -rf postgres/18
        mv "$aside/18" postgres/18
        rmdir "$aside"
        start_active_stack
        exit 1
    fi
    mv postgres/18/restoring postgres/18/docker
    # The copy has the roles and tables of its own time (a backup from before
    # an upgrade has older ones, or none of the app's roles): bring them up to
    # this version, as every deploy does, before the site starts.
    say "Bringing the restored database up to this version (its roles and tables)"
    if ! { docker compose up -d --wait --wait-timeout 300 postgres && docker compose --profile deploy run --rm --no-deps migrate; }; then
        say "That failed, so the site couldn't use it. Putting the database back as it was."
        docker compose stop postgres
        rm -rf postgres/18
        mv "$aside/18" postgres/18
        rmdir "$aside"
        start_active_stack
        exit 1
    fi
    say "Starting the site"
    start_active_stack
    if wait_until_healthy; then
        say "The site is back, on the restored database."
    else
        say "The site does not answer yet. Check: docker compose ps; docker compose logs"
    fi
    say "Taking a fresh base backup of the restored database"
    docker compose run --rm --no-deps backup habits-backup backup-now ||
        say "That failed; the backup container takes one within its next rounds."
    say "Done. The database it replaced is in $DIR/$aside (delete it once you are sure)."
    say "Phones notice the restore at their next sync and catch up by themselves:"
    if [ "$when" = latest ]; then
        say "they send everything they hold, then download everything again."
    else
        say "they keep only changes they never sent and download everything else again."
    fi
}

case "${1:-}" in
    status) docker compose run --rm --no-deps backup habits-backup status ;;
    backup-now) docker compose run --rm --no-deps backup habits-backup backup-now ;;
    check) docker compose run --rm --no-deps backup habits-backup check "${2:-latest}" ;;
    restore) [ -n "${2:-}" ] || usage; restore "$2" "${3:-}" ;;
    *) usage ;;
esac
