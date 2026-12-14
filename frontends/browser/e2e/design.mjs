// The design check (habits-pen-claude-artifacts/.claude/skills/habits-pen-ui-check):
// the Habits Pen screens at the design's three sizes, next to the handoff's
// screenshots (p- 390 x 844, d- 1440 x 1000, u- 2560 x 1080); the 14 px scan;
// the 100% celebration frame by frame.
//
// Its account gets the design's sample-like data: six habits (one archived
// besides), three routines, a month of history with the last three days
// perfect, and today at 60% as in the design.
//
// Used by web.mjs (section 22) with its own account, and runnable on its own
// against `scripts/test_web_e2e.py --serve`:
//   E2E_BASE_URL=... E2E_DESIGN_EMAIL=... E2E_PASSWORD=... node e2e/design.mjs
// (add `shots`, `celebrate`, `settings` or `info` for only that part).
// Screenshots go to e2e/shots/design-*.png.

import { chromium } from "playwright-core";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

export const SIZES = {
  phone: { width: 390, height: 844 },
  desktop: { width: 1440, height: 1000 },
  ultra: { width: 2560, height: 1080 },
};

// The design's sample (lib/habits-data.ts): name, kind, weight, colour, size,
// routine keys, icon, reminder_time, today's value (null: not logged).
const ROUTINES = [
  {
    key: "morning",
    name: "Morning kickstart",
    color: "orange",
    start_time: "06:30",
    weekdays: 127,
    sound: "sunrise",
    vibration: "heartbeat",
  },
  {
    key: "mid",
    name: "Midday reset",
    color: "aqua",
    start_time: "13:00",
    weekdays: 127,
    sound: "chime",
    vibration: "pulse",
  },
  {
    key: "wind",
    name: "Wind down",
    color: "violet",
    start_time: "22:30",
    weekdays: 79,
    sound: "soft_bell",
    vibration: "long_wave",
  },
];
const HABITS = [
  [
    "Morning run",
    "check",
    2,
    "orange",
    "compact",
    ["morning"],
    "run",
    null,
    100,
  ],
  [
    "Drink water",
    "check",
    1,
    "aqua",
    "compact",
    ["morning", "mid"],
    "water",
    null,
    100,
  ],
  ["Meditate", "check", 3, "violet", "compact", ["mid"], "calm", null, null],
  [
    "Read 20 pages",
    "percent",
    2,
    "blue",
    "wide",
    ["wind"],
    "book",
    "21:30",
    60,
  ],
  ["No sugar", "avoid", 3, "green", "compact", [], "shield", null, 100],
  [
    "No phone after 11 pm",
    "avoid",
    1,
    "magenta",
    "wide",
    ["wind"],
    "phone",
    null,
    null,
  ],
];

/** Signs [page] in through the API (no screen involved). */
export async function signIn(page, base, email, password) {
  await page.goto(base + "/login");
  const ok = await page.evaluate(
    async ({ email, password }) => {
      const res = await fetch("/api/auth/login", {
        method: "POST",
        headers: {
          "X-Requested-With": "habits",
          "Content-Type": "application/json",
        },
        body: JSON.stringify({ email, password, platform: "web" }),
      });
      return res.ok;
    },
    { email, password },
  );
  if (!ok) throw new Error("design: could not sign in as " + email);
}

