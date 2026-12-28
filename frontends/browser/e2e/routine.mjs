// A day as a routine: five collections with start times (the owner's
// prayers, Fajr to Isha) and their habits, a month of history, then Today
// in the morning and in the evening, a habit's page and Settings, on a
// desktop-sized and a phone-sized screen.
//
// Used by web.mjs (section 17b) with its own account, so the main test's
// data doesn't mix in. The browser's clock is fixed to today at 07:30 and
// 19:30 in Pakistan's time zone, so "Now" and "Next" are always the same.

import path from "node:path";
import { steady } from "./steady.mjs";

export const ROUTINE = [
  {
    name: "Fajr",
    color: "aqua",
    start_time: "05:20",
    habits: [
      ["Fajr prayer", "check", 3, "green"],
      ["Morning adhkar", "check", 2, "aqua"],
      ["Read Quran", "percent", 2, "violet"],
    ],
  },
  {
    name: "Zohr",
    color: "yellow",
    start_time: "12:05",
    habits: [
      ["Zohr prayer", "check", 3, "green"],
      ["Walk after lunch", "check", 1, "orange"],
    ],
  },
  {
    name: "Asr",
    color: "orange",
    start_time: "15:15",
    habits: [
      ["Asr prayer", "check", 3, "green"],
      ["Read 20 pages", "percent", 2, "blue"],
    ],
  },
  {
    name: "Maghrib",
    color: "magenta",
    start_time: "17:10",
    habits: [
      ["Maghrib prayer", "check", 3, "green"],
      ["Call family", "check", 1, "yellow"],
    ],
  },
  {
    name: "Isha",
    color: "violet",
    start_time: "18:40",
    habits: [
      ["Isha prayer", "check", 3, "green"],
      ["Plan tomorrow", "check", 1, "blue"],
      ["No phone after 11 pm", "avoid", 2, "red"],
    ],
  },
];

// What is logged today by the morning, and what is added by the evening.
const MORNING = { "Fajr prayer": 100, "Morning adhkar": 100, "Read Quran": 60 };
const EVENING = {
  "Read Quran": 100,
  "Zohr prayer": 100,
  "Asr prayer": 100,
  "Read 20 pages": 100,
  "Maghrib prayer": 100,
};

export const ZONE = "Asia/Karachi";

/** Today's date in Pakistan, as "YYYY-MM-DD". */
export function todayThere() {
  return new Intl.DateTimeFormat("en-CA", { timeZone: ZONE }).format(
    new Date(),
  );
}

const DESKTOP = { width: 1100, height: 900 };
const PHONE = { width: 412, height: 915 };

/**
 * Signs in as [email], fills the routine in, and saves the screenshots to
 * [dir] as `<prefix>-<name>.png`. Returns the page (still signed in, the
 * clock at 19:30) and the created habits by name, for further checks.
 */
