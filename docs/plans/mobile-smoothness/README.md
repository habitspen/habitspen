# Wave: Mobile smoothness, icons & simpler editors (Dec 2026)

Finishes the work started on 16 Dec 2026 on branch `perf/mobile-smoothness-and-create-screens`. What is already written, and what was and wasn't verified, is in the progress log [2026-12-16-mobile-smoothness-icons-create-forms.md](../../logs/work/2026-12/2026-12-16-mobile-smoothness-icons-create-forms.md). Each prompt starts in a fresh context: paste the prompt's text block into a new agent session.

## Order: one at a time

The owner's PC has 16 GB of RAM, so **never run two of these prompts at the same time.** Each prompt also keeps its own tests light (see the shared rules below).

| # | Prompt | What it does | Recommended model & depth | Also fine |
|---|---|---|---|---|
| 1 | [prompt-1-android-verify-and-finish.md](prompt-1-android-verify-and-finish.md) | Reviews and verifies the Android code; fixes and updates tests; screenshots the editors, splash and spacing; spacing pass on the other tabs | **Opus 5.5 · high** | Sonnet 5.5 · xhigh |
| 2 | [prompt-2-web-backend-verify-and-parity.md](prompt-2-web-backend-verify-and-parity.md) | Verifies the backend and web (full suites, build, E2E); simplifies the web editors to match Android | **Sonnet 5.5 · high** | Opus 5.5 · medium |
| 3 | [prompt-3-phone-measure-release-and-report.md](prompt-3-phone-measure-release-and-report.md) | Measures frames on the A15 against the baseline and fixes what's still slow; final review of the whole branch; release build on the phone; work log, release notes, commit message | **Opus 5.5 · high** | Opus 5.5 · xhigh (if prompt 1 or 2 left problems) |

Use `low` for none of them: each needs to read code it didn't write and judge it. `max` is not needed.

## Shared rules (every prompt repeats them)

- Stay on branch `perf/mobile-smoothness-and-create-screens`. Never commit, stash, push or deploy. Read the root `AGENTS.md` first.
- **Keep RAM light:**
  - Run `flutter test -j 1` on at most 3–4 test files per command.
  - Never run two heavy jobs at once: Flutter tests, `flutter drive`, vitest, `pnpm build`, pytest, Docker runners.
  - vitest: `--maxWorkers=2`. pytest: `-n 2`.
  - Check free memory before a heavy step (`Get-CimInstance Win32_OperatingSystem`). If a single `flutter_tester` passes about 2 GB, stop it and find out why.
  - Stop only the processes you started.
- Update the progress log (same file) as you go, and keep every markdown file under 400 lines.
- Report to the owner in plain words: they don't read code.
