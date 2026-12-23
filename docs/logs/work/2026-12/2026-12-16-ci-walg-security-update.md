# CI/CD security scan fix: Go 1.27.5 & `x/net` v0.64.0 for WAL-G

## 1. Branch, date and status
16 December 2026. Infrastructure (`deploy/postgres/Dockerfile`), prepared on branch `fix/walg-go-cves` from `main` at `d98b874`. Uncommitted in the working tree for owner review, commit, merge, and push.

## 2. Owner decisions
- Approved the plan to fix the failing Trivy vulnerability scan in [deploy/postgres/Dockerfile](../../../../deploy/postgres/Dockerfile) by updating the Go builder image and `WALG_LIBRARIES` rather than adding `.trivyignore.yaml` exceptions (matching the guidance in [.trivyignore.yaml](../../../../.trivyignore.yaml)).

## 3. What the app does now
- **Root cause:** CI/CD run `49758974078` on `main` (`d98b874`) passed all five test suites (server tests, Android checks, web checks, browser E2E, and phone live sync) and failed in **Build and scan the server images → Scan for known vulnerabilities** on `usr/local/bin/wal-g` inside `habitspen-postgres`. Trivy reported 7 fixable `HIGH` vulnerabilities (0 `CRITICAL`) from Go's 8 December 2026 security release:
  - `golang.org/x/net` `v0.63.0` (fixed in `0.64.0`): `CVE-2026-97044`, `CVE-2026-97047`.
  - Go `stdlib` `v1.27.4` (fixed in `1.27.5`): `CVE-2026-97044`, `CVE-2026-97047`, `CVE-2026-97048`, `CVE-2026-97049`, `CVE-2026-97053`.
- **Change in [deploy/postgres/Dockerfile](../../../../deploy/postgres/Dockerfile):**
  - Updated the WAL-G builder image from `golang:1.27.4-trixie` to `golang:1.27.5-trixie@sha256:0927a69e8e51ee2a7c8a9eebd81faf0dc9b363f3192a7e84f8c9b41635565f3c` (published 8 December 2026, past the 7-day cooldown).
  - Updated `WALG_LIBRARIES` from `golang.org/x/net@v0.63.0 golang.org/x/crypto@v0.59.0` to `golang.org/x/net@v0.64.0 golang.org/x/crypto@v0.60.0` (`x/crypto@v0.60.0` is required by `x/net@v0.64.0`'s `go.mod` and was published 4 December 2026).
  - Kept WAL-G itself at `3.0.9` (`WALG_COMMIT=3e493188db28335fb93a45bd680c6ff8fc3028c1`) so Backblaze B2 compatibility (no `If-None-Match` conditional uploads) is preserved.

## 4. What was checked
- **Line endings:** Verified `deploy/postgres/Dockerfile` contains zero `CR` (`0x0D`) bytes (LF-only per `.gitattributes`).
- **Docker image build:** `docker buildx build --load --build-arg OS_UPDATES=2026-12-16 -t habits-postgres:check deploy/postgres` — **passed**, compiling `wal-g` with `-tags libsodium` (`wal-g version v3.0.9 3e49318 go1.27.5 PostgreSQL`).
- **CI vulnerability scan:** `scripts/scan_vulnerabilities.sh habits-postgres:check` (via Git Bash, using pinned `aquasec/trivy:0.76.2` and `.trivyignore.yaml`) — **exit 0**:
  - `fs:backend/uv.lock: clean`
  - `fs:frontends/browser/pnpm-lock.yaml: clean`
  - `image:habits-postgres:check: clean`
  - `No fixable high or critical issues.`
- **Image & WAL-G smoke test:** Verified `/etc/habits-postgres-fingerprint` (`2903c10fa1444a95341218a565b4dcc66ab6e1400ef7736eaa556e1a1f06a5ec`), started throwaway `habits-postgres:check` (as `postgres` user) + `pgsty/minio` containers, and verified `wal-g st check write`, `wal-g st check read`, libsodium-encrypted + zstd `wal-g backup-push "$PGDATA"`, `wal-g backup-list --json --detail`, and `wal-g backup-fetch /tmp/restore LATEST` (`PG_VERSION` = `18`). All temporary containers, network, and `habits-postgres:check` tag were removed afterward.

## 5. Owner actions
- Review the working tree on `fix/walg-go-cves`, commit, merge into `main`, and push.
- **No server commands needed:** No root-owned deploy scripts in `deploy/` were changed, so `deploy-install.sh` does not need to be re-run on the VPS. When `main` deploys, `remote-deploy.sh` will briefly restart the `postgres` and `backup` containers because the rebuilt `wal-g` changes `/etc/habits-postgres-fingerprint` (and will also apply the pending `0022_retire_unused_tables` migration from `d98b874`).
- Confirm the resulting GitHub Actions **CI/CD** run on `main` passes **Build and scan the server images** and **Deploy to the server**.

## 6. Scope
Only `deploy/postgres/Dockerfile` and this work log were modified. `.trivyignore.yaml`, `postgres:18.7-trixie`, Dependabot PR #1 (`dependabot/monthly-188e558148`), `.github/workflows/release-android.yml`, `scripts/test_production_stack.py`, and all application code are unchanged.

## 7. Follow-up
- `scripts/test_production_stack.py` still pins pre-open-source commits `eea61cd` and `3d74324`, which do not exist in this public repository's history; update those pins if you want to run the full local deploy rehearsal from `habitspen-public`.
- Note: `docs/trackers/` and `docs/logs/README.md` are not present in `habitspen-public`.

## 8. Files changed
- `deploy/postgres/Dockerfile`
- `docs/logs/work/2026-12/2026-12-16-ci-walg-security-update.md` (new)
