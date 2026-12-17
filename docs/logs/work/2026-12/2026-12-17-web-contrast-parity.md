# Sync web contrast tokens with Android & fix CI colour contract check

## 1. Branch, date and status
17 December 2026, working tree on new branch `fix/web-contrast-parity` branched from `b606df7` (not committed). Web app and docs only.

## 2. Owner decisions (17 Dec 2026)
- Fix the CI/CD failure on a new branch while preserving phone and web parity for the 4-theme contrast improvements shipped in `f3b63e0`.

## 3. What the app does now
- **4-theme contrast parity on web (`frontends/browser/src/app/globals.css`):**
  - Updated Light, Dark, Black, Liquid Glass, and forced-light (`/site` and public info pages) tokens (`--mute`, `--line`, `--line2`, `--off`, `--rail-btn-off`, `--hp-placeholder`, `--tint`, `--hov`, `--srf`, `--hsrf`, Liquid Glass `--card`, and hairline/raised/bar borders) to match the stronger contrast shades introduced in Android's `hp_theme.dart`.
- **Dynamic cross-platform colour contract test (`frontends/browser/src/lib/hp-days.test.ts`):**
  - Replaced hardcoded old hex checks (`#676770`, `#787882`) with checks asserting that every theme's `--off`, `--mute`, and `--hp-placeholder` values from `globals.css` match `frontends/mobile/lib/ui/hp_theme.dart`.

## 4. What was checked
- `pnpm dlx prettier@3 --write frontends/browser/src/app/globals.css frontends/browser/src/lib/hp-days.test.ts`: formatted cleanly.
- `cd frontends/browser && pnpm lint`: passed with 0 errors.
- `cd frontends/browser && pnpm test`: **52 test files passed, 477 tests passed** (including all 29 WCAG AA and cross-platform colour contract checks in `src/lib/hp-days.test.ts`).
- `cd frontends/browser && pnpm build`: production build compiled and generated all 38 static pages with 0 TypeScript or build errors.

## 5. Owner actions
- Review and commit the working tree changes on `fix/web-contrast-parity`, then push/open a PR or merge into `main`.

## 6. Scope
Web app (`frontends/browser/`) and work log only. No changes to `backend/`, `frontends/mobile/`, scoring, or sync protocol.

## 7. Follow-up
- None required for this CI fix.

## 8. Files changed
- `frontends/browser/src/app/globals.css`
- `frontends/browser/src/lib/hp-days.test.ts`
- `docs/logs/work/2026-12/2026-12-17-web-contrast-parity.md` (new)
