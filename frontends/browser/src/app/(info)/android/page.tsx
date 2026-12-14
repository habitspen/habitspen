import type { Metadata } from "next";
import { MainLink, Punctuated } from "@/components/auth/controls";
import { SITE_ORIGIN } from "@/lib/nav";

const DESCRIPTION =
  "Habits Pen for Android is 100% free and open source, works offline even without an account, rings reminders, supports fingerprint lock, syncs with web or self-hosted servers, and includes full JSON/CSV import and export.";

export const metadata: Metadata = {
  title: "Android app",
  description: DESCRIPTION,
  robots: { index: true, follow: true },
  alternates: { canonical: "/android" },
  openGraph: {
    type: "website",
    locale: "en_US",
    url: `${SITE_ORIGIN}/android`,
    siteName: "Habits Pen",
    title: "Habits Pen for Android",
    description: DESCRIPTION,
    images: [
      {
        url: "/og-image.png",
        width: 1200,
        height: 630,
        alt: "Habits Pen — Build the habits you keep",
      },
    ],
  },
  twitter: {
    card: "summary_large_image",
    title: "Habits Pen for Android",
    description: DESCRIPTION,
    images: ["/og-image.png"],
  },
};

// "Get the Android app" (the account pages' top bar and footer, and the
// site's "Buy in the Android app"). Nothing is on Google Play yet: once the
// app is public, link its Play Store page here.

export default function AndroidPage() {
  return (
    <>
      <h1>
        <Punctuated text="Habits Pen for Android" />
      </h1>
      <p className="hp-doc-lead">
        The Android app keeps your habits on your phone, so it works without a
        connection, and syncs with the web app whenever it can.
      </p>

      <div className="hp-doc-body">
        <section>
          <h2>What it adds</h2>
          <ul>
            <li>
              <strong>Works offline.</strong> Every change is saved on the phone
              first and sent to the server when it&apos;s reachable.
            </li>
            <li>
              <strong>Reminders.</strong> Give a routine a start time, days,
              custom sound and vibration pattern (or give a habit its own
              reminder time) and the phone rings offline on the days
              they&apos;re due.
            </li>
            <li>
              <strong>Fingerprint lock.</strong> Asks for your fingerprint (or
              the phone&apos;s PIN) each time the app opens.
            </li>
            <li>
              <strong>One account.</strong> The same habits, routines and
              streaks as on the web.
            </li>
            <li>
              <strong>No account needed.</strong> Start without one, free
              forever: everything stays on your phone until you turn on cloud
              sync, and you can export or import JSON, CSV, or Loop files any
              time.
            </li>
            <li>
              <strong>100% free &amp; open source.</strong> All 4 themes, AI
              &amp; MCP connections, and self-hosting support are included with
              no ads or subscriptions.
            </li>
          </ul>
        </section>

        <section>
          <h2>Where to get it</h2>
          <p>
            Download Habits Pen from GitHub Releases or build it from source, or
            use the web app in any browser with the same account.
          </p>
          <div>
            <MainLink href="/signup" plain>
              Create an account
            </MainLink>
          </div>
        </section>
      </div>
    </>
  );
}
