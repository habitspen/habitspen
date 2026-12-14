# Habits Pen: Web App

The Next.js browser client (`web.habitspen.com`) and public marketing site (`habitspen.com`). Full setup, product behaviour, and operational docs live in the [project README](../../README.md) and [docs/README.md](../../docs/README.md).

## Commands

```powershell
pnpm install      # locked install (never use npm or npx)
pnpm dev          # starts local PostgreSQL (Docker), local FastAPI backend (uv), and web app
pnpm dev:live     # web app against production web.habitspen.com (REAL data; shows "Live data" badge)
pnpm dev:web      # web app only, proxying /api to API_URL (default http://127.0.0.1:8000)
pnpm lint         # ESLint 10
pnpm test         # 382 unit & component tests (Vitest)
pnpm build        # production Next.js build (also validates Cache Components prerendering)
```

## Overview

- **Stack:** Next.js 16 (App Router + Cache Components), React 19, TypeScript, TanStack Query, Tailwind CSS 4 (preflight only), and plain white Habits Pen CSS (`hp-*` classes; no component library).
- **Routes (`src/app/`):**
  - App screens (`(app)/`): Today (`/` and `/today`), Habits (`/habits`), Habit detail (`/habits/[id]`), Stats (`/stats`), Settings (`/settings`, `/settings/[group]`).
  - Public marketing site (`site/`): served at `habitspen.com/` via `src/proxy.ts` host routing.
  - Account pages (`(account)/`): `/login`, `/signup`, `/forgot-password`, `/verify-email`, `/reset-password`, `/confirm-email`, `/delete-account`, `/not-me`, `/not-signed-up`.
  - Information pages (`(info)/`): `/privacy`, `/terms`, `/help`, `/android`.
- **Same-origin API proxy:** Browser requests go to `/api/...` on the same origin and are forwarded to the backend ([next.config.ts](next.config.ts) locally, nginx in production).
- **Invisible sign-in check:** Signed-in pages stay invisibly hidden (`visibility: hidden`) until `/api/auth/me` confirms the session, preventing flashes when signed out remotely ([src/lib/sign-in-check.ts](src/lib/sign-in-check.ts)).
- **E2E tests (`e2e/`):** Run from the repo root via `backend\.venv\Scripts\python scripts\test_web_e2e.py --built`.
- **Agent notes & deep-dives:** [AGENTS.md](AGENTS.md), [docs/architecture/web-architecture.md](../../docs/architecture/web-architecture.md), and [docs/architecture/web-verification-and-gotchas.md](../../docs/architecture/web-verification-and-gotchas.md).
