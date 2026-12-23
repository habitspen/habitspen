# Account switching, live cooldown timers & VPS hardening

## 1. Branch, date and status
16 December 2026. Full stack (backend, web, Android, nginx/Docker deploy configs, docs), left uncommitted in the working tree on `smooth-calendars-headers` (alongside the existing uncommitted persona-screenshots files already present in the workspace). Not committed or pushed.

## 2. Owner decisions (16 Dec 2026)
- Keep **one active account per browser profile** (`habits_session` cookie) rather than adding multi-account `/u/0/` session slots, while making switching explicit and clean on `/signup`, `/login?switch=1`, `/verify-email`, and `/oauth/authorize`.
- Keep the existing sign-up rate limits (`4` free per IP/IPv6 `/64` → `1m, 2m, 4m, 8m` cooldown, `8/day`) to protect the 60/day Resend sign-up email budget, and use `python -m app.cli create-user` on the VPS for bulk test accounts.
- Include matching deadline-based live countdown timers in the Android app (`frontends/mobile`).
- Keep root-owned deploy scripts (`habits-deploy`, `remote-deploy.sh`, `compose-policy.py`, `backups.sh`, `habits-switch-slot`) untouched so automatic deploys do not pause for `deploy-install.sh`; only `nginx-install.sh` needs to be re-run on the VPS after merge.

## 3. What the app does now
- **Live countdown timers (Web & Android):**
  - Replaced static `"Try again in 1 minute."` error strings and drift-prone `-1` per-second counters with deadline-based countdowns (`frontends/browser/src/lib/cooldown.ts`, `frontends/mobile/lib/core/cooldown.dart`) that resync on tab focus/visibility and app resume, format with `tabular-nums`, persist IP-wide sign-up waits across refreshes in `sessionStorage`, disable submit/resend buttons until `0`, and swap to `"You can try again now."` when finished.
  - Wired across web `/login`, `/signup`, `CheckEmailStep`, `UnverifiedNote`, `/forgot-password`, `ResetCodeSteps`, `/delete-account`, `/verify-email` (`SendAgain`), and Settings (`ChangePassword`, `ChangeEmail`, `DeleteAccount`), plus Android `login_screen.dart`, `reset_code_screen.dart`, and `account_screens.dart`.
- **Account switching & session isolation (Web & Backend):**
  - `POST /api/auth/login` (`platform="web"`) now revokes any prior live `habits_session` cookie's session row in PostgreSQL and records `signed_out` on that prior account so switching accounts leaves no ghost device.
  - `POST /api/auth/logout` is exempt from `ACCOUNT_REQUESTS` / `HEAVY_REQUESTS` per-minute ceilings and has its own `60r/m` (`burst=20`) nginx zone so users can always sign out cleanly.
  - `reset_password`, `confirm_deletion`, and `not_me` only clear `habits_session` when the incoming cookie belongs to that same account.
  - Web `SignOut` no longer redirects on server failure or races with `client.clear()`; `markSigningOut()` prevents in-flight `401` refetches from hijacking `/login` or `/login?deleted`.
  - Cross-tab sync (`frontends/browser/src/lib/auth-sync.ts`) with `TAB_ID` filtering + `AppShell` `pageshow`/`visibilitychange` checks keep multiple open tabs aligned on login/logout and prevent stale `bfcache` views.
  - `/signup`, `/login?switch=1`, `/verify-email` (when confirming a different email while signed in), and `/oauth/authorize` (`Switch account`) offer explicit sign-out-and-switch prompts with read-once `sessionStorage` email prefill.
- **Backend, nginx & Docker hardening:**
  - `limits.attempt_stamped` + `limits.give_back(..., stamps=...)` atomically clears `blocked_until` when a valid login/link/code refunds its own attempt without clobbering concurrent failures.
  - `POST /api/import` now enforces `max_import_bytes` (16 MB), `IMPORTS_PER_MINUTE` (`6/min`), `HEAVY_PATHS`, `heavy_turn()`, and `ImportPayload` list-length bounds.
  - `POST /api/oauth/register` enforces `OAUTH_REGISTERS_PER_DAY` (`20/day` per IP) and `max_oauth_clients` (`5,000`); `POST /api/oauth/revoke` only refunds rate-limit attempts when an active token is revoked.
  - `mail.py` bounds SMTP concurrency (`BoundedSemaphore(4)`), `SMTP_TIMEOUT = 10`, and `RETRY_WAITS = (2, 5)`; `backend/Dockerfile` adds `--limit-concurrency 120 --timeout-keep-alive 5`.
  - `deploy/nginx-habits-limits.conf` groups IPv6 clients by `/64` (`$habits_limit_key`), adds `habits_web` (`20r/s`) and `habits_logout` (`60r/m`); `nginx-habits.conf` applies web rate limits + Slowloris timeouts; `nginx-habits-api.conf` isolates `/api/auth/logout` and sets `Retry-After: 10` on strict auth/import; `nginx-habits-headers.conf` adds `Content-Security-Policy`, `Permissions-Policy`, and `Cross-Origin-Opener-Policy`; `deploy/docker-compose.yml` bounds all `tmpfs` mounts with `size` and `noexec,nosuid,nodev` (except `/tmp` and `/var/run/postgresql` on postgres/backup/restore keeping `nosuid,nodev`).
  - Added host-level VPS hardening runbook [docs/operations/vps-hardening.md](../../../operations/vps-hardening.md).

