# Contributing to Habits Pen

Thank you for helping make Habits Pen better!

## Development Setup

- **Backend (`backend/`)**: Python 3.14+, `uv sync --locked`, PostgreSQL 18 (see `backend/compose.dev.yml`). Run `uv run pytest && uv run python devdb.py check-migrations`.
- **Web (`frontends/browser/`)**: Node 24+, `pnpm install --frozen-lockfile`. Run `pnpm lint && pnpm test && pnpm build`.
- **Android (`frontends/android/`)**: Java from Android Studio, Android SDK. Run `./gradlew check` (PowerShell: `.\gradlew.bat check`).

## Guidelines

- Keep scoring rules identical across `backend/app/services/scoring.py`, `frontends/android/core/domain/src/main/kotlin/com/habitspen/core/domain/scoring/Scoring.kt`, and `frontends/browser/src/lib/habits.ts` (validated against `shared/scoring-cases.json`).
- Never add ads, third-party analytics trackers, or paid feature gates.
- Keep pull requests focused and include tests for new behavior.
