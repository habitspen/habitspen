# Kotlin Android Rebuild, Step 2: Architecture, Coding Standards & ADRs 0002–0005 (docs only)

## 1. Branch, date and status

Branch `docs/kotlin-rebuild-plan` (step 1 is committed there as `bb35a38`, not yet merged into `main`), 20 Dec 2026. Step 2 of 12 written. The owner's questions Q1–Q4 from step 1 are still open; none of them blocks this step.

## 2. Owner decisions

None new. The step uses the locked decisions K1–K6 and the told choices C1–C5 from step 1. Two new agent choices are told in [02 §9](../../../plans/kotlin-android-rebuild/02-system-architecture.md#9-choices-told--open-questions) for the owner to object to: **C6** (after Android closes the app in the background, the Kotlin app reopens on the same page with the unsaved text, behind the lock screen when App Lock is on; Flutter restarts on Today) and **C7** (the monthly dependency update needs an agent to refresh the Kotlin app's lock files before CI passes).

## 3. What the app does now

Nothing changed in the apps. The plan now has:

- **The module structure:** 27 Gradle modules for `5.0.0` (7 pure Kotlin rule modules, 7 core modules, 2 test-only modules, 7 features, the app, the widgets, the benchmarks, plus a project lint-rules module) and 3 reserved for the watch. A table says which module may use which, and the build will refuse anything else.
- **How it runs:** one data core (`HabitStore`) that every screen, widget, alarm and, later, the watch writes through, one change at a time, as the Flutter app's repository does today.
- **The libraries and the build:** Kotlin 2.4, Compose without Material, JDK 21 building Java 17 bytecode, a version catalog, convention plugins, checksums and lock files for every dependency, and a list of banned libraries (Google Play services outside the watch, Material, DI frameworks, Retrofit/Ktor, mocking libraries…).
- **The coding constitution:** 10 gates, 27 forbidden patterns and 12 project lint checks, each mapped to the tool that enforces it.
- **Four decisions with their reasons:** Room 3 on a bundled SQLite that opens Flutter's `habits.db` in place (ADR 0002); OkHttp 5 with kotlinx.serialization (ADR 0003); hand-written wiring with no DI framework (ADR 0004); Navigation 3 with one state-and-events pattern for every screen (ADR 0005).

## 4. What was checked

- Read the step's inputs (`01-charter-and-parity.md`, ADR 0001) and the code and docs the decisions depend on: `local_db.dart` (schema, WAL, `synchronous = NORMAL`, the upsert-only-when-changed writes), `api_client.dart` (timeouts 20/60/4 s, the 64 KB rule, the HTTPS check, `401`/`426`/`429`), `routine.dart`, `scoring.dart`, `groups.dart`, the importers' and backup's imports, `AndroidManifest.xml`, the Flutter Android build files, `backend/app/config.py`, `.github/dependabot.yml`, the release workflow, `mobile-architecture.md`, `mobile-gotchas.md` and the distribution doc.
- **Finding that decided the database:** Flutter writes with `INSERT … ON CONFLICT … DO UPDATE … WHERE`, which needs SQLite 3.24; Android 8.0–10 ship SQLite 3.18–3.22. A bundled SQLite is therefore required.
- **Toolchain anchors from the repo:** the Flutter Android build already compiles with Kotlin 2.4.0, AGP 9.1.1 and Gradle 9.3.1, targeting Java 17.
- **Library status, checked on the web on 20 Dec 2026:** Room 3.0 stable since 1 Jul 2026 (Room 2.x in maintenance); `androidx.sqlite` 2.7.x stable; Navigation 3 1.2.1 stable (4 Nov 2026); Metro 1.x stable since Apr 2026; detekt 2.0 still a pre-release in the newest sources found (alpha.5, June 2026), recorded as exception X1 because detekt 1.23 can't analyse Kotlin 2.4. Sources: [Room 3 release notes](https://developer.android.com/jetpack/androidx/releases/room3), [Room 3.0 blog post](https://android-developers.googleblog.com/2026/03/room-30-modernizing-room.html), [androidx.sqlite release notes](https://developer.android.com/jetpack/androidx/releases/sqlite), [Navigation 3 release notes](https://developer.android.com/jetpack/androidx/releases/navigation3), [Metro changelog](https://zacsweers.github.io/metro/1.1.1/changelog/), [detekt 2.0 changelog](https://detekt.dev/changelog-2.0.0/).
- Every link and `#anchor` in the eight plan files resolves (a GitHub-style link checker: 0 problems); every gate, rule and exception ID cited anywhere is defined in 02b; line counts are within limits (02: 326/400, 02b: 241/350, ADRs 0002–0005: 37–49/150).

## 5. Owner actions

- Answer Q1–Q4 in [§9 of the charter](../../../plans/kotlin-android-rebuild/01-charter-and-parity.md#9-questions-for-the-owner) when ready (the widget and watch documents need Q2–Q4).
- Say if choice C6 or C7 in [02 §9](../../../plans/kotlin-android-rebuild/02-system-architecture.md#9-choices-told--open-questions) should change.

## 6. Scope

Docs only: three new plan files, four new ADRs, the step-1 charter and ADR 0001 pointed at the new module tree, and this log. No code, tracker or index changes.

## 7. Follow-up

- **Prove first when the Kotlin build is scaffolded** (the assumptions these documents rest on that could only be checked against documentation): (1) Room 3 adopts a real Flutter `v9` file as its own version 9 with only its check and `room_master_table`, and a fresh file matches it exactly; (2) Room 3's JVM target with the bundled SQLite runs in `jvmTest` on Windows and on CI's Linux; (3) Room on `AndroidSQLiteDriver` under Robolectric supports the upsert SQL; (4) AGP 9's built-in Kotlin accepts explicit API mode in Android modules; (5) project Lint checks run on the JVM modules through `com.android.lint`; (6) the Navigation 3 sheet scene and entry decorators named in ADR 0005 exist under those names in the version used. If any fails, the owning ADR is replaced before more is built on it.
- **When Kotlin code lands:** a `gradle` entry in `.github/dependabot.yml`; `scripts/scan_vulnerabilities.sh` scans the lock files; CI gets JDK 21; `AGENTS.md` gains the Kotlin commands (02 §7).
- Still open from step 1: `frontends/mobile/AGENTS.md` rule 5 (no server switcher) disagrees with the app; `AGENTS.md` says 105 scoring cases, `behaviour.md` 122. Once Q1–Q4 are answered, record K1–K6 and the answers in `docs/trackers/decisions-ui-and-product.md` and list the plan in `docs/plans/README.md` and `docs/README.md`.

## 8. Files changed

- `docs/plans/kotlin-android-rebuild/02-system-architecture.md` (new)
- `docs/plans/kotlin-android-rebuild/02b-coding-standards-and-slop-ban.md` (new)
- `docs/plans/kotlin-android-rebuild/adr/0002-sqlite-persistence-engine.md` (new)
- `docs/plans/kotlin-android-rebuild/adr/0003-networking-and-serialization.md` (new)
- `docs/plans/kotlin-android-rebuild/adr/0004-dependency-injection.md` (new)
- `docs/plans/kotlin-android-rebuild/adr/0005-navigation-and-state.md` (new)
- `docs/plans/kotlin-android-rebuild/01-charter-and-parity.md` (§2 day-1 obligations, §4 tree and §5 map now point to 02; §6 module column renamed)
- `docs/plans/kotlin-android-rebuild/adr/0001-directory-and-cutover.md` (link to the module tree)
- `docs/logs/work/2026-12/2026-12-20-kotlin-rebuild-step-2-architecture.md` (new, this log)
