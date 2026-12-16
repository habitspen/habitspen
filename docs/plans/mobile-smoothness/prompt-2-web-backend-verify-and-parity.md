# Prompt 2: Verify the web and backend; match the simpler editors on the web

**Run after prompt 1 has finished.** Recommended: **Sonnet 5.5 · high** (or Opus 5.5 · medium). Don't run another prompt of this wave at the same time.

```text
You are continuing unfinished work on the Habits Pen repo, branch `perf/mobile-smoothness-and-create-screens` (already checked out). Earlier agents' work is uncommitted in the working tree.

Read first, in this order:
1. AGENTS.md (root), backend/AGENTS.md, frontends/browser/AGENTS.md — rules you must follow (never commit/stash/push/deploy; pnpm only, never npm/npx; uv only, never pip; prettier on changed JS/TS/CSS; plain-language report).
2. docs/plans/mobile-smoothness/README.md — this wave and its shared rules.
3. docs/logs/work/2026-12/2026-12-16-mobile-smoothness-icons-create-forms.md — what was written and what is NOT verified yet.
4. docs/architecture/web-architecture.md, docs/architecture/web-verification-and-gotchas.md, docs/architecture/backend-data-and-sync.md.

HARD RULE — the owner's PC has 16 GB RAM and a previous session crashed it:
- One heavy job at a time (pytest, vitest, pnpm build, E2E, Docker runners). Never in parallel.
- vitest with `--maxWorkers=2`; pytest with `-n 2`. Check free memory before each step. Stop only processes you started; clean Docker containers with `docker rm -fv`.

Your job:
A. Backend (Docker Desktop must be running; ask the owner to start it if not):
   - Review backend/alembic/versions/0023_more_icons.py, models.py, schemas.py and shared/habit-icons.json: expand-only, safe to roll back to the previous release, downgrade clears unknown icons first. Older apps (Android ≥4.0.0, web ≥2.0.0) must keep syncing: confirm they only ever send icon names the server accepts, and that the server never sends them anything that breaks them (unknown icon names fall back to an automatic icon there).
   - `cd backend && uv sync --locked && .venv/Scripts/python -m pytest -n 2 && .venv/Scripts/python devdb.py check-migrations`. Fix failures.
B. Web checks: `cd frontends/browser && pnpm lint`, then `pnpm exec vitest run --maxWorkers=2`. 3 tests in src/components/journal/journal-screen.test.tsx failed last time while the PC was overloaded — rerun that file alone and find out if they are real. Then `pnpm build`, then (alone) `backend/.venv/Scripts/python scripts/test_web_e2e.py --built`. Fix what breaks.
C. Web parity with the new Android editors (Android is the reference: frontends/mobile/lib/ui/habit_form_screen.dart, collection_sheet.dart, hp_form_parts.dart; take screenshots there only if you need to see them — `flutter test tool/screenshots_test.dart`, alone):
   - Habit editor (src/components/habits/editors.tsx): preview, Name, Type, Icon (grouped — make it compact like Android: group chips over one grid rather than all 81 at once, name tooltip on hover/focus, picked icon's name beside the label), Colour, Days up front; a "More options" fold (collapsed by default, one-line summary) with Description, Importance, Routines, Reminder. The tile size field is already gone and new habits default to wide — keep that.
   - Routine editor: Name, Start time, Habits, Icon (Auto + 20, same compact picker), Colour up front; End time, Rings on, Sound, Vibration under More options (only while a start time is set).
   - Shorter hints exactly as Android (see hp_controls.dart hpLogHint / hpWeightHint). Keep keyboard and screen-reader access (WCAG AA, ≥14 px text, focus rings). Keep it light: no heavy blur or layout thrash.
   - Update/add vitest tests and E2E checks for the new layout; run prettier on changed files.
D. Re-run lint, vitest (maxWorkers=2), build and E2E one after another until clean. Report exact counts.
E. Update docs (web-architecture.md, product docs that describe the web editor, root AGENTS.md test counts if they changed) and the progress log (§3, §4, §8). Every markdown file under 400 lines.

Finish with a short plain-language report: what you verified, what you changed on the web, test counts, anything that still worries you. Suggest a Conventional Commit message (suggest only).
```
