# Real phones instead of the emulator

## Branch, date and status

`docs/real-phones-only` (from `main`) · 29 Dec 2026 · laptopB · **Done. Not committed.** Only documents. (Corrected later that day: a push deploys all the same, because the deploy before it had failed; see [the log](2026-12-29-nginx-refused-the-switch.md).)

## Owner decisions

`V5` in the [tracker](../../../trackers/decisions-ui-and-product.md): agents test on a real phone and ask for one if none is connected. The A15 has the newest Android (17). The emulator goes.

## What the app does now

Nothing in the server, the website or the app changed. New for agents:

- **Stages 3 and 5 of the [full check](../../../plans/full-check/README.md)** use a real phone. Stage 3 says which phone is for what, how to install and connect the app over the cable, and how to put the phone back.
- **A guard against the live site:** the app asks `web.habitspen.com` as soon as its log-in page opens. So the phone's name lookup is switched off first (Android's *Private DNS*, set to a name that doesn't exist), and a line shows that it worked before the app is opened. While it is off, the phone has no internet.
- **On laptopB** Flutter, the Android emulator, old build files and caches were deleted, each with the owner's approval.

## What was checked

On the emulator (Android 17), just before it was deleted:

| What | Result |
|---|---|
| Name lookup before, with the guard, and after putting the settings back | works; *unknown host*; works |
| This PC through `adb reverse` while lookup is off | answers |
| Does Android still count the network as working? | no. The app's code never asks for that, so it should sync all the same |

Before it was clear, two of these tries sent single pings to the live site's address: nothing else, no account and no request to the server.

**Not run:** the new steps on a real phone (none was connected); the app itself with the guard on.

**Not proven:** the guard on the A15 and the A01. The plan's own line shows it before the app is opened; if it fails, the agent doesn't go on.

## Owner actions

For Stages 3 and 5 plug in a phone with USB debugging allowed, best the A15.

## Scope

Documents, and programs on laptopB.

## Follow-up

- The second copy, `habitspen-check`, stays at its older version. Its private start notes point to the new text.
- LaptopA may still have Flutter and an emulator.

## Files changed

`AGENTS.md`, `docs/plans/full-check/` (`README.md`, `stage-3-android.md`, `stage-5-everything.md`), `docs/architecture/mobile-gotchas.md`, `docs/architecture/testing.md` (count of the nginx checks), the tracker, this log
