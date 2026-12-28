# Kotlin Android Rebuild — Kept for After the First Version

Written 22 Dec 2026 · status: **on hold**. Nothing on this page is built, tested, reviewed or advertised for `5.0.0`.

**Why (owner decision K10, 22 Dec 2026):** the first Kotlin version does what Flutter `4.1.0+42` does and nothing more. Today's app has no widgets, no watch app and none of the extras below. They are discussed after the owner has run and tested the Kotlin build, and widgets when they are about to be built. Smooth upgrades (§5) wait for real users (K11). The notes are kept so that work already done isn't repeated; **every point is a proposal to discuss again, not a decision**, apart from K6, which is the owner's.

---

## 1. Small Extras on the Phone

| ID | Extra | What the first version does instead |
|---|---|---|
| C6 | After Android closed the app in the background, reopen on the same page with its unsaved text ([ADR 0005](adr/0005-navigation-and-state.md) rule 7 and its check) | starts on Today, as Flutter does ([02 §5.4](02-system-architecture.md#54-start-up)) |
| Part of C9 | **Save a copy** on the "can't open your data" screen: `habits-pen-data-YYYY-MM-DD.zip` with `habits.db`, `-wal` and `-shm`, read as bytes, behind the phone's own screen lock when it has one | shows what is wrong, says nothing was deleted, offers **Try again** ([04 §5.3](04-persistence-and-upgrade.md#53-the-cant-open-screen-choice-c9)) |
| Part of C16 | Finding out by itself whether an interrupted import arrived: keep the ID of the newest **Recent activity** row (`GET /api/auth/activity`) before sending, look for a newer *Data imported* row afterwards, and keep import off until it is known | says it isn't sure and asks the person to check ([04c §6](04c-accounts-writes-and-privacy.md#6-imports-into-an-account-three-outcomes)) |

---

## 2. Home Screen Widgets

**Question Q2, when the time comes:** which widgets, and what does tapping an *avoid* or *percentage* habit on one do? First idea: a small **Today's score** ring and a resizable **Today's habits** list; tapping a check-off habit ticks it there, avoid and percentage habits open the app on that habit.

**App Lock (K6, the owner's):** with App Lock on, widgets and the watch hide habit details and can't tick, unless the person turns on a switch in **Settings › Privacy & security** (W-L). How that was going to work:

- Habits show **only when all of these are known to be true**: the store is `Ready`; the phone is a guest's or signed in; App Lock is off or `meta.show_when_locked` is on. Everything else draws *"Habits Pen · Locked"* (App Lock on) or *"Open Habits Pen"*, with no score, names or ticking (C2). One pure function, `Privacy.of(state)` in `:core:data`, decides.
- `show_when_locked` is an observable `meta` key, off by default, not kept across a wipe, removed when App Lock is turned off.
- Widgets staying hidden even while the app is open (C15) was the agent's proposal. The owner has not agreed to it.
- **Hide first, show last:** turning the lock on, signing out or wiping redraws widgets hidden before the screen says it is done; the redraw is awaited for up to 5 s and asked for again at the next process start. Every process start redraws each widget once, hidden. A tick from a widget asks `Privacy.of` again inside its write turn.
- Tests: `PrivacyTableTest`, `WidgetPrivacyTest`, `TickWhileHiddenTest`, and turning the lock on with a widget in view on the A15.

**How it would be built:** a `:widget` library module (model, domain, data, designsystem) merged into `:app`, reaching the graph through `WidgetDependencies`; Jetpack Glance if a trial build passes the size and cold-start gates, else the platform's `RemoteViews`. Glance 1.2.0 brings WorkManager and, through it, Room, so [ADR 0012](adr/0012-room-only-inside-workmanager.md) applies only then: Room and WorkManager allowed on the run-time classpaths of `:widget` and `:app`, only behind Glance; `androidx.work` declared in `:app` alone; no `WorkManagerInitializer` in the merged manifest. Until then both are banned everywhere ([02 §6](02-system-architecture.md#6-tech-stack)).

---

## 3. Watch App (Wear OS)

**Question Q3:** the watch needs Google's Play services, which F-Droid doesn't allow. Is it fine that the watch works only with the Google Play version of the phone app? First idea: yes.

**Question Q4:** what should the watch do? First idea: a tile with today's score and the next routine, a list of today's not-done habits to tick, and the score on the watch face.

**How it would be built:** `:core:watch-protocol` (JVM, model only: phone↔watch message shapes), `:wearlink` (phone side, `play` flavour only) and `:wear` (Compose for Wear OS, Tiles, `minSdk 30`, version-code target `1`). `play-services-wearable` would be allowed in the last two alone, and `androidx.wear.compose` in `:wear`. `WearGraph.kt` would name the dispatchers there; `WatchLink` gets a fake for tests.

---

## 4. Parts of the Decision Records That Wait With This

The records are left as written. Until this work starts, these parts don't apply:

| Record | Part on hold |
|---|---|
| [ADR 0001](adr/0001-directory-and-cutover.md) | rule 1: the widgets, the watch link and the Wear OS app in the build; rule 3: version-code target `1` (watch) |
| [ADR 0004](adr/0004-dependency-injection.md) | rule 4 and its checks: `WidgetDependencies`, `WearLinkDependencies`, Glance callbacks; `WearGraph` |
| [ADR 0005](adr/0005-navigation-and-state.md) | rule 7 and the check "Restored after the process is killed" |
| [ADR 0012](adr/0012-room-only-inside-workmanager.md) | the whole record |
| [ADR 0013](adr/0013-fewer-modules-cohesive-classes.md) | its count of 23 modules includes `:widget`; the first version has 22 |

**Why nothing has to be rebuilt later:** the data core already runs without a screen, because reminders need it to ([01 §2](01-charter-and-parity.md#2-milestones)). Widgets and a watch link would be new modules on top of it.

---

## 5. Smooth Upgrades, Once There Are Real Users (K11)

The first version starts fresh ([ADR 0014](adr/0014-start-fresh.md)). When real people use the app, these come back:

- **Every new Kotlin version opens the data of every earlier Kotlin version**, with a checked safety copy before the first change to a file ([ADR 0010](adr/0010-upgrade-support-outlives-flutter.md) rules 5 and 6 describe one that can be repeated safely).
- **The server keeps serving older app versions** for an agreed time, and `min_android_version` rises only with notice. The pipeline's job `old-apps` then has to test `5.0.0` too: `scripts/test_live_sync.py --app-at` can only run the Flutter app so far ([stage-f-release.md §7](stage-f-release.md#7-the-pipeline)).
- **Releases go out in steps** (a staged Play rollout, stopped at the first problem).
- **Taking over a Flutter phone in place** only if real people are using the Flutter app by then. The full design is in git at commit `6d720e9`, in `04-persistence-and-upgrade.md` §5–§6 and ADRs 0001, 0007, 0008 and 0010.

---

## 6. Before the Flutter App's Code Can Go

**Answered and done on 28 Dec 2026** ([log](../../logs/work/2026-12/2026-12-28-retire-flutter-app.md)). Not replaced: the makers of the launcher icon and the Google Play pictures. The list below is as it stood before.

Written by Stage F, chat 2. `frontends/mobile/` isn't changed, built or released any more (K22), but it stays until each of these is answered (choice C4). *Kapp* is the Kotlin app, *Fapp* the Flutter app.

| Still in `frontends/mobile/`, or using it | What it needs |
|---|---|
| `tool/make_upload_key.ps1`, and the owner's `android/key.properties` | move the script; the owner moves the file |
| `tool/generate_sounds.py` | move it |
| `tool/icons_test.dart`, `tool/screenshots_test.dart` | a Kotlin way to make the launcher icons and the Google Play pictures |
| `frontends/android/tool/icons_from_flutter.py`, `frontends/android/tooling/flutter-answers/` | their results are committed; the scripts go with Fapp |
| Tests of Kapp that read a file of Fapp | search `frontends/mobile` in `frontends/android/`, and copy what is still needed |
| CI jobs `mobile` and `sync` | go; `android` and `android-sync` replace them |
| CI job `old-apps` | stays while `min_android_version` is `4.x`: it takes Fapp from git's history, not from the folder |
| The third copy of the scoring rules, root `AGENTS.md`, `docs/architecture/mobile-*.md` | rewritten for Kapp |
