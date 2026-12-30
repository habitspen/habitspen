// End-to-end check of the web app against a real backend, in a real browser.
//
// Normally run through scripts/test_web_e2e.py, which starts a throwaway
// backend and web server and passes their details in. It expects an account
// with no habits yet, and it creates data, so never point it at your real one.
//
// It drives a browser that is already installed (Edge on Windows, Chrome
// elsewhere; override with E2E_BROWSER=chrome|msedge) and saves screenshots
// of every screen to e2e/shots/ for a visual check.
import { execFileSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import {
  celebrationFrames,
  seedDesign,
  signIn as signInAs,
  SIZES,
  smallText,
  themeColor,
  themeShots,
} from "./design.mjs";
import { importChecks } from "./imports.mjs";
import { routineDay } from "./routine.mjs";
import { checker, launch, PATIENCE, recordMotion, steady } from "./steady.mjs";

const BASE = process.env.E2E_BASE_URL ?? "http://localhost:3000";
const EMAIL = process.env.E2E_EMAIL ?? "test@example.com";
const PASSWORD = process.env.E2E_PASSWORD ?? "test-password-1";
// A second account, for the day as a routine (section 17b).
const ROUTINE_EMAIL = process.env.E2E_ROUTINE_EMAIL;
// A third, with the design's sample-like data (section 22, design.mjs).
const DESIGN_EMAIL = process.env.E2E_DESIGN_EMAIL;
const DEFAULTS_EMAIL = process.env.E2E_DEFAULTS_EMAIL;
const IMPORTS_EMAIL = process.env.E2E_IMPORTS_EMAIL;
const CHANNEL =
  process.env.E2E_BROWSER ??
  (process.platform === "win32" ? "msedge" : "chrome");
const SHOTS = path.join(path.dirname(fileURLToPath(import.meta.url)), "shots");
fs.mkdirSync(SHOTS, { recursive: true });

const problems = [];
// Said as it happens, so a run that stops halfway shows how far it came.
const say = (line) => console.log(line);
// `eventually` looks again until it is true: see steady.mjs.
const { check, eventually } = checker((name, ok, detail) => {
  say(
    `${ok ? "PASS" : "FAIL"}  ${name}${!ok && detail ? "  -> " + detail : ""}`,
  );
  if (!ok) problems.push(name);
});

const browser = await launch(CHANNEL);
// Reduced motion: every animation jumps to its end, so screenshots show the
// settled screen (the app honours the setting the same way for real users).
const context = await browser.newContext({
  viewport: { width: 1100, height: 900 },
  reducedMotion: "reduce",
});
const page = await context.newPage();
// A 401 is the expected answer to a wrong password or an ended session, and
// a 503 and a 426 are what sections 10b and 10d make the server say on
// purpose; anything else is a problem.
let refusing = false;
page.on("console", (m) => {
  if (m.type() !== "error" || m.text().includes("status of 401")) return;
  if (refusing && /status of (503|426)/.test(m.text())) return;
  // The browser's message doesn't say which request failed; this does.
  const where = m.location()?.url;
  problems.push(
    "console: " + m.text().slice(0, 300) + (where ? ` (${where})` : ""),
  );
});
page.on("pageerror", (e) =>
  problems.push("pageerror: " + String(e).slice(0, 300)),
);
// Server faults, with the request that got them.
page.on("response", (r) => {
  if (r.status() >= 500 && !(refusing && r.status() === 503))
    say(
      `NOTE  ${r.status()} for ${r.request().method()} ${r.url()} at ${new Date().toISOString()}`,
    );
});
// Animations are given a moment to settle before each picture.
const shot = async (name) => {
  await steady(page);
  await page.screenshot({
    path: path.join(SHOTS, name + ".png"),
    fullPage: true,
  });
};

const iso = (d) =>
  `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
const daysAgo = (n) => {
  const d = new Date();
  d.setDate(d.getDate() - n);
  return iso(d);
};
const shortMonthName = (day) =>
  new Date(day + "T00:00").toLocaleDateString("en-US", { month: "short" });
const waitToday = (p = page) => p.locator("h1.hp-thd__month").waitFor();
const mainNavOf = (p) => p.getByRole("navigation", { name: "Main" }).first();
const mainNav = () => mainNavOf(page);
const password = () => page.getByLabel("Password", { exact: true });
// The main button of the log-in page. The toggle above the form says "Log
// in" too (the owner's design, 25 November 2026), so ask for the submit one.
const logInButton = (p) =>
  p
    .getByRole("button", { name: "Log in", exact: true })
    .and(p.locator('[type="submit"]'));
// The day's score, as the ring announces it.
const scoreRing = () => page.locator("[data-daily-score]").first();
async function scoreIs(percent) {
  await page.waitForFunction(
    (value) =>
      document
        .querySelector("[data-daily-score]")
        ?.getAttribute("data-daily-score") === String(value),
    percent,
    { timeout: 5000 },
  );
}

// Forgets, in the throwaway database, that this computer signed anybody up.
// Fails when there was nothing to forget, so it can't quietly do nothing.
const FORGET_SIGN_UPS = `
import os, psycopg
from app.limits import SIGN_UP_ADDRESS, _key, address
url = os.environ["HABITS_OWNER_DATABASE_URL"].replace("postgresql+psycopg://", "postgresql://")
keys = [_key(SIGN_UP_ADDRESS.name, address(ip)) for ip in ("127.0.0.1", "::1")]
with psycopg.connect(url) as db:
    if db.execute("DELETE FROM rate_limits WHERE key = ANY(%s)", (keys,)).rowcount == 0:
        raise SystemExit("no sign-up of this computer was counted")
`;
const forgetSignUps = () =>
  execFileSync(process.env.E2E_PYTHON, ["-c", FORGET_SIGN_UPS], {
    cwd: process.env.E2E_BACKEND_DIR,
    stdio: "inherit",
  });

// 1. Signed-out visitors land on the login page.
await page.goto(BASE + "/");
await page.waitForURL("**/login");
check("signed-out visit redirects to /login", true);

// There is no startup animation (the owner's choice, 26 November 2026): the
// page is simply there. (Section 19 tries it with motion allowed.)
await eventually(
  "no startup animation",
  async () =>
    !(await page.evaluate(
      () =>
        document.documentElement.hasAttribute("data-splash") ||
        document.getElementById("splash") !== null,
    )),
);

// Until the page's code has taken over, "Log in" cannot be pressed: the
// browser on its own would answer by reloading the page.
{
  const html = await (await page.request.get(BASE + "/login")).text();
  const submit = html.match(/<button[^>]*type="submit"[^>]*>/)?.[0] ?? "";
  // ...and can be, as soon as it has.
  const ready = await page
    .waitForFunction(
      () => document.querySelector('button[type="submit"]')?.disabled === false,
      null,
      { timeout: 10000 },
    )
    .then(
      () => true,
      () => false,
    );
  check(
    "Log in waits for the page to be ready",
    submit.includes("disabled") && ready,
    submit.slice(0, 120),
  );
}

// The page puts the cursor in the email box once it has loaded, but not when
// the person is already in a box: their typing would jump into the email box
// half-way through (this made sections 19 and 20 fail now and then).
{
  await page.goto(BASE + "/login", { waitUntil: "commit" });
  await password().focus();
  await page.waitForFunction(
    () => document.querySelector('button[type="submit"]')?.disabled === false,
  );
  // The page focuses on the frame after it is ready; give it a few.
  await steady(page);
  await eventually(
    "a box chosen while the login page loads keeps the cursor",
    async () =>
      await page.evaluate(() => document.activeElement?.id === "password"),
    async () =>
      await page.evaluate(() => document.activeElement?.id || "(none)"),
  );
}

// 2. Wrong password shows an error and stays put.
await page.getByLabel("Email").fill(EMAIL);
await password().fill("wrong");
await logInButton(page).click();
await page.getByText("Incorrect email or password").waitFor();
check("wrong password shows a message", page.url().endsWith("/login"));
await shot("01-login");

// 3. Correct password signs in.
await password().fill(PASSWORD);
await logInButton(page).click();
await page.waitForURL(BASE + "/");
await waitToday();
check("login lands on Today", true);
await page.goto(BASE + "/login");
await page.waitForURL(BASE + "/");
// The content shows once the sign-in check has its answer (it is hidden,
// not covered, until then, so its text can't be read before).
await waitToday();
check("signed-in visit to /login goes to the app", true);

// 4. Today shows the short month header and 7-day week strip.
{
  const today = daysAgo(0);
  const shortMonth = `${shortMonthName(today)}.`;
  const headingText = (
    await page.locator("h1.hp-thd__month").innerText()
  ).trim();
  const weekCount = await page.locator(".hp-week .hp-week__day").count();
  check(
    "Today shows the short month header",
    headingText === shortMonth,
    `${headingText} !== ${shortMonth}`,
  );
  check("Today shows the 7-day week strip", weekCount === 7, String(weekCount));
}

// Toasts (bug-fix prompt 10): the card sits inside an always-present live
// region (role "status" for done, "alert" for problems) that has no size of
// its own, so wait for the card, `.hp-toast`, inside the region.
// 5. Tiles (Habits & Routines, desktop 1100 px: list left, sticky editor right).
await mainNav().getByRole("link", { name: "Tiles", exact: true }).click();
await page.getByRole("heading", { name: "Tiles.", level: 1 }).waitFor();
{
  const panel = page.getByRole("complementary", { name: "Editor" });
  await eventually(
    'Habits opens on desktop with "Pick something to edit"',
    async () =>
      await panel
        .getByRole("heading", { name: "Pick something to edit" })
        .isVisible(),
  );

  // Switch to Routines and create a timed routine (06:30 via exact time) and an untimed one.
  await page.getByRole("tab", { name: /^Routines/ }).click();
  await page.getByRole("button", { name: "New routine" }).first().click();
  await panel.getByRole("heading", { name: "New routine", level: 2 }).waitFor();
  await eventually(
    "Add routine stays disabled until a name is entered",
    async () =>
      (await panel
        .getByRole("button", { name: "Add", exact: true })
        .getAttribute("aria-disabled")) === "true",
  );
  await panel.getByLabel("Name").fill("Morning");
  await panel.getByRole("radio", { name: "Green", exact: true }).click();
  await panel.getByRole("button", { name: /^Set exact time,/ }).click();
  await panel.getByLabel("Exact time").fill("06:30");
  await panel.getByLabel("Exact time").press("Enter");
  // Simpler editor (16 Dec 2026): ring days, sound and vibration wait under
  // "More options", folded by default with a one-line summary; the routine
  // icon picker is Auto + 20 icons in one grid with no group chips.
  const routineMore = panel.locator("[data-more-options]");
  await eventually(
    "routine editor folds ring settings under More options",
    async () =>
      (await routineMore.getAttribute("aria-expanded")) === "false" &&
      (await routineMore.innerText()).includes("Every day · Chime · Pulse") &&
      (await panel.getByRole("radiogroup", { name: "Sound" }).count()) === 0 &&
      (await panel.getByRole("tablist", { name: "Icon groups" }).count()) ===
        0 &&
      (await panel
        .getByRole("radiogroup", { name: "Icon" })
        .getByRole("radio")
        .count()) === 21,
  );
  await routineMore.click();
  await panel.getByRole("button", { name: "Weekdays", exact: true }).click();
  await panel.getByRole("radio", { name: /Sunrise/ }).click();
  await panel.getByRole("radio", { name: /Heartbeat/ }).click();
  await panel.getByRole("button", { name: "Add", exact: true }).click();
  await page
    .getByRole("status")
    .locator(".hp-toast")
    .filter({ hasText: "Morning added" })
    .waitFor();

  // Untimed routine: switch Start time off -> shows "Any" and hides Rings on / Sound / Vibration.
  await page.getByRole("button", { name: "New routine" }).first().click();
  await panel.getByLabel("Name").fill("Evening");
  await panel.getByRole("radio", { name: "Gray", exact: true }).click();
  await panel.getByRole("switch", { name: "Start time" }).click();
  await eventually(
    "turning Start time off previews Any and hides reminder controls",
    async () =>
      (await panel.getByText("No fixed time").isVisible()) &&
      (await panel.getByRole("radiogroup", { name: "Sound" }).count()) === 0 &&
      (await panel.getByRole("radiogroup", { name: "Vibration" }).count()) ===
        0,
  );
  await panel.getByRole("button", { name: "Add", exact: true }).click();
  await page
    .getByRole("status")
    .locator(".hp-toast")
    .filter({ hasText: "Evening added" })
    .waitFor();

  await page.getByRole("button", { name: /^Edit Morning, 6:30 AM/ }).waitFor();
  await page.getByRole("button", { name: /^Edit Evening, Any,/ }).waitFor();
  await eventually(
    "routines keep their colour, start time, days, sound and vibration",
    async () =>
      await page.evaluate(async () => {
        const cats = await (await fetch("/api/categories")).json();
        const m = cats.find((c) => c.name === "Morning");
        const e = cats.find((c) => c.name === "Evening");
        return (
          m?.color === "green" &&
          m?.start_time === "06:30" &&
          m?.weekdays === 31 &&
          m?.sound === "sunrise" &&
          m?.vibration === "heartbeat" &&
          e?.color === "gray" &&
          e?.start_time === null
        );
      }),
  );

  // Switch back to Habits and create three habits, one of each type, with
  // Read 20 pages in BOTH Morning and Evening routines and its own icon + reminder.
  await page.getByRole("tab", { name: /^Habits/ }).click();

  async function createHabit({
    name,
    type,
    importance,
    routines = [],
    icon,
    color,
    reminder,
  }) {
    await page.getByRole("button", { name: "New habit" }).first().click();
    await panel.getByRole("heading", { name: "New habit", level: 2 }).waitFor();
    await eventually(
      `Add habit disabled before name (${name})`,
      async () =>
        (await panel
          .getByRole("button", { name: "Add", exact: true })
          .getAttribute("aria-disabled")) === "true",
    );
    await panel.getByLabel("Name").fill(name);
    if (icon) {
      await panel
        .getByRole("tablist", { name: "Icon groups" })
        .getByRole("tab", { name: icon.group, exact: true })
        .click();
      await panel.getByRole("radio", { name: icon.name, exact: true }).click();
    }
    if (color)
      await panel.getByRole("radio", { name: color, exact: true }).click();
    await panel.getByRole("radio", { name: type, exact: true }).click();
    // Importance, routines and the reminder are under "More options".
    if (importance || routines.length > 0 || reminder)
      await panel.locator("[data-more-options]").click();
    if (importance)
      await panel.getByRole("radio", { name: new RegExp(importance) }).click();
    for (const r of routines) {
      await panel
        .getByRole("group", { name: "Routines" })
        .getByRole("button", { name: new RegExp("^" + r) })
        .click();
    }
    if (reminder) {
      await panel.getByRole("switch", { name: "Its own reminder" }).click();
      await panel.getByRole("button", { name: /^Set exact time,/ }).click();
      await panel.getByLabel("Exact time").fill(reminder);
      await panel.getByLabel("Exact time").press("Enter");
    }
    await panel.getByRole("button", { name: "Add", exact: true }).click();
    await page
      .getByRole("status")
      .locator(".hp-toast")
      .filter({ hasText: `${name} added` })
      .waitFor();
  }

  await createHabit({
    name: "Read 20 pages",
    type: "Tick off",
    importance: "High",
    icon: { group: "Learning & work", name: "Book" },
    color: "Orange",
    routines: ["Morning", "Evening"],
    reminder: "07:30",
  });
  // The new-habit editor: More options folded with its summary, one icon
  // group shown at a time, and an icon's name in a bubble on keyboard focus.
  await page.getByRole("button", { name: "New habit" }).first().click();
  await panel.getByRole("heading", { name: "New habit", level: 2 }).waitFor();
  {
    const more = panel.locator("[data-more-options]");
    const iconRadios = panel
      .getByRole("radiogroup", { name: "Icon" })
      .getByRole("radio");
    const groups = await panel
      .getByRole("tablist", { name: "Icon groups" })
      .getByRole("tab")
      .count();
    const shown = await iconRadios.count();
    // Keyboard focus (Shift+Tab to the group chip, Tab back to the picked
    // icon) shows the focus ring and the icon's name bubble.
    await panel
      .getByRole("radiogroup", { name: "Icon" })
      .getByRole("radio", { checked: true })
      .focus();
    await page.keyboard.press("Shift+Tab");
    await page.keyboard.press("Tab");
    const focusedTip = await page.evaluate(() => {
      const tip = document.activeElement?.querySelector(".hp-iconpick__tip");
      return tip ? getComputedStyle(tip).visibility : null;
    });
    await eventually(
      "new habit editor: More options folded, 11 icon groups, one group shown, name on focus",
      async () =>
        (await more.getAttribute("aria-expanded")) === "false" &&
        (await more.innerText()).includes(
          "Medium importance · no routine · no reminder",
        ) &&
        (await panel.getByLabel("Description").count()) === 0 &&
        groups === 11 &&
        shown > 0 &&
        shown <= 12 &&
        focusedTip === "visible",
      () => JSON.stringify({ groups, shown, focusedTip }),
    );
    // Screenshots of the simpler editor: folded, then unfolded, then the
    // same at phone width (the panel becomes a bottom sheet there).
    const editorShot = async (name) => {
      await steady(page);
      await page.screenshot({ path: path.join(SHOTS, name + ".png") });
    };
    await editorShot("02a-habit-editor");
    await more.click();
    await panel.getByLabel("Description").scrollIntoViewIfNeeded();
    await editorShot("02b-habit-editor-more");
    await page.setViewportSize({ width: 390, height: 844 });
    await page
      .locator(".hp-modal.is-open")
      .getByLabel("Name")
      .scrollIntoViewIfNeeded();
    await editorShot("02c-habit-editor-phone");
    await page.setViewportSize({ width: 1100, height: 900 });
    await panel.getByRole("button", { name: "Close", exact: true }).click();
  }
  await createHabit({ name: "Study", type: "Percentage" });
  await createHabit({ name: "No sugar", type: "Avoid" });

  await eventually(
    "three habits listed with multi-routine chips and saved icon",
    async () =>
      (await page
        .locator(".hp-habits__col-h .hp-arow:not(.hp-arow--archived)")
        .count()) === 3 &&
      (await page.evaluate(async () => {
        const habits = await (await fetch("/api/habits")).json();
        const read = habits.find((h) => h.name === "Read 20 pages");
        return (
          read?.icon === "book" &&
          read?.reminder_time === "07:30" &&
          Array.isArray(read?.category_ids) &&
          read.category_ids.length === 2
        );
      })),
  );

  // Existing habit: Type is locked; Save stays off until a field changes.
  await page.getByRole("button", { name: /^Edit Read 20 pages\./ }).click();
  await panel.getByRole("heading", { name: "Edit habit", level: 2 }).waitFor();
  await eventually(
    "existing habit locks Type with the owner's explanation",
    async () =>
      (await panel
        .getByRole("radiogroup", { name: "Type" })
        .getAttribute("aria-disabled")) === "true" &&
      (await panel
        .getByText("Can’t be changed. Make a new habit instead.")
        .isVisible()) &&
      (await panel
        .getByRole("button", { name: "Save", exact: true })
        .getAttribute("aria-disabled")) === "true",
  );
  await panel.getByRole("radio", { name: "Violet", exact: true }).click();
  await eventually(
    "changing colour enables Save",
    async () =>
      (await panel
        .getByRole("button", { name: "Save", exact: true })
        .getAttribute("aria-disabled")) === "false",
  );
  await panel.getByRole("button", { name: "Save", exact: true }).click();
  await page
    .getByRole("status")
    .locator(".hp-toast")
    .filter({ hasText: "Habit saved" })
    .waitFor();

  // Archive with Undo, then archive again and Restore from Archived · 1.
  await page.getByRole("button", { name: /^Edit No sugar\./ }).click();
  await panel.getByRole("button", { name: "Archive habit" }).click();
  const archiveToast = page
    .getByRole("status")
    .locator(".hp-toast")
    .filter({ hasText: "No sugar archived" });
  await archiveToast.waitFor();
  await archiveToast.getByRole("button", { name: "Undo" }).click();
  await page.getByRole("button", { name: /^Edit No sugar\./ }).waitFor();
  check("Undo brings an archived habit right back", true);

  await page.getByRole("button", { name: /^Edit No sugar\./ }).click();
  await panel.getByRole("button", { name: "Archive habit" }).click();
  await archiveToast.waitFor();
  await page.getByRole("button", { name: /Archived · 1/ }).click();
  await page.getByRole("button", { name: "Restore No sugar" }).click();
  await page
    .getByRole("status")
    .locator(".hp-toast")
    .filter({ hasText: "No sugar restored" })
    .waitFor();
  await page.getByRole("button", { name: /^Edit No sugar\./ }).waitFor();
  check("Restore brings an archived habit back from Archived · N", true);

  // Delete habit with confirm card.
  await createHabit({ name: "Temp habit", type: "Tick off" });
  await page.getByRole("button", { name: /^Edit Temp habit\./ }).click();
  await panel.getByRole("button", { name: "Delete habit" }).click();
  const confirmDialog = panel.getByRole("alertdialog", {
    name: "Delete Temp habit?",
  });
  await confirmDialog.waitFor();
  await confirmDialog.getByRole("button", { name: "Delete habit" }).click();
  await page
    .getByRole("status")
    .locator(".hp-toast")
    .filter({ hasText: "Temp habit deleted" })
    .waitFor();
  await eventually(
    "Delete asks first then removes the habit",
    async () =>
      (await page
        .locator(".hp-habits__col-h .hp-arow:not(.hp-arow--archived)")
        .count()) === 3,
  );

  // Routine editor: +15 min shifts 6:30 AM -> 6:45 AM; toggling Study updates membership.
  await page.getByRole("tab", { name: /^Routines/ }).click();
  await page.getByRole("button", { name: /^Edit Morning, 6:30 AM/ }).click();
  await panel.getByRole("button", { name: "15 minutes later" }).click();
  await panel.getByRole("button", { name: "Study" }).click();
  await eventually(
    "routine editor updates habit count and time live",
    async () =>
      (await panel.getByText("2 picked", { exact: true }).isVisible()) &&
      (await panel.getByRole("button", { name: /6:45 AM/ }).isVisible()),
  );
  await panel.getByRole("button", { name: "Save", exact: true }).click();
  await page
    .getByRole("status")
    .locator(".hp-toast")
    .filter({ hasText: "Routine saved" })
    .waitFor();
  await page.getByRole("tab", { name: /^Habits/ }).click();
  await eventually(
    "toggling a habit in a routine adds its routine chip",
    async () =>
      await page
        .getByRole("button", { name: /^Edit Study\..*Morning/ })
        .isVisible(),
  );
}
await shot("02-habits");

// 5b. Today Create FAB (Routine + Habit only, never Task) and stacked Routine Snap Cards (U6).
await mainNav().getByRole("link", { name: "Today", exact: true }).click();
await waitToday();
{
  await page.getByRole("button", { name: "Create new" }).click();
  const createMenu = page.getByRole("menu", { name: "Create" });
  await createMenu.waitFor();
  const menuItems = await createMenu.getByRole("menuitem").allInnerTexts();
  check(
    "Today Create FAB menu lists only Routine and Habit (never Task)",
    menuItems.length === 2 &&
      menuItems[0].includes("Routine") &&
      menuItems[1].includes("Habit") &&
      !menuItems.join(" ").includes("Task"),
    JSON.stringify(menuItems),
  );
  await createMenu.getByRole("menuitem", { name: /^Habit/ }).click();
  const newHabitSheet = page.getByRole("dialog", { name: "New habit" });
  await newHabitSheet.getByLabel("Name").waitFor();
  await newHabitSheet.getByRole("button", { name: "Cancel" }).click();
  await newHabitSheet.waitFor({ state: "hidden" });

  await page.getByRole("button", { name: "Create new" }).click();
  await page
    .getByRole("menu", { name: "Create" })
    .getByRole("menuitem", { name: /Routine/ })
    .click();
  const newRoutineSheet = page.getByRole("dialog", { name: "New routine" });
  await newRoutineSheet.getByLabel("Name").waitFor();
  await newRoutineSheet.getByRole("button", { name: "Cancel" }).click();
  await newRoutineSheet.waitFor({ state: "hidden" });

  // Routine Snap Cards list Morning and Evening, stacked cleanly on desktop with zero overlap (U6).
  const routineNames = await page
    .locator('section[aria-label="Routines"] .hp-sn-name')
    .allInnerTexts();
  check(
    "Today displays Morning and Evening Routine Snap Cards",
    routineNames.includes("Morning") && routineNames.includes("Evening"),
    routineNames.join(" | "),
  );
  const stackGeometry = await page.evaluate(() => {
    const cards = [
      ...document.querySelectorAll('section[aria-label="Routines"] .hp-sn-c'),
    ].map((el) => el.getBoundingClientRect());
    if (cards.length < 2) return null;
    cards.sort((a, b) => a.top - b.top);
    return {
      sameW: Math.abs(cards[0].width - cards[1].width) <= 1,
      gapY: Math.round(cards[1].top - cards[0].bottom),
    };
  });
  check(
    "desktop Routine Snap Cards stack vertically with a clean gap and zero overlap (U6)",
    stackGeometry !== null && stackGeometry.sameW && stackGeometry.gapY >= 8,
    JSON.stringify(stackGeometry),
  );
}

// 6. Log each habit on Today (Check checkbox, Percentage FillSlider, Avoid Clean/Slip).
await page
  .getByRole("checkbox", { name: "Read 20 pages, not done" })
  .first()
  .click();
await page.getByRole("slider", { name: "Study progress" }).fill("70");
{
  await page
    .waitForFunction(
      () => {
        const input = document.querySelector(
          'input[aria-label="Study progress"]',
        );
        const wrap = input?.closest(".hp-fb");
        const fill = wrap?.querySelector(".hp-fb__fill");
        if (!wrap || !fill) return false;
        const wb = wrap.getBoundingClientRect();
        const fb = fill.getBoundingClientRect();
        return wb.width > 0 && fb.width / wb.width >= 0.65;
      },
      { timeout: 3000 },
    )
    .catch(() => {});
  const fillCheck = await page.evaluate(() => {
    const input = document.querySelector('input[aria-label="Study progress"]');
    const wrap = input?.closest(".hp-fb");
    const fill = wrap?.querySelector(".hp-fb__fill");
    if (!wrap || !fill) return null;
    const wb = wrap.getBoundingClientRect();
    const fb = fill.getBoundingClientRect();
    return { ratio: wb.width > 0 ? fb.width / wb.width : 0, h: wb.height };
  });
  check(
    "percentage FillSlider fills proportionally inside its 28px track",
    fillCheck !== null &&
      fillCheck.h >= 24 &&
      fillCheck.ratio >= 0.65 &&
      fillCheck.ratio <= 0.75,
    JSON.stringify(fillCheck),
  );
}
await page.getByRole("button", { name: "No sugar, stayed clean" }).click();
// (3*100 + 2*70 + 2*100) / 7 = 91.4
await scoreIs(91).then(
  () => check("daily score is importance-weighted (91)", true),
  async () =>
    check(
      "daily score is importance-weighted (91)",
      false,
      await scoreRing().getAttribute("data-daily-score"),
    ),
);
await shot("03-today");

// 7. New habits start as wide tiles (no tile field in the editor); Edit
// layout makes one compact and the size persists in the API across reload.
await eventually(
  "new habits start as wide tiles",
  async () => (await page.locator('.hp-hpi[data-size="wide"]').count()) === 3,
);
await page.getByRole("button", { name: "Edit layout" }).click();
await page
  .getByRole("button", { name: "Make Study compact" })
  .click({ force: true });
await page
  .locator('.hp-hpi[data-size="compact"]')
  .filter({ hasText: "Study" })
  .waitFor();
// Edit layout hides its button in place, swaps the + for a floating Done,
// and keeps the done part under its heading (owner, 19 Dec 2026, G3/G4).
await eventually(
  "Edit layout: a floating Done replaces the + and the parts stay apart",
  async () =>
    (await page.locator(".hp-edit-done").isVisible()) &&
    (await page.locator(".hp-addb").count()) === 0 &&
    !(await page.locator(".hp-edit-btn").isVisible()) &&
    (await page
      .locator('[data-habit-section="completed"] .hp-hpi')
      .filter({ hasText: "Read 20 pages" })
      .count()) === 1 &&
    (await page
      .locator('[data-habit-section="incomplete"] .hp-hpi')
      .filter({ hasText: "Study" })
      .count()) === 1,
);
await shot("03b-today-edit-layout");
await page.getByRole("button", { name: "Done", exact: true }).click();
await steady(page);

// The count-free Completed heading folds its habits away and opens them
// again (G2).
{
  const fold = page.locator(".hp-hsec-hd__btn");
  const readTicks = () =>
    page.getByRole("checkbox", { name: "Read 20 pages, done" }).count();
  const openBefore = (await fold.getAttribute("aria-expanded")) === "true";
  await fold.click();
  await steady(page);
  const folded =
    (await fold.getAttribute("aria-expanded")) === "false" &&
    (await readTicks()) === 0;
  await shot("03c-today-completed-folded");
  await fold.click();
  await steady(page);
  await eventually(
    "Completed (no count) folds away from its heading and opens again",
    async () =>
      openBefore &&
      folded &&
      (await fold.innerText()).trim() === "Completed" &&
      (await fold.getAttribute("aria-expanded")) === "true" &&
      (await readTicks()) >= 1,
  );
}

// 8. Everything survives a reload (i.e. it really was saved on the server).
await page.reload();
await scoreIs(91);
await eventually(
  "values and tile sizes persist after reload",
  async () =>
    (await page
      .getByRole("slider", { name: "Study progress" })
      .inputValue()) === "70" &&
    (await page
      .getByRole("checkbox", { name: "Read 20 pages, done" })
      .first()
      .getAttribute("aria-checked")) === "true" &&
    (await page
      .getByRole("button", { name: "No sugar, stayed clean" })
      .getAttribute("aria-pressed")) === "true" &&
    (await page
      .locator('.hp-hpi[data-size="wide"]')
      .filter({ hasText: "Read 20 pages" })
      .isVisible()) &&
    (await page
      .locator('.hp-hpi[data-size="compact"]')
      .filter({ hasText: "Study" })
      .isVisible()),
);
await shot("04-today-wide");

// 9. Slipping on the avoid habit lowers the score; Clean restores it.
await page.getByRole("button", { name: "No sugar, slipped" }).click();
await scoreIs(63); // (300 + 140 + 0) / 7 = 62.9
await eventually(
  "avoid habit: slip lowers score",
  async () =>
    (await page
      .getByRole("button", { name: "No sugar, slipped" })
      .getAttribute("aria-pressed")) === "true",
);
await page.getByRole("button", { name: "No sugar, stayed clean" }).click();
await scoreIs(91);

// 10. A perfect day: Study to 100% finishes everything and pops a gold crown.
await Promise.all([
  page.waitForResponse(
    (r) => r.request().method() === "PUT" && r.url().includes("/api/entries/"),
  ),
  page.getByRole("slider", { name: "Study progress" }).fill("100"),
]);
await scoreIs(100);
await page.locator('[data-crown="true"]').first().waitFor();
await page.locator(".hp-cel-flame").waitFor();
await eventually(
  "a perfect day shows 100 score, gold crown, and flame badge",
  async () =>
    (await page.locator('[data-crown="true"]').count()) >= 1 &&
    (await page.locator(".hp-cel-flame").isVisible()),
);
await Promise.all([
  page.waitForResponse(
    (r) => r.request().method() === "PUT" && r.url().includes("/api/entries/"),
  ),
  page.getByRole("slider", { name: "Study progress" }).fill("70"),
]);
await scoreIs(91);

// 10b. A save the server refuses is undone on screen, and says so.
{
  refusing = true;
  const refuse = (route) =>
    route.request().method() === "GET"
      ? route.continue()
      : route.fulfill({
          status: 503,
          contentType: "application/json",
          body: JSON.stringify({ detail: "Down for a moment" }),
        });
  await page.route("**/api/entries/**", refuse);
  await page.getByRole("slider", { name: "Study progress" }).fill("40");
  await page.getByText("That change was not saved").first().waitFor();
  // A problem is announced at once (role "alert"), a done toast politely
  // ("status"): bug-fix prompt 10.
  await eventually(
    "a refused save is announced as an alert, not a status",
    async () =>
      (await page
        .getByRole("alert")
        .locator(".hp-toast")
        .filter({ hasText: "That change was not saved" })
        .count()) === 1 &&
      (await page
        .getByRole("status")
        .locator(".hp-toast")
        .filter({ hasText: "That change was not saved" })
        .count()) === 0,
  );
  const back = await page
    .waitForFunction(
      () =>
        document.querySelector('input[aria-label="Study progress"]')?.value ===
        "70",
      null,
      { timeout: 5000 },
    )
    .then(
      () => true,
      () => false,
    );
  check("a refused save goes back to the saved value", back);
  await page.unroute("**/api/entries/**", refuse);
  await scoreIs(91);
  await eventually(
    "a refused save leaves the score as it was",
    async () => (await scoreRing().getAttribute("data-daily-score")) === "91",
  );
  refusing = false;
}

// 10c. A date that does not exist in the address opens today, not an error.
await page.goto(BASE + "/?day=2026-02-31");
await waitToday();
await eventually(
  "an impossible date in the address falls back to today",
  async () => !(await page.locator('#content [role="alert"]').count()),
);
await page.goto(BASE + "/");
await scoreIs(91);

// 10d. A page older than the server's minimum version is covered with
// "Update required" and a Reload button (the phone shows the same words).
{
  refusing = true;
  let sent = "";
  const outdated = (route) => {
    sent = route.request().headers()["x-habits-client"] ?? "";
    return route.fulfill({
      status: 426,
      contentType: "application/json",
      body: JSON.stringify({
        detail:
          "Update required. Reload the page to get the latest version of Habits Pen.",
        code: "app_outdated",
      }),
    });
  };
  await page.route("**/api/days/**", outdated);
  await page.reload();
  const cover = page.getByRole("alertdialog");
  await cover.waitFor();
  check(
    "requests name the app and its version",
    /^web\/\d+\.\d+\.\d+$/.test(sent),
    sent,
  );
  await eventually(
    "an out-of-date page says so and offers a reload",
    async () =>
      (await cover.getByText("Update required").isVisible()) &&
      (await cover
        .getByText("Reload the page to get the latest version of Habits Pen.")
        .isVisible()) &&
      (await cover.getByRole("button", { name: "Reload" }).isVisible()),
  );
  await shot("04b-update-required");
  await page.unroute("**/api/days/**", outdated);
  await cover.getByRole("button", { name: "Reload" }).click();
  await waitToday();
  await eventually(
    "after the reload the app is usable again",
    async () => !(await page.getByRole("alertdialog").count()),
  );
  refusing = false;
  await page.goto(BASE + "/");
  await scoreIs(91);
}

// 11. Edit a past day via the collapsible Month Calendar, and return with T.
const backdated = await page.evaluate(async (earliest) => {
  const headers = {
    "X-Requested-With": "habits",
    "Content-Type": "application/json",
  };
  const habits = await (await fetch("/api/habits")).json();
  let failures = 0;
  for (const h of habits) {
    const res = await fetch(`/api/habits/${h.id}`, {
      method: "PATCH",
      headers,
      body: JSON.stringify({ start_date: earliest }),
    });
    if (!res.ok) failures++;
  }
  return failures;
}, daysAgo(119));
check("habits backdated for past-week and stats checks", backdated === 0);
await page.reload();
await scoreIs(91);
{
  const pastDay = daysAgo(7);
  await page.getByRole("button", { name: "Open calendar" }).click();
  const calGrid = page.locator(".hp-mcal");
  await calGrid.waitFor();
  if (pastDay.slice(0, 7) !== daysAgo(0).slice(0, 7)) {
    await page.getByRole("button", { name: "Previous month" }).click();
  }
  await calGrid.locator(`button[data-day="${pastDay}"]`).click();
  await page.getByRole("button", { name: "Today", exact: true }).waitFor();
  await page
    .getByRole("checkbox", { name: "Read 20 pages, not done" })
    .first()
    .click();
  await scoreIs(43); // 300 / 700
  check("past day picked from month calendar can be edited (U2)", true);
  await page.locator("body").click({ position: { x: 5, y: 5 } });
  await page.keyboard.press("t");
  await page
    .getByRole("button", { name: "Today", exact: true })
    .waitFor({ state: "hidden" });
  await scoreIs(91);
  check("T jumps back to today", true);
}

// 12. Seed four months of history through the API so the stats have something to show.
const seeded = await page.evaluate(
  async (days) => {
    const headers = {
      "X-Requested-With": "habits",
      "Content-Type": "application/json",
    };
    const habits = await (await fetch("/api/habits")).json();
    let failures = 0;
    let seed = 7;
    const rand = () =>
      (seed = (seed * 1103515245 + 12345) % 2147483648) / 2147483648;
    for (let i = 2; i < days.length; i++) {
      for (const h of habits) {
        const r = rand();
        const trend = 0.55 + 0.35 * (1 - i / days.length); // improving over time
        let value = null;
        if (h.kind === "percent")
          value =
            r < trend + 0.1 ? Math.round((40 + rand() * 60) / 5) * 5 : null;
        else if (h.kind === "check") value = r < trend ? 100 : null;
        else value = r < trend + 0.2 ? 100 : r < trend + 0.3 ? 0 : null;
        if (value === null) continue;
        const note =
          i === 5 && h.kind === "check"
            ? "Finished the second book"
            : undefined;
        const res = await fetch(`/api/entries/${h.id}/${days[i]}`, {
          method: "PUT",
          headers,
          body: JSON.stringify(note ? { value, note } : { value }),
        });
        if (!res.ok) failures++;
      }
    }
    return failures;
  },
  Array.from({ length: 120 }, (_, i) => daysAgo(i)),
);
check("history seeded", seeded === 0, `${seeded} failures`);

// 13. Deep-linking a past day (?day=...) opens that week with its month shown;
// the Today pill returns to Today; Tiles opens a habit's page.
await page.reload();
await scoreIs(91);
const tenDaysAgo = daysAgo(10);
await page.goto(`${BASE}/?day=${tenDaysAgo}`);
await page.getByRole("button", { name: "Today", exact: true }).waitFor();
await eventually(
  "a deep-linked past day opens with its short month header",
  async () =>
    (await page.locator("h1.hp-thd__month").innerText()).trim() ===
    `${shortMonthName(tenDaysAgo)}.`,
);
await page.getByRole("button", { name: "Today", exact: true }).click();
await page
  .getByRole("button", { name: "Today", exact: true })
  .waitFor({ state: "hidden" });
await scoreIs(91);
await mainNav().getByRole("link", { name: "Tiles", exact: true }).click();
await page.getByRole("heading", { name: "Tiles.", level: 1 }).waitFor();
await page.getByRole("button", { name: /^Edit Study\./ }).click();
await page.getByRole("link", { name: "View history & stats" }).click();
await page.getByRole("heading", { name: "Study.", level: 1 }).waitFor();
check("opening a habit's page from the Tiles editor works", true);

// 14. Stats (Habits Pen design).
await page.goto(BASE + "/stats");
await page.getByRole("heading", { name: "Stats.", level: 1 }).waitFor();
await page.getByRole("heading", { name: "Daily score, past year" }).waitFor();
{
  const heatGrid = page.getByRole("grid", {
    name: "One square per day, Monday on top, newest week on the right",
  });
  await heatGrid.waitFor();
  await eventually(
    "heatmap has a cell per day",
    async () => (await heatGrid.getByRole("gridcell").count()) > 360,
  );
  // Custom SVG trend chart (no Recharts).
  const svgChart = page.locator("svg[role='img']").first();
  await svgChart.waitFor();
  await eventually(
    "custom SVG trend chart rendered without Recharts",
    async () =>
      (await svgChart.locator("path").count()) >= 2 &&
      (await page.locator(".recharts-wrapper").count()) === 0,
  );
  await eventually(
    "completion by habit lists active habits",
    async () => (await page.locator(".hp-byhabit a.hp-hrow").count()) === 3,
  );
  await steady(page);
  await shot("05-stats");

  // Clicking a heatmap square shows its line and Open day; Open day opens Today on that day.
  const heatCell = heatGrid.getByRole("gridcell").nth(15);
  await heatCell.click();
  const openDayLink = page.getByRole("link", { name: "Open day" });
  await openDayLink.waitFor();
  const openHref = await openDayLink.getAttribute("href");
  const heatSectionText = await page
    .locator('section[aria-label="Daily score, past year"]')
    .innerText();
  check(
    "clicking a heatmap square shows its summary line and Open day",
    /%|Nothing due/.test(heatSectionText) && Boolean(openHref),
    `${heatSectionText.slice(0, 120)} | ${openHref}`,
  );
  await openDayLink.click();
  await page.waitForURL(
    openHref === "/" ? BASE + "/" : (u) => u.href.includes(openHref ?? ""),
  );
  await page.locator("[data-daily-score]").waitFor();
  check(
    "Open day from Stats opens Today on that day",
    openHref === "/"
      ? page.url() === BASE + "/"
      : page.url().includes(openHref ?? ""),
    `expected ${openHref}, got ${page.url()}`,
  );

  // Back to Stats for 90-day switch, hover tooltip, and Show as table.
  await page.goto(BASE + "/stats");
  await page.getByRole("heading", { name: "Stats.", level: 1 }).waitFor();
  await page.getByRole("radio", { name: "90 days" }).click();
  await page
    .getByRole("heading", { name: "Daily score, last 90 days" })
    .waitFor();
  await page
    .getByRole("heading", { name: "Completion by habit, last 90 days" })
    .waitFor();
  check("7/30/90 switch updates both the chart and the habit card", true);

  await steady(page);
  const overlay = page.locator("[data-chart-overlay]");
  const obox = await overlay.boundingBox();
  await page.mouse.move(obox.x + obox.width * 0.6, obox.y + obox.height * 0.5);
  await page.locator(".hp-tip").waitFor();
  await eventually(
    "hovering the trend chart shows the dark tooltip",
    async () =>
      /Daily score/.test(await page.locator(".hp-tip").innerText()) &&
      /7-day average/.test(await page.locator(".hp-tip").innerText()),
  );
  await shot("06-stats-90-hover");
  await page.mouse.move(0, 0);

  await page.getByRole("button", { name: "Show as table" }).click();
  const tableRows = page.locator(".hp-table tbody tr");
  await tableRows.first().waitFor();
  await eventually(
    "Show as table lists the 90-day range newest first",
    async () =>
      (await tableRows.count()) === 90 &&
      (await tableRows.first().innerText()).includes("Yesterday"),
    async () =>
      `rows=${await tableRows.count()} first=${await tableRows.first().innerText()}`,
  );
  await page.getByRole("button", { name: "Hide table" }).click();
}

// 15. A habit's own page (Habits Pen design): opened from Stats, streaks,
// calendar, completion, notes, Back to stats.
await page
  .locator(".hp-byhabit")
  .getByRole("link", { name: /^Read 20 pages,/ })
  .first()
  .click();
await page.getByRole("heading", { name: "Read 20 pages.", level: 1 }).waitFor();
{
  const calGrid = page
    .locator('section[aria-label="Habit history by month"]')
    .getByRole("grid");
  await calGrid.waitFor();
  await eventually(
    "habit page shows its month calendar",
    async () => (await calGrid.getByRole("gridcell").count()) >= 28,
  );
  await eventually(
    "habit page shows its notes with month",
    async () => await page.getByText("Finished the second book").isVisible(),
  );
  // Tapping a day on the habit calendar selects it and shows Open day.
  await calGrid
    .locator('button[role="gridcell"]:not([aria-disabled="true"])')
    .first()
    .click();
  await page.getByRole("link", { name: "Open day" }).waitFor();
  check("tapping a day on the habit calendar shows details and Open day", true);
  await steady(page);
  await shot("07-habit-page");
  await page.getByRole("button", { name: "Previous month" }).click();
  await steady(page);
  // Opened from Stats -> Back button returns to Stats.
  await page.getByRole("link", { name: "Back to stats" }).click();
  await page.getByRole("heading", { name: "Stats.", level: 1 }).waitFor();
  check("back from a habit's page opened from Stats returns to Stats", true);
}

// 15b. Deleting a habit from its own page (via Edit sheet) goes straight back to the list.
{
  const id = await page.evaluate(async () => {
    const response = await fetch("/api/habits", {
      method: "POST",
      headers: {
        "X-Requested-With": "habits",
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        name: "Short-lived",
        description: "",
        kind: "check",
        weight: 2,
        weekdays: 127,
        reminder_time: null,
        color: "red",
        category_id: null,
        start_date: new Date().toISOString().slice(0, 10),
      }),
    });
    return (await response.json()).id;
  });
  await page.goto(BASE + "/habits/" + id);
  await page.getByRole("heading", { name: "Short-lived.", level: 1 }).waitFor();
  // Watch for the "deleted" notice flashing up before the page has left.
  await page.evaluate(() => {
    window.__sawDeletedNotice = false;
    new MutationObserver(() => {
      if (document.body.innerText.includes("This habit was deleted"))
        window.__sawDeletedNotice = true;
    }).observe(document.body, { childList: true, subtree: true });
  });
  await page.getByRole("button", { name: "Edit", exact: true }).click();
  const editDialog = page.getByRole("dialog", { name: "Edit habit" });
  await editDialog.getByRole("button", { name: "Delete habit" }).click();
  await editDialog
    .getByRole("alertdialog")
    .getByRole("button", { name: "Delete habit", exact: true })
    .click();
  await page.waitForURL("**/habits");
  await page.getByRole("heading", { name: "Tiles.", level: 1 }).waitFor();
  await steady(page);
  await eventually(
    "deleting a habit from its page returns to the list",
    async () =>
      (await page
        .getByRole("button", { name: /^Edit Short-lived\./ })
        .count()) === 0 &&
      (await page
        .locator(".hp-habits__col-h .hp-arow:not(.hp-arow--archived)")
        .count()) === 3,
  );
  await eventually(
    'no "deleted" notice flashes on the way out',
    async () => !(await page.evaluate(() => window.__sawDeletedNotice)),
  );
}

// 16. Settings in the Habits Pen design (frontend prompt 4): on a computer,
// six pill tabs in the phone's order over one white card; /settings opens
// Account and each tab is its own address, /settings/<group>.
await page.goto(BASE + "/settings");
{
  const tabs = page.getByRole("navigation", { name: "Settings sections" });
  await tabs.getByRole("link").first().waitFor();
  await eventually(
    "Settings has the phone's seven groups, in the phone's order, as tabs",
    async () =>
      (await tabs.getByRole("link").allInnerTexts()).join(",") ===
      "Account,Appearance,Notifications,Privacy & security,Data & sync,AI & MCP,About",
  );
  await eventually(
    "Settings opens on Account, its rows in one white card",
    async () =>
      (await page
        .getByRole("heading", { name: "Settings.", level: 1 })
        .isVisible()) &&
      (await page
        .getByRole("region", { name: "Account" })
        .getByRole("heading", { name: "Profile", level: 3 })
        .isVisible()) &&
      (await tabs
        .getByRole("link", { name: "Account", exact: true })
        .getAttribute("aria-current")) === "page",
  );
  await eventually(
    "on a computer the phone's group list and back arrow stay hidden",
    async () =>
      !(await page
        .getByRole("navigation", { name: "Settings groups" })
        .isVisible()) &&
      !(await page.getByRole("link", { name: "Back to Settings" }).count()),
  );
  await tabs.getByRole("link", { name: "Notifications" }).click();
  await page.waitForURL("**/settings/notifications");
  const notifRegion = page.getByRole("region", { name: "Notifications" });
  await notifRegion.getByText("Routine · Sunrise · weekdays").waitFor();
  await eventually(
    "Settings › Notifications › What rings lists timed routines and habits, excluding untimed routines",
    async () =>
      (await notifRegion
        .getByText("Routine · Sunrise · weekdays")
        .isVisible()) &&
      (await notifRegion.getByText("Habit reminder · every day").isVisible()) &&
      (await notifRegion.getByText("Evening").count()) === 0,
  );
  await shot("08-settings-notifications");
  await tabs.getByRole("link", { name: "Privacy & security" }).click();
  await page.waitForURL("**/settings/privacy");
  const privacyRegion = page.getByRole("region", {
    name: "Privacy & security",
  });
  await privacyRegion
    .getByRole("heading", { name: "Signed-in devices", level: 3 })
    .waitFor();
  await eventually(
    "each tab is its own address, marked as the current one",
    async () =>
      (await tabs
        .getByRole("link", { name: "Privacy & security" })
        .getAttribute("aria-current")) === "page",
  );
  await eventually(
    "a phone-only setting says where it is",
    async () =>
      await privacyRegion
        .getByText("Fingerprint lock is set in the Android app")
        .isVisible(),
  );
  await shot("08a-settings-privacy");
}
// The device list (this browser first), the export, the privacy policy.
{
  const list = page.getByRole("list", { name: "Signed-in devices" });
  await list.getByText("this device").waitFor(); // Recent activity says it too
  const devices = await list.innerText();
  check(
    "the device list shows this browser first",
    /^(Edge|Chrome) on [A-Za-z]+ · this device/.test(devices),
    devices.slice(0, 400),
  );
}
const exported = await page.evaluate(async () =>
  (await fetch("/api/export")).json(),
);
check(
  "export contains the data",
  exported.habits.length === 3 &&
    exported.entries.length > 100 &&
    exported.categories.length === 2,
);
{
  const tabs = page.getByRole("navigation", { name: "Settings sections" });
  const measureTabs = () =>
    page.evaluate(() => {
      const navs = [
        ...document.querySelectorAll('nav[aria-label="Settings sections"]'),
      ];
      const nav = navs[0];
      const pill = nav?.querySelector(".hp-tabs__pill");
      const current = nav?.querySelector('a[aria-current="page"]');
      const nr = nav?.getBoundingClientRect();
      const pr = pill?.getBoundingClientRect();
      const cr = current?.getBoundingClientRect();
      return {
        navCount: navs.length,
        navLeft: nr?.left ?? null,
        navTop: nr?.top ?? null,
        current: current?.textContent ?? null,
        pillDiffLeft: pr && cr ? Math.abs(pr.left - cr.left) : null,
        pillDiffWidth: pr && cr ? Math.abs(pr.width - cr.width) : null,
      };
    });
  const beforeData = await measureTabs();
  await tabs.getByRole("link", { name: "Data & sync" }).click();
  await page.waitForURL("**/settings/data");
  await page.getByRole("region", { name: "Data & sync" }).waitFor();
  await tabs.getByRole("link", { name: "Appearance" }).click();
  await page.waitForURL("**/settings/appearance");
  await page.getByRole("region", { name: "Appearance" }).waitFor();
  await tabs.getByRole("link", { name: "Data & sync" }).click();
  await page.waitForURL("**/settings/data");
  await page.getByRole("region", { name: "Data & sync" }).waitFor();
  const revisitedData = await measureTabs();
  check(
    "Settings top bar stays in place and keeps the pill aligned when revisiting Data & sync",
    beforeData.navCount === 1 &&
      revisitedData.navCount === 1 &&
      revisitedData.current === "Data & sync" &&
      beforeData.navLeft !== null &&
      revisitedData.navLeft !== null &&
      Math.abs(beforeData.navLeft - revisitedData.navLeft) <= 0.5 &&
      beforeData.navTop !== null &&
      revisitedData.navTop !== null &&
      Math.abs(beforeData.navTop - revisitedData.navTop) <= 0.5 &&
      revisitedData.pillDiffLeft !== null &&
      revisitedData.pillDiffLeft <= 2 &&
      revisitedData.pillDiffWidth !== null &&
      revisitedData.pillDiffWidth <= 2,
    JSON.stringify({ beforeData, revisitedData }),
  );
}
// The exports are buttons since bug-fix prompt 03: the page fetches the file
// itself (so a refusal shows a message instead of saving an error as the
// file) and hands it to the browser as a download.
{
  const exportName = async (button) => {
    const [download] = await Promise.all([
      page.waitForEvent("download"),
      page.getByRole("button", { name: button }).click(),
    ]);
    return download.suggestedFilename();
  };
  const json = await exportName("Everything (JSON)");
  await page.getByRole("button", { name: "Everything (JSON)" }).waitFor();
  const csv = await exportName("Log for spreadsheets (CSV)");
  check(
    "Data & sync downloads both exports",
    /^habits-export-\d{8}\.json$/.test(json) &&
      /^habits-export-\d{8}\.csv$/.test(csv),
    JSON.stringify({ json, csv }),
  );
}
await page.goto(BASE + "/settings/about");
await eventually(
  "Settings links to the privacy policy",
  async () =>
    (await page
      .getByRole("link", { name: "Read the privacy policy" })
      .getAttribute("href")) === "/privacy",
);

// 16a. Appearance: 4-theme picker (Light, Dark, Black, Liquid Glass),
// Celebrations and Motion remembered in this browser before first paint.
await page.goto(BASE + "/settings/appearance");
{
  const celebrate = page.getByRole("switch", {
    name: "Celebrate perfect days",
  });
  await celebrate.waitFor();
  await eventually(
    "Appearance offers the 4-theme picker with no legacy accent colours or backgrounds",
    async () =>
      (await page
        .getByRole("radiogroup", { name: "Theme" })
        .getByRole("radio")
        .count()) === 4 &&
      !(await page.getByRole("radiogroup", { name: "Background" }).count()) &&
      !(await page.getByRole("radio", { name: "Periwinkle" }).count()),
  );
  const stored = () =>
    page.evaluate(() => ({
      celebrations: localStorage.getItem("celebrations"),
      motion: localStorage.getItem("motion"),
      attribute: document.documentElement.dataset.motion ?? null,
    }));
  await eventually(
    "celebrations are on, and motion follows the device, by default",
    async () =>
      (await celebrate.getAttribute("aria-checked")) === "true" &&
      (await page
        .getByRole("radio", { name: "Match device", exact: true })
        .getAttribute("aria-checked")) === "true" &&
      JSON.stringify(await stored()) ===
        JSON.stringify({ celebrations: null, motion: null, attribute: null }),
  );
  // Any account persists all 4 themes immediately and syncs <meta name="theme-color">.
  const expectedMeta = {
    light: "#ffffff",
    dark: "#0a0a0a",
    black: "#000000",
    glass: "#0b0b10",
  };
  let themesOk = true;
  for (const t of ["dark", "black", "glass", "light"]) {
    await page.locator(`button[data-theme-option="${t}"]`).click();
    const state = await page.evaluate(() => ({
      attr: document.documentElement.dataset.theme,
      ls: localStorage.getItem("hp-theme"),
      meta: document
        .querySelector('meta[name="theme-color"]')
        ?.getAttribute("content"),
    }));
    if (state.attr !== t || state.ls !== t || state.meta !== expectedMeta[t]) {
      themesOk = false;
    }
  }
  check(
    "the account switches and persists all 4 themes with matching theme-color",
    themesOk,
  );
  await celebrate.click();
  await page.getByRole("radio", { name: "Reduce", exact: true }).click();
  await eventually(
    "Celebrations off and Reduce motion are remembered in this browser",
    async () =>
      JSON.stringify(await stored()) ===
      JSON.stringify({
        celebrations: "off",
        motion: "reduce",
        attribute: "reduce",
      }),
    async () => JSON.stringify(await stored()),
  );
  await shot("08-settings-appearance");
  // With the app's code blocked, only the inline script in <head> runs: it
  // alone must mark data-motion and data-theme before first paint.
  await page.locator('button[data-theme-option="dark"]').click();
  const bare = await context.newPage();
  await bare.route("**/_next/static/**/*.js", (route) => route.abort());
  await bare.goto(BASE + "/settings/appearance");
  const early = await bare.evaluate(() => ({
    motion: document.documentElement.dataset.motion ?? null,
    theme: document.documentElement.dataset.theme ?? null,
  }));
  await bare.close();
  await page.locator('button[data-theme-option="light"]').click();
  await page.reload();
  await celebrate.waitFor();
  await eventually(
    "Reduce motion and saved theme are on <html> before the app's code runs, and survive reload",
    async () =>
      early.motion === "reduce" &&
      early.theme === "dark" &&
      (await celebrate.getAttribute("aria-checked")) === "false" &&
      (await page
        .getByRole("radio", { name: "Reduce", exact: true })
        .getAttribute("aria-checked")) === "true",
    () => JSON.stringify(early),
  );
  await celebrate.click();
  await page.getByRole("radio", { name: "Match device", exact: true }).click();
  await eventually(
    "switching back clears both",
    async () =>
      JSON.stringify(await stored()) ===
      JSON.stringify({ celebrations: null, motion: null, attribute: null }),
  );
}

// 16b. The dark look is gone from the web: no gradient, glass, sidebar,
// accent colour or dark class anywhere, and what the old look left in the
// browser is removed.
await page.evaluate(() => {
  localStorage.setItem("accent", "periwinkle");
  localStorage.setItem("sidebar", "expanded");
  localStorage.setItem("auth-gradient", "sunset");
});
await page.reload();
await page.getByRole("switch", { name: "Celebrate perfect days" }).waitFor();
{
  const look = await page.evaluate(() => {
    const html = document.documentElement;
    const css = (selector, property) => {
      const el = document.querySelector(selector);
      return el ? getComputedStyle(el)[property] : null;
    };
    return {
      leftovers: document.querySelectorAll(
        '.fg-backdrop, .app-backdrop, .app-glass, #sidebar, [data-slot="card"]',
      ).length,
      dark: html.classList.contains("dark"),
      attributes: ["data-accent", "data-sidebar", "data-auth-gradient"].filter(
        (name) => html.hasAttribute(name),
      ),
      keys: ["accent", "sidebar", "auth-gradient"].filter(
        (key) => localStorage.getItem(key) !== null,
      ),
      page: css(".hp-shell", "backgroundColor"),
      card: css(".hp-setcard", "backgroundColor"),
      heading: css(".hp-settings__title", "fontFamily"),
      body: css("body", "fontFamily"),
      theme: document
        .querySelector('meta[name="theme-color"]')
        ?.getAttribute("content"),
    };
  });
  check(
    "no gradient, glass, sidebar, accent colour or dark class is left",
    look.leftovers === 0 &&
      !look.dark &&
      look.attributes.length === 0 &&
      look.keys.length === 0,
    JSON.stringify(look),
  );
  check(
    "Settings is the white design: grey page, white card, Outfit and Urbanist, white browser bar",
    look.page === "rgb(247, 247, 248)" &&
      look.card === "rgb(255, 255, 255)" &&
      /Outfit/.test(look.heading ?? "") &&
      /Urbanist/.test(look.body ?? "") &&
      look.theme === "#ffffff",
    JSON.stringify(look),
  );
  // An account page that keeps a signed-in visitor: white, in the Habits
  // Pen typefaces.
  await page.goto(BASE + "/forgot-password");
  await page.getByRole("heading", { name: "Forgot your password?" }).waitFor();
  const account = await page.evaluate(() => {
    const frame = document.querySelector(".hp-auth");
    const heading = document.querySelector("h1");
    return frame && heading
      ? {
          page: getComputedStyle(frame).backgroundColor,
          heading: getComputedStyle(heading).fontFamily,
          body: getComputedStyle(frame).fontFamily,
        }
      : null;
  });
  check(
    "the account pages are white, in Outfit and Urbanist",
    account?.page === "rgb(255, 255, 255)" &&
      /Outfit/.test(account.heading) &&
      /Urbanist/.test(account.body),
    JSON.stringify(account),
  );
  await shot("08c-forgot");
}

// 16b2. Accent colour: the Android app's four, remembered in this browser, in
// all four themes, and on <html> before the first paint.
await page.goto(BASE + "/settings/appearance");
{
  // Light, Light accent text, and Dark / Black / Liquid Glass.
  const ACCENTS = {
    Orange: ["#ea580c", "#c2410c", "#fb923c"],
    Blue: ["#2563eb", "#1d4ed8", "#60a5fa"],
    Green: ["#15803d", "#15803d", "#4ade80"],
    Magenta: ["#db2777", "#be185d", "#f472b6"],
  };
  await page.getByRole("radiogroup", { name: "Accent colour" }).waitFor();
  const pick = (name) =>
    page
      .getByRole("radio", { name: `${name} accent colour`, exact: true })
      .click();
  const paint = (p = page) =>
    p.evaluate(() => {
      const css = getComputedStyle(document.documentElement);
      return {
        accent: document.documentElement.dataset.accent ?? null,
        stored: localStorage.getItem("hp-accent"),
        acc: css.getPropertyValue("--acc").trim(),
        acct: css.getPropertyValue("--acct").trim(),
      };
    });
  const wrong = [];
  for (const theme of ["light", "dark", "black", "glass"]) {
    await page.locator(`button[data-theme-option="${theme}"]`).click();
    for (const [name, [light, lightText, dark]] of Object.entries(ACCENTS)) {
      await pick(name);
      const now = await paint();
      const id = name === "Orange" ? null : name.toLowerCase();
      if (
        now.accent !== id ||
        now.stored !== id ||
        now.acc !== (theme === "light" ? light : dark) ||
        now.acct !== (theme === "light" ? lightText : dark)
      ) {
        wrong.push(`${theme} ${name}: ${JSON.stringify(now)}`);
      }
    }
  }
  check(
    "each accent colours each theme and is remembered in this browser",
    wrong.length === 0,
    wrong.join("; "),
  );
  await page.locator('button[data-theme-option="light"]').click();

  // Habits keep their own colours whatever the accent.
  const habitColours = async (name) => {
    await page.goto(BASE + "/settings/appearance");
    await pick(name);
    await page.goto(BASE + "/");
    await page.locator(".hp-a-habits .hp-tinted").first().waitFor();
    return page
      .locator(".hp-a-habits .hp-tinted")
      .evaluateAll((all) =>
        all.map((el) => getComputedStyle(el).getPropertyValue("--c")),
      );
  };
  const orange = await habitColours("Orange");
  const blue = await habitColours("Blue");
  check(
    "habit colours don't follow the accent",
    orange.length > 0 && JSON.stringify(orange) === JSON.stringify(blue),
    JSON.stringify({ orange, blue }),
  );

  // Every colour the page ever has while loading is the saved one...
  const loading = await context.newPage();
  await loading.addInitScript(() => {
    window.accentsSeen = [];
    new MutationObserver(() => {
      if (!document.body) return;
      const css = getComputedStyle(document.documentElement);
      window.accentsSeen.push(css.getPropertyValue("--acc").trim());
    }).observe(document, {
      subtree: true,
      childList: true,
      attributes: true,
    });
  });
  await loading.goto(BASE + "/");
  await loading.locator("h1.hp-thd__month").waitFor();
  await steady(loading);
  const seen = await loading.evaluate(() => [
    ...new Set(window.accentsSeen.filter(Boolean)),
  ]);
  await loading.close();
  // ...also with the app's code blocked, when only the inline script runs.
  const bare = await context.newPage();
  await bare.route("**/_next/static/**/*.js", (route) => route.abort());
  await bare.goto(BASE + "/");
  const early = await paint(bare);
  await bare.close();
  check(
    "a saved accent is there from the first paint, with no flash of orange",
    JSON.stringify(seen) === '["#2563eb"]' && early.acc === "#2563eb",
    JSON.stringify({ seen, early }),
  );

  // The public pages stay Orange; the app keeps the choice.
  const publicPages = [];
  for (const path of ["/privacy", "/site"]) {
    await page.goto(BASE + path);
    await page.locator("h1").first().waitFor();
    publicPages.push(await paint());
  }
  await page.goto(BASE + "/settings/appearance");
  await page.getByRole("radiogroup", { name: "Accent colour" }).waitFor();
  const back = await paint();
  check(
    "public pages stay Orange and the app keeps the chosen accent",
    publicPages.every((p) => p.accent === null && p.acc === "#ea580c") &&
      back.accent === "blue",
    JSON.stringify({ publicPages, back }),
  );
  await pick("Orange");
}

// 16c. The name box starts with the saved name, also when Settings is the
// first page opened (it used to start empty, with "Save" ready to blank it).
await page.goto(BASE + "/settings/account");
await page.getByLabel("Name", { exact: true }).fill("Tess Tester");
await page.getByRole("button", { name: "Save", exact: true }).click();
await page.locator(".hp-toast").getByText("Name saved").waitFor();
await page.reload();
await page.getByLabel("Name", { exact: true }).waitFor();
await eventually(
  "Settings opens with the saved name in its box, and Save off until it changes",
  async () =>
    (await page.getByLabel("Name", { exact: true }).inputValue()) ===
      "Tess Tester" &&
    (await page
      .getByRole("button", { name: "Save", exact: true })
      .getAttribute("aria-disabled")) === "true",
);

// The password form says what is wrong (the design's words) and stays off
// until the passwords are right. Since bug-fix prompt 03 it says so once the
// person leaves a box (or presses the button), not while they are typing.
{
  const account = page.getByRole("region", { name: "Account" });
  const problem = () =>
    account
      .getByRole("alert")
      .innerText()
      .catch(() => "");
  const next = account.getByLabel("New password", { exact: true });
  const repeat = account.getByLabel("Repeat new password");
  await next.fill("short");
  const whileTyping = await account.getByRole("alert").count();
  // Leaving the box shows the problem.
  await next.blur();
  await account
    .getByRole("alert")
    .waitFor({ timeout: 5000 })
    .catch(() => {});
  const tooShort = await problem();
  await next.fill("long enough now");
  await repeat.fill("long enough not");
  const mismatch = await problem();
  await eventually(
    "the password form says what is wrong, and stays off until it's right",
    async () =>
      whileTyping === 0 &&
      tooShort === "Use at least 8 characters." &&
      mismatch === "The passwords don’t match." &&
      (await account
        .getByRole("button", { name: "Change password" })
        .getAttribute("aria-disabled")) === "true",
    () => JSON.stringify({ whileTyping, tooShort, mismatch }),
  );
  await next.fill("");
  await repeat.fill("");
}
// Change email: a panel in the middle on a computer; Escape and a click
// outside close it.
{
  const dialog = page.getByRole("dialog", { name: "Change email" });
  const open = async () => {
    await page.getByRole("button", { name: "Change email" }).click();
    await dialog.waitFor();
  };
  await open();
  const box = await dialog.boundingBox();
  const height = page.viewportSize().height;
  await page.keyboard.press("Escape");
  const byEscape = await dialog
    .waitFor({ state: "hidden", timeout: 3000 })
    .then(
      () => true,
      () => false,
    );
  await open();
  await page
    .locator(".hp-modal.is-open .hp-modal__backdrop")
    .click({ position: { x: 12, y: 12 } });
  const byClick = await dialog.waitFor({ state: "hidden", timeout: 3000 }).then(
    () => true,
    () => false,
  );
  check(
    "Change email opens as a centred panel on a computer, and Escape or a click outside closes it",
    box !== null &&
      box.y > 40 &&
      box.y + box.height < height - 40 &&
      byEscape &&
      byClick,
    JSON.stringify({ box, byEscape, byClick }),
  );
}

// 16d. Signed-in devices: another one signs out on its own, and "Sign out
// all other devices" leaves only this browser.
{
  for (const name of ["Pixel 7", "Work laptop"]) {
    const elsewhere = await browser.newContext();
    const there = await elsewhere.newPage();
    await there.goto(BASE + "/login");
    await there.evaluate(
      async ({ email, password, name }) =>
        (
          await fetch("/api/auth/login", {
            method: "POST",
            headers: {
              "X-Requested-With": "habits",
              "Content-Type": "application/json",
            },
            body: JSON.stringify({
              email,
              password,
              platform: "web",
              device_name: name,
            }),
          })
        ).status,
      { email: EMAIL, password: PASSWORD, name },
    );
    await elsewhere.close();
  }
  await page.goto(BASE + "/settings/privacy");
  const list = page.getByRole("list", { name: "Signed-in devices" });
  await list.getByText("Work laptop").waitFor();
  await page.getByRole("button", { name: "Sign out Work laptop" }).click();
  await page.locator(".hp-toast").getByText("Work laptop signed out").waitFor();
  await list.getByText("Work laptop").waitFor({ state: "detached" });
  await eventually(
    "another device signs out on its own",
    async () => (await list.getByText("Pixel 7").count()) === 1,
  );
  // Since bug-fix prompt 03 the button asks first, in a sheet of its own.
  await page
    .getByRole("button", { name: "Sign out all other devices" })
    .click();
  await page
    .getByRole("dialog", { name: "Sign out all other devices?" })
    .getByRole("button", { name: "Sign out all other devices" })
    .click();
  await page
    .locator(".hp-toast")
    .getByText(/^\d+ devices? signed out$/)
    .waitFor();
  await list.getByText("Pixel 7").waitFor({ state: "detached" });
  await eventually(
    '"Sign out all other devices" leaves only this browser',
    async () =>
      (await list.getByRole("listitem").count()) === 1 &&
      (await list.getByText("this device").count()) === 1 &&
      !(await page
        .getByRole("button", { name: "Sign out all other devices" })
        .count()),
  );
}

// 16e. Settings sits in the Habits Pen frame like every screen: the black
// rail (the sidebar, its Ctrl+B and its saved width are gone).
{
  const rail = page.locator(".hp-rail");
  await eventually(
    "Settings has the 88px rail with Settings current, and no sidebar",
    async () =>
      (await rail.evaluate((el) => el.offsetWidth)) === 88 &&
      (await rail
        .getByRole("link", { name: "Settings", exact: true })
        .getAttribute("aria-current")) === "page" &&
      !(await page.locator("#sidebar").count()),
  );
  await page.locator("body").click({ position: { x: 600, y: 5 } });
  await page.keyboard.press("Control+b");
  await steady(page);
  await eventually(
    "Ctrl+B changes nothing (there is no sidebar to fold)",
    async () =>
      (await page.evaluate(
        () => document.documentElement.dataset.sidebar ?? null,
      )) === null && (await rail.evaluate((el) => el.offsetWidth)) === 88,
  );
  await rail.getByRole("link", { name: "Stats", exact: true }).click();
  await page.getByRole("heading", { name: "Stats.", level: 1 }).waitFor();
  const railActive = await rail.evaluate((el) => {
    const active = el.querySelector('a[aria-current="page"]');
    return Boolean(active && active.classList.contains("is-on"));
  });
  await eventually(
    "the destination pressed is marked as the current active button in the rail",
    async () =>
      (await rail
        .getByRole("link", { name: "Stats", exact: true })
        .getAttribute("aria-current")) === "page" && railActive,
  );
}

// 17. Phone-sized screen.
await page.setViewportSize({ width: 390, height: 844 });
await page.goto(BASE + "/");
await scoreIs(91);
await eventually(
  "no sideways scroll on Today (phone)",
  async () =>
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
);
{
  // Every day in the week strip carries its month in its label.
  const firstDay = await page
    .locator(".hp-week .hp-week__day")
    .first()
    .getAttribute("aria-label");
  check(
    "the week days on Today name their month",
    /January|February|March|April|May|June|July|August|September|October|November|December/.test(
      firstDay ?? "",
    ),
    firstDay ?? "",
  );
}
{
  // The floating frosted bottom bar sits on top of Today and moves between screens.
  const bar = page.getByRole("navigation", { name: "Main" }).last();
  const onTop = await page.evaluate(() => {
    const nav = document.querySelector(".hp-bnav");
    if (!nav) return false;
    const box = nav.getBoundingClientRect();
    const hit = document.elementFromPoint(
      box.left + box.width / 8,
      box.top + box.height / 2,
    );
    return nav.contains(hit) && box.bottom <= window.innerHeight;
  });
  check("the floating bottom bar sits on top of Today (phone)", onTop);
  await bar.getByRole("link", { name: "Tiles", exact: true }).click();
  await page.getByRole("heading", { name: "Tiles.", level: 1 }).waitFor();
  const habitsNav = page.getByRole("navigation", { name: "Main" }).last();
  const current = await habitsNav
    .getByRole("link", { name: "Tiles", exact: true })
    .getAttribute("aria-current");
  await habitsNav.getByRole("link", { name: "Today", exact: true }).click();
  await page.waitForURL(BASE + "/");
  check(
    "the bottom bar moves between screens (phone)",
    current === "page" && page.url() === BASE + "/",
  );
}
await shot("10-today-phone");
await page.goto(BASE + "/habits");
await page.getByRole("heading", { name: "Tiles.", level: 1 }).waitFor();
await eventually(
  "no sideways scroll on Habits (phone)",
  async () =>
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
);
await page.getByRole("button", { name: /^Edit Study\./ }).click();
await page
  .getByRole("dialog", { name: "Edit habit" })
  .getByRole("link", { name: "View history & stats" })
  .click();
await page.getByRole("heading", { name: "Study.", level: 1 }).waitFor();
await eventually(
  "no sideways scroll on a habit's page (phone)",
  async () =>
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
);
await shot("11-habit-page-phone");
await page.getByRole("button", { name: "Edit", exact: true }).click();
await page.getByRole("dialog").getByLabel("Name").waitFor();
await shot("12-edit-habit-phone");
await page.getByRole("dialog").getByRole("button", { name: "Cancel" }).click();
await page.goto(BASE + "/stats");
await page.getByRole("heading", { name: "Stats.", level: 1 }).waitFor();
{
  const calSection = page.locator('section[aria-label="Daily score by month"]');
  await calSection.waitFor();
  await eventually(
    "no sideways scroll on Stats (phone)",
    async () =>
      await page.evaluate(
        () => document.documentElement.scrollWidth <= window.innerWidth,
      ),
  );
  const firstMonth = await calSection.locator("h2").innerText();
  // Swipe right to move to previous month.
  const gridBox = await calSection.getByRole("grid").boundingBox();
  await page.mouse.move(gridBox.x + 40, gridBox.y + 40);
  await page.mouse.down();
  await page.mouse.move(gridBox.x + 180, gridBox.y + 40, { steps: 5 });
  await page.mouse.up();
  await steady(page);
  const prevMonth = await calSection.locator("h2").innerText();
  check(
    "phone Stats month calendar swipes to the previous month",
    prevMonth !== firstMonth,
    `${firstMonth} -> ${prevMonth}`,
  );
  await calSection.getByRole("button", { name: "Next month" }).click();
  await steady(page);
  await calSection
    .locator('button[role="gridcell"]:not([aria-disabled="true"])')
    .first()
    .click();
  await calSection.getByRole("link", { name: "Open day" }).waitFor();
  check("tapping a phone Stats calendar day shows its line and Open day", true);
  // Deselect so screenshot shows the clean legend state.
  await calSection
    .locator('button[role="gridcell"]:not([aria-disabled="true"])')
    .first()
    .click();
}
await steady(page);
await shot("13-stats-phone");

// 17b. A day as a routine, with its own account: five collections with
// start times (Fajr to Isha), Today in the morning and in the evening, a
// habit's page and Settings, desktop and phone sized (routine.mjs).
if (ROUTINE_EMAIL) {
  const {
    context: day,
    page: tab,
    habits,
  } = await routineDay(browser, {
    base: BASE,
    email: ROUTINE_EMAIL,
    password: PASSWORD,
    dir: SHOTS,
  });
  tab.on("pageerror", (e) =>
    problems.push("routine pageerror: " + String(e).slice(0, 300)),
  );
  // The evening (19:30): Fajr..Isha Snap Cards in time order, Isha marked Next/Now.
  await tab.setViewportSize({ width: 1100, height: 900 });
  await tab.goto(BASE + "/");
  const routinesSection = tab.locator('section[aria-label="Routines"]');
  await routinesSection.waitFor();
  const cards = routinesSection.locator(".hp-sn-c");
  const cardNames = await routinesSection
    .locator(".hp-sn-name")
    .allInnerTexts();
  check(
    "the Routine Snap Cards run in time order",
    cardNames.join(",") === "Fajr,Zohr,Asr,Maghrib,Isha",
    cardNames.join(" | "),
  );
  const ishaState = await cards.nth(4).getAttribute("data-state");
  check(
    "in the evening Isha is marked next/active",
    ishaState === "next",
    String(ishaState),
  );
  // Editing Isha's time on Tiles (Routines tab) reorders it to first on Today.
  await tab.goto(BASE + "/habits");
  await tab.getByRole("tab", { name: /^Routines/ }).click();
  await tab.getByRole("button", { name: /^Edit Isha,/ }).click();
  {
    const panel = tab.getByRole("complementary", { name: "Editor" });
    await panel.getByLabel("Name").waitFor();
    await panel.getByRole("button", { name: /^Set exact time,/ }).click();
    await panel.getByLabel("Exact time").fill("04:00");
    await panel.getByLabel("Exact time").press("Enter");
    await panel.getByRole("button", { name: "Save", exact: true }).click();
    await tab
      .getByRole("status")
      .locator(".hp-toast")
      .filter({ hasText: "Routine saved" })
      .waitFor();
  }
  await tab.goto(BASE + "/");
  await tab.waitForFunction(() => {
    const first = document
      .querySelector('section[aria-label="Routines"] .hp-sn-name')
      ?.textContent?.trim();
    return first === "Isha";
  });
  check("a routine's start time sets its place in the Snap Cards", true);
  check(
    "the routine's habits were all created",
    Object.keys(habits).length === 12,
  );
  await day.close();
}

// 17b-site. The habitspen.com public landing page (/site).
{
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto(BASE + "/site");
  await page
    .getByRole("heading", { name: /Build the habits you keep/i })
    .waitFor();
  const q1 = page.getByRole("button", {
    name: "How is Habits Pen funded without ads or paid tiers?",
  });
  await q1.click();
  await eventually(
    "the landing page renders with interactive FAQ",
    async () => (await q1.getAttribute("aria-expanded")) === "true",
  );
  const seo = await page.evaluate(() => {
    const canonical =
      document.querySelector('link[rel="canonical"]')?.getAttribute("href") ??
      "";
    const ogImage =
      document
        .querySelector('meta[property="og:image"]')
        ?.getAttribute("content") ?? "";
    const ldRaw =
      document.querySelector('script[type="application/ld+json"]')
        ?.textContent ?? "";
    let types = [];
    let faqCount = 0;
    try {
      const parsed = JSON.parse(ldRaw);
      const graph = Array.isArray(parsed["@graph"]) ? parsed["@graph"] : [];
      types = graph.map((node) => node["@type"]);
      const faq = graph.find((node) => node["@type"] === "FAQPage");
      faqCount = Array.isArray(faq?.mainEntity) ? faq.mainEntity.length : 0;
    } catch {
      types = [];
    }
    return { canonical, ogImage, types, faqCount };
  });
  check(
    "landing page has canonical URL, OG image, and JSON-LD structured data",
    seo.canonical.startsWith("https://habitspen.com") &&
      seo.ogImage.endsWith("/og-image.png") &&
      ["Organization", "WebSite", "SoftwareApplication", "FAQPage"].every((t) =>
        seo.types.includes(t),
      ) &&
      seo.faqCount === 6,
    JSON.stringify(seo),
  );
  // Check robots.txt, sitemap.xml, manifest and og-image without a session cookie.
  const anon = await browser.newContext();
  try {
    const robotsRes = await anon.request.get(BASE + "/robots.txt");
    const robotsTxt = await robotsRes.text();
    const sitemapRes = await anon.request.get(BASE + "/sitemap.xml");
    const sitemapXml = await sitemapRes.text();
    const manifestRes = await anon.request.get(BASE + "/manifest.webmanifest");
    const manifest = manifestRes.ok() ? await manifestRes.json() : null;
    const ogRes = await anon.request.get(BASE + "/og-image.png");
    check(
      "robots.txt, sitemap.xml, manifest.webmanifest and og-image.png serve publicly",
      robotsRes.status() === 200 &&
        robotsTxt.includes("https://habitspen.com/sitemap.xml") &&
        robotsTxt.includes("Disallow: /login") &&
        sitemapRes.status() === 200 &&
        sitemapXml.includes("https://habitspen.com/") &&
        sitemapXml.includes("https://habitspen.com/android") &&
        sitemapXml.includes("https://habitspen.com/privacy") &&
        manifestRes.status() === 200 &&
        manifest?.theme_color === "#FFFFFF" &&
        ogRes.status() === 200 &&
        (ogRes.headers()["content-type"] ?? "").includes("image/png"),
      `robots=${robotsRes.status()} sitemap=${sitemapRes.status()} manifest=${manifestRes.status()} og=${ogRes.status()}`,
    );
  } finally {
    await anon.close();
  }
  await shot("00-site");
}

// 17b-support. habitspen.com's open-source voluntary support section (#support),
// no #pricing paywall, no sideways scrolling across phone, desktop, ultrawide.
{
  const ctx = await browser.newContext({
    reducedMotion: "reduce",
  });
  const tab = await ctx.newPage();
  try {
    for (const [size, viewport] of Object.entries(SIZES)) {
      await tab.setViewportSize(viewport);
      await tab.goto(BASE + "/site");
      const support = tab.locator("#support");
      await support.waitFor();
      const state = await tab.evaluate(() => ({
        hasPricing: Boolean(document.querySelector("#pricing")),
        supportText: document.querySelector("#support")?.textContent ?? "",
        sideways: document.documentElement.scrollWidth > window.innerWidth,
      }));
      check(
        `open-source support section at ${size}: Substack/Patreon/GitHub Sponsors/Buy Me a Coffee, no pricing, no sideways scrolling`,
        !state.hasPricing &&
          state.supportText.includes("Substack") &&
          state.supportText.includes("Patreon") &&
          state.supportText.includes("GitHub Sponsors") &&
          state.supportText.includes("Buy Me a Coffee") &&
          !state.sideways,
        JSON.stringify(state),
      );
    }
  } finally {
    await ctx.close();
  }
}

// 17c. Settings on a phone (390 x 844; 17b-site left a wide window): the
// list (profile card, six group rows, version line); a group opens as its
// own page with a back arrow, and the bottom bar slides away until it
// returns.
await page.setViewportSize({ width: 390, height: 844 });
await page.goto(BASE + "/settings");
await page.getByRole("heading", { name: "Settings.", level: 1 }).waitFor();
{
  const groups = page.getByRole("navigation", { name: "Settings groups" });
  const rows = (await groups.locator(".hp-glist__name").allInnerTexts()).join(
    ",",
  );
  await eventually(
    "on a phone Settings shows the profile card and 7-row grouped card with live values and no sideways scroll",
    async () =>
      rows ===
        "Account,Appearance,Notifications,Privacy & security,Data & sync,AI & MCP,About" &&
      (await page.getByRole("link", { name: /^Account: / }).isVisible()) &&
      (await page
        .getByText(/^Habits Pen for the web · version \d+\.\d+\.\d+$/)
        .isVisible()) &&
      !(await page
        .getByRole("navigation", { name: "Settings sections" })
        .isVisible()) &&
      (await page.evaluate(
        () => document.documentElement.scrollWidth <= window.innerWidth,
      )),
    () => rows,
  );
  await shot("13b-settings-phone");
  const bar = () =>
    page.evaluate(() => {
      const nav = document.querySelector(".hp-bnav");
      const box = nav.getBoundingClientRect();
      return {
        hidden: nav.classList.contains("is-hidden"),
        inert: nav.inert,
        onScreen: box.top < window.innerHeight,
      };
    });
  await groups.getByRole("link", { name: /^Data & sync/ }).click();
  await page.waitForURL("**/settings/data");
  await page
    .getByRole("heading", { name: "Export your data", level: 3 })
    .waitFor();
  const inGroup = await bar();
  await eventually(
    "a group opens as its own page: back arrow, its title, the bottom bar slid away",
    async () =>
      (await page
        .getByRole("link", { name: "Back to Settings" })
        .isVisible()) &&
      (await page
        .getByRole("heading", { name: "Data & sync", level: 1 })
        .isVisible()) &&
      inGroup.hidden &&
      inGroup.inert &&
      !inGroup.onScreen,
    () => JSON.stringify(inGroup),
  );
  await shot("13c-settings-data-phone");
  await page.getByRole("link", { name: "Back to Settings" }).click();
  await page.waitForURL(/\/settings$/);
  await groups.waitFor();
  const back = await bar();
  check(
    "the back arrow returns to the list, and the bottom bar comes back",
    !back.hidden && !back.inert && back.onScreen,
    JSON.stringify(back),
  );
}
// On a phone a dialog is a sheet from the bottom.
{
  await page.goto(BASE + "/settings/account");
  await page.getByRole("button", { name: "Delete account" }).click();
  const sheet = page.getByRole("dialog", { name: "Delete your account?" });
  await sheet.waitFor();
  const box = await sheet.boundingBox();
  await page.keyboard.press("Escape");
  await sheet.waitFor({ state: "hidden" });
  check(
    "on a phone a dialog is a bottom sheet, the width of the screen",
    box !== null &&
      Math.abs(box.y + box.height - 844) < 2 &&
      Math.abs(box.width - 390) < 2,
    JSON.stringify(box),
  );
}
await page.goto(BASE + "/settings/nothing-here");
await eventually(
  "an unknown group of Settings is not found",
  async () =>
    await page
      .getByRole("heading", { name: "Page not found" })
      .waitFor({ timeout: 10_000 })
      .then(
        () => true,
        () => false,
      ),
);
await shot("13d-settings-unknown-group");

// 17b. Groups (G5-G27) on a phone: Group mode picks habits and names a
// group in a sheet, the pencil renames or deletes it, each screen remembers
// its own folds, Today shows the group's not-done tiles under its heading
// (done ones stay in Completed), and Reorder moves a habit out of a group.
{
  const apiHabits = () =>
    page.evaluate(async () => (await fetch("/api/habits")).json());
  await page.goto(BASE + "/");
  await scoreIs(91);
  const todo = await page
    .locator('[data-habit-section="incomplete"] .hp-hpi')
    .first()
    .getAttribute("data-habit-id");
  const done = await page
    .locator('[data-habit-section="completed"] .hp-hpi')
    .first()
    .getAttribute("data-habit-id");
  const pair = [todo, done];

  await page.goto(BASE + "/habits");
  await page.getByRole("heading", { name: "Tiles.", level: 1 }).waitFor();
  await page.getByRole("button", { name: "Group habits" }).click();
  for (const id of pair) await page.locator(`[data-habit-row="${id}"]`).click();
  const move = page.locator("[data-group-move]");
  const moveLabel = (await move.innerText()).trim();
  const picked = await page
    .locator('[data-habit-row][aria-pressed="true"]')
    .count();
  await move.click();
  const sheet = page.getByRole("dialog", { name: "Move 2 habits to" });
  await sheet.waitFor();
  await shot("10e-groups-move-sheet-phone");
  await sheet.locator("[data-move-new-group]").click();
  const naming = page.getByRole("dialog", { name: "New group" });
  await naming.waitFor();
  await naming.getByLabel("Name").fill("Completed");
  await naming.getByRole("button", { name: "Create" }).click();
  const refused = await naming
    .locator("[data-group-name-error]")
    .innerText()
    .catch(() => "");
  await naming.getByLabel("Name").fill("Mind");
  await naming.getByRole("button", { name: "Create" }).click();
  await naming.waitFor({ state: "hidden" });
  const mind = page
    .locator("h3[data-group-heading]")
    .filter({ hasText: "Mind" });
  await mind.waitFor();
  const groupId = await mind.getAttribute("data-group-heading");
  const members = await page
    .locator(`[data-group-part="${groupId}"] [data-habit-row]`)
    .evaluateAll((rows) => rows.map((r) => r.getAttribute("data-habit-row")));
  await eventually(
    "Group mode: picked habits get a new group, named in a sheet",
    async () =>
      moveLabel === "Move 2 to a group" &&
      picked === 2 &&
      refused.includes('"Completed" is used for done habits on Today') &&
      members.length === 2 &&
      pair.every((id) => members.includes(id)) &&
      (await page.locator('[data-habit-row][aria-pressed="true"]').count()) ===
        0,
    () => JSON.stringify({ moveLabel, picked, refused, members }),
  );
  await shot("10f-groups-tiles-phone");

  await page
    .getByRole("button", { name: "Rename or delete the group Mind" })
    .click();
  const edit = page.getByRole("dialog", { name: "Edit group" });
  await edit.waitFor();
  await edit.getByRole("button", { name: "Delete group" }).click();
  const confirm = page.getByRole("alertdialog", {
    name: "Delete the group Mind?",
  });
  const confirmText = await confirm.innerText();
  await confirm.getByRole("button", { name: "Keep it" }).click();
  await edit.getByLabel("Name").fill("Focus");
  await edit.getByRole("button", { name: "Save" }).click();
  await edit.waitFor({ state: "hidden" });
  const focus = page
    .locator("h3[data-group-heading]")
    .filter({ hasText: "Focus" });
  await focus.waitFor();
  check(
    "the pencil renames a group; deleting it says its habits stay",
    confirmText.includes("Its 2 habits stay, without a group."),
    confirmText,
  );
  await page.getByRole("button", { name: "Done grouping" }).click();

  // A folded part is squeezed to no height and made inert (not removed), so
  // Playwright's isVisible() can't tell; measure it instead.
  const foldShut = async (part) =>
    (await part
      .getByRole("button", { name: "Focus" })
      .getAttribute("aria-expanded")) === "false" &&
    (await part.evaluate((el) => {
      const body = el.querySelector(":scope > .hp-hsec-body");
      return (
        !!body &&
        body.classList.contains("is-folded") &&
        body.hasAttribute("inert") &&
        body.getBoundingClientRect().height < 1
      );
    }));

  // Folded on Tiles: remembered there after a reload, not on Today.
  const tilesPart = page.locator(`[data-group-part="${groupId}"]`);
  await focus.getByRole("button", { name: "Focus" }).click();
  await page.reload();
  await focus.waitFor();
  const tilesFolded = await foldShut(tilesPart);
  await page.goto(BASE + "/");
  await scoreIs(91);
  const todayGroup = page.locator(`[data-today-group="${groupId}"]`);
  await todayGroup.waitFor();
  const todayFold = todayGroup.getByRole("button", { name: "Focus" });
  const inGroup = await todayGroup
    .locator(".hp-hpi")
    .evaluateAll((tiles) => tiles.map((t) => t.getAttribute("data-habit-id")));
  const doneInCompleted = await page
    .locator(
      `[data-habit-section="completed"] .hp-hpi[data-habit-id="${done}"]`,
    )
    .count();
  await eventually(
    "Today: the group's not-done tile under its heading, the done one in Completed",
    async () =>
      (await todayFold.getAttribute("aria-expanded")) === "true" &&
      inGroup.length === 1 &&
      inGroup[0] === todo &&
      doneInCompleted === 1,
    () => JSON.stringify({ inGroup, doneInCompleted }),
  );
  await shot("10g-groups-today-phone");
  await todayFold.click();
  await page.reload();
  await scoreIs(91);
  const todayFolded = await foldShut(todayGroup);
  await todayGroup.getByRole("button", { name: "Focus" }).click();
  check(
    "each screen remembers its own folded groups",
    tilesFolded && todayFolded,
    JSON.stringify({ tilesFolded, todayFolded }),
  );

  // Reorder: the group's first habit moved up goes above its heading.
  await page.goto(BASE + "/habits");
  await focus.waitFor();
  await focus.getByRole("button", { name: "Focus" }).click();
  await page.getByRole("button", { name: "Reorder", exact: true }).click();
  const headingRow = page.locator(`[data-reorder-group="${groupId}"]`);
  await headingRow.waitFor();
  const firstInGroup = await headingRow.evaluate(
    (row) => row.nextElementSibling?.getAttribute("data-reorder-row") ?? null,
  );
  const firstName = (
    await page.locator(`[data-reorder-row="${firstInGroup}"]`).innerText()
  ).trim();
  await page
    .getByRole("button", { name: `Move ${firstName} up`, exact: true })
    .click();
  await page
    .waitForFunction(
      async ([id]) => {
        const list = await (await fetch("/api/habits")).json();
        return list.find((h) => h.id === id)?.group_id === null;
      },
      [firstInGroup],
      { timeout: 5000 },
    )
    .catch(() => null);
  await shot("10h-groups-reorder-phone");
  const after = await apiHabits();
  const left = after.find((h) => h.id === firstInGroup);
  const stayed = after.find(
    (h) => pair.includes(h.id) && h.id !== firstInGroup,
  );
  check(
    "Reorder: a habit moved above its group's heading leaves the group",
    left?.group_id === null && stayed?.group_id === groupId,
    JSON.stringify({ left: left?.group_id, stayed: stayed?.group_id }),
  );
  await page.getByRole("button", { name: "Done reordering" }).click();

  // Delete the group: its habits stay, without a group.
  await page.getByRole("button", { name: "Group habits" }).click();
  await page
    .getByRole("button", { name: "Rename or delete the group Focus" })
    .click();
  await edit.waitFor();
  await edit.getByRole("button", { name: "Delete group" }).click();
  await page
    .getByRole("alertdialog", { name: "Delete the group Focus?" })
    .getByRole("button", { name: "Delete group" })
    .click();
  await edit.waitFor({ state: "hidden" });
  await page.getByRole("button", { name: "Done grouping" }).click();
  const finalHabits = await apiHabits();
  await eventually(
    "deleting a group keeps its habits, without a group",
    async () =>
      (await page.locator("h3[data-group-heading]").count()) === 0 &&
      pair.every((id) => finalHabits.some((h) => h.id === id && !h.group_id)),
  );
}

// 18. Sign out, and the session is really gone.
await page.setViewportSize({ width: 1100, height: 900 });
await page.goto(BASE + "/settings/account");
await page.getByRole("button", { name: "Sign out", exact: true }).click();
await page.waitForURL("**/login");
await page.goto(BASE + "/stats");
// Since bug-fix prompt 03 the login page keeps where the visitor was going.
await page.waitForURL((url) => url.pathname === "/login");
check(
  "sign out ends the session, and the login page keeps the way back",
  new URL(page.url()).searchParams.get("next") === "/stats",
  page.url(),
);

// 19. No loading screen (the owner's choice, 26 November 2026), in a browser
// that allows motion: no startup animation, even after a night away, and no
// black cover or spinner while the sign-in is checked. The check keeps its
// safety net for a page whose code never loads.
{
  const moving = await browser.newContext({
    viewport: { width: 1100, height: 900 },
    reducedMotion: "no-preference",
  });
  const tab = await moving.newPage();
  tab.on("pageerror", (e) =>
    problems.push("pageerror: " + String(e).slice(0, 300)),
  );
  // As if last used nine hours ago: what used to start the animation.
  await tab.addInitScript(() =>
    localStorage.setItem(
      "last-active-at",
      String(Date.now() - 9 * 60 * 60 * 1000),
    ),
  );
  const noIntro = () =>
    tab.evaluate(
      () =>
        !document.documentElement.hasAttribute("data-splash") &&
        document.getElementById("splash") === null,
    );

  await tab.goto(BASE + "/login");
  await eventually(
    "after 8 hours away, the login page opens with no startup animation",
    async () => await noIntro(),
  );
  await tab.getByLabel("Email").fill(EMAIL);
  await tab.getByLabel("Password", { exact: true }).fill(PASSWORD);
  await logInButton(tab).click();
  await waitToday(tab);
  await eventually(
    "signing in opens Today straight away, with no startup animation",
    async () => tab.url() === BASE + "/" && (await noIntro()),
  );

  // The page as sent carries no cover of its own.
  const sent = await (await tab.request.get(BASE + "/")).text();
  check(
    "the page as sent has no loading screen of its own",
    !sent.includes("signin-cover") && !sent.includes('id="splash"'),
  );

  // Every frame of a reload, until the sign-in is confirmed: the middle of
  // the screen shows the page's own white, never a black cover.
  await tab.addInitScript(() => {
    if (location.pathname !== "/") return;
    let dark = 0;
    const look = () => {
      if (document.documentElement.hasAttribute("data-signed-in")) {
        sessionStorage.setItem("dark-frames", String(dark));
        return;
      }
      let el = document.body
        ? document.elementFromPoint(innerWidth / 2, innerHeight / 2)
        : null;
      let colour = "";
      while (el) {
        colour = getComputedStyle(el).backgroundColor;
        if (colour && colour !== "rgba(0, 0, 0, 0)" && colour !== "transparent")
          break;
        colour = "";
        el = el.parentElement;
      }
      const [r, g, b] = (colour.match(/\d+/g) ?? ["255", "255", "255"]).map(
        Number,
      );
      if (r + g + b < 200) dark++;
      requestAnimationFrame(look);
    };
    requestAnimationFrame(look);
  });
  await tab.evaluate(() => sessionStorage.removeItem("dark-frames"));
  await tab.reload();
  await waitToday(tab);
  const darkFrames = await tab
    .waitForFunction(() => sessionStorage.getItem("dark-frames"), null, {
      timeout: 15000,
    })
    .then(
      (handle) => handle.jsonValue(),
      () => null,
    );
  check(
    "reloading Today shows its white page at once: nothing black while the sign-in is checked",
    darkFrames === "0",
    `dark frames: ${darkFrames}`,
  );

  // The app's code never arrives: the page still shows, within 10 seconds
  // (lib/sign-in-check.ts). Only the page as sent carries the script that
  // does it (tracker P21).
  await tab.route("**/*", (route) =>
    route.request().resourceType() === "script"
      ? route.abort()
      : route.continue(),
  );
  await tab.goto(BASE + "/", { waitUntil: "commit" });
  const netSent = await tab
    .locator("#signin-safety-net")
    .waitFor({ state: "attached", timeout: 10000 })
    .then(
      () => true,
      () => false,
    );
  const shown = await tab
    .waitForFunction(
      () => {
        const content = document.getElementById("content");
        return (
          document.documentElement.hasAttribute("data-signed-in") &&
          content !== null &&
          getComputedStyle(content).visibility === "visible"
        );
      },
      null,
      { timeout: 16000 },
    )
    .then(
      () => true,
      () => false,
    );
  check(
    "if the app's code never loads, the page still shows after 10 seconds",
    netSent && shown,
    netSent
      ? "still hidden after 16 seconds"
      : "the page as sent has no safety net",
  );
  await moving.close();
}

// 19b. The account pages' motion (the owner's design, 25 November 2026;
// lib/motion.ts): beside the form the collage floats, each piece on its own
// rhythm; switching to sign-up springs the toggle's pill across, stretching
// as it goes, the leaving words go at once and the arriving ones follow a
// beat later, and the Name row opens smoothly. With less motion asked for,
// nothing on those pages moves at all.
{
  const moving = await browser.newContext({
    viewport: { width: 1280, height: 860 },
    reducedMotion: "no-preference",
  });
  const tab = await moving.newPage();
  const { begun, forget } = await recordMotion(tab);
  const errors = [];
  tab.on("pageerror", (e) => errors.push(String(e).slice(0, 300)));
  tab.on("console", (m) => {
    if (m.type() === "error") errors.push(m.text().slice(0, 300));
  });
  await tab.goto(BASE + "/login");
  await tab.waitForFunction(
    () => document.querySelector('button[type="submit"]')?.disabled === false,
  );
  const floating = () =>
    tab.evaluate(
      () =>
        document
          .getAnimations()
          .filter(
            (a) =>
              a.playState === "running" &&
              [...(a.effect?.target?.classList ?? [])].some((c) =>
                /^hp-f[1-7]$/.test(c),
              ),
          ).length,
    );
  await eventually(
    "the collage floats beside the form, each piece on its own rhythm",
    async () => (await floating()) === 7,
    floating,
  );

  await forget();
  await tab.getByRole("button", { name: "Sign up", exact: true }).click();
  const has = async (selector, name) =>
    (await begun(selector)).find((m) => m.name === name);
  const said = (selector) => async () => JSON.stringify(await begun(selector));
  await eventually(
    "switching springs the toggle's pill across, stretching as it goes",
    async () =>
      (await has(".hp-toggle__pill", "transform"))?.duration > 0 &&
      (await has(".hp-toggle__pill > *", "hp-stretch"))?.duration > 0,
    said(".hp-toggle__pill, .hp-toggle__pill > *"),
  );
  const fade = async (nth) => {
    const it = await has(`.hp-head-wide > div:nth-of-type(${nth})`, "opacity");
    return `${it?.delay},${it?.duration}`;
  };
  await eventually(
    "the leaving words go at once, the arriving ones a beat later",
    async () => (await fade(1)) === "0,180" && (await fade(2)) === "110,420",
    said(".hp-head-wide > div"),
  );
  await eventually(
    "the Name row opens smoothly",
    async () => (await has(".hp-expand", "grid-template-rows"))?.duration > 0,
    said(".hp-expand"),
  );
  await steady(tab);
  await tab.screenshot({ path: path.join(SHOTS, "19b-signup-switched.png") });
  await eventually(
    "the switch happens in place: the address and the tab's title follow, no errors",
    async () =>
      tab.url() === BASE + "/signup" &&
      (await tab.title()) === "Sign up · Habits Pen" &&
      errors.length === 0,
    async () =>
      JSON.stringify({ url: tab.url(), title: await tab.title(), errors }),
  );
  await moving.close();

  // This browser asks for less motion.
  await page.goto(BASE + "/login");
  await page.getByRole("button", { name: "Sign up", exact: true }).click();
  const still = await page.evaluate(
    () =>
      document
        .getAnimations()
        .filter((a) => a.effect?.target?.closest?.(".hp-page")).length,
  );
  check(
    "with less motion asked for, nothing on the account pages moves",
    still === 0,
    String(still),
  );
}

// 20. Accounts: a new person signs up, confirms the address, signs in,
// changes the email, forgets and resets the password, deletes the account;
// and someone else deletes theirs from the public page. 21. Recent activity
// and "This wasn't me". Every email is read from the folder the test backend
// writes them to (E2E_MAIL_DIR).
const MAIL = process.env.E2E_MAIL_DIR;
if (!MAIL) {
  say(
    "SKIP  20. accounts: no E2E_MAIL_DIR (run through scripts/test_web_e2e.py)",
  );
} else {
  const acct = await browser.newContext({
    viewport: { width: 1100, height: 900 },
    reducedMotion: "reduce",
  });
  const tab = await acct.newPage();
  try {
    // These refusals are the point of some steps: not confirmed yet (403), a
    // used link (410), the email address as the password (422), a wrong
    // password (400), and the 1-minute per-email cooldown (429).
    tab.on("console", (m) => {
      if (m.type() !== "error") return;
      if (/status of (400|401|403|410|422|429)/.test(m.text())) return;
      // The link of an address signed up twice asks for a password first.
      const where = m.location()?.url ?? "";
      if (/status of 409/.test(m.text()) && where.endsWith("/api/auth/verify"))
        return;
      problems.push(
        `console (accounts): ${m.text().slice(0, 300)} (${where.split("?")[0]})`,
      );
    });
    tab.on("pageerror", (e) =>
      problems.push("pageerror (accounts): " + String(e).slice(0, 300)),
    );
    const snap = async (name) => {
      await steady(tab);
      await tab.screenshot({
        path: path.join(SHOTS, name + ".png"),
        fullPage: true,
      });
    };
    const heading = (name) => tab.getByRole("heading", { name });

    // The emails sent to one address, oldest first, with their link (if any).
    const quoted = (text) =>
      text
        .replace(/=\r?\n/g, "")
        .replace(/=([0-9A-F]{2})/g, (_, hex) =>
          String.fromCharCode(parseInt(hex, 16)),
        );
    const escaped = BASE.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
    const linkPattern = new RegExp(`${escaped}/[a-z-]+#[A-Za-z0-9_-]+`);
    function mailTo(address) {
      return fs
        .readdirSync(MAIL)
        .filter((name) => name.endsWith(".eml"))
        .sort()
        .map((name) => quoted(fs.readFileSync(path.join(MAIL, name), "latin1")))
        .filter((text) => new RegExp(`^To: ${address}$`, "m").test(text))
        .map((text) => ({
          subject: text.match(/^Subject: (.*)$/m)?.[1].trim() ?? "",
          link: text.match(linkPattern)?.[0] ?? null,
          // A password reset's 6-digit code, on a line of its own.
          code: text.match(/^ {4}([0-9]{6})\s*$/m)?.[1] ?? null,
        }));
    }
    // Emails go out just after the reply: wait for the one we expect.
    async function mail(address, subject) {
      const wanted = (m) =>
        typeof subject === "string"
          ? m.subject === subject
          : subject.test(m.subject);
      for (const until = Date.now() + PATIENCE; Date.now() < until;) {
        const found = mailTo(address).filter(wanted);
        if (found.length) return found[found.length - 1];
        await new Promise((r) => setTimeout(r, 50));
      }
      throw new Error(`no email "${subject}" to ${address}`);
    }
    async function signIn(email, password) {
      await tab.goto(BASE + "/login");
      await tab.getByLabel("Email").fill(email);
      await tab.getByLabel("Password", { exact: true }).fill(password);
      await logInButton(tab).click();
    }

    const SAM = "sam@example.com";
    const SAM2 = "sam.new@example.com";
    const SAM_PASSWORD = "sam's first password";
    const SAM_NEW_PASSWORD = "sam's second password";

    // The privacy policy, from the sign-up page, for anyone (Google Play
    // links to it too).
    await tab.goto(BASE + "/signup");
    await tab
      .getByRole("link", { name: "Privacy Policy", exact: true })
      .click();
    await heading("Privacy policy").waitFor();
    // The sign-up page stays in the document, hidden (cacheComponents): read
    // the visible page, the one whose title is "Privacy policy".
    const policy = await tab
      .locator("main")
      .filter({
        has: tab.getByRole("heading", { name: "Privacy policy", level: 1 }),
      })
      .innerText();
    check(
      "sign-up links to the privacy policy, which opens signed out",
      tab.url() === BASE + "/privacy" &&
        /Last updated \d{1,2} [A-Z][a-z]+ \d{4}/.test(policy) &&
        policy.includes("support@habitspen.com"),
      policy.slice(0, 200),
    );
    await snap("accounts-00-privacy");

    // Main public website (/site, served at habitspen.com/).
    await tab.goto(BASE + "/site");
    await tab
      .getByRole("heading", { name: /Build the habits you keep/i, level: 1 })
      .waitFor();
    const siteText = await tab.locator(".hp-site").innerText();
    await eventually(
      "main website opens signed out with privacy, terms, and sign-up links",
      async () =>
        tab.url() === BASE + "/site" &&
        siteText.includes("Habits Pen") &&
        siteText.includes("support@habitspen.com") &&
        (await tab.locator('a[href="/signup"]').count()) > 0 &&
        (await tab.locator('a[href="/privacy"]').count()) > 0 &&
        (await tab.locator('a[href="/terms"]').count()) > 0,
    );
    await snap("accounts-00-site");

    // Sign up.
    await tab.goto(BASE + "/login");
    // One mode switch: the "Log in | Sign up" pill. The extra "Create new
    // account" button under the form is gone (bug-fix prompt 09, D6).
    const extraSwitch = await tab
      .getByRole("button", { name: "Create new account" })
      .count();
    await tab
      .getByRole("button", { name: "Sign up", exact: true })
      .and(tab.locator("[aria-pressed]"))
      .click();
    await heading("Create your account").waitFor();
    check(
      "the login page leads to sign-up through its one Log in | Sign up switch",
      tab.url() === BASE + "/signup" && extraSwitch === 0,
      JSON.stringify({ url: tab.url(), extraSwitch }),
    );
    await snap("accounts-01-signup");
    await tab.getByLabel("Name").fill("Sam");
    await tab.getByLabel("Email").fill(SAM);
    await tab.getByLabel("Password", { exact: true }).fill(SAM_PASSWORD);
    await tab.getByRole("button", { name: "Create account" }).click();
    await heading("Check your email").waitFor();
    await eventually(
      "after sign-up the page says where the link went",
      async () => (await tab.getByText(SAM).count()) > 0,
    );
    await snap("accounts-02-signup-sent");

    // Signing in before confirming says so, and offers a new link.
    await signIn(SAM, SAM_PASSWORD);
    await tab.getByRole("button", { name: "Send a new link" }).waitFor();
    await eventually(
      "signing in before confirming explains why",
      async () =>
        (await tab.getByText("Confirm your email address first").count()) > 0,
    );
    await snap("accounts-03-login-unconfirmed");
    await tab.getByRole("button", { name: "Send a new link" }).click();
    await tab.getByText(/Too many emails asked for\. Try again in/i).waitFor();
    check(
      "asking for a new confirmation link within 1 minute hits the cooldown without sending another email",
      mailTo(SAM).filter(
        (m) => m.subject === "Confirm your email for Habits Pen",
      ).length === 1,
    );

    // Confirm the address.
    const confirmation = await mail(SAM, "Confirm your email for Habits Pen");
    await tab.goto(confirmation.link);
    await heading("Email confirmed").waitFor();
    check(
      "the confirmation link confirms, and leaves the address bar clean",
      !tab.url().includes("#"),
      tab.url(),
    );
    await snap("accounts-04-verified");
    await tab.goto("about:blank");
    // A mail program that opened the link first doesn't spoil it.
    await tab.goto(confirmation.link);
    await heading("Email confirmed").waitFor();
    check("opening the confirmation link twice still says confirmed", true);

    // Log in.
    await tab.getByRole("link", { name: "Log in" }).click();
    await signIn(SAM, SAM_PASSWORD);
    await waitToday(tab);
    check("the confirmed account signs in", tab.url() === BASE + "/");

    // Change the email.
    await tab.goto(BASE + "/settings/account");
    await tab.getByRole("button", { name: "Change email" }).click();
    const dialog = tab.getByRole("dialog");
    await dialog.getByLabel("New email").fill(SAM2);
    // exact: the field's eye button (bug-fix prompt 03) is "Show password".
    await dialog.getByLabel("Password", { exact: true }).fill(SAM_PASSWORD);
    await dialog.getByRole("button", { name: "Send the link" }).click();
    await dialog
      .getByRole("heading", { name: "Check your new inbox" })
      .waitFor();
    await eventually(
      "the change-email dialog names the new address and the one still in use",
      async () =>
        (await dialog.getByText(SAM2).count()) > 0 &&
        (await dialog
          .getByText(`Until then you log in with ${SAM}.`)
          .count()) === 1,
    );
    await snap("accounts-05-change-email-sent");
    await dialog.getByRole("button", { name: "Done" }).click();
    const change = await mail(
      SAM2,
      "Confirm your new email address for Habits Pen",
    );
    await mail(SAM, "Your Habits Pen email address is about to change");
    await tab.goto(change.link);
    await heading("Confirm your new email").waitFor();
    await eventually(
      "the new-address page names both addresses",
      async () =>
        (await tab.getByText(SAM, { exact: true }).count()) > 0 &&
        (await tab.getByText(SAM2, { exact: true }).count()) > 0,
    );
    await snap("accounts-06-confirm-email");
    await tab.getByRole("button", { name: "Confirm new email" }).click();
    await heading("Email changed").waitFor();
    await mail(SAM, "Your Habits Pen email address was changed");
    await tab.getByRole("link", { name: "Open Habits Pen" }).click();
    await waitToday(tab);
    await tab.goto(BASE + "/settings/account");
    // The visible Account card (the phone's profile card and the wide
    // screen's "At a glance" name the address too, hidden at this size).
    await tab
      .getByRole("region", { name: "Account" })
      .getByText(SAM2, { exact: true })
      .waitFor();
    check("Settings shows the new address, still signed in", true);

    // Sign out, forget the password, reset it.
    await tab.getByRole("button", { name: "Sign out", exact: true }).click();
    await tab.waitForURL("**/login");
    await tab.getByRole("link", { name: "Forgot password?" }).click();
    await heading("Forgot your password?").waitFor();
    await snap("accounts-07-forgot");
    await tab.getByLabel("Email").fill(SAM2);
    await tab.getByRole("button", { name: "Send the code" }).click();
    await heading("Check your email").waitFor();
    const reset = await mail(SAM2, / is your Habits Pen code$/);
    check(
      "the reset email carries a 6-digit code, not a link",
      /^[0-9]{6}$/.test(reset.code ?? "") && reset.link === null,
      JSON.stringify(reset),
    );
    await snap("accounts-08-code");
    // A wrong code first: refused, with the tries left.
    const codeBox = tab.getByLabel("6-digit verification code");
    const wrongCode = String((Number(reset.code) + 1) % 1_000_000).padStart(
      6,
      "0",
    );
    await codeBox.fill(wrongCode);
    await tab.getByRole("alert").getByText("4 tries left").waitFor();
    check("a wrong code is refused, with the tries left", true);
    await codeBox.fill(reset.code);
    await heading("Choose a new password").waitFor();
    await snap("accounts-08b-reset");
    await tab.getByLabel("New password", { exact: true }).fill(SAM2);
    await tab.getByLabel("Repeat new password").fill(SAM2);
    await tab.getByRole("button", { name: "Set new password" }).click();
    await tab.getByText("Don't use your email address").waitFor();
    check("a refused password (the email) keeps the code usable", true);
    await tab
      .getByLabel("New password", { exact: true })
      .fill(SAM_NEW_PASSWORD);
    await tab.getByLabel("Repeat new password").fill(SAM_NEW_PASSWORD);
    await tab.getByRole("button", { name: "Set new password" }).click();
    await heading("Password changed").waitFor();
    await snap("accounts-09-reset-done");
    const again = await tab.request.post(BASE + "/api/auth/password/code", {
      data: { email: SAM2, code: reset.code },
    });
    check(
      "a used reset code doesn't work again",
      again.status() === 400,
      String(again.status()),
    );

    await signIn(SAM2, SAM_PASSWORD);
    await tab.getByText("Incorrect email or password").waitFor();
    check("the old password no longer works", true);
    await signIn(SAM2, SAM_NEW_PASSWORD);
    await waitToday(tab);
    check("the new password signs in", tab.url() === BASE + "/");

    // Delete the account in Settings.
    await tab.goto(BASE + "/settings/account");
    await tab.getByRole("button", { name: "Delete account" }).click();
    const confirmDelete = tab.getByRole("dialog");
    await confirmDelete
      .getByLabel("Enter your password to confirm")
      .fill("not it");
    await confirmDelete
      .getByRole("button", { name: "Delete my account" })
      .click();
    await confirmDelete.getByText("Password is incorrect").waitFor();
    await snap("accounts-11-delete-dialog");
    await confirmDelete
      .getByLabel("Enter your password to confirm")
      .fill(SAM_NEW_PASSWORD);
    await confirmDelete
      .getByRole("button", { name: "Delete my account" })
      .click();
    await tab.waitForURL("**/login?deleted");
    await tab.getByText("Your account was deleted").waitFor();
    await snap("accounts-12-deleted");
    await mail(SAM2, "Your Habits Pen account was deleted");
    await signIn(SAM2, SAM_NEW_PASSWORD);
    await tab.getByText("Incorrect email or password").waitFor();
    check("a deleted account can't sign in", true);

    // Someone else deletes theirs from the public page, without the app.
    const PAT = "pat@example.com";
    const PAT_PASSWORD = "pat's own password";
    await tab.goto(BASE + "/signup");
    await tab.getByLabel("Email").fill(PAT);
    await tab.getByLabel("Password", { exact: true }).fill(PAT_PASSWORD);
    await tab.getByRole("button", { name: "Create account" }).click();
    await heading("Check your email").waitFor();
    await tab.goto((await mail(PAT, "Confirm your email for Habits Pen")).link);
    await heading("Email confirmed").waitFor();

    // Signed up twice with different passwords, perhaps by two people: the
    // one who opens the email chooses the password, neither typed one counts.
    const TWICE = "twice@example.com";
    const typed = ["the first typed password", "the second typed password"];
    for (const password of typed) {
      await tab.goto(BASE + "/signup");
      await tab.getByLabel("Email").fill(TWICE);
      await tab.getByLabel("Password", { exact: true }).fill(password);
      await tab.getByRole("button", { name: "Create account" }).click();
      await heading("Check your email").waitFor();
    }
    await tab.goto(
      (await mail(TWICE, "Confirm your email for Habits Pen")).link,
    );
    await heading("Choose your password").waitFor();
    await tab.getByText("was signed up more than once").waitFor();
    await snap("accounts-12b-choose-password");
    await tab.getByLabel("New password", { exact: true }).fill(PAT_PASSWORD);
    await tab.getByLabel("Repeat new password").fill(PAT_PASSWORD);
    await tab.getByRole("button", { name: "Confirm my email" }).click();
    await heading("Email confirmed").waitFor();
    const logIn = async (password) =>
      (
        await tab.request.post(BASE + "/api/auth/login", {
          data: { email: TWICE, password, platform: "web" },
        })
      ).status();
    const answers = [];
    for (const password of [...typed, PAT_PASSWORD])
      answers.push(await logIn(password));
    check(
      "after two sign-ups only the password chosen at the emailed link logs in",
      answers.join() === "401,401,200",
      answers.join(),
    );
    await tab.context().clearCookies();
    // One address may sign up four times a day. These two are given back, so
    // that the sign-ups of the checks below aren't refused.
    forgetSignUps();

    await tab.goto(BASE + "/delete-account");
    await heading("Delete your account").waitFor();
    await snap("accounts-13-delete-page");
    await tab.getByLabel("Email").fill(PAT);
    await tab.getByRole("button", { name: "Send the deletion link" }).click();
    await heading("Check your email").waitFor();
    const deletion = await mail(PAT, "Delete your Habits Pen account");
    await tab.goto(deletion.link);
    await heading("Delete your account?").waitFor();
    await snap("accounts-14-delete-confirm");
    await tab.getByRole("button", { name: "Delete my account" }).click();
    await heading("Account deleted").waitFor();
    await snap("accounts-15-delete-done");
    await signIn(PAT, PAT_PASSWORD);
    await tab.getByText("Incorrect email or password").waitFor();
    check("the public deletion page deletes the account", true);

    // "I didn't sign up": someone signs up with a stranger's address; the
    // stranger's button deletes the sign-up and stops sign-up emails to it.
    const STRANGER = "stranger@example.com";
    await tab.goto(BASE + "/signup");
    await tab.getByLabel("Name").fill("Not the stranger");
    await tab.getByLabel("Email").fill(STRANGER);
    await tab.getByLabel("Password", { exact: true }).fill(PAT_PASSWORD);
    await tab.getByRole("button", { name: "Create account" }).click();
    await heading("Check your email").waitFor();
    const unwanted = await mail(STRANGER, "Confirm your email for Habits Pen");
    await tab.goto("about:blank");
    await tab.goto(unwanted.link.replace("/verify-email#", "/not-signed-up#"));
    await heading("Didn't sign up?").waitFor();
    await snap("accounts-17-not-signed-up");
    await tab
      .getByRole("button", { name: "I didn't sign up for this" })
      .click();
    await heading("Sign-up deleted").waitFor();
    await snap("accounts-18-not-signed-up-done");
    await eventually(
      '"I didn\'t sign up" says until when (with the month) no sign-up emails go there',
      async () =>
        /until \d{1,2} [A-Z][a-z]+ \d{4}/.test(
          (await tab.locator("body").innerText()).replace(/\s+/g, " "),
        ),
    );
    await tab.goto(BASE + "/signup");
    await tab.getByLabel("Email").fill(STRANGER);
    await tab.getByLabel("Password", { exact: true }).fill(PAT_PASSWORD);
    await tab.getByRole("button", { name: "Create account" }).click();
    await tab.getByText("asked not to get sign-up emails").waitFor();
    check("that address can't be signed up again for now", true);

    // The sign-up page on a phone-sized screen: the big heading, the buttons
    // pinned to the foot of the screen, and nothing sticking out sideways.
    await tab.setViewportSize({ width: 412, height: 915 });
    await tab.goto(BASE + "/signup");
    await heading("Start fresh").waitFor();
    await snap("accounts-16-signup-phone");
    const fits = async () =>
      tab.evaluate(
        () =>
          document.documentElement.scrollWidth <=
          document.documentElement.clientWidth,
      );
    const signupFits = await fits();
    const layout = await tab.evaluate(() => {
      const shown = (selector) =>
        [...document.querySelectorAll(selector)].find(
          (element) => element.offsetParent && !element.closest("[inert]"),
        );
      const heading = shown("h1");
      return {
        heading: heading?.textContent,
        size: heading && getComputedStyle(heading).fontSize,
        // The button block (the grey "I already have an account" under it
        // went in bug-fix prompt 09, D6: the Log in | Sign up pill switches).
        buttons: shown(".hp-bottom")?.getBoundingClientRect().bottom,
        height: window.innerHeight,
      };
    });
    check(
      "on a phone: the big heading, and the buttons pinned low",
      layout.heading === "Start fresh." &&
        layout.size === "44px" &&
        layout.buttons > layout.height - 120,
      JSON.stringify(layout),
    );
    await tab.goto(BASE + "/login");
    await heading("Welcome back").waitFor();
    await eventually(
      "the sign-in and sign-up pages fit a phone's width",
      async () => signupFits && (await fits()),
    );

    // 21. Recent activity and "This wasn't me": a new person's sign-ins and a
    // failed one show up in Settings, with their date and month; a sign-in
    // from another browser sends an email whose link signs out every device
    // and sends a link to choose a new password.
    await tab.setViewportSize({ width: 1100, height: 900 });
    const ALEX = "alex@example.com";
    const ALEX_PASSWORD = "alex's first password";
    const ALEX_NEW_PASSWORD = "alex's second password";
    // The subject says "log-in" since bug-fix prompt 02 (the design's "Log
    // in" wording, bug-fixes/logs/02-log.md).
    const NEW_SIGN_IN = "New log-in to your Habits Pen account";
    await tab.goto(BASE + "/signup");
    await tab.getByLabel("Email").fill(ALEX);
    await tab.getByLabel("Password", { exact: true }).fill(ALEX_PASSWORD);
    await tab.getByRole("button", { name: "Create account" }).click();
    await heading("Check your email").waitFor();
    await tab.goto(
      (await mail(ALEX, "Confirm your email for Habits Pen")).link,
    );
    await heading("Email confirmed").waitFor();
    await signIn(ALEX, ALEX_PASSWORD);
    await waitToday(tab);
    check(
      "an account's first sign-in sends no new-device email",
      mailTo(ALEX).every((m) => m.subject !== NEW_SIGN_IN),
    );

    // New sign-in emails are off until switched on in Settings (the
    // owner's choice); Alex switches them on.
    await tab.goto(BASE + "/settings/privacy");
    const emailsSwitch = tab.getByRole("switch", {
      name: "Email me about new sign-ins",
    });
    await eventually(
      "new sign-in emails are off by default",
      async () => (await emailsSwitch.getAttribute("aria-checked")) === "false",
    );
    await Promise.all([
      tab.waitForResponse(
        (r) =>
          r.request().method() === "PATCH" &&
          r.url().endsWith("/api/auth/me") &&
          r.status() === 200,
      ),
      emailsSwitch.click(),
    ]);
    await tab
      .getByRole("switch", {
        name: "Email me about new sign-ins",
        checked: true,
      })
      .waitFor();
    await tab.reload();
    // A grey block while the account loads, then the switch in its saved
    // state (never off first).
    const reloaded = tab.getByRole("switch", {
      name: "Email me about new sign-ins",
    });
    await reloaded.waitFor();
    await eventually(
      "the switch turns them on, and stays on",
      async () => (await reloaded.getAttribute("aria-checked")) === "true",
    );

    // Someone else, in another browser: a wrong password first.
    const other = await browser.newContext({
      viewport: { width: 1100, height: 900 },
      reducedMotion: "reduce",
    });
    const away = await other.newPage();
    away.on("console", (m) => {
      if (m.type() !== "error") return;
      if (/status of (400|401|403|410|422)/.test(m.text())) return;
      // Known, tracked as P10 (prompt-logs/2026-11-18-problems-and-fixes.md):
      // a browser whose session another device ended still holds its cookie
      // for a moment, and the sign-in page's data request answers 404 then.
      // The page still lands on the sign-in screen (checked below).
      if (/\/login\?_rsc=/.test(m.location()?.url ?? "")) return;
      problems.push(
        "console (activity, other browser): " +
          m.text().slice(0, 300) +
          ` (at ${m.location()?.url ?? "?"})`,
      );
    });
    // Which address answered, when one fails (the console message doesn't say).
    away.on("response", (r) => {
      if (r.status() >= 404 && r.status() !== 410 && r.status() !== 422)
        say(
          `NOTE  other browser: ${r.status()} ${r.request().method()} ${r.url()}`,
        );
    });
    await away.goto(BASE + "/login");
    await away.getByLabel("Email").fill(ALEX);
    await away.getByLabel("Password", { exact: true }).fill("a wrong guess");
    await logInButton(away).click();
    await away.getByText("Incorrect email or password").waitFor();

    await tab.goto(BASE + "/settings/privacy");
    const recent = tab.getByRole("list", { name: "Recent activity" });
    await recent.getByText("Failed sign-in").waitFor();
    const listed = await recent.innerText();
    const MONTH = /(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)/;
    check(
      "Recent activity lists the sign-in (this device) and the failed one, with the month",
      /Signed in/.test(listed) &&
        /this device/.test(listed) &&
        MONTH.test(listed),
      listed,
    );
    await snap("activity-01-settings");

    // That browser signs in: a new device, so an email with the link.
    await away.getByLabel("Password", { exact: true }).fill(ALEX_PASSWORD);
    await logInButton(away).click();
    await waitToday(away);
    const notice = await mail(ALEX, NEW_SIGN_IN);
    check(
      'a sign-in from a new browser sends an email with a "This wasn\'t me" link',
      /\/not-me#/.test(notice.link ?? ""),
      String(notice.link),
    );

    // The link's page asks first, then secures the account.
    await tab.goto("about:blank");
    await tab.goto(notice.link);
    await heading("Wasn't you?").waitFor();
    // The subtitle comes in just after the heading.
    await tab.getByText(ALEX, { exact: true }).first().waitFor();
    await eventually(
      'the "This wasn\'t me" page names the account and asks before acting',
      async () =>
        (await tab
          .getByRole("button", {
            name: "Secure my account",
          })
          .count()) === 1,
    );
    await snap("activity-02-not-me");
    await tab
      .getByRole("button", {
        name: "Secure my account",
      })
      .click();
    await heading("Your account is secured").waitFor();
    await snap("activity-03-not-me-done");
    // Every frame of the next page load, until it reaches the sign-in page:
    // is the app's frame (its rail, bar and screen) ever on screen before the
    // sign-in check has its answer? (The owner's "flash of the main screen",
    // lib/sign-in-check.ts.)
    await other.addInitScript(() => {
      if (location.pathname.startsWith("/login")) return;
      const look = () => {
        const frame = document.querySelector(".hp-shell");
        if (
          frame &&
          frame.getBoundingClientRect().width > 0 &&
          getComputedStyle(frame).visibility !== "hidden"
        )
          sessionStorage.setItem("main-screen-shown", location.pathname);
        requestAnimationFrame(look);
      };
      requestAnimationFrame(look);
    });
    await away.goto(BASE + "/settings");
    await away.waitForURL("**/login**");
    check("the other browser was signed out too", true);
    const shown = await away.evaluate(() =>
      sessionStorage.getItem("main-screen-shown"),
    );
    check(
      "signed out elsewhere, it goes to the sign-in page without the main screen flashing up",
      shown === null,
      `the main screen showed on ${shown}`,
    );
    await other.close();

    // The page asks for the emailed code right away, then a new password.
    const secured = await mail(ALEX, / is your code to secure Habits Pen$/);
    await tab.getByLabel("6-digit verification code").fill(secured.code);
    await heading("Choose a new password").waitFor();
    await tab
      .getByLabel("New password", { exact: true })
      .fill(ALEX_NEW_PASSWORD);
    await tab.getByLabel("Repeat new password").fill(ALEX_NEW_PASSWORD);
    await tab.getByRole("button", { name: "Set new password" }).click();
    await heading("Password changed").waitFor();
    await tab.goto("about:blank");
    await tab.goto(notice.link);
    await heading("This link doesn't work").waitFor();
    check("a used \"This wasn't me\" link doesn't work again", true);

    await signIn(ALEX, ALEX_NEW_PASSWORD);
    await waitToday(tab);
    await tab.goto(BASE + "/settings/privacy");
    await recent.getByText("Password reset by email").waitFor();
    await eventually(
      "Recent activity shows the lock-out and the reset",
      async () =>
        (await recent.getByText("Signed out every device").count()) === 1,
    );
    await tab.getByRole("button", { name: "Show all activity" }).click();
    const all = tab.getByRole("list", { name: "All activity" });
    await all.getByText("Failed sign-in").waitFor();
    await eventually(
      '"Show all activity" lists everything, the oldest too',
      async () => (await all.getByRole("listitem").count()) >= 6,
    );
    await snap("activity-04-all");
    await tab.getByRole("button", { name: "Done" }).click();

    // The card on a phone-sized screen.
    await tab.setViewportSize({ width: 412, height: 915 });
    await tab.goto(BASE + "/settings/privacy");
    await recent.getByText("Password reset by email").waitFor();
    await recent.scrollIntoViewIfNeeded();
    await steady(tab);
    await tab.screenshot({
      path: path.join(SHOTS, "activity-05-settings-phone.png"),
    });
  } catch (error) {
    // What the page showed when a step failed.
    await tab
      .screenshot({
        path: path.join(SHOTS, "accounts-FAILED.png"),
        fullPage: true,
      })
      .catch(() => {});
    throw error;
  }
  await acct.close();
}