/** Fills the signed-in account with the sample data, once. */
export async function seedDesign(page) {
  return page.evaluate(
    async ({ routines, habits }) => {
      const headers = {
        "X-Requested-With": "habits",
        "Content-Type": "application/json",
      };
      const send = async (method, url, body) => {
        for (let attempt = 0; attempt < 4; attempt++) {
          const res = await fetch(url, {
            method,
            headers,
            body: body === undefined ? undefined : JSON.stringify(body),
          });
          if (res.ok) return res.status === 204 ? null : res.json();
          if (res.status >= 500 && attempt < 3) {
            await new Promise((r) => setTimeout(r, 250 * (attempt + 1)));
            continue;
          }
          throw new Error(`${method} ${url}: ${res.status}`);
        }
      };
      const existing = await send("GET", "/api/habits");
      if (existing.length) return "already seeded";
      const day = (ago) => {
        const d = new Date();
        d.setHours(12);
        d.setDate(d.getDate() - ago);
        return d.toLocaleDateString("en-CA");
      };
      const cats = {};
      for (const r of routines)
        cats[r.key] = await send("POST", "/api/categories", {
          name: r.name,
          color: r.color,
          start_time: r.start_time,
          weekdays: r.weekdays,
          sound: r.sound,
          vibration: r.vibration,
        });
      const made = [];
      for (const [
        name,
        kind,
        weight,
        color,
        size,
        routineKeys,
        icon,
        reminder_time,
        value,
      ] of habits) {
        const category_ids = routineKeys.map((k) => cats[k].id);
        const habit = await send("POST", "/api/habits", {
          name,
          description: "",
          kind,
          weight,
          weekdays: 127,
          reminder_time,
          color,
          icon,
          tile_size: size,
          category_id: category_ids[0] ?? null,
          category_ids,
          start_date: day(125),
        });
        made.push({ habit, value });
      }
      const journal = await send("POST", "/api/habits", {
        name: "Journal",
        description: "",
        kind: "check",
        weight: 1,
        weekdays: 31,
        reminder_time: null,
        color: "gray",
        icon: "pencil",
        start_date: day(125),
      });
      await send("PATCH", `/api/habits/${journal.id}`, { archived_on: day(2) });
      // Four months of history so Stats (heatmap, month calendar, 7/30/90 chart
      // and habit bars) and the habit page look like the design. The three days
      // before today are perfect (a 3-day run, so 100% today shows a 4-day
      // streak), day -4 has a miss, and Read 20 pages gets sample notes.
      let seed = 7;
      const rand = () =>
        (seed = (seed * 1103515245 + 12345) % 2147483648) / 2147483648;
      for (let ago = 120; ago >= 1; ago--) {
        const perfect = ago <= 3 || ago % 11 === 0;
        for (const { habit } of made) {
          let value = 100;
          if (!perfect && (ago === 4 || rand() < 0.28))
            value = habit.kind === "percent" ? 50 : 0;
          if (value === 0 && habit.kind === "check") continue;
          const note =
            habit.name === "Read 20 pages" && ago === 5
              ? "Finished chapter 4 before bed"
              : habit.name === "Read 20 pages" && ago === 14
                ? "Great reading session in the morning"
                : undefined;
          await send(
            "PUT",
            `/api/entries/${habit.id}/${day(ago)}`,
            note ? { value, note } : { value },
          );
        }
      }
      for (const { habit, value } of made)
        if (value !== null)
          await send("PUT", `/api/entries/${habit.id}/${day(0)}`, { value });
      return "seeded";
    },
    { routines: ROUTINES, habits: HABITS },
  );
}

/** The skill's 14 px scan: visible text under 14 px (aria-hidden parts excepted). */
export function smallText(page) {
  return page.evaluate(() => {
    const out = new Set();
    const w = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
    while (w.nextNode()) {
      const n = w.currentNode;
      if (!n.textContent.trim()) continue;
      const el = n.parentElement;
      if (el.closest('[aria-hidden="true"]')) continue;
      // Only what is on show: hidden screens kept by Cache Components, the
      // sign-in check's hidden content and closed menus don't count.
      if (!el.checkVisibility({ visibilityProperty: true })) continue;
      const fs = parseFloat(getComputedStyle(el).fontSize);
      if (fs < 14) out.add(fs + "px: " + n.textContent.trim().slice(0, 30));
    }
    return [...out];
  });
}

/** The page's theme colour, as phones' browsers read it. */
export function themeColor(page) {
  return page.evaluate(() =>
    [...document.querySelectorAll('meta[name="theme-color"]')].map((m) =>
      m.getAttribute("content"),
    ),
  );
}

async function settle(page, ms = 1700) {
  await page.waitForTimeout(ms);
}

/**
 * Screenshots and scans of every screen at the three sizes: Today, Habits,
 * Stats, a habit's page, Settings and its groups, the account pages, the
 * landing page, the information pages and "Page not found".
 * Returns { shots: [paths], small: { "route@size": [...] }, theme: {...} }.
 */
