// What keeps the browser tests from passing or failing by chance.
//
// A test that looks at the page a fixed time after a click passes on a quick
// computer and fails on a busy one. So nothing here counts on time passing:
//
// - `checker` gives `check` (something already known) and `eventually`, which
//   looks again until the thing is true. If it never becomes true, it fails:
//   a slow page is not a fault, a wrong one is.
// - `steady(page)` waits until the page stands still: every request answered,
//   every animation that ends ended, and what is on it drawn.
// - Leaving a page, reloading it, or asking the server directly waits for what
//   the page is still saving. The app shows a change before the server has it,
//   so a quick test would ask too early, or cut the saving off.
// - `launch` starts the browser. With E2E_SLOW=6 every page gets a sixth of
//   the computer (scripts/test_web_e2e.py --slow 6): what only works on a quick
//   one fails there every time, not now and then.
//
// Don't add `waitForTimeout` to a test. Where time itself is the point (a
// message that leaves after some seconds), wait for what should happen.
import { chromium } from "playwright-core";

const SLOW = Number(process.env.E2E_SLOW ?? 1);
/** How long something may take before it counts as never. */
export const PATIENCE = 20_000 * Math.min(Math.max(SLOW, 1), 3);

const pending = new WeakMap();

function watch(page) {
  const open = new Set();
  pending.set(page, open);
  page.on("request", (request) => open.add(request));
  for (const over of ["requestfinished", "requestfailed"])
    page.on(over, (request) => open.delete(request));
  // A document that is left takes its unanswered requests with it.
  page.on("framenavigated", (frame) => {
    if (frame === page.mainFrame()) open.clear();
  });
}

/** Wait until the server has answered every change this page has sent. */
async function saved(page) {
  // A click's request leaves within a frame. A page that is gone has none.
  await page
    .evaluate(() => new Promise(requestAnimationFrame))
    .catch(() => undefined);
  const saving = () =>
    [...(pending.get(page) ?? [])].some((r) => r.method() !== "GET");
  const until = Date.now() + PATIENCE;
  while (saving() && Date.now() < until)
    await new Promise((r) => setTimeout(r, 25));
}

function saveFirst(page) {
  for (const name of ["goto", "reload"]) {
    const leave = page[name].bind(page);
    page[name] = async (...args) => {
      await saved(page);
      return leave(...args);
    };
  }
  const direct = page.request;
  Object.defineProperty(page, "request", {
    value: new Proxy(direct, {
      get(target, name) {
        const found = target[name];
        if (typeof found !== "function") return found;
        return async (...args) => {
          await saved(page);
          return found.apply(target, args);
        };
      },
    }),
  });
}

export async function launch(channel) {
  const browser = await chromium.launch({ channel, headless: true });
  const newContext = browser.newContext.bind(browser);
  browser.newContext = async (options) => {
    const context = await newContext(options);
    context.setDefaultTimeout(PATIENCE * 2);
    context.on("page", (page) => {
      watch(page);
      saveFirst(page);
    });
    if (SLOW > 1) {
      const newPage = context.newPage.bind(context);
      context.newPage = async () => {
        const page = await newPage();
        const session = await context.newCDPSession(page);
        await session.send("Emulation.setCPUThrottlingRate", { rate: SLOW });
        return page;
      };
    }
    return context;
  };
  return browser;
}

/** Wait until nothing on the page moves or is on its way. */
export async function steady(page) {
  const until = Date.now() + PATIENCE;
  let still = 0;
  while (still < 2 && Date.now() < until) {
    const busy =
      (pending.get(page)?.size ?? 0) > 0 ||
      (await page
        .evaluate(async () => {
          await document.fonts.ready;
          // Two frames: what the last change set off has begun by then.
          for (let i = 0; i < 2; i++) await new Promise(requestAnimationFrame);
          return document.getAnimations().some((a) => {
            const end = a.effect?.getComputedTiming().endTime;
            return a.playState === "running" && end !== Infinity;
          });
        })
        // The page was left while we looked.
        .catch(() => true));
    still = busy ? 0 : still + 1;
    if (busy) await new Promise((r) => setTimeout(r, 25));
  }
}

/**
 * Notes every animation and transition of the page from now on, as it starts.
 * Looking at what runs right now misses a short one on a busy computer.
 * Returns `begun(selector)`: what started on elements that match, as
 * {name, delay, duration} (no duration: it jumped to its end), and `forget()`.
 */
export async function recordMotion(page) {
  await page.addInitScript(() => {
    window.motionBegun = [];
    const note = (event) => {
      const name = event.animationName ?? event.propertyName;
      const timing = event.target
        .getAnimations()
        .find((a) => (a.animationName ?? a.transitionProperty) === name)
        ?.effect.getTiming();
      window.motionBegun.push({
        on: event.target,
        name,
        delay: timing?.delay,
        duration: timing?.duration,
      });
    };
    document.addEventListener("animationstart", note, true);
    document.addEventListener("transitionrun", note, true);
  });
  return {
    begun: (selector) =>
      page.evaluate(
        (wanted) =>
          window.motionBegun
            .filter(({ on }) => on.matches(wanted))
            .map(({ name, delay, duration }) => ({ name, delay, duration })),
        selector,
      ),
    forget: () =>
      page.evaluate(() => {
        window.motionBegun.length = 0;
      }),
  };
}

const value = (what) => (typeof what === "function" ? what() : what);

/** `check` and `eventually`, which report each result to `report(name, ok, detail)`. */
export function checker(report) {
  const check = (name, ok, detail = "") => report(name, Boolean(ok), detail);
  const eventually = async (name, isTrue, detail = "") => {
    const until = Date.now() + PATIENCE;
    let ok = false;
    let fault = "";
    for (;;) {
      try {
        ok = Boolean(await isTrue());
        fault = "";
      } catch (error) {
        // An element that isn't there yet, or a page that is being left.
        ok = false;
        fault = String(error).split("\n")[0];
      }
      if (ok || Date.now() > until) break;
      await new Promise((r) => setTimeout(r, 50));
    }
    let said = "";
    if (!ok)
      said = fault || (await Promise.resolve(value(detail)).catch(String));
    report(name, ok, said);
  };
  return { check, eventually };
}
