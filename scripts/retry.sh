#!/usr/bin/env bash
# Runs a command that downloads something, up to five times.
#
#   bash scripts/retry.sh docker pull -q postgres:18
#
# Every site refuses or drops a download now and then, and now and then a
# connection stands still or crawls. That says nothing about this project, so
# the pipeline tries again: after 5, 15, 30 and 60 seconds. Something that is
# really wrong (a package that doesn't exist, a lockfile that doesn't match)
# fails five times and stops the pipeline all the same.
#
# A try that doesn't end is given up. The first after 3 minutes, ten times the
# longest one seen, because a new connection is usually a fast one. Each later
# one may take longer, the last 20 minutes, in case the whole line is slow.
# What takes longer by itself gets its own five limits, in seconds:
#
#   RETRY_LIMITS="900 1200 1800 1800 1800" bash scripts/retry.sh docker buildx build .
#
# Only for downloads. Never put a test behind this: one that passes the second
# time has a fault, in itself or in the app, and this would hide it.
# Tried out by scripts/test_downloads.py.
set -uo pipefail

[ $# -gt 0 ] || { echo "Usage: bash scripts/retry.sh <command> [argument...]"; exit 2; }
read -r -a limits <<<"${RETRY_LIMITS:-180 300 600 900 1200}"
read -r -a pauses <<<"${RETRY_PAUSES:-5 15 30 60}"
[ "${#limits[@]}" = $((${#pauses[@]} + 1)) ] || { echo "RETRY_LIMITS: one number of seconds for each try, please."; exit 2; }

for try in "${!limits[@]}"; do
    timeout -k 10 "${limits[try]}" "$@" && exit 0
    status=$?
    why="exit $status"
    [ "$status" = 124 ] && why="no end after ${limits[try]} seconds"
    [ "$try" = "${#pauses[@]}" ] && break
    echo "Failed ($why): $*. Trying again in ${pauses[try]} seconds." >&2
    sleep "${pauses[try]}"
done
echo "Failed ${#limits[@]} times (the last time: $why): $*" >&2
exit "$status"
