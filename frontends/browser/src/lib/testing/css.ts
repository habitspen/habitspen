// Reads the app's stylesheets and sources as text, so the accessibility tests
// can check the values that ship (colours that live only in CSS or in a
// component's inline style) instead of copies typed into the tests.

import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

const SRC = fileURLToPath(new URL("../../", import.meta.url));
const ANDROID = fileURLToPath(new URL("../../../../android/", import.meta.url));

/** A file under src/, e.g. "app/app.css", with CRLF turned into LF. */
export function readSrc(path: string): string {
  return readFileSync(SRC + path, "utf8").replace(/\r\n/g, "\n");
}

/** A file under frontends/android/, e.g. "gradle.properties". */
export function readAndroid(path: string): string {
  return readFileSync(ANDROID + path, "utf8").replace(/\r\n/g, "\n");
}

/** The Android app's own colour file, e.g. "AccentColors.kt". */
export function readAndroidTheme(file: string): string {
  return readAndroid(
    `core/designsystem/src/main/kotlin/com/habitspen/core/designsystem/theme/${file}`,
  );
}

function escapeRe(text: string): string {
  return text.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}

/**
 * The declarations of the first rule whose selector is [selector] (alone or
 * in a comma list), without the braces.
 */
export function ruleBody(css: string, selector: string): string {
  const re = new RegExp(
    `(?:^|[\\s,}])${escapeRe(selector)}\\s*(?:,[^{]*)?\\{([^}]*)\\}`,
    "m",
  );
  const match = re.exec(css);
  if (!match) throw new Error(`No rule for ${selector}`);
  return match[1];
}

/** One declaration's value in a rule body, e.g. declaration(body, "color"). */
export function declaration(body: string, property: string): string | null {
  const match = new RegExp(
    `(?:^|[;\\s])${escapeRe(property)}\\s*:\\s*([^;]+);?`,
  ).exec(body);
  return match ? match[1].replace(/\/\*.*?\*\//g, "").trim() : null;
}

/**
 * Resolves a custom property declared on a theme block in globals.css, with
 * the accent colour's palette block for [accent].
 */
export function themeVar(
  theme: "light" | "dark" | "black" | "glass",
  name: string,
  accent: "orange" | "blue" | "green" | "magenta" = "orange",
  depth = 0,
): string {
  if (depth > 4) throw new Error(`Cycle resolving ${name} in ${theme}`);
  const css = readSrc("app/globals.css");
  const selector = name.startsWith("--accent-")
    ? `html[data-accent="${accent}"]`
    : `html[data-theme="${theme}"]`;
  const body = ruleBody(css, selector);
  const raw =
    declaration(body, name) ??
    (theme !== "light"
      ? declaration(ruleBody(css, 'html[data-theme="light"]'), name)
      : null);
  if (!raw) throw new Error(`No ${name} on ${selector}`);
  const ref = /^var\((--[^),]+)\)$/.exec(raw);
  if (ref) return themeVar(theme, ref[1], accent, depth + 1);
  return raw;
}

/** The resolved Light value of a custom property from globals.css (or habits-pen.css). */
export function rootVar(name: string): string {
  try {
    return themeVar("light", name);
  } catch {
    const css = readSrc("app/habits-pen.css");
    const value = declaration(ruleBody(css, ":root"), name);
    if (!value) throw new Error(`No ${name} on :root`);
    return value;
  }
}