export async function designShots(
  browser,
  { base, email, password, dir, prefix = "design" },
) {
  const shots = [];
  const small = {};
  const theme = {};
  const save = async (page, name, fullPage = true) => {
    const file = path.join(dir, `${prefix}-${name}.png`);
    await page.screenshot({ path: file, fullPage });
    shots.push(file);
  };

  // Signed in: Today at each size.
  const context = await browser.newContext({
    viewport: SIZES.phone,
    reducedMotion: "reduce",
  });
  const page = await context.newPage();
  await signIn(page, base, email, password);
  await seedDesign(page);
  for (const [size, viewport] of Object.entries(SIZES)) {
    await page.setViewportSize(viewport);
    for (const route of ["/", "/today"]) {
      await page.goto(base + route);
      await page.locator("h1.hp-thd__month").waitFor();
      await settle(page);
      small[`${route}@${size}`] = await smallText(page);
      theme[`${route}@${size}`] = await themeColor(page);
    }
    await save(page, `${size[0]}-today`, false);
    await save(page, `${size[0]}-today-full`);
    if (size === "phone") {
      await page
        .locator(".hp-a-habits")
        .evaluate((el) => el.scrollIntoView({ block: "start" }));
      await settle(page, 400);
      await save(page, "p-today-habits", false);
      await page.getByRole("button", { name: "Edit layout" }).click();
      await settle(page, 400);
      await save(page, "p-today-edit", false);
      await page.getByRole("button", { name: "Done", exact: true }).click();
    }

    // /habits (Tiles) at this size + interaction states matching the handoff screenshots.
    await page.goto(base + "/habits");
    await page.getByRole("heading", { name: "Tiles.", level: 1 }).waitFor();
    await page.locator(".hp-arow").first().waitFor();
    await settle(page, 900);
    small[`/habits@${size}`] = await smallText(page);
    theme[`/habits@${size}`] = await themeColor(page);
    await save(page, `${size[0]}-habits`, false);
    if (size === "phone") {
      await page.getByRole("button", { name: /^Edit Read 20 pages\./ }).click();
      await page.getByRole("dialog", { name: "Edit habit" }).waitFor();
      await settle(page, 400);
      small["/habits:sheet@phone"] = await smallText(page);
      await save(page, "i-p-habit-sheet", false);
      await page.getByRole("button", { name: "Cancel", exact: true }).click();
      await settle(page, 300);
      await page.getByRole("tab", { name: /^Routines/ }).click();
      await settle(page, 400);
      await page
        .getByRole("button", { name: /^Edit Morning kickstart,/ })
        .click();
      await page.getByRole("dialog", { name: "Edit routine" }).waitFor();
      await settle(page, 400);
      small["/habits:routine@phone"] = await smallText(page);
      await save(page, "i-p-routine", false);
      await page.getByRole("button", { name: "Cancel", exact: true }).click();
    } else if (size === "desktop") {
      await page.getByRole("button", { name: /^Edit Meditate\./ }).click();
      await page
        .getByRole("heading", { name: "Edit habit", level: 2 })
        .waitFor();
      await settle(page, 400);
      small["/habits:editor@desktop"] = await smallText(page);
      await save(page, "i-d-editor", false);
      await page.getByRole("button", { name: "Delete habit" }).click();
      await page
        .getByRole("alertdialog", { name: "Delete Meditate?" })
        .waitFor();
      await settle(page, 300);
      await save(page, "i-d-confirm", false);
      await page.getByRole("button", { name: "Keep it" }).click();
    }

    // /stats at this size + desktop interaction states matching the handoff screenshots.
    await page.goto(base + "/stats");
    await page.getByRole("heading", { name: "Stats.", level: 1 }).waitFor();
    await page.locator(".hp-hrow").first().waitFor();
    await settle(page, 1200);
    small[`/stats@${size}`] = await smallText(page);
    theme[`/stats@${size}`] = await themeColor(page);
    await save(page, `${size[0]}-stats`, false);
    if (size === "phone") {
      await save(page, "p-stats-full", true);
    } else if (size === "desktop") {
      const overlay = page.locator("[data-chart-overlay]");
      const obox = await overlay.boundingBox();
      if (obox) {
        await page.mouse.move(
          obox.x + obox.width * 0.6,
          obox.y + obox.height * 0.5,
        );
        await page.locator(".hp-tip").waitFor();
        await settle(page, 300);
        await save(page, "i-d-stats-hover", false);
        await page.mouse.move(0, 0);
      }
      await page.getByRole("button", { name: "Show as table" }).click();
      await page.locator(".hp-table").waitFor();
      await settle(page, 300);
      small["/stats:table@desktop"] = await smallText(page);
      await save(page, "i-d-stats-table", false);
      await page.getByRole("button", { name: "Hide table" }).click();
    }

    // A habit's own page (/habits/<id>) at this size.
    await page
      .getByRole("link", { name: /^Read 20 pages,/ })
      .first()
      .click();
    await page
      .getByRole("heading", { name: "Read 20 pages.", level: 1 })
      .waitFor();
    await settle(page, 1100);
    small[`/habits/[id]@${size}`] = await smallText(page);
    theme[`/habits/[id]@${size}`] = await themeColor(page);
    await save(page, `${size[0]}-habit-page`, size === "phone");
  }
  await context.close();

  // Signed out: the account pages and the landing page.
  const out = await browser.newContext({
    viewport: SIZES.phone,
    reducedMotion: "reduce",
  });
  const visitor = await out.newPage();
  for (const [size, viewport] of Object.entries(SIZES)) {
    await visitor.setViewportSize(viewport);
    for (const [route, name] of [
      ["/login", "login"],
      ["/signup", "signup"],
      ["/forgot-password", "forgot"],
      ["/site", "site"],
    ]) {
      await visitor.goto(base + route);
      await visitor.waitForLoadState("networkidle");
      await settle(visitor, 900);
      small[`${route}@${size}`] = await smallText(visitor);
      theme[`${route}@${size}`] = await themeColor(visitor);
      await save(visitor, `${size[0]}-${name}`, route === "/site");
    }
  }
  await out.close();
  await settingsShots(
    browser,
    { base, email, password, dir, prefix },
    { shots, small, theme },
  );
  await infoShots(
    browser,
    { base, email, password, dir, prefix },
    { shots, small, theme },
  );
  return { shots, small, theme };
}

