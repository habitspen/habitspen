# Web App Verification & Known Pitfalls

How to verify web changes thoroughly (unit, component, E2E, design audit, motion recording) and the full catalog of mistakes already encountered once.

For web architecture and component layout, see [web-architecture.md](web-architecture.md).

---

## Verification Workflow

1. **Static checks, unit/component tests & production build (`frontends/browser/`):**
   ```powershell
   pnpm lint && pnpm test && pnpm build
   ```
   - `pnpm build` also validates Next.js 16 Cache Components prerendering.
   - `pnpm test` runs **649 tests across 56 files** (Vitest: plain Node for `src/lib/*.test.ts` + `happy-dom` for `*.test.tsx`, fixed timezone `Europe/London` in `vitest.config.mts` to catch DST bugs):
     - Shared contracts: `scoring-cases.test.ts` (`shared/scoring-cases.json`), `routine.test.ts` (`shared/routine-cases.json`), `icons.test.tsx` (compares SVG paths directly against the Android app's icons), `hp-days.test.ts` (compares WCAG AA contrast & tokens directly against the Android app's palettes).
     - Domain & screen tests: `dates`, `habits`, `today-view`, `today-screen`, `habits-editor`, `habits-screen`, `habit-detail-screen`, `sound`, `stats-view`, `stats-screen`, `settings`, `settings-view`, `settings-screen`, `appearance`, `startup-boot`, `contrast`, `roving`, `a11y-css`, `*-a11y`, `landing`, `export`, `auth-redirect`, `sign-in-check`, `api`, `nav`, `activity`, `auth-flow`, `otp`, `streak`.
     - Shared test helpers: `src/lib/testing/fake-browser.ts` and `src/lib/testing/habits-server.tsx` (`setWidth()` for breakpoints).
     - Put pure logic in `src/lib/` and unit-test it there.

2. **Full browser E2E (`scripts/test_web_e2e.py` → `e2e/web.mjs`, 246 checks):**
   ```powershell
   backend\.venv\Scripts\python scripts\test_web_e2e.py --built
   ```
   - Runs a throwaway backend + built web app (`next build` + `next start`) on free ports and drives Edge through every screen, saving screenshots in `frontends/browser/e2e/shots/`. Exits `0` only with 0 failures and 0 unexpected browser console errors.
   - Always prefer `--built` before finishing: it works while `pnpm dev` is open AND catches prefetch/hydration bugs the dev server hides. (Note: leaves `.next` pointed at the temporary backend port.)
   - Key sections:
     - `16`–`16d`, `17c`: Settings desktop & phone (tabs, devices, export downloads, About, Celebrations, pre-paint Reduce motion with JS blocked, dark-look absence, name form, rail).
     - `17b`: Prayer-routine account (`e2e/routine.mjs`, fixed Pakistan clock at 07:30 / 19:30, `routine-*.png`).
     - `19`–`19b`: No startup splash/black cover, safety-net script with JS blocked, Habits Pen auth motion.
     - `20`: Full account lifecycle reading `.eml` files from `E2E_MAIL_DIR` (`accounts-*.png`, `accounts-00-privacy.png`, `accounts-FAILED.png`).
     - `21`: Recent activity, new-device email, `"This wasn't me"` with a second browser, frame-by-frame invisible sign-in check (`activity-*.png`).
     - `22`: Design sample account across 390 / 1440 / 2560 px, 320 px no-overflow, 7-column phone calendars, 14 px scan on every screen/page, 100% celebration with motion on, and Reduce motion / Celebrations off.
     - `26`: Imports (`e2e/imports.mjs`): in the background, and there and back with our own files (`shared/import-cases/own-csv.json`).

3. **Full visual design audit (`e2e/design.mjs`, 69 screens):**
   ```powershell
   backend\.venv\Scripts\python scripts\test_web_e2e.py --built --serve
   # In a second terminal (using printed env vars):
   node frontends/browser/e2e/design.mjs [shots|celebrate|settings|info]
   ```
   Compares `e2e/shots/design-{p,d,u}-*.png` against `habits-pen-claude-artifacts/habits-pen-web-handoff/screenshots/` (and `habits-pen-ui-check/SKILL.md`). Always stop `--serve` with `Ctrl+C` (otherwise its temp DB lingers for 6 hours).

4. **Checking motion:** Playwright screenshots are too slow to judge animation feel and full-page shots on tall pages restart CSS animations. Pause `document.getAnimations()` and scrub `currentTime` for exact frames, or record via CDP `Page.startScreencast` (with `Emulation.setCPUThrottlingRate(4)` and `Pixel 7` emulation for phones).

---

## Mistakes Already Made Once (Do Not Repeat)

### React, TanStack Query & Next.js 16 Cache Components

