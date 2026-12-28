#!/usr/bin/env bash
# Runs a check many times in a row, to find out whether it ever fails by chance.
#
#   bash scripts/run_many_times.sh 20 python3 scripts/test_nginx.py --skip-build
#
# A line for each run, and everything a failed one said. One failure in twenty
# is a failure: it would turn every twentieth pipeline red for nothing.
#
# This is the opposite of scripts/retry.sh, which is for downloads only: here
# every run has to pass. Used by .github/workflows/deep-checks.yml on Sundays,
# and on this PC by scripts/test_like_github.py.
set -uo pipefail

[ $# -gt 1 ] || { echo "Usage: bash scripts/run_many_times.sh <times> <command> [argument...]"; exit 2; }
times="$1"
shift

said="$(mktemp)"
trap 'rm -f "$said"' EXIT
failed=0
for run in $(seq 1 "$times"); do
    began="$SECONDS"
    status=0
    "$@" >"$said" 2>&1 || status=$?
    took=$((SECONDS - began))
    if [ "$status" = 0 ]; then
        echo "Run $run of $times passed ($took s): $(tail -n 1 "$said")"
    else
        failed=$((failed + 1))
        echo "Run $run of $times FAILED (exit $status, $took s). What it said:"
        sed 's/^/    | /' "$said"
    fi
done
echo "=== $((times - failed)) of $times runs passed: $*"
[ "$failed" = 0 ]
