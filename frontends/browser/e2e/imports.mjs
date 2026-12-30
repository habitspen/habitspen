// Imports in the background, in a real browser against a real server
// (section 26 of web.mjs; alone: scripts/test_web_e2e.py --only imports).
//
// An import of a small file is over in a moment. To look at one that waits,
// `holdImports` takes the server's one-at-a-time turn away for as long as the
// check needs it (the database lock of backend/app/import_jobs.py).
//
// E2E_LARGE_IMPORT=1 also sends the largest file there may be (about 16 MB).
import { spawn } from "node:child_process";
import { randomUUID } from "node:crypto";
import { readFileSync } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { signIn, SIZES, smallText } from "./design.mjs";
import { checker, launch, steady } from "./steady.mjs";

const HOLD = `
import os, sys, psycopg
url = os.environ["HABITS_OWNER_DATABASE_URL"].replace("postgresql+psycopg://", "postgresql://")
with psycopg.connect(url, autocommit=True) as db:
    db.execute("SELECT pg_advisory_lock(72026117008)")
    print("held", flush=True)
    sys.stdin.read()
`;

/** Nothing is imported until the function this returns is called. */
async function holdImports() {
  const child = spawn(process.env.E2E_PYTHON, ["-c", HOLD], {
    cwd: process.env.E2E_BACKEND_DIR,
    stdio: ["pipe", "pipe", "inherit"],
  });
  await new Promise((resolve, reject) => {
    child.stdout.once("data", resolve);
    child.once("exit", (code) => reject(new Error(`the hold ended: ${code}`)));
  });
  return () =>
    new Promise((resolve) => {
      child.removeAllListeners("exit");
      child.once("exit", resolve);
      child.stdin.end();
    });
}

/** A Habits Pen backup with one habit per name, as a file to choose. */
function backup(names, extra = {}) {
  const habits = names.map((name, position) => ({
    id: randomUUID(),
    name,
    kind: "check",
    weight: 2,
    color: "blue",
    position,
    start_date: "2026-11-01",
    schedule: [{ start: "2026-11-01", weekdays: 127 }],
  }));
  return {
    name: "habits-pen-backup.json",
    mimeType: "application/json",
    buffer: Buffer.from(
      JSON.stringify({
        format: "habits-pen-backup",
        version: 2,
        habits,
        entries: habits.map((habit) => ({
          habit_id: habit.id,
          day: "2026-12-01",
          value: 100,
        })),
        ...extra,
      }),
    ),
  };
}

/** 180 habits with 1,000 days each, 1,000 day notes, 3,000 journal entries. */
function largest() {
  const days = Array.from({ length: 1000 }, (_, i) =>
    new Date(Date.UTC(2026, 11, 1) - i * 86_400_000).toISOString().slice(0, 10),
  );
  const habits = Array.from({ length: 180 }, (_, i) => ({
    id: randomUUID(),
    name: `Large ${i}`,
    kind: "check",
    start_date: days.at(-1),
    schedule: [{ start: days.at(-1), weekdays: 127 }],
  }));
  return {
    name: "largest.json",
    mimeType: "application/json",
    buffer: Buffer.from(
      JSON.stringify({
        format: "habits-pen-backup",
        version: 2,
        habits,
        entries: habits.flatMap((habit) =>
          days.map((day) => ({ habit_id: habit.id, day, value: 100 })),
        ),
        day_notes: days.map((day) => ({ day, note: "a note of the day" })),
        journal_entries: Array.from({ length: 3000 }, (_, i) => ({
          day: days[i % 900],
          entry_at: 1764590400000 + i,
          body: "some words ".repeat(8),
        })),
      }),
    ),
  };
}

