# Web App Architecture (Next.js / Habits Pen Design)

Detailed architecture of the web client (`frontends/browser/`): stylesheets, frame, shared components, WCAG AA tokens, sign-in check, motion, prefetching, and every screen.

For test suites, E2E checks, and known pitfalls, see [web-verification-and-gotchas.md](web-verification-and-gotchas.md).

---

## Stylesheets, Frame & Shared Primitives

- **Stylesheet import order (`app/layout.tsx`):**
  1. `globals.css` — Tailwind preflight (`@import "tailwindcss"`), 4-theme token engine (`html[data-theme="light|dark|black|glass"]`, Liquid Glass radial glows & blur, `--acc` `#EA580C`/`#FB923C`, dual calendar/heatmap ramp `--hp-cal-s*`/`t*`), Urbanist base, focus ring, selection, page transitions, sign-in check, and reduced-motion rules.
  2. `habits-pen.css` — `--hp-*` tokens on `:root` and account-page styles scoped to `.hp-page` (plain CSS outside `@layer`, so it beats Tailwind preflight).
  3. `today.css` — Today screen and 100% celebration (`hp-cel*`).
  4. `site.css` — Public `habitspen.com` landing page (scoped under `.hp-site`, `.hp-srow`).
  5. `app.css` — Signed-in frame, toast, sheet, switches, segmented controls, Today grid, Habits, Stats, habit page, Settings, and `HpMessage`.
- **Renamed classes vs. original design handoff** (avoiding collisions with `.hp-page` / `.hp-nav` on account pages): `.hp-apage` (page column: 480 px phone / 1400 px desktop / 2280 px ultra-wide), `.hp-bnav` (bottom bar), `.hp-asub`, `.hp-anote`, `.hp-aspinner`. Never rename account-page `.hp-page` or `.hp-nav`.
- **Signed-in frame (`components/hp-frame.tsx`, wrapped by `AppShell`):** One DOM tree across all widths:
  - Below `1024px`: floating frosted 4-theme bottom bar (`.hp-bnav`: `12 px` inset, `26 px` radius, `52×30` icon-only sliding pill, `14 px` labels for **Today**, **Tiles**, **Journal**, **Stats**, and **Settings**, per-tab micro-animations, slid away + `opacity: 0` + `inert` on `/settings/<group>`) over a `120 px` `.hp-navblur` strip.
  - From `1024px`: `88 px` left rail (`48×48` logo tile → Today, 5 `56×56` destinations, `44 px` initials avatar at bottom linking to `/settings/account`) over themed backdrop (`--desk-bg` / Liquid Glass glows).
  - Keeps skip link, `main#content`, and `signin-hidden` + `inert` safety net.
- **Shared primitives (`components/hp/index.tsx`):**
  - `HpToaster` / `useToast` / `lib/hp-toast.ts` (`notifyDone`, `notifyProblem`): black pill, orange tick, 6 s Undo pausing on hover/focus, Dismiss button; always-mounted `role="status"` (done) and `role="alert"` (problem) regions.
  - `Sheet`: bottom sheet `<640px`, centred modal `≥640px`, portalled to `<body>`, closed sheets stay mounted with `aria-hidden` + `inert`; shares inert + Tab focus trap (`lib/modal.ts`) with `UpdateRequired`; Escape/backdrop closes (nested `Confirm` Escape closes only `Confirm`).
  - `components/journal/journal-editor-sheet.tsx`: Create/Edit/Delete sheet for journals (name ≤ 40, 9-colour `Swatches`, main-journal no-delete rule, secondary delete confirmation with `GET /api/journals/{id}` entry count).
  - `Switch`, `Segmented` (supports `disabled` + arrow keys), `TimeStepper` (15-min `−`/`+` + pill with pencil + `"Tap time for exact minute"` `.hp-time-cue`), `DaysPicker`, `Confirm` (focuses safe `keep` button, double-submit guard), `WeightBars`, `HpMessage` (404, error, Update required), `CalGrid` (`components/hp/cal-grid.tsx`, week `role="row"` with `display: contents`).
  - `lib/hp-days.ts`: `daysText`, `clockOf`, 81 `HABIT_ICON_CHOICES` in 11 `HABIT_ICON_GROUPS`, 20 `ROUTINE_ICON_CHOICES` + `autoRoutineIcon()`, dual Light/Dark 9-colour `HP_PALETTE` + `normalizeColor`, `ROUTINE_VIBES` (`none` first), `routineAlertText()`, `WEIGHT_SHORT`, `LOG_TYPES`, `maskToDays`/`daysToMask`.
  - `lib/icons.tsx` (`Icon`/`HpIcon`): role-classed SVG system (`.f`/`.o`/`.os`/`.ko`) for all 81 habit icons (grouped in `hp-days.ts` `HABIT_ICON_GROUPS`, checked against `shared/habit-icons.json`), 20 routine icons, 5 bar icons, and UI icons (parity-tested against Android `hp_icons.dart` in `icons.test.tsx`; `flame` vs `streak`; `grip`/`up`).
  - `lib/use-breakpoint.ts`: synchronous `matchMedia` (`phone` / `desktop` 1024 / `ultra` 1800).

