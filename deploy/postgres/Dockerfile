# The production database image: the official PostgreSQL image, unchanged,
# plus WAL-G (continuous backups to S3-compatible storage) and
# habits-backup.sh, which drives it. One image serves three containers in
# deploy/docker-compose.yml: the database itself (its archive_command sends
# every finished WAL file off-site), the "backup" container (daily base
# backups, status, the monthly restore check) and one-off restores.
#
# Build from the repository root:  docker build -t habits-postgres deploy/postgres
#
# Debian, not Alpine: WAL-G is built and tested for glibc. The database's locale
# is PostgreSQL's own C.UTF-8 (POSTGRES_INITDB_ARGS in docker-compose.yml), so
# the operating system's libraries never change how text is sorted.
# Pinned by digest, like every base image (both FROM lines); Dependabot
# proposes newer ones monthly (.github/dependabot.yml), so WAL-G is rebuilt
# with each new Go release.

# WAL-G 3.0.9, built here from its own source, not downloaded: its release
# binaries were built with Go 1.25.11 and libraries whose known flaws kept
# failing the vulnerability scan (17 exceptions until 31 December 2026,
# prompt 10). The source is the release's tag, checked against its commit.
# Not 3.0.10, nor a later version that still does this: 3.0.10 reserves each
# base backup's name with a conditional upload (If-None-Match), which
# Backblaze B2 answers "501 NotImplemented", so it can't make a single base
# backup there, and no setting turns it off (wal-g pull request 2707). It
# stopped production's daily base backups from 18 to 20 November 2026
# (prompt-logs/2026-11-18-problems-and-fixes.md, P12). The rehearsal's
# stand-in for B2 refuses such uploads too, so scripts/test_production_stack.py
# fails (step 5) with a WAL-G that sends them.
FROM golang:1.27.4-trixie@sha256:0265811751813d84b20ece57dc7af6c2f9832595c5e8dc3d138f05aca9f9bf28 AS walg
ARG WALG_VERSION=3.0.9
ARG WALG_COMMIT=3e493188db28335fb93a45bd680c6ff8fc3028c1
# The libraries 3.0.9 pins that have known flaws, at fixed releases (patch and
# minor versions of the same major: compatible). When the scan names a new
# flaw in one of WAL-G's libraries, raise it here.
ARG WALG_LIBRARIES="golang.org/x/net@v0.63.0 golang.org/x/crypto@v0.59.0 google.golang.org/grpc@v1.85.0 github.com/go-jose/go-jose/v4@v4.1.9 github.com/klauspost/compress@v1.20.2"
# Encryption with libsodium (WALG_LIBSODIUM_KEY), linked in statically as
# WAL-G's own releases are (its cgo flags look in tmp/libsodium), from
# Debian's package. Only zstd (the compression set in docker-compose.yml) and
# the other pure-Go compressions are built in: every backup is zstd.
RUN set -eux; \
    apt-get update; \
    apt-get install -y --no-install-recommends libsodium-dev; \
    rm -rf /var/lib/apt/lists/*; \
    git clone --quiet --depth 1 --branch "v${WALG_VERSION}" https://github.com/wal-g/wal-g.git /src; \
    test "$(git -C /src rev-parse HEAD)" = "$WALG_COMMIT"; \
    cd /src; \
    mkdir -p tmp/libsodium/lib tmp/libsodium/include; \
    cp "/usr/lib/$(gcc -dumpmachine)/libsodium.a" tmp/libsodium/lib/; \
    cp -r /usr/include/sodium.h /usr/include/sodium tmp/libsodium/include/; \
    go get $WALG_LIBRARIES; \
    cd main/pg; \
    CGO_ENABLED=1 go build -mod=mod -trimpath -tags libsodium -o /wal-g -ldflags "-s -w \
        -X github.com/wal-g/wal-g/cmd/pg.walgVersion=v${WALG_VERSION} \
        -X github.com/wal-g/wal-g/cmd/pg.gitRevision=$(echo "$WALG_COMMIT" | cut -c1-7) \
        -X github.com/wal-g/wal-g/cmd/pg.buildDate=go$(go env GOVERSION | cut -c3-)"; \
    /wal-g --version

FROM postgres:18.7-trixie@sha256:64c8b0d31e4ab6ea665e8426ea406a94bf52de3c05b3a4a8bf713704eefa9328
# Security fixes Debian has published since the base image was built (see
# backend/Dockerfile: CI passes the date, so this is redone once a day).
# PostgreSQL's own packages (from its "pgdg" repository) are held exactly as
# the pinned image has them: they come with the image's monthly update, tested
# as a whole. Upgrading postgresql-common here once made the socket folder
# unwritable for the server user, and the database didn't start (the
# production rehearsal caught it).
ARG OS_UPDATES=

# gosu goes: the official image uses it only to drop root when started as
# root, and every container here starts as the server's user. It is an old
# Go program, which is what the vulnerability scan flagged.
RUN set -eux; \
    echo "OS updates: ${OS_UPDATES:-cached}"; \
    apt-get update; \
    apt-mark hold $(dpkg-query -W -f '${Package} ${Version}\n' | awk '$2 ~ /pgdg/ {print $1}') >/dev/null; \
    apt-get upgrade -y --no-install-recommends; \
    rm -f /usr/local/bin/gosu; \
    apt-get install -y --no-install-recommends ca-certificates jq; \
    rm -rf /var/lib/apt/lists/*

COPY --from=walg /wal-g /usr/local/bin/wal-g
RUN wal-g --version

COPY --chmod=0755 habits-backup.sh /usr/local/bin/habits-backup

# Deterministic fingerprint of the installed OS packages, WAL-G binary and
# backup script. remote-deploy.sh compares this with the running postgres and
# backup containers so a routine push (even on a new day when OS_UPDATES ran
# and upgraded zero packages) never restarts PostgreSQL unnecessarily.
RUN { dpkg-query -W -f='${Package}=${Version}\n' | LC_ALL=C sort; \
      sha256sum /usr/local/bin/wal-g /usr/local/bin/habits-backup; } \
    | sha256sum | cut -d' ' -f1 > /etc/habits-postgres-fingerprint
