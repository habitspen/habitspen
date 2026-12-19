# Today Polish & Groups: Agreed Design

Agreed with the owner in the design session of 19 Dec 2026 (branch `docs/grill-habit-groups`). Every decision has a row in [decisions-ui-and-product.md](../../trackers/decisions-ui-and-product.md) (`G1`–`G27`), the words are defined in [GLOSSARY.md](../../../GLOSSARY.md), and [ADR 0001](../../adr/0001-groups-separate-from-routines.md) explains why Groups sit beside Routines. The owner approved it on 19 Dec 2026; both steps are built (logs: [2026-12-19-today-completed-fold-and-edit-parts.md](../../logs/work/2026-12/2026-12-19-today-completed-fold-and-edit-parts.md) and [2026-12-19-habit-groups.md](../../logs/work/2026-12/2026-12-19-habit-groups.md)).

Two pieces of work, each on its own branch from `main`, in this order (`G1`):

| Step | Branch | Covers | Release | Status |
|---|---|---|---|---|
| 1 | `fix/today-polish` | Part 1 on Android, then the web (`G2`–`G4`) | Android `4.0.22+41`; web on push | Built 19 Dec 2026 |
| 2 | `feat/groups` | Groups: server, then Android, then the web (`G5`–`G27`) | Android `4.1.0+42`; server migration `0024`; web on push | Built 19 Dec 2026 |

---

## Part 1: Today Polish (`G2`–`G4`)

**Today's habit grid**
- The **Incomplete** heading, its number badge, its divider line and the space around it are removed. Not-done tiles start right under the "Habits" title row.
- The **Completed** heading stays, without its badge. Its divider line is replaced by the Archived fold's arrow **at the right end**: down when open, right when closed. Tapping anywhere on the heading row collapses or expands it. It is remembered on this device and starts open.
- About **12 dp more space above "Write about today"**.

**Edit layout** keeps the two parts apart: not-done tiles, then the Completed heading, then done tiles, exactly as outside Edit layout. A dragged tile (and the ‹ › buttons) moves only within its own part and stops at the edge; the other part never makes room. Ticking stays off while editing. Entering Edit layout no longer merges the tiles into one list, so nothing jumps.

**Web (`G4`)**: the same changes, plus the 19 Dec Android-only Today changes the web is missing: no Archive button on Today, centred empty states (no grey box), the floating **Done** pill while editing, and the light-grey selected date in Light theme.

---

## Part 2: Groups (`G5`–`G27`)

### What a Group is
- A **Group** has only a **name** (no colour, icon, time or reminders). It arranges the habit list on Tiles and Today into collapsible parts (`G5`, `G12`).
- A habit is in **one group or none** (`G11`). Routines are unchanged and stay many-to-many (`G7`).
- **Limits** (`G16`): 128 groups; names up to 40 characters; no two with the same name, ignoring capitals (*"You already have a group called Health."*); "Completed" is not allowed as a name.
- The Create menu's Routine line changes from *"Timed group of habits"* to **"Habits for a time of day"** (`G10`).

### Order (`G19`)
Ungrouped habits come first with no heading, then groups in the person's order; inside a group, the Habit order. Tiles and Today use the same order. A new habit goes to the end of the ungrouped part, or to the end of its group. A new group goes to the end of the list (`G27`).

### Headings
Same look as today's Completed heading (14 px, bold, muted), with the arrow at the right end and no counts. Tapping the row collapses or expands it. Open/closed is remembered **on this device only, separately for Today and Tiles**, until changed. New groups start open (`G26`).

### Tiles › Habits
```
Tiles.                                  [+]
Habits | Routines
                            [Group] [Reorder]
Read 20 pages
Call mum
Health                                   ⌄
  Drink water
  Stretch
Work                                     ⌄
  No habits                  ← empty group (G15)
Archived · 2                             ›
```
- **[Group]** sits immediately left of **[Reorder]** and shows from 1 active habit (`G20`).
- An **empty group** stays, with a quiet "No habits" line, until deleted. Empty groups are hidden on Today (`G15`).
- **Archived habits** show only in the Archived fold and remember their group; **Restore** puts them back (`G14`).

**Group mode (`G20`, `G22`)**
- The hint reads "Select habits to group" and the button turns into **Done**. Reorder hides.
- Tapping a row selects it (a circle on the row) instead of opening the editor. Archived habits can't be selected (`G27`).
- Once anything is selected, a floating **"Move N to a group"** button appears. It opens a sheet listing **New group…** (type a name), the existing groups and **No group**.
- Selected habits may come from different groups.
- After a move, the mode stays open, the selection clears, and a message says *"Moved 2 habits to Health"*.
- A new group needs at least one habit.
- Each group heading shows a **pencil**. It opens a sheet with the name, **Save** and **Delete group**.
- Deleting asks first: *"Delete the group Health? Its 5 habits stay, without a group."* The habits become ungrouped (`G13`).

**Reorder mode (`G23`)**
- Group headings get a drag handle and ↑ ↓ buttons. Dragging a heading moves the whole group; its habits fold under it while dragging.
- Dragging a habit past a heading moves it into that group. This is the only drag that changes a habit's group.
- The ungrouped part always stays on top.

**Habit editor (`G21`)**
- A **Group** choice under *More options*: No group, the groups, **+ New group**.
- The summary line includes it (*"Medium importance · Health · no reminder"*).

