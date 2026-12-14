import type { Metadata } from "next";

// The page itself runs in the browser, so its tab title is set here.
export const metadata: Metadata = { title: "New email" };

export default function ConfirmEmailLayout({
  children,
}: LayoutProps<"/confirm-email">) {
  return children;
}
