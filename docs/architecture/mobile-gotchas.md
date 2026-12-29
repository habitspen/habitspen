# Android App: Traps, Test Phones & Release Builds

What has bitten before and still holds for **Kapp** (`frontends/android/`). More, each covered by a test: [Habits That Keep Screens Right](../../frontends/android/AGENTS.md#habits-that-keep-screens-right). Overview: [mobile-architecture.md](mobile-architecture.md).

The Flutter app's long list (widget tests, `dart format`, `pubspec.lock`, its speed rules) went with that app on 28 Dec 2026: `git show 9482218:docs/architecture/mobile-gotchas.md`.

---

## Reminders and Sounds

- **If a sound file changes, raise the channel prefix** `routine_v1_` to `routine_v2_` (`RingChannels.kt`): Android never changes the sound of a channel that exists.
- The four sounds in `core/reminders/src/main/res/raw/` are made by `frontends/android/tool/generate_sounds.py`. `keep.xml` beside them stops the release build from throwing them away. `ReminderManifestTest` holds their fingerprints.

## Speed

- Test on a real phone, never on an emulator (owner, 29 Dec 2026). Is none connected, ask for one. An emulator can't show stutter anyway: it runs on the PC's fast processor.
- Measure the shrunk build on a phone, never the debug build: `frontends/android/tool/measure_speed.py`.

## Weak-Phone Simulation (17 Dec 2026)

This makes the A15 behave like one of the weakest phones, without root:

```powershell
cd frontends\android
powershell -ExecutionPolicy Bypass -File tool\weak_phone.ps1 -Mode on -PixelScale 1.33   # -Load 4 -Hz 60 are the defaults
powershell -ExecutionPolicy Bypass -File tool\weak_phone.ps1 -Mode status
powershell -ExecutionPolicy Bypass -File tool\weak_phone.ps1 -Mode off                    # always: puts every setting back
```

- **What it does:** Samsung's Power saving with *Limit CPU speed* (fast cores 2.2 → 1.4 GHz, after about 10 s; the battery is reported unplugged so that it applies on USB), `-Load` busy loops on the two fast cores, 60 Hz, and optionally more pixels with the same layout. It saves the old values in `build\weak_phone_state.json` for `-Mode off`.
- **It varies between runs.** The plain A15 is about 3–4 times faster. Compare only runs made back to back.
- `-PixelScale 1.33` is harsher than a real cheap phone. Treat it as a stress test.

## Release Builds

- Try them unsigned, or with the throwaway key of the phone script. **Never ask for the owner's upload key or password.** Everything about them: [play-store-release.md](../product/play-store-release.md).
- Keep `cleartextTrafficPermitted="false"` in `app/src/main/res/xml/network_security_config.xml`. Only the debug build may talk to a server on this PC over `http://`.

## Test Phones

The Galaxy A15 and A01, what agents may do with them, and the test accounts: [testing.md](testing.md#connected-test-phones-galaxy-a15--a01).
