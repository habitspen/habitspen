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

  it("draws every habit & routine icon and archive exactly like hp_icons.dart, part by part", () => {
    const dart = readFileSync(
      new URL("../../../mobile/lib/ui/hp_icons.dart", import.meta.url),
      "utf8",
    ).replace(/\r\n/g, "\n");
    const n = (v: string | number) => String(Number(v));
    const phoneParts = (name: string): string[] => {
      const entry = new RegExp(
        `\\n  HpIconName\\.${name}:\\s*\\[([\\s\\S]*?)\\n  \\],`,
      ).exec(dart)?.[1];
      expect(entry, `hp_icons.dart has ${name}`).toBeDefined();
      return [
        ...(entry ?? "").matchAll(
          /_PartSpec\.(path|rect|circle)\(([\s\S]*?)\)/g,
        ),
      ].map(([, kind, args]) => {
        const role = /role: HpIconRole\.(\w+)/.exec(args)?.[1] ?? "";
        const positional = args.replace(/,?\s*\w+:\s*[\w.]+/g, "");
        if (kind === "path") {
          const d = [...positional.matchAll(/'([^']*)'/g)]
            .map((m) => m[1])
            .join("");
          return `path|${role}|${d}`;
        }
        const nums = positional
          .split(",")
          .map((s) => s.trim())
          .filter(Boolean)
          .map(n);
        return `${kind}|${role}|${nums.join(",")}`;
      });
    };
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

  it("keeps all 24 habit icons, 4 routine icons, 5 bar icons & ai/copy in sync with hp_icons.dart", () => {
    const dart = readFileSync(
      new URL("../../../mobile/lib/ui/hp_icons.dart", import.meta.url),
      "utf8",
    );
    const roleSection =
      /const _roleIcons = <HpIconName, List<_PartSpec>>\{([\s\S]*?)\n\};/.exec(
        dart,
      )?.[1] ?? "";
    expect(roleSection.length).toBeGreaterThan(500);

    for (const { name } of HABIT_ICON_CHOICES) {
      expect(dart, name).toMatch(
        new RegExp(`hpHabitIconNames = <String>\\{[^}]*'${name}'`),
      );
      expect(roleSection, `hp_icons.dart _roleIcons has ${name}`).toMatch(
        new RegExp(`HpIconName\\.${name}:\\s*(?:\\[|_\\w+Parts,)`),
      );
      const match = new RegExp(`HpIconName\\.${name}:\\s*'([^']+)'`).exec(dart);
      if (match) {
        expect(match[1], `phone _svgPaths for ${name}`).toBe(
          ICONS[name as keyof typeof ICONS],
        );
      }
    }
    for (const { name } of ROUTINE_ICON_CHOICES) {
      expect(
        roleSection,
        `hp_icons.dart _roleIcons has routine ${name}`,
      ).toMatch(new RegExp(`HpIconName\\.${name}:\\s*\\[`));
    }
    for (const name of ["today", "tiles", "journal", "stats", "settings"]) {
      expect(roleSection, `hp_icons.dart _roleIcons has bar ${name}`).toMatch(
        new RegExp(`HpIconName\\.${name}:\\s*\\[`),
      );
    }
    for (const name of ["ai", "copy"] as const) {
      const html = renderToStaticMarkup(<HpIcon name={name} />);
      const d = /<path d="([^"]*)"/.exec(html)?.[1] ?? "";
      expect(d, name).toBe(ICONS[name]);
      const match = new RegExp(`HpIconName\\.${name}:\\s*'([^']+)'`).exec(dart);
      expect(match?.[1], `phone path for ${name}`).toBe(ICONS[name]);
    }
  });
});
