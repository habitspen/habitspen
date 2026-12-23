# Fix intermittent HTTP 500 in Web E2E (`Next.js` ↔ `Uvicorn` keep-alive race)

## 1. Branch, date and status
16 December 2026. Test infrastructure (`scripts/test_web_e2e.py`, `frontends/browser/e2e/web.mjs`), prepared on branch `fix/e2e-keepalive-500` from `main` at `1eb6c16`. Uncommitted in the working tree for owner review, commit, merge, and push.

## 2. Owner decisions
- Approved the plan in `implementation_plan.md` to fix the intermittent CI E2E `500 Internal Server Error` by raising Uvicorn's keep-alive timeout in `scripts/test_web_e2e.py` and surfacing Next.js proxy stderr / 5xx timestamps on failure.

## 3. What the app does now
- **Root cause (CI run `49793824023`):** All 210 browser assertions passed and FastAPI/Uvicorn logged zero `5xx` responses or exceptions. The single console error (`500 Internal Server Error` on `GET /api/journal?start=2026-12-16&end=2026-12-16&limit=1` during section 22) came from Next.js 16's rewrite proxy (`httpxy`), which pools upstream sockets in a LIFO `http.Agent` with no client-side idle timeout while Uvicorn defaulted to a 5-second `--timeout-keep-alive`. Exactly 5.0 seconds after a 6-request burst (`12:18:44.807` → `12:18:49.8`), Uvicorn closed an idle socket just as `httpxy` popped it for a new request (`ECONNRESET` / socket hang up → Next.js returned `500` without FastAPI ever seeing the request). Production (`web.habitspen.com`) is unaffected because nginx proxies `/api/*` directly to Uvicorn over HTTP/1.0.
- **Changes in [scripts/test_web_e2e.py](../../../../scripts/test_web_e2e.py):**
  - Passed `--timeout-keep-alive 1800` (30 minutes, longer than the 20-minute CI `e2e` job timeout) to `uvicorn` so Uvicorn never closes idle keep-alive connections out from under Next.js `httpxy` during E2E runs.
  - Captured `next start`'s `stderr` to a temporary file in `--built` mode (instead of discarding it to `subprocess.DEVNULL`) and printed any non-`output: standalone` lines when the E2E run exits non-zero, so any future proxy or SSR error is visible in CI logs.
- **Changes in [frontends/browser/e2e/web.mjs](../../../../frontends/browser/e2e/web.mjs):**
  - Added the 5xx `response` timestamp `NOTE` listener (matching the main `page` handler) to section 22's `watch(p)` helper and sections 24–25's tabs (`mcpTab`, `pTab`).

## 4. What was checked
- **Python syntax:** `backend\.venv\Scripts\python -m py_compile scripts\test_web_e2e.py` — **passed** (exit 0).
- **Formatting:** `pnpm dlx prettier@3 --write e2e/web.mjs` in `frontends/browser/` — **passed**.
- **Full built Web E2E (matches CI `e2e` job):** `backend\.venv\Scripts\python scripts\test_web_e2e.py --built` — **passed** (exit 0, 7m 21s, all 210 checks `PASS`, `No console errors, no failed checks.`).

## 5. Owner actions
- Review the working tree on `fix/e2e-keepalive-500`, commit, merge into `main`, and push.
- **No server commands needed:** No files in `deploy/`, `backend/`, or the web app itself changed.
- Confirm the resulting GitHub Actions **CI/CD** run on `main` passes **Web app in a real browser** and proceeds to image build and deploy.

## 6. Scope
Only `scripts/test_web_e2e.py`, `frontends/browser/e2e/web.mjs`, and this work log were changed. No application code, `backend/Dockerfile`, `deploy/` config, or production behaviour was modified.

## 7. Follow-up
- None required. (In self-hosted setups using `docker-compose.selfhost.yml`, Next.js `rewrites()` also talks to Uvicorn; if self-hosters ever report sporadic proxy 500s, raising `--timeout-keep-alive` or putting nginx in front of `api` resolves it there too.)

## 8. Files changed
- `scripts/test_web_e2e.py`
- `frontends/browser/e2e/web.mjs`
- `docs/logs/work/2026-12/2026-12-16-fix-e2e-keepalive-500.md` (new)