## 4. What was checked
- **Backend (`backend/`):**
  - `pytest -n 3 --dist worksteal -q` (after `auth.py`, `oauth.py`, `limits.py`, `test_auth.py`, `test_limits.py` edits): **501 passed**; `devdb.py check-migrations`: **No new upgrade operations detected**.
  - `pytest tests/test_accounts.py tests/test_email_guard.py -q` (after final `account.py` edit): **73 passed**.
- **Web (`frontends/browser/`):**
  - `pnpm dlx prettier@3 --write` on all changed web files: clean.
  - `pnpm lint` + `pnpm test`: **52 test files, 473 passed** (including `cooldown.test.ts`, `auth-sync.test.ts`, and updated `nav.test.ts`).
  - `scripts/test_web_e2e.py --built`: **all checks passed, 0 console errors, 0 failed checks** (includes full `next build`).
- **Android (`frontends/mobile/`):**
  - `flutter analyze`: **No issues found**.
  - `flutter test`: **489 passed, 15 live sync skipped** (includes `test/cooldown_test.dart`).
  - `adb devices`: no phone connected, so `tool/install_phone_build.ps1` was not run.
- **nginx & Docker (`scripts/test_nginx.py`):**
  - `scripts/test_nginx.py`: **58 of 58 checks passed** (new CSP, Permissions-Policy, COOP, `Retry-After=10`, `/api/auth/logout` isolation, web rate-limit config, `nginx -t`, and rollback check).

## 5. Owner actions
- Review, commit, and push/merge to `main` (no root-owned deploy scripts changed, so `deploy-install.sh` does not need reinstalling).
- Update nginx on the VPS using the two-step workflow (copy from PowerShell via `scp`, then run `sudo bash nginx-install.sh` in an interactive `ssh` session).
- Walk through [docs/operations/vps-hardening.md](../../../operations/vps-hardening.md) on the VPS (`ufw`, `sshd`, `unattended-upgrades`, `fail2ban`, `sysctl`, swap).
- Optionally connect the Galaxy A15 and run `frontends/mobile/tool/install_phone_build.ps1` to install the updated Android build.

## 6. Scope
No scoring rules changed. No root-owned deploy scripts changed. No `.env` or live server files touched.

## 7. Follow-up
- Run `scripts/test_production_stack.py` (with `PREVIOUS_RELEASE` updated if desired) and `scripts/test_attacks.py` before the next tagged release if you want an extra full-stack attack/deploy rehearsal pass.

## 8. Files changed
- **Backend:** `backend/Dockerfile`, `backend/app/{config,deps,gate,limits,mail}.py`, `backend/app/routers/{account,auth,imports,oauth}.py`, `backend/app/services/importer.py`, `backend/tests/{test_auth,test_limits}.py`
- **Web:** `frontends/browser/src/proxy.ts`, `frontends/browser/src/app/habits-pen.css`, `frontends/browser/src/app/(account)/{delete-account,forgot-password,not-me,verify-email}/page.tsx`, `frontends/browser/src/components/{app-shell,providers}.tsx`, `frontends/browser/src/components/auth/{auth-flow,auth-form,auth-steps,controls,new-password-form,oauth-authorize,reset-code-steps,use-auth-flow,use-code-entry}.{ts,tsx}`, `frontends/browser/src/components/settings/settings-screen.tsx`, `frontends/browser/src/lib/{auth-sync,auth-sync.test,cooldown,cooldown.test,nav,nav.test,sign-in-check}.{ts}`
- **Android:** `frontends/mobile/lib/core/cooldown.dart` (new), `frontends/mobile/lib/ui/{account_screens,login_screen,reset_code_screen}.dart`, `frontends/mobile/test/cooldown_test.dart` (new)
- **Deploy & Scripts:** `deploy/{docker-compose.yml,nginx-habits.conf,nginx-habits-api.conf,nginx-habits-headers.conf,nginx-habits-limits.conf,README.md}`, `scripts/test_nginx.py`
- **Docs:** `docs/README.md`, `docs/operations/vps-hardening.md` (new), `docs/product/accounts-and-limits.md`, `docs/logs/work/2026-12/2026-12-16-auth-switching-cooldowns-vps-hardening.md` (new)
