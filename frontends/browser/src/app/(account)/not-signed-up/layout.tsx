import type { Metadata } from "next";

// The page itself runs in the browser, so its tab title is set here.
export const metadata: Metadata = { title: "Didn't sign up?" };

export default function NotSignedUpLayout({
  children,
}: LayoutProps<"/not-signed-up">) {
  return children;
}
