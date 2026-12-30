import type { Metadata } from "next";
import { Punctuated } from "@/components/auth/controls";
import { SITE_ORIGIN } from "@/lib/nav";

const DESCRIPTION =
  "What Habits Pen keeps about you, why, for how long, and how you can export or delete your data. No ads, no tracking, nothing sold.";

export const metadata: Metadata = {
  title: "Privacy policy",
  description: DESCRIPTION,
  robots: { index: true, follow: true },
  alternates: { canonical: "/privacy" },
  openGraph: {
    type: "website",
    locale: "en_US",
    url: `${SITE_ORIGIN}/privacy`,
    siteName: "Habits Pen",
    title: "Privacy policy · Habits Pen",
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
    title: "Privacy policy · Habits Pen",
    description: DESCRIPTION,
    images: ["/og-image.png"],
  },
};

// Google Play asks for this page's address on the store listing, and for a
// link inside the app (both apps link here from Settings and sign-up). Every
// statement follows the README's "What is kept, and for how long", which
// records what the server actually does: change both together. The page
// around it is app/(info)/layout.tsx.

/** Shown at the top; change it with every change below. */
const UPDATED = "30 December 2026";

/**
 * Where people can write about their data (Google Play requirement).
 */
const CONTACT: string | null = "support@habitspen.com";

