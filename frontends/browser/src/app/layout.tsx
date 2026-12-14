import type { Metadata, Viewport } from "next";
import { Outfit, Urbanist } from "next/font/google";
import { DataSourceBadge } from "@/components/data-source-badge";
import { Providers } from "@/components/providers";
import { SITE_ORIGIN } from "@/lib/nav";
import { bootScript } from "@/lib/startup-boot";
import "./globals.css";
import "./habits-pen.css";
import "./today.css";
import "./site.css";
// The signed-in Habits Pen frame and its shared pieces (after the others).
import "./app.css";

// The Habits Pen design: Outfit for display text (headings, big numbers, the
// wordmark, the main buttons), Urbanist for everything else. Both are
// variable fonts, self-hosted by Next.js: one file each, every weight.
const outfit = Outfit({
  subsets: ["latin"],
  variable: "--font-outfit",
  display: "swap",
});

const urbanist = Urbanist({
  subsets: ["latin"],
  variable: "--font-urbanist",
  display: "swap",
});

export const metadata: Metadata = {
  metadataBase: new URL(SITE_ORIGIN),
  applicationName: "Habits Pen",
  title: { default: "Habits Pen", template: "%s · Habits Pen" },
  description: "Personal habit tracker",
  manifest: "/manifest.webmanifest",
  robots: { index: false, follow: false },
};

// Default viewport before bootScript syncs <meta name="theme-color"> to the
// saved device theme (light / dark / black / glass).
export const viewport: Viewport = {
  themeColor: "#ffffff",
  colorScheme: "light dark",
};

// bootScript (lib/startup-boot.ts) runs before the first paint: it sets
// data-theme (light | dark | black | glass), syncs theme-color, and marks
// data-motion="reduce" when this browser chose "Reduce motion" so not even
// the first frame flashes or moves.
export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html
      lang="en"
      data-theme="light"
      className={`${outfit.variable} ${urbanist.variable}`}
      suppressHydrationWarning
    >
      <head>
        <script dangerouslySetInnerHTML={{ __html: bootScript }} />
      </head>
      <body>
        <Providers>{children}</Providers>
        <DataSourceBadge />
      </body>
    </html>
  );
}
