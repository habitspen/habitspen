import type { Metadata } from "next";

// The page itself runs in the browser, so its tab title is set here.
export const metadata: Metadata = { title: "Delete account" };

export default function DeleteAccountLayout({
  children,
}: LayoutProps<"/delete-account">) {
  return children;
}