/**
 * Gives the account what the design's Settings shows, once: a name, two
 * more signed-in devices (a Pixel 7 and Firefox on Ubuntu, each its own
 * browser) and a failed sign-in, so the devices list and Recent activity
 * (more than five events, "Show all activity") look like the handoff's.
 */
async function seedSettings(browser, base, email, password) {
  const context = await browser.newContext();
  const page = await context.newPage();
  await signIn(page, base, email, password);
  const me = await page.evaluate(async () => {
    const res = await fetch("/api/auth/me", {
      headers: { "X-Requested-With": "habits" },
    });
    return res.json();
  });
  await context.close();
  if (me.display_name) return "already";
  const login = (page, body) =>
    page.evaluate(async (body) => {
      const res = await fetch("/api/auth/login", {
        method: "POST",
        headers: {
          "X-Requested-With": "habits",
          "Content-Type": "application/json",
          // A phone names its app version, or the server says "Update required".
          ...(body.platform === "android"
            ? { "X-Habits-Client": "android/3.0.0+15" }
            : {}),
        },
        body: JSON.stringify(body),
      });
      return res.status;
    }, body);
  for (const [device_name, platform, userAgent] of [
    ["Pixel 7", "android", undefined],
    [
      "",
      "web",
      "Mozilla/5.0 (X11; Ubuntu; Linux x86_64; rv:133.0) Gecko/20100101 Firefox/133.0",
    ],
  ]) {
    const other = await browser.newContext(userAgent ? { userAgent } : {});
    const tab = await other.newPage();
    await tab.goto(base + "/login");
    if (platform === "web")
      await login(tab, { email, password: "not-the-password", platform });
    await login(tab, { email, password, platform, device_name });
    await other.close();
  }
  const named = await browser.newContext();
  const tab = await named.newPage();
  await signIn(tab, base, email, password);
  await tab.evaluate(async () => {
    await fetch("/api/auth/me", {
      method: "PATCH",
      headers: {
        "X-Requested-With": "habits",
        "Content-Type": "application/json",
      },
      body: JSON.stringify({ display_name: "Sam Rivera" }),
    });
  });
  await named.close();
  return "seeded";
}

const SETTINGS_GROUPS = [
  "account",
  "plan",
  "appearance",
  "notifications",
  "privacy",
  "data",
  "ai",
  "about",
];

export const ALL_THEMES = ["light", "dark", "black", "glass"];

/**
 * Captures key screens across all 4 themes (light, dark, black, glass) at
 * phone (390x844) and desktop (1280x800), plus verifies /site stays forced to
 * light even while hp-theme is glass. Returns { shots, small, themeAttrs }.
 */