export async function importChecks(
  browser,
  { base, email, ownFilesEmail, password, dir },
  report,
) {
  const { check, eventually } = checker(report);
  const open = [];
  /** Another computer (or phone) signed in to the same account. */
  const device = async (viewport = SIZES.desktop, account = email) => {
    const context = await browser.newContext({
      viewport,
      reducedMotion: "reduce",
    });
    open.push(context);
    const page = await context.newPage();
    page.on("pageerror", (e) => check("26 no page error", false, e.message));
    await signIn(page, base, account, password);
    return page;
  };
  const dialog = (page) => page.getByRole("dialog", { name: "Import data" });
  const says = (page, text) => dialog(page).getByText(text).first().waitFor();
  const openDialog = async (page) => {
    if (!page.url().endsWith("/settings/data")) {
      await page.goto(base + "/settings/data");
    }
    await page.getByRole("button", { name: "Import data" }).click();
    await dialog(page).waitFor();
  };
  const choose = async (page, file) => {
    await dialog(page).locator('input[type="file"]').setInputFiles(file);
    await dialog(page).getByRole("radio", { name: /Merge/ }).waitFor();
  };
  const press = (page, name) =>
    dialog(page).getByRole("button", { name, exact: true }).click();
  const habitsNamed = (page, name) =>
    page.evaluate(async (name) => {
      const habits = await (await fetch("/api/habits")).json();
      return habits.filter((habit) => habit.name === name).length;
    }, name);

  let release = null;
  try {
    const desk = await device();
    let sent = 0;
    desk.on("request", (r) => {
      if (r.method() === "POST" && r.url().endsWith("/api/import")) sent += 1;
    });

    // Closing, reloading, and the same import on another computer.
    release = await holdImports();
    await openDialog(desk);
    await choose(desk, backup(["Import cancelled"]));
    await press(desk, "Import");
    await says(desk, "Your import is waiting for its turn.");
    await desk.reload();
    await openDialog(desk);
    await says(desk, "Your import is waiting for its turn.");
    check("a reloaded page finds the import again", true);

    const phone = await device(SIZES.phone);
    await openDialog(phone);
    await says(phone, "Your import is waiting for its turn.");
    check("another device shows the same import", true);
    await phone.screenshot({ path: path.join(dir, "26-import-phone.png") });
    const wide = await phone.evaluate(
      () => document.documentElement.scrollWidth > innerWidth,
    );
    check("the import fits a phone's width", !wide);

    // Cancel, there; both see it, and nothing was imported.
    await press(phone, "Cancel import");
    await says(phone, "Import cancelled. Nothing changed.");
    await says(desk, "Import cancelled. Nothing changed.");
    check("Cancel works from another device, and both say so", true);

    // The connection breaks after the file arrived.
    const cut = async (route) => {
      await route.fetch();
      await route.abort();
    };
    await desk.route("**/api/import", cut);
    await choose(desk, backup(["Import survived"]));
    sent = 0;
    await press(desk, "Import");
    await says(desk, "Your import is waiting for its turn.");
    await desk.unroute("**/api/import", cut);
    check(
      "a lost connection after sending: found again, sent once",
      sent === 1,
    );

    // A second tab wants to import too.
    const tab = await desk.context().newPage();
    let refused = false;
    await tab.route("**/api/imports/current", (route) =>
      refused ? route.continue() : route.fulfill({ json: null }),
    );
    tab.on("response", (r) => {
      if (r.url().endsWith("/api/import") && r.status() === 409) refused = true;
    });
    await openDialog(tab);
    await choose(tab, backup(["Import of the second tab"]));
    await press(tab, "Import");
    await says(tab, "Your import is waiting for its turn.");
    check(
      "a second import at once is refused, and the first one shown",
      refused,
    );
    await tab.close();

    // Closed and gone to another page: the message comes there.
    await press(desk, "Close");
    await dialog(desk).waitFor({ state: "hidden" });
    await desk.getByRole("link", { name: "Today" }).first().click();
    await desk.waitForURL(base + "/");
    await release();
    release = null;
    await desk
      .locator(".hp-toast")
      .filter({ hasText: "Imported 1 habit, 1 entry" })
      .waitFor({ timeout: 20_000 });
    await desk.getByText("Import survived").first().waitFor();
    check("it says so where it was started, and Today shows the habit", true);
    await eventually(
      "the habit is there once, the cancelled and refused ones not at all",
      async () =>
        (await habitsNamed(desk, "Import survived")) === 1 &&
        (await habitsNamed(desk, "Import cancelled")) === 0 &&
        (await habitsNamed(desk, "Import of the second tab")) === 0,
    );

    // A file the server refuses, then Replace all.
    await openDialog(desk);
    await dialog(desk)
      .getByText(/Last import, /)
      .waitFor();
    check("the dialog tells how the last import went", true);
    await choose(desk, backup(["x".repeat(300)]));
    await press(desk, "Import");
    const alert = dialog(desk).getByRole("alert");
    await alert.waitFor();
    const why = await alert.innerText();
    check(
      "a refused file says why, and that nothing changed",
      why.length > 30 && why.endsWith("Nothing changed."),
      why,
    );
    await choose(desk, backup(["Import replaced"]));
    await dialog(desk)
      .getByRole("radio", { name: /Replace all/ })
      .check();
    await press(desk, "Import");
    await says(desk, /Changes you make until it.s done are replaced too/);
    await desk.screenshot({ path: path.join(dir, "26-import-replace.png") });
    await press(desk, "Confirm replace & import");
    await says(desk, "Imported 1 habit, 1 entry, and 0 journal entries.");
    await eventually(
      "Replace all leaves only the file's habits",
      async () =>
        (await habitsNamed(desk, "Import replaced")) === 1 &&
        (await habitsNamed(desk, "Import survived")) === 0,
    );
    await press(desk, "Done");

    // There and back: the import reads what the server exports.
    const own = JSON.parse(
      readFileSync(
        new URL("../../../shared/import-cases/own-csv.json", import.meta.url),
        "utf8",
      ),
    );
    const page = await device(SIZES.desktop, ownFilesEmail);
    const get = (address) =>
      page.evaluate(async (address) => {
        const text = await (await fetch(address)).text();
        return text.replace(/^\uFEFF/, "");
      }, address);
    const replaceWith = async (name, text, outcome) => {
      const mimeType = name.endsWith("json") ? "application/json" : "text/csv";
      await choose(page, { name, mimeType, buffer: Buffer.from(text) });
      await dialog(page)
        .getByRole("radio", { name: /Replace all/ })
        .check();
      await press(page, "Import");
      await press(page, "Confirm replace & import");
      await says(page, outcome);
      await press(page, "Import another file");
    };
    await openDialog(page);
    await replaceWith(
      "backup.json",
      JSON.stringify(own.backup),
      "Imported 4 habits, 7 entries, and 3 journal entries.",
    );
    const groups = JSON.parse(await get("/api/groups"));
    const grouped = JSON.parse(await get("/api/habits")).map(
      (habit) => groups.find((group) => group.id === habit.group_id)?.name,
    );
    check(
      "a backup brings its groups back, with the habits in them",
      JSON.stringify(grouped) ===
        JSON.stringify(["Health", undefined, "=Sum", "=Sum"]),
      JSON.stringify({ groups, grouped }),
    );
    const habitsCsv = await get("/api/export/entries.csv");
    const journalCsv = await get("/api/export/journal.csv");
    await choose(page, {
      name: "habits-journal.csv",
      mimeType: "text/csv",
      buffer: Buffer.from(journalCsv),
    });
    await says(page, "2 entries lose their links to a habit or routine.");
    await page.screenshot({ path: path.join(dir, "26-import-own-csv.png") });
    await replaceWith(
      "habits-export.csv",
      habitsCsv,
      "Imported 4 habits, 7 entries, and 0 journal entries.",
    );
    const habitsAgain = await get("/api/export/entries.csv");
    check(
      "the habits CSV, imported, is exported again as it was",
      habitsCsv.length > 500 && habitsAgain === habitsCsv,
      habitsAgain,
    );
    await replaceWith(
      "habits-journal.csv",
      journalCsv,
      "Imported 0 habits, 0 entries, and 3 journal entries.",
    );
    const journalAgain = await get("/api/export/journal.csv");
    const withoutLinks = journalCsv
      .replace('habit,"Read, slowly"', ",")
      .replace("routine,Morning", ",");
    check(
      "the journal CSV too, except its links",
      withoutLinks !== journalCsv && journalAgain === withoutLinks,
      journalAgain,
    );

    // Every state in every theme (the server's answers made up).
    const now = Date.now();
    let state = "waiting";
    const made = () => ({
      id: "00000000-0000-4000-8000-000000000000",
      state,
      mode: "replace",
      size: 1000,
      created_at: now,
      started_at: now,
      finished_at: state === "done" ? now : null,
      counts: {
        categories: 2,
        habits: 14,
        entries: 3906,
        day_notes: 0,
        journals: 1,
        journal_entries: 303,
        journal_prompts: 0,
      },
      message: null,
    });
    await desk.route("**/api/imports/**", (route) =>
      route.fulfill({ json: made() }),
    );
    const small = new Set();
    const faint = [];
    for (const theme of ["light", "dark", "black", "glass"]) {
      state = "waiting";
      await desk.evaluate((t) => localStorage.setItem("hp-theme", t), theme);
      await desk.goto(base + "/settings/data");
      await openDialog(desk);
      for (const [next, words] of [
        ["waiting", "Your import is waiting for its turn."],
        ["running", "Importing…"],
        ["saving", "Almost done…"],
        ["done", "Imported 14 habits, 3,906 entries, and 303 journal entries."],
      ]) {
        state = next;
        await says(desk, words);
        await steady(desk);
        await desk.screenshot({
          path: path.join(dir, `26-import-${theme}-${next}.png`),
        });
        for (const found of await smallText(desk)) small.add(found);
        for (const found of await dialog(desk).evaluate(contrasts)) {
          if (found.ratio < 4.5) faint.push({ theme, next, ...found });
        }
      }
    }
    check(
      "nothing in the import dialog is under 14 px",
      small.size === 0,
      [...small].join("; "),
    );
    check(
      "every text of it is readable (4.5:1) in all four themes",
      faint.length === 0,
      JSON.stringify(faint.slice(0, 5)),
    );
    await desk.unroute("**/api/imports/**");
    await desk.evaluate(() => localStorage.setItem("hp-theme", "light"));

    if (process.env.E2E_LARGE_IMPORT) {
      const seen = [];
      const began = Date.now();
      const file = largest();
      console.log(
        `  largest file: ${(file.buffer.length / 1e6).toFixed(1)} MB`,
      );
      await desk.goto(base + "/settings/data");
      await openDialog(desk);
      await choose(desk, file);
      await press(desk, "Import");
      const line = dialog(desk).getByRole("status").first();
      while (!seen.at(-1)?.[1].startsWith("Imported")) {
        const words = await line.innerText().catch(() => "");
        if (words && words !== seen.at(-1)?.[1]) {
          seen.push([((Date.now() - began) / 1000).toFixed(1), words]);
        }
        if (Date.now() - began > 240_000) break;
        await new Promise((r) => setTimeout(r, 200));
      }
      for (const [at, words] of seen) console.log(`  ${at} s  ${words}`);
      check(
        "the largest file arrives, and says how much it held",
        seen.at(-1)?.[1] ===
          "Imported 180 habits, 180,000 entries, and 3,000 journal entries.",
        JSON.stringify(seen),
      );
    }
  } catch (error) {
    for (const context of open)
      for (const [n, page] of context.pages().entries())
        await page
          .screenshot({ path: path.join(dir, `26-FAILED-${n}.png`) })
          .catch(() => {});
    throw error;
  } finally {
    await release?.();
    for (const context of open) await context.close();
  }
}

