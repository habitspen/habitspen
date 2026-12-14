import { describe, expect, it } from "vitest";
import {
  AA_TEXT,
  AA_UI,
  composite,
  contrastRatio,
  luminance,
  parseColor,
} from "./contrast";
import { HP_PALETTE } from "./hp-days";
import { themeVar } from "./testing/css";

describe("contrast maths (WCAG 2.1)", () => {
  it("parses hex and rgb() colours", () => {
    expect(parseColor("#fff")).toEqual({ r: 255, g: 255, b: 255, a: 1 });
    expect(parseColor("#C2410C")).toEqual({ r: 194, g: 65, b: 12, a: 1 });
    expect(parseColor("rgb(10 20 30)")).toEqual({ r: 10, g: 20, b: 30, a: 1 });
    expect(parseColor("rgb(255 255 255 / 0.18)").a).toBeCloseTo(0.18);
    expect(parseColor("rgba(0, 0, 0, 50%)").a).toBeCloseTo(0.5);
    expect(() => parseColor("orange")).toThrow();
  });

  it("gives black 0 and white 1 for relative luminance", () => {
    expect(luminance("#000000")).toBe(0);
    expect(luminance("#ffffff")).toBeCloseTo(1, 10);
    expect(luminance("#ff0000")).toBeCloseTo(0.2126, 4);
    expect(luminance("#00ff00")).toBeCloseTo(0.7152, 4);
  });

  it("matches the published ratios", () => {
    expect(contrastRatio("#000000", "#ffffff")).toBeCloseTo(21, 5);
    expect(contrastRatio("#ffffff", "#000000")).toBeCloseTo(21, 5);
    expect(contrastRatio("#ffffff", "#ffffff")).toBeCloseTo(1, 10);
    expect(contrastRatio("#777777", "#ffffff")).toBeCloseTo(4.478, 2);
    expect(contrastRatio("#767676", "#ffffff")).toBeGreaterThanOrEqual(4.5);
  });

  it("composites a translucent colour over a surface before measuring", () => {
    expect(composite("rgb(255 255 255 / 0.5)", "#000000")).toEqual({
      r: 128,
      g: 128,
      b: 128,
    });
    expect(contrastRatio("rgb(255 255 255 / 0.5)", "#000000")).toBeCloseTo(
      contrastRatio("#808080", "#000000"),
      5,
    );
  });
});

describe("WCAG AA across all 4 themes (Light, Dark, Black, Glass)", () => {
  const THEMES = ["light", "dark", "black", "glass"] as const;

  for (const theme of THEMES) {
    it(`${theme}: text, controls, bar labels, accent and focus ring meet WCAG AA`, () => {
      const bg = parseColor(themeVar(theme, "--bg"));
      const card = composite(themeVar(theme, "--card"), bg);
      const srf = composite(themeVar(theme, "--srf"), bg);
      const raise = composite(themeVar(theme, "--raise"), bg);
      const rev = composite(themeVar(theme, "--rev"), bg);
      const hsrf = composite(themeVar(theme, "--hsrf"), bg);

      const ink = themeVar(theme, "--ink");
      const mute = themeVar(theme, "--mute");
      const on2 = themeVar(theme, "--on2");
      const off = themeVar(theme, "--off");
      const acc = themeVar(theme, "--acc");
      const acct = themeVar(theme, "--acct");
      const revi = themeVar(theme, "--revi");
      const del = themeVar(theme, "--del");
      const cor = themeVar(theme, "--cor");
      const focusRing = themeVar(theme, "--focus-ring");

      // Dark, Black, and Glass must all use #FB923C for --acc (U7).
      if (theme !== "light") {
        expect(acc.toLowerCase()).toBe("#fb923c");
      }

      // Primary & secondary text >= 4.5:1 on page and cards.
      expect(contrastRatio(ink, bg), `${theme} ink/bg`).toBeGreaterThanOrEqual(
        AA_TEXT,
      );
      expect(
        contrastRatio(ink, card),
        `${theme} ink/card`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
      expect(
        contrastRatio(mute, bg),
        `${theme} mute/bg`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
      expect(
        contrastRatio(mute, card),
        `${theme} mute/card`,
      ).toBeGreaterThanOrEqual(AA_TEXT);

      // Bar & raised controls: active & resting labels >= 4.5:1.
      expect(
        contrastRatio(on2, srf),
        `${theme} on2/srf`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
      expect(
        contrastRatio(on2, raise),
        `${theme} on2/raise`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
      expect(
        contrastRatio(off, srf),
        `${theme} off/srf`,
      ).toBeGreaterThanOrEqual(AA_TEXT);

      // Reversed buttons & selected date pills >= 4.5:1.
      expect(
        contrastRatio(revi, rev),
        `${theme} revi/rev`,
      ).toBeGreaterThanOrEqual(AA_TEXT);

      // Accent text >= 4.5:1, decorative accent & focus ring >= 3:1.
      expect(
        contrastRatio(acct, bg),
        `${theme} acct/bg`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
      expect(
        contrastRatio(acct, card),
        `${theme} acct/card`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
      expect(contrastRatio(acc, bg), `${theme} acc/bg`).toBeGreaterThanOrEqual(
        AA_UI,
      );
      expect(
        contrastRatio(focusRing, bg),
        `${theme} focus/bg`,
      ).toBeGreaterThanOrEqual(AA_UI);
      expect(
        contrastRatio(focusRing, srf),
        `${theme} focus/srf`,
      ).toBeGreaterThanOrEqual(AA_UI);

      // Destructive & slip text >= 4.5:1 on main surfaces.
      expect(contrastRatio(del, bg), `${theme} del/bg`).toBeGreaterThanOrEqual(
        AA_TEXT,
      );
      expect(
        contrastRatio(cor, hsrf),
        `${theme} cor/hsrf`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
    });
  }

  it("all 9 dual-palette habit colours pass AA in both Light and Dark/Black/Glass", () => {
    const darkHsrf = composite(themeVar("dark", "--hsrf"), "#0a0a0a");
    const blackHsrf = parseColor(themeVar("black", "--hsrf"));
    const glassHsrf = composite(themeVar("glass", "--hsrf"), "#0b0b10");
    const darkSxk = themeVar("dark", "--sxk");

    for (const p of HP_PALETTE) {
      expect(
        contrastRatio(p.light, "#FFFFFF"),
        `${p.key} light on white`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
      expect(
        contrastRatio("#FFFFFF", p.light),
        `white on ${p.key} light`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
      expect(
        contrastRatio(p.dark, darkHsrf),
        `${p.key} dark on dark hsrf`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
      expect(
        contrastRatio(p.dark, blackHsrf),
        `${p.key} dark on black hsrf`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
      expect(
        contrastRatio(p.dark, glassHsrf),
        `${p.key} dark on glass hsrf`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
      expect(
        contrastRatio(darkSxk, p.dark),
        `sxk on ${p.key} dark knob`,
      ).toBeGreaterThanOrEqual(AA_TEXT);
    }
  });
});