export async function themeShots(
  browser,
  { base, email, password, dir, prefix = "theme" },
) {
  const shots = [];
  const small = {};
  const themeAttrs = {};
  const save = async (page, name, fullPage = false) => {
    const file = path.join(dir, `${prefix}-${name}.png`);
    await page.screenshot({ path: file, fullPage });
    shots.push(file);
  };

  const ctx = await browser.newContext({
    viewport: { width: 1280, height: 800 },
    reducedMotion: "reduce",
  });
  const page = await ctx.newPage();
  await signIn(page, base, email, password);
  await seedDesign(page);

  for (const t of ALL_THEMES) {
    await page.goto(base + "/settings/appearance");
    await page.getByRole("radiogroup", { name: "Theme" }).waitFor();
    await page.locator(`button[data-theme-option="${t}"]`).click();
    await page.waitForFunction(
      (want) => document.documentElement.dataset.theme === want,
      t,
    );

    // Desktop 1280x800: Today, Stats, Appearance
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.goto(base + "/");
    await page.locator("h1.hp-thd__month").waitFor();
    await page.locator(".hp-a-habits .hp-hpi").first().waitFor();
    await settle(page, 600);
    small[`${t}:/@d1280`] = await smallText(page);
    themeAttrs[`${t}:/`] = await page.evaluate(
      () => document.documentElement.dataset.theme,
    );
    await save(page, `${t}-d1280-today`, true);

    await page.goto(base + "/stats");
    await page.getByRole("heading", { name: "Stats.", level: 1 }).waitFor();
    await page.locator(".hp-hrow").first().waitFor();
    await settle(page, 800);
    small[`${t}:/stats@d1280`] = await smallText(page);
    await save(page, `${t}-d1280-stats`, false);

    await page.goto(base + "/settings/appearance");
    await page.getByRole("radiogroup", { name: "Theme" }).waitFor();
    await settle(page, 500);
    small[`${t}:/settings/appearance@d1280`] = await smallText(page);
    await save(page, `${t}-d1280-appearance`, false);

    // Phone 390x844: Stats, Settings index, Appearance
    await page.setViewportSize(SIZES.phone);
    await page.goto(base + "/stats");
    await page.getByRole("heading", { name: "Stats.", level: 1 }).waitFor();
    await settle(page, 800);
    small[`${t}:/stats@phone`] = await smallText(page);
    await save(page, `${t}-p-stats`, true);

    await page.goto(base + "/settings");
    await page.getByRole("heading", { name: "Settings.", level: 1 }).waitFor();
    await settle(page, 500);
    small[`${t}:/settings@phone`] = await smallText(page);
    await save(page, `${t}-p-settings`, true);

    await page.goto(base + "/settings/appearance");
    await page.getByRole("radiogroup", { name: "Theme" }).waitFor();
    await settle(page, 500);
    small[`${t}:/settings/appearance@phone`] = await smallText(page);
    await save(page, `${t}-p-appearance`, true);
  }

  // Signed-out Auth (/login) in all 4 themes + forced-light /site check
  const out = await browser.newContext({
    viewport: { width: 1280, height: 800 },
    reducedMotion: "reduce",
  });
  const visitor = await out.newPage();
  for (const t of ALL_THEMES) {
    await visitor.goto(base + "/login");
    await visitor.evaluate((val) => localStorage.setItem("hp-theme", val), t);
    await visitor.reload();
    await visitor.waitForLoadState("networkidle");
    await settle(visitor, 500);
    themeAttrs[`${t}:/login`] = await visitor.evaluate(
      () => document.documentElement.dataset.theme,
    );
    small[`${t}:/login@d1280`] = await smallText(visitor);
    await save(visitor, `${t}-d1280-login`, false);
  }
  await visitor.goto(base + "/site");
  await visitor.waitForLoadState("networkidle");
  await settle(visitor, 400);
  themeAttrs["glass:/site"] = await visitor.evaluate(
    () => document.documentElement.dataset.theme,
  );
  await out.close();

  // Reset theme to light on the account context before closing
  await page.evaluate(() => localStorage.setItem("hp-theme", "light"));
  await ctx.close();
  return { shots, small, themeAttrs };
}

/**
 * Full 4-theme parity audit capture (Prompt 12): captures every screen & state
 * across light, dark, black, and glass at phone (410x840), desktop (1280x800),
 * and ultra-wide (1920x1080), plus Today interactive states and forced-light /site.
 */