1. **Per-call `mutate` callbacks dropped:** TanStack Query drops per-call `mutate(vars, { onSettled })` if another `mutate` starts on the same hook first. Use `mutateAsync(...).finally(...)` when cleanup must always run (e.g. releasing slider control).
2. **Hook `onSuccess` promise ordering:** A hook-level `onSuccess` returning a promise is awaited *before* per-call `onSuccess`. Put navigation that must happen first (like leaving a deleted habit's page) into the hook (`useDeleteHabit(onDeleted)`).
3. **Optimistic rollback granularity:** Roll back only the single failed habit (`restoreEntry`), never a whole-day snapshot, or concurrent edits to other habits are overwritten.
4. **Query-seeded form & switch state:** `useState(query.data?.x ?? "")` stays empty when data arrives later, and saving blanks the server value. Render the form/switch only once `query.data` is loaded (`Profile` and `SignInEmails` in Settings).
5. **Pre-hydration form submission:** A prerendered HTML form submitted before React hydrates reloads the page. Keep submit buttons disabled until `useHydrated()` (login page).
6. **React Compiler `react-hooks/refs` rule:** Rejects hooks that return a ref object for callers to spread, read refs inside a `useState` initializer, or read properties off an object whose callback was passed to `ref={obj.bind}`. Keep elements in a closure inside `useState` and return spreadable `inputProps` (`use-code-entry.ts`).
7. **Inline `<script>` in client components (P21):** React 19 warns `"Encountered a script tag while rendering React component"` on client-side navigations (visible in dev mode only, causing non-`--built` E2E to exit 1). Render inline scripts only while `!useHydrated()`.
8. **Stale `.next/dev/types/validator.ts`:** After moving routes into route groups or deleting pages, `pnpm build` may fail on stale dev types. Delete `.next/dev/types` (or `.next`) and rebuild.
9. **Hidden cached routes in DOM:** After client-side navigation under Cache Components, the previous route remains in the document hidden. A bare `locator("main")` hits Playwright strict mode; scope to the visible page (`locator("main").filter({ has: getByRole("heading", { name, level: 1 }) })`). When revisiting a cached route, wait on the URL.
10. **Never `router.prefetch("/")` when signed out:** Next.js caches the redirect to `/login`, sending users back to `/login` after logging in (hidden in dev mode; caught only by `--built`).
11. **Persistent Settings layout & observers:** Keep `SettingsShell` inside `settings/layout.tsx` (`<Suspense>`), and attach `ResizeObserver` / `document.fonts.ready` in a mount-only effect (not tab-dependent) so CSS pill transitions never cancel (`anims: 0`).

### CSS, Layout, Dates & Browsers

12. **Single React tree across breakpoints:** Rendering different JSX trees per breakpoint unmounts open dialogs when Playwright resizes the window for full-page screenshots. Keep one tree and switch via CSS (`data-view`).
13. **Grid wrappers for ARIA roles (Bug-Fix 10b):** Adding a `<div role="row">` inside a CSS Grid collapses all cells into column 1 unless given `display: contents` (`.hp-cal__row`, guarded by `a11y-css.test.ts` and E2E 7-column checks).
14. **Don't paint background strips over scrolling content:** Sticky opaque strips over scroll containers show boxes whenever card surfaces change; keep weekday labels outside the scroller.
15. **Edge native password reveal:** Always hide `::-ms-reveal` and `::-ms-clear` on custom password fields so Edge doesn't draw a duplicate eye button.
16. **Avoid `overflow-x: hidden` when clipping glows:** Prefer `overflow-x: clip` (doesn't create an accidental scroll container).
17. **Date parsing trap:** `new Date(y, m, d)` silently overflows invalid dates (`Feb 31` → `Mar 3`). Validate day strings by round-tripping (`isDayString`).
18. **Autofocus stealing keystrokes:** Before programmatically focusing the email box on `/login`, verify focus isn't already inside another input — otherwise fast typists, password managers, and Playwright type passwords into the email box.
19. **Reference folders inside `frontends/browser/` (P28):** `tsconfig.json` (`**/*.tsx`) and ESLint scan subdirectories by default; exclude reference folders in `tsconfig.json`, `eslint.config.mjs`, and `.dockerignore`.

### Playwright & E2E Specifics

20. **Live-region toast visibility (Bug-Fix 10b):** `role="status"` / `role="alert"` containers stay mounted with 0 size, so Playwright treats them as hidden. Wait on the toast card inside: `getByRole("status").locator(".hp-toast").filter({ hasText })`.
21. **Wait for habits before clicking tiles:** Today's `"Today."` heading renders before habit tiles finish loading; wait for a tile control first.
22. **Duplicate hidden DOM copies & substring labels:** Single-tree responsive screens can render hidden copies of emails/buttons; scope lookups (e.g., `getByRole("region", { name: "Account" })`, `list "Signed-in devices"`). Use `exact: true` on `getByLabel` / `getByRole` when labels overlap (e.g. `"Password"` vs `"Show password"`, `"Habits"` vs `"Habits Pen home"`).
23. **Emailed links & blocking scripts:** Navigate via `about:blank` before opening a new `#token` on the same route (changing only `#` doesn't reload). Block app scripts only in a separate page/context (blocking in the main page logs console errors that fail the test). Note that Playwright full-page shots of tall Settings sub-pages capture the `transform`-hidden bottom bar below the fold (off-screen on real phones).
24. **Folded parts still count as visible (19 Dec 2026):** Completed and group folds squeeze `.hp-hsec-body` to `grid-template-rows: 0fr` with `opacity: 0` and `inert`; nothing is removed, so `isVisible()` on a row inside still returns `true`. Check the heading's `aria-expanded`, the body's `is-folded`/`inert`, and that its height is 0 (`foldShut` in section 17b). Also match menu items by the start of their name (`/^Habit/`): the Routine item's hint *Habits for a time of day* contains "Habit" too.
25. **Only four sign-ups from this computer (29 Dec 2026):** The server counts every sign-up of an address, and section 20 uses all four free ones. A check that signs up more people calls `forgetSignUps()` (`web.mjs`) afterwards, which clears that counter in the throwaway database. Never raise the server's limit for a test.
26. **Only six imports a minute (30 Dec 2026):** The server counts them for each account, and a refused seventh looks like a fault in the import. The checks that read our own exports back have an account of their own (`E2E_IMPORTS_EMAIL`); a check that sends more files needs another one. Never raise the limit for the tests.
