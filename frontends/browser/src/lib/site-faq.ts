export interface SiteFaqItem {
  q: string;
  a: string;
  link?: { text: string; href: string };
}

export const BETA_MAILTO = "mailto:support@habitspen.com?subject=Android%20app";

export const SITE_FAQ: readonly SiteFaqItem[] = [
  {
    q: "Is Habits Pen really free and open source?",
    a: "Yes. Habits Pen is 100% free, ad-free, and open source under the AGPL-3.0 license. Every feature—all 4 themes, AI & MCP connections, journals, routines, and the offline Android app—is unlocked for everyone with no paywalls or subscriptions.",
  },
  {
    q: "How is Habits Pen funded without ads or paid tiers?",
    a: "Habits Pen is supported voluntarily by its community through Substack, Patreon, GitHub Sponsors, and Buy Me a Coffee links on the website and GitHub. The app itself never shows ads, trackers, or upgrade prompts.",
  },
  {
    q: "Can I import or export my data?",
    a: "Yes. On both web and Android (signed-in or guest mode), you can export everything as Habits Pen JSON, Habits CSV, or Journal CSV, and import from Habits Pen backups, plain CSV spreadsheets, or Loop Habit Tracker exports (.csv or .zip).",
  },
  {
    q: "Can I self-host Habits Pen?",
    a: "Yes. You can run your own instance with Docker Compose and point the Android app at your custom server URL right from the sign-in screen.",
  },
  {
    q: "Does it work without internet?",
    a: "Yes, on Android. The phone app works offline and syncs with your account when you're back online. You can also use it without an account: your habits stay on that phone only, with full JSON and CSV backup/import.",
  },
  {
    q: "Is my data private?",
    a: "Your account is password-protected, the phone app can be locked with biometrics, there are zero third-party ads or analytics trackers, and you can delete your account or export your data at any time. Read the privacy policy for details.",
    link: { text: "privacy policy", href: "/privacy" },
  },
];
