import { describe, expect, it } from "vitest";
import { declaration, readSrc, ruleBody } from "./testing/css";

/*
 * The small-screen and touch-target rules of the WCAG sweep, read from the
 * stylesheets and sources that ship: a 320 px phone must have no sideways
 * scroll, every control has a 44 x 44 touch target, and the rail stays
 * usable in a short window. (The 182-check browser test, e2e/web.mjs, looks at
 * the real layout; these guard the rules that make it work.)
 */
describe("small screens: nothing is a fixed width that can overflow 320 px", () => {
  const today = readSrc("app/today.css");
  const app = readSrc("app/app.css");
  const site = readSrc("app/site.css");

  it("keeps Today's week strip and month calendar fluid on 320 px phones", () => {
    const week = ruleBody(today, ".hp-week");
    expect(declaration(week, "display")).toBe("grid");
    expect(declaration(week, "grid-template-columns")).toBe(
      "repeat(7, minmax(0, 1fr))",
    );
    const mcal = ruleBody(today, ".hp-mcal");
    expect(declaration(mcal, "grid-template-columns")).toBe(
      "repeat(7, minmax(0, 1fr))",
    );
    const mcalDay = ruleBody(today, ".hp-mcal__day");
    expect(declaration(mcalDay, "width")).toBe("min(40px, 100%)");
  });

  it("makes the icon and day grids fluid", () => {
    for (const selector of [".hp-grid7", ".hp-icongrid"]) {
      const columns = declaration(
        ruleBody(app, selector),
        "grid-template-columns",
      );
      expect(columns, selector).toMatch(/^repeat\(\d, minmax\(0, 1fr\)\)$/);
    }
    expect(app).toContain("repeat(8, minmax(0, 1fr))");
    expect(app).not.toMatch(/grid-template-columns:\s*repeat\(\d, 44px\)/);
  });

  it("keeps a month calendar's week rows inside its seven columns", () => {
    // CalGrid wraps each week in a `row` for screen readers; without this
    // the row is a block and its seven days pile into the first column
    // (bug-fix prompt 10b).
    expect(declaration(ruleBody(app, ".hp-cal"), "grid-template-columns")).toBe(
      "repeat(7, minmax(0, 1fr))",
    );
    expect(declaration(ruleBody(app, ".hp-cal__row"), "display")).toBe(
      "contents",
    );
  });

  it("clips the landing page sideways and tucks the hero badges in on a phone", () => {
    expect(declaration(ruleBody(site, ".hp-site"), "overflow-x")).toBe("clip");
    expect(site).toMatch(/@media \(max-width: 480px\)[^]*\.hp-f4[^]*left: 0/);
    expect(site).toMatch(/@media \(max-width: 480px\)[^]*\.hp-f3[^]*right: 0/);
  });

  it("keeps the account button reachable in a 600 px window", () => {
    expect(app).not.toContain("min-height: 640px");
    const rail = /\.hp-rail \{\s*position: sticky;[^}]*\}/.exec(app)![0];
    expect(rail).toContain("height: 100dvh");
    expect(rail).toContain("overflow-y: auto");
  });
});

