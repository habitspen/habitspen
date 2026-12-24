# Contributing to Habits Pen

Thank you for helping make Habits Pen better!

## Development Setup

- **Backend (`backend/`)**: Python 3.14+, `uv sync --locked`, PostgreSQL 18 (see `backend/compose.dev.yml`). Run `uv run pytest && uv run python devdb.py check-migrations`.
- **Web (`frontends/browser/`)**: Node 24+, `pnpm install --frozen-lockfile`. Run `pnpm lint && pnpm test && pnpm build`.
- **Mobile (`frontends/mobile/`)**: Flutter 3.50+, `flutter pub get`. Run `flutter analyze && flutter test`.

## Guidelines

- Keep scoring rules identical across `backend/app/services/scoring.py`, `frontends/mobile/lib/core/scoring.dart`, and `frontends/browser/src/lib/habits.ts` (validated against `shared/scoring-cases.json`).
- Never add ads, third-party analytics trackers, or paid feature gates.
- Keep pull requests focused and include tests for new behavior.
