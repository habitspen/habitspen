# Prompt 4: Web Parity & Full Automated Verification (Web + Android)

**Run after Prompt 3 has finished.** Recommended: **Gemini 4 Neon · medium/high** (or Sonnet · high). Don't run another prompt of this wave at the same time.

```text
You are executing Step 4 of 5 in the Habits Pen Android Smoothness & UX Polish wave on branch `perf/smoothness-v4-wave` (already checked out, uncommitted working tree from Steps 1–3).

Read first, in this order:
1. AGENTS.md (root), frontends/browser/AGENTS.md, and frontends/mobile/AGENTS.md — non-negotiable rules (never commit/amend/merge/rebase/stash/push/deploy; pnpm only, never npm/npx; prettier on changed JS/TS/CSS; scoring invariant; plain-language report).
2. docs/plans/android-smoothness-v4/README.md — this wave and its shared rules.
3. docs/logs/work/2026-12/2026-12-17-android-smoothness-v4-wave.md — what Steps 1–3 completed.
4. docs/architecture/web-architecture.md and docs/architecture/web-verification-and-gotchas.md.

HARD RULE — the owner's PC has 16 GB RAM:
- Run ONE heavy job at a time (never run Flutter tests, Vitest, `pnpm build`, and E2E in parallel).
- Flutter tests: `flutter test -j 1` with at most 3–4 test files per command.
- Web unit tests: `pnpm exec vitest run --maxWorkers=2`.
- Check free RAM before each heavy step: `Get-CimInstance Win32_OperatingSystem | Select FreePhysicalMemory`.
- Stop only processes you started; clean Docker containers with `docker rm -fv`.

Your job:
A. Bring the Web app (`frontends/browser/`) into parity with Android's product changes (keeping all 4 themes Light/Dark/Black/Liquid Glass, ≥ 14 px text, WCAG AA contrast, and never changing `frontends/browser/src/lib/habits.ts` scoring rules):
   1. **Percent progress streak flame (`frontends/browser/src/lib/streak.ts`):** update `liveHabitStreak` so `kind === "percent"` returns `{ count: base + 1, lit: true }` whenever `logged && value > 0` (matching Android `today_view.dart` and `habits.ts`'s `isSuccess`). Update `streak.test.ts`.
   2. **Today Incomplete & Completed sections:** split Today's habit grid into **Incomplete** and **Completed** (`value >= 100`) sections with clean count headers (outside Edit layout and Future preview), matching Android `today_habit_grid.dart`.
   3. **Routine carousel current default & completed routine shade:** ensure Today's routine carousel defaults to `currentIndex` (not index 0), keeps the active routine card selected while scrolling/ticking, and gives completed routine cards (and timeline Done pills) the same subtle darker shade across all 4 themes.
   4. **Hold-to-edit-layout & opaque resize badge:** allow long-press on Today habit tiles (touch/pointer hold, safe with sliders and clicks) to open Edit layout, and ensure the resize badge is crisp and high-opacity in Liquid Glass.
   5. **Journal single right-side jump button (> 20 entries):** if the web Journal has scroll-to-top/bottom controls, align them to a single right-side vertical button shown only when `> 20` entries exist, flipping cleanly at top/bottom with smooth scrolling.
   6. Run `pnpm dlx prettier@3 --write <changed-files>` on every changed JS/TS/CSS file.

B. Run full Web verification (one step at a time; Docker Desktop must be running for E2E — ask the owner if it is stopped):
   - `cd frontends\browser; pnpm lint`
   - `cd frontends\browser; pnpm exec vitest run --maxWorkers=2`
   - `cd frontends\browser; pnpm build`
   - `backend\.venv\Scripts\python scripts\test_web_e2e.py --built` (alone)
   Fix any lint, unit, build, or E2E failures cleanly and record exact counts.

C. Run full Android automated suite & screenshot visual audit (one batch at a time):
   - `cd frontends\mobile; flutter analyze` (zero issues).
   - Run EVERY test file in `frontends/mobile/test/` in RAM-safe batches of 3–4 files using `flutter test -j 1` (15 live sync tests skipped, 0 failed; confirm `scoring_cases_test.dart` passes 100%).
   - Run `cd frontends\mobile; flutter test tool/screenshots_test.dart` (alone).
   - Visually inspect the generated PNGs in `frontends/mobile/build/screenshots/` across all 4 themes (`Light`, `Dark`, `Black`, `Liquid Glass`), including `360x640` and `2.0x` text scale:
     - Welcome screen (zero scroll, no "Free, no ads, open source." banner)
     - Login screen (lower-right server icon, clean layout) & Welcome Back burst
     - Today screen (Incomplete & Completed sections, completed routine shade, percent > 0% lit flame, Edit layout opaque resize badge)
     - Journal screen (single right-side jump button above Pen FAB)
     - Habit Detail screen & Edit Habit / Edit Routine sheets
   - Fix any visual clipping, low contrast, cramped spacing, or misalignment you spot, and re-run the affected screenshots/tests.

D. Update docs & wave progress log:
   - Update `docs/logs/work/2026-12/2026-12-17-android-smoothness-v4-wave.md` (§3, §4, §8) with exact Android & Web test counts and screenshot checks.
   - Update `docs/product/behaviour.md`, `docs/architecture/web-architecture.md`, and `AGENTS.md` test counts if any changed. Keep every markdown file under 400 lines.

Finish with a short plain-language summary of what shipped on Web, Android visual inspection results, exact test counts, list of changed files, and one Suggested commit message (suggest only, never commit; do not give Android release notes yet — Prompt 5 does on-phone profiling and release hand-off).
```
