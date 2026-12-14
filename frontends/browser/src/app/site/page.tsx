import type { Metadata, Viewport } from "next";
import { Landing } from "@/components/site/landing";
import { SITE_ORIGIN } from "@/lib/nav";
import { SITE_FAQ } from "@/lib/site-faq";

const OG_IMAGE = {
  url: "/og-image.png",
  width: 1200,
  height: 630,
  alt: "Habits Pen — Build the habits you keep",
};

const TITLE = "Habits Pen · Build the habits you keep";
const DESCRIPTION =
  "Habits Pen is a 100% free, ad-free, open-source (AGPL-3.0) habit tracker for Android and the web. Tick off habits, plan your day in routines, keep a journal, import/export your data, or self-host.";

export const metadata: Metadata = {
  metadataBase: new URL(SITE_ORIGIN),
  title: { absolute: TITLE },
  description: DESCRIPTION,
  keywords: [
    "habit tracker",
    "daily habit tracker",
    "routine planner",
    "Android habit tracker",
    "offline habit tracker",
    "streak tracker",
    "Habits Pen",
  ],
  robots: { index: true, follow: true },
  alternates: { canonical: "/" },
  openGraph: {
    type: "website",
    locale: "en_US",
    url: `${SITE_ORIGIN}/`,
    siteName: "Habits Pen",
    title: TITLE,
    description: DESCRIPTION,
    images: [OG_IMAGE],
  },
  twitter: {
    card: "summary_large_image",
    title: TITLE,
    description:
      "A 100% free, ad-free, open-source habit tracker for Android and the web, with full data import/export and self-hosting.",
    images: [OG_IMAGE.url],
  },
};

export const viewport: Viewport = {
  themeColor: "#ffffff",
  colorScheme: "light",
};

const OFFERS = [
  {
    "@type": "Offer",
    name: "Open Source (AGPL-3.0)",
    price: "0",
    priceCurrency: "USD",
    description:
      "100% free forever, no ads, no paywalls. All features unlocked.",
  },
];

// Structured data for search engines (kept in the Server Component so React
// never warns about hydrating a <script> tag; the FAQ is Landing's own list,
// lib/site-faq.ts).
const STRUCTURED_DATA = {
  "@context": "https://schema.org",
  "@graph": [
    {
      "@type": "Organization",
      "@id": `${SITE_ORIGIN}/#organization`,
      name: "Habits Pen",
      url: `${SITE_ORIGIN}/`,
      logo: `${SITE_ORIGIN}/icon-512.png`,
      email: "support@habitspen.com",
    },
    {
      "@type": "WebSite",
      "@id": `${SITE_ORIGIN}/#website`,
      name: "Habits Pen",
      url: `${SITE_ORIGIN}/`,
      description: DESCRIPTION,
      publisher: { "@id": `${SITE_ORIGIN}/#organization` },
    },
    {
      "@type": "SoftwareApplication",
      "@id": `${SITE_ORIGIN}/#app`,
      name: "Habits Pen",
      applicationCategory: "LifestyleApplication",
      operatingSystem: "Android, Web",
      url: `${SITE_ORIGIN}/`,
      image: `${SITE_ORIGIN}/og-image.png`,
      description: DESCRIPTION,
      publisher: { "@id": `${SITE_ORIGIN}/#organization` },
      offers: OFFERS,
    },
    {
      "@type": "FAQPage",
      "@id": `${SITE_ORIGIN}/#faq`,
      mainEntity: SITE_FAQ.map(({ q, a }) => ({
        "@type": "Question",
        name: q,
        acceptedAnswer: { "@type": "Answer", text: a },
      })),
    },
  ],
};

export default function SiteHomePage() {
  return (
    <>
      <script
        type="application/ld+json"
        dangerouslySetInnerHTML={{ __html: JSON.stringify(STRUCTURED_DATA) }}
      />
      <Landing />
    </>
  );
}
