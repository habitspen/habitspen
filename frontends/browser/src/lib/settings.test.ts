import { describe, expect, it } from "vitest";
import { groupTitle, SETTINGS_GROUPS, settingsGroup } from "./settings";

describe("Settings' groups", () => {
  it("have the phone's names, in the phone's order", () => {
    // The phone's test/app_test.dart checks the same list.
    expect(SETTINGS_GROUPS.map((group) => group.title)).toEqual([
      "Account",
      "Appearance",
      "Notifications",
      "Privacy & security",
      "Data & sync",
      "AI & MCP",
      "About",
    ]);
    expect(SETTINGS_GROUPS.map((group) => group.slug)).toEqual([
      "account",
      "appearance",
      "notifications",
      "privacy",
      "data",
      "ai",
      "about",
    ]);
  });

  it("are found by their address, and nothing else is", () => {
    expect(settingsGroup("plan")).toBeNull();
    expect(settingsGroup("privacy")).toBe("privacy");
    expect(settingsGroup("ai")).toBe("ai");
    expect(groupTitle("data")).toBe("Data & sync");
    expect(groupTitle("ai")).toBe("AI & MCP");
    expect(settingsGroup("Privacy")).toBeNull();
    expect(settingsGroup("delete")).toBeNull();
    expect(settingsGroup(undefined)).toBeNull();
  });
});
