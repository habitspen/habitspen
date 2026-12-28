#!/usr/bin/env bash
# The pipeline's throwaway PostgreSQL (backend/compose.ci.yml).
#
#   bash scripts/ci_database.sh start   # and tells the next steps where it is
#   bash scripts/ci_database.sh logs    # what it said, after a failed test
#   bash scripts/ci_database.sh stop    # on this PC; GitHub's computer is thrown away
set -euo pipefail
cd "$(dirname "$0")/.."

compose() {
    docker compose -p "habit-tracker-ci-${GITHUB_JOB:-local}" \
        -f backend/compose.dev.yml -f backend/compose.ci.yml "$@"
}

case "${1:-}" in
start)
    bash scripts/retry.sh docker compose -f backend/compose.dev.yml -f backend/compose.ci.yml pull --quiet
    compose up --detach --wait --wait-timeout 180
    port="$(compose port postgres 5432 | awk -F: '{print $NF}')"
    [ -n "$port" ] || { echo "The test database has no port."; exit 1; }
    echo "HABITS_TEST_POSTGRES_URL=postgresql://habits:habits@127.0.0.1:${port}/postgres" \
        | tee -a "${GITHUB_ENV:-/dev/null}"
    ;;
logs)
    # Refused queries are part of the tests; these are the database's own faults.
    compose logs --no-color | grep -E "FATAL|PANIC|out of (shared )?memory|could not|No space" | tail -50 || true
    ;;
stop)
    compose down -v --remove-orphans
    ;;
*)
    echo "Usage: bash scripts/ci_database.sh start|stop"
    exit 2
    ;;
esac