/** In the page: each text of the dialog with its contrast to what is behind. */
function contrasts(root) {
  const canvas = document.createElement("canvas").getContext("2d", {
    willReadFrequently: true,
  });
  const rgba = (colour) => {
    canvas.clearRect(0, 0, 1, 1);
    canvas.fillStyle = colour;
    canvas.fillRect(0, 0, 1, 1);
    const [r, g, b, a] = canvas.getImageData(0, 0, 1, 1).data;
    return [r, g, b, a / 255];
  };
  const over = (top, below) =>
    [0, 1, 2].map((i) => top[i] * top[3] + below[i] * (1 - top[3]));
  const light = (colour) => {
    const [r, g, b] = colour.map((v) => {
      const c = v / 255;
      return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
    });
    return 0.2126 * r + 0.7152 * g + 0.0722 * b;
  };
  const behind = (element) => {
    const layers = [];
    for (let at = element; at; at = at.parentElement)
      layers.unshift(rgba(getComputedStyle(at).backgroundColor));
    return layers.reduce((below, top) => over(top, below), [255, 255, 255]);
  };
  const out = [];
  const texts = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
  while (texts.nextNode()) {
    const text = texts.currentNode.textContent.trim();
    const element = texts.currentNode.parentElement;
    if (!text || !element.checkVisibility({ visibilityProperty: true }))
      continue;
    const back = behind(element);
    const front = over(rgba(getComputedStyle(element).color), back);
    const [a, b] = [light(front), light(back)].sort((x, y) => y - x);
    out.push({
      text: text.slice(0, 40),
      ratio: Number(((a + 0.05) / (b + 0.05)).toFixed(2)),
    });
  }
  return out;
}

// Alone: scripts/test_web_e2e.py --only imports
if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const channel =
    process.env.E2E_BROWSER ??
    (process.platform === "win32" ? "msedge" : "chrome");
  const browser = await launch(channel);
  let failed = 0;
  try {
    await importChecks(
      browser,
      {
        base: process.env.E2E_BASE_URL,
        email: process.env.E2E_DEFAULTS_EMAIL,
        ownFilesEmail: process.env.E2E_IMPORTS_EMAIL,
        password: process.env.E2E_PASSWORD,
        dir: path.join(path.dirname(fileURLToPath(import.meta.url)), "shots"),
      },
      (name, ok, detail = "") => {
        console.log(
          `${ok ? "PASS" : "FAIL"}  ${name}${ok ? "" : `  -> ${detail}`}`,
        );
        if (!ok) failed += 1;
      },
    );
  } finally {
    await browser.close();
  }
  process.exit(failed ? 1 : 0);
}
