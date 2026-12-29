# Plans: Prompt Waves

A **wave** is a set of prompts that together finish one larger piece of work. Each prompt is pasted into a fresh agent session, and every wave has its own folder with:
- a `README.md`: the order, the recommended model and depth per prompt, and the rules every prompt shares;
- one file per prompt.

Each wave's progress log lives in `docs/logs/work/YYYY-MM/` and is named in its README.

The Kotlin Android rebuild is planned and built in stages instead of prompts: its [README](kotlin-android-rebuild/README.md) holds the text to paste for each chat and the rules, [stages.md](kotlin-android-rebuild/stages.md) the brief of each stage, and [two-laptops.md](kotlin-android-rebuild/two-laptops.md) which of the two laptops does what.

| Wave | Started | Status | Prompts |
|---|---|---|---|
| [full-check/](full-check/README.md) | 29 Dec 2026 | Planned; no stage has run yet (log: [2026-12-29-full-check-plan.md](../logs/work/2026-12/2026-12-29-full-check-plan.md)) | Five test stages for Astra and Gemini that prove faults and repair nothing: 1 server · 2 website · 3 Android app · 4 VPS, deploys, backups and GitHub · 5 everything together |
| [kotlin-android-rebuild/](kotlin-android-rebuild/README.md) | 20 Dec 2026 | Active: the foundation is specified (`01`–`04c`), its audit is [answered](kotlin-android-rebuild/gate-1-resolution.md), Stage A is [built and checked](kotlin-android-rebuild/stage-a-check.md), Stage B is [built and checked](kotlin-android-rebuild/stage-b-check.md), Stage C is [built and checked](kotlin-android-rebuild/stage-c-check.md), Stages [D](kotlin-android-rebuild/stage-d.md) and [E](kotlin-android-rebuild/stage-e.md) are being built, Stage F is [planned](kotlin-android-rebuild/stage-f.md). Where it stands: its [README §2 and §3](kotlin-android-rebuild/README.md#2-the-stages) | Six stages, each ending with an app that runs: A foundation · B look, Today, Tiles · C Journal, Stats, Settings, backups · D reminders, App Lock · E accounts, sync · F compare, speed, release |
| [background-import/](background-import/README.md) | 27 Dec 2026 | Agreed 27 Dec 2026; steps 0 to 2 built, step 3 (Kapp, after `5.0.0`) not started | A plan, not prompts: step 0 the website waits longer · step 1 server · step 2 website · step 3 Kapp after `5.0.0` |
| [today-polish-and-groups/](today-polish-and-groups/README.md) | 19 Dec 2026 | Approved; step 1 (Today polish) built 19 Dec 2026, step 2 (Groups) built 19 Dec 2026 (logs: [design](../logs/work/2026-12/2026-12-19-today-polish-and-groups-design.md), [step 1](../logs/work/2026-12/2026-12-19-today-completed-fold-and-edit-parts.md), [step 2](../logs/work/2026-12/2026-12-19-habit-groups.md)) | Agreed design, not prompts: step 1 Today polish (Android, web) · step 2 Groups (server, Android, web) |
| [android-smoothness-v4/](android-smoothness-v4/README.md) | 17 Dec 2026 | Done 18 Dec 2026 (`4.0.15+34`, log: [2026-12-17-android-smoothness-v4-wave.md](../logs/work/2026-12/2026-12-17-android-smoothness-v4-wave.md)) | 60 fps foundation & calendars · Welcome, multi-tab swipe, auth & journal jump · Today split, routines, flame & smooth detail/editors · Web parity & full verification · A15 + weak-phone profiling, video audit & release `4.0.15+34` |
| [mobile-smoothness/](mobile-smoothness/README.md) | 16 Dec 2026 | Done 17 Dec 2026 (log: [2026-12-16-mobile-smoothness-icons-create-forms.md](../logs/work/2026-12/2026-12-16-mobile-smoothness-icons-create-forms.md)) | Android verify & finish · Web & backend verify + editor parity · Phone timing, final review & release hand-off |

Older waves (`journal-and-mcp/`, `bug-fixes/`, `frontend-redesign/`, `backend-hardening/`) are not in this repository.