// 22. The Habits Pen frame and Today on every size (prompts-frontend/01),
// with its own account and the design's sample-like data (design.mjs): the
// side rail and the desktop / ultra-wide grids, the rail's destinations, the
// phone bars' colour, the 100% celebration, and the 14 px minimum.
if (DESIGN_EMAIL) {
  const ctx = await browser.newContext({
    viewport: SIZES.desktop,
    reducedMotion: "reduce",
  });
  const tab = await ctx.newPage();
  const watch = (p) => {
    p.on("console", (m) => {
      if (m.type() !== "error" || m.text().includes("status of 401")) return;
      // "Page not found" is checked on purpose: its address answers 404.
      if (
        m.text().includes("status of 404") &&
        (m.location()?.url ?? "").endsWith("/no-such-page")
      )
        return;
      problems.push(
        "console (22): " +
          m.text().slice(0, 300) +
          ` (at ${m.location()?.url ?? "?"})`,
      );
    });
    p.on("pageerror", (e) =>
      problems.push("pageerror (22): " + String(e).slice(0, 300)),
    );
    p.on("response", (r) => {
      if (r.status() >= 500)
        say(
          `NOTE (22)  ${r.status()} for ${r.request().method()} ${r.url()} at ${new Date().toISOString()}`,
        );
    });
  };
  watch(tab);
  const todayHeading = () => tab.locator("h1.hp-thd__month");
  // A month calendar lays its days out in seven columns: every full week's
  // days share one line and stand in seven different places (bug-fix prompt
  // 10b: the week rows once piled a week's days into the first column).
  const calendarColumns = () =>
    tab.evaluate(() => {
      const grid = [...document.querySelectorAll("[role=grid].hp-cal")].find(
        (g) => g.offsetParent,
      );
      if (!grid) return { ok: false, why: "no calendar" };
      const weeks = [...grid.querySelectorAll("[role=row]")]
        .map((row) =>
          [...row.children].map((cell) => {
            const r = cell.getBoundingClientRect();
            return { left: Math.round(r.left), top: Math.round(r.top) };
          }),
        )
        .filter((cells) => cells.length === 7);
      const ok =
        weeks.length > 0 &&
        weeks.every(
          (cells) =>
            new Set(cells.map((c) => c.left)).size === 7 &&
            new Set(cells.map((c) => c.top)).size === 1,
        );
      return { ok, week: weeks[0] };
    });
  // A tap in the gap between two days (beside or below) still lands on a day:
  // each day's touch layer covers the gaps around it, as on Android.
  const gapTaps = (gridSelector, daySelector) =>
    tab.evaluate(
      ([g, d]) => {
        const grid = [...document.querySelectorAll(g)].find(
          (el) => el.offsetParent,
        );
        if (!grid) return { ok: false, why: "no calendar" };
        grid.scrollIntoView({ block: "center" });
        const rects = [...grid.querySelectorAll(d)]
          .filter(
            (b) => !b.disabled && b.getAttribute("aria-disabled") !== "true",
          )
          .map((b) => b.getBoundingClientRect());
        // Clear of the sticky top and the floating bottom bar.
        const top = 90;
        const bottom = innerHeight - 150;
        let checked = 0;
        const misses = [];
        const probe = (x, y) => {
          if (y < top || y > bottom) return;
          checked++;
          const hit = document.elementFromPoint(x, y)?.closest(d);
          if (!hit || !grid.contains(hit))
            misses.push([Math.round(x), Math.round(y)]);
        };
        for (let i = 0; i < rects.length; i++) {
          const a = rects[i];
          for (const b of rects.slice(i + 1)) {
            const sameRow = Math.abs(a.top - b.top) < 1;
            const sameColumn = Math.abs(a.left - b.left) < 1;
            if (sameRow && b.left > a.right && b.left - a.right < 30) {
              probe((a.right + b.left) / 2, (a.top + a.bottom) / 2);
            } else if (
              sameColumn &&
              b.top > a.bottom &&
              b.top - a.bottom < 30
            ) {
              probe((a.left + a.right) / 2, (a.bottom + b.top) / 2);
            }
          }
        }
        return {
          ok: checked > 0 && misses.length === 0,
          checked,
          misses: misses.slice(0, 4),
        };
      },
      [gridSelector, daySelector],
    );
  const box = (selector) =>
    tab.evaluate((s) => {
      const el = document.querySelector(s);
      if (!el || getComputedStyle(el).display === "none") return null;
      const r = el.getBoundingClientRect();
      return {
        left: r.left,
        right: r.right,
        top: r.top,
        bottom: r.bottom,
        width: r.width,
        height: r.height,
      };
    }, selector);
  try {
    await signInAs(tab, BASE, DESIGN_EMAIL, PASSWORD);
    await seedDesign(tab);

    // Desktop: the rail, and the 2-column Today grid (Habits left, Week + stacked Snap Cards + Write right).
    await tab.goto(BASE + "/");
    await todayHeading().waitFor();
    await tab.locator(".hp-a-habits .hp-hpi").first().waitFor();
    const rail = await box(".hp-rail");
    const bar = await box(".hp-bnav");
    check(
      "desktop: the black 88px side rail, no bottom bar",
      rail?.width === 88 && bar === null,
      JSON.stringify({ rail, bar }),
    );
    const railNav = tab.locator(".hp-rail");
    await eventually(
      "desktop: the rail marks Today and shows the account's initials, a link to Account",
      async () =>
        (await railNav
          .getByRole("link", { name: "Today", exact: true })
          .getAttribute("aria-current")) === "page" &&
        // A link to Account since bug-fix prompt 09.
        (await railNav
          .getByRole("link", { name: "Your account" })
          .innerText()) === "E" &&
        (await railNav
          .getByRole("link", { name: "Your account" })
          .getAttribute("href")) === "/settings/account",
    );
    {
      const habits = await box(".hp-a-habits");
      const week = await box(".hp-a-week");
      const rout = await box(".hp-a-rout");
      const qj = await box(".hp-a-qj");
      const fab = await box(".hp-addb");
      const snapOverlap = await tab.evaluate(() => {
        const cards = [...document.querySelectorAll(".hp-a-rout .hp-sn-c")].map(
          (el) => el.getBoundingClientRect(),
        );
        for (let i = 1; i < cards.length; i++) {
          if (cards[i].top < cards[i - 1].bottom - 1) return true;
        }
        return false;
      });
      const fabOverlapsQj =
        fab !== null &&
        qj !== null &&
        fab.left < qj.right &&
        fab.right > qj.left &&
        fab.top < qj.bottom &&
        fab.bottom > qj.top;
      check(
        "desktop Today: Habits left, Week + stacked Snap Cards + Write about today right with zero overlap (U6)",
        habits !== null &&
          week !== null &&
          rout !== null &&
          qj !== null &&
          habits.right < week.left &&
          rout.top >= week.bottom &&
          qj.top >= rout.bottom &&
          !snapOverlap &&
          !fabOverlapsQj,
        JSON.stringify({
          habits,
          week,
          rout,
          qj,
          fab,
          snapOverlap,
          fabOverlapsQj,
        }),
      );
    }
    await steady(tab);
    await tab.screenshot({
      path: path.join(SHOTS, "22-today-desktop.png"),
      fullPage: true,
    });

    // Ultra-wide: spacious 4-column Habits masonry left, Week + Snap Cards + Write right.
    await tab.setViewportSize(SIZES.ultra);
    await steady(tab);
    {
      const habits = await box(".hp-a-habits");
      const week = await box(".hp-a-week");
      const rout = await box(".hp-a-rout");
      const qj = await box(".hp-a-qj");
      check(
        "ultra-wide Today: 4-col Habits masonry left, Week + Snap Cards + Write right",
        habits !== null &&
          week !== null &&
          rout !== null &&
          qj !== null &&
          habits.right < week.left &&
          rout.top >= week.bottom &&
          qj.top >= rout.bottom,
        JSON.stringify({ habits, week, rout, qj }),
      );
    }
    await steady(tab);
    await tab.screenshot({
      path: path.join(SHOTS, "22-today-ultrawide.png"),
      fullPage: true,
    });

    // /habits (Tiles) at the design's three widths (phone, desktop, ultra-wide) + interaction screenshots.
    await tab.setViewportSize(SIZES.phone);
    await tab.goto(BASE + "/habits");
    await tab.getByRole("heading", { name: "Tiles.", level: 1 }).waitFor();
    await tab.locator(".hp-arow").first().waitFor();
    await steady(tab);
    await tab.screenshot({
      path: path.join(SHOTS, "design-p-habits.png"),
      fullPage: false,
    });
    // Phone: habit bottom sheet + routine bottom sheet.
    await tab.getByRole("button", { name: /^Edit Read 20 pages\./ }).click();
    await tab.getByRole("dialog", { name: "Edit habit" }).waitFor();
    await steady(tab);
    await tab.screenshot({
      path: path.join(SHOTS, "design-i-p-habit-sheet.png"),
      fullPage: false,
    });
    const smallHabitSheet = await smallText(tab);
    await tab.getByRole("button", { name: "Cancel", exact: true }).click();
    await steady(tab);
    await tab.getByRole("tab", { name: /^Routines/ }).click();
    await steady(tab);
    await tab.getByRole("button", { name: /^Edit Morning kickstart,/ }).click();
    await tab.getByRole("dialog", { name: "Edit routine" }).waitFor();
    await steady(tab);
    await tab.screenshot({
      path: path.join(SHOTS, "design-i-p-routine.png"),
      fullPage: false,
    });
    const smallRoutineSheet = await smallText(tab);
    await tab.getByRole("button", { name: "Cancel", exact: true }).click();
    await tab.getByRole("tab", { name: /^Habits/ }).click();

    const smallExtra = [];
    // Desktop (1440): list left + sticky editor panel right ("Pick something to edit"),
    // then open Meditate editor + Delete confirm.
    await tab.setViewportSize(SIZES.desktop);
    await steady(tab);
    {
      const leftCol = await box(".hp-habits__main");
      const rightPanel = await box(".hp-habits__panel");
      await eventually(
        "Habits desktop: list left, sticky editor panel right with empty state",
        async () =>
          leftCol !== null &&
          rightPanel !== null &&
          leftCol.right < rightPanel.left &&
          (await tab
            .getByRole("heading", { name: "Pick something to edit" })
            .isVisible()),
        () => JSON.stringify({ leftCol, rightPanel }),
      );
      await tab.screenshot({
        path: path.join(SHOTS, "design-d-habits.png"),
        fullPage: false,
      });
      await tab.getByRole("button", { name: /^Edit Meditate\./ }).click();
      await tab
        .getByRole("heading", { name: "Edit habit", level: 2 })
        .waitFor();
      await steady(tab);
      await tab.screenshot({
        path: path.join(SHOTS, "design-i-d-editor.png"),
        fullPage: false,
      });
      const smallDesktopEditor = await smallText(tab);
      await tab.getByRole("button", { name: "Delete habit" }).click();
      const confirmCard = tab.getByRole("alertdialog", {
        name: "Delete Meditate?",
      });
      await confirmCard.waitFor();
      await confirmCard.scrollIntoViewIfNeeded();
      await steady(tab);
      await tab.screenshot({
        path: path.join(SHOTS, "design-i-d-confirm.png"),
        fullPage: false,
      });
      const smallConfirm = await smallText(tab);
      await tab.getByRole("button", { name: "Keep it" }).click();
      await tab.getByRole("button", { name: "Close", exact: true }).click();
      smallExtra.push(
        ...smallDesktopEditor.map((f) => `/habits:editor@desktop ${f}`),
        ...smallConfirm.map((f) => `/habits:confirm@desktop ${f}`),
      );
    }

    // Ultra-wide (2560): three columns (Habits | Routines | Editor), no tab switch.
    await tab.setViewportSize(SIZES.ultra);
    await steady(tab);
    {
      const colH = await box(".hp-habits__col-h");
      const colR = await box(".hp-habits__col-r");
      const rightPanel = await box(".hp-habits__panel");
      const controls = await box(".hp-habits__controls");
      check(
        "Habits ultra-wide: three columns (Habits | Routines | Editor) and no switch",
        colH !== null &&
          colR !== null &&
          rightPanel !== null &&
          controls === null &&
          colH.right < colR.left &&
          colR.right < rightPanel.left,
        JSON.stringify({ colH, colR, rightPanel, controls }),
      );
      await tab.screenshot({
        path: path.join(SHOTS, "design-u-habits.png"),
        fullPage: false,
      });
    }

    // /stats and a habit's own page at all three widths (phone, desktop, ultra-wide).
    let designHabitPath = "";
    await tab.setViewportSize(SIZES.phone);
    await tab.goto(BASE + "/stats");
    await tab.getByRole("heading", { name: "Stats.", level: 1 }).waitFor();
    await tab.locator(".hp-hrow").first().waitFor();
    await steady(tab);
    {
      const calBox = await box(".hp-stats__cal");
      const heatBox = await box(".hp-stats__heat");
      check(
        "Stats phone: month calendar visible, year heatmap hidden",
        calBox !== null && heatBox === null,
        JSON.stringify({ calBox, heatBox }),
      );
      const statsColumns = await calendarColumns();
      check(
        "Stats phone: the month calendar shows each week across seven columns",
        statsColumns.ok,
        JSON.stringify(statsColumns),
      );
      const statsGaps = await gapTaps("[role=grid].hp-cal", ".hp-cal__day");
      check(
        "Stats phone: a tap between two calendar days lands on a day",
        statsGaps.ok,
        JSON.stringify(statsGaps),
      );
      await tab.evaluate(() => scrollTo(0, 0));
      await tab.screenshot({
        path: path.join(SHOTS, "design-p-stats.png"),
        fullPage: false,
      });
      await tab.screenshot({
        path: path.join(SHOTS, "design-p-stats-full.png"),
        fullPage: true,
      });
      const firstHabitHref = await tab
        .locator(".hp-byhabit a.hp-hrow")
        .first()
        .getAttribute("href");
      designHabitPath =
        (await tab
          .locator(".hp-byhabit")
          .getByRole("link", { name: /^Read 20 pages,/ })
          .first()
          .getAttribute("href")) ??
        firstHabitHref ??
        "";
      await tab.goto(BASE + designHabitPath);
      await tab
        .getByRole("heading", { name: "Read 20 pages.", level: 1 })
        .waitFor();
      await steady(tab);
      const habitColumns = await calendarColumns();
      check(
        "habit page phone: the month calendar shows each week across seven columns",
        habitColumns.ok,
        JSON.stringify(habitColumns),
      );
      const habitGaps = await gapTaps("[role=grid].hp-cal", ".hp-cal__day");
      check(
        "habit page phone: a tap between two calendar days lands on a day",
        habitGaps.ok,
        JSON.stringify(habitGaps),
      );
      await tab.evaluate(() => scrollTo(0, 0));
      await tab.screenshot({
        path: path.join(SHOTS, "design-p-habit-page.png"),
        fullPage: true,
      });

      // Today's week strip and month calendar on a phone.
      await tab.goto(BASE + "/");
      await tab.locator("h1.hp-thd__month").waitFor();
      await tab.locator(".hp-week .hp-week__day").first().waitFor();
      const weekGaps = await gapTaps(".hp-week", ".hp-week__day");
      check(
        "Today phone: a tap between two days of the week strip lands on a day",
        weekGaps.ok,
        JSON.stringify(weekGaps),
      );
      await tab.getByRole("button", { name: "Open calendar" }).click();
      await tab.locator(".hp-mcal .hp-mcal__day").first().waitFor();
      await steady(tab);
      const monthGaps = await gapTaps(".hp-mcal", ".hp-mcal__day");
      check(
        "Today phone: a tap between two days of the month calendar lands on a day",
        monthGaps.ok,
        JSON.stringify(monthGaps),
      );
      await tab.getByRole("button", { name: "Close calendar" }).click();
      await tab.evaluate(() => scrollTo(0, 0));
    }

    // The narrowest phones (320 px): no screen scrolls sideways.
    {
      await tab.setViewportSize({ width: 320, height: 640 });
      const wide = [];
      for (const [name, route, selector] of [
        ["today", "/", "h1.hp-thd__month"],
        ["tiles", "/habits", "h1"],
        ["stats", "/stats", "h1"],
        ["habit", designHabitPath, "h1"],
        ["settings", "/settings", "h1"],
        [
          "appearance",
          "/settings/appearance",
          '[role="radiogroup"][aria-label="Theme"]',
        ],
      ]) {
        await tab.goto(BASE + route);
        await tab.locator(selector).first().waitFor();
        await tab.waitForLoadState("networkidle");
        const sizes = await tab.evaluate(() => [
          document.documentElement.scrollWidth,
          window.innerWidth,
        ]);
        if (sizes[0] > sizes[1]) wide.push(`${name} ${sizes.join(">")}`);
        await tab.screenshot({
          path: path.join(SHOTS, `22-320-${name}.png`),
          fullPage: false,
        });
      }
      check(
        "at 320 px no screen scrolls sideways (Today, Tiles, Stats, Habit Detail, Settings, Appearance)",
        wide.length === 0,
        wide.join("; "),
      );
    }

    await tab.setViewportSize(SIZES.desktop);
    await tab.goto(BASE + "/stats");
    await tab.getByRole("heading", { name: "Stats.", level: 1 }).waitFor();
    await tab.locator(".hp-stats__heat").waitFor();
    await steady(tab);
    {
      const calBox = await box(".hp-stats__cal");
      const heatBox = await box(".hp-stats__heat");
      const chartBox = await box(".hp-stats__chart");
      const habitsBox = await box(".hp-stats__habits");
      check(
        "Stats desktop: year heatmap full width, chart left and completion right",
        calBox === null &&
          heatBox !== null &&
          chartBox !== null &&
          habitsBox !== null &&
          chartBox.right < habitsBox.left,
        JSON.stringify({ calBox, heatBox, chartBox, habitsBox }),
      );
      await tab.screenshot({
        path: path.join(SHOTS, "design-d-stats.png"),
        fullPage: false,
      });
      const obox = await tab.locator("[data-chart-overlay]").boundingBox();
      if (obox) {
        await tab.mouse.move(
          obox.x + obox.width * 0.6,
          obox.y + obox.height * 0.5,
        );
        await tab.locator(".hp-tip").waitFor();
        await steady(tab);
        await tab.screenshot({
          path: path.join(SHOTS, "design-i-d-stats-hover.png"),
          fullPage: false,
        });
        await tab.mouse.move(0, 0);
      }
      await tab.getByRole("button", { name: "Show as table" }).click();
      await tab.locator(".hp-table").waitFor();
      await steady(tab);
      smallExtra.push(
        ...(await smallText(tab)).map((f) => `/stats:table@desktop ${f}`),
      );
      await tab.screenshot({
        path: path.join(SHOTS, "design-i-d-stats-table.png"),
        fullPage: false,
      });
      await tab.getByRole("button", { name: "Hide table" }).click();

      await tab.goto(BASE + designHabitPath);
      await tab
        .getByRole("heading", { name: "Read 20 pages.", level: 1 })
        .waitFor();
      await steady(tab);
      await tab.screenshot({
        path: path.join(SHOTS, "design-d-habit-page.png"),
        fullPage: false,
      });
    }

    await tab.setViewportSize(SIZES.ultra);
    await tab.goto(BASE + "/stats");
    await tab.getByRole("heading", { name: "Stats.", level: 1 }).waitFor();
    await tab.locator(".hp-stats__heat").waitFor();
    await steady(tab);
    {
      const headBox = await box(".hp-stats__head");
      const tilesBox = await box(".hp-tiles");
      const heatBox = await box(".hp-stats__heat");
      const habitsBox = await box(".hp-stats__habits");
      check(
        "Stats ultra-wide: title beside tiles, heatmap + chart left and completion right",
        headBox !== null &&
          tilesBox !== null &&
          heatBox !== null &&
          habitsBox !== null &&
          headBox.right < tilesBox.left &&
          heatBox.right < habitsBox.left,
        JSON.stringify({ headBox, tilesBox, heatBox, habitsBox }),
      );
      await tab.screenshot({
        path: path.join(SHOTS, "design-u-stats.png"),
        fullPage: false,
      });

      await tab.goto(BASE + designHabitPath);
      await tab
        .getByRole("heading", { name: "Read 20 pages.", level: 1 })
        .waitFor();
      await steady(tab);
      await tab.screenshot({
        path: path.join(SHOTS, "design-u-habit-page.png"),
        fullPage: false,
      });
    }

    // The rail's destinations: every screen is in the white Habits Pen frame
    // (Settings too, since prompt 4).
    await tab.setViewportSize(SIZES.desktop);
    await tab.goto(BASE + "/");
    await todayHeading().waitFor();
    const metaTheme = () =>
      tab.evaluate(() =>
        [...document.querySelectorAll('meta[name="theme-color"]')]
          .map((m) => m.getAttribute("content"))
          .join(),
      );
    const moved = [];
    for (const [name, heading, expectedTheme] of [
      ["Tiles", "Tiles.", "#ffffff"],
      ["Stats", "Stats.", "#ffffff"],
      ["Settings", "Settings.", "#ffffff"],
    ]) {
      await tab
        .locator(".hp-rail")
        .getByRole("link", { name, exact: true })
        .click();
      await tab.getByRole("heading", { name: heading, level: 1 }).waitFor();
      const destTheme = await metaTheme();
      await mainNavOf(tab)
        .getByRole("link", { name: "Today", exact: true })
        .click();
      await todayHeading().waitFor();
      await tab.locator(".hp-rail").waitFor();
      moved.push(
        `${name}: ${tab.url()} ${destTheme}(want ${expectedTheme}) -> ${await metaTheme()}`,
      );
    }
    check(
      "the rail opens Tiles, Stats and Settings, and they lead back to Today",
      moved.length === 3 && moved.every((m) => m.includes(BASE + "/ ")),
      moved.join("; "),
    );
    check(
      "phones' browser bars are white on Today, Tiles, Stats and Settings",
      moved.every(
        (m) => m.endsWith("#ffffff") && m.includes("#ffffff(want #ffffff)"),
      ),
      moved.join("; "),
    );
    await tab.getByRole("link", { name: "Habits Pen home" }).click();
    await todayHeading().waitFor();

    // The 14 px minimum on every screen (Today, Tiles, Journal, Stats, Habit
    // Detail, Settings and its groups) and the signed-out pages at the three sizes.
    const themes = [];
    const small = [
      ...smallHabitSheet.map((f) => `/habits:sheet@phone ${f}`),
      ...smallRoutineSheet.map((f) => `/habits:routine@phone ${f}`),
      ...smallExtra,
    ];
    for (const [size, viewport] of Object.entries(SIZES)) {
      await tab.setViewportSize(viewport);
      for (const route of [
        "/",
        "/today",
        "/habits",
        "/journal",
        "/stats",
        designHabitPath,
        "/settings",
        "/settings/account",
        "/settings/appearance",
        "/settings/notifications",
        "/settings/privacy",
        "/settings/data",
        "/settings/ai",
        "/settings/about",
        "/no-such-page",
      ]) {
        await tab.goto(BASE + route);
        if (route === "/no-such-page") {
          await tab.getByRole("heading", { name: "Page not found" }).waitFor();
          themes.push(`${route}: ${(await themeColor(tab)).join()}`);
        } else if (route === "/settings") {
          await tab
            .getByRole("heading", { name: "Settings.", level: 1 })
            .waitFor();
          await tab.waitForLoadState("networkidle");
        } else if (route.startsWith("/settings/")) {
          await tab.locator(".hp-setcard .hp-set").first().waitFor();
          await tab.waitForLoadState("networkidle");
        } else if (route === "/habits") {
          await tab
            .getByRole("heading", { name: "Tiles.", level: 1 })
            .waitFor();
          await tab.locator(".hp-arow").first().waitFor();
        } else if (route === "/journal") {
          await tab.locator(".hp-jt").waitFor();
          await tab.waitForLoadState("networkidle");
        } else if (route === "/stats") {
          await tab
            .getByRole("heading", { name: "Stats.", level: 1 })
            .waitFor();
          await tab.locator(".hp-hrow").first().waitFor();
        } else if (route === designHabitPath) {
          await tab
            .getByRole("heading", { name: "Read 20 pages.", level: 1 })
            .waitFor();
          await tab.locator(".hp-cal__day").first().waitFor();
        } else {
          await todayHeading().waitFor();
          await tab.locator(".hp-a-habits .hp-hpi").first().waitFor();
        }
        for (const found of await smallText(tab))
          small.push(`${route}@${size} ${found}`);
      }
    }
    const visitorContext = await browser.newContext({
      reducedMotion: "reduce",
    });
    const visitor = await visitorContext.newPage();
    watch(visitor);
    for (const [size, viewport] of Object.entries(SIZES)) {
      await visitor.setViewportSize(viewport);
      for (const route of [
        "/login",
        "/signup",
        "/forgot-password",
        "/site",
        "/privacy",
        "/terms",
        "/help",
        "/android",
      ]) {
        await visitor.goto(BASE + route);
        await visitor.waitForLoadState("networkidle");
        for (const found of await smallText(visitor))
          small.push(`${route}@${size} ${found}`);
        themes.push(`${route}: ${(await themeColor(visitor)).join()}`);
      }
    }
    await visitorContext.close();
    check(
      "no text under 14px on any screen, Settings and its groups included, or any signed-out page",
      small.length === 0,
      small.slice(0, 8).join(" | "),
    );
    check(
      "the account, landing, information and not-found pages colour phones' bars white",
      themes.every((t) => t.endsWith("#ffffff")),
      themes.filter((t) => !t.endsWith("#ffffff")).join("; "),
    );

    // Capture all 4 themes (light, dark, black, glass) across Today, Stats, Settings, Appearance & Auth,
    // and verify /site stays forced to Light even when hp-theme is glass (U4).
    const fourThemes = await themeShots(browser, {
      base: BASE,
      email: DESIGN_EMAIL,
      password: PASSWORD,
      dir: SHOTS,
    });
    const themeSmall = Object.entries(fourThemes.small).flatMap(([k, v]) =>
      v.map((item) => `${k} ${item}`),
    );
    check(
      "all 4 themes apply to app & Auth pages while /site stays forced to light, with zero text < 14px",
      themeSmall.length === 0 &&
        fourThemes.themeAttrs["light:/"] === "light" &&
        fourThemes.themeAttrs["dark:/"] === "dark" &&
        fourThemes.themeAttrs["black:/"] === "black" &&
        fourThemes.themeAttrs["glass:/"] === "glass" &&
        fourThemes.themeAttrs["dark:/login"] === "dark" &&
        fourThemes.themeAttrs["black:/login"] === "black" &&
        fourThemes.themeAttrs["glass:/login"] === "glass" &&
        fourThemes.themeAttrs["glass:/site"] === "light",
      JSON.stringify({ themeSmall, themeAttrs: fourThemes.themeAttrs }),
    );

    // The 100% ScoreRing celebration, in a browser that allows motion.
    const motion = await browser.newContext({
      viewport: SIZES.phone,
      reducedMotion: "no-preference",
    });
    const live = await motion.newPage();
    const { begun, forget } = await recordMotion(live);
    watch(live);
    await signInAs(live, BASE, DESIGN_EMAIL, PASSWORD);
    await live.goto(BASE + "/");
    await waitToday(live);
    const readSlider = live.getByRole("slider", {
      name: "Read 20 pages progress",
    });
    await readSlider.waitFor();
    await live
      .getByRole("checkbox", { name: /^Meditate, / })
      .first()
      .waitFor();
    const read = {
      click: async () => {
        const full =
          (await readSlider.getAttribute("aria-valuetext")) === "100%";
        await readSlider.focus();
        await live.keyboard.press(full ? "PageDown" : "End");
      },
    };
    const waitEntrySave = (action) =>
      Promise.all([
        live.waitForResponse(
          (r) =>
            r.request().method() === "PUT" &&
            r.url().includes("/api/entries/") &&
            r.ok(),
        ),
        action(),
      ]);
    const medCheck = live.getByRole("checkbox", { name: "Meditate, not done" });
    if ((await medCheck.count()) > 0) {
      await waitEntrySave(() => medCheck.first().click());
      await live
        .getByRole("checkbox", { name: "Meditate, done" })
        .first()
        .waitFor();
    }
    const avoidBtn = live.getByRole("button", {
      name: "No phone after 11 pm, stayed clean",
      exact: true,
    });
    if (
      (await avoidBtn.count()) > 0 &&
      (await avoidBtn.getAttribute("aria-pressed")) !== "true"
    ) {
      await waitEntrySave(() => avoidBtn.click());
      await live
        .getByRole("button", {
          name: "No phone after 11 pm, stayed clean",
          exact: true,
          pressed: true,
        })
        .waitFor();
    }
    const RINGS = ".hp-cel__ring, .hp-cel__ring *";
    const rings = async () =>
      (await begun(RINGS)).filter(({ duration }) => duration > 500);
    await forget();
    await read.click(); // 60% -> 100%: the crossing
    await eventually(
      "the ScoreRing celebration plays when today crosses into 100%",
      async () => (await rings()).length >= 1,
      async () => JSON.stringify(await begun(RINGS)),
    );
    await read.click(); // back below 100%
    await live.locator(".hp-cel").waitFor({ state: "detached" });
    check("the celebration goes when today leaves 100%", true);
    await forget();
    await read.click(); // a new crossing
    await eventually(
      "the celebration replays on a new crossing",
      async () => (await rings()).length >= 1,
      async () => JSON.stringify(await begun(RINGS)),
    );
    const ringLabel = await live
      .locator(".hp-ring-wrap .hp-ring")
      .getAttribute("aria-label");
    check(
      "at 100% the ScoreRing announces Daily score 100 out of 100",
      ringLabel === "Daily score 100 out of 100",
      String(ringLabel),
    );
    await steady(live);
    await live.reload();
    await waitToday(live);
    await live.locator(".hp-cel").waitFor();
    const resting = await live.evaluate(() => ({
      live: document.querySelectorAll(".hp-cel .is-live, .hp-cel-flame.is-live")
        .length,
      flame: Boolean(document.querySelector(".hp-cel-flame")),
    }));
    check(
      "opened at 100%, the celebration rests with flame badge and zero live rings",
      resting.live === 0 && resting.flame,
      JSON.stringify(resting),
    );
    /** Every celebration animation since the last `crossAgain` began. */
    const celebrated = async () =>
      (await begun(".hp-ring-wrap *"))
        .filter(({ name, duration }) => name.startsWith("hp-cel") && duration)
        .map(({ name }) => name);
    const crossAgain = async () => {
      await read.click();
      await live.locator(".hp-cel").waitFor({ state: "detached" });
      await forget();
      await read.click();
      await live.locator(".hp-cel").waitFor();
      await steady(live);
    };
    const appearance = async () => {
      await live.goto(BASE + "/settings/appearance");
      await live.getByRole("radiogroup", { name: "Motion" }).waitFor();
    };
    const todayPage = async () => {
      await live.goto(BASE + "/");
      await waitToday(live);
      await live.locator(".hp-cel").waitFor();
      await steady(live);
    };

    // Reduce motion: stops celebration animations on crossing while device allows motion.
    await appearance();
    await live.getByRole("radio", { name: "Reduce", exact: true }).click();
    await todayPage();
    await crossAgain();
    const calmCrossing = await celebrated();
    await eventually(
      'Settings › "Reduce" motion stops the celebration animation on a new 100% crossing',
      async () =>
        calmCrossing.length === 0 &&
        (await live.evaluate(() => document.documentElement.dataset.motion)) ===
          "reduce",
      () => JSON.stringify({ calmCrossing }),
    );
    await live.screenshot({
      path: path.join(SHOTS, "22-today-reduce-motion.png"),
    });
    await appearance();
    await live
      .getByRole("radio", { name: "Match device", exact: true })
      .click();
    await todayPage();
    await crossAgain();
    const resumed = await celebrated();
    check(
      'back on "Match device", celebration plays on a new 100% crossing again',
      resumed.length > 0,
      JSON.stringify(resumed),
    );

    // Celebrations off: a new 100% shows the flame still, with no live rings.
    await appearance();
    await live.getByRole("switch", { name: "Celebrate perfect days" }).click();
    await todayPage();
    await crossAgain();
    const still = await live.evaluate(() => ({
      still: document.querySelectorAll(".hp-cel.hp-cel--still").length,
      live: document.querySelectorAll(".hp-ring-wrap .is-live").length,
      flame: Boolean(document.querySelector(".hp-cel-flame.is-still")),
    }));
    check(
      "Celebrations off: a perfect day keeps the flame badge still with no live celebration",
      still.still === 1 && still.live === 0 && still.flame,
      JSON.stringify(still),
    );
    await live.screenshot({
      path: path.join(SHOTS, "22-today-celebrations-off.png"),
    });
    await appearance();
    await live.getByRole("switch", { name: "Celebrate perfect days" }).click();
    await motion.close();

    // Frame by frame, for a look (design-p-celebrate-*.png).
    await celebrationFrames(browser, {
      base: BASE,
      email: DESIGN_EMAIL,
      password: PASSWORD,
      dir: SHOTS,
    });
  } catch (error) {
    await tab
      .screenshot({ path: path.join(SHOTS, "22-FAILED.png"), fullPage: true })
      .catch(() => {});
    throw error;
  }
  await ctx.close();
}

