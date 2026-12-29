import type { Metadata } from "next";
import Link from "next/link";
import { Punctuated } from "@/components/auth/controls";
import { SITE_ORIGIN } from "@/lib/nav";

const DESCRIPTION =
  "Quick answers about your Habits Pen account, using the Android app without an account, importing and exporting data, self-hosting, signed-in devices, and reminders.";

export const metadata: Metadata = {
  title: "Help",
  description: DESCRIPTION,
  robots: { index: true, follow: true },
  alternates: { canonical: "/help" },
  openGraph: {
    type: "website",
    locale: "en_US",
    url: `${SITE_ORIGIN}/help`,
    siteName: "Habits Pen",
    title: "Help · Habits Pen",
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
    title: "Help · Habits Pen",
    description: DESCRIPTION,
    images: ["/og-image.png"],
  },
};

// Answers to the questions people ask first, from what the app actually does
// (README, "How it behaves"): change both together.

const CONTACT = "support@habitspen.com";

export default function HelpPage() {
  return (
    <>
      <h1>
        <Punctuated text="Help" />
      </h1>
      <p className="hp-doc-lead">
        Quick answers about your account. Something else? Write to{" "}
        <a href={`mailto:${CONTACT}`}>{CONTACT}</a>.
      </p>

      <div className="hp-doc-body">
        <section>
          <h2>Creating an account</h2>
          <p>
            <a href="/signup">Sign up</a> with your email address and a password
            of at least 8 characters that isn&apos;t your email address. A name
            is optional. We email you a link to confirm the address; it works
            for 24 hours. Once it&apos;s confirmed, log in on the web or in the
            Android app.
          </p>
        </section>

        <section>
          <h2>The confirmation email didn&apos;t come</h2>
          <p>
            Look in your spam folder. To get a new link, try to log in: Habits
            Pen says the address isn&apos;t confirmed yet and offers &ldquo;Send
            a new link&rdquo;. If it says it can&apos;t send more emails today,
            try again later.
          </p>
        </section>

        <section>
          <h2>Forgot your password</h2>
          <p>
            Choose &ldquo;Forgot password?&rdquo; on the{" "}
            <a href="/login">log-in page</a> and enter your email. We send a
            6-digit code: type it into the boxes, then choose a new password. A
            code works for 15 minutes and for 5 tries; &ldquo;Resend code&rdquo;
            sends a new one. A new password signs out every device and
            disconnects AI apps and access keys, so log in again on your phone.
          </p>
        </section>

        <section>
          <h2>Signed out by itself</h2>
          <p>
            A device stays signed in until it goes unused for 14 days. An
            account can be signed in on up to 16 devices: logging in on one more
            signs out the one used longest ago. Settings, under Privacy &amp;
            security, lists your devices and can sign any of them out. The
            Android app keeps your unsaved changes and sends them once
            you&apos;re back in.
          </p>
        </section>

        <section>
          <h2>Self-hosting</h2>
          <p>
            You can run your own Habits Pen server with Docker Compose. On the
            Android app&apos;s log-in or sign-up screen, expand
            &ldquo;Self-hosted server&rdquo; to enter your own HTTPS server URL.
          </p>
        </section>

        <section>
          <h2>Move from guest to an account</h2>
          <p>
            Using the Android app without an account? Open Settings › Account ›
            &ldquo;Turn on cloud sync&rdquo; and sign up with your email.
            Confirm the address from the email we send, then log in on the phone
            with it: everything on the phone moves into the new account and
            syncs. Guest data can only move into a brand-new account. To use an
            account you already have on that phone, first delete the guest data
            (Settings › Data &amp; sync › &ldquo;Delete guest data&rdquo;,
            saving a backup file first if you want to keep it).
          </p>
        </section>

        <section>
          <h2>Save a backup file</h2>
          <p>
            Without an account, your data is only on your phone. Settings › Data
            &amp; sync › &ldquo;Save a backup file&rdquo; saves one file
            wherever you choose (Downloads, Google Drive and so on).
            &ldquo;Restore from a backup file&rdquo; replaces everything on the
            phone with it, after asking first. The file isn&apos;t encrypted:
            anyone with it can read your habits and journal. With an account,
            everything is kept on the server; download a copy from the web app
            (below).
          </p>
        </section>

        <section>
          <h2>An email about something you didn&apos;t do</h2>
          <p>
            Press &ldquo;This wasn&apos;t me&rdquo; in that email. It blocks
            your current password, signs out every device, cancels any change
            waiting for confirmation, puts your email address back if it was
            changed, and sends you a code to choose a new password. If the code
            is late, use &ldquo;Forgot password?&rdquo; to get another.
          </p>
        </section>

        <section>
          <h2>Reminders and the fingerprint lock</h2>
          <p>
            Both are on the <Link href="/android">Android app</Link>: give a
            routine a start time, days, custom sound and vibration pattern (or
            give a habit its own reminder time) when you add or edit it, and
            switch the lock on in Settings, under Privacy &amp; security.
          </p>
        </section>

        <section>
          <h2>Journal &amp; reflection prompts</h2>
          <p>
            Open the <strong>Journal</strong> tab to write Markdown notes, pick
            an optional mood, add tags, or link an entry to a habit or routine.
            Use built-in reflection prompts with Shuffle, or save your own
            questions under My prompts.
          </p>
        </section>

        <section>
          <h2>Connecting AI apps (MCP)</h2>
          <p>
            Open <strong>Settings › AI &amp; MCP</strong> to connect Claude,
            ChatGPT, Cursor, Antigravity, or other MCP apps to{" "}
            <code>https://web.habitspen.com/mcp</code> using one-click OAuth or
            a Personal Access Key. You control every permission per connection
            (journal access is off by default, and permanent deletion is never
            allowed), and revoking a connection stops access immediately.
          </p>
        </section>

        <section>
          <h2>Your data</h2>
          <p>
            Export or import your data on both web and Android under Settings ›
            Data &amp; sync (Habits Pen JSON, Habits CSV, Journal CSV, or Loop
            Habit Tracker imports). To delete your account, use Settings, then
            Account, in either app, or the{" "}
            <a href="/delete-account">account deletion page</a> without logging
            in. What Habits Pen keeps is in the{" "}
            <Link href="/privacy">privacy policy</Link>.
          </p>
        </section>
      </div>
    </>
  );
}