export async function parityShots(
  browser,
  { base, email, password, dir, prefix = "parity" },
) {
  const shots = [];
  const small = {};
  const overflow = {};
  const save = async (page, name, fullPage = false) => {
    const file = path.join(dir, `${prefix}-${name}.png`);
    await page.screenshot({ path: file, fullPage });
    shots.push(file);
  };
  const checkLayout = async (page, key) => {
    small[key] = await smallText(page);
    const ov = await page.evaluate(
      () => document.documentElement.scrollWidth > window.innerWidth,
    );
    if (ov) overflow[key] = true;
  };

  const ctx = await browser.newContext({
    viewport: { width: 410, height: 840 },
    reducedMotion: "reduce",
  });
  const page = await ctx.newPage();
  await signIn(page, base, email, password);
  await seedDesign(page);

  // Seed 2 journal entries if empty so Quiet Journal & Entry sheet render full data.
  await page.evaluate(async () => {
    const headers = {
      "X-Requested-With": "habits",
      "Content-Type": "application/json",
    };
    const existing = await fetch("/api/journal", { headers }).then((r) =>
      r.json(),
    );
    const list = Array.isArray(existing) ? existing : (existing?.entries ?? []);
    if (list.length === 0) {
      const today = new Date().toLocaleDateString("en-CA");
      await fetch("/api/journal", {
        method: "POST",
        headers,
        body: JSON.stringify({
          day: today,
          title: "River run",
          body: "Strong morning run by the river. #fitness\n- Kept a steady pace",
          mood: "great",
        }),
      });
      const y = new Date();
      y.setDate(y.getDate() - 1);
      await fetch("/api/journal", {
        method: "POST",
        headers,
        body: JSON.stringify({
          day: y.toLocaleDateString("en-CA"),
          title: "Reading before bed",
          body: "Completed all habits yesterday. *Reading before bed* helped wind down. #reading",
          mood: "good",
        }),
      });
    }
  });

  // Today Light interactive states (calendar, snap card open, create menu, edit layout)
  await page.setViewportSize({ width: 410, height: 840 });
  await page.goto(base + "/settings/appearance");
  await page.getByRole("radiogroup", { name: "Theme" }).waitFor();
  await page.locator('button[data-theme-option="light"]').click();

  await page.goto(base + "/");
  await page.locator("h1.hp-thd__month").waitFor();
  await settle(page, 600);
  await page.getByRole("button", { name: "Open calendar" }).click();
  await settle(page, 400);
  await checkLayout(page, "light:/today-calendar");
  await save(page, "light-p-today-calendar", false);
  await page.getByRole("button", { name: "Close calendar" }).click();
  await settle(page, 300);

  await page.locator(".hp-sn-h").first().click();
  await settle(page, 400);
  await checkLayout(page, "light:/today-routine-open");
  await save(page, "light-p-today-routine-open", false);

  await page.getByRole("button", { name: "Create new" }).click();
  await settle(page, 300);
  await checkLayout(page, "light:/today-create-menu");
  await save(page, "light-p-today-create-menu", false);
  await page.keyboard.press("Escape");
  await settle(page, 250);

  await page.getByRole("button", { name: "Edit layout" }).click();
  await settle(page, 350);
  await checkLayout(page, "light:/today-edit-layout");
  await save(page, "light-p-today-edit-layout", false);
  await page.getByRole("button", { name: "Done", exact: true }).click();

  for (const t of ALL_THEMES) {
    await page.setViewportSize({ width: 410, height: 840 });
    await page.goto(base + "/settings/appearance");
    await page.getByRole("radiogroup", { name: "Theme" }).waitFor();
    await page.locator(`button[data-theme-option="${t}"]`).click();
    await page.waitForFunction(
      (want) => document.documentElement.dataset.theme === want,
      t,
    );

    // Phone 410x840: Today top & habits
    await page.goto(base + "/");
    await page.locator("h1.hp-thd__month").waitFor();
    await settle(page, 600);
    await checkLayout(page, `${t}:/today@410`);
    await save(page, `${t}-p-today-top`, false);
    await page
      .locator(".hp-a-habits")
      .evaluate((el) => el.scrollIntoView({ block: "start" }));
    await settle(page, 300);
    await save(page, `${t}-p-today-habits`, false);

    // Phone 410x840: Tiles (Habits, Routines, Timeline)
    await page.goto(base + "/habits");
    await page.getByRole("heading", { name: "Tiles.", level: 1 }).waitFor();
    await settle(page, 500);
    await checkLayout(page, `${t}:/habits@410`);
    await save(page, `${t}-p-tiles-habits`, false);
    await page.getByRole("tab", { name: /^Routines/ }).click();
    await settle(page, 400);
    await save(page, `${t}-p-tiles-routines`, false);
    await page
      .locator(".hp-tv")
      .first()
      .evaluate((el) => el.scrollIntoView({ block: "start" }));
    await settle(page, 300);
    await save(page, `${t}-p-tiles-timeline`, false);

    // Phone 410x840: Journal (list, entry sheet, focus writer)
    await page.goto(base + "/journal");
    await page.locator(".hp-jt").waitFor();
    await settle(page, 500);
    await checkLayout(page, `${t}:/journal@410`);
    await save(page, `${t}-p-journal`, false);
    await page.locator(".hp-qe").first().click();
    await settle(page, 400);
    await save(page, `${t}-p-journal-entry`, false);
    await page.getByRole("button", { name: "Close" }).click();
    await settle(page, 300);
    await page.getByRole("button", { name: /New entry/i }).click();
    await settle(page, 400);
    await save(page, `${t}-p-journal-composer`, false);
    await page.getByRole("button", { name: "Cancel", exact: true }).click();
    await settle(page, 300);

    // Phone 410x840: Stats & Habit Detail
    await page.goto(base + "/stats");
    await page.getByRole("heading", { name: "Stats.", level: 1 }).waitFor();
    await settle(page, 700);
    await checkLayout(page, `${t}:/stats@410`);
    await save(page, `${t}-p-stats`, false);
    await page
      .getByRole("link", { name: /^Read 20 pages,/ })
      .first()
      .click();
    await page
      .getByRole("heading", { name: "Read 20 pages.", level: 1 })
      .waitFor();
    await settle(page, 600);
    await checkLayout(page, `${t}:/habits/[id]@410`);
    await save(page, `${t}-p-habit-detail`, false);

    // Phone 410x840: Settings & Appearance
    await page.goto(base + "/settings");
    await page.getByRole("heading", { name: "Settings.", level: 1 }).waitFor();
    await settle(page, 500);
    await checkLayout(page, `${t}:/settings@410`);
    await save(page, `${t}-p-settings`, false);
    await page.goto(base + "/settings/appearance");
    await page.getByRole("radiogroup", { name: "Theme" }).waitFor();
    await settle(page, 500);
    await checkLayout(page, `${t}:/settings/appearance@410`);
    await save(page, `${t}-p-appearance`, false);

    // Desktop 1280x800 & Ultra-wide 1920x1080: Today
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.goto(base + "/");
    await page.locator("h1.hp-thd__month").waitFor();
    await settle(page, 600);
    await checkLayout(page, `${t}:/today@1280`);
    await save(page, `${t}-d1280-today`, false);

    await page.setViewportSize({ width: 1920, height: 1080 });
    await page.goto(base + "/");
    await page.locator("h1.hp-thd__month").waitFor();
    await settle(page, 500);
    await checkLayout(page, `${t}:/today@1920`);
    await save(page, `${t}-u1920-today`, false);
  }

  // Forced-light /site while hp-theme is glass
  await page.setViewportSize({ width: 1280, height: 800 });
  await page.goto(base + "/site");
  await page.waitForLoadState("networkidle");
  await settle(page, 400);
  await checkLayout(page, "glass:/site@1280");
  await save(page, "glass-site-forced-light", false);

  await page.evaluate(() => localStorage.setItem("hp-theme", "light"));
  await ctx.close();
  return { shots, small, overflow };
}

