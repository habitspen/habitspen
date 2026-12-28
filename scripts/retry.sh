#!/usr/bin/env bash
# Runs a command that downloads something, up to five times.
#
#   bash scripts/retry.sh docker pull -q postgres:18
#
# Every site refuses or drops a download now and then. That says nothing about
# this project, so the pipeline tries again: after 5, 15, 30 and 60 seconds.
# Something that is really wrong (a package that doesn't exist, a lockfile that
# doesn't match) fails five times and stops the pipeline all the same.
#
# Only for downloads. Never put a test behind this: one that passes the second
# time has a fault, in itself or in the app, and this would hide it.
set -uo pipefail

[ $# -gt 0 ] || { echo "Usage: bash scripts/retry.sh <command> [argument...]"; exit 2; }

status=0
for pause in 5 15 30 60 last; do
    "$@" && exit 0
    status=$?
    [ "$pause" = last ] && break
    echo "Failed (exit $status): $*. Trying again in $pause seconds." >&2
    sleep "$pause"
done
echo "Failed five times (exit $status): $*" >&2
exit "$status"
