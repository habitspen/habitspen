# The Flutter app goes: Kapp is the only Android app

## Branch, date and status

`chore/retire-flutter-app` (from `main` at `9482218`) · 28 Dec 2026 · laptopA · **Done. Not committed.** Part 1 of a plan with two parts. Part 2, smooth scrolling (`5.0.1`, `K26`), starts on its own branch once this one is merged.

**The next push deploys the server, and from then on it refuses every `4.x` app.** No database change, and no script that has to be installed on the server.

## Owner decisions

`K24` (Fapp goes, source in git's history only, Flutter off the PC), `K25` (the server refuses `4.x` with the next push), `K26` (fast only while scrolling, for `5.0.1`). `K22`, `O1`, `O3` and `K20` are marked as changed.

## What the app does now

- **Someone on `4.x` with an account** sees *Update required. Install the latest version of Habits Pen to keep syncing.* on Today, and *Update required* beside *Data & sync* in Settings. Their app already has this card, so no new version of it is needed. It goes on working on the phone, but no longer syncs.
- **Someone on `4.x` without an account** sees nothing: that app never contacts the server. Only Google Play's update and the owner's message reach them.
- **Kapp and the website** look and work as before.
- **The pipeline** has three jobs less (*Android app checks*, *Phone sync*, *Older phone app*) and no longer downloads Flutter's 1.5 GB. Kapp's three jobs still stop a deploy.
- **The checks that compared with Fapp's source go on**, against its values saved in `frontends/android/core/testing/src/main/resources/flutter-answers/` (`look.json`, `icons.json`). The website's colour and icon tests read Kapp's files now.

**Getting the old source back**, for reading: `git show 9482218:frontends/mobile/<file>`, or the whole folder: `git worktree add ..\fapp 9482218`.

## What was checked

| What | Result |
|---|---|
| **The banner on the Galaxy A15:** a throwaway test copy of `4.1.2` beside the real app, signed in to a test server on this PC | minimum `4.0.0`: it syncs, no banner. Minimum `5.0.0`: the card on Today and *Update required* in Settings. Test copy removed again; the owner's Play copy was not touched |
| Server: all tests, migrations | 643 of 643; no migration needed |
| Website: lint, unit tests, and the browser checks on the finished build | clean; 634 of 634; 242 of 242 |
| Kapp: `gradlew check`, and again after the old folder and Flutter were deleted | passes both times; `config/test-counts.properties` unchanged |
| Kapp: unsigned release build and `check_release.py` | nothing in it that doesn't belong there; within the size budget |
| Kapp's sync against a real server (`test_live_sync.py`) | 17 of 17 |
| Rehearsal of the whole deploy from the live version (`test_production_stack.py`) | 109 of 109 |
| `test_downloads.py` (as on GitHub), `test_deploy_gate.py`, the Android tools' tests, `test_phone_backup.ps1`, `lint_pipeline.sh` | 7 of 7; 6 of 6; 55 of 55; passed; clean |
| The moved `generate_sounds.py` | makes the four sounds again, identical byte for byte |

**This PC, cleaned after the checks above:** `frontends\mobile\` (3.4 GB of leftovers and a copy of `key.properties`, identical to Kapp's), `develop\flutter` (3.2 GB) with its PATH entry, `AppData\Local\Pub` (2.8 GB), `.dartServer` (1.6 GB), `.dart-tool`, `.flutter`, `.flutter_tool_state`, and `tooling\flutter-answers\` (0.1 GB). Free on C: 63.9 GB before, 76.3 GB after. Not touched: the upload key in `%USERPROFILE%\keys`, the Signup Lab source (it needs Flutter to run again), the old `dev\habit-tracker`, Gradle, the Android NDK.

**Not run:** `test_flood.py`, `test_load.py` and `test_attacks.py`; only the version number that some of them send changed. `make_upload_key.ps1` in its new place was only checked for mistakes in its text, because running it makes a key.

**Not proven:** the changed `ci.yml` on GitHub itself. The Galaxy A01 (laptopB) was not used.

## Owner actions

1. **Before the push,** make sure that `5.0.0` is available on Google Play to every tester. From the push on, `4.x` stops syncing at once.
2. Run the report's block, then push. The push deploys the server.
3. **On laptopB**, after pulling: its copy of `key.properties` in `frontends\mobile\android\` goes too, so make sure first that `frontends\android\key.properties` is there. Then, in PowerShell from the repository's root (each line deletes for good; skip what doesn't exist):
   ```powershell
   Remove-Item -Recurse -Force frontends\mobile, frontends\android\tooling\flutter-answers
   Remove-Item -Recurse -Force "$env:LOCALAPPDATA\Pub", "$env:LOCALAPPDATA\.dartServer", "$env:APPDATA\.dart-tool", "$env:APPDATA\.flutter", "$env:APPDATA\.flutter_tool_state"
   ```
   Flutter itself: delete the folder that `where.exe flutter` names (without `\bin\flutter`), and take its `bin` folder out of the PATH.

## Scope

The project, the pipeline and laptopA. No change to what Kapp does, no release, nothing on the live server. ADRs and `GLOSSARY.md` are untouched, and so are old logs and plans, which still name Fapp's files.

## Follow-up

- **Part 2:** scrolling at the phone's full speed (`K26`), and a check that released Kapp `5.0.0` still syncs with every new server, in place of the *Older phone app* job. Until then no job runs an older app against the new server.
- **No maker for the launcher icon and the Google Play pictures any more.** The finished pictures stay. A new one has to be taken on a phone, or its maker written for Kapp.
- `frontends/android/tool/install_phone_build.ps1` still has `-ReplaceFapp` and `-PutFappBack`, and `measure_speed.py` can still compare with Fapp. Harmless; they can go with part 2.
- The headings of old plans and logs link to files that are only in git's history now.

## Files changed

- **Removed:** `frontends/mobile/` (all), `frontends/android/tooling/flutter-answers/`, `frontends/android/tool/icons_from_flutter.py`, `scripts/install_flutter.sh`
- **Moved** to `frontends/android/tool/`: `make_upload_key.ps1`, `generate_sounds.py`, `weak_phone.ps1`
- **Server:** `backend/app/config.py` (minimum version), comments in `schemas.py` and `scoring.py`, `tests/`
- **Kapp, tests and comments only:** `FlutterLookTest`, `IconShapesTest`, `ReminderManifestTest`, `SharedFiles.kt`, `HabitspenQualityPlugin.kt`, `flutter-answers/look.json` and `icons.json`, file headers of the icons
- **Website, tests and comments only:** `src/lib/testing/css.ts`, `accent.test.ts`, `hp-days.test.ts`, `icons.test.tsx`, `routine.ts`, `settings.ts`, `stats-view.ts`, `globals.css`
- **Pipeline and scripts:** `.github/workflows/ci.yml`, `dependabot.yml`, `PULL_REQUEST_TEMPLATE.md`, `.gitignore`, `scripts/` (`test_live_sync.py`, `test_downloads.py`, `test_deploy_gate.py`, `export_public_repo.py`, and the app version in the server runners)
- **`shared/`:** the explaining line of `scoring-cases.json` (generated), `routine-cases.json`, `habit-icons.json`; no case changed
- **Documents:** `AGENTS.md` (root, backend, Android), `README.md`, `CONTRIBUTING.md`, `docs/README.md`, `docs/architecture/`, `docs/product/`, the decisions tracker, `after-the-first-version.md` §6, this log