/**
 * Settings at the three sizes: /settings and every group, the Change email
 * dialog on a computer and "Show all activity" on a phone (the handoff's
 * i-d-email and i-p-activity). Adds to [small], [theme] and [shots].
 */
export async function settingsShots(
  browser,
  { base, email, password, dir, prefix = "design" },
  { shots = [], small = {}, theme = {} } = {},
) {
  const save = async (page, name, fullPage = true) => {
    const file = path.join(dir, `${prefix}-${name}.png`);
    await page.screenshot({ path: file, fullPage });
    shots.push(file);
  };
  await seedSettings(browser, base, email, password);
  const context = await browser.newContext({
    viewport: SIZES.phone,
    reducedMotion: "reduce",
  });
  const page = await context.newPage();
  await signIn(page, base, email, password);
  await seedDesign(page);
  for (const [size, viewport] of Object.entries(SIZES)) {
    const s = size[0];
    await page.setViewportSize(viewport);
    await page.goto(base + "/settings");
    await page.getByRole("heading", { name: "Settings.", level: 1 }).waitFor();
    await settle(page, 1200);
    small[`/settings@${size}`] = await smallText(page);
    theme[`/settings@${size}`] = await themeColor(page);
    await save(page, `${s}-settings`, size === "phone");
    for (const group of SETTINGS_GROUPS) {
      await page.goto(`${base}/settings/${group}`);
      await page.locator(".hp-setcard .hp-set").first().waitFor();
      await page.waitForLoadState("networkidle");
      await settle(page, 900);
      small[`/settings/${group}@${size}`] = await smallText(page);
      theme[`/settings/${group}@${size}`] = await themeColor(page);
      await save(page, `${s}-settings_${group}`, size !== "ultra");
      if (group === "account" && size === "desktop") {
        await page.getByRole("button", { name: "Change email" }).click();
        await page.getByRole("dialog", { name: "Change email" }).waitFor();
        await settle(page, 500);
        small["/settings/account:email@desktop"] = await smallText(page);
        await save(page, "i-d-email", false);
        await page.keyboard.press("Escape");
        await settle(page, 400);
      }
      if (group === "privacy" && size === "phone") {
        await page.getByRole("button", { name: "Show all activity" }).click();
        await page.getByRole("list", { name: "All activity" }).waitFor();
        await settle(page, 500);
        small["/settings/privacy:activity@phone"] = await smallText(page);
        await save(page, "i-p-activity", false);
        await page.getByRole("button", { name: "Done", exact: true }).click();
        await settle(page, 400);
      }
    }
  }
  await context.close();
  return { shots, small, theme };
}

/**
 * The information pages (signed out) and "Page not found" (signed in: a
 * signed-out visitor is sent to the log-in page instead) at the three
 * sizes. Adds to [small], [theme] and [shots].
 */
export async function infoShots(
  browser,
  { base, email, password, dir, prefix = "design" },
  { shots = [], small = {}, theme = {} } = {},
) {
  const out = await browser.newContext({
    viewport: SIZES.phone,
    reducedMotion: "reduce",
  });
  const visitor = await out.newPage();
  const signedIn = await browser.newContext({
    viewport: SIZES.phone,
    reducedMotion: "reduce",
  });
  const member = await signedIn.newPage();
  await signIn(member, base, email, password);
  for (const [size, viewport] of Object.entries(SIZES)) {
    for (const route of ["/privacy", "/terms", "/help", "/android", "/nope"]) {
      const page = route === "/nope" ? member : visitor;
      await page.setViewportSize(viewport);
      await page.goto(base + route);
      if (route === "/nope")
        await page.getByRole("heading", { name: "Page not found" }).waitFor();
      await page.waitForLoadState("networkidle");
      await settle(page, 700);
      small[`${route}@${size}`] = await smallText(page);
      theme[`${route}@${size}`] = await themeColor(page);
      const file = path.join(
        dir,
        `${prefix}-${size[0]}-${route === "/nope" ? "not-found" : route.slice(1)}.png`,
      );
      await page.screenshot({ path: file, fullPage: route !== "/privacy" });
      shots.push(file);
    }
  }
  await out.close();
  await signedIn.close();
  return { shots, small, theme };
}

