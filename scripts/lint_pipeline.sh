#!/usr/bin/env bash
# Looks for mistakes in the GitHub workflows (actionlint), security holes in
# the workflows (zizmor) and mistakes in every shell script (shellcheck). The
# pipeline runs it; so can you, in Git Bash with Docker Desktop running:
#
#   bash scripts/lint_pipeline.sh
#
# All three tools are pinned by digest in scripts/images/Dockerfile.
set -euo pipefail
cd "$(dirname "$0")/.."
export MSYS_NO_PATHCONV=1 # Git Bash: leave the container paths alone
root="$(pwd -W 2>/dev/null || pwd)"

image() { sed -nE "s/^FROM[[:space:]]+([^[:space:]]+)[[:space:]]+AS[[:space:]]+$1[[:space:]]*\$/\1/p" scripts/images/Dockerfile; }
pull_if_missing() {
    docker image inspect "$1" >/dev/null 2>&1 || bash scripts/retry.sh docker pull -q "$1" >/dev/null
}

actionlint="$(image actionlint)"
zizmor="$(image zizmor)"
shellcheck="$(image shellcheck)"
[ -n "$actionlint" ] && [ -n "$zizmor" ] && [ -n "$shellcheck" ] || {
    echo "scripts/images/Dockerfile is missing a tool image (actionlint, zizmor or shellcheck)." >&2
    exit 2
}
pull_if_missing "$actionlint"
pull_if_missing "$zizmor"
pull_if_missing "$shellcheck"

# Every shell script of the project, and the three in deploy/ without an ending.
if git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
    mapfile -t scripts < <(git ls-files --cached --others --exclude-standard -- '*.sh' ':!.agents' ':!.claude' \
        deploy/habits-deploy deploy/habits-switch-slot deploy/habits-reboot)
else
    # Inside scripts/test_like_github.py (/project holds only tracked/non-ignored files, no .git).
    mapfile -t scripts < <(find . -type f \( -name '*.sh' -o -path './deploy/habits-deploy' -o -path './deploy/habits-switch-slot' -o -path './deploy/habits-reboot' \) \
        ! -path './.agents/*' ! -path './.claude/*' | sed 's|^\./||' | LC_ALL=C sort)
fi

workflows=(.github/workflows/*.yml)
status=0
if ! docker run --rm -v "$root:/repo:ro" -w /repo "$actionlint" -no-color -config-file .github/actionlint.yaml "${workflows[@]}"; then
    echo "Workflow syntax check (actionlint) failed: fix the lines reported above in .github/workflows/." >&2
    status=1
fi
if ! docker run --rm -v "$root:/repo:ro" -w /repo "$zizmor" --offline --no-progress --color never .github; then
    echo "Workflow security check (zizmor) failed: fix the workflow security finding(s) above before merging." >&2
    status=1
fi
if ! docker run --rm -v "$root:/mnt:ro" -w /mnt "$shellcheck" "${scripts[@]}"; then
    echo "Shell script check (shellcheck) failed: fix the shellcheck warning(s) reported above." >&2
    status=1
fi
[ "$status" = 0 ] && echo "The workflows (syntax & security) and ${#scripts[@]} shell scripts are fine."
exit "$status"
