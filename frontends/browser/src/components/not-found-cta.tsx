"use client";

import Link from "next/link";
import { useHydrated } from "@/lib/browser";
import { isMarketingHost } from "@/lib/nav";

export function NotFoundCta() {
  const hydrated = useHydrated();
  const marketing = hydrated && isMarketingHost(window.location.hostname);

  if (marketing) {
    return (
      // eslint-disable-next-line @next/next/no-html-link-for-pages
      <a href="/" className="hp-abtn hp-abtn--fill hp-press">
        Back to Habits Pen
      </a>
    );
  }
  return (
    <Link href="/" className="hp-abtn hp-abtn--fill hp-press">
      Back to Today
    </Link>
  );
}