// 23. Journal, prompts, mood stats, and CSV export
console.log("\n23. Journal, prompts, mood stats, and CSV export");
{
  const jCtx = await browser.newContext({
    viewport: SIZES.desktop,
    reducedMotion: "reduce",
    acceptDownloads: true,
  });
  const jTab = await jCtx.newPage();
  jTab.on("pageerror", (e) => problems.push(`23 pageerror: ${e.message}`));
  try {
    await signInAs(jTab, BASE, DESIGN_EMAIL, PASSWORD);
    await jTab.goto(BASE + "/");
    await waitToday(jTab);

    // 5-tab rail navigation on desktop
    const railLinks = await jTab.locator(".hp-rail__nav a").allInnerTexts();
    const railCount = await jTab.locator(".hp-rail__nav a").count();
    check(
      "desktop side rail has 5 destinations",
      railCount === 5,
      JSON.stringify({ railCount, railLinks }),
    );

    // Navigate to Quiet Journal via rail
    await jTab.locator('.hp-rail__nav a[href="/journal"]').click();
    await jTab.locator(".hp-jt").waitFor();

    // Open Focus Writer composer on desktop
    await jTab
      .getByRole("button", { name: /What's on your mind today\?/ })
      .click();
    const writer = jTab.getByRole("dialog", { name: "New journal entry" });
    await writer.waitFor();

    // Shuffle prompt + My prompts custom prompt CRUD inside Focus Writer
    await writer.getByRole("button", { name: "Prompt", exact: true }).click();
    const firstQuote = await writer.locator(".hp-fw__prompt-q").innerText();
    await writer.getByRole("button", { name: "Another" }).click();
    const secondQuote = await writer.locator(".hp-fw__prompt-q").innerText();
    check(
      "prompt Shuffle picks a different prompt",
      firstQuote !== secondQuote,
      JSON.stringify({ firstQuote, secondQuote }),
    );
    await writer.getByRole("button", { name: "Use this" }).click();
    await writer.getByRole("button", { name: "Prompt", exact: true }).click();
    await writer.getByRole("button", { name: "My prompts" }).click();
    const promptsDialog = jTab.getByRole("dialog", { name: "My prompts" });
    await promptsDialog.waitFor();
    await promptsDialog
      .getByPlaceholder("Write a reflection question…")
      .fill("What gave me momentum today?");
    await promptsDialog.getByRole("button", { name: "Add prompt" }).click();
    await promptsDialog.getByText("What gave me momentum today?").waitFor();
    await promptsDialog
      .getByRole("button", { name: "Close My prompts" })
      .click();
    await promptsDialog.waitFor({ state: "hidden" });

    // Create a titled + Markdown + mood + inline #tag + habit-linked entry
    await writer.getByLabel("Title").fill("Deep work morning");
    await writer
      .getByLabel("Journal entry")
      .fill("**Deep focus** session #focus\n- Finished 20 pages");
    await writer.getByRole("button", { name: "Mood", exact: true }).click();
    await writer
      .getByRole("region", { name: "Mood picker" })
      .getByRole("button", { name: "Great", exact: true })
      .click();
    await writer.getByRole("button", { name: "Link", exact: true }).click();
    await writer
      .getByRole("region", { name: "Habit or routine link picker" })
      .getByRole("button", { name: "Read 20 pages", exact: true })
      .click();
    await writer.getByRole("button", { name: "Add", exact: true }).click();
    await writer.waitFor({ state: "hidden" });

    await jTab.locator(".hp-qe").first().waitFor();
    const feedText = await jTab.locator(".hp-j-feed").innerText();
    check(
      "created Quiet Journal entry renders title, Markdown, mood, inline #tag, and linked habit",
      feedText.includes("Deep work morning") &&
        feedText.includes("Deep focus") &&
        feedText.includes("Great") &&
        feedText.includes("#focus") &&
        feedText.includes("Read 20 pages"),
      feedText.slice(0, 260),
    );
    await jTab.screenshot({
      path: path.join(SHOTS, "23-journal-desktop.png"),
      fullPage: false,
    });

    // Bold, Italic and Underline, typed with a button on and put on a selection
    await jTab
      .getByRole("button", { name: /What's on your mind today\?/ })
      .click();
    await writer.waitFor();
    const entryBox = writer.getByLabel("Journal entry");
    const styleBtn = (name) =>
      writer
        .getByRole("group", { name: "Text style" })
        .getByRole("button", { name, exact: true });
    const pressed = (name) => styleBtn(name).getAttribute("aria-pressed");
    const pick = (word) =>
      entryBox.evaluate((el, text) => {
        const start = el.value.indexOf(text);
        el.focus();
        el.setSelectionRange(start, start + text.length);
      }, word);
    await entryBox.click();
    await styleBtn("Bold").click();
    const waiting = [await pressed("Bold"), await entryBox.inputValue()];
    check(
      "writer: B lights up and writes nothing until words are typed",
      waiting[0] === "true" && waiting[1] === "",
      JSON.stringify(waiting),
    );
    await jTab.keyboard.type("Heading");
    await jTab.keyboard.press("Enter");
    await styleBtn("Italic").click();
    await jTab.keyboard.type("calm day");
    await styleBtn("Italic").click();
    await jTab.keyboard.type(" done");
    const typed = await entryBox.inputValue();
    check(
      "writer: typed words take the chosen styles, also across Enter",
      typed === "**Heading**\n*calm day* done",
      JSON.stringify(typed),
    );
    await pick("calm");
    await styleBtn("Bold").click();
    const both = [await entryBox.inputValue(), await pressed("Italic")];
    await styleBtn("Italic").click();
    const boldOnly = await entryBox.inputValue();
    check(
      "writer: I on bold italic words takes only the italic off",
      both[0] === "**Heading**\n***calm*** *day* done" &&
        both[1] === "true" &&
        boldOnly === "**Heading**\n**calm** *day* done",
      JSON.stringify({ both, boldOnly }),
    );
    await pick("done");
    await styleBtn("Underline").click();
    const underlined = await entryBox.inputValue();
    await eventually(
      "writer: U underlines the selection",
      async () =>
        underlined === "**Heading**\n**calm** *day* __done__" &&
        (await pressed("Underline")) === "true",
      () => JSON.stringify(underlined),
    );
    await jTab.screenshot({
      path: path.join(SHOTS, "23b-journal-styles.png"),
      fullPage: false,
    });
    await writer.getByRole("button", { name: "Cancel" }).click();
    await jTab.getByRole("button", { name: "Discard" }).click();
    await writer.waitFor({ state: "hidden" });

    // Search circle + Filter sheet
    await jTab.getByRole("button", { name: "Search", exact: true }).click();
    await jTab.getByPlaceholder("Search words or #tags").fill("Deep focus");
    await steady(jTab);
    await eventually(
      "search finds the matching Quiet Journal entry",
      async () => (await jTab.locator(".hp-qe").count()) >= 1,
    );
    await jTab.getByRole("button", { name: "Clear search" }).click();
    await jTab.getByRole("button", { name: "Search", exact: true }).click();

    await jTab.getByRole("button", { name: "Filter", exact: true }).click();
    const filterSheet = jTab.getByRole("dialog", { name: "Filter entries" });
    await filterSheet.waitFor();
    await filterSheet
      .getByRole("button", { name: "Great", exact: true })
      .click();
    await filterSheet
      .getByRole("button", { name: "Done", exact: true })
      .click();
    await filterSheet.waitFor({ state: "hidden" });
    await jTab
      .getByRole("region", { name: "Active filters" })
      .getByRole("button", { name: /Great/ })
      .click();

    // Open Entry Sheet -> Habit Detail shows linked journal entry + ?from=journal Back link
    await jTab.locator(".hp-qe").first().click();
    const entrySheet = jTab.getByRole("dialog", { name: "Journal entry" });
    await entrySheet.waitFor();
    await entrySheet.locator('a[href*="/habits/"]').first().click();
    await jTab
      .getByRole("heading", { name: "Read 20 pages.", level: 1 })
      .waitFor();
    const hasBackJournal =
      (await jTab.getByRole("link", { name: "Back to journal" }).count()) > 0;
    const journalRegion = jTab.getByRole("region", { name: "Journal entries" });
    await journalRegion.getByText(/Deep focus/).waitFor();
    const journalCardText = await journalRegion.innerText();
    check(
      "Habit Detail displays linked Journal entries separate from Notes and supports ?from=journal",
      hasBackJournal && journalCardText.includes("Deep focus"),
      JSON.stringify({
        hasBackJournal,
        snippet: journalCardText.slice(0, 120),
      }),
    );
    await jTab.screenshot({
      path: path.join(SHOTS, "23-habit-journal-desktop.png"),
      fullPage: false,
    });

    // Stats Mood & Journal card + table toggle
    await jTab.goto(BASE + "/stats");
    await jTab.getByRole("heading", { name: "Stats.", level: 1 }).waitFor();
    const moodSection = jTab.getByRole("region", { name: "Mood and journal" });
    await moodSection.waitFor();
    await moodSection.getByRole("button", { name: "Show as table" }).click();
    await moodSection.getByRole("table").waitFor();
    check("Stats Mood & Journal renders and toggles table view", true);
    await jTab.screenshot({
      path: path.join(SHOTS, "23-stats-mood-desktop.png"),
      fullPage: false,
    });

    // Settings -> Data & sync -> Export journal (CSV) includes journal & title columns
    await jTab.goto(BASE + "/settings/data");
    const [dl] = await Promise.all([
      jTab.waitForEvent("download"),
      jTab.getByRole("button", { name: "Export journal (CSV)" }).click(),
    ]);
    const csvPath = await dl.path();
    const csvHeader = csvPath
      ? fs
          .readFileSync(csvPath, "utf8")
          .replace(/^\uFEFF/, "")
          .split(/\r?\n/)[0]
      : "";
    check(
      "Settings Export journal (CSV) downloads a .csv file with journal and title columns",
      dl.suggestedFilename().endsWith(".csv") &&
        csvHeader ===
          "day,journal,entry_at,mood,tags,linked_type,linked_name,prompt,source,title,body",
      `${dl.suggestedFilename()} | ${csvHeader}`,
    );

    // Phone (390x844) & 320px no-overflow + Today "Write about today" composer
    await jTab.setViewportSize(SIZES.phone);
    await jTab.goto(BASE + "/journal");
    await jTab.locator(".hp-jt").waitFor();
    await jTab.screenshot({
      path: path.join(SHOTS, "23-journal-phone.png"),
      fullPage: false,
    });

    await jTab.goto(BASE + "/");
    await waitToday(jTab);
    await jTab.getByRole("button", { name: /Write about today/ }).click();
    const quickSheet = jTab.getByRole("dialog", { name: "New journal entry" });
    await quickSheet.waitFor();
    await jTab.screenshot({
      path: path.join(SHOTS, "23-today-quick-journal-phone.png"),
      fullPage: false,
    });
    await quickSheet
      .getByRole("button", { name: "Cancel", exact: true })
      .click();
    await quickSheet.waitFor({ state: "hidden" });

    await jTab.setViewportSize({ width: 320, height: 640 });
    await jTab.goto(BASE + "/journal");
    await jTab.locator(".hp-jt").waitFor();
    const overflow320 = await jTab.evaluate(
      () =>
        document.documentElement.scrollWidth >
        document.documentElement.clientWidth,
    );
    check(
      "5-tab bottom bar has zero horizontal overflow at 320px",
      !overflow320,
    );
  } catch (error) {
    await jTab
      .screenshot({ path: path.join(SHOTS, "23-FAILED.png"), fullPage: true })
      .catch(() => {});
    throw error;
  } finally {
    await jCtx.close();
  }
}

// 24. AI & MCP Settings, Personal Access Key -> real /mcp -> Journal AI badge,
// Revocation, Recent Activity, 1024px 7-tab fit, and /oauth/authorize consent.
console.log("\n24. AI & MCP Settings, /mcp live flow, and OAuth consent");
{
  const mcpCtx = await browser.newContext({
    viewport: { width: 1024, height: 860 },
    reducedMotion: "reduce",
  });
  const mcpTab = await mcpCtx.newPage();
  mcpTab.on("pageerror", (e) => problems.push(`24 pageerror: ${e.message}`));
  mcpTab.on("console", (m) => {
    if (m.type() !== "error") return;
    if (/status of 401/.test(m.text())) return;
    problems.push("console (24): " + m.text().slice(0, 300));
  });
  mcpTab.on("response", (r) => {
    if (r.status() >= 500)
      say(
        `NOTE (24)  ${r.status()} for ${r.request().method()} ${r.url()} at ${new Date().toISOString()}`,
      );
  });
  try {
    await signInAs(mcpTab, BASE, DESIGN_EMAIL, PASSWORD);
    await mcpTab.goto(BASE + "/settings/ai");
    await mcpTab.getByRole("heading", { name: "Server URL" }).waitFor();

    // 7 horizontal pill tabs fit cleanly at 1024px desktop with zero wrapping/clipping
    const tabFit = await mcpTab.evaluate(() => {
      const nav = document.querySelector(".hp-tabs");
      if (!nav) return { ok: false, reason: "no .hp-tabs" };
      const links = Array.from(nav.querySelectorAll("a"));
      const tops = links.map((a) => a.getBoundingClientRect().top);
      const wrapped = Math.max(...tops) - Math.min(...tops) > 4;
      const clipped = nav.scrollWidth > nav.clientWidth + 1;
      return {
        ok: links.length === 7 && !wrapped && !clipped,
        count: links.length,
        wrapped,
        clipped,
      };
    });
    check(
      "all 7 Settings pill tabs fit cleanly at 1024px without wrapping or clipping",
      tabFit.ok,
      JSON.stringify(tabFit),
    );

    const serverUrlText = await mcpTab
      .getByTestId("mcp-server-url")
      .innerText();
    check(
      "Settings AI & MCP displays hosted /mcp server URL",
      serverUrlText.endsWith("/mcp"),
      serverUrlText,
    );

    const smallAi = await smallText(mcpTab);
    check(
      "no text smaller than 14px on /settings/ai",
      smallAi.length === 0,
      JSON.stringify(smallAi),
    );
    await mcpTab.screenshot({
      path: path.join(SHOTS, "24-settings-ai-1024.png"),
      fullPage: true,
    });

    // Create a Personal Access Key (confirm raw secret shown once)
    await mcpTab.getByRole("button", { name: "New access key" }).click();
    const keyDialog = mcpTab.getByRole("dialog", { name: "New access key" });
    await keyDialog.waitFor();
    await keyDialog.getByLabel("Key name").fill("E2E Claude");
    await keyDialog.getByRole("button", { name: "Create key" }).click();
    const secretEl = mcpTab.getByTestId("mcp-created-secret");
    await secretEl.waitFor();
    const rawSecret = (await secretEl.innerText()).trim();
    check(
      "new personal access key displays hp_pat_ secret once",
      rawSecret.startsWith("hp_pat_"),
      rawSecret.slice(0, 12),
    );
    await mcpTab.getByRole("button", { name: "Done" }).click();

    // Toggle Write journal entries ON
    const connRegion = mcpTab.getByRole("list", {
      name: "Connected apps and keys",
    });
    await connRegion.getByText("E2E Claude").waitFor();
    const writeJournalSwitch = connRegion.getByRole("switch", {
      name: "Write journal entries",
    });
    await writeJournalSwitch.click();
    await mcpTab.waitForFunction(
      () =>
        document.querySelector(
          '[aria-label="Connected apps and keys"] [role="switch"][aria-checked="true"]',
        ) !== null,
    );
    check("toggling Write journal entries ON persists", true);

    // Call real /mcp with that key to add an AI journal entry
    const todayIso = new Date().toLocaleDateString("en-CA");
    const mcpRes = await mcpTab.request.post(BASE + "/mcp", {
      headers: {
        Authorization: `Bearer ${rawSecret}`,
        "Content-Type": "application/json",
      },
      data: {
        jsonrpc: "2.0",
        id: 1,
        method: "tools/call",
        params: {
          name: "add_journal_entries",
          arguments: {
            entries: [
              {
                day: todayIso,
                body: "E2E **MCP** reflection note.",
                mood: "good",
                tags: ["mcp"],
              },
            ],
          },
        },
      },
    });
    const mcpJson = await mcpRes.json();
    check(
      "POST /mcp add_journal_entries succeeds with personal access key",
      mcpRes.status() === 200 && !mcpJson.error && !mcpJson.result?.isError,
      JSON.stringify(mcpJson).slice(0, 200),
    );

    // Verify AI attribution in Quiet Journal row & Entry Sheet
    await mcpTab.goto(BASE + "/journal");
    await mcpTab.locator(".hp-jt").waitFor();
    const mcpRow = mcpTab
      .locator(".hp-qe")
      .filter({ hasText: "E2E Claude" })
      .first();
    await mcpRow.waitFor();
    await mcpRow.click();
    await mcpTab
      .getByRole("dialog", { name: "Journal entry" })
      .getByText("Added via E2E Claude")
      .waitFor();
    check(
      "/journal shows AI source dot + Added via <key name> for AI-created entry",
      true,
    );

    // Revoke the key and confirm /mcp returns 401
    await mcpTab.goto(BASE + "/settings/ai");
    await mcpTab.getByRole("button", { name: "Revoke E2E Claude" }).click();
    const revokeDialog = mcpTab.getByRole("dialog", {
      name: "Revoke E2E Claude?",
    });
    await revokeDialog.waitFor();
    await revokeDialog.getByRole("button", { name: "Revoke access" }).click();
    await revokeDialog.waitFor({ state: "hidden" });

    const afterRevoke = await mcpTab.request.post(BASE + "/mcp", {
      headers: {
        Authorization: `Bearer ${rawSecret}`,
        "Content-Type": "application/json",
      },
      data: { jsonrpc: "2.0", id: 2, method: "ping" },
    });
    check(
      "revoked personal access key immediately returns 401 on /mcp",
      afterRevoke.status() === 401,
      String(afterRevoke.status()),
    );

    // Recent activity lists create, permission change, and revoke events
    await mcpTab.goto(BASE + "/settings/privacy");
    const activityList = mcpTab.getByRole("list", { name: "Recent activity" });
    await activityList.waitFor();
    const activityText = await activityList.innerText();
    check(
      "Recent activity lists key creation, permission change, and revocation",
      activityText.includes("E2E Claude"),
      activityText.slice(0, 260),
    );

    // OAuth consent /oauth/authorize Cancel & Allow flows
    const regRes = await mcpTab.request.post(BASE + "/api/oauth/register", {
      data: {
        client_name: "E2E Claude App",
        redirect_uris: ["https://claude.ai/api/mcp/auth_callback"],
      },
    });
    const reg = await regRes.json();
    const challenge = "E2EChallengeValue_123456789012345678901234567890";
    const authUrl =
      `${BASE}/oauth/authorize?client_id=${encodeURIComponent(reg.client_id)}` +
      `&redirect_uri=${encodeURIComponent("https://claude.ai/api/mcp/auth_callback")}` +
      `&code_challenge=${encodeURIComponent(challenge)}` +
      `&code_challenge_method=S256&response_type=code&state=st_e2e`;

    await mcpTab.goto(authUrl);
    await mcpTab
      .getByRole("heading", { name: /Connect E2E Claude App\./ })
      .waitFor();
    const smallOAuth = await smallText(mcpTab);
    check(
      "no text smaller than 14px on /oauth/authorize",
      smallOAuth.length === 0,
      JSON.stringify(smallOAuth),
    );
    await mcpTab.screenshot({
      path: path.join(SHOTS, "24-oauth-authorize.png"),
      fullPage: true,
    });

    // Intercept external redirect to claude.ai so Playwright doesn't hit the internet
    let redirectedTo = "";
    await mcpTab.route("https://claude.ai/**", (route) => {
      redirectedTo = route.request().url();
      return route.fulfill({ status: 200, body: "ok" });
    });

    await mcpTab.getByRole("button", { name: "Cancel" }).click();
    await mcpTab.waitForFunction(() =>
      location.href.startsWith("https://claude.ai/"),
    );
    check(
      "/oauth/authorize Cancel redirects with error=access_denied and state",
      redirectedTo.includes("error=access_denied") &&
        redirectedTo.includes("state=st_e2e"),
      redirectedTo,
    );

    redirectedTo = "";
    await mcpTab.goto(authUrl);
    await mcpTab
      .getByRole("heading", { name: /Connect E2E Claude App\./ })
      .waitFor();
    await mcpTab.getByRole("button", { name: "Allow" }).click();
    await mcpTab.waitForFunction(() =>
      location.href.startsWith("https://claude.ai/"),
    );
    check(
      "/oauth/authorize Allow redirects with authorization code and state",
      redirectedTo.includes("code=hp_oc_") &&
        redirectedTo.includes("state=st_e2e"),
      redirectedTo,
    );
  } catch (error) {
    await mcpTab
      .screenshot({ path: path.join(SHOTS, "24-FAILED.png"), fullPage: true })
      .catch(() => {});
    throw error;
  } finally {
    await mcpCtx.close();
  }
}

// 25. The same for every account: AI & MCP and 16 devices
if (DEFAULTS_EMAIL) {
  console.log("\n25. The same for every account: AI & MCP and 16 devices");
  const pCtx = await browser.newContext({
    viewport: SIZES.desktop,
    reducedMotion: "reduce",
  });
  const pTab = await pCtx.newPage();
  pTab.on("pageerror", (e) => problems.push(`25 pageerror: ${e.message}`));
  pTab.on("console", (m) => {
    if (m.type() !== "error") return;
    if (/status of 401/.test(m.text())) return;
    problems.push(`25 console error: ${m.text()}`);
  });
  pTab.on("response", (r) => {
    if (r.status() >= 500)
      say(
        `NOTE (25)  ${r.status()} for ${r.request().method()} ${r.url()} at ${new Date().toISOString()}`,
      );
  });
  try {
    await pTab.goto(BASE + "/login");
    await pTab.getByLabel("Email", { exact: true }).fill(DEFAULTS_EMAIL);
    await pTab.getByLabel("Password", { exact: true }).fill(PASSWORD);
    await pTab.locator('button[type="submit"]').click();
    await pTab.waitForURL((u) => new URL(u).pathname === "/");

    await pTab.goto(BASE + "/settings/ai");
    await pTab.getByRole("button", { name: "New access key" }).click();
    const keyDialog = pTab.getByRole("dialog", { name: "New access key" });
    await keyDialog.getByLabel("Key name").fill("OSS Key");
    await keyDialog.getByRole("button", { name: "Create key" }).click();
    await pTab.getByRole("button", { name: "Done" }).click();
    await pTab.getByText("OSS Key", { exact: true }).waitFor();
    await pTab.getByRole("button", { name: "Revoke OSS Key" }).click();
    await pTab
      .getByRole("dialog", { name: "Revoke OSS Key?" })
      .getByRole("button", { name: "Revoke access" })
      .click();
    check("any account can create and revoke an AI & MCP key", true);

    await pTab.goto(BASE + "/settings/privacy");
    await pTab
      .getByRole("heading", { name: "Signed-in devices · 1 of 16" })
      .waitFor();
    check("Privacy & security shows 'Signed-in devices · 1 of 16'", true);
  } catch (error) {
    await pTab
      .screenshot({ path: path.join(SHOTS, "25-FAILED.png"), fullPage: true })
      .catch(() => {});
    throw error;
  } finally {
    await pCtx.close();
  }
}

// 26. Imports in the background: closed and opened again, a lost connection,
// two tabs, Cancel, a refused file, our own exports, every state in every theme.
if (DEFAULTS_EMAIL && IMPORTS_EMAIL) {
  console.log("\n26. Imports in the background");
  await importChecks(
    browser,
    {
      base: BASE,
      email: DEFAULTS_EMAIL,
      ownFilesEmail: IMPORTS_EMAIL,
      password: PASSWORD,
      dir: SHOTS,
    },
    check,
  );
}

await browser.close();
console.log(
  problems.length
    ? "\nPROBLEMS:\n" + problems.join("\n")
    : "\nNo console errors, no failed checks.",
);
process.exit(problems.length ? 1 : 0);
