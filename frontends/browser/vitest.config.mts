import { fileURLToPath } from "node:url";
import { defineConfig } from "vitest/config";

// Unit tests for the app's logic (src/**/*.test.ts): dates, scoring, what a
// change does to a day, when the startup animation plays. They run in plain
// Node in about a second: `pnpm test`. Screens are tested in a real browser
// instead (e2e/web.mjs).
export default defineConfig({
  resolve: {
    alias: { "@": fileURLToPath(new URL("./src", import.meta.url)) },
  },
  test: {
    include: ["src/**/*.test.{ts,tsx}"],
    environment: "node",
    // One time zone everywhere, and one with daylight saving: days are worked
    // out in local time, which is where the awkward cases are.
    env: { TZ: "Europe/London" },
    // Enough for a busy computer. A test that hangs fails all the same.
    testTimeout: 60_000,
    hookTimeout: 60_000,
    restoreMocks: true,
    unstubGlobals: true,
  },
});
