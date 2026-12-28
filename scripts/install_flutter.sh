#!/usr/bin/env bash
# Puts Flutter on GitHub's computer, for the steps after this one.
#
#   bash scripts/install_flutter.sh <version> <sha256 of its Linux archive>
#
# The archive is 1.5 GB, by far the pipeline's biggest download, and so the one
# most likely to meet a bad connection. On 28 December 2026 a job got it at a
# fortieth of the usual speed: 13 minutes instead of 25 seconds, while the same
# computer got everything else as fast as ever. So a connection that stands
# still or crawls for 20 seconds is dropped, and a new one goes on where it
# stopped. Only five connections in a row that bring nothing at all are a
# failure: then the site is down.
#
# Version and checksum stand in .github/workflows/ci.yml. Flutter publishes the
# checksums in
# https://storage.googleapis.com/flutter_infra_release/releases/releases_linux.json
set -euo pipefail

[ $# -eq 2 ] || { echo "Usage: bash scripts/install_flutter.sh <version> <sha256>"; exit 2; }
version="$1" sha256="$2"
# The settings are only changed by scripts/test_downloads.py.
site="${FLUTTER_SITE:-https://storage.googleapis.com/flutter_infra_release/releases}"
slowest="${FLUTTER_SLOWEST:-5000000}" # bytes a second; usually it is ten times that
patience="${FLUTTER_PATIENCE:-20}"    # seconds
read -r -a pauses <<<"${RETRY_PAUSES:-5 15 30 60}"

folder="${RUNNER_TEMP:-/tmp}"
archive="$folder/flutter.tar.xz"
size() { stat -c %s "$archive"; }

: >"$archive"
empty=0
while :; do
    before="$(size)"
    status=0
    curl --fail --location --silent --show-error --connect-timeout 20 \
        --speed-limit "$slowest" --speed-time "$patience" \
        --continue-at - --output "$archive" \
        "$site/stable/linux/flutter_linux_$version-stable.tar.xz" || status=$?
    [ "$status" = 0 ] && break
    if [ "$(size)" -gt "$before" ]; then
        empty=0
        echo "That connection was too slow or broke. Going on after $(($(size) / 1000000)) MB with a new one."
        continue
    fi
    if [ "$empty" = "${#pauses[@]}" ]; then
        echo "::error::Flutter could not be downloaded: five connections in a row brought nothing (curl's exit code: $status)."
        exit 1
    fi
    echo "Nothing came. Trying again in ${pauses[empty]} seconds."
    sleep "${pauses[empty]}"
    empty=$((empty + 1))
done

if ! echo "$sha256  $archive" | sha256sum --check --quiet; then
    echo "::error::This is not the Flutter $version that was chosen (its checksum differs). Nothing was installed."
    exit 1
fi
# The files belong to whoever runs this: git, which Flutter asks for its version,
# refuses a folder of somebody else.
tar --no-same-owner -xf "$archive" -C "$folder"
rm "$archive"
echo "$folder/flutter/bin" | tee -a "${GITHUB_PATH:-/dev/null}"
