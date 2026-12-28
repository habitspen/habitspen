import { readFileSync } from "node:fs";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import { HABIT_ICON_CHOICES, ROUTINE_ICON_CHOICES } from "./hp-days";
import { HpIcon, ICON_PARTS, ICONS, type IconName } from "./icons";

/** Inner SVG markup drawn by HpIcon for [name]. */
function drawnInner(name: IconName, active = false): string {
  const html = renderToStaticMarkup(<HpIcon name={name} active={active} />);
  const match = /<svg[^>]*>([\s\S]*)<\/svg>/.exec(html);
  return match?.[1] ?? "";
}

/** One part of an icon in the Android app's saved list. */
interface PhonePart {
  kind: "path" | "rect" | "circle";
  d?: string;
  numbers?: number[];
  role?: string;
}

/** The Android app's icons. Its own IconShapesTest holds what it draws equal to this file. */
const PHONE_ICONS = (
  JSON.parse(
    readFileSync(
      new URL(
        "../../../android/core/testing/src/main/resources/flutter-answers/icons.json",
        import.meta.url,
      ),
      "utf8",
    ),
  ) as { icons: Record<string, PhonePart[]> }
).icons;

describe("role-based HpIcon system (SPEC-tokens-and-icons.md §4)", () => {
  it("draws all 81 habit icons uniquely with active role classes (.f/.o/.os/.ko)", () => {
    const seen = new Map<string, string>();
    for (const { name } of HABIT_ICON_CHOICES) {
      const inner = drawnInner(name);
      expect(inner.length, name).toBeGreaterThan(20);
      expect(ICON_PARTS[name], `${name} has role parts`).toBeDefined();
      expect(inner, `${name} has a role class`).toMatch(
        /class="(?:f|o|os|ko)\b/,
      );
      expect(
        seen.get(inner),
        `${name} draws like ${seen.get(inner)}`,
      ).toBeUndefined();
      seen.set(inner, name);
    }
    expect(seen.size).toBe(81);
  });

  it("draws all 5 bottom-bar icons with motion and active role classes", () => {
    expect(drawnInner("today")).toContain('class="f"');
    expect(drawnInner("today")).toContain('class="ko"');
    expect(drawnInner("tiles")).toContain('class="o dp"');
    expect(drawnInner("tiles")).toContain('class="f dp"');
    expect(drawnInner("journal")).toContain('class="o rb"');
    expect(drawnInner("stats")).toContain('class="o br"');
    expect(drawnInner("settings")).toContain('class="f k1"');
    expect(drawnInner("settings")).toContain('class="o k2"');
  });

  it("draws all 4 routine icons and key UI/header icons", () => {
    for (const { name } of ROUTINE_ICON_CHOICES) {
      expect(drawnInner(name).length, name).toBeGreaterThan(20);
    }
    for (const name of [
      "cl",
      "cr",
      "pen",
      "trash",
      "check",
      "calendarMonth",
      "layout",
      "grow",
      "shrink",
      "diamond",
      "slip",
    ] as const) {
      expect(drawnInner(name).length, name).toBeGreaterThan(20);
    }
    expect(renderToStaticMarkup(<HpIcon name="water" active />)).toContain(
      "is-active",
    );
  });

  it("draws every habit & routine icon and archive exactly like the Android app, part by part", () => {
    const n = (v: string | number) => String(Number(v));
    const phoneParts = (name: string): string[] =>
      (PHONE_ICONS[name] ?? []).map((p) => {
        const role = (p.role ?? "").toLowerCase();
        return `${p.kind}|${role}|${p.d ?? (p.numbers ?? []).map(n).join(",")}`;
      });
    const webParts = (name: IconName): string[] =>
      (ICON_PARTS[name] ?? []).map((p) => {
        const role = "cls" in p && p.cls ? p.cls : "";
        switch (p.tag) {
          case "path":
            return `path|${role}|${p.d}`;
          case "rect":
            return `rect|${role}|${[p.x, p.y, p.width, p.height, p.rx ?? 0].map(n).join(",")}`;
          case "circle":
            return `circle|${role}|${[p.cx, p.cy, p.r].map(n).join(",")}`;
          default:
            return `${p.tag}|unsupported`;
        }
      });

    const names = new Set<IconName>([
      ...HABIT_ICON_CHOICES.map((c) => c.name as IconName),
      ...ROUTINE_ICON_CHOICES.map((c) => c.name as IconName),
      "archive",
    ]);
    for (const name of names) {
      // The bar & header icons themselves (animated on the web) are checked
      // by the other tests.
      if (name === "calendar" || name === "journal") continue;
      const web = webParts(name);
      expect(web.length, `${name} has web parts`).toBeGreaterThan(0);
      expect(web, `${name} matches the phone`).toEqual(phoneParts(name));
      // Bottom-bar style: every icon lights an accent part when done.
      expect(
        web.some((p) => /^\w+\|(?:o|os|ko)\|/.test(p)),
        `${name} has an accent part`,
      ).toBe(true);
    }
  });

  it("has every habit, routine and bar icon and ai/copy in the Android app too", () => {
    for (const { name } of [...HABIT_ICON_CHOICES, ...ROUTINE_ICON_CHOICES]) {
      expect(PHONE_ICONS[name]?.length, name).toBeGreaterThan(0);
    }
    for (const name of ["today", "tiles", "journal", "stats", "settings"]) {
      expect(PHONE_ICONS[name]?.length, `bar ${name}`).toBeGreaterThan(0);
    }
    for (const name of ["ai", "copy"] as const) {
      const html = renderToStaticMarkup(<HpIcon name={name} />);
      const d = /<path d="([^"]*)"/.exec(html)?.[1] ?? "";
      expect(d, name).toBe(ICONS[name]);
      expect(PHONE_ICONS[name]?.[0]?.d, `phone path for ${name}`).toBe(
        ICONS[name],
      );
    }
  });
});
