<!-- BEGIN:nextjs-agent-rules -->

## This is NOT the Next.js you know

This version has breaking changes — APIs, conventions, and file structure may all differ from your training data. Read the relevant guide in `node_modules/next/dist/docs/` (resolved from this file's directory; in monorepos the `next` package may not be visible from the repo root) before writing any code. Heed deprecation notices.

This block is written and re-added by `next dev` — verify at `node_modules/next/dist/server/lib/generate-agent-files.js`. Removing it from a diff only re-creates the uncommitted change; committing it with your work keeps the tree clean.

<!-- END:nextjs-agent-rules -->

# Habit Tracker Web App: Notes for Agents

The Next.js browser client (`web.habitspen.com`) and public marketing site (`habitspen.com`). Project-wide rules live in [../../AGENTS.md](../../AGENTS.md); product specs in [../../docs/product/](../../docs/product/).

**The web app uses the 4-theme Habits Pen design (`light` *Grey mist*, `dark` *Graphite*, `black` *True black for OLED*, `glass` *Liquid Glass*) driven by `html[data-theme]` tokens in `globals.css`.** All 4 themes are open to every account. Auth/OAuth pages follow the saved browser theme, while the marketing site (`habitspen.com` `/site`) and `(info)/*` pages stay locked to Light (`data-theme="light"`). **4 accent colours** (Orange by default, Blue, Green, Magenta; `html[data-accent]`, saved per browser as `hp-accent`) match the Android app's: the values live in `globals.css` and `src/lib/accent.test.ts` holds them to the phone's colour files (`:core:designsystem`). Use `var(--acc)` and the other accent tokens, never a literal orange, in signed-in styles. The marketing site and info pages stay Orange; habit, routine and journal colours never follow the accent. The legacy dark-glass skin and shadcn/ui are retired.

## Architecture Deep-Dives

- **Stylesheets, Habits Pen frame, screens, WCAG AA tokens, sign-in check & motion:** [../../docs/architecture/web-architecture.md](../../docs/architecture/web-architecture.md)
- **Verification suite, E2E/design checks & "Mistakes already made once":** [../../docs/architecture/web-verification-and-gotchas.md](../../docs/architecture/web-verification-and-gotchas.md)

---

## Stack & Tooling

- **Package manager:** `pnpm` only (version pinned by `"packageManager"` in `package.json`; never run `npm`/`npx`, use `pnpm dlx`). Run `pnpm dlx prettier@3 --write <changed files>` after editing JS/TS/CSS.
- **Framework:** Next.js 16 App Router with **Cache Components**, React 19.3, TanStack Query.
- **Styling:** Plain CSS (`hp-*` classes in `globals.css`, `habits-pen.css`, `today.css`, `site.css`, `app.css`). Tailwind CSS 4 is kept for preflight only (`@import "tailwindcss"` in `globals.css`) — **do not add Tailwind utility classes to screens**.
- **No component library:** shadcn/ui, Radix, Lucide, Sonner, react-day-picker, and recharts were removed. Compose new UI from `src/components/hp/` and `src/lib/icons.tsx` (charts are custom SVG).
- **ESLint 10:** `eslint-config-next` bundles plugins (react, import, jsx-a11y) that don't declare ESLint 10 support yet (`pnpm-workspace.yaml` allows this intentionally). Run `pnpm lint` after enabling any extra rule.
- **Production image:** Runs Node only (npm, npx, and Corepack are stripped from the final stage).

---

## Codebase Map

- `src/app/`:
  - `(app)/`: Signed-in screens — Today (`page.tsx` + `today/page.tsx`), Tiles (`habits/`), Habit detail (`habits/[id]/`), Journal (`journal/`), Stats (`stats/`), Settings (`settings/layout.tsx`, `page.tsx`, `[group]/page.tsx` incl. `ai`), `error.tsx`, and grey-block `loading.tsx` files.
  - `(account)/`: Single layout (`auth-frame.tsx`) for `/login`, `/signup`, `/forgot-password`, `/verify-email`, `/reset-password`, `/confirm-email`, `/delete-account`, `/not-me`, `/not-signed-up`, and `/oauth/authorize` (OAuth 2.1 consent).
  - `(info)/`: `/privacy`, `/terms`, `/help`, `/android` (served on both hosts, canonicalizing to `https://habitspen.com/...`; keep `/privacy` in sync with [../../docs/product/privacy-and-retention.md](../../docs/product/privacy-and-retention.md)).
  - `site/`: Static `habitspen.com` landing page (host-routed by `src/proxy.ts` with canonical/OG/JSON-LD).
  - SEO/brand assets: `favicon.ico`, `icon.svg`, `apple-icon.png`, `robots.ts`, `sitemap.ts`, `public/{icon-192,icon-512,icon-maskable-512,og-image}.png`, `public/manifest.webmanifest` (`theme_color: "#FFFFFF"`).
- `src/components/`: `hp-frame.tsx`, `hp/` (shared primitives & `cal-grid.tsx`), `today/`, `habits/` (incl. `group-ui.tsx`: group headings, the Move-to-a-group, group name and new-group sheets), `journal/`, `stats/`, `settings/` (`settings-screen.tsx`, `ai-mcp-section.tsx`), `auth/` (`oauth-authorize.tsx`, etc.), `brand/logo.tsx`, `site/landing.tsx`, `app-shell.tsx`, `providers.tsx`, `update-required.tsx`, `data-source-badge.tsx`, `import-watcher.tsx` (says when an import is done), `link-page.tsx`.
- `src/lib/`: `api.ts` (typed `/api` client sending `X-Requested-With: habits` and `X-Habits-Client`), `queries.ts` (central `queries` table + optimistic mutations + prefetching), `habits.ts` (scoring mirror — must stay identical to backend & `shared/scoring-cases.json`), `routine.ts` (mirrors Android `RoutineRules.kt` & `shared/routine-cases.json`), `markdown.ts`, `journal-view.ts`, `journal-prompts.json`, `mcp-setup.ts`, `dates.ts`, `today-view.ts`, `habits-editor.ts`, `groups.ts` (group name rules, the habit list in parts, Reorder lines and remembered folds; mirrors the Android app's Groups rules), `stats-view.ts`, `settings.ts`, `settings-view.ts`, `appearance.ts`, `sound.ts`, `activity.ts`, `sign-in-check.ts`, `startup-boot.ts`, `auth-flow.ts`, `otp.ts`, `links.ts`, `redirect.ts`, `nav.ts`, `hp-days.ts`, `icons.tsx`, `contrast.ts`, `roving.ts`, `modal.ts`, `streak.ts`, `export.ts`, `import-run.ts` (the import this tab sends or follows, outside the dialog), `importers/` (reads the files people import: our own JSON and CSV, the templates, Loop), `version.ts`, `browser.ts`, `use-breakpoint.ts`, `use-cover-flow.ts` (used by landing page showcase), `support-links.ts` (voluntary support links), `site-faq.ts` (habitspen.com FAQ, also the JSON-LD).
- `scripts/dev.mjs`: `pnpm dev` / `pnpm dev:live` launcher.
- `e2e/`: `web.mjs` (246 E2E checks across 4 themes, desktop layouts, Quiet Journal, MCP/OAuth, and default account access/limits), `design.mjs` (4-theme + 69-screen design/14px/celebration audit), `routine.mjs` (prayer-routine screenshots), `imports.mjs` (imports in the background and our own exports read back, section 26 of `web.mjs`; alone: `scripts/test_web_e2e.py --only imports`).

---

## Non-Negotiable Web Invariants

1. **Browser-only signed-in pages:** Every signed-in page calls `useBrowserOnly()` (`src/lib/browser.ts`). Anything reading the clock, `Math.random()`, or `localStorage` must live below it — never in `AppShell`, layouts, or `Providers` (`pnpm build` fails otherwise).
2. **Single React tree across breakpoints:** Never branch JSX by viewport width (`if (wide) return <A/>; return <B/>`); switch layout via CSS (`app.css`) so open sheets/dialogs never unmount on resize or Playwright full-page shots.
3. **Response headers belong to nginx only:** Never add HSTS / `X-Frame-Options` / `X-Content-Type-Options` / `Referrer-Policy` in `next.config.ts` (would duplicate nginx's headers; `poweredByHeader: false` hides Next.js).
4. **Never `router.prefetch("/")` on signed-out pages:** Signed-out prefetches cache the redirect to `/login`. Use plain `<a href>` for cross-host links on `habitspen.com`.
5. **Version sync:** Keep `src/lib/version.ts` equal to `package.json` (`version.test.ts` checks). A `426` fires `OUTDATED_EVENT` showing `UpdateRequired`.
6. **4-theme contrast & typography:** App and Auth routes use `colorScheme: "light dark"` and semantic tokens (`globals.css`), while `/site` and `(info)/*` stay forced Light (`themeColor: "#ffffff"`, `colorScheme: "light"`). No text smaller than `14px`; no weight `800`; WCAG AA ≥ 4.5:1 text / ≥ 3:1 UI in all 4 themes.
7. **Exclude reference folders:** Any dropped-in reference folder (like `artifacts prompt/`) must be excluded in `tsconfig.json`, `eslint.config.mjs`, and `.dockerignore` (tracker P28).

---

## Running & Verifying

```powershell
cd frontends\browser
pnpm lint && pnpm test && pnpm build
```

From the repo root (Docker Desktop running):

```powershell
backend\.venv\Scripts\python scripts\test_web_e2e.py --built
```

Read [../../docs/architecture/web-verification-and-gotchas.md](../../docs/architecture/web-verification-and-gotchas.md) before modifying tests, sheets, forms, or animations.