export default function PrivacyPage() {
  return (
    <>
      <h1>
        <Punctuated text="Privacy policy" />
      </h1>
      <p className="hp-doc-meta">Last updated {UPDATED}</p>
      <p className="hp-doc-lead">
        Habits Pen is a habit tracker for Android and the web, made and run by
        one independent developer. This page says what Habits Pen keeps about
        you, why, for how long, and who else handles it.
      </p>

      <div className="hp-doc-body">
        <section>
          <p>
            <strong>In short:</strong> Habits Pen keeps what it needs to sync
            your habits between your devices and to keep your account safe. It
            shows no ads, tracks nothing and sells nothing. If you use the
            Android app without an account, nothing leaves your phone.
          </p>
        </section>

        <Part title="What Habits Pen keeps">
          <ul>
            <li>
              <strong>Your account:</strong> your email address, the name you
              give (if any), and your password, stored only as a one-way hash
              that can&apos;t be turned back into the password.
            </li>
            <li>
              <strong>What you enter:</strong> your habits (with their
              schedules, reminder times and colours), the groups you sort them
              into, your routines (with their times and icons), the days you
              log, your notes, your journals (name and colour), and your journal
              entries (title, text, optional mood, tags, habit/routine link, and
              custom reflection prompts).
            </li>
            <li>
              <strong>Optional AI &amp; MCP connections:</strong> if you choose
              to connect an AI app (via OAuth) or create a Personal Access Key
              in Settings › AI &amp; MCP, Habits Pen stores the connection name,
              permissions you chose, a one-way hash of the token/key, and when
              and from which internet address it was last used. Data is never
              sent to any AI unless you explicitly authorize a connection.
            </li>
            <li>
              <strong>Your devices:</strong> for each phone or browser logged in
              to your account, its name (like &ldquo;Pixel 7&rdquo; or
              &ldquo;Edge on Windows&rdquo;), the browser&apos;s identification
              text, when it logged in and was last used, and the last internet
              address it used.
            </li>
            <li>
              <strong>Security records:</strong> log-ins, failed log-ins,
              password and email changes and similar events, each with its time,
              device and internet address. You see them in Settings, under
              Recent activity. Habits Pen also keeps short-lived counters that
              slow down password guessing and stop strangers from using Habits
              Pen to email other people, with internet and email addresses
              stored only as hashes.
            </li>
            <li>
              <strong>Emailed links:</strong> what each link was for, when it
              was sent, used or expires, and the email address it is about if it
              changes your address or puts it back. The link itself is kept only
              as a hash.
            </li>
          </ul>
        </Part>

        <Part title="Why">
          <ul>
            <li>
              To run the app: your habits live on the server, so your phone and
              the web app show the same thing.
            </li>
            <li>
              To keep your account safe: limiting password guessing, emailing
              you when your password or email changes (and when a new device
              logs in, if you switch that on in Settings), and showing you
              recent activity and the devices signed in.
            </li>
            <li>
              To send the emails you ask for: confirming your address, a code to
              choose a new password, a new email address, deleting your account.
            </li>
          </ul>
        </Part>

        <Part title="What Habits Pen doesn't do">
          <ul>
            <li>No ads, and no analytics or tracking in either app.</li>
            <li>
              Your data isn&apos;t sold, rented or shared with anyone for their
              own use.
            </li>
            <li>
              The apps send no usage data or crash reports. Internet addresses
              are kept for security only, never to work out where you are.
            </li>
          </ul>
        </Part>

        <Part title="Who else handles your data">
          <p>
            A few companies help run Habits Pen, each only for the job named:
          </p>
          <ul>
            <li>
              <strong>Contabo</strong>, a hosting company based in Germany,
              rents Habits Pen the EU server where everything above is stored.
            </li>
            <li>
              <strong>Backblaze</strong> keeps the backups, in its EU Central
              region. They are encrypted on Habits Pen&apos;s server before they
              leave it, so Backblaze can&apos;t read them.
            </li>
            <li>
              <strong>Resend</strong> sends Habits Pen&apos;s emails. It sees
              your email address and each email sent to you, and keeps them for
              30 days (and 7 more in its own backups), in the United States.
            </li>
            <li>
              <strong>Sentry</strong> receives reports of errors on the server,
              with personal details taken out first: no account, internet
              address, cookies or anything you entered.
            </li>
          </ul>
        </Part>

        <Part title="How long it's kept">
          <ul>
            <li>Your account and everything in it: until you delete it.</li>
            <li>
              Something you delete: its content is wiped at once. A blank marker
              without any content stays 90 days, so your other devices learn of
              the deletion.
            </li>
            <li>Recent activity: 90 days.</li>
            <li>
              A file you import: until its import ends, then it&apos;s deleted.
              The record of the import (when it ran, how it went, how much it
              added, and the device and internet address it came from): 7 days
              after it ended.
            </li>
            <li>
              A device: signed out after 14 days unused (or when you sign it
              out), and its record removed 30 days after that.
            </li>
            <li>
              A sign-up whose email address was never confirmed: removed after 7
              days.
            </li>
            <li>
              Emailed links: removed once used or expired, 30 minutes to 24
              hours after they were sent (&ldquo;This wasn&apos;t me&rdquo;
              links: 7 days).
            </li>
            <li>
              AI &amp; MCP connections: active until you revoke them (revoking
              stops access immediately, and revoked or unused connections are
              purged after 90 days; short-lived OAuth authorization codes are
              purged after 1 day).
            </li>
            <li>
              A deleted account: removed at once, apart from hashes of its
              devices&apos; sign-ins, kept 90 days so a phone that was signed in
              knows to remove its copy.
            </li>
            <li>
              Server logs: usually days to weeks. The web server&apos;s own log,
              which holds internet addresses, is kept 14 days.
            </li>
            <li>
              Backups: a copy of everything, including what was deleted since,
              for up to 32 days, then it&apos;s gone.
            </li>
          </ul>
        </Part>

        <Part title="Your choices">
          <ul>
            <li>See and change your details in Settings, in either app.</li>
            <li>
              Download your data in Settings › Data &amp; sync, in either app
              (JSON, daily log CSV, or journal CSV).
            </li>
            <li>
              Delete your account in Settings in either app or, without logging
              in, on the <a href="/delete-account">account deletion page</a>. It
              happens at once and can&apos;t be undone; backups keep a copy for
              up to 32 days.
            </li>
            <li>
              If a security email from Habits Pen describes something you
              didn&apos;t do, its &ldquo;This wasn&apos;t me&rdquo; link blocks
              the current password, signs out every device and helps you secure
              the account.
            </li>
          </ul>
        </Part>

        <Part title="On your phone and in your browser">
          <ul>
            <li>
              <strong>The Android app</strong> keeps a copy of your data on the
              phone, in its private storage, so it works offline. The copy is
              removed when you sign out or delete your account. Reminders are
              set on the phone. The fingerprint lock is checked by Android:
              Habits Pen never sees your fingerprint. The app also keeps a
              random device id, to tell your phone from a new device.
            </li>
            <li>
              <strong>Without an account (Android only)</strong>, the app keeps
              your habits, routines, logs, notes, journals and journal entries
              only on the phone, in its private storage. Nothing is sent to
              Habits Pen until you choose Turn on cloud sync, which creates an
              account (from then on, everything above applies). Delete guest
              data in Settings, or removing the app, deletes it, and Habits Pen
              can&apos;t recover it.
            </li>
            <li>
              <strong>A backup file</strong> (habits-pen-backup-date.json), if
              you save one from the Android app without an account, holds the
              same content as the JSON download, without your account details,
              devices or activity. It is saved where you choose with
              Android&apos;s own file picker and isn&apos;t encrypted, so anyone
              with the file can read your habits and journal. Habits Pen never
              uploads it, and reads it only when you restore from it.
            </li>
            <li>
              <strong>In your browser</strong>, Habits Pen sets a log-in cookie
              and a device cookie (a random id, kept 400 days, to recognise a
              browser that logged in before), and remembers your display
              choices, such as the theme, the accent colour, whether to
              celebrate perfect days and whether to reduce motion. No cookies
              from other companies.
            </li>
          </ul>
        </Part>

        <Part title="Children">
          <p>Habits Pen isn&apos;t meant for children under 13.</p>
        </Part>

        <Part title="Changes">
          <p>When this policy changes, the date at the top changes with it.</p>
        </Part>

        <Part title="Contact">
          <p>
            Questions about your data, or a request the app can&apos;t do for
            you: write to <a href={`mailto:${CONTACT}`}>{CONTACT}</a>.
          </p>
        </Part>
      </div>
    </>
  );
}

function Part({
  title,
  children,
}: {
  title: string;
  children: React.ReactNode;
}) {
  return (
    <section>
      <h2>{title}</h2>
      {children}
    </section>
  );
}
