// What runs before the first paint. app/layout.tsx puts the function below
// into the page as an inline script, as text (Function.toString), so it also
// runs when the rest of the app's code is slow or never arrives.
//
// For that reason it must stand entirely on its own: plain old JavaScript, no
// imports, and nothing from outside its own body. Everything it needs to know
// is handed in through the settings below.
//
// There is no startup animation any more (the owner's choice, 26 November
// 2026: no loading screen); the page simply opens.

export interface StartupSettings {
  /** localStorage: "reduce" when Settings › Appearance › Motion asks for less (lib/appearance.ts). */
  motionKey: string;
  /** localStorage: "light" | "dark" | "black" | "glass" (lib/appearance.ts). */
  themeKey: string;
  /** Allowed theme values for <html data-theme>. */
  validThemes: string[];
  /** localStorage: the accent colour, when it isn't the default Orange. */
  accentKey: string;
  /** Accent values that go on <html data-accent>. */
  validAccents: string[];
  /** Browser chrome theme-color <meta> hex per theme. */
  themeColors: Record<string, string>;
  /** Routes that always stay light (marketing site & public legal/info pages, U4). */
  forcedLightPaths: string[];
  /** Marketing hostnames that always stay light (U4). */
  marketingHosts: string[];
  /**
   * localStorage keys the old dark look used (its accent colour, sidebar and
   * background gradient) and the old startup animation: nothing reads them
   * any more, so they are removed, and the browser keeps only what the
   * privacy policy lists.
   */
  staleKeys: string[];
}

export const STARTUP: StartupSettings = {
  motionKey: "motion",
  themeKey: "hp-theme",
  validThemes: ["light", "dark", "black", "glass"],
  accentKey: "hp-accent",
  validAccents: ["blue", "green", "magenta"],
  themeColors: {
    light: "#ffffff",
    dark: "#0a0a0a",
    black: "#000000",
    glass: "#0b0b10",
  },
  forcedLightPaths: ["/site", "/privacy", "/terms", "/help", "/android"],
  marketingHosts: ["habitspen.com", "www.habitspen.com"],
  staleKeys: [
    "accent",
    "sidebar",
    "auth-gradient",
    "last-active-at",
    "startup-owed",
  ],
};

/**
 * Runs once per page load, before anything is drawn: sets <html data-theme>
 * and data-accent, syncs <meta name="theme-color">, and marks <html data-motion="reduce"> when
 * this browser asked for less motion, so not even the first frame flashes or
 * moves (globals.css).
 */
export function boot(settings: StartupSettings) {
  let forcedLight = false;
  try {
    const loc = window.location || ({} as Location);
    const host = String(loc.hostname || "").toLowerCase();
    if (settings.marketingHosts.indexOf(host) !== -1) forcedLight = true;
    let path = String(loc.pathname || "/");
    if (path.length > 1) path = path.replace(/\/+$/, "");
    if (settings.forcedLightPaths.indexOf(path) !== -1) forcedLight = true;
  } catch {}

  let store: Storage | undefined;
  try {
    store = window.localStorage;
  } catch {}

  let theme = "light";
  if (store) {
    try {
      if (!forcedLight) {
        const raw = store.getItem(settings.themeKey);
        if (raw && settings.validThemes.indexOf(raw) !== -1) theme = raw;
        const accent = store.getItem(settings.accentKey);
        if (accent && settings.validAccents.indexOf(accent) !== -1) {
          document.documentElement.setAttribute("data-accent", accent);
        }
      }
      if (store.getItem(settings.motionKey) === "reduce") {
        document.documentElement.setAttribute("data-motion", "reduce");
      }
      for (const key of settings.staleKeys) store.removeItem(key);
    } catch {}
  }

  try {
    document.documentElement.setAttribute("data-theme", theme);
    const color = settings.themeColors[theme] || settings.themeColors.light;
    let meta =
      typeof document.querySelector === "function"
        ? document.querySelector('meta[name="theme-color"]')
        : null;
    if (
      !meta &&
      typeof document.createElement === "function" &&
      document.head
    ) {
      meta = document.createElement("meta");
      meta.setAttribute("name", "theme-color");
      document.head.appendChild(meta);
    }
    if (meta) meta.setAttribute("content", color);
  } catch {}
}

/** The inline script for <head>. */
export const bootScript = `(${boot.toString()})(${JSON.stringify(STARTUP)})`;
