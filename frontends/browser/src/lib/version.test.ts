import { describe, expect, it } from "vitest";
import pkg from "../../package.json";
import { APP_VERSION, CLIENT_NAME } from "./version";

describe("the app's version", () => {
  it("is the one in package.json", () => {
    expect(APP_VERSION).toBe(pkg.version);
    expect(CLIENT_NAME).toBe(`web/${pkg.version}`);
  });
});
