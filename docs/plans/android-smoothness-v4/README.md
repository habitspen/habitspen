# Wave: Android 60 fps Smoothness, UX Polish & Full Verification (Dec 2026)

Finishes and verifies every smoothness, navigation, onboarding, Today, Journal, editor, and low-end/high-end device requirement on top of `main` (`4.0.14+33`). The audit of `4.0.14+33` and each step's progress live in [2026-12-17-android-smoothness-v4-wave.md](../../logs/work/2026-12/2026-12-17-android-smoothness-v4-wave.md). Each prompt starts in a fresh context: paste the prompt's `text` block into a new agent session.

## Order: one at a time

The owner's PC has 16 GB of RAM, so **never run two of these prompts at the same time.** Each prompt keeps its own checks light (see the shared rules below).

| # | Prompt | What it does | Recommended model & depth | Also fine |
|---|---|---|---|---|
| 1 | [prompt-1-60fps-engine-transitions-calendars.md](prompt-1-60fps-engine-transitions-calendars.md) | Steady 60 fps audit: remove remaining live blurs (`login_screen.dart`, Today `+` menu), full-screen `Opacity` `saveLayer`s (`launch_intro.dart`, calendars), fix page-transition mismatch (`hp_theme.dart`), pre-warm/memoize week & month calendars | **Gemini 4 Neon · high** | Opus · high |
| 2 | [prompt-2-welcome-swipe-auth-journal.md](prompt-2-welcome-swipe-auth-journal.md) | Non-scrolling Welcome + smooth guest entry, continuous multi-page & finger-switching tab swipes across all 5 tabs, smooth sync counters, lower-right self-hosted server icon + auth acceptance burst, jitter-free single right-side Journal jump (> 20 entries) | **Gemini 4 Neon · high** | Opus · high |
| 3 | [prompt-3-today-routines-flame-editors.md](prompt-3-today-routines-flame-editors.md) | Smooth Habit Detail/Stats open & close (remove `IntrinsicHeight`, defer below-fold sections), smooth Habit/Routine editor popups (drop heavy 40 dp shadow & Frame-1 spikes), hold tile → Edit layout, opaque resize badge, live `> 0%` percent flame, Today Incomplete/Completed split, routine carousel current-tab default & scroll retention, completed routine shading | **Gemini 4 Neon · high** | Opus · high |
| 4 | [prompt-4-web-parity-and-verification.md](prompt-4-web-parity-and-verification.md) | Web parity (`frontends/browser/`): `> 0%` percent flame (`streak.ts`), Today Incomplete/Completed sections, completed routine shading, routine carousel current default, single right-side Journal jump (> 20 entries); full Web & Android tests + 4-theme screenshots | **Gemini 4 Neon · medium/high** | Sonnet · high |
| 5 | [prompt-5-a15-profiling-video-release.md](prompt-5-a15-profiling-video-release.md) | Real Galaxy A15 (`RF8WC04AAZY`) normal 60 Hz + weak-phone simulation (`weak_phone.ps1`) + OpenGL ES profiling, `adb screenrecord` video audit of every flow, fix any remaining frame drops, release build install, version `4.0.15+34`, docs/log, `.aab`/`.apk` commands & Play Store release notes | **Gemini 4 Neon · xhigh** | Opus · high |

## Shared rules (every prompt repeats them)

- **Branch & Git:** Prompt 1 creates branch `perf/smoothness-v4-wave` from `main`; Prompts 2–5 stay on it. **Never commit, amend, merge, rebase, stash, push, or deploy.** Leave changes in the working tree.
- **Read first:** Always read root `AGENTS.md` and the matching app `AGENTS.md` (`frontends/mobile/AGENTS.md` and/or `frontends/browser/AGENTS.md`) plus the wave log before touching files.
- **Scoring & sync invariants:** Never alter `scoring.dart`, `scoring.py`, or `habits.ts` scoring rules (all 105 `shared/scoring-cases.json` cases stay identical). Keep sync backward-compatible with Android `>= 4.0.0` and Web `>= 2.0.0`.
- **Keep RAM light (16 GB PC):**
  - Run `flutter test -j 1` with at most **3–4 test files** per command (never the full suite in one command, never parallel workers).
  - Never run two heavy jobs at once (`flutter test`, `flutter drive`, `flutter build`, `vitest`, `pnpm build`, `pytest`, Docker runners).
  - Use `vitest run --maxWorkers=2` and `pytest -n 2`.
  - Check free RAM before each heavy step (`Get-CimInstance Win32_OperatingSystem | Select FreePhysicalMemory`). Stop any `flutter_tester` growing past ~2 GB and investigate.
  - Stop only processes you started; clean up Docker test containers with `docker rm -fv`.
- **Formatting:** Run `dart format <only-changed-files>` (never format the whole `lib/` folder, and **never** format `lib/data/api_client.dart` or `lib/ui/welcome_back_screen.dart`). Run `pnpm dlx prettier@3 --write <changed-files>` on web files.
- **Docs & communication:** Update the wave progress log (`docs/logs/work/2026-12/2026-12-17-android-smoothness-v4-wave.md`) as you go. Keep every markdown file under **400 lines**. Report to the owner in **plain language** (they don't read code) and suggest a Conventional Commit message (suggest only).
