#!/usr/bin/env bash
# Waits until after midnight (UTC) when it is less than the given number of
# minutes away.
#
#   bash scripts/wait_past_midnight.sh 10
#
# The pipeline calls it before tests that work with "today". A run that began on
# one day and ended on the next would compare yesterday's page with today's
# server, and fail although nothing is wrong. Beginning a few minutes later is
# always right; trying again after such a failure would hide real ones.
set -euo pipefail

minutes="${1:?How many minutes do the tests take at most?}"
left=$((86400 - $(date -u +%s) % 86400))
if [ "$left" -le $((minutes * 60)) ]; then
    echo "Midnight (UTC) is $left seconds away and the tests may take $minutes minutes: waiting until it is over."
    sleep $((left + 5))
fi
echo "It is $(date -u '+%F %T') UTC."
