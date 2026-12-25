# Kotlin Stage E: the plan for accounts and sync

## Branch, date and status

`docs/kotlin-stage-e-plan` · 25 Dec 2026 · **Done**, not committed. Made on laptopA during the night, though the table gives this chat to laptopB: laptopB was free of work, and the owner asked for it.

## Owner decisions

None new. Three choices told, to object to if you disagree ([stage-e.md §6](../../../plans/kotlin-android-rebuild/stage-e.md#6-choices-told-object-if-you-disagree)):

- **C41** *Signed-in devices* counts to 16, as the server does. Today's app says *"of 8"*.
- **C43** A password you typed isn't kept when Android closes the app meanwhile. Email and name are.
- **C45** While a new access key is on the screen, its picture in *recent apps* is hidden.

## What the app does now

Nothing new: this is a plan. When it is built you log in and see the habits of the website, a change on one side arrives on the other, and a guest can move into an account without losing anything.

- **[stage-e.md](../../../plans/kotlin-android-rebuild/stage-e.md):** eight slices in three chats, the names they share, who writes which file, the tests.
- **[stage-e-sync.md](../../../plans/kotlin-android-rebuild/stage-e-sync.md):** every request, the words for each failure, when it syncs, one round step by step, a guest's move, how the live test drives the Kotlin app.
- **[stage-e-screens.md](../../../plans/kotlin-android-rebuild/stage-e-screens.md):** every text and state of the log-in and account screens.

## What was checked

- Every text, time, size and limit was taken from today's app (`login_screen`, `account_screens`, `reset_code_screen`, `welcome_back_screen`, `guest_login_sheet`, `settings_*`, `activity`, `api_client`, `sync_service`, `local_db`, `guest_merge`, `app_controller`) and from the server (`config.py`, `routers/`).
- Found while checking: a wrong password on the account pages is a `400`, not a `401`; a permission switch sends only itself; two jobs of the pipeline run `scripts/test_live_sync.py`, and a red one stops a deploy. All three are in the plan.
- Links and heading marks of the three files, and their length (under 400 lines).

**Not run:** no program; a plan has nothing to run. **Not proven:** that chat 1 fits into one sitting. It may stop after any slice.

## Owner actions

Commit it with the commands in the report. Then laptopB's next text is Stage E, BUILD chat 1.

## Scope

Documents only.

## Follow-up

- Today's Flutter app shows *"of 8"* signed-in devices though 16 are allowed (`deviceLimit` in `frontends/mobile/lib/ui/settings_cards.dart`). Only the text is wrong. Not changed.
- BUILD chat 1 will change `scripts/test_live_sync.py`, which the pipeline runs; its report must begin with that warning.

## Files changed

`docs/plans/kotlin-android-rebuild/`: `stage-e.md`, `stage-e-sync.md`, `stage-e-screens.md` (new), `README.md` (Stage E's row, laptopB's *Next*, where things are written), `04-persistence-and-upgrade.md` (one link) · this log.