---

## Design Tokens, WCAG AA, Sign-In Check, Motion & Prefetching

- **WCAG AA tokens (`lib/contrast.ts`, tested against Android `hp_theme.dart` in `hp-days.test.ts`):**
  - Base: Light (`--ink` `#0A0A0A`, `--mute` `#5F6170`, `--off` `#676770`, `--acc` `#EA580C`, `--acct` `#C2410C`), Dark/Black/Liquid Glass (`--ink` `#F5F5F5`, `--mute` `#A3A3AD`, `--acc`/`--acct` `#FB923C`, Black `--off` `#787882`, `--sxk` `#0A0A0A` for dark `TickCircle`/Clean pill contrast). Verified across all 4 themes in `hp-days.test.ts` and `contrast.test.ts`.
  - `.hp-tinted` maps `--hcl` (Light) / `--hcd` (Dark/Black/Glass) into `--c`; `shadeTextColor()` + `--hp-cal-s0..s5` / `t0..t5` keep ≥4.5:1 AA contrast in all 4 themes.
  - **Keyboard & hit areas:** `lib/roving.ts` gives year heatmap (Right = +7d, Down = +1d), month calendars, radio groups, and `Segmented` single Tab stops + arrow navigation. `.hp-hit` ensures ≥44 px touch targets without changing drawn size; calendar days (`.hp-cal__day`, `.hp-week__day`, `.hp-mcal__day`, the last using container units on `.hp-mcal`) widen that layer to cover half the gap on each side, so a tap between two days opens one (`e2e/web.mjs` probes the gaps at phone size). Skip links on landing, info, and account pages.
- **Invisible sign-in check & pre-paint boot (`sign-in-check.ts`, `startup-boot.ts`):**
  - No startup splash and no loading spinner. `AppShell` hides content via `visibility: hidden` (`.signin-hidden`) + `inert` until `/api/auth/me` answers (`html[data-signed-in]`). A `401` redirects to `/login` before anything paints; a 10 s JS timer + pre-hydration `#signin-safety-net` inline script (`!useHydrated()`) guarantees content always reveals.
  - `lib/startup-boot.ts` (inlined in `<head>` via `Function.toString` — must stay dependency-free!) sets `data-motion="reduce"` before first paint if saved, and cleans up legacy dark-look `localStorage` keys (`accent`, `sidebar`, `auth-gradient`, `last-active-at`, `startup-owed`).
  - `nextFrame()` (`lib/utils.ts`) delays entrance starts by 1 frame. Login inputs are uncontrolled so pre-hydration typing/autofill is preserved. Post-login tick pauses `LOGGED_IN_PAUSE_MS` (~500 ms, skipped under reduced motion) before transitioning to Today.
- **Motion & Appearance (`lib/appearance.ts`):**
  - Local choices: `celebrations=off` (`useCelebrations()`; holds perfect-day flame/badge still via `.hp-cel--still`) and `motion=reduce` (`useMotionChoice()`, synced across tabs via `followMotionChoice()`).
  - Device `prefers-reduced-motion` stops all animations/transitions; `html[data-motion="reduce"]` stops keyframes and limits transitions to opacity/colour ≤120 ms (fades only). JS-driven motion checks `motionReduced()` (both sources).
  - `<ViewTransition>` is used only on `auth-frame.tsx` (login → Today fade). Fixed overlays (rail, bottom bar, toast) carry `view-transition-name` + `z-index` so they stay above transitions.
- **Prefetching & Dates:** `prefetchScreens` (`lib/queries.ts`) preloads habits, routines, Stats, account, devices, Recent activity, and perfect-day run (bounded by `earliestDay` + `MAX_HISTORY_DAYS = 3660`) when idle; `prefetchHabit` prefetches on hover/focus; Today prefetches ±1 week. Dates are local `"YYYY-MM-DD"` strings (`lib/dates.ts`), Monday-first, always showing month (and year when ambiguous).

