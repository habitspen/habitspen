# Today Polish & Groups: Design Session (docs only)

## 1. Branch, date and status
Branch: `docs/grill-habit-groups` (from `main`), 19 December 2026. Status: **Design agreed, awaiting the owner's explicit approval to build.** No app, server or test code changed.

## 2. Owner decisions (19 Dec 2026)
Four rounds of questions, all answered. The 27 decisions are `G1`–`G27` in [decisions-ui-and-product.md](../../../trackers/decisions-ui-and-product.md). The main ones:
- **Today polish ships first** as its own release, on Android and the web. It also brings the web the 19 Dec Android-only Today changes.
- **Today's grid**: the Incomplete heading, its badge, divider and spacing go. Completed loses its badge and gets a collapse arrow. Edit layout never mixes done and not-done tiles.
- **Groups are a new, name-only thing beside Routines.** Routines stay untouched until their own redesign (the owner sees them as ordered, timed actions, not collections of habits).
- **One group per habit.** Groups show on Tiles › Habits and on Today. Ungrouped habits come first with no heading.
- **Managing groups**: Group mode next to Reorder. Groups can be rearranged in Reorder, and the habit editor has a Group choice.
- **On Today**: done tiles leave their group for the single Completed section.
- **Sync and backups**: groups sync, work offline and in guest mode, and go into backups and exports. Collapsing is remembered per device and per screen.
- **Not now**: AI can only read groups, and there are no per-group stats.
- **Older apps may break** where needed, because there are no real users yet (`G9`). Data is never lost.

## 3. What the app does now
Unchanged. The agreed behaviour is written up in [docs/plans/today-polish-and-groups/README.md](../../../plans/today-polish-and-groups/README.md) for the build sessions.

## 4. What was checked
- **Code and docs read:**
  - Today grid sections and Edit layout (`today_habit_grid.dart`, `today_screen.dart`, web `habit-grid.tsx`);
  - the Tiles Reorder bar and Archived fold (`habits_screen.dart`);
  - the routine and habit models and sync merge (`models.py`, `store.py`), MCP tools and limits (`config.py`);
  - the backup format, the Create menu wording, the product docs, the 17 and 19 Dec Today logs, and the old private repo's decision trackers.
- **Facts found:**
  - Edit layout on Android merges done and not-done tiles.
  - The web already splits Today into Incomplete/Completed but lacks the 19 Dec changes.
  - Tiles and Today share one habit order.
  - "Habit groups" is already the code's name for icon sets.
  - The Create menu calls a routine a "Timed group of habits".
  - Fields an older app omits keep their server values.
  - The closed test had 0 testers on 17 Dec.
  - This repo has no `docs/trackers/` folder.
- **Docs checked:** every changed markdown file is under 400 lines, and its relative links resolve.

## 5. Owner actions
- Review the design in [docs/plans/today-polish-and-groups/README.md](../../../plans/today-polish-and-groups/README.md). Object to anything in `G27` (agent's choices), or approve it to start step 1 (`fix/today-polish`).
- Commit this docs branch:
  ```powershell
  git add -A
  git commit -m "docs: agree today polish and habit groups design"
  git switch main
  git merge --no-edit docs/grill-habit-groups
  git branch -d docs/grill-habit-groups
  ```

## 6. Scope
Docs only: glossary, ADR, decision tracker, plan, roadmap, docs hub and AGENTS.md map. No changes to `backend/`, `frontends/`, `shared/`, scoring or the sync protocol.

## 7. Follow-up
- Step 1 `fix/today-polish` (Android `4.0.22+41`, then web) and step 2 `feat/groups` (server `0024`, Android `4.1.0+42`, web), after approval.
- Routine redesign as ordered, timed actions: its own design session after Groups ([roadmap](../../../product/roadmap-after-launch.md)).
- The rest of `docs/trackers/` (rules, active and history decisions, problems) still lives only in the old private repo. AGENTS.md's links to those files don't resolve here.

## 8. Files changed
- `GLOSSARY.md` (new)
- `docs/adr/0001-groups-separate-from-routines.md` (new)
- `docs/trackers/decisions-ui-and-product.md` (new)
- `docs/plans/today-polish-and-groups/README.md` (new), `docs/plans/README.md`
- `docs/product/roadmap-after-launch.md`, `docs/README.md`, `AGENTS.md`
- This log