describe("touch targets are 44 x 44", () => {
  const app = readSrc("app/app.css");
  const today = readSrc("app/today.css");

  it("has a transparent 44 px layer for controls whose picture is smaller", () => {
    const after = ruleBody(app, ".hp-hit::after");
    expect(declaration(after, "width")).toBe("max(100%, 44px)");
    expect(declaration(after, "height")).toBe("max(100%, 44px)");
  });

  it("sizes the Today controls", () => {
    const week = readSrc("components/today/week-header.tsx");
    expect(week).toContain("hp-mcal__day hp-hit");
    expect(week).toContain("hp-week__day hp-press-btn hp-hit");
    const carousel = readSrc("components/today/routine-carousel.tsx");
    expect(carousel).toContain("hp-sn-dot hp-hit");
    expect(declaration(ruleBody(today, ".hp-sn-hm"), "min-height")).toBe(
      "44px",
    );
    const grid = readSrc("components/today/habit-grid.tsx");
    expect(grid).toContain("hp-ck hp-hit");
    expect(grid).toContain("hp-b hp-hit");
    expect(grid).toContain("hp-b is-sl hp-hit");
    expect(grid).toContain("hp-rs hp-hit");
  });

  it("lets a calendar day's touch layer cover the gaps around it", () => {
    // A tap between two days opens the nearer one, as on Android.
    const cal = ruleBody(app, ".hp-cal__day.hp-hit::after");
    expect(declaration(cal, "width")).toBe("max(calc(100% + 6px), 44px)");
    expect(declaration(cal, "height")).toBe("max(calc(100% + 6px), 44px)");
    expect(
      declaration(ruleBody(today, ".hp-week__day.hp-hit::after"), "width"),
    ).toBe("max(calc(100% + 6px), 44px)");
    expect(declaration(ruleBody(today, ".hp-mcal"), "container-type")).toBe(
      "inline-size",
    );
    expect(
      declaration(ruleBody(today, ".hp-mcal__day.hp-hit::after"), "width"),
    ).toBe("max(calc((100cqw - 24px) / 7 + 4px), 44px)");
    const detail = readSrc("components/habits/habit-detail-screen.tsx");
    expect(detail).toContain('className="hp-cal__day hp-hit"');
  });

  it("sizes the heatmap's year buttons", () => {
    const stats = readSrc("components/stats/stats-screen.tsx");
    expect(stats).not.toMatch(/width: 34,/);
    expect(stats).not.toMatch(/height: 34,/);
  });
});

describe("reduced motion keeps short fades", () => {
  it("limits what still transitions to 120 ms", () => {
    const css = readSrc("app/globals.css");
    const block = /html\[data-motion="reduce"\] \*,[^{]*\{([^}]*)\}/.exec(css)!;
    expect(block[1]).toContain("animation: none !important");
    expect(block[1]).toContain("transition-duration: 120ms !important");
    expect(block[1]).toMatch(/transition-property:\s*opacity,/);
    // Nothing slides or scales: transform is not in the list.
    expect(block[1]).not.toMatch(/transition-property:[^;]*transform/);
  });
});

describe("toast placement", () => {
  it("sits low on a phone when the bottom bar is hidden", () => {
    const css = readSrc("app/app.css");
    expect(css).toMatch(
      /@media \(max-width: 1023\.98px\) \{\s*\.hp-toast\[data-bar-hidden="true"\] \{\s*bottom: calc\(24px \+ env\(safe-area-inset-bottom\)\);/,
    );
  });
});

describe("typography floor (>= 14px everywhere, no weight 800, U7)", () => {
  const sheets = [
    "app/globals.css",
    "app/habits-pen.css",
    "app/today.css",
    "app/site.css",
    "app/app.css",
  ] as const;

  it("never declares font-size below 14px in any stylesheet", () => {
    for (const file of sheets) {
      const css = readSrc(file).replace(/\/\*[\s\S]*?\*\//g, "");
      const matches = [...css.matchAll(/font-size\s*:\s*([0-9.]+)px/g)];
      for (const m of matches) {
        const px = Number(m[1]);
        expect(px, `${file}: font-size ${m[0]}`).toBeGreaterThanOrEqual(14);
      }
      // Also check font shorthand: e.g. `font: 600 13px ...`
      const shortMatches = [
        ...css.matchAll(/(?:^|[;{\s])font\s*:\s*[^;]*?\b([0-9.]+)px/g),
      ];
      for (const m of shortMatches) {
        const px = Number(m[1]);
        expect(px, `${file}: font shorthand ${m[0]}`).toBeGreaterThanOrEqual(
          14,
        );
      }
    }
  });

  it("never uses font-weight 800", () => {
    for (const file of sheets) {
      const css = readSrc(file).replace(/\/\*[\s\S]*?\*\//g, "");
      expect(css, file).not.toMatch(/font-weight\s*:\s*800\b/);
    }
  });
});
