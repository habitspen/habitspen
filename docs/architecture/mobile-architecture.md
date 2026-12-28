# Android App: How It Keeps, Sends and Rings

The Android app is **Kapp** (`frontends/android/`, Kotlin, from `5.0.0`). Its modules, commands and habits of work are in [frontends/android/AGENTS.md](../../frontends/android/AGENTS.md); its full design is in [02-system-architecture.md](../plans/kotlin-android-rebuild/02-system-architecture.md). This page is the short overview. Traps and test phones: [mobile-gotchas.md](mobile-gotchas.md).

The Flutter app before it (**Fapp**, `4.x`) was removed on 28 Dec 2026. Its long version of this page, and all of its source, are in commit `9482218`: `git show 9482218:docs/architecture/mobile-architecture.md`.

---

## Data

- **Everything is on the phone first.** Each change goes into SQLite (`:core:database`, WAL mode, `synchronous = NORMAL`) through one store, `HabitStore` (`:core:data`), which keeps one copy in memory for the screens. The server hears of it afterwards.
- **Three ways to use the app:** signed out, **guest** (never contacts the server) and signed in.
- **Limits** are the same for guests and accounts and match `backend/app/config.py`: `Limits.kt` in `:core:domain`.
- **Scoring** is `Scoring.kt` in `:core:domain`, checked against `shared/scoring-cases.json`; routine times against `shared/routine-cases.json`.
- **Backup files, CSV exports and imports** are read and written by `:core:importer`.

## Sync

- One `SyncEngine` (`:core:data`) uploads changed rows in pieces of at most 500 rows or 512 KB (`UploadChunk.kt`), then downloads what is new.
- The device has a lasting random ID, kept with the sign-in in storage locked by the phone's own key (`KeystoreSessionStore`).
- Release builds allow `https://` only. The debug build also accepts `http://` for a server on this PC.
- **`426`** means that this version is too old: the app shows *Update required* on Today and in Settings, stops syncing and goes on working on the phone. What the server does: [backend-data-and-sync.md](backend-data-and-sync.md).

## Reminders

- `:core:reminders` follows the store and sets only the alarms that differ, at most 450 (`ReminderPlan.kt`).
- Habit reminders use the channel `habit_reminders`. Routines use `routine_v1_<sound>_<vibration>`, because Android fixes a channel's sound and vibration once it exists.
- Alarms are set again after a restart and after a change of the clock or time zone.

## Look

Four themes, four accents, fonts and icons are in `:core:designsystem`. The website's tests (`accent.test.ts`, `hp-days.test.ts`, `icons.test.tsx`) read this app's colours and icons, so the two can't drift apart.
