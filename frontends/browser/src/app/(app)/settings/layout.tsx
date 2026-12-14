import { Suspense } from "react";
import { SettingsShell } from "@/components/settings/settings-screen";

// Persistent shell shared across /settings and every /settings/<group> page:
// keeps the title, desktop pill tabs, ultra-wide group list and "At a glance"
// mounted so the gliding active pill moves smoothly across route transitions
// without remounting or waking up stale cached copies.
export default function SettingsLayout({ children }: LayoutProps<"/settings">) {
  return (
    <Suspense fallback={<SettingsFallback />}>
      <SettingsShell>{children}</SettingsShell>
    </Suspense>
  );
}

/** Grey blocks while Settings opens (no spinner: the owner's choice). */
function SettingsFallback() {
  const block = (height: number, width?: number) => (
    <div
      style={{
        height,
        width,
        maxWidth: "100%",
        borderRadius: 24,
        background: "var(--hp-surface)",
      }}
    />
  );
  return (
    <div className="hp-apage hp-settings" role="status" aria-label="Loading">
      {block(52, 220)}
      {block(54, 712)}
      {block(420)}
    </div>
  );
}
