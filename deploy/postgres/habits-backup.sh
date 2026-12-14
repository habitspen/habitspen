#!/usr/bin/env bash
# habits-backup: continuous, encrypted, off-site backups of the habit tracker's
# PostgreSQL database with WAL-G. Part of the image in this folder; see
# deploy/README.md ("Backups") for the whole picture.
#
#   habits-backup run                  the "backup" container: daily base backup, status file
#                                      every few minutes, restore check every 30 days
#   habits-backup backup-now           take a base backup now
#   habits-backup status               print the status file and the backups in storage
#   habits-backup check [TIME]         restore into a scratch folder (latest, or as of TIME),
#                                      start it, compare row counts, throw it away
#   habits-backup restore-into DIR [TIME]
#                                      restore into an empty data folder and make it the new
#                                      database (deploy/backups.sh restore uses this)
#   habits-backup check-storage        settings and bucket usable? (run by every deploy)
#   habits-backup flush                send the WAL written so far now, and wait until it's there
#
# How the pieces fit:
# - The database's archive_command (deploy/docker-compose.yml) runs "habits-backup wal-push"
#   for every finished WAL file, at the latest every 60 seconds while anything changes.
# - A base backup (the whole database) is taken every BACKUP_EVERY_HOURS hours. A
#   restore needs one base backup plus the WAL written after it.
# - WAL-G compresses and then encrypts everything (libsodium, BACKUP_ENCRYPTION_KEY)
#   before it leaves the server. Only file names and sizes are readable in the bucket.
# - Nothing here ever deletes from the bucket, and the bucket's key can't: the bucket's
#   own rules (object lock + lifecycle) keep each file 30 days and then remove it.
#
# Every line it logs starts with the time and "backup:". The status file
# (STATUS_DIR/backup.json) holds the time of the last good backup for alerts.
#
# Logins: the live database is reached as PGUSER over the network. The backup
# container uses habits_backup (backend/app/db_roles.py): it reads every row,
# changes nothing, and may start base backups and mark restore points. A
# restored copy has the roles of its own time (a backup from before those
# roles existed has none of them), so it is reached as its superuser,
# POSTGRES_USER, over its own socket (restored_psql).
set -Eeuo pipefail

STATUS_DIR="${BACKUP_STATUS_DIR:-/backup/status}"
SCRATCH_DIR="${BACKUP_SCRATCH_DIR:-/backup/scratch}"
LIVE_PGDATA="${PGDATA:-/var/lib/postgresql/18/docker}"
BACKUP_EVERY_HOURS="${BACKUP_EVERY_HOURS:-24}"
RESTORE_CHECK_EVERY_DAYS="${RESTORE_CHECK_EVERY_DAYS:-30}"
LOOP_SECONDS="${BACKUP_LOOP_SECONDS:-300}"
# The running container keeps the bucket's list of base backups between its
# rounds (recent_backups_json) and asks the bucket again only after taking a
# base backup, after a start, and once LIST_EVERY_HOURS have passed. Each
# listing costs one list request plus a read of every base backup's details,
# and a Backblaze account without a card gets about 2,500 of each a day (deploy/README.md,
# "Backups"). Listing three times every round, as this script once did, used
# them all up on the third day and then failed every round until midnight UTC.
LIST_EVERY_HOURS="${BACKUP_LIST_EVERY_HOURS:-6}"
LIST_CACHE="${BACKUP_LIST_CACHE:-/tmp/habits-backup-list.json}"
TABLES="users, sessions, categories, habits, entries, day_notes"
EXIT_RESTORE_NEEDED=4