---

## Screen Architecture

- **Today (`components/today/*`, `lib/today-view.ts`, `lib/routine.ts`, `lib/streak.ts`):**
  - Single-tree responsive layout: phone (`<1024px`) single column; desktop (`≥1024px`) 2-column grid with `padding-right: max(92px, ...)` gutter clearance for the Create FAB, stacked full-width Snap Cards (`U6` zero overlap), 2-col/4-col (`≥1200px`) masonry (`ResizeObserver` spans), and `max-width: 1840px` (`≥1800px`).
  - Header + `56 px` `ScoreRing` (no `%`) → swipeable 7-day week strip & animated `400 ms` Month calendar (`U2` past editable, future view-only) → `routine-carousel.tsx` Snap Cards (centred on next routine, `82%` width, live `useMinute()` countdown, `start_time`–`end_time` + duration / `"Any"`, footer `Tap to open ⌄` / `Close ⌃` with a turning arrow, rows fold open and closed (`grid-template-rows` 0fr↔1fr, `inert` when closed) with each habit's icon (`.hp-sn-hi`), and a `Current` pill (`.hp-sn-cur`, today only, hidden on desktop) that smooth-scrolls to `currentRoutineIndex` from `routine.ts`) → `habit-grid.tsx` (Check `40 px` TickCircle with `--sxk`, Avoid sliding Clean/Slip pill, Percent `28 px` fill bar, `Edit layout` jiggle + resize badge + FLIP drag reorder, body tap → `/habits/<id>?from=today`) → dashed `"Write about today"` row + 2-row Create FAB (`Routine`, `Habit`, `U1`).
  - **100% celebration (`celebration.tsx`):** Wraps `56 px` `ScoreRing` (`ScoreRingCelebration`: 3 shockwave rings, 5 rising embers, corner flame) on server-confirmed crossing into exact `100%` (today only).
  - `lib/routine.ts` mirrors Android `routine.dart` (`shared/routine-cases.json`); `useMinute()` advances `Now`.
- **Tiles, Today's Timeline & Editors (`components/habits/{habits-screen,today-timeline,editors}.tsx`, `lib/habits-editor.ts`, `lib/sound.ts`):**
  - `"Tiles."` header + 2-way sliding `Habits | Routines` `Segmented` control (`U1`) + `TodayTimeline` vertical rail synced live with `["day", today]`.
  - `habits-editor.ts`: code-point `textLength()`/`clampEditorName()` (soft 60/40, hard 100/60; Description 100/2000), new habits default to a `wide` tile (no tile field in the editor), `end_time`, `icon`, `habitMoreSummary()`/`routineMoreSummary()` (the folded summaries, same words as Android), `iconGroupIndex()`, `useReorderHabits`, `useArchiveHabit`. `useDiscardGuard` / `DiscardConfirm` guards unsaved changes.
  - **Editor layout matches Android** (`habit_form_screen.dart`, `collection_sheet.dart`): `HabitEditor` has preview, Name, Type, Icon, Colour and Days up front and Description, Importance, Routines and Reminder under **More options**; `RoutineEditor` has preview, Name, Time, Habits, Icon (Auto + 20) and Colour up front and, while timed, End time, Rings on and (while ringing) Sound and Vibration under More options. Tiles remounts the editor on every open (`openCount` key), so the fold always starts closed.
  - `editor-parts.tsx`: `IconPicker` (group chips as a `tablist` scrolling sideways on phones and wrapping from 1024 px, one 6-column `radiogroup` of the open group with roving focus, the picked icon's name beside the label, a name bubble `.hp-iconpick__tip` on hover or `:focus-visible`, kept inside the edges and under the first row) and `MoreOptions` (`aria-expanded` button with a 2-line summary; contents unmount while folded; `onToggle` lets the routine editor stop a sound preview).
- **Quiet Journal & Focus Writer (`components/journal/{journal-screen,journal-composer,journal-editor-sheet}.tsx`, `lib/journal-view.ts`, `lib/markdown.ts`):**
  - Quiet Journal (`"Journal."` dropdown → Journals sheet, Search & Filter circles, day headers + `dayScoreSummary`, `QuietEntryRow` with optional `title` & AI dot, full-height Entry sheet with clickable `#tags` and instant Delete + 4.5 s Undo). Focus Writer supports `title` (120), `body` (up to `50,000` chars), inline `#tag` extraction (`extractInlineTags`), and Mood/Link/Prompt/Journal pickers.
- **Stats & Habit Page (`components/stats/stats-screen.tsx`, `count-up.tsx`, `components/habits/habit-detail-screen.tsx`, `lib/stats-view.ts`):**
  - Single tree across breakpoints; DST-safe arithmetic (`stats-view.ts`); full-day averages excluding today; 6-shade scale + binary 2-state legend; ~53-week `row-reverse` desktop heatmap (`paddingRight: 4`, `< 2025 | 2026 >` switcher, Mon/Wed/Fri on rows 0/2/4, 1 grid fade); SVG trend chart (Day-1 empty state, lone-day dots, hover tooltip / touch read-out, **Show as table** on all sizes); `HpCountUp` updates DOM directly via rAF.
  - `/habits/[id]` sets `document.title`, distinguishes invalid UUID vs. deleted habit, contextual Back (`?from=today|stats`), **Edit**, honest `average_30`, inline `DayNoteEditor` on logged days, and clickable notes (`showDay` picks day on this calendar).
- **Settings & OAuth Consent (`app/(app)/settings/*`, `components/settings/*`, `components/auth/oauth-authorize.tsx`, `lib/settings.ts`, `lib/mcp-setup.ts`, `lib/export.ts`):**
  - `SettingsShell` stays mounted in `settings/layout.tsx` (`<Suspense>`) across all 7 tab switches (`Account · Appearance · Notifications · Privacy & security · Data & sync · AI & MCP · About`); `html:has(.hp-shell)` reserves `scrollbar-gutter: stable` at `≥1024px`. Persistent gliding pills (`.hp-tabs__pill`, `.hp-glist__pill`) attach `ResizeObserver` / `fonts.ready` in a mount-only effect so transitions never abort.
  - `SETTINGS_GROUPS` matches Android `SettingsGroup` (`Account · Appearance · Notifications · Privacy & security · Data & sync · AI & MCP · About`). Appearance hosts the 2×2 4-theme picker (all 4 themes open to everyone; `setPreviewTheme` is only used transiently by `/dev-ui` and clears on unmount), plus `Celebrate perfect days`, `Motion`, and Android `Vibrate on ticks` note. Signed-out `(account)/*` & `/oauth/authorize` follow the saved browser theme, while `habitspen.com` (`/site`) and `(info)/*` stay forced Light (`U4`).
- **Account, Info & Marketing Pages (`components/auth/*`, `components/site/landing.tsx`):**
  - `auth-frame.tsx` (in `(account)/layout.tsx`): `<900` phone, `900–1799` split + collage, `≥1800` 3-col capped at 2280 px (`--hp-art-scale` overrides use `.hp-auth .hp-art`).
  - `auth-form.tsx` / `use-auth-flow.ts` / `lib/auth-flow.ts`: single `"Log in | Sign up"` `ModeToggle` (no duplicate bottom switch), `Swap` staggered slide/blur (`lib/motion.ts`), password bullets 22 px bold hiding `::-ms-reveal`/`::-ms-clear`, validated `?next=` via `lib/redirect.ts`, `ApiError.code` handling (`email_taken`, `email_unverified`, `mail_off`, `signup_closed`, `account_deleted`).
  - `reset-code-steps.tsx` / `code-boxes.tsx` / `use-code-entry.ts` / `lib/otp.ts`: 6-digit motion-blur `hp-glyph-in`, `ACCEPT`/`FAILED`, 60 s resend cooldown.
  - `link-page.tsx` / `lib/links.ts`: extracts `#token` immediately (reloads if `#` changes in-place), verifies via `api.checkLink`, button-confirms state-changing links (`/not-signed-up`, `/not-me`, `/delete-account`, `/confirm-email`).
  - `site/page.tsx`: static Server Component with SEO/OG/JSON-LD (`offers`: single `Open Source (AGPL-3.0)` offer at `0` `USD`; `FAQPage` from `lib/site-faq.ts`, the same list `landing.tsx` renders), `useHydrated()` footer year, `use-cover-flow.ts` for dark showcase, plain `<a>` links to `/login`/`/signup`.
  - Open source & voluntary support (`landing.tsx`): AGPL-3.0 section with optional links from `lib/support-links.ts` (no prices, no tiers, no buy buttons). `landing.test.tsx` guards unbuilt-feature words (widgets, desktop/watch apps, iOS, web payments, "closed test") on the site, Terms, Privacy, Help and Android pages.
