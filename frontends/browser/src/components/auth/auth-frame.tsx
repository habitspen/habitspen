"use client";

// The frame every signed-out account page sits in (the owner's design, 25
// November 2026), rendered once by app/(account)/layout.tsx so it stays put
// (and the collage keeps floating) while moving between those pages. One
// responsive page:
//  < 900px    phone: logo top-left, the form fills the screen, buttons low
//  900-1799   split: collage + headline left, a divider, the form right
//  >= 1800    ultra-wide: headline | collage | form in a raised card,
//             capped at 2280px, with Help and "Get the Android app" on top
// The styles are the hp-* classes in app/habits-pen.css.

import Link from "next/link";
import { ViewTransition } from "react";
import { Logo, Wordmark } from "@/components/brand/logo";
import { useHydrated } from "@/lib/browser";
import { Collage } from "./collage";
import { PhoneIcon } from "./icons";

export function AuthFrame({ children }: { children: React.ReactNode }) {
  return (
    <ViewTransition exit={{ tab: "tab", default: "none" }} default="none">
      <div className="hp-page hp-auth">
        <header className="hp-top">
          {/* A plain link (a full page load): the router would remember "/"
              as a redirect to the log-in page while signed out, and land
              there again after logging in (AGENTS.md, Prefetching). */}
          {/* eslint-disable-next-line @next/next/no-html-link-for-pages */}
          <a href="/" className="hp-brand">
            <Logo size={56} title={null} />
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

        <main className="hp-main">
          <section className="hp-left" aria-label="About Habits Pen">
            <Collage />
            <div className="hp-hero">
              <h2 className="hp-headline">
                Build
                <br />
                the habits
                <br />
                <em>you keep</em>.
              </h2>
              <p>
                Track habits, plan routines with their own reminders, and watch
                your streaks grow, on your phone and on the web.
              </p>
              <ul className="hp-tags">
                <li>
                  <i style={{ background: "var(--hp-teal)" }} />
                  Routines with reminders
                </li>
                <li>
                  <i style={{ background: "var(--hp-orange)" }} />
                  Streaks
                </li>
                <li>
                  <i style={{ background: "var(--hp-violet)" }} />
                  Phone and web
                </li>
              </ul>
            </div>
          </section>

          <div className="hp-card">
            {children}
            <div className="hp-card-mark" aria-hidden="true">
              <Logo size={28} title={null} />
              <Wordmark />
            </div>
          </div>
        </main>

        <footer className="hp-foot">
          <Copyright />
          <span className="hp-foot__links">
            <Link href="/privacy">Privacy</Link>
            <Link href="/terms">Terms</Link>
            <Link href="/help">Help</Link>
            <Link href="/android" className="hp-foot__app">
              Get the Android app
            </Link>
          </span>
        </footer>
      </div>
    </ViewTransition>
  );
}

/** "Habits Pen © 2026": the year is read in the browser (pages are prerendered). */
export function Copyright() {
  const hydrated = useHydrated();
  return (
    <span>Habits Pen ©{hydrated ? ` ${new Date().getFullYear()}` : ""}</span>
  );
}
