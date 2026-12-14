import type { Viewport } from "next";
import Link from "next/link";
import { Copyright } from "@/components/auth/auth-frame";
import { PhoneIcon } from "@/components/auth/icons";
import { Logo, Wordmark } from "@/components/brand/logo";

// The information pages: the privacy policy, the terms, help, and the
// Android app. Public on both habitspen.com and web.habitspen.com
// (lib/nav.ts), in the Habits Pen design (app/habits-pen.css, "information
// pages"): a reading column under the logo, the links in the footer.

export const viewport: Viewport = {
  themeColor: "#ffffff",
  colorScheme: "light",
};

export default function InfoLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return (
    <div className="hp-page hp-doc-page">
      <a href="#content" className="hp-skip">
        Skip to content
      </a>
      <header className="hp-doc-top">
        {/* A plain link (a full page load): "/" is the website on
            habitspen.com and the app on web.habitspen.com, where the router
            would remember it as a redirect to the log-in page. */}
        {/* eslint-disable-next-line @next/next/no-html-link-for-pages */}
        <a href="/" className="hp-brand">
          <Logo size={48} title={null} />
          <Wordmark />
        </a>
        <nav className="hp-nav" aria-label="Site">
          <Link href="/help" className="hp-nav__help">
            Help
          </Link>
          <Link href="/android" className="hp-nav__app">
            <PhoneIcon />
            Get the Android app
          </Link>
        </nav>
      </header>
      <main
        id="content"
        tabIndex={-1}
        className="hp-doc"
        style={{ outline: "none" }}
      >
        {children}
      </main>
      <footer className="hp-doc-foot">
        <Copyright />
        <nav aria-label="Pages">
          <Link href="/privacy">Privacy</Link>
          <Link href="/terms">Terms</Link>
          <Link href="/help">Help</Link>
          <Link href="/android">Android app</Link>
        </nav>
      </footer>
    </div>
  );
}
