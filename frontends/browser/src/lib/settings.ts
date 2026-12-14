// Settings' groups (the owner's choice, 24 November 2026): the same names and
// order on the phone (frontends/mobile/lib/ui/settings_screen.dart,
// SettingsGroup; both apps' tests check them). Each opens its own page,
// /settings/<slug>. The Habits Pen design (26 November 2026) shows them as a
// list on phones, pill tabs on a computer and a side list on an ultra-wide
// screen (components/settings/settings-screen.tsx).

import type { IconName } from "./icons";

export const SETTINGS_GROUPS = [
  { slug: "account", title: "Account", icon: "user" },
  { slug: "appearance", title: "Appearance", icon: "sparkle" },
  { slug: "notifications", title: "Notifications", icon: "bell" },
  { slug: "privacy", title: "Privacy & security", icon: "shield" },
  { slug: "data", title: "Data & sync", icon: "refresh" },
  { slug: "ai", title: "AI & MCP", icon: "ai" },
  { slug: "about", title: "About", icon: "info" },
] as const satisfies readonly {
  slug: string;
  title: string;
  icon: IconName;
}[];

export type SettingsGroup = (typeof SETTINGS_GROUPS)[number]["slug"];

/** The group a page address names, or null for an unknown one. */
export function settingsGroup(slug: string | undefined): SettingsGroup | null {
  return SETTINGS_GROUPS.find((group) => group.slug === slug)?.slug ?? null;
}

export function groupTitle(slug: SettingsGroup): string {
  return SETTINGS_GROUPS.find((group) => group.slug === slug)!.title;
}

/** The grey line under each group in the list (Account shows the email). */
export function groupSummary(
  slug: SettingsGroup,
  email: string,
  _version?: string,
): string {
  void _version;
  switch (slug) {
    case "account":
      return email;
    case "appearance":
      return "Theme, celebrations, motion";
    case "notifications":
      return "Routine and habit reminders";
    case "privacy":
      return "Sign-in emails, devices, recent activity";
    case "data":
      return "Sync, export";
    case "ai":
      return "Connect Claude, ChatGPT, Cursor & more";
    case "about":
      return "Privacy, terms, help, licences";
  }
}
