import { describe, expect, it } from "vitest";
import { ACCENTS } from "./appearance";
import {
  declaration,
  readAndroid,
  readAndroidTheme,
  readSrc,
  ruleBody,
} from "./testing/css";

// The web's accent colours are the Android app's. These read both apps' own
// files, so a value changed on one side alone turns this red.
const theme = readAndroidTheme("AccentColors.kt");
const enums = readAndroid(
  "core/model/src/main/kotlin/com/habitspen/core/model/Enums.kt",
);
const strings = readAndroid("feature/settings/src/main/res/values/strings.xml");
const globals = readSrc("app/globals.css");

/** 0xAARRGGBB values in a piece of Kotlin, as CSS #rrggbb. */
function colours(kotlin: string): string[] {
  return [...kotlin.matchAll(/0x[0-9A-F]{2}([0-9A-F]{6})/g)].map(
    (m) => `#${m[1].toLowerCase()}`,
  );
}

function rgbTriplet(hex: string): string {
  return [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16)).join(" ");
}

describe("accent colours match the Android app", () => {
  it("has the same names in the same order", () => {
    const values = /enum class AccentId\([^]*?\n\}/.exec(enums)![0];
    const names = [...values.matchAll(/^ {4}[A-Z]+\("(\w+)"\)/gm)].map((m) => ({
      id: m[1],
      name: new RegExp(`"settings_accent_${m[1]}">(\\w+)<`).exec(strings)?.[1],
    }));
    expect(ACCENTS).toEqual(names);
  });

  for (const { id } of ACCENTS) {
    it(`${id}: every colour is the phone's`, () => {
      const start = theme.indexOf(
        `AccentId.${id.toUpperCase()} to AccentColors(`,
      );
      expect(start).toBeGreaterThan(0);
      const spec = theme.slice(start, theme.indexOf("\n    ),", start));
      /** One field of the spec, up to the next field. */
      const field = (name: string) => {
        const found = new RegExp(
          `\\b${name} = (listOf\\((?:[^()]|\\([^()]*\\))*\\)|[^\\n]*)`,
        ).exec(spec);
        return colours(found![1]);
      };
      const body = ruleBody(globals, `html[data-accent="${id}"]`);
      const css = (name: string) => declaration(body, `--accent-${name}`);

      expect(css("lt")).toBe(field("lightAccent")[0]);
      expect(css("lt-text")).toBe(field("lightAccentText")[0]);
      expect(css("dk")).toBe(field("darkAccent")[0]);
      expect(css("avatar")).toBe(field("avatarBackground")[0]);
      expect(css("toast-action")).toBe(field("toastAction")[0]);
      // The toast's icon has no value of its own on the web.
      expect(field("toastIcon")[0]).toBe(css("dk"));
      field("glassGlows").forEach((hex, i) => {
        expect(css(`glow-${i + 1}`)).toBe(rgbTriplet(hex));
      });

      // Orange's Light shades have a list of their own; the others are inline.
      const light =
        id === "orange"
          ? colours(
              /orangeLightCalendarShades: List<Color> = listOf\(([^]*?)\n\)/.exec(
                theme,
              )![1],
            )
          : field("lightCalendarShades");
      expect(light).toHaveLength(6);
      expect([1, 2, 3, 4].map((n) => css(`cal-l${n}`))).toEqual(
        light.slice(1, 5),
      );
      expect(light[5]).toBe(css("lt-text"));
      const dark = field("darkCalendarSteps");
      expect([1, 2, 3, 4].map((n) => css(`cal-d${n}`))).toEqual(
        dark.slice(0, 4),
      );
      expect(dark[4]).toBe(css("dk"));
    });
  }

  it("leaves no orange written directly into the signed-in styles", () => {
    for (const file of ["app/app.css", "app/today.css", "app/habits-pen.css"]) {
      expect(readSrc(file), file).not.toMatch(
        /#ea580c|#fb923c|234,? 88,? 12|251,? 146,? 60/i,
      );
    }
  });
});