# The same query on the live database and on a restored copy: rows per table
# and each account's sync revision counter. (Every row: the backup role
# bypasses row-level security, and a restored copy is read as its superuser.)
COUNTS_SQL="SELECT json_build_object(
    'users', (SELECT count(*) FROM users),
    'sessions', (SELECT count(*) FROM sessions),
    'categories', (SELECT count(*) FROM categories),
    'habits', (SELECT count(*) FROM habits),
    'entries', (SELECT count(*) FROM entries),
    'day_notes', (SELECT count(*) FROM day_notes),
    'revs', (SELECT coalesce(json_object_agg(id, rev ORDER BY id), '{}') FROM users))::text"

log() { printf '%s backup: %s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$*" >&2; }
fail() { log "ERROR: $*"; exit 1; }
now_iso() { date -u +%Y-%m-%dT%H:%M:%SZ; }
iso_of() { date -u -d "@$1" +%Y-%m-%dT%H:%M:%SZ; }
epoch_of() { date -u -d "$1" +%s; }

# PostgreSQL's tools want the current user in /etc/passwd. The containers run
# as the server's own user id, which the image doesn't know: fake an entry
# (the official image's entrypoint does the same for initdb).
# WAL-G refuses to start without such an entry ("unknown userid"), so the
# database's archive_command goes through "habits-backup wal-push" too.
pretend_user() {
    getent passwd "$(id -u)" >/dev/null 2>&1 && return 0
    local wrapper
    for wrapper in /usr/lib/*/libnss_wrapper.so; do
        [ -s "$wrapper" ] || continue
        export LD_PRELOAD="$wrapper" NSS_WRAPPER_PASSWD="/tmp/habits-passwd" NSS_WRAPPER_GROUP="/tmp/habits-group"
        # Fixed files in /tmp (memory), written once per container.
        [ -s "$NSS_WRAPPER_PASSWD" ] ||
            printf 'postgres:x:%s:%s:PostgreSQL:/tmp:/bin/false\n' "$(id -u)" "$(id -g)" >"$NSS_WRAPPER_PASSWD"
        [ -s "$NSS_WRAPPER_GROUP" ] || printf 'postgres:x:%s:\n' "$(id -g)" >"$NSS_WRAPPER_GROUP"
        return 0
    done
}

require_config() {
    local missing=() name
    for name in AWS_ENDPOINT AWS_ACCESS_KEY_ID AWS_SECRET_ACCESS_KEY WALG_LIBSODIUM_KEY; do
        [ -n "${!name:-}" ] || missing+=("$name")
    done
    [[ "${WALG_S3_PREFIX:-}" =~ ^s3://[^/]+/.+ ]] || missing+=("BACKUP_S3_BUCKET")
    [ ${#missing[@]} -eq 0 ] ||
        fail "backup settings are missing (${missing[*]}). Fill in the BACKUP_ lines in ~/habit-tracker/.env (deploy/README.md)."
    [[ "$WALG_LIBSODIUM_KEY" =~ ^[0-9a-f]{64}$ ]] ||
        fail "BACKUP_ENCRYPTION_KEY must be 64 characters 0-9 a-f (setup-server.sh makes one)."
}

# ------------------------------------------------------------------ storage

# All base backups in the bucket folder, as WAL-G's JSON list ("[]" if none).
backups_json() {
    local out err
    err="$(mktemp)"
    if out="$(wal-g backup-list --json --detail 2>"$err")" && [[ "$out" == \[* ]]; then
        rm -f "$err"
        printf '%s' "$out"
        return 0
    fi
    if grep -qi "no backups found" "$err"; then
        rm -f "$err"
        printf '[]'
        return 0
    fi
    cat "$err" >&2
    rm -f "$err"
    fail "could not list the backups in the bucket"
}

# backups_json, kept for recent_backups_json. (Run inside "$(...)", where
# bash's -e is off: every failure exits by hand.)
fresh_backups_json() {
    local json tmp
    json="$(backups_json)" || exit 1
    # Without a writable /tmp nothing is kept, and every round asks again.
    if tmp="$(mktemp "$LIST_CACHE.XXXXXX" 2>/dev/null)"; then
        if printf '%s' "$json" >"$tmp"; then mv -f "$tmp" "$LIST_CACHE"; else rm -f "$tmp"; fi
    fi
    log "asked the bucket for its list of base backups"
    printf '%s' "$json"
}

# The list fresh_backups_json kept, while it is younger than
# LIST_EVERY_HOURS; else a new one.
recent_backups_json() {
    local mtime age
    mtime="$(stat -c %Y "$LIST_CACHE" 2>/dev/null)" || mtime=0
    age=$(($(date +%s) - mtime))
    if [ -s "$LIST_CACHE" ] && ((age >= 0 && age < LIST_EVERY_HOURS * 3600)); then
        cat "$LIST_CACHE"
    else
        fresh_backups_json
    fi
}

# The database's unique id, from its control file (works while it is stopped).
local_system_id() {
    LC_ALL=C pg_controldata "$1" | awk -F: '/Database system identifier/ { gsub(/ /, "", $2); print $2 }'
}

# Distinct database ids among the backups ("" if there are none).
system_ids_in() { grep -o '"system_identifier":[0-9]*' <<<"$1" | cut -d: -f2 | sort -u || true; }

# "name<TAB>finish epoch" of every backup of one database, oldest first.
backups_of() {
    local json="$1" id="$2" name finish
    jq -r --arg id "$id" '.[] | select((.system_identifier | tostring) == $id)
        | [.backup_name, .finish_time] | @tsv' <<<"$json" |
        while IFS=$'\t' read -r name finish; do
            printf '%s\t%s\n' "$name" "$(epoch_of "$finish")"
        done | sort -t$'\t' -k2,2n
}

# Refuses to work when the bucket folder holds another database's backups:
# mixing two databases' files there would spoil both.
refuse_foreign() {
    local json="$1" mine="$2" others
    others="$(system_ids_in "$json" | grep -vx "$mine" || true)"
    [ -z "$others" ] || fail "the bucket folder ${WALG_S3_PREFIX} holds backups of a different database (id ${others//$'\n'/, }; this one is ${mine}). Restore from them (deploy/README.md) or point BACKUP_S3_FOLDER at a new folder."
}

check_storage() {
    require_config
    pretend_user
    local out json ids mine count
    out="$(wal-g st check read 2>&1)" || { printf '%s\n' "$out" >&2; fail "can't read the bucket. Check the BACKUP_S3_ settings in .env."; }
    out="$(wal-g st check write 2>&1)" || { printf '%s\n' "$out" >&2; fail "can't write to the bucket. Check the BACKUP_S3_ settings and the key's permissions."; }
    json="$(backups_json)"
    ids="$(system_ids_in "$json")"
    count="$(jq length <<<"$json")"
    if [ -s "$LIVE_PGDATA/PG_VERSION" ]; then
        mine="$(local_system_id "$LIVE_PGDATA")"
        refuse_foreign "$json" "$mine"
        log "storage OK: ${WALG_S3_PREFIX} readable and writable, $count base backups of this database"
    elif [ -n "$ids" ]; then
        log "this server has no database yet, but ${WALG_S3_PREFIX} holds $count base backups"
        exit "$EXIT_RESTORE_NEEDED"
    else
        log "storage OK: ${WALG_S3_PREFIX} readable and writable and empty; a new database will start here"
    fi
}

# ------------------------------------------------------------------ live database

wait_for_db() {
    local _
    for _ in $(seq 1 60); do
        pg_isready -q && return 0
        sleep 2
    done
    fail "the database at ${PGHOST:-localhost} doesn't answer"
}

live_counts() { psql -XAtq -v ON_ERROR_STOP=1 -c "$COUNTS_SQL"; }

# psql to a restored copy, over its socket ($1), as its superuser.
restored_psql() {
    local sock="$1"
    shift
    psql -h "$sock" -U "${POSTGRES_USER:-postgres}" "$@"
}

# Waits until the WAL file $1 (and so everything before it) is in the bucket.
wait_archived() {
    local _
    for _ in $(seq 1 120); do
        [[ ! "$(psql -XAtq -c 'SELECT coalesce(last_archived_wal, $$$$) FROM pg_stat_archiver')" < "$1" ]] && return 0
        sleep 1
    done
    fail "WAL file $1 did not reach the bucket within 2 minutes"
}

# Finishes the current WAL file and waits until it is in the bucket: after
# this, every change made so far can be restored.
flush() {
    require_config
    pretend_user
    wait_for_db
    local segment
    # A switch finishes the current WAL file only if something was written to
    # it since the last one. On a database idle since then it does nothing and
    # names the current, empty file, which is never sent: the wait below would
    # time out (a restore on a quiet night stopped like that). A restore point
    # is a small WAL record, so there is always something to finish.
    segment="$(psql -XAtq -v ON_ERROR_STOP=1 \
        -c "SELECT pg_create_restore_point('flush-$(date -u +%Y%m%dT%H%M%SZ)')" \
        -c 'SELECT pg_walfile_name(pg_switch_wal())' | tail -n 1)"
    wait_archived "$segment"
    log "every change so far is in the bucket (up to WAL file $segment)"
}

backup_now() {
    require_config
    pretend_user
    wait_for_db
    local json mine
    mine="$(local_system_id "$LIVE_PGDATA")"
    # In the running container: its list from this round. Run by hand
    # (backups.sh backup-now, a container of its own): a fresh one.
    json="$(recent_backups_json)"
    refuse_foreign "$json" "$mine"
    log "base backup starting"
    # (sed drops WAL-G's line per copied file; it never fails, so the
    # pipeline's status is WAL-G's.)
    wal-g backup-push "$LIVE_PGDATA" 2>&1 | sed '\#^INFO: .* /#d' >&2 ||
        fail "base backup failed"
    json="$(fresh_backups_json)"
    write_status "$json"
}

# The status file, from the list of base backups given (else the kept one).
write_status() {
    local json="${1:-}" mine archive archived_at archived_wal failed_count failed_at failed_wal
    local newest newest_name="" newest_at="" count last_good="" problems=() ok tmp
    mine="$(local_system_id "$LIVE_PGDATA")"
    [ -n "$json" ] || json="$(recent_backups_json)"
    archive="$(psql -XAtq -F '|' -c "SELECT
        coalesce(to_char(last_archived_time AT TIME ZONE 'UTC', 'YYYY-MM-DD\"T\"HH24:MI:SS\"Z\"'), ''),
        coalesce(last_archived_wal, ''), failed_count,
        coalesce(to_char(last_failed_time AT TIME ZONE 'UTC', 'YYYY-MM-DD\"T\"HH24:MI:SS\"Z\"'), ''),
        coalesce(last_failed_wal, '') FROM pg_stat_archiver")" || archive="||0||"
    IFS='|' read -r archived_at archived_wal failed_count failed_at failed_wal <<<"$archive"

    newest="$(backups_of "$json" "$mine" | tail -n 1)"
    count="$(backups_of "$json" "$mine" | grep -c . || true)"
    if [ -n "$newest" ]; then
        newest_name="${newest%%$'\t'*}"
        newest_at="$(iso_of "${newest##*$'\t'}")"
        if (($(date +%s) - ${newest##*$'\t'} > (BACKUP_EVERY_HOURS + 2) * 3600)); then
            problems+=("the newest base backup is older than $((BACKUP_EVERY_HOURS + 2)) hours")
        fi
    else
        problems+=("there is no base backup yet")
    fi
    if [ -n "$failed_at" ] && [[ "$failed_at" > "$archived_at" ]]; then
        problems+=("sending WAL failed at $failed_at ($failed_wal); the database keeps it and retries")
    fi
    # The last good backup: the newest moment a restore can reach, i.e. the
    # later of the newest base backup and the newest WAL file sent off-site.
    last_good="$newest_at"
    [[ "$archived_at" > "$last_good" ]] && last_good="$archived_at"
    ok=true
    [ ${#problems[@]} -eq 0 ] || ok=false

    mkdir -p "$STATUS_DIR"
    tmp="$(mktemp "$STATUS_DIR/.backup.json.XXXXXX")"
    jq -n --arg updated "$(now_iso)" --arg started "${STARTED_AT:-}" --argjson ok "$ok" --arg last_good "$last_good" \
        --arg newest_name "$newest_name" --arg newest_at "$newest_at" --argjson count "${count:-0}" \
        --arg archived_at "$archived_at" --arg archived_wal "$archived_wal" \
        --argjson failed_count "${failed_count:-0}" --arg failed_at "$failed_at" --arg failed_wal "$failed_wal" \
        --arg storage "$WALG_S3_PREFIX" \
        '{updated_at: $updated, started_at: ($started | select(. != "") // null), ok: $ok,
          problems: $ARGS.positional,
          last_good_backup_at: ($last_good | select(. != "") // null),
          newest_base_backup: {name: ($newest_name | select(. != "") // null),
                               finished_at: ($newest_at | select(. != "") // null)},
          base_backups_in_storage: $count,
          wal_archiving: {last_archived_at: ($archived_at | select(. != "") // null),
                          last_archived_wal: ($archived_wal | select(. != "") // null),
                          failed_count: $failed_count,
                          last_failed_at: ($failed_at | select(. != "") // null),
                          last_failed_wal: ($failed_wal | select(. != "") // null)},
          storage: $storage}' --args "${problems[@]}" >"$tmp"
    chmod 644 "$tmp"
    mv -f "$tmp" "$STATUS_DIR/backup.json"
    if [ "$ok" = true ]; then
        log "OK: last good backup at ${last_good}; newest base backup ${newest_name} at ${newest_at}; WAL sent up to ${archived_wal:-none} at ${archived_at:-never}"
    else
        log "PROBLEM: ${problems[*]}; last good backup at ${last_good:-never}"
    fi
}

# ------------------------------------------------------------------ restores

# A time with an explicit zone ("2026-11-20 14:05+05", "...Z", "... UTC"), as epoch.
parse_time() {
    local value="$1"
    [[ "$value" =~ (Z|UTC|[+-][0-9]{2}(:?[0-9]{2})?)$ ]] ||
        fail "give the time with its zone, e.g. \"2026-11-20 14:05:00+05:00\" or \"2026-11-20 09:05:00Z\""
    date -u -d "$value" +%s 2>/dev/null || fail "can't read the time \"$value\""
}

# Restores a base backup plus WAL into DIR and starts it until it is a normal
# database again. $2: "latest", "point:NAME" (a restore point) or "time:EPOCH".
# $3: "archive" makes the result send its own WAL to the bucket (it becomes
# the live database); "no-archive" keeps a throwaway copy from touching it.
# Leaves the server running on the socket folder printed on stdout.
restore_and_start() {
    local dir="$1" target="$2" archive="$3" json mine="${4:-}" chosen name sock lines
    json="$(backups_json)"
    if [ -z "$mine" ]; then
        mine="$(system_ids_in "$json")"
        [ -n "$mine" ] || fail "there are no backups in ${WALG_S3_PREFIX}"
        [ "$(wc -l <<<"$mine")" -eq 1 ] || fail "${WALG_S3_PREFIX} holds backups of several databases; can't choose"
    fi
    lines="$(backups_of "$json" "$mine")"
    [ -n "$lines" ] || fail "no base backups of this database in ${WALG_S3_PREFIX}"
    case "$target" in
        time:*)
            # The newest base backup that finished before the chosen time.
            chosen="$(awk -F'\t' -v t="${target#time:}" '$2 < t { line = $0 } END { print line }' <<<"$lines")"
            [ -n "$chosen" ] || fail "no base backup is older than $(iso_of "${target#time:}"); the oldest finished at $(iso_of "$(head -n 1 <<<"$lines" | cut -f2)")"
            ;;
        *) chosen="$(tail -n 1 <<<"$lines")" ;;
    esac
    name="${chosen%%$'\t'*}"
    log "restoring base backup $name (finished $(iso_of "${chosen##*$'\t'}")) into $dir"
    mkdir -p "$dir"
    chmod 700 "$dir"
    wal-g backup-fetch "$dir" "$name" 2>&1 | sed '\#^INFO: .* /#d' >&2 || fail "fetching $name failed"

    cp "$dir/postgresql.auto.conf" "$dir/postgresql.auto.conf.before-restore"
    {
        echo "# Added by habits-backup for this restore only."
        echo "restore_command = 'wal-g wal-fetch \"%f\" \"%p\"'"
        echo "recovery_target_timeline = 'latest'"
        echo "recovery_target_action = 'promote'"
        case "$target" in
            point:*) echo "recovery_target_name = '${target#point:}'" ;;
            # PostgreSQL's own format: "2026-11-20 09:05:00+00".
            time:*) echo "recovery_target_time = '$(date -u -d "@${target#time:}" '+%Y-%m-%d %H:%M:%S+00')'" ;;
        esac
    } >>"$dir/postgresql.auto.conf"
    touch "$dir/recovery.signal"

    sock="$(mktemp -d /tmp/restore-socket.XXXXXX)"
    # Only a socket in /tmp, no network. (max_connections etc. stay as they
    # were: replaying refuses settings lower than the original's.)
    local options="-c listen_addresses='' -c unix_socket_directories='$sock' -c shared_buffers=64MB"
    if [ "$archive" = archive ]; then
        options+=" -c archive_mode=on -c archive_command='habits-backup wal-push %p' -c archive_timeout=60 -c wal_recycle=off"
    else
        options+=" -c archive_mode=off"
    fi
    log "replaying WAL from the bucket"
    if ! pg_ctl -D "$dir" -l "$dir.log" -w -t 3600 -o "$options" start >/dev/null; then
        tail -n 20 "$dir.log" >&2 || true
        fail "the restored database did not start (log above)"
    fi
    local _
    for _ in $(seq 1 1800); do
        if [ "$(restored_psql "$sock" -XAtq -c 'SELECT pg_is_in_recovery()' 2>/dev/null)" = f ]; then
            log "restored: the copy is a normal database again"
            printf '%s\n' "$sock"
            return 0
        fi
        pg_ctl -D "$dir" status >/dev/null || { tail -n 20 "$dir.log" >&2; fail "the restored database stopped (log above)"; }
        sleep 1
    done
    fail "the restored database was still replaying after 30 minutes"
}

stop_restored() {
    # Also called when it already stopped (the cleanup trap); quietly.
    pg_ctl -D "$1" -m fast -w stop >/dev/null 2>&1 || true
}

# Throwaway restore: latest (exact comparison with the live database) or as of a time.
check() {
    require_config
    pretend_user
    local when="${1:-latest}" target live="" point dir sock restored result ok=false mine
    wait_for_db
    mine="$(local_system_id "$LIVE_PGDATA")"
    if [ "$when" = latest ]; then
        # Freeze writes for a moment, count, and mark that moment in the WAL.
        # The restore stops exactly there, so the counts must match exactly.
        point="check-$(date -u +%Y%m%dT%H%M%SZ)"
        local out segment
        out="$(psql -XAtq -v ON_ERROR_STOP=1 <<SQL
BEGIN;
LOCK TABLE $TABLES IN SHARE MODE;
$COUNTS_SQL;
SELECT pg_create_restore_point('$point');
COMMIT;
SELECT pg_walfile_name(pg_switch_wal());
SQL
)"
        live="$(sed -n 1p <<<"$out")"
        segment="$(sed -n 3p <<<"$out")"
        log "live database at restore point $point: $live"
        # Wait until the WAL holding that moment is in the bucket.
        wait_archived "$segment"
        target="point:$point"
    else
        target="time:$(parse_time "$when")"
        # The WAL up to now must be in the bucket for a recent time to be reachable.
        flush
        live="$(live_counts)"
    fi

    mkdir -p "$SCRATCH_DIR"
    dir="$(mktemp -d "$SCRATCH_DIR/restore-check.XXXXXX")"
    # shellcheck disable=SC2064
    trap "stop_restored '$dir/data'; rm -rf '$dir'" EXIT
    sock="$(restore_and_start "$dir/data" "$target" no-archive "$mine")"
    restored="$(restored_psql "$sock" -XAtq -v ON_ERROR_STOP=1 -c "$COUNTS_SQL")"
    stop_restored "$dir/data"

    printf '\n%-12s %10s %10s\n' "" "restored" "live now" >&2
    local key
    for key in users sessions categories habits entries day_notes; do
        printf '%-12s %10s %10s\n' "$key" "$(jq -r ".$key" <<<"$restored")" "$(jq -r ".$key" <<<"$live")" >&2
    done
    printf '%-12s %s\n%-12s %s\n\n' "revisions" "restored $(jq -c .revs <<<"$restored")" "" "live now $(jq -c .revs <<<"$live")" >&2

    if [ "$when" = latest ]; then
        if [ "$(jq -S -c . <<<"$restored")" = "$(jq -S -c . <<<"$live")" ]; then
            ok=true
            result="restore check passed: the latest backup restores and matches the live database exactly"
        else
            result="restore check FAILED: the restored copy differs from the live database"
        fi
        mkdir -p "$STATUS_DIR"
        local tmp
        tmp="$(mktemp "$STATUS_DIR/.restore-check.json.XXXXXX")"
        jq -n --arg at "$(now_iso)" --argjson ok "$ok" --arg message "$result" \
            --argjson restored "$restored" --argjson live "$live" \
            '{checked_at: $at, ok: $ok, message: $message, restored: $restored, live: $live}' >"$tmp"
        chmod 644 "$tmp"
        mv -f "$tmp" "$STATUS_DIR/restore-check.json"
        log "$result"
        [ "$ok" = true ]
    else
        log "restore as of $(iso_of "${target#time:}") worked; counts above (live now is for comparison)"
    fi
}

# Restore into an empty data folder and make it the live database from then on.
restore_into() {
    require_config
    pretend_user
    local dir="$1" when="${2:-latest}" target sock
    [ -z "$(ls -A "$dir" 2>/dev/null)" ] || fail "$dir is not empty"
    if [ "$when" = latest ]; then target=latest; else target="time:$(parse_time "$when")"; fi
    sock="$(restore_and_start "$dir" "$target" archive)"
    # The copy keeps the password it had when it was backed up; use this
    # server's (PGUSER is the superuser in the restore container). The app's
    # own roles, and their passwords, are brought up to date by the migrate
    # step that follows every restore (remote-deploy.sh, backups.sh).
    restored_psql "$sock" -XAtq -v ON_ERROR_STOP=1 \
        -c "ALTER ROLE \"${PGUSER}\" PASSWORD '${PGPASSWORD}'" >/dev/null
    # A new identity, so phones notice the server went back in time
    # (backend/app/models.py, DatabaseIdentity). Restored to the latest moment
    # (a lost server), they send everything they hold, which brings back the
    # last changes; restored to an earlier time on purpose, they keep only the
    # changes they never sent, so the restore isn't undone by them. A backup
    # from before the table existed gets a fresh identity from the migration.
    local after=discard
    [ "$when" = latest ] && after=resend
    restored_psql "$sock" -XAtq -v ON_ERROR_STOP=1 -c "DO \$\$ BEGIN
        IF to_regclass('public.database_identity') IS NOT NULL THEN
            UPDATE database_identity SET id = gen_random_uuid(), after_restore = '$after';
        END IF;
    END \$\$" >/dev/null
    log "restored database: $(restored_psql "$sock" -XAtq -c "$COUNTS_SQL")"
    log "new database identity: $(restored_psql "$sock" -XAtq -c 'SELECT id, after_restore FROM database_identity' 2>/dev/null || echo 'none yet (the migration adds it)')"
    stop_restored "$dir"
    mv -f "$dir/postgresql.auto.conf.before-restore" "$dir/postgresql.auto.conf"
    rm -f "$dir.log"
    log "restore finished; the database in $dir is ready to start"
}

status() {
    require_config
    pretend_user
    echo "== Status file ($STATUS_DIR/backup.json)"
    jq . "$STATUS_DIR/backup.json" 2>/dev/null || echo "(none yet)"
    echo "== Last restore check ($STATUS_DIR/restore-check.json)"
    jq '{checked_at, ok, message}' "$STATUS_DIR/restore-check.json" 2>/dev/null || echo "(none yet)"
    echo "== Base backups in ${WALG_S3_PREFIX}"
    backups_json | jq -r '.[] | "\(.finish_time)  \(.backup_name)  \(.compressed_size) bytes"'
}

# ------------------------------------------------------------------ scheduler

restore_check_due() {
    local file="$STATUS_DIR/restore-check.json" at ok age
    [ -s "$file" ] || return 0
    at="$(jq -r .checked_at "$file")"
    ok="$(jq -r .ok "$file")"
    age=$(($(date +%s) - $(epoch_of "$at")))
    # After a failure, try again a day later rather than every few minutes.
    if [ "$ok" = true ]; then ((age >= RESTORE_CHECK_EVERY_DAYS * 86400)); else ((age >= 86400)); fi
}

tick() {
    wait_for_db
    local json mine newest
    mine="$(local_system_id "$LIVE_PGDATA")"
    json="$(recent_backups_json)"
    refuse_foreign "$json" "$mine"
    newest="$(backups_of "$json" "$mine" | tail -n 1 | cut -f2)"
    if [ -z "$newest" ] || (($(date +%s) - newest >= BACKUP_EVERY_HOURS * 3600)); then
        (backup_now) || log "the base backup failed; trying again in ${LOOP_SECONDS}s"
        json="$(recent_backups_json)"  # with the new one, if it worked
    fi
    if [ -n "$(backups_of "$json" "$mine")" ] && restore_check_due; then
        log "monthly restore check starting"
        (check latest) || log "the restore check failed (details above)"
    fi
    write_status "$json"
}

run() {
    require_config
    pretend_user
    # When this container started, in the status file: the watchdog notices
    # a backup container that keeps restarting (backend/app/watchdog.py).
    STARTED_AT="$(now_iso)"
    trap 'log "stopping"; exit 0' TERM INT
    log "started: base backup every ${BACKUP_EVERY_HOURS} h, restore check every ${RESTORE_CHECK_EVERY_DAYS} days, status in ${STATUS_DIR}/backup.json"
    while :; do
        (tick) || log "this round failed; trying again in ${LOOP_SECONDS}s"
        sleep "$LOOP_SECONDS" &
        wait $! || true
    done
}

command="${1:-}"
shift || true
case "$command" in
    run) run ;;
    backup-now) backup_now ;;
    status) status ;;
    check) check "${1:-latest}" ;;
    restore-into) [ -n "${1:-}" ] || fail "usage: habits-backup restore-into DIR [TIME|latest]"; restore_into "$1" "${2:-latest}" ;;
    check-storage) check_storage ;;
    flush) flush ;;
    # The database's archive_command, once per finished WAL file.
    wal-push) pretend_user; exec wal-g wal-push "$1" ;;
    *) sed -n '2,16p' "$0" | sed 's/^# \{0,1\}//'; exit 2 ;;
esac
