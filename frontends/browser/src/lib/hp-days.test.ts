import { describe, expect, it } from "vitest";
import {
  AA_TEXT,
  AA_UI,
  composite,
  contrastRatio,
  parseColor,
} from "./contrast";
import {
  autoRoutineIcon,
  clockOf,
  clockToMins,
  DISABLED_BG,
  DISABLED_TEXT,
  daysText,
  daysToMask,
  HABIT_ICON_CHOICES,
  HABIT_ICON_GROUPS,
  HP_PALETTE,
  isHabitIcon,
  isRoutineIcon,
  LOG_TYPES,
  maskToDays,
  minsToClock,
  normalizeColor,
  normalizeRoutineVibe,
  paletteEntry,
  resolveRoutineIcon,
  ROUTINE_ICON_CHOICES,
  ROUTINE_VIBES,
  routineAlertText,
  timeText,
} from "./hp-days";
import { readFileSync } from "node:fs";
import { initialsOf } from "./initials";
import { LANDING_COLORS } from "./site-colors";
import { SHADES, shadeTextColor } from "./stats-view";
import {
  declaration,
  readAndroidTheme,
  readSrc,
  rootVar,
  ruleBody,
  themeVar,
} from "./testing/css";
import { breakpointOf } from "./use-breakpoint";

/** The icon names every app offers (shared/habit-icons.json). */
const SHARED_ICONS = JSON.parse(
  readFileSync(
    new URL("../../../../shared/habit-icons.json", import.meta.url),
    "utf8",
  ),
) as {
  habit_groups: { name: string; icons: { name: string; label: string }[] }[];
  routine_icons: { name: string; label: string }[];
};

