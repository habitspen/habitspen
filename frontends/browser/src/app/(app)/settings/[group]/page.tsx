import type { Metadata, Viewport } from "next";
import { SettingsGroupPagePanel } from "@/components/settings/settings-screen";
import { groupTitle, SETTINGS_GROUPS, settingsGroup } from "@/lib/settings";

// One group of Settings, /settings/<group> (lib/settings.ts); an unknown one
// is "Page not found".

export function generateStaticParams() {
  return SETTINGS_GROUPS.map((group) => ({ group: group.slug }));
}

export async function generateMetadata({
  params,
}: PageProps<"/settings/[group]">): Promise<Metadata> {
  const group = settingsGroup((await params).group);
  return { title: group ? `${groupTitle(group)} · Settings` : "Settings" };
}

export const viewport: Viewport = {
  themeColor: "#ffffff",
  colorScheme: "light dark",
};

export default function SettingsGroupPage() {
  return <SettingsGroupPagePanel />;
}