### Today
```
Habits                          [Edit layout]
[Read      ] [Call mum  ]     ← ungrouped, no heading
Health                                 ⌄
[Drink water] [Stretch   ]
Work                                   ›     ← collapsed, still has habits left
Completed                              ⌄
[Pray      ] [Vitamins  ]

          ( Write about today )
```
- A group shows only if it has habits due that day.
- **As habits get done (`G24`)**:
  - A ticked tile leaves its group for the single **Completed** section, which has no group headings inside.
  - A group with nothing left loses its heading. Un-ticking brings the tile and the heading back.
  - A collapsed heading that is still listed is the only sign that something is left in it.
- **Edit layout (`G25`)**:
  - The ungrouped part, each group and Completed stay separate. Tiles move only within their own part, so a habit's group never changes on Today.
  - Collapsed groups stay collapsed until their arrow is tapped.
  - In Completed, a done tile moves only past done tiles of its own group. With no groups at all, it moves freely.
- **Past days** look exactly like today. **Future days** show groups with every tile and no Completed section (`G27`).
- The routine carousel, the Routines tab and Today's timeline are unchanged.

### Everywhere else
- **Sync, offline, guests (`G6`)**: groups sync to every device and the web and work offline. Guests have groups too.
- **Guest moving into an existing account**: groups with the same name become one (`G27`).
- **Two devices offline**: if both create the same name, both groups are kept and nothing is lost (`G27`).
- **Backups and exports**: groups go into backup files and the JSON and CSV exports (`G6`).
- **Imported habits** (Loop, CSV) arrive ungrouped (`G27`).
- **AI connections** see each habit's group but can't change groups (`G17`).
- **Stats** are unchanged; there are no per-group stats (`G18`).
- **Older app versions** keep working, show habits ungrouped and never erase groups. If one gets in the way, the minimum version is raised instead (`G9`).
- **Store and website**: Play release notes mention Groups; the website and store listing stay as they are for now (`G27`).

---

## Technical Plan (agent's choices)

**Server (`backend/`)**
- **Model and migration.** New table `groups` and model `Group`, following the routines (`categories`) pattern:
  - columns: UUID `id`; `user_id` with `ondelete="CASCADE"`; `name` (`String(60, collation="C")`); `position`; `updated_at`; soft `deleted`;
  - forced RLS, policies, explicit grants and column `GRANT UPDATE`;
  - coverage in `EXPORTED_TABLES`, `store.blanked`, `housekeeping._BLANK` and `sqlite_import.POSTGRES_ONLY`.

  Habits get a nullable `group_id` (no foreign key, like `category_id`). It is checked like `_own_category`: a deleted or foreign group leaves the habit ungrouped. Migration `0024_groups` is expand-only.
- **Rules.** `max_groups = 128` in `app/config.py`. Name rules (40 typed, unique ignoring case among live groups, not "Completed") are enforced by REST create and rename and by both apps. Sync uploads accept duplicates, so an offline device never loses a group.
- **API.** REST routes for list, create, rename, delete and reorder, plus one bulk "move habits to group" call for Group mode. Each new route gets a cross-account case in `tests/test_two_accounts.py`. Sync gains a `groups` list and the habit's `group_id`. Fields an app omits keep their server values, so `min_android_version` / `min_web_version` should not need to change.
- **Exports and AI.** The JSON export gains `groups`; the CSV gains a `group` column. MCP `list_habits` / `get_today` add `group_id` and `group_name`, read-only.
- **Naming.** The icon picker's code keeps its old "habit groups" names for icon sets: no rename in this work, and the glossary records the difference.

**Android (`frontends/mobile/`)**
- **Data.** SQLite `v9`: a `groups` table and `habits.group_id`, plus repository, sync and limits.
- **Limits.** The 128-group limit goes into `repository.dart`, `backup.dart` and `guest_merge.dart`, in step with the server.
- **Backups and guests.** Backup file version `2` (version 1 files still restore). The guest merge folds same-named groups together.
- **Collapsed state.** Kept in local prefs, keyed by screen and group id, and kept across sign-out like the theme.
- **Screens.** `today_habit_grid.dart` sections become a list of parts (ungrouped, each group, Completed) reusing the existing section motion. `habits_screen.dart` gains Group mode and headings in Reorder.

**Web (`frontends/browser/`)**: the same model in `habits-screen.tsx`, `today/habit-grid.tsx` and the editors. Collapsed state is kept in `localStorage`. The Group mode sheet opens as a dialog on a computer.

## Verification (each step, per AGENTS.md)
- **Server:** `pytest`, `devdb.py check-migrations`, and `test_live_sync.py` against a server with groups.
- **Android:**
  - `flutter analyze`, `flutter test -j 1` and `tool/screenshots_test.dart` (incl. A01);
  - new widget tests for every rule above (parts never mix in Edit layout, heading disappears and returns, Completed drag stays inside its group, collapse memory per screen);
  - a release build installed on the A15 and the A01.
- **Web:** `pnpm lint`, `pnpm test`, `pnpm build`, and `test_web_e2e.py --built` with new Group mode and Today sections checks.
- **Before step 2 is pushed:** the Schemathesis fuzz run, `test_flood.py` and `test_production_stack.py`, because the sync schema changes.

## Not in This Work
- Routine redesign as timed actions (`G8`).
- Per-group stats (`G18`).
- AI managing groups (`G17`).
- Group colours or icons.
- A **Group** row in the Create menu.