describe("the Habits Pen design's shared words", () => {
  it("reads a set of days (Monday first)", () => {
    expect(daysText([1, 1, 1, 1, 1, 1, 1])).toBe("Every day");
    expect(daysText([0, 0, 0, 0, 0, 0, 0])).toBe("No days");
    expect(daysText([1, 1, 1, 1, 1, 0, 0])).toBe("Weekdays");
    expect(daysText([0, 0, 0, 0, 0, 1, 1])).toBe("Weekends");
    expect(daysText([1, 0, 1, 0, 0, 0, 0])).toBe("Mon, Wed");
    expect(daysText([1, 1, 1, 1, 0, 0, 1])).toBe("5 days a week");
  });

  it("reads a time of day on a 12-hour clock", () => {
    expect(clockOf(390)).toEqual({ clock: "6:30", ampm: "AM" });
    expect(clockOf(0)).toEqual({ clock: "12:00", ampm: "AM" });
    expect(clockOf(780)).toEqual({ clock: "1:00", ampm: "PM" });
    expect(timeText(1350)).toBe("10:30 PM");
  });

  it("has the design's nine dual Light/Dark colours, red kept apart from error red", () => {
    expect(HP_PALETTE).toHaveLength(9);
    expect(HP_PALETTE.map((p) => p.color)).not.toContain("#B91C1C");
    expect(paletteEntry("gray")).toMatchObject({
      key: "gray",
      name: "Gray",
      light: "#52525B",
      dark: "#A1A1AA",
      color: "#52525B",
      tint: "#E4E4E7",
    });
    expect(paletteEntry("orange")).toMatchObject({
      light: "#C2410C",
      dark: "#FB923C",
    });
  });

  it("provides the 20 routine icon choices and auto-picks icons from start_time", () => {
    expect(ROUTINE_ICON_CHOICES.map((c) => c)).toEqual(
      SHARED_ICONS.routine_icons,
    );
    expect(isRoutineIcon("sunrise")).toBe(true);
    expect(isRoutineIcon("water")).toBe(false);
    expect(autoRoutineIcon("07:00")).toBe("sunrise");
    expect(autoRoutineIcon("11:59")).toBe("sunrise");
    expect(autoRoutineIcon("12:00")).toBe("sun");
    expect(autoRoutineIcon("17:59")).toBe("sun");
    expect(autoRoutineIcon("18:00")).toBe("moon");
    expect(autoRoutineIcon("04:30")).toBe("moon");
    expect(autoRoutineIcon(null)).toBe("clock");
    expect(autoRoutineIcon("")).toBe("clock");
    expect(resolveRoutineIcon("sun", "07:00")).toBe("sun");
    expect(resolveRoutineIcon("", "07:00")).toBe("sunrise");
    expect(resolveRoutineIcon(undefined, null)).toBe("clock");
  });

  it("maps server and legacy colour names onto the nine palette colours", () => {
    for (const p of HP_PALETTE) {
      expect(normalizeColor(p.key)).toBe(p.key);
    }
    expect(normalizeColor("sky")).toBe("aqua");
    expect(normalizeColor("teal")).toBe("aqua");
    expect(normalizeColor("purple")).toBe("violet");
    expect(normalizeColor("pink")).toBe("magenta");
    expect(normalizeColor("amber")).toBe("yellow");
    expect(normalizeColor("emerald")).toBe("green");
    expect(normalizeColor("grey")).toBe("gray");
    expect(normalizeColor("unknown")).toBe("blue");
    expect(normalizeColor("unknown", "gray")).toBe("gray");
  });

  it("converts weekday masks and 24-hour clocks", () => {
    expect(maskToDays(127)).toEqual([1, 1, 1, 1, 1, 1, 1]);
    expect(maskToDays(31)).toEqual([1, 1, 1, 1, 1, 0, 0]);
    expect(maskToDays(96)).toEqual([0, 0, 0, 0, 0, 1, 1]);
    expect(daysToMask([1, 0, 1, 0, 1, 0, 0])).toBe(21);
    expect(minsToClock(0)).toBe("00:00");
    expect(minsToClock(5 * 60 + 20)).toBe("05:20");
    expect(minsToClock(1439)).toBe("23:59");
    expect(clockToMins("05:20")).toBe(320);
    expect(clockToMins("24:00")).toBeNull();
    expect(clockToMins(null)).toBeNull();
    // 81 icons, the server's HABIT_ICONS after migration 0023.
    expect(HABIT_ICON_CHOICES).toHaveLength(81);
    expect(isHabitIcon("water")).toBe(true);
    expect(isHabitIcon("")).toBe(false);
    expect(isHabitIcon("sparkle")).toBe(false);
  });

  it("names the breakpoints as app.css does", () => {
    expect(breakpointOf(390)).toBe("phone");
    expect(breakpointOf(1023)).toBe("phone");
    expect(breakpointOf(1024)).toBe("desktop");
    expect(breakpointOf(1799)).toBe("desktop");
    expect(breakpointOf(1800)).toBe("ultra");
    expect(breakpointOf(2560)).toBe("ultra");
  });

  it("makes the rail's initials from the name, else the email", () => {
    expect(initialsOf("Sharjeel Ahmed Asif", "x@example.com")).toBe("SA");
    expect(initialsOf("ana", "x@example.com")).toBe("A");
    expect(initialsOf("  ", "zed@example.com")).toBe("Z");
    expect(initialsOf(null, null)).toBe("");
  });

  it("offers the server's 81 habit icons in groups, each once, with words for screen readers", () => {
    expect(HABIT_ICON_GROUPS).toEqual(SHARED_ICONS.habit_groups);
    expect(HABIT_ICON_CHOICES).toEqual(
      SHARED_ICONS.habit_groups.flatMap((g) => g.icons),
    );
    expect(new Set(HABIT_ICON_CHOICES.map((c) => c.label)).size).toBe(81);
    for (const choice of HABIT_ICON_CHOICES) {
      expect(isHabitIcon(choice.name)).toBe(true);
    }
    expect(isHabitIcon("check")).toBe(false);
  });

  it("tells the truth about Avoid habits (D1)", () => {
    expect(LOG_TYPES.find((t) => t.id === "avoid")?.hint).toBe(
      "Mark each day clean or slipped.",
    );
  });

  it("offers None (sound only) as a routine vibration and says how a routine rings (D5)", () => {
    expect(ROUTINE_VIBES.map((v) => v.id)).toEqual([
      "none",
      "heartbeat",
      "pulse",
      "long_wave",
      "rapid",
    ]);
    expect(ROUTINE_VIBES[0]).toMatchObject({
      name: "None",
      desc: "Sound only",
    });
    expect(normalizeRoutineVibe("none")).toBe("none");
    expect(normalizeRoutineVibe("buzz")).toBe("pulse");
    expect(routineAlertText("silent", "none")).toBe("Silent · Banner only");
    expect(routineAlertText("chime", "none")).toBe("Chime · No vibration");
    expect(routineAlertText("sunrise", "heartbeat")).toBe(
      "Sunrise · Heartbeat",
    );
  });
});