/**
 * Takes today from 60% to 100% with the progress row (Meditate, No phone,
 * then Read) in a browser that allows motion, and saves the celebration at
 * set moments after the crossing (every animation paused and set to that
 * time). Returns what it saw.
 */
export async function celebrationFrames(
  browser,
  { base, email, password, dir, prefix = "design", viewport = SIZES.phone },
) {
  const context = await browser.newContext({
    viewport,
    reducedMotion: "no-preference",
  });
  const page = await context.newPage();
  await signIn(page, base, email, password);
  await page.goto(base + "/");
  await page.locator("h1.hp-thd__month").waitFor();
  await settle(page);
  const readSlider = page.getByRole("slider", {
    name: "Read 20 pages progress",
  });
  await readSlider.waitFor();
  await page
    .getByRole("checkbox", { name: /^Meditate, / })
    .first()
    .waitFor();
  const read = {
    click: async () => {
      const full = (await readSlider.getAttribute("aria-valuetext")) === "100%";
      await readSlider.focus();
      await page.keyboard.press(full ? "PageDown" : "End");
    },
  };
  // Run again on the same account: start from below 100% again.
  if ((await readSlider.getAttribute("aria-valuetext")) === "100%") {
    await read.click();
    await page.waitForTimeout(400);
  }
  const medCheck = page.getByRole("checkbox", { name: "Meditate, not done" });
  if ((await medCheck.count()) > 0) await medCheck.click();
  const avoidBtn = page.getByRole("button", {
    name: "No phone after 11 pm, stayed clean",
    exact: true,
  });
  if (
    (await avoidBtn.count()) > 0 &&
    (await avoidBtn.getAttribute("aria-pressed")) !== "true"
  ) {
    await avoidBtn.click();
  }
  await page.waitForTimeout(400);
  // The crossing: every ScoreRing celebration animation is held and sampled.
  await read.click();
  await page.locator(".hp-cel__ring.is-live").first().waitFor();
  const playing = await page.evaluate(() => {
    const anims = document
      .getAnimations()
      .filter((a) => a.effect?.target?.closest?.(".hp-ring-wrap"));
    for (const a of anims) {
      a.pause();
      a.currentTime = 0;
    }
    window.__cel = anims;
    return anims.length;
  });
  const size = viewport.width >= 1024 ? "d" : "p";
  const header = page.locator(".hp-a-title");
  const frames = [];
  for (const ms of [100, 300, 500, 800, 1200, 1600, 2000]) {
    await page.evaluate((t) => {
      for (const a of window.__cel) a.currentTime = t;
    }, ms);
    const file = path.join(dir, `${prefix}-${size}-celebrate-${ms}ms.png`);
    await header.screenshot({ path: file });
    frames.push(file);
  }
  await page.evaluate(() => {
    for (const a of window.__cel) a.play();
  });
  await context.close();
  return { playing, frames };
}

// Run on its own: every shot and scan, printed.
if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const base = process.env.E2E_BASE_URL;
  const email = process.env.E2E_DESIGN_EMAIL;
  const password = process.env.E2E_PASSWORD;
  if (!base || !email || !password)
    throw new Error("Set E2E_BASE_URL, E2E_DESIGN_EMAIL and E2E_PASSWORD.");
  const dir = path.join(path.dirname(fileURLToPath(import.meta.url)), "shots");
  fs.mkdirSync(dir, { recursive: true });
  const channel =
    process.env.E2E_BROWSER ??
    (process.platform === "win32" ? "msedge" : "chrome");
  const browser = await chromium.launch({ channel, headless: true });
  try {
    const only = process.argv[2];
    if (only !== "celebrate") {
      const options = { base, email, password, dir };
      const result =
        only === "settings"
          ? await settingsShots(browser, options)
          : only === "info"
            ? await infoShots(browser, options)
            : only === "themes"
              ? await themeShots(browser, options)
              : only === "parity"
                ? await parityShots(browser, options)
                : await designShots(browser, options);
      for (const [where, found] of Object.entries(result.small))
        console.log(
          `${found.length ? "SMALL" : "ok   "} ${where} ${found.join(" | ")}`,
        );
      for (const [where, ov] of Object.entries(result.overflow ?? {}))
        if (ov) console.log(`OVERFLOW ${where}`);
      for (const [where, colors] of Object.entries(result.theme ?? {}))
        console.log(`theme ${where} ${colors.join(", ")}`);
    }
    if (only === undefined || only === "celebrate") {
      const cel = await celebrationFrames(browser, {
        base,
        email,
        password,
        dir,
      });
      console.log(
        `celebration: ${cel.playing} animations, ${cel.frames.length} frames`,
      );
    }
  } finally {
    await browser.close();
  }
}
