# Links to missing files removed from the docs

## 1. Branch, date and status

Branch `docs/remove-ghost-links`, 23 December 2026, in its own worktree (`.claude/worktrees/ghost-links`), because another agent was working on `feat/kotlin-b1-look-and-frame` in the main folder. Done.

## 2. Owner decisions

The owner asked for the ghost links to be removed and for the other documents to be checked too.

## 3. What the app does now

Nothing changed in any app, the website or the server.

- **Why they existed:** this repository was made from a private one on 16 Dec 2026. The older trackers, the log index and three server documents were left out, but the links to them stayed.
- **`AGENTS.md`** no longer sends agents to files that don't exist. The eight sections of a work log are now listed there. It also says where out-of-scope bugs go, since there is no problem tracker here: into the log's Follow-up section, and to the owner.
- **`docs/README.md`** lost the missing entries and keeps one line that says what stayed in the private repository.
- **`deploy/README.md`** points to what is here instead: the install scripts, nginx's limits file, the backend's security document.
- **`docs/operations/backups-and-restore.md`** still needs two of the private documents (moving to a new server, changing the backup key). It names them as text and says where they are.
- **Repaired, because the target exists:** 7 links in older logs with one `../` missing, 1 wrong address in Stage A's setup plan, and 5 links to headings that had been renamed or removed. In logs only the link's address changed, not the text.

## 4. What was checked

- A script went through every tracked Markdown file: 40 links to a missing file or heading before, 1 after. That one is a false alarm (`%28info%29` is the encoded name of the folder `(info)`, which exists).
- File paths written as plain text were checked too. What is left are files made on the PC (`backend/.env`), examples (`YYYY-MM`), files still to be built, and older logs describing the gap.
- `git diff --check` is clean.
- **Not run:** the test suites, because only documents changed.

## 5. Owner actions

Commit and merge with the commands in the report.

## 6. Scope

Documents only. No ADR or glossary entry changed. Left as they are: two old database migrations whose comments name a private document, and `scripts/export_public_repo.py`, which lists the left-out files on purpose.

## 7. Follow-up

None.

## 8. Files changed

- New: this log.
- `AGENTS.md`, `deploy/README.md`, `docs/README.md`, `docs/plans/README.md`, `docs/plans/kotlin-android-rebuild/stage-a-setup.md`, `docs/operations/backups-and-restore.md`, `docs/operations/vps-hardening.md`, `docs/product/accounts-and-limits.md`, `frontends/mobile/AGENTS.md`.
- Link addresses only: six logs of 15 to 20 December in `docs/logs/work/2026-12/`.
