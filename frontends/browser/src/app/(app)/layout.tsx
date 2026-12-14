import { Suspense } from "react";
import { AppShell } from "@/components/app-shell";

// The navigation around the pages is the same for everyone, so it is part of
// the prerendered page. The pages themselves depend on the visitor's clock
// and session; they render only in the browser (see useBrowserOnly in
// lib/browser.ts), and until then the loading.tsx next to each page (or the
// grey blocks below) stands in for them.
export default function AppLayout({ children }: { children: React.ReactNode }) {
  return (
    <Suspense>
      <AppShell>
        <Suspense fallback={<Waiting />}>{children}</Suspense>
      </AppShell>
    </Suspense>
  );
}

/** Grey blocks, no spinner (the owner's choice: no loading screen). */
function Waiting() {
  return (
    <div className="hp-apage" role="status" aria-label="Loading">
      {[52, 140, 220].map((height) => (
        <div
          key={height}
          style={{
            height,
            borderRadius: 24,
            background: "var(--hp-surface)",
          }}
        />
      ))}
    </div>
  );
}