/*
 * WCAG 2.1 AA, computed from the values that ship (lib/contrast.ts): text 4.5:1,
 * graphics and focus rings 3:1. Where a colour lives only in CSS or in a
 * component's inline style, the test reads that file.
 */
describe("WCAG AA: habit colours", () => {
  it("has a deep shade for small text on every tint (4.5:1 or more)", () => {
    for (const p of HP_PALETTE) {
      expect(
        contrastRatio(p.deep, p.tint),
        `${p.key} deep on tint`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
    }
  });

  it("reads on a solid white chip in the palette colour (4.5:1 or more)", () => {
    for (const p of HP_PALETTE) {
      expect(
        contrastRatio(p.color, "#FFFFFF"),
        `${p.key} on white`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
    }
  });

  it("reads white on every filled routine card, tile and selected chip (4.5:1 or more)", () => {
    for (const p of HP_PALETTE) {
      expect(
        contrastRatio("#FFFFFF", p.color),
        `white on ${p.key}`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
    }
  });

  it("uses 4-theme .hp-tinted surfaces (--hcl/--hcd) on Today Snap Cards and Habit Tiles", () => {
    const carousel = readSrc("components/today/routine-carousel.tsx");
    expect(carousel).toContain("hp-sn-c hp-tinted");
    expect(carousel).toContain('"--hcl": r.colorLight');
    expect(carousel).toContain('"--hcd": r.colorDark');
    const grid = readSrc("components/today/habit-grid.tsx");
    expect(grid).toContain('"hp-hcard"');
    expect(grid).toContain('"hp-tinted"');
    expect(grid).toContain('"--hcl": h.colorLight');
    expect(grid).toContain('"--hcd": h.colorDark');
    // Light muted text on tinted Today surfaces keeps >= 4.5:1 AA contrast.
    for (const p of HP_PALETTE) {
      const card = composite(p.light, "#F0F0F2", 0.14);
      expect(
        contrastRatio("#52525B", card),
        `light muted on tinted ${p.key}`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
    }
  });

  it("keeps the selected routine chip's time at full strength", () => {
    expect(readSrc("components/habits/editors.tsx")).not.toContain(
      "opacity: 0.75",
    );
  });
});

describe("WCAG AA: calendar and heatmap shades", () => {
  it("ends the ramp at #C2410C and picks a text colour that passes on every shade", () => {
    expect(SHADES[5]).toBe("#C2410C");
    expect(shadeTextColor(0)).toBe("#0A0A0A");
    expect(shadeTextColor(4)).toBe("#0A0A0A");
    expect(shadeTextColor(5)).toBe("#FFFFFF");
    SHADES.forEach((shade, i) => {
      expect(
        contrastRatio(shadeTextColor(i), shade),
        `shade ${i}`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
    });
  });

  it("uses 4-theme calendar tokens in both Stats and Habit Detail", () => {
    const stats = readSrc("components/stats/stats-screen.tsx");
    expect(stats).toContain("var(--hp-cal-s${cell.shade})");
    expect(stats).toContain("var(--hp-cal-t${cell.shade})");
    expect(stats).not.toMatch(/cell\.shade >= 4 \? "#fff"/);

    const detail = readSrc("components/habits/habit-detail-screen.tsx");
    expect(detail).toContain("var(--hp-cal-s${cell.shade})");
    expect(detail).toContain("var(--hp-cal-t${cell.shade})");

    const darkShades: readonly [string, string][] = [
      ["#26262A", "#F5F5F5"],
      ["#3A2215", "#F5F5F5"],
      ["#633116", "#F5F5F5"],
      ["#9A4315", "#FFFFFF"],
      ["#D96F26", "#0A0A0A"],
      ["#FB923C", "#0A0A0A"],
    ];
    darkShades.forEach(([bg, fg], i) => {
      expect(
        contrastRatio(fg, bg),
        `dark calendar shade ${i}`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
    });
  });
});

describe("WCAG AA: floating frosted bottom bar, wordmark, landing page", () => {
  it("renders a floating 4-theme frosted bottom bar with 14px AA labels and sliding icon pill", () => {
    const app = readSrc("app/app.css");
    const bar = ruleBody(app, ".hp-bnav");
    expect(declaration(bar, "border-radius")).toBe("26px");
    expect(declaration(bar, "padding")).toBe("0 4px");
    expect(declaration(ruleBody(app, ".hp-bnav__tab"), "padding")).toBe(
      "9px 0 8px",
    );
    expect(declaration(bar, "grid-template-columns")).toBe(
      "repeat(5, minmax(0, 1fr))",
    );
    expect(bar).toContain("backdrop-filter");
    const ind = ruleBody(app, ".hp-bnav__ind");
    expect(declaration(ind, "width")).toBe("52px");
    expect(declaration(ind, "height")).toBe("30px");
    expect(declaration(ind, "border-radius")).toBe("15px");
    const label = ruleBody(app, ".hp-bnav__label");
    expect(declaration(label, "font-size")).toBe("14px");

    for (const theme of ["light", "dark", "black", "glass"] as const) {
      const bg = parseColor(themeVar(theme, "--bg"));
      const srf = composite(themeVar(theme, "--srf"), bg);
      const raise = composite(themeVar(theme, "--raise"), bg);
      expect(
        contrastRatio(themeVar(theme, "--off"), srf),
        `${theme} resting bar label`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
      expect(
        contrastRatio(themeVar(theme, "--on2"), srf),
        `${theme} active bar label`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
      expect(
        contrastRatio(themeVar(theme, "--on2"), raise),
        `${theme} active icon pill`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
    }
  });

  it("shows a label under every tab and no dot indicator", () => {
    const frame = readSrc("components/hp-frame.tsx");
    expect(frame).toContain("hp-bnav__label");
    expect(frame).toContain("hp-bnav__ind");
    expect(frame).toContain("hp-navblur");
    expect(frame).toContain('aria-current={on ? "page" : undefined}');
    expect(frame).not.toContain("hp-bnav__dot");
  });

  it('draws the "Pen" wordmark in the 4.5:1 orange on white', () => {
    const css = readSrc("app/habits-pen.css");
    expect(declaration(ruleBody(css, ".hp-wordmark span"), "color")).toBe(
      "var(--hp-accent-text)",
    );
    expect(readSrc("components/site/landing.tsx")).toContain(
      'color: "var(--hp-accent-text)"',
    );
    expect(
      contrastRatio(rootVar("--hp-accent-text"), "#FFFFFF"),
    ).toBeGreaterThanOrEqual(AA_TEXT);
  });

  it("keeps white text readable on the hero's New pill and the call-to-action band", () => {
    const landing = readSrc("components/site/landing.tsx");
    expect(landing.match(/background: LANDING_COLORS\.ctaBg/g)).toHaveLength(2);
    expect(
      contrastRatio("#FFFFFF", LANDING_COLORS.ctaBg),
    ).toBeGreaterThanOrEqual(AA_TEXT);
    // Text may sit over the decorative circles: composite them over the band.
    for (const alpha of LANDING_COLORS.ctaBubbleAlphas) {
      const seen = composite("#FFFFFF", LANDING_COLORS.ctaBg, alpha);
      expect(
        contrastRatio("#FFFFFF", seen),
        `bubble ${alpha}`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
    }
  });

  it("shows the showcase chip as solid white with the routine colour, and its dots at 3:1 on black", () => {
    const landing = readSrc("components/site/landing.tsx");
    expect(landing).toMatch(/background: "#fff",\s+color: r\.color,/);
    expect(
      contrastRatio(LANDING_COLORS.dotOff, LANDING_COLORS.panel),
    ).toBeGreaterThanOrEqual(AA_UI);
    expect(landing).toMatch(
      /Show \$\{r\.name\}[\s\S]{0,400}width: 44,\s+height: 44,/,
    );
    for (const color of ["#0E7490", "#6D28D9"]) {
      expect(contrastRatio(color, "#FFFFFF"), color).toBeGreaterThanOrEqual(
        AA_TEXT,
      );
    }
  });

  it("keeps white text on the feature cards' glass pills at 4.5:1", () => {
    const glass = declaration(
      ruleBody(readSrc("app/site.css"), ".hp-glass"),
      "background",
    )!;
    for (const card of ["#C2410C", "#0E7490", "#6D28D9"]) {
      const seen = composite(parseColor(glass), card);
      expect(contrastRatio("#FFFFFF", seen), card).toBeGreaterThanOrEqual(
        AA_TEXT,
      );
    }
  });
});

describe("WCAG AA: disabled buttons, placeholders, focus rings", () => {
  it("keeps disabled buttons at 4.5:1 and never fades them", () => {
    const css = readSrc("app/app.css");
    const off = ruleBody(css, ".hp-abtn.is-off");
    expect(declaration(off, "color")).toBe("var(--hp-muted)");
    expect(declaration(off, "background")).toBe("var(--hp-line)");
    expect(contrastRatio(DISABLED_TEXT, DISABLED_BG)).toBeGreaterThanOrEqual(
      AA_TEXT,
    );
    expect(
      contrastRatio(rootVar("--hp-muted"), rootVar("--hp-line")),
    ).toBeGreaterThanOrEqual(AA_TEXT);
    expect(off).not.toContain("opacity");
    // The segmented control's disabled look has no fade either.
    expect(css).not.toMatch(/\.hp-seg\.is-disabled[^{]*\{[^}]*opacity/);
    // The editors' and the note's Save use semantic tokens with AA contrast
    // (the editors' header lives in editor-parts.tsx).
    expect(readSrc("components/habits/editor-parts.tsx")).toContain(
      'color: ready ? "var(--revi)" : "var(--mute)"',
    );
    expect(
      contrastRatio(rootVar("--mute"), composite("#18181B", "#FFFFFF", 0.06)),
    ).toBeGreaterThanOrEqual(AA_TEXT);
    expect(readSrc("components/habits/habit-detail-screen.tsx")).not.toContain(
      "opacity: changed && !saving",
    );
  });

  it("keeps placeholder text clearly softer than muted labels while staying legible (>= 3:1) across all 4 themes", () => {
    const placeholder = declaration(
      ruleBody(readSrc("app/app.css"), ".hp-input::placeholder"),
      "color",
    )!;
    expect(placeholder).toBe("var(--hp-placeholder)");
    for (const theme of ["light", "dark", "black", "glass"] as const) {
      const bg = parseColor(themeVar(theme, "--bg"));
      const card = composite(themeVar(theme, "--card"), bg);
      const ph = themeVar(theme, "--hp-placeholder");
      const mute = themeVar(theme, "--mute");
      expect(contrastRatio(ph, bg), `${theme} bg`).toBeGreaterThanOrEqual(
        AA_UI,
      );
      expect(contrastRatio(ph, card), `${theme} card`).toBeGreaterThanOrEqual(
        AA_UI,
      );
      expect(
        contrastRatio(ph, card),
        `${theme} placeholder softer than --mute`,
      ).toBeLessThan(contrastRatio(mute, card));
    }
  });

  it("draws focus rings 3:1 or more against the surface they sit on", () => {
    const app = readSrc("app/app.css");
    const bar = ruleBody(app, ".hp-bnav :where(a, button):focus-visible");
    expect(declaration(bar, "outline")).toContain("var(--focus-ring)");
    for (const theme of ["light", "dark", "black", "glass"] as const) {
      const bg = parseColor(themeVar(theme, "--bg"));
      const srf = composite(themeVar(theme, "--srf"), bg);
      expect(
        contrastRatio(themeVar(theme, "--focus-ring"), srf),
        `${theme} bar focus`,
      ).toBeGreaterThanOrEqual(AA_UI);
    }
    const toast = ruleBody(app, ".hp-toast :where(button):focus-visible");
    expect(declaration(toast, "outline")).toContain("#fff");
    expect(contrastRatio("#FFFFFF", "#0A0A0A")).toBeGreaterThanOrEqual(AA_UI);
    const onDark = ruleBody(
      readSrc("app/site.css"),
      ".hp-on-dark :where(a, button, [tabindex]):focus-visible",
    );
    expect(declaration(onDark, "outline")).toContain("#fff");
    expect(
      contrastRatio("#FFFFFF", LANDING_COLORS.ctaBg),
    ).toBeGreaterThanOrEqual(AA_UI);
    expect(
      contrastRatio("#FFFFFF", LANDING_COLORS.panel),
    ).toBeGreaterThanOrEqual(AA_UI);
    // Everywhere else the blue ring is 6.7:1 on white.
    expect(contrastRatio("#1D4ED8", "#FFFFFF")).toBeGreaterThanOrEqual(AA_UI);
    const today = readSrc("app/today.css");
    const sliderFocus = ruleBody(today, ".hp-fb:has(input:focus-visible)");
    expect(declaration(sliderFocus, "outline")).toContain("var(--focus-ring)");
    for (const theme of ["light", "dark", "black", "glass"] as const) {
      const bg = parseColor(themeVar(theme, "--bg"));
      const hsrf = composite(themeVar(theme, "--hsrf"), bg);
      expect(
        contrastRatio(themeVar(theme, "--focus-ring"), hsrf),
        `${theme} habit tile focus`,
      ).toBeGreaterThanOrEqual(AA_UI);
    }
  });
});

describe("cross-platform colour contract (web and the Android app)", () => {
  const kotlin = ["AccentColors.kt", "HabitColors.kt", "HpThemePalettes.kt"]
    .map(readAndroidTheme)
    .join("\n")
    .toUpperCase();
  const has = (hex: string) =>
    kotlin.includes(`0XFF${hex.slice(1).toUpperCase()}`);

  it("has the same six calendar shades, in the same order", () => {
    const sequence = SHADES.map((s) => `0XFF${s.slice(1).toUpperCase()}`).join(
      "[^]*?",
    );
    expect(new RegExp(sequence).test(kotlin)).toBe(true);
  });

  it("shares all nine Light/Dark palette colours, tints, deep shades & 4-theme core tokens with Android", () => {
    for (const p of HP_PALETTE) {
      expect(has(p.light), `${p.key} light`).toBe(true);
      expect(has(p.dark), `${p.key} dark`).toBe(true);
      expect(has(p.tint), `${p.key} tint`).toBe(true);
      expect(has(p.deep), `${p.key} deep`).toBe(true);
      expect(
        contrastRatio("#0A0A0A", p.dark),
        `dark --sxk on ${p.key} dark`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
    }
    expect(has("#FB923C")).toBe(true);
    for (const theme of ["light", "dark", "black", "glass"] as const) {
      expect(has(themeVar(theme, "--off")), `${theme} --off`).toBe(true);
      expect(has(themeVar(theme, "--mute")), `${theme} --mute`).toBe(true);
      expect(
        has(themeVar(theme, "--hp-placeholder")),
        `${theme} --hp-placeholder`,
      ).toBe(true);
    }
  });
});
