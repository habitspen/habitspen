import type { Metadata, Viewport } from "next";
import { SettingsGroupPanel } from "@/components/settings/settings-screen";

// Settings: on a phone the list of groups, on a computer the Account group
// (SettingsLayout keeps the header and tabs mounted across all groups).

export const metadata: Metadata = {
  title: "Settings",
};

export const viewport: Viewport = {
  themeColor: "#ffffff",
  colorScheme: "light dark",
};

export default function SettingsPage() {
  return <SettingsGroupPanel group="account" />;
}
