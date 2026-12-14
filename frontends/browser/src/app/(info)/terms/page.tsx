import type { Metadata } from "next";
import Link from "next/link";
import { Punctuated } from "@/components/auth/controls";
import { SITE_ORIGIN } from "@/lib/nav";

const DESCRIPTION =
  "Terms of use for Habits Pen on the web (web.habitspen.com) and Android: your account, your data, open-source license, fair use, and how the service runs.";

export const metadata: Metadata = {
  title: "Terms",
  description: DESCRIPTION,
  robots: { index: true, follow: true },
  alternates: { canonical: "/terms" },
  openGraph: {
    type: "website",
    locale: "en_US",
    url: `${SITE_ORIGIN}/terms`,
    siteName: "Habits Pen",
    title: "Terms of use · Habits Pen",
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
    title: "Terms of use · Habits Pen",
    description: DESCRIPTION,
    images: ["/og-image.png"],
  },
};

// The terms of use, linked from sign-up ("By signing up you agree to the
// Terms and Privacy Policy") and the footers. Written on 25 November 2026
// from what the app actually does (README, "How it behaves"); the owner reads
// them before the Play Store launch. Change the date with every change.
// "Plans and payments" follows the payment policy, Plans T11 and T4
// (docs/plans/pricing-and-guest/DECISIONS.md).

const UPDATED = "13 December 2026";
const CONTACT = "support@habitspen.com";

export default function TermsPage() {
  return (
    <>
      <h1>
        <Punctuated text="Terms of use" />
      </h1>
      <p className="hp-doc-meta">Last updated {UPDATED}</p>
      <p className="hp-doc-lead">
        These terms cover Habits Pen: the web app at web.habitspen.com and the
        Android app. Habits Pen is made and run by one independent developer. By
        creating an account, or using the Android app without one, you agree to
        them.
      </p>

      <div className="hp-doc-body">
        <section>
          <h2>Your account</h2>
          <ul>
            <li>
              You need an email address you can receive mail at: Habits Pen
              sends it a link to confirm the address, and codes to choose a new
              password.
            </li>
            <li>
              Keep your password to yourself. If a security email describes
              something you didn&apos;t do, its &ldquo;This wasn&apos;t
              me&rdquo; link signs out every device and helps you secure the
              account.
            </li>
            <li>
              A sign-up whose address is never confirmed is removed after 7
              days.
            </li>
          </ul>
        </section>

        <section>
          <h2>Your data</h2>
          <p>
            What you enter is yours. Habits Pen keeps it to run the app and to
            sync it between your devices, as the{" "}
            <Link href="/privacy">privacy policy</Link> describes. You can
            download it from the web app (Settings › Data &amp; sync) and delete
            your account at any time, in Settings in either app or on the{" "}
            <a href="/delete-account">account deletion page</a>. Deleting
            happens at once and can&apos;t be undone.
          </p>
        </section>

        <section>
          <h2>Free &amp; open source</h2>
          <p>
            Habits Pen is 100% free, ad-free, and open source under the AGPL-3.0
            license. Every feature—including all 4 themes, AI &amp; MCP
            connections, journals, routines, and the offline Android app—is
            available without subscriptions or paywalls.
          </p>
          <ul>
            <li>
              <strong>Without an account.</strong> The Android app can be used
              without an account. Everything then stays on that phone only: it
              isn&apos;t sent to Habits Pen, so if the phone is lost, reset or
              the app is removed, it can&apos;t be recovered unless you export a
              backup or turn on cloud sync.
            </li>
            <li>
              <strong>Voluntary support.</strong> You may optionally support
              development via links on habitspen.com (Substack, Patreon, GitHub
              Sponsors, Buy Me a Coffee). Voluntary support is never required to
              use any feature.
            </li>
          </ul>
        </section>

        <section>
          <h2>Fair use</h2>
          <p>Use Habits Pen to track your own habits. Please don&apos;t:</p>
          <ul>
            <li>sign up with other people&apos;s email addresses;</li>
            <li>try to get into accounts that aren&apos;t yours;</li>
            <li>
              send the server more requests than the apps would, or try to get
              around its limits.
            </li>
          </ul>
          <p>
            Habits Pen has limits that keep it working for everyone: the
            plan&apos;s limits on habits, routines, journals and devices, a
            ceiling on how much any account holds, and limits on how many
            requests and emails can be asked for and how many wrong passwords
            can be tried. When an internet address is used to sign up with other
            people&apos;s addresses, it can&apos;t ask for emails for a while
            (from 1 to 30 days).
          </p>
        </section>

        <section>
          <h2>The service</h2>
          <p>
            Habits Pen is offered as it is. It is looked after carefully: your
            data is backed up continuously, encrypted, and problems are watched
            for. Still, it may sometimes be unavailable, it may have mistakes,
            and features may change. The Android app keeps working without a
            connection and syncs when it can.
          </p>
        </section>

        <section>
          <h2>Changes</h2>
          <p>When these terms change, the date at the top changes with them.</p>
        </section>

        <section>
          <h2>Contact</h2>
          <p>
            Questions about these terms: write to{" "}
            <a href={`mailto:${CONTACT}`}>{CONTACT}</a>.
          </p>
        </section>
      </div>
    </>
  );
}
