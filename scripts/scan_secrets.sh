#!/usr/bin/env bash
# Scans tracked and non-ignored files (plus full git history when .git is
# present) for leaked secrets using gitleaks. Every matched value is redacted
# so no secret is ever printed in logs.
#
#   bash scripts/scan_secrets.sh
#
# Never reads git-ignored local files (frontends/android/key.properties,
# test-accounts.local.md, backend/.env, node_modules, build outputs).
# Pinned by digest in scripts/images/Dockerfile; narrow allowlist for verified
# synthetic test strings in .gitleaks.toml.
set -euo pipefail
cd "$(dirname "$0")/.."
export MSYS_NO_PATHCONV=1 # Git Bash: leave the container paths alone
root="$(pwd -W 2>/dev/null || pwd)"

gitleaks="$(sed -nE 's/^FROM[[:space:]]+([^[:space:]]+)[[:space:]]+AS[[:space:]]+gitleaks[[:space:]]*$/\1/p' scripts/images/Dockerfile)"
[ -n "$gitleaks" ] || { echo "scripts/images/Dockerfile names no gitleaks image" >&2; exit 2; }
docker image inspect "$gitleaks" >/dev/null 2>&1 || bash scripts/retry.sh docker pull -q "$gitleaks" >/dev/null

status=0
if git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
    stage="$(mktemp -d)"
    trap 'rm -rf "$stage"' EXIT
    git ls-files -z --cached --others --exclude-standard | while IFS= read -r -d '' path; do
        [ -f "$path" ] && printf '%s\0' "$path"
    done | tar --null -T - -cf - | tar -xf - -C "$stage"
    stage_host="$(cd "$stage" && (pwd -W 2>/dev/null || pwd))"
    if ! docker run --rm \
        -v "$stage_host:/scan:ro" \
        -v "$root/.gitleaks.toml:/config/.gitleaks.toml:ro" \
        "$gitleaks" dir /scan --verbose --redact --no-banner --config /config/.gitleaks.toml; then
        status=1
    fi
    if ! docker run --rm \
        -e GIT_CONFIG_COUNT=1 \
        -e GIT_CONFIG_KEY_0=safe.directory \
        -e GIT_CONFIG_VALUE_0=/repo \
        -v "$root:/repo:ro" \
        "$gitleaks" git /repo --verbose --redact --no-banner --config /repo/.gitleaks.toml; then
        status=1
    fi
else
    # Inside scripts/test_like_github.py (/project already contains only tracked/non-ignored files).
    if ! docker run --rm \
        -v "$root:/scan:ro" \
        "$gitleaks" dir /scan --verbose --redact --no-banner --config /scan/.gitleaks.toml; then
        status=1
    fi
fi

if [ "$status" != 0 ]; then
    echo >&2
    echo "Secret scan (gitleaks) found a possible leaked secret (redacted above)." >&2
    echo "If it is a real key, token or password: revoke/replace it where it was issued first," >&2
    echo "then remove it from the files and git history. If it is a harmless synthetic test string," >&2
    echo "add its exact anchored value to .gitleaks.toml with a comment explaining why." >&2
    exit 1
fi
echo "Secret scan (gitleaks): no leaked secrets found."
