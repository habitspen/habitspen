#!/usr/bin/env bash
# Scans the two lockfiles and the given images for known vulnerabilities
# (Trivy) and fails on any high or critical one that has a fix available.
# Findings without a fix, and lower ones, are shown but don't fail.
#
#   bash scripts/scan_vulnerabilities.sh <image> [<image>...]
#   bash scripts/scan_vulnerabilities.sh --android
#       scan only the libraries shipped in the Kotlin Android app
#       (releaseRuntimeClasspath lines of frontends/android/app/gradle.lockfile)
#   bash scripts/scan_vulnerabilities.sh --prepare
#       only download Trivy and its database of known issues (CI does this in
#       the background while the images build, so the scan itself is quick)
#
# CI runs it on the three images it just built. On this PC (Git Bash, Docker
# Desktop running) give it locally built images, e.g.
#   docker build -t habits-api:check backend
#   bash scripts/scan_vulnerabilities.sh habits-api:check
#
# Skipped findings, each with a reason and an expiry date: .trivyignore.yaml.
# Trivy's image is pinned in scripts/images/Dockerfile (Dependabot updates it).
# Its database of known issues is downloaded once per run, then all scans run
# at the same time, which keeps this to well under a minute.
set -euo pipefail
cd "$(dirname "$0")/.."
export MSYS_NO_PATHCONV=1 # Git Bash: leave the container paths alone

trivy="$(sed -nE 's/^FROM[[:space:]]+([^[:space:]]+)[[:space:]]+AS[[:space:]]+trivy[[:space:]]*$/\1/p' scripts/images/Dockerfile)"
[ -n "$trivy" ] || { echo "scripts/images/Dockerfile names no trivy image"; exit 2; }
root="$(pwd -W 2>/dev/null || pwd)" # Docker Desktop on Windows wants C:/...
cache="${TRIVY_CACHE_VOLUME:-habits-trivy-cache}"
run_trivy() {
    docker run --rm -v /var/run/docker.sock:/var/run/docker.sock -v "$cache:/root/.cache" \
        -v "$root:/src:ro" -w /src "$trivy" "$@"
}
# shellcheck disable=SC2054 # "HIGH,CRITICAL" is one argument
gate=(--quiet --scanners vuln --severity HIGH,CRITICAL --ignore-unfixed --exit-code 1
    --ignorefile .trivyignore.yaml --skip-db-update --cache-backend memory --timeout 5m)

bash scripts/retry.sh docker pull -q "$trivy" >/dev/null
# Downloads the database only when the cached one is out of date.
bash scripts/retry.sh docker run --rm -v "$cache:/root/.cache" "$trivy" image --download-db-only --quiet
[ "${1:-}" = --prepare ] && exit 0

if [ "${1:-}" = --android ]; then
    lockfile="frontends/android/app/gradle.lockfile"
    [ -f "$lockfile" ] || { echo "Missing $lockfile"; exit 2; }
    android_tmp="$(mktemp -d)"
    trap 'rm -rf "$android_tmp"' EXIT
    grep -E '(^#|^empty=|releaseRuntimeClasspath)' "$lockfile" > "$android_tmp/gradle.lockfile"
    android_tmp_host="$(cd "$android_tmp" && (pwd -W 2>/dev/null || pwd))"
    status=0
    docker run --rm -v "$cache:/root/.cache" \
        -v "$root/.trivyignore.yaml:/src/.trivyignore.yaml:ro" \
        -v "$android_tmp_host:/android-lock:ro" -w /src "$trivy" \
        fs "${gate[@]}" /android-lock/gradle.lockfile || status=$?
    echo "=== android:releaseRuntimeClasspath: $([ "$status" = 0 ] && echo clean || echo "FIXABLE HIGH OR CRITICAL ISSUES (exit $status)")"
    if [ "$status" != 0 ]; then
        exit 1
    fi
    echo "No fixable high or critical issues."
    exit 0
fi

# Lockfiles with their development packages too: those run on this PC and in CI.
targets=("fs:backend/uv.lock" "fs:frontends/browser/pnpm-lock.yaml")
for image in "$@"; do targets+=("image:$image"); done

out="$(mktemp -d)"
pids=()
for i in "${!targets[@]}"; do
    kind="${targets[$i]%%:*}" target="${targets[$i]#*:}"
    extra=()
    [ "$kind" = fs ] && extra=(--include-dev-deps)
    run_trivy "$kind" "${gate[@]}" "${extra[@]}" "$target" >"$out/$i" 2>&1 &
    pids+=($!)
done

failed=()
for i in "${!targets[@]}"; do
    status=0
    wait "${pids[$i]}" || status=$?
    echo "=== ${targets[$i]}: $([ "$status" = 0 ] && echo clean || echo "FIXABLE HIGH OR CRITICAL ISSUES (exit $status)")"
    [ "$status" = 0 ] || { cat "$out/$i"; failed+=("${targets[$i]}"); }
done
rm -rf "$out"

if [ ${#failed[@]} -gt 0 ]; then
    echo
    echo "Fixable high or critical issues in: ${failed[*]}"
    echo "Update the package or image (Dependabot's pull request, or 'Check for updates' in the repository's"
    echo "Insights > Dependency graph > Dependabot). If a fix can't be taken yet, add the issue to"
    echo ".trivyignore.yaml with a reason and an expiry date."
    exit 1
fi
echo "No fixable high or critical issues."
