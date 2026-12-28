# Habits Pen

**Habits Pen** is a 100% free, ad-free, open-source (**AGPL-3.0**) habit tracker and daily journal for the web and Android.

- **Web & hosted instance:** [habitspen.com](https://habitspen.com) · [web.habitspen.com](https://web.habitspen.com)
- **Self-hosting guide:** [docs/self-hosting.md](docs/self-hosting.md)
- **License:** [GNU AGPL v3.0](LICENSE)

## Features

- **All features unlocked, zero ads, zero paywalls:** All 4 themes (*Grey mist*, *Graphite*, *Black OLED*, and *Liquid Glass*), AI & MCP connections, multiple journals, routines, stats, and offline Android mode.
- **Full data portability:** Export everything as Habits Pen JSON (`v2`), Habits CSV, or Journal CSV, and import from Habits Pen backups, plain CSV spreadsheets, or Loop Habit Tracker (`.csv` / `.zip`) on both web and Android (signed-in and guest modes).
- **Offline-first Android app:** Works locally without an account (with full backup/export/import), or syncs with `web.habitspen.com` or your own self-hosted server.
- **AI & MCP integration:** Connect Claude, ChatGPT, Cursor, or any MCP-compatible assistant via OAuth 2.1 or Personal Access Keys with granular permissions.

## Stack

| Folder | Purpose | Stack |
|---|---|---|
| `backend/` | API, sync & MCP server | Python 3.14, FastAPI, SQLAlchemy, PostgreSQL 18, Alembic, `uv` |
| `frontends/browser/` | Web app & marketing site | Next.js 16, React 19, Tailwind 4, TanStack Query, `pnpm` |
| `frontends/android/` | Offline-first Android app | Kotlin, Jetpack Compose, SQLite, local notifications |
| `deploy/` | Production blue/green Compose & nginx | Docker Compose, nginx, Bash |
| `shared/` | Cross-platform test fixtures | JSON, CSV |

## Support the Project

Habits Pen has no ads, no tracking, and no paid tiers. If it helps your daily routine, you can support ongoing development voluntarily:

- [Substack](https://habitspen.substack.com)
- [Patreon](https://www.patreon.com/habitspen)
- [GitHub Sponsors](https://github.com/sponsors/habitspen)
- [Buy Me a Coffee](https://buymeacoffee.com/habitspen)
