import type { Metadata } from "next";

// The page itself runs in the browser, so its tab title is set here.
export const metadata: Metadata = { title: "Confirm email" };

export default function VerifyEmailLayout({
  children,
}: LayoutProps<"/verify-email">) {
  return children;
}