export async function routineDay(
  browser,
  { base, email, password, dir, prefix = "routine" },
) {
  const context = await browser.newContext({
    viewport: DESKTOP,
    reducedMotion: "reduce",
    timezoneId: ZONE,
  });
  const page = await context.newPage();
  const today = todayThere();
  const at = (time) => new Date(`${today}T${time}:00+05:00`);
  await page.clock.setFixedTime(at("07:30"));

  await page.goto(base + "/login");
  const signedIn = await page.evaluate(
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
  if (!signedIn) throw new Error("routine: could not sign in");

  const habits = await page.evaluate(
    async ({ routine, today, morning }) => {
      const headers = {
        "X-Requested-With": "habits",
        "Content-Type": "application/json",
      };
      const send = async (method, url, body) => {
        const res = await fetch(url, {
          method,
          headers,
          body: JSON.stringify(body),
        });
        if (!res.ok) throw new Error(`${method} ${url}: ${res.status}`);
        return res.status === 204 ? null : res.json();
      };
      const day = (ago) => {
        const d = new Date(today + "T12:00");
        d.setDate(d.getDate() - ago);
        return d.toLocaleDateString("en-CA");
      };
      const byName = {};
      for (const group of routine) {
        const category = await send("POST", "/api/categories", {
          name: group.name,
          color: group.color,
          start_time: group.start_time,
        });
        for (const [name, kind, weight, color] of group.habits) {
          byName[name] = await send("POST", "/api/habits", {
            name,
            description: "",
            kind,
            weight,
            weekdays: 127,
            reminder_time: null,
            color,
            category_id: category.id,
            start_date: day(35),
          });
        }
      }
      // A month of history: prayers nearly always, the rest most days.
      let seed = 11;
      const rand = () =>
        (seed = (seed * 1103515245 + 12345) % 2147483648) / 2147483648;
      for (let ago = 34; ago >= 1; ago--) {
        for (const habit of Object.values(byName)) {
          const steady = habit.name.endsWith("prayer") ? 0.93 : 0.7;
          const r = rand();
          let value = null;
          if (habit.kind === "percent")
            value =
              r < steady ? [60, 80, 100, 100][Math.floor(rand() * 4)] : null;
          else if (habit.kind === "avoid")
            value = r < steady ? 100 : r < steady + 0.15 ? 0 : null;
          else value = r < steady ? 100 : null;
          if (value !== null)
            await send("PUT", `/api/entries/${habit.id}/${day(ago)}`, {
              value,
            });
        }
      }
      for (const [name, value] of Object.entries(morning))
        await send("PUT", `/api/entries/${byName[name].id}/${today}`, {
          value,
        });
      return byName;
    },
    { routine: ROUTINE, today, morning: MORNING },
  );

  const shot = async (name) => {
    await steady(page);
    await page.screenshot({
      path: path.join(dir, `${prefix}-${name}.png`),
      fullPage: true,
    });
  };
  const today_ = async () => {
    await page.goto(base + "/");
    await page.locator("h1.hp-thd__month").waitFor();
    await page.locator("[data-daily-score]").waitFor();
  };
  const both = async (name, open) => {
    await page.setViewportSize(DESKTOP);
    await open();
    await shot(`${name}-desktop`);
    await page.setViewportSize(PHONE);
    await open();
    await shot(`${name}-phone`);
    await page.setViewportSize(DESKTOP);
  };

  await both("today-morning", today_);

  await page.evaluate(
    async ({ evening, ids, today }) => {
      for (const [name, value] of Object.entries(evening)) {
        const res = await fetch(`/api/entries/${ids[name]}/${today}`, {
          method: "PUT",
          headers: {
            "X-Requested-With": "habits",
            "Content-Type": "application/json",
          },
          body: JSON.stringify({ value }),
        });
        if (!res.ok) throw new Error(`evening ${name}: ${res.status}`);
      }
    },
    {
      evening: EVENING,
      ids: Object.fromEntries(
        Object.entries(habits).map(([name, habit]) => [name, habit.id]),
      ),
      today,
    },
  );
  await page.clock.setFixedTime(at("19:30"));
  await both("today-evening", today_);

  await both("habit-page", async () => {
    await page.goto(`${base}/habits/${habits["Fajr prayer"].id}`);
    await page
      .getByRole("heading", { name: /^Fajr prayer\.?$/, level: 1 })
      .waitFor();
  });

  await both("settings", async () => {
    await page.goto(base + "/settings");
    await page.getByRole("heading", { name: "Settings.", level: 1 }).waitFor();
    await page.waitForLoadState("networkidle");
  });

  for (const group of ["account", "privacy", "data"])
    await both(`settings-${group}`, async () => {
      await page.goto(`${base}/settings/${group}`);
      // The group's first setting (the tabs on a computer, its own page with
      // a back arrow on a phone).
      await page.locator(".hp-setcard .hp-set").first().waitFor();
      await page.waitForLoadState("networkidle");
    });

  return { context, page, habits, today, at };
}
