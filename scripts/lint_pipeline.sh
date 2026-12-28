#!/usr/bin/env bash
# Looks for mistakes in the GitHub workflows (actionlint) and in every shell
# script (shellcheck). The pipeline runs it; so can you, in Git Bash with Docker
# Desktop running:
#
#   bash scripts/lint_pipeline.sh
#
# Both tools are pinned in scripts/images/Dockerfile.
set -euo pipefail
cd "$(dirname "$0")/.."
export MSYS_NO_PATHCONV=1 # Git Bash: leave the container paths alone
root="$(pwd -W 2>/dev/null || pwd)"

image() { sed -nE "s/^FROM[[:space:]]+([^[:space:]]+)[[:space:]]+AS[[:space:]]+$1[[:space:]]*\$/\1/p" scripts/images/Dockerfile; }
actionlint="$(image actionlint)"
shellcheck="$(image shellcheck)"
bash scripts/retry.sh docker pull -q "$actionlint" >/dev/null
bash scripts/retry.sh docker pull -q "$shellcheck" >/dev/null

# Every shell script of the project, and the two in deploy/ without an ending.
mapfile -t scripts < <(git ls-files --cached --others --exclude-standard -- '*.sh' ':!.agents' ':!.claude' \
    deploy/habits-deploy deploy/habits-switch-slot)

status=0
docker run --rm -v "$root:/repo:ro" -w /repo "$actionlint" -no-color || status=1
docker run --rm -v "$root:/mnt:ro" -w /mnt "$shellcheck" "${scripts[@]}" || status=1
[ "$status" = 0 ] && echo "The workflows and ${#scripts[@]} shell scripts are fine."
exit "$status"
